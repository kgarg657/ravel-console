package service;

import dao.CaseDAO;
import dao.EntityDAO;
import exception.InvalidEntityException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import model.Entity;
import model.EntityType;

public class EntityService {
    private final EntityDAO entityDAO;
    private final CaseDAO caseDAO;

    public EntityService(EntityDAO entityDAO, CaseDAO caseDAO) {
        if (entityDAO == null || caseDAO == null) {
            throw new IllegalArgumentException("EntityDAO and CaseDAO cannot be null.");
        }
        this.entityDAO = entityDAO;
        this.caseDAO = caseDAO;
    }

    public void registerEntity(Entity entity) {
        if (entity == null) {
            throw new InvalidEntityException("Entity cannot be null.");
        }
        entityDAO.save(entity);
    }

    public Entity getEntityById(String id) {
        return entityDAO.findById(id);
    }

    public List<Entity> getAllEntities() {
        return entityDAO.findAll();
    }

    public void updateEntity(Entity entity) {
        if (entity == null) {
            throw new InvalidEntityException("Entity cannot be null.");
        }
        entityDAO.update(entity);
    }

    public void delete(String id) {
        if (id == null || id.isBlank()) {
            System.out.println("Entity ID cannot be blank.");
            return;
        }

        String activeCaseId = caseDAO.findActiveCaseIdFor(id);
        if (activeCaseId != null) {
            System.out.println(
                    "Cannot delete entity " + id + " because it is linked to active case " + activeCaseId + ".");
            return;
        }

        try {
            entityDAO.delete(id);
            System.out.println("Entity " + id + " deleted.");
        } catch (RuntimeException e) {
            if (isForeignKeyViolation(e)) {
                System.out.println(
                        "Cannot delete entity " + id
                                + " because it is still referenced by existing cases, relationships, or audit logs.");
            } else {
                throw e;
            }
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
        List<Entity> all = entityDAO.findAll();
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
}