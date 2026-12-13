package ui;

import exception.DuplicateRecordException;
import exception.InvalidEntityException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import model.Employee;
import model.Entity;
import model.EntityType;
import model.Invoice;
import model.Vendor;
import service.AuditService;
import service.EntityService;
import service.RelationshipService;
import util.ConsoleInput;

public class EntityMenu {
    private final EntityService entityService;
    private final RelationshipService relationshipService;
    private final ConsoleInput input;
    private final AuditService auditService;

    public EntityMenu(
            EntityService entityService,
            RelationshipService relationshipService,
            ConsoleInput input) {
        this(entityService, relationshipService, input, null);
    }

    public EntityMenu(
            EntityService entityService,
            RelationshipService relationshipService,
            ConsoleInput input,
            AuditService auditService) {
        this.entityService = entityService;
        this.relationshipService = relationshipService;
        this.input = input;
        this.auditService = auditService;
    }

    public void show() {
        while (true) {
            System.out.println("\n--- Entity Management ---");
            System.out.println("1. Register Employee");
            System.out.println("2. Register Vendor");
            System.out.println("3. Register Invoice");
            System.out.println("4. Search Entity by ID");
            System.out.println("5. Update Entity");
            System.out.println("6. Delete Entity");
            System.out.println("7. List All Entities");
            System.out.println("8. Filter Entities by Type");
            System.out.println("9. Load Demo Dataset");
            System.out.println("10. Load Demo Payments");
            System.out.println("0. Back");

            int choice = input.readInt("Choose an option: ", 0, 10);
            if (choice == 0) {
                return;
            }

            try {
                switch (choice) {
                    case 1 -> registerEmployee();
                    case 2 -> registerVendor();
                    case 3 -> registerInvoice();
                    case 4 -> findEntityById();
                    case 5 -> updateEntity();
                    case 6 -> deleteEntity();
                    case 7 -> listAllEntities();
                    case 8 -> filterByType();
                    case 9 -> loadDemoData();
                    case 10 -> loadDemoPayments();
                    default -> {
                    }
                }
            } catch (InvalidEntityException | DuplicateRecordException ex) {
                System.out.println(ex.getMessage());
            } catch (Exception ex) {
                String msg = ex.getMessage();
                System.out.println(
                        "Unexpected error: " + (msg == null || msg.isBlank() ? ex.getClass().getSimpleName() : msg));
            }
        }
    }

    private void registerEmployee() {
        String id = input.readNonBlank("Employee ID (e.g. EMP-001): ");
        String name = input.readNonBlank("Name: ");
        int riskScore = input.readInt("Risk Score (0-100): ", 0, 100);
        String department = input.readNonBlank("Department: ");
        String role = input.readNonBlank("Role: ");
        String rawGst = input.readNonBlank("GST (or '-' if none): ");
        String gst = parseOptionalGst(rawGst);
        String phone = input.readNonBlank("Phone: ");
        String bankAccount = input.readNonBlank("Bank Account: ");

        Employee emp = new Employee(
                id, name, riskScore, department, role, gst, phone, bankAccount);
        entityService.registerEntity(emp);
        System.out.println("Employee registered:\n" + emp.describe());
    }

    private String parseOptionalGst(String rawGst) {
        if (rawGst == null) {
            return null;
        }
        String trimmed = rawGst.trim();
        if (trimmed.isEmpty()
                || trimmed.equals("-")
                || trimmed.equalsIgnoreCase("N/A")
                || trimmed.equalsIgnoreCase("NONE")) {
            return null;
        }
        return trimmed;
    }

    private void registerVendor() {
        String id = input.readNonBlank("Vendor ID (e.g. VEN-001): ");
        String name = input.readNonBlank("Name: ");
        int riskScore = input.readInt("Risk Score (0-100): ", 0, 100);
        String category = input.readNonBlank("Category: ");
        String gst = input.readNonBlank("GST: ");
        String phone = input.readNonBlank("Phone: ");
        String bankAccount = input.readNonBlank("Bank Account: ");

        Vendor vendor = new Vendor(
                id, name, riskScore, category, gst, phone, bankAccount);
        entityService.registerEntity(vendor);
        System.out.println("Vendor registered:\n" + vendor.describe());
    }

