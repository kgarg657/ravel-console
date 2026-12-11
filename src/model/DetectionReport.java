package model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DetectionReport {
    private final int entitiesScanned;
    private final Map<String, Integer> countsByRule;
    private final List<Relationship> newLinks;
    private final Map<String, Integer> existingCountsByRule;
    private Map<String, Map<RelationshipStatus, Long>> totals;

    public DetectionReport(
            int entitiesScanned,
            Map<String, Integer> countsByRule,
            List<Relationship> newLinks) {
        this(
                entitiesScanned,
                countsByRule,
                newLinks,
                new HashMap<>(),
                new HashMap<>());
    }

    public DetectionReport(
            int entitiesScanned,
            Map<String, Integer> countsByRule,
            List<Relationship> newLinks,
            Map<String, Integer> existingCountsByRule,
            Map<String, Map<RelationshipStatus, Long>> totals) {
        this.entitiesScanned = entitiesScanned;
        this.countsByRule = countsByRule == null ? new HashMap<>() : new HashMap<>(countsByRule);
        this.newLinks = newLinks == null ? new ArrayList<>() : new ArrayList<>(newLinks);
        this.existingCountsByRule = existingCountsByRule == null
                ? new HashMap<>()
                : new HashMap<>(existingCountsByRule);
        this.totals = copyTotals(totals);
    }

    public int getEntitiesScanned() {
        return entitiesScanned;
    }

    public Map<String, Integer> getCountsByRule() {
        return new HashMap<>(countsByRule);
    }

    public List<Relationship> getNewLinks() {
        return new ArrayList<>(newLinks);
    }

    public Map<String, Integer> getExistingCountsByRule() {
        return new HashMap<>(existingCountsByRule);
    }

    public int getExisting(String ruleName) {
        if (ruleName == null) {
            return 0;
        }
        Integer count = existingCountsByRule.get(ruleName);
        return count == null ? 0 : count.intValue();
    }

    public Map<String, Map<RelationshipStatus, Long>> getTotals() {
        return copyTotals(totals);
    }

    public void setTotals(Map<String, Map<RelationshipStatus, Long>> totals) {
        this.totals = copyTotals(totals);
    }

    private Map<String, Map<RelationshipStatus, Long>> copyTotals(
            Map<String, Map<RelationshipStatus, Long>> source) {
        Map<String, Map<RelationshipStatus, Long>> copy = new HashMap<>();
        if (source == null) {
            return copy;
        }
        for (Map.Entry<String, Map<RelationshipStatus, Long>> entry : source.entrySet()) {
            Map<RelationshipStatus, Long> inner = entry.getValue();
            copy.put(entry.getKey(), inner == null ? new HashMap<>() : new HashMap<>(inner));
        }
        return copy;
    }
}
