package ui;

import concurrency.ConcurrencyDemo;
import concurrency.QueueDemo;
import exception.CaseAlreadyActiveException;
import exception.InvalidEntityException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import model.AuditCase;
import model.CaseStatus;
import model.FraudType;
import service.CaseService;
import service.DetectionService;
import service.EntityService;
import util.ConsoleInput;
import util.IdGenerator;

public class CaseMenu {
    private final CaseService caseService;
    private final ConsoleInput consoleInput;
    private final IdGenerator idGenerator;
    private EntityService entityService;
    private DetectionService detectionService;

    public CaseMenu(CaseService caseService, ConsoleInput consoleInput) {
        this(caseService, consoleInput, new IdGenerator());
    }

    public CaseMenu(CaseService caseService, ConsoleInput consoleInput, IdGenerator idGenerator) {
        this.caseService = caseService;
        this.consoleInput = consoleInput;
        this.idGenerator = idGenerator != null ? idGenerator : new IdGenerator();
    }

    public CaseMenu(
            CaseService caseService,
            ConsoleInput consoleInput,
            EntityService entityService,
            DetectionService detectionService) {
        this(caseService, consoleInput, new IdGenerator());
        this.entityService = entityService;
        this.detectionService = detectionService;
    }

    public void setQueueDemoDependencies(EntityService entityService, DetectionService detectionService) {
        this.entityService = entityService;
        this.detectionService = detectionService;
    }

    public void show() {
        while (true) {
            System.out.println("\n--- Case & Concurrency Menu ---");
            System.out.println("1. Audit Cases (List, Open, View, Change Status)");
            System.out.println("2. Concurrency Demo");
            System.out.println("3. Queue Demo");
            System.out.println("0. Back");

            int choice = consoleInput.readInt("Choose an option: ", 0, 10);
            if (choice == 0) {
                return;
            }

            try {
                switch (choice) {
                    case 1 -> caseSubMenu();
                    case 2 -> ConcurrencyDemo.run();
                    case 3 -> runQueueDemo();
                    default -> System.out.println("Invalid option.");
                }
            } catch (Exception e) {
                String msg = e.getMessage();
                System.out.println(
                        "Unexpected error: " + (msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg));
            }
        }
    }

    private void runQueueDemo() {
        if (entityService == null || detectionService == null) {
            System.out.println("[Error] Queue Demo services are not configured.");
            return;
        }
        new QueueDemo(entityService, detectionService).run();
    }

    private void caseSubMenu() {
        while (true) {
            System.out.println("\n--- Audit Cases ---");
            System.out.println("1. List Cases");
            System.out.println("2. Open Case");
            System.out.println("3. View Case by ID");
            System.out.println("4. Change Case Status");
            System.out.println("0. Back");

            int choice = consoleInput.readInt("Choose an option: ", 0, 4);
            if (choice == 0) {
                return;
            }

            try {
                switch (choice) {
                    case 1 -> listCases();
                    case 2 -> openCase();
                    case 3 -> viewCase();
                    case 4 -> changeStatus();
                    default -> System.out.println("Invalid option.");
                }
            } catch (CaseAlreadyActiveException | InvalidEntityException | IllegalStateException e) {
                System.out.println(e.getMessage());
            } catch (Exception e) {
                String msg = e.getMessage();
                System.out.println(
                        "Unexpected error: " + (msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg));
            }
        }
    }

    private void listCases() {
        List<AuditCase> cases = caseService.findAllCases();
        if (cases.isEmpty()) {
            System.out.println("No audit cases found.");
            return;
        }
        for (AuditCase auditCase : cases) {
            System.out.println(auditCase);
        }
    }

    private void openCase() {
        String title = consoleInput.readNonBlank("Case title: ");
        FraudType[] fraudTypes = FraudType.values();
        for (int i = 0; i < fraudTypes.length; i++) {
            System.out.println((i + 1) + ". " + fraudTypes[i]);
        }
        FraudType fraudType = fraudTypes[consoleInput.readInt("Select fraud type: ", 1, fraudTypes.length) - 1];

        int count = consoleInput.readInt("How many entity IDs to include: ", 1, 50);
        List<String> entityIds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            entityIds.add(consoleInput.readNonBlank("Entity ID " + (i + 1) + ": "));
        }

        String caseId = idGenerator.nextCaseId();
        AuditCase created = caseService.openCase(caseId, title, fraudType, entityIds);
        System.out.println("Opened case: " + created);
    }

    private void viewCase() {
        String caseId = consoleInput.readNonBlank("Case ID: ");
        Optional<AuditCase> found = caseService.findCaseById(caseId);
        if (found.isEmpty()) {
            System.out.println("Case " + caseId.trim().toUpperCase() + " not found");
        } else {
            System.out.println(found.get());
        }
    }

    private void changeStatus() {
        String caseId = consoleInput.readNonBlank("Case ID: ");
        CaseStatus[] statuses = CaseStatus.values();
        for (int i = 0; i < statuses.length; i++) {
            System.out.println((i + 1) + ". " + statuses[i]);
        }
        CaseStatus nextStatus = statuses[consoleInput.readInt("New status: ", 1, statuses.length) - 1];

        caseService.updateCaseStatus(caseId, nextStatus);
        caseService.findCaseById(caseId).ifPresent(updated -> System.out.println("Updated case: " + updated));
    }
}