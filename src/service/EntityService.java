package service;

import dao.CaseDAO;
import dao.EntityDAO;
import exception.DuplicateRecordException;
import exception.InvalidEntityException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import model.Employee;
import model.Entity;
import model.EntityType;
import model.Invoice;
import model.Vendor;

public class EntityService {
    private final EntityDAO entityDAO;
    private final CaseDAO caseDAO;
    private final RelationshipService relationshipService;
    private AuditService auditService;
    private final Set<String> registeredIds = new HashSet<>();

    public EntityService(EntityDAO entityDAO, CaseDAO caseDAO) {
        this(entityDAO, caseDAO, null);
    }

    public EntityService(
            EntityDAO entityDAO,
            CaseDAO caseDAO,
            RelationshipService relationshipService) {
        if (entityDAO == null || caseDAO == null) {
            throw new IllegalArgumentException("EntityDAO and CaseDAO cannot be null.");
        }
        this.entityDAO = entityDAO;
        this.caseDAO = caseDAO;
        this.relationshipService = relationshipService;
    }

    public void registerEntity(Entity entity) {
        if (entity == null) {
            throw new InvalidEntityException("Entity cannot be null.");
        }
        String id = entity.getId();
        if (id != null && (registeredIds.contains(id) || entityDAO.findById(id) != null)) {
            registeredIds.add(id);
            throw new DuplicateRecordException("Entity already exists with id: " + id);
        }
        entityDAO.save(entity);
        if (id != null) {
            registeredIds.add(id);
        }
        if (auditService != null) {
            auditService.log("REGISTERED " + id, id);
        }
    }

    public void registerInvoice(Invoice invoice) {
        if (invoice == null) {
            throw new InvalidEntityException("Invoice cannot be null.");
        }
        if (invoice.getAmount() <= 0) {
            throw new InvalidEntityException("Invoice amount must be greater than 0.");
        }

        Entity approver = entityDAO.findById(invoice.getApproverId());
        if (!(approver instanceof Employee)) {
            throw new InvalidEntityException(
                    "Invoice approver must be an existing Employee: " + invoice.getApproverId());
        }

        Entity vendor = entityDAO.findById(invoice.getVendorId());
        if (!(vendor instanceof Vendor)) {
            throw new InvalidEntityException(
                    "Invoice vendor must be an existing Vendor: " + invoice.getVendorId());
        }

        if (relationshipService == null) {
            throw new IllegalStateException("RelationshipService is not configured for invoice registration.");
        }

        String invoiceId = invoice.getId();
        if (invoiceId != null && (registeredIds.contains(invoiceId) || entityDAO.findById(invoiceId) != null)) {
            registeredIds.add(invoiceId);
            throw new DuplicateRecordException("Invoice already exists with id: " + invoiceId);
        }

        entityDAO.save(invoice);
        if (invoiceId != null) {
            registeredIds.add(invoiceId);
        }

        try {
            relationshipService.createInvoiceLinks(invoice);
        } catch (RuntimeException ex) {
            try {
                relationshipService.removeLinksOf(invoiceId);
            } finally {
                if (invoiceId != null) {
                    entityDAO.delete(invoiceId);
                    registeredIds.remove(invoiceId);
                }
            }
            throw ex;
        }

        if (auditService != null) {
            auditService.log("REGISTERED " + invoiceId, invoiceId);
            auditService.log("INVOICE LINKS " + invoiceId, invoiceId);
        }
    }

    public Entity getEntityById(String id) {
        Entity found = entityDAO.findById(id);
        if (found != null && found.getId() != null) {
            registeredIds.add(found.getId());
        }
        return found;
    }

    public List<Entity> getAllEntities() {
        List<Entity> all = entityDAO.findAll();
        if (all != null) {
            for (Entity e : all) {
                if (e != null && e.getId() != null) {
                    registeredIds.add(e.getId());
                }
            }
        }
        return all;
    }

    public void updateEntity(Entity entity) {
        if (entity == null) {
            throw new InvalidEntityException("Entity cannot be null.");
        }
        entityDAO.update(entity);
        if (auditService != null) {
            auditService.log("UPDATED " + entity.getId(), entity.getId());
        }
    }