    private void registerInvoice() {
        String id = input.readNonBlank("Invoice ID (e.g. INV-101): ");
        String name = input.readNonBlank("Invoice Title / Name: ");
        int riskScore = input.readInt("Risk Score (0-100): ", 0, 100);
        double amount = input.readDouble("Amount: ");
        String approverId = input.readNonBlank("Approver Employee ID (e.g. EMP-001): ");
        String vendorId = input.readNonBlank("Vendor ID (e.g. VEN-001): ");
        LocalDate invoiceDate = readLocalDate("Invoice Date (YYYY-MM-DD): ");

        Invoice inv = new Invoice(
                id, name, riskScore, amount, approverId, vendorId, invoiceDate);
        entityService.registerEntity(inv);
        relationshipService.createInvoiceLinks(inv);
        System.out.println("Invoice registered (APPROVED_BY & PAYABLE_TO links created):\n" + inv.describe());
    }

    private void findEntityById() {
        String id = input.readNonBlank("Enter Entity ID: ");
        Entity found = findByIdFromAll(id);
        if (found == null) {
            System.out.println("Entity " + id + " not found");
            return;
        }
        System.out.println(found.describe());
    }

    private void updateEntity() {
        String id = input.readNonBlank("Enter Entity ID to update: ");
        Entity existing = findByIdFromAll(id);
        if (existing == null) {
            System.out.println("Entity " + id + " not found");
            return;
        }

        System.out.println("Current record:\n" + existing.describe());

        if (existing instanceof Employee) {
            String name = input.readNonBlank("New Name: ");
            String department = input.readNonBlank("New Department: ");
            String role = input.readNonBlank("New Role: ");
            String gst = parseOptionalGst(input.readNonBlank("New GST (or '-' if none): "));
            String phone = input.readNonBlank("New Phone: ");
            String bankAccount = input.readNonBlank("New Bank Account: ");

            Employee updated = new Employee(
                    existing.getId(), name, existing.getRiskScore(),
                    department, role, gst, phone, bankAccount);
            entityService.updateEntity(updated);
            System.out.println("Employee updated:\n" + updated.describe());
        } else if (existing instanceof Vendor) {
            String name = input.readNonBlank("New Name: ");
            String category = input.readNonBlank("New Category: ");
            String gst = input.readNonBlank("New GST: ");
            String phone = input.readNonBlank("New Phone: ");
            String bankAccount = input.readNonBlank("New Bank Account: ");

            Vendor updated = new Vendor(
                    existing.getId(), name, existing.getRiskScore(),
                    category, gst, phone, bankAccount);
            entityService.updateEntity(updated);
            System.out.println("Vendor updated:\n" + updated.describe());
        } else if (existing instanceof Invoice) {
            String name = input.readNonBlank("New Invoice Title / Name: ");
            double amount = input.readDouble("New Amount: ");
            String approverId = input.readNonBlank("New Approver Employee ID: ");
            String vendorId = input.readNonBlank("New Vendor ID: ");
            LocalDate invoiceDate = readLocalDate("New Invoice Date (YYYY-MM-DD): ");

            Invoice updated = new Invoice(
                    existing.getId(), name, existing.getRiskScore(),
                    amount, approverId, vendorId, invoiceDate);
            entityService.updateInvoice(updated);
            System.out.println("Invoice updated:\n" + updated.describe());
        }
    }

    private void deleteEntity() {
        String id = input.readNonBlank("Enter Entity ID to delete: ");
        entityService.delete(id);
    }

    private void listAllEntities() {
        List<Entity> all = entityService.getAllEntities();
        if (all.isEmpty()) {
            System.out.println("No entities found.");
            return;
        }
        printCountLine(all);
        double invoiceTotal = 0.0;
        for (Entity e : all) {
            if (e instanceof Invoice inv) {
                printInvoiceBlock(inv);
                invoiceTotal += inv.getAmount();
            } else {
                System.out.println(e.describe());
            }
            System.out.println("----------------------------");
        }
        if (invoiceTotal > 0.0) {
            System.out.println("Total Invoice Amount: " + String.format("%.2f", invoiceTotal));
        }
    }

    private void filterByType() {
        EntityType type = promptEntityType();
        List<Entity> matches = entityService.getAllEntities().stream()
                .filter(e -> e.getType() == type)
                .collect(Collectors.toList());
        if (matches.isEmpty()) {
            System.out.println("No entities found for type: " + type);
            return;
        }
        printCountLine(matches);
        double invoiceTotal = 0.0;
        for (Entity e : matches) {
            if (e instanceof Invoice inv) {
                printInvoiceBlock(inv);
                invoiceTotal += inv.getAmount();
            } else {
                System.out.println(e.describe());
            }
            System.out.println("----------------------------");
        }
        if (type == EntityType.INVOICE) {
            System.out.println("Total Invoice Amount: " + String.format("%.2f", invoiceTotal));
        }
    }

