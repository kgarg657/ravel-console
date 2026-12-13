package service;

import dao.AuditLogDAO;
import dao.EntityDAO;
import dao.RelationshipDAO;
import database.DBConnection;
import exception.DuplicateRecordException;
import exception.InvalidEntityException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import model.Entity;
import model.Invoice;
import model.Relationship;
import model.RelationshipStatus;
import model.Vendor;
import repository.Repository;
import util.IdGenerator;

public class RelationshipService {
    private final Repository<Relationship> links;
    private final Repository<Entity> entities;
    private final IdGenerator ids;
    private final RelationshipDAO relationshipDAO;
    private final EntityDAO entityDAO;
    private final AuditLogDAO auditLogDAO;
    private AuditService auditService;

    public RelationshipService(
            Repository<Relationship> links,
            Repository<Entity> entities,
            IdGenerator ids) {
        this.links = links;
        this.entities = entities;
        this.ids = ids;
        this.relationshipDAO = null;
        this.entityDAO = null;
        this.auditLogDAO = null;
    }

    public RelationshipService(
            RelationshipDAO relationshipDAO,
            EntityDAO entityDAO,
            AuditLogDAO auditLogDAO,
            IdGenerator ids) {
        this.links = relationshipDAO;
        this.entities = entityDAO;
        this.ids = ids;
        this.relationshipDAO = relationshipDAO;
        this.entityDAO = entityDAO;
        this.auditLogDAO = auditLogDAO;
    }

    public void addLink(Relationship r) {
        if (r == null) {
            throw new InvalidEntityException("Relationship cannot be null.");
        }
        if (r.getId() == null || r.getId().trim().isEmpty()) {
            throw new InvalidEntityException("Relationship linkId must be set.");
        }
        String key = r.key();
        for (Relationship existing : links.findAll()) {
            if (existing != null && key.equals(existing.key())) {
                throw new DuplicateRecordException("Duplicate relationship key: " + key);
            }
        }
        links.save(r);
    }

    public List<Relationship> findAll() {
        return links.findAll();
    }

    public List<Relationship> findByStatus(RelationshipStatus s) {
        List<Relationship> result = new ArrayList<>();
        if (s == null) {
            return result;
        }
        for (Relationship r : links.findAll()) {
            if (r.getStatus() == s) {
                result.add(r);
            }
        }
        return result;
    }

    public List<Relationship> findPayments() {
        List<Relationship> payments = new ArrayList<>();
        for (Relationship r : links.findAll()) {
            if (r != null && "PAYMENT".equalsIgnoreCase(r.getLabel())) {
                payments.add(r);
            }
        }
        return payments;
    }

    public Relationship findById(String linkId) {
        if (linkId == null) {
            return null;
        }
        return links.findById(linkId);
    }

    public void createInvoiceLinks(Invoice inv) {
        if (inv == null) {
            throw new InvalidEntityException("Invoice cannot be null.");
        }
        String invoiceId = inv.getId();
        String approverId = inv.getApproverId();
        String vendorId = inv.getVendorId();

        Relationship approvedBy = new Relationship(
                ids.nextLinkId(),
                approverId,
                invoiceId,
                "APPROVED_BY",
                RelationshipStatus.APPROVED,
                null);
        addLink(approvedBy);

        if (Boolean.getBoolean("ravel.failLinks")) {
            throw new RuntimeException("Simulated link failure after first link for invoice " + invoiceId);
        }

        Relationship payableTo = new Relationship(
                ids.nextLinkId(),
                invoiceId,
                vendorId,
                "PAYABLE_TO",
                RelationshipStatus.APPROVED,
                null);
        addLink(payableTo);
    }

    public void replaceInvoiceLink(String invoiceId, String label, String newTargetId) {
        if (invoiceId == null || invoiceId.isBlank()) {
            throw new InvalidEntityException("Invoice ID cannot be blank.");
        }
        if (label == null || label.isBlank()) {
            throw new InvalidEntityException("Link label cannot be blank.");
        }
        if (newTargetId == null || newTargetId.isBlank()) {
            throw new InvalidEntityException("New target ID cannot be blank.");
        }
        if (ids == null) {
            throw new IllegalStateException("IdGenerator is not configured for replacing invoice links.");
        }

        String cleanInvoiceId = invoiceId.trim();
        String cleanLabel = label.trim();
        String cleanTargetId = newTargetId.trim();

        Relationship existingLink = findInvoiceLink(cleanInvoiceId, cleanLabel);

        String newSourceId;
        String newDestId;
        if ("APPROVED_BY".equals(cleanLabel)) {
            newSourceId = cleanTargetId;
            newDestId = cleanInvoiceId;
        } else if ("PAYABLE_TO".equals(cleanLabel)) {
            newSourceId = cleanInvoiceId;
            newDestId = cleanTargetId;
        } else {
            throw new InvalidEntityException("Unsupported invoice link label: " + cleanLabel);
        }

        if (existingLink != null
                && newSourceId.equals(existingLink.getSourceId())
                && newDestId.equals(existingLink.getTargetId())) {
            return;
        }

        Relationship newLink = new Relationship(
                ids.nextLinkId(),
                newSourceId,
                newDestId,
                cleanLabel,
                RelationshipStatus.APPROVED,
                null);

        addLink(newLink);

        if (existingLink != null && existingLink.getId() != null) {
            try {
                links.delete(existingLink.getId());
            } catch (RuntimeException deleteEx) {
                try {
                    links.delete(newLink.getId());
                } catch (RuntimeException ignored) {
                }
                throw deleteEx;
            }
        }
    }