    public void updateInvoice(Invoice invoice) {
        if (invoice == null) {
            throw new InvalidEntityException("Invoice cannot be null.");
        }
        if (invoice.getAmount() <= 0) {
            throw new InvalidEntityException("Invoice amount must be greater than 0.");
        }

        Entity approver = entityDAO.findById(invoice.getApproverId());
        if (!(approver instanceof Employee)) {
            throw new InvalidEntityException(
                    "Invoice approver must be an existing Employee: " + invoice.getApproverId());
        }

        Entity vendor = entityDAO.findById(invoice.getVendorId());
        if (!(vendor instanceof Vendor)) {
            throw new InvalidEntityException(
                    "Invoice vendor must be an existing Vendor: " + invoice.getVendorId());
        }

        String invoiceId = invoice.getId();
        Entity existingRaw = entityDAO.findById(invoiceId);
        if (!(existingRaw instanceof Invoice existingInvoice)) {
            throw new InvalidEntityException("Invoice not found: " + invoiceId);
        }

        boolean approverChanged = !Objects.equals(existingInvoice.getApproverId(), invoice.getApproverId());
        boolean vendorChanged = !Objects.equals(existingInvoice.getVendorId(), invoice.getVendorId());

        if ((approverChanged || vendorChanged) && relationshipService == null) {
            throw new IllegalStateException("RelationshipService is not configured for updating invoice links.");
        }

        entityDAO.update(invoice);

        boolean linksReplaced = false;
        try {
            if (approverChanged) {
                relationshipService.replaceInvoiceLink(invoiceId, "APPROVED_BY", invoice.getApproverId());
                linksReplaced = true;
            }
            if (vendorChanged) {
                relationshipService.replaceInvoiceLink(invoiceId, "PAYABLE_TO", invoice.getVendorId());
                linksReplaced = true;
            }
        } catch (RuntimeException ex) {
            try {
                entityDAO.update(existingInvoice);
            } catch (RuntimeException ignored) {
            }
            throw ex;
        }

        if (auditService != null) {
            auditService.log("UPDATED " + invoiceId, invoiceId);
            if (linksReplaced) {
                auditService.log("INVOICE LINKS " + invoiceId, invoiceId);
            }
        }
    }

    public void delete(String id) {
        if (id == null || id.isBlank()) {
            throw new InvalidEntityException("Entity ID cannot be blank.");
        }

        String activeCaseId = caseDAO.findActiveCaseIdFor(id);
        if (activeCaseId != null) {
            throw new InvalidEntityException(
                    "Cannot delete entity " + id + " because it is linked to active case " + activeCaseId + ".");
        }

        if (relationshipService != null && relationshipService.hasLinks(id)) {
            throw new InvalidEntityException(
                    "Cannot delete entity " + id + " because it still has existing relationships.");
        }

        try {
            entityDAO.delete(id);
            registeredIds.remove(id);
        } catch (RuntimeException e) {
            if (isForeignKeyViolation(e)) {
                throw new InvalidEntityException(
                        "Cannot delete entity " + id
                                + " because it is still referenced by existing cases, relationships, or audit logs.");
            }
            throw e;
        }

        if (auditService != null) {
            auditService.log("DELETED " + id, id);
        }
    }

    public Map<EntityType, Integer> countByType(List<Entity> list) {
        Map<EntityType, Integer> counts = new EnumMap<>(EntityType.class);
        for (EntityType type : EntityType.values()) {
            counts.put(type, 0);
        }
        if (list == null || list.isEmpty()) {
            return counts;
        }

        Map<EntityType, Integer> grouped = list.stream()
                .filter(Objects::nonNull)
                .filter(e -> e.getType() != null)
                .collect(Collectors.groupingBy(
                        Entity::getType,
                        Collectors.summingInt(e -> 1)));

        counts.putAll(grouped);
        return counts;
    }

    public Map<String, String> nameLookup() {
        List<Entity> all = getAllEntities();
        if (all == null || all.isEmpty()) {
            return Map.of();
        }
        return all.stream()
                .filter(Objects::nonNull)
                .filter(e -> e.getId() != null)
                .collect(Collectors.toMap(
                        Entity::getId,
                        e -> e.getName() != null ? e.getName() : "",
                        (existing, replacement) -> existing));
    }

    private boolean isForeignKeyViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLIntegrityConstraintViolationException) {
                return true;
            }
            if (current instanceof SQLException sqlEx) {
                String state = sqlEx.getSQLState();
                int code = sqlEx.getErrorCode();
                if ("23000".equals(state) || code == 1451 || code == 1452) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }
}
