package ui;

import exception.DuplicateRecordException;
import exception.InvalidEntityException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import model.DetectionReport;
import model.Relationship;
import model.RelationshipStatus;
import service.DetectionService;
import service.EntityService;
import service.GraphService;
import service.RelationshipService;
import util.ConsoleInput;
import util.GraphPrinter;

public class GraphMenu {
    private static final List<String> SHARED_LABELS = List.of(
            "SHARED_PHONE",
            "SHARED_GST",
            "SHARED_BANK"
    );

    private final DetectionService detectionService;
    private final GraphService graphService;
    private final RelationshipService relationshipService;
    private final EntityService entityService;
    private final ConsoleInput input;
    private final GraphPrinter printer;

    public GraphMenu(
            DetectionService detectionService,
            GraphService graphService,
            RelationshipService relationshipService,
            EntityService entityService,
            ConsoleInput input) {
        this.detectionService = detectionService;
        this.graphService = graphService;
        this.relationshipService = relationshipService;
        this.entityService = entityService;
        this.input = input;
        this.printer = new GraphPrinter();
    }

    public void show() {
        while (true) {
            System.out.println("\n--- Detection & Graph Analysis Menu ---");
            System.out.println("1. Run Link Detection");
            System.out.println("2. Review Suggested Links (Approve / Reject / Skip)");
            System.out.println("3. Find Connection Path (BFS)");
            System.out.println("4. Detect Circular Loops (DFS)");
            System.out.println("5. Record Vendor Payment");
            System.out.println("0. Back");

            int choice = input.readInt("Choose an option: ", 0, 5);

            try {
                switch (choice) {
                    case 1:
                        handleRunDetection();
                        break;
                    case 2:
                        handleReviewSuggestedLinks();
                        break;
                    case 3:
                        handleFindPath();
                        break;
                    case 4:
                        handleDetectLoops();
                        break;
                    case 5:
                        handleRecordPayment();
                        break;
                    case 0:
                        return;
                    default:
                        System.out.println("Choose 1-5 or 0 to go back.");
                        break;
                }
            } catch (InvalidEntityException | DuplicateRecordException ex) {
                System.out.println("[Error] " + ex.getMessage());
            }
        }
    }

    private void handleRunDetection() {
        DetectionReport report = detectionService.runAll(entityService.getAllEntities());
        System.out.println("\n" + printer.formatDetectionReport(report));
        printRuleBreakdown(report);

        if (!report.getNewLinks().isEmpty()) {
            System.out.println("Newly Flagged Links:");
            System.out.println(printer.formatRelationshipList(report.getNewLinks(), entityService));
        }
    }

    private void printRuleBreakdown(DetectionReport report) {
        if (report == null) {
            return;
        }
        Map<String, Integer> newCounts = report.getCountsByRule();
        Map<String, Integer> existingCounts = report.getExistingCountsByRule();
        Map<String, Map<RelationshipStatus, Long>> totals = report.getTotals();

        Map<String, Boolean> allRuleNames = new LinkedHashMap<>();
        for (String label : SHARED_LABELS) {
            allRuleNames.put(label, Boolean.TRUE);
        }
        if (newCounts != null) {
            for (String ruleName : newCounts.keySet()) {
                if (ruleName != null) {
                    allRuleNames.put(ruleName, Boolean.TRUE);
                }
            }
        }
        if (existingCounts != null) {
            for (String ruleName : existingCounts.keySet()) {
                if (ruleName != null) {
                    allRuleNames.put(ruleName, Boolean.TRUE);
                }
            }
        }

        System.out.println("Links per Rule:");
        for (String ruleName : allRuleNames.keySet()) {
            int newlySaved = (newCounts != null && newCounts.get(ruleName) != null)
                    ? newCounts.get(ruleName)
                    : 0;
            int alreadyExisted = (existingCounts != null && existingCounts.get(ruleName) != null)
                    ? existingCounts.get(ruleName)
                    : 0;

            Map<RelationshipStatus, Long> statusMap = (totals != null) ? totals.get(ruleName) : null;
            long suggested = getStatusCount(statusMap, RelationshipStatus.SUGGESTED);
            long approved = getStatusCount(statusMap, RelationshipStatus.APPROVED);
            long rejected = getStatusCount(statusMap, RelationshipStatus.REJECTED);
            long totalInDb = suggested + approved + rejected;

            System.out.println("  " + ruleName + ": new " + newlySaved
                    + " | already existed " + alreadyExisted
                    + " | total in database " + totalInDb
                    + " (SUGGESTED " + suggested
                    + ", APPROVED " + approved
                    + ", REJECTED " + rejected + ")");
        }
    }

