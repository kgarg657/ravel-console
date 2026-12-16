package service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import model.DetectionReport;
import model.Entity;
import model.Relationship;
import model.RelationshipStatus;
import rules.RiskRule;
import util.IdGenerator;

public class DetectionService {
    private static final List<String> SHARED_LABELS = List.of(
            "SHARED_PHONE",
            "SHARED_GST",
            "SHARED_BANK"
    );

    private final RelationshipService relationshipService;
    private final IdGenerator idGenerator;
    private AuditService auditService;
    private final List<RiskRule> rules = new ArrayList<>();

    public DetectionService(RelationshipService relationshipService, IdGenerator idGenerator) {
        this.relationshipService = relationshipService;
        this.idGenerator = idGenerator;
    }

    public void addRule(RiskRule rule) {
        if (rule != null) {
            rules.add(rule);
        }
    }

    public List<RiskRule> getRules() {
        return new ArrayList<>(rules);
    }

    public Map<String, Map<RelationshipStatus, Long>> linkTotals() {
        Map<String, Map<RelationshipStatus, Long>> grouped = new HashMap<>();
        if (relationshipService != null && relationshipService.findAll() != null) {
            grouped = relationshipService.findAll().stream()
                    .filter(r -> r != null && r.getLabel() != null && r.getStatus() != null)
                    .filter(r -> SHARED_LABELS.contains(r.getLabel()))
                    .collect(Collectors.groupingBy(
                            Relationship::getLabel,
                            Collectors.groupingBy(
                                    Relationship::getStatus,
                                    Collectors.counting()
                            )
                    ));
        }

        Map<String, Map<RelationshipStatus, Long>> result = new LinkedHashMap<>();
        for (String label : SHARED_LABELS) {
            EnumMap<RelationshipStatus, Long> statusMap = new EnumMap<>(RelationshipStatus.class);
            for (RelationshipStatus status : RelationshipStatus.values()) {
                long count = 0L;
                Map<RelationshipStatus, Long> byStatus = grouped.get(label);
                if (byStatus != null && byStatus.get(status) != null) {
                    count = byStatus.get(status);
                }
                statusMap.put(status, count);
            }
            result.put(label, statusMap);
        }
        return result;
    }

    public DetectionReport runAll(List<Entity> entities) {
        List<Entity> safeEntities = (entities == null) ? new ArrayList<>() : entities;

        Set<String> seenKeys = new HashSet<>();
        if (relationshipService != null && relationshipService.findAll() != null) {
            for (Relationship existing : relationshipService.findAll()) {
                if (existing != null && existing.key() != null) {
                    seenKeys.add(existing.key());
                }
            }
        }

        Map<String, Integer> countsByRule = new LinkedHashMap<>();
        Map<String, Integer> existingCountsByRule = new LinkedHashMap<>();
        List<Relationship> newLinks = new ArrayList<>();

        for (RiskRule rule : rules) {
            if (rule == null) {
                continue;
            }
            String ruleKey = rule.getLabel() != null ? rule.getLabel() : rule.getRuleName();
            List<Relationship> candidates = rule.detect(safeEntities);
            int savedForRule = 0;
            int existingForRule = 0;

            if (candidates != null) {
                for (Relationship candidate : candidates) {
                    if (candidate == null) {
                        continue;
                    }
                    String key = candidate.key();
                    if (key != null && seenKeys.contains(key)) {
                        existingForRule++;
                    } else {
                        if (key != null) {
                            seenKeys.add(key);
                        }
                        if (idGenerator != null && (candidate.getId() == null || candidate.getId().trim().isEmpty())) {
                            candidate.setId(idGenerator.nextLinkId());
                        }
                        if (relationshipService != null) {
                            relationshipService.addLink(candidate);
                        }
                        newLinks.add(candidate);
                        savedForRule++;
                    }
                }
            }

            countsByRule.put(ruleKey, savedForRule);
            existingCountsByRule.put(ruleKey, existingForRule);
        }

        Map<String, Map<RelationshipStatus, Long>> totals = linkTotals();

        if (auditService != null) {
            auditService.log("DETECTION RUN new=" + newLinks.size(), "DETECTION");
        }

        return new DetectionReport(
                safeEntities.size(),
                countsByRule,
                newLinks,
                existingCountsByRule,
                totals
        );
    }

    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }
}
