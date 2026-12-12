package ui;

import exception.DuplicateRecordException;
import exception.InvalidEntityException;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import model.Relationship;
import model.RelationshipStatus;
import service.EntityService;
import service.RelationshipService;
import util.ConsoleInput;

public class RelationshipMenu {
    private final RelationshipService relationshipService;
    private final EntityService entityService;
    private final ConsoleInput input;

    public RelationshipMenu(
            RelationshipService relationshipService,
            EntityService entityService,
            ConsoleInput input) {
        this.relationshipService = relationshipService;
        this.entityService = entityService;
        this.input = input;
    }

    public void show() {
        while (true) {
            System.out.println("\n--- Relationship Menu ---");
            System.out.println("1. List All Relationships");
            System.out.println("2. Filter Relationships by Status");
            System.out.println("3. Find Relationship by ID");
            System.out.println("4. Record Vendor Payment");
            System.out.println("5. Approve Suggested Relationship");
            System.out.println("6. Reject Suggested Relationship");
            System.out.println("7. Relationship Status Counts");
            System.out.println("8. View Payments");
            System.out.println("0. Back");

            int choice = input.readInt("Choose an option: ", 0, 8);
            try {
                switch (choice) {
                    case 1:
                        listAll();
                        break;
                    case 2:
                        filterByStatus();
                        break;
                    case 3:
                        findById();
                        break;
                    case 4:
                        recordPayment();
                        break;
                    case 5:
                        approveLink();
                        break;
                    case 6:
                        rejectLink();
                        break;
                    case 7:
                        showStatusCounts();
                        break;
                    case 8:
                        viewPayments();
                        break;
                    case 0:
                        return;
                    default:
                        break;
                }
            } catch (InvalidEntityException | DuplicateRecordException ex) {
                System.out.println("[Error] " + ex.getMessage());
            }
        }
    }

    private void listAll() {
        List<Relationship> all = relationshipService.findAll();
        if (all.isEmpty()) {
            System.out.println("No relationships found.");
            return;
        }
        Map<String, String> names = entityService.nameLookup();
        for (Relationship r : all) {
            printRelationship(r, names);
        }
    }

    private void filterByStatus() {
        RelationshipStatus status = promptStatus();
        List<Relationship> matches = relationshipService.findByStatus(status);
        if (matches.isEmpty()) {
            System.out.println("No relationships found with status: " + status);
            return;
        }
        Map<String, String> names = entityService.nameLookup();
        for (Relationship r : matches) {
            printRelationship(r, names);
        }
    }

    private void findById() {
        String linkId = input.readNonBlank("Enter Link ID: ");
        Relationship found = relationshipService.findById(linkId);
        if (found == null) {
            System.out.println("No relationship found with ID: " + linkId);
            return;
        }
        printRelationship(found);
    }

    private void recordPayment() {
        String srcVendorId = input.readNonBlank("Source Vendor ID (e.g. VEN-001): ");
        String tgtVendorId = input.readNonBlank("Target Vendor ID (e.g. VEN-002): ");
        double amount = input.readDouble("Payment Amount: ");

        relationshipService.recordPayment(srcVendorId, tgtVendorId, amount);
        System.out.println("Payment recorded between " + srcVendorId + " and " + tgtVendorId + ".");
    }

    private void approveLink() {
        String linkId = input.readNonBlank("Enter Suggested Link ID to approve: ");
        relationshipService.approve(linkId);
        System.out.println("Relationship approved: " + linkId);
    }

    private void rejectLink() {
        String linkId = input.readNonBlank("Enter Suggested Link ID to reject: ");
        relationshipService.reject(linkId);
        System.out.println("Relationship rejected: " + linkId);
    }

    private void showStatusCounts() {
        System.out.println("\n--- Counts by Relationship Status ---");
        Map<RelationshipStatus, Integer> counts = relationshipService.countByStatus();
        for (RelationshipStatus status : RelationshipStatus.values()) {
            System.out.println(status + ": " + counts.getOrDefault(status, 0));
        }
    }

    private void viewPayments() {
        List<Relationship> payments = relationshipService.findPayments();
        if (payments.isEmpty()) {
            System.out.println("No payment relationships found.");
            return;
        }

        Map<String, String> names = entityService.nameLookup();
        System.out.println("\n--- Payment Relationships ---");
        for (Relationship p : payments) {
            System.out.println(formatRelationship(p, names));
        }

        DoubleSummaryStatistics stats = payments.stream()
                .collect(Collectors.summarizingDouble(
                        p -> p.getAmount() != null ? p.getAmount() : 0.0));

        System.out.println(
                "Total Payments: " + stats.getCount()
                        + " | Total Amount: " + String.format("%.2f", stats.getSum()));
    }

    public static String formatRelationship(Relationship r, Map<String, String> names) {
        if (r == null) {
            return "";
        }
        Map<String, String> safeNames = names != null ? names : Map.of();
        String sourceLabel = formatEntityRef(r.getSourceId(), safeNames);
        String targetLabel = formatEntityRef(r.getTargetId(), safeNames);

        StringBuilder sb = new StringBuilder();
        sb.append(r.getId() != null ? r.getId() : "N/A")
                .append(" | ")
                .append(sourceLabel)
                .append(" -> ")
                .append(targetLabel);

        if (r.getLabel() != null && !r.getLabel().isBlank()) {
            sb.append(" [").append(r.getLabel()).append("]");
        }
        if (r.getAmount() != null) {
            sb.append(" | Amount: ").append(String.format("%.2f", r.getAmount()));
        }
        sb.append(" | Status: ").append(r.getStatus());
        return sb.toString();
    }

    private static String formatEntityRef(String id, Map<String, String> names) {
        if (id == null) {
            return "Unknown";
        }
        String name = names.get(id);
        if (name != null && !name.isBlank()) {
            return id + " (" + name + ")";
        }
        return id;
    }

    private void printRelationship(Relationship r) {
        printRelationship(r, entityService.nameLookup());
    }

    private void printRelationship(Relationship r, Map<String, String> names) {
        System.out.println(formatRelationship(r, names));
    }

    private RelationshipStatus promptStatus() {
        RelationshipStatus[] values = RelationshipStatus.values();
        for (int i = 0; i < values.length; i++) {
            System.out.println((i + 1) + ". " + values[i]);
        }
        int idx = input.readInt("Choose status: ", 1, values.length);
        return values[idx - 1];
    }
}