    private Relationship findInvoiceLink(String invoiceId, String label) {
        if (links == null || links.findAll() == null) {
            return null;
        }
        for (Relationship r : links.findAll()) {
            if (r == null || !label.equals(r.getLabel())) {
                continue;
            }
            if ("APPROVED_BY".equals(label) && invoiceId.equals(r.getTargetId())) {
                return r;
            }
            if ("PAYABLE_TO".equals(label) && invoiceId.equals(r.getSourceId())) {
                return r;
            }
        }
        return null;
    }

    public void recordPayment(String srcVendorId, String tgtVendorId, double amount) {
        if (srcVendorId == null || tgtVendorId == null || srcVendorId.equals(tgtVendorId)) {
            throw new InvalidEntityException("Payment requires two distinct vendor IDs.");
        }
        if (amount <= 0) {
            throw new InvalidEntityException("Payment amount must be greater than 0.");
        }
        Entity src = entities.findById(srcVendorId);
        Entity tgt = entities.findById(tgtVendorId);
        if (!(src instanceof Vendor) || !(tgt instanceof Vendor)) {
            throw new InvalidEntityException("Both source and target entities must be Vendors.");
        }

        Relationship payment = new Relationship(
                ids.nextLinkId(),
                srcVendorId,
                tgtVendorId,
                "PAYMENT",
                RelationshipStatus.APPROVED,
                Double.valueOf(amount));
        addLink(payment);

        if (auditService != null) {
            auditService.log("PAYMENT " + srcVendorId + ">" + tgtVendorId, payment.getId());
        }
    }

    public void approve(String linkId) {
        Relationship r = findById(linkId);
        if (r == null) {
            throw new InvalidEntityException("Relationship not found: " + linkId);
        }
        if (r.getStatus() != RelationshipStatus.SUGGESTED) {
            throw new InvalidEntityException("Only SUGGESTED links can be approved.");
        }

        if (relationshipDAO != null && entityDAO != null && auditLogDAO != null) {
            try (Connection conn = DBConnection.get()) {
                conn.setAutoCommit(false);
                try {
                    relationshipDAO.updateStatus(conn, linkId, RelationshipStatus.APPROVED);
                    entityDAO.addRisk(conn, r.getSourceId(), 15);
                    entityDAO.addRisk(conn, r.getTargetId(), 15);
                    auditLogDAO.insert(conn, "APPROVED " + linkId, linkId);
                    conn.commit();
                } catch (Exception ex) {
                    conn.rollback();
                    if (ex instanceof RuntimeException) {
                        throw (RuntimeException) ex;
                    }
                    throw new RuntimeException("Approve transaction failed: " + ex.getMessage(), ex);
                }
            } catch (SQLException e) {
                throw new RuntimeException("Database connection failed: " + e.getMessage(), e);
            }
            return;
        }

        r.setStatus(RelationshipStatus.APPROVED);
        links.update(r);

        Entity first = entities.findById(r.getSourceId());
        if (first != null) {
            first.addRisk(15);
            entities.update(first);
        }

        Entity second = entities.findById(r.getTargetId());
        if (second != null) {
            second.addRisk(15);
            entities.update(second);
        }

        if (auditService != null) {
            auditService.log("APPROVED " + linkId, linkId);
        }
    }

    public void reject(String linkId) {
        Relationship r = findById(linkId);
        if (r == null) {
            throw new InvalidEntityException("Relationship not found: " + linkId);
        }
        if (r.getStatus() != RelationshipStatus.SUGGESTED) {
            throw new InvalidEntityException("Only SUGGESTED links can be rejected.");
        }
        r.setStatus(RelationshipStatus.REJECTED);
        links.update(r);

        if (auditService != null) {
            auditService.log("REJECTED " + linkId, linkId);
        }
    }

    public boolean hasLinks(String entityId) {
        if (entityId == null) {
            return false;
        }
        for (Relationship r : links.findAll()) {
            if (entityId.equals(r.getSourceId()) || entityId.equals(r.getTargetId())) {
                return true;
            }
        }
        return false;
    }

    public Map<RelationshipStatus, Integer> countByStatus() {
        Map<RelationshipStatus, Integer> counts = new EnumMap<>(RelationshipStatus.class);
        for (RelationshipStatus status : RelationshipStatus.values()) {
            counts.put(status, Integer.valueOf(0));
        }
        for (Relationship r : links.findAll()) {
            RelationshipStatus st = r.getStatus();
            if (st != null) {
                counts.put(st, Integer.valueOf(counts.get(st).intValue() + 1));
            }
        }
        return counts;
    }

    public void removeLinksOf(String invoiceId) {
        if (invoiceId == null || invoiceId.isBlank() || links == null) {
            return;
        }
        List<Relationship> allLinks = links.findAll();
        if (allLinks == null) {
            return;
        }
        for (Relationship r : allLinks) {
            if (r != null && r.getId() != null
                    && (invoiceId.equals(r.getSourceId()) || invoiceId.equals(r.getTargetId()))) {
                links.delete(r.getId());
            }
        }
    }

    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }
}
