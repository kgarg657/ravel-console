package ui;

import fileio.CsvExporter;
import fileio.CsvImporter;
import fileio.ImportSummary;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Objects;
import model.AuditLog;
import model.Entity;
import service.AuditService;
import service.EntityService;
import util.ConsoleInput;

public class ImportExportMenu {
    private static final Path WATCHLIST_OUTPUT_PATH = Paths.get("data", "output", "risk_watchlist.csv");
    private static final Path AUDIT_LOG_OUTPUT_PATH = Paths.get("data", "output", "audit_log.csv");

    private final CsvImporter csvImporter;
    private final EntityService entityService;
    private final AuditService auditService;
    private final ConsoleInput input;

    public ImportExportMenu(
            CsvImporter csvImporter,
            EntityService entityService,
            AuditService auditService,
            ConsoleInput input) {
        this.csvImporter = Objects.requireNonNull(csvImporter, "CsvImporter cannot be null.");
        this.entityService = Objects.requireNonNull(entityService, "EntityService cannot be null.");
        this.auditService = auditService;
        this.input = Objects.requireNonNull(input, "ConsoleInput cannot be null.");
    }

    public void show() {
        while (true) {
            System.out.println("\n--- Import / Export CSV ---");
            System.out.println("1. Import entities from CSV");
            System.out.println("2. Export risk watchlist");
            System.out.println("3. Export audit log");
            System.out.println("0. Back");

            int choice = input.readInt("Choose an option: ", 0, 3);
            if (choice == 0) {
                return;
            }

            try {
                switch (choice) {
                    case 1 -> importEntities();
                    case 2 -> exportWatchlist();
                    case 3 -> exportAuditLog();
                    default -> System.out.println("Choose 1-3 or 0 to go back.");
                }
            } catch (Exception ex) {
                String msg = ex.getMessage();
                System.out.println(
                        "Unexpected error: " + (msg == null || msg.isBlank() ? ex.getClass().getSimpleName() : msg));
            }
        }
    }

    public void importEntities() {
        String rawPath = input.readNonBlank("Enter CSV file path (e.g., data/entities_sample.csv): ");
        Path filePath = Paths.get(rawPath);

        try {
            ImportSummary summary = csvImporter.importFile(filePath);
            String displayPath = normalizePathDisplay(filePath);
            String fileName = filePath.getFileName() != null ? filePath.getFileName().toString() : displayPath;

            System.out.println("Import file: " + displayPath);
            System.out.println("Imported: " + summary.getImported());
            System.out.println("Skipped : " + summary.getSkipped());
            System.out.println("Rejected: " + summary.getRejected().size());
            for (ImportSummary.RowError error : summary.getRejected()) {
                if (error.lineNumber() > 0) {
                    System.out.println("Line " + error.lineNumber() + ": " + error.message());
                } else {
                    System.out.println(error.message());
                }
            }

            if (auditService != null) {
                String action = "IMPORT " + fileName + " "
                        + summary.getImported() + "/"
                        + summary.getSkipped() + "/"
                        + summary.getRejected().size();
                auditService.log(action, fileName);
            }
        } catch (IOException ex) {
            System.out.println("Cannot read file: " + rawPath);
        }
    }

    public void exportWatchlist() {
        try {
            List<Entity> allEntities = entityService.getAllEntities();
            int count = CsvExporter.exportWatchlist(allEntities, WATCHLIST_OUTPUT_PATH);
            String displayPath = normalizePathDisplay(WATCHLIST_OUTPUT_PATH);
            System.out.println("Exported " + count + " rows to " + displayPath);

            if (auditService != null) {
                auditService.log("EXPORT risk_watchlist.csv", displayPath);
            }
        } catch (IOException ex) {
            System.out.println("Cannot write file");
        }
    }

    public void exportAuditLog() {
        try {
            List<AuditLog> rows = (auditService != null) ? auditService.findAllNewestFirst() : List.of();
            int count = CsvExporter.exportAuditLog(rows, AUDIT_LOG_OUTPUT_PATH);
            String displayPath = normalizePathDisplay(AUDIT_LOG_OUTPUT_PATH);
            System.out.println("Exported " + count + " rows to " + displayPath);

            if (auditService != null) {
                auditService.log("EXPORT audit_log.csv", displayPath);
            }
        } catch (IOException ex) {
            System.out.println("Cannot write file");
        }
    }

    private String normalizePathDisplay(Path path) {
        return path.toString().replace('\\', '/');
    }
}