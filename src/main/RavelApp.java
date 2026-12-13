package main;

import dao.AuditLogDAO;
import dao.CaseDAO;
import dao.EntityDAO;
import dao.RelationshipDAO;
import database.DBConnection;
import fileio.CsvImporter;
import java.sql.Connection;
import java.sql.SQLException;
import rules.SharedBankRule;
import rules.SharedGstRule;
import rules.SharedPhoneRule;
import service.AuditService;
import service.CaseService;
import service.DetectionService;
import service.EntityService;
import service.GraphService;
import service.RelationshipService;
import service.ReportService;
import ui.CaseMenu;
import ui.EntityMenu;
import ui.GraphMenu;
import ui.ImportExportMenu;
import ui.RelationshipMenu;
import ui.ReportMenu;
import util.ConsoleInput;
import util.IdGenerator;

public class RavelApp {

    public static void main(String[] args) {
        ConsoleInput consoleInput = new ConsoleInput();
        IdGenerator idGenerator = new IdGenerator();

        EntityDAO entityDAO = new EntityDAO();
        CaseDAO caseDAO = new CaseDAO();
        RelationshipDAO relationshipDAO = new RelationshipDAO();
        AuditLogDAO auditLogDAO = new AuditLogDAO();

        boolean dbAvailable = verifyDatabaseConnection();
        StorageMode mode = chooseMode(dbAvailable, consoleInput);

        System.out.println("\n[Storage Mode: " + mode + "]");
        if (mode == StorageMode.MEMORY) {
            System.out.println(
                    "Warning: Running in MEMORY mode. Data is temporary and will be lost when the program exits.");
        } else if (dbAvailable) {
            try {
                idGenerator.initLinkCounter(relationshipDAO.findMaxLinkNumber());
                idGenerator.initCaseCounter(caseDAO.findMaxCaseNumber());
            } catch (RuntimeException e) {
                System.out.println("Startup notice: Unable to initialize counters (" + e.getMessage() + ").");
            }
        }

        AuditService auditService = (mode == StorageMode.MEMORY)
                ? new AuditService()
                : new AuditService(auditLogDAO);
        auditService.setOnWarning(msg -> System.out.println("[Audit Warning] " + msg));

        RelationshipService relationshipService = new RelationshipService(
                relationshipDAO, entityDAO, auditLogDAO, idGenerator);
        EntityService entityService = new EntityService(entityDAO, caseDAO, relationshipService);
        CaseService caseService = new CaseService(caseDAO, entityDAO);
        DetectionService detectionService = new DetectionService(relationshipService, idGenerator);
        GraphService graphService = new GraphService(relationshipService);
        ReportService reportService = new ReportService(entityService);

        relationshipService.setAuditService(auditService);
        entityService.setAuditService(auditService);
        caseService.setAuditService(auditService);
        detectionService.setAuditService(auditService);

        detectionService.addRule(new SharedBankRule());
        detectionService.addRule(new SharedGstRule());
        detectionService.addRule(new SharedPhoneRule());

        runMenu(
                entityService,
                caseService,
                relationshipService,
                detectionService,
                graphService,
                reportService,
                auditService,
                idGenerator,
                consoleInput);
    }

    private static StorageMode chooseMode(boolean dbAvailable, ConsoleInput consoleInput) {
        if (dbAvailable) {
            return StorageMode.MYSQL;
        }
        boolean useMemory = consoleInput.readYesNo(
                "Database is unavailable. Switch to MEMORY mode for this session (data lost on exit)?");
        if (useMemory) {
            return StorageMode.MEMORY;
        }
        System.out.println(
                "Warning: Staying in MYSQL mode while database is unreachable. DB operations may fail until connection is restored.");
        return StorageMode.MYSQL;
    }

    private static boolean verifyDatabaseConnection() {
        try (Connection conn = DBConnection.get()) {
            return conn != null && !conn.isClosed();
        } catch (SQLException e) {
            System.out.println("Database connection unavailable: " + e.getMessage());
            return false;
        }
    }

    private static void runMenu(
            EntityService entityService,
            CaseService caseService,
            RelationshipService relationshipService,
            DetectionService detectionService,
            GraphService graphService,
            ReportService reportService,
            AuditService auditService,
            IdGenerator idGenerator,
            ConsoleInput consoleInput) {
        CsvImporter csvImporter = new CsvImporter(entityService);

        EntityMenu entityMenu = new EntityMenu(
                entityService, relationshipService, consoleInput, auditService);
        RelationshipMenu relationshipMenu = new RelationshipMenu(
                relationshipService, entityService, consoleInput);
        GraphMenu graphMenu = new GraphMenu(
                detectionService, graphService, relationshipService, entityService, consoleInput);
        CaseMenu caseMenu = new CaseMenu(caseService, consoleInput, idGenerator);
        caseMenu.setQueueDemoDependencies(entityService, detectionService);
        ReportMenu reportMenu = new ReportMenu(reportService, entityService, auditService, consoleInput);
        ImportExportMenu importExportMenu = new ImportExportMenu(
                csvImporter, entityService, auditService, consoleInput);

        while (true) {
            System.out.println("\n=== RAVEL FORENSIC CONSOLE ===");
            System.out.println("1. Entity Management");
            System.out.println("2. Relationship Management");
            System.out.println("3. Detection & Graph Analysis (BFS / DFS / Payments)");
            System.out.println("4. Case Management & Concurrency / Queue Demos");
            System.out.println("5. Reports & Risk Analysis");
            System.out.println("6. Import / Export CSV");
            System.out.println("0. Exit");

            int choice = consoleInput.readInt("Choose an option: ", 0, 6);
            if (choice == 0) {
                System.out.println("Exiting Ravel Forensic Console.");
                return;
            }

            try {
                switch (choice) {
                    case 1 -> entityMenu.show();
                    case 2 -> relationshipMenu.show();
                    case 3 -> graphMenu.show();
                    case 4 -> caseMenu.show();
                    case 5 -> reportMenu.show();
                    case 6 -> importExportMenu.show();
                    default -> System.out.println("Invalid option.");
                }
            } catch (RuntimeException e) {
                System.out.println("Unexpected error: " + e.getMessage());
            }
        }
    }
}
