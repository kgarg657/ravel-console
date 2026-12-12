package ui;

import exception.InvalidEntityException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import model.AuditLog;
import model.ConcentrationFlag;
import model.Entity;
import service.AuditService;
import service.EntityService;
import service.ReportService;
import util.ConsoleInput;

public class ReportMenu {
    private final ReportService reportService;
    private final EntityService entityService;
    private final AuditService auditService;
    private final ConsoleInput input;

    public ReportMenu(ReportService reportService, EntityService entityService, ConsoleInput input) {
        this(reportService, entityService, null, input);
    }

    public ReportMenu(
            ReportService reportService,
            EntityService entityService,
            AuditService auditService,
            ConsoleInput input) {
        this.reportService = reportService;
        this.entityService = entityService;
        this.auditService = auditService;
        this.input = input;
    }

    public void show() {
        while (true) {
            System.out.println("\n--- Reports Menu ---");
            System.out.println("1. Top 5 Riskiest");
            System.out.println("2. Approval Concentration (Automatic)");
            System.out.println("3. Large-Invoice Concentration");
            System.out.println("4. View Audit Log");
            System.out.println("0. Back");

            int choice = input.readInt("Choose an option: ", 0, 4);

            try {
                switch (choice) {
                    case 1:
                        handleTop5();
                        break;
                    case 2:
                        handleApprovalConcentration();
                        break;
                    case 3:
                        handleLargeInvoiceConcentration();
                        break;
                    case 4:
                        handleAuditLog();
                        break;
                    case 0:
                        return;
                    default:
                        System.out.println("Choose 1-4 or 0 to go back.");
                        break;
                }
            } catch (InvalidEntityException ex) {
                System.out.println("[Error] " + ex.getMessage());
            }
        }
    }

    private void handleTop5() {
        List<Entity> top = reportService.top5();
        System.out.println("\n=== Top 5 Riskiest Entities ===");
        if (top == null || top.isEmpty()) {
            System.out.println("No entities found.");
            return;
        }
        int rank = 1;
        for (Entity e : top) {
            if (e != null) {
                System.out.println(rank + ". [" + e.getId() + "] " + e.getName()
                        + " (" + e.getType() + ") | Risk: " + e.getRiskScore()
                        + " (" + e.getRiskTier() + ")");
                rank++;
            }
        }
    }

    private void handleApprovalConcentration() {
        List<ConcentrationFlag> flags = reportService.approvalConcentration();
        System.out.println("\n=== Approval Concentration Report ===");
        if (flags == null || flags.isEmpty()) {
            System.out.println("No vendor meets the criteria.");
            return;
        }
        Map<String, String> names = buildNameLookup();
        for (ConcentrationFlag flag : flags) {
            printFlag(flag, names, null);
        }
    }

    private void handleLargeInvoiceConcentration() {
        double minAmount = input.readDouble("Enter minimum invoice amount (greater than 0): ");
        if (minAmount <= 0) {
            System.out.println("Amount must be greater than 0.");
            return;
        }

        List<ConcentrationFlag> flags = reportService.largeInvoiceConcentration(minAmount);
        System.out.println("\n=== Large-Invoice Concentration Report ===");
        if (flags == null || flags.isEmpty()) {
            System.out.println("No vendor meets the criteria for amount Rs " + formatMoney(minAmount));
            return;
        }
        Map<String, String> names = buildNameLookup();
        for (ConcentrationFlag flag : flags) {
            printFlag(flag, names, Double.valueOf(minAmount));
        }
    }

    private void handleAuditLog() {
        System.out.println("\n=== Audit Log (Newest First) ===");
        if (auditService == null) {
            System.out.println("Audit log service is not configured.");
            return;
        }
        List<AuditLog> logs = auditService.findAllNewestFirst();
        if (logs == null || logs.isEmpty()) {
            System.out.println("No audit log entries found.");
            return;
        }
        for (AuditLog entry : logs) {
            if (entry != null) {
                String ts = entry.getTimestamp() != null ? entry.getTimestamp().toString() : "N/A";
                String target = entry.getTargetId() != null ? entry.getTargetId() : "-";
                System.out.println("#" + entry.getLogId() + " | " + ts + " | "
                        + entry.getAction() + " | target=" + target);
            }
        }
    }

    public void printFlag(ConcentrationFlag flag) {
        printFlag(flag, buildNameLookup(), null);
    }

    private void printFlag(ConcentrationFlag flag, Map<String, String> names, Double thresholdAmount) {
        if (flag == null) {
            return;
        }
        String vendorName = resolveName(names, flag.vendorId());
        String approverName = resolveName(names, flag.approverId());
        long roundedPercent = Math.round(flag.percent());

        System.out.println(flag.vendorId() + " " + vendorName);
        if (thresholdAmount != null) {
            System.out.println(flag.approverId() + " " + approverName + " approved "
                    + flag.matchCount() + " invoices >= Rs " + formatMoney(thresholdAmount));
        } else {
            System.out.println(flag.approverId() + " " + approverName + " approved "
                    + flag.matchCount() + " invoices");
        }
        System.out.println("= Rs " + formatMoney(flag.matchAmount())
                + " of the vendor's Rs " + formatMoney(flag.vendorAmount())
                + " (" + roundedPercent + "%)");
        System.out.println("Their invoices at this vendor: " + flag.approverInvoices()
                + " | Distinct approvers at this vendor: " + flag.distinctApprovers());
        System.out.println("Worth reviewing.");
        System.out.println();
    }

    private Map<String, String> buildNameLookup() {
        if (entityService == null || entityService.getAllEntities() == null) {
            return Map.of();
        }
        return entityService.getAllEntities().stream()
                .filter(e -> e != null && e.getId() != null)
                .collect(Collectors.toMap(
                        Entity::getId,
                        e -> e.getName() != null && !e.getName().isBlank() ? e.getName() : e.getId(),
                        (first, second) -> first));
    }

    private String resolveName(Map<String, String> names, String id) {
        if (id == null) {
            return "";
        }
        if (names != null && names.containsKey(id) && names.get(id) != null && !names.get(id).isBlank()) {
            return names.get(id);
        }
        return id;
    }

    private String formatMoney(double amount) {
        long paise = Math.round(amount * 100.0);
        long whole = paise / 100L;
        long remPaise = Math.abs(paise % 100L);
        if (remPaise == 0) {
            return String.valueOf(whole);
        }
        return String.format("%d.%02d", whole, remPaise);
    }
}