    private long getStatusCount(Map<RelationshipStatus, Long> map, RelationshipStatus status) {
        if (map == null || status == null || map.get(status) == null) {
            return 0L;
        }
        return map.get(status);
    }

    private void printStatusHeader() {
        Map<RelationshipStatus, Integer> counts = relationshipService.countByStatus();
        int suggested = (counts != null && counts.get(RelationshipStatus.SUGGESTED) != null)
                ? counts.get(RelationshipStatus.SUGGESTED)
                : 0;
        int approved = (counts != null && counts.get(RelationshipStatus.APPROVED) != null)
                ? counts.get(RelationshipStatus.APPROVED)
                : 0;
        int rejected = (counts != null && counts.get(RelationshipStatus.REJECTED) != null)
                ? counts.get(RelationshipStatus.REJECTED)
                : 0;

        System.out.println("Status Counts: SUGGESTED " + suggested
                + " | APPROVED " + approved
                + " | REJECTED " + rejected);
    }

    private void handleReviewSuggestedLinks() {
        printStatusHeader();

        List<Relationship> suggested = relationshipService.findByStatus(RelationshipStatus.SUGGESTED);
        if (suggested.isEmpty()) {
            System.out.println("No SUGGESTED links pending review.");
            return;
        }

        System.out.println("\n--- Suggested Links ---");
        System.out.println(printer.formatRelationshipList(suggested, entityService));

        String linkId = input.readNonBlank("Enter Suggested Link ID (or 'skip'): ");
        if ("skip".equalsIgnoreCase(linkId)) {
            return;
        }

        int action = input.readInt("1. Approve  |  2. Reject  |  3. Skip: ", 1, 3);
        if (action == 1) {
            relationshipService.approve(linkId);
            System.out.println("Link approved: " + linkId + " (+15 risk to both entities).");
        } else if (action == 2) {
            relationshipService.reject(linkId);
            System.out.println("Link rejected: " + linkId);
        }
    }

    private void handleFindPath() {
        String startId = input.readNonBlank("Enter Start Entity ID (e.g. EMP-001): ");
        String endId = input.readNonBlank("Enter Target Entity ID (e.g. VEN-004): ");

        List<String> path = graphService.findShortestPath(startId, endId);
        List<Relationship> suggestedBetween = graphService.findSuggestedLinksBetween(startId, endId);

        System.out.println("\n" + printer.formatPath(path, suggestedBetween, entityService));
    }

    private void handleDetectLoops() {
        List<List<Relationship>> loops = graphService.findCircularLoops();
        System.out.println("\n" + printer.formatLoops(loops, entityService));
    }

    private void handleRecordPayment() {
        String srcVendorId = input.readNonBlank("Source Vendor ID (e.g. VEN-001): ");
        String tgtVendorId = input.readNonBlank("Target Vendor ID (e.g. VEN-002): ");
        double amount = input.readDouble("Payment Amount: ");

        relationshipService.recordPayment(srcVendorId, tgtVendorId, amount);
        System.out.println("Payment recorded: " + srcVendorId + " -> " + tgtVendorId + " (" + amount + ")");
    }
}