    private void printCountLine(List<Entity> list) {
        Map<EntityType, Integer> counts = entityService.countByType(list);
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        System.out.println(
                "Total: " + total
                        + " | EMPLOYEE: " + counts.getOrDefault(EntityType.EMPLOYEE, 0)
                        + " | VENDOR: " + counts.getOrDefault(EntityType.VENDOR, 0)
                        + " | INVOICE: " + counts.getOrDefault(EntityType.INVOICE, 0));
    }

    private void printInvoiceBlock(Invoice inv) {
        System.out.println("[INVOICE] " + inv.getId() + " - " + inv.getName());
        System.out.println(
                "Amount: " + String.format("%.2f", inv.getAmount())
                        + " | Date: " + inv.getInvoiceDate());
        System.out.println(
                "Approver ID: " + inv.getApproverId()
                        + " | Vendor ID: " + inv.getVendorId());
        System.out.println(
                "Risk: " + inv.getRiskScore() + " (" + inv.getRiskTier() + ")");
    }

    private void loadDemoData() {
        registerIfMissing(new Employee(
                "EMP-001", "B. Patel", 0,
                "Procurement", "Manager", "03AABCB1234H1Z5", "9876543210", "HDFC0011"));
        registerIfMissing(new Employee(
                "EMP-002", "R. Sharma", 0,
                "Finance", "Analyst", null, "9123456780", "ICIC0022"));

        registerIfMissing(new Vendor(
                "VEN-001", "Alpha Traders", 0,
                "Goods", "03AAACA1111A1Z1", "9000000001", "SBIN0001"));
        registerIfMissing(new Vendor(
                "VEN-002", "Beta Logistics", 0,
                "Transport", "03AAACB2222B1Z2", "9000000002", "SBIN0002"));
        registerIfMissing(new Vendor(
                "VEN-003", "Gamma Infra", 0,
                "Infra", "03AAACC3333C1Z3", "9000000003", "SBIN0003"));
        registerIfMissing(new Vendor(
                "VEN-004", "Apex Supplies", 0,
                "IT", "07AABCB1234H1Z9", "9876543210", "AXIS0099"));

        registerIfMissing(new Invoice(
                "INV-101", "IT Procurement Bill", 0,
                450000.0, "EMP-001", "VEN-004", LocalDate.of(2026, 11, 1)));
        registerIfMissing(new Invoice(
                "INV-102", "Supply Dispatch Bill", 0,
                120000.0, "EMP-002", "VEN-001", LocalDate.of(2026, 11, 5)));

        System.out.println("Demo dataset loaded.");
        if (auditService != null) {
            auditService.log("DEMO LOADED basic", "DEMO_BASIC");
        }
    }

    private void loadDemoPayments() {
        String[] loopVendors = { "VEN-001", "VEN-002", "VEN-003" };
        for (String vendorId : loopVendors) {
            if (findByIdFromAll(vendorId) == null) {
                System.out.println("import demo_extended.csv first");
                return;
            }
        }

        recordPaymentIfMissing("VEN-001", "VEN-002", 500000.0);
        recordPaymentIfMissing("VEN-002", "VEN-003", 490000.0);
        recordPaymentIfMissing("VEN-003", "VEN-001", 485000.0);

        System.out.println("Demo payments loaded.");
        if (auditService != null) {
            auditService.log("DEMO LOADED payments", "DEMO_PAYMENTS");
        }
    }

    private Entity findByIdFromAll(String id) {
        if (id == null) {
            return null;
        }
        String target = id.trim();
        for (Entity e : entityService.getAllEntities()) {
            if (target.equalsIgnoreCase(e.getId())) {
                return e;
            }
        }
        return null;
    }

    private void registerIfMissing(Entity e) {
        if (findByIdFromAll(e.getId()) == null) {
            entityService.registerEntity(e);
            if (e instanceof Invoice inv) {
                relationshipService.createInvoiceLinks(inv);
            }
        }
    }

    private void recordPaymentIfMissing(String srcVendorId, String tgtVendorId, double amount) {
        try {
            relationshipService.recordPayment(srcVendorId, tgtVendorId, amount);
        } catch (DuplicateRecordException | InvalidEntityException ignored) {
            // Skip if already recorded
        }
    }

    private LocalDate readLocalDate(String prompt) {
        while (true) {
            String raw = input.readNonBlank(prompt);
            try {
                return LocalDate.parse(raw);
            } catch (DateTimeParseException ex) {
                System.out.println("[Error] Invalid date format. Use YYYY-MM-DD.");
            }
        }
    }

    private EntityType promptEntityType() {
        EntityType[] values = EntityType.values();
        for (int i = 0; i < values.length; i++) {
            System.out.println((i + 1) + ". " + values[i]);
        }
        int idx = input.readInt("Choose type: ", 1, values.length);
        return values[idx - 1];
    }
}
