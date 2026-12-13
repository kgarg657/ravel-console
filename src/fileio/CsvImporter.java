package fileio;

import exception.DuplicateRecordException;
import exception.InvalidEntityException;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import model.Employee;
import model.Entity;
import model.EntityType;
import model.Invoice;
import model.Vendor;
import service.EntityService;

public class CsvImporter {
    private static final int INITIAL_RISK_SCORE = 0;

    private record ParsedRow(int lineNumber, EntityType type, String[] fields) {
    }

    private final EntityService entityService;

    public CsvImporter(EntityService entityService) {
        this.entityService = Objects.requireNonNull(entityService, "EntityService cannot be null.");
    }

    public ImportSummary importFile(Path file) throws IOException {
        Objects.requireNonNull(file, "Import file path cannot be null.");
        ImportSummary summary = new ImportSummary();

        List<ParsedRow> validRows = new ArrayList<>();

        int lineNumber = 0;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String rawLine;
            while ((rawLine = reader.readLine()) != null) {
                lineNumber++;
                String trimmed = rawLine.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }

                String[] fields;
                try {
                    fields = splitLine(rawLine);
                } catch (IllegalArgumentException ex) {
                    summary.addRejected(lineNumber, ex.getMessage());
                    continue;
                }

                if (fields.length == 0) {
                    continue;
                }

                String typeToken = fields[0].trim().toUpperCase();
                EntityType type;
                try {
                    type = EntityType.valueOf(typeToken);
                } catch (IllegalArgumentException ex) {
                    summary.addRejected(lineNumber, "Unknown entity type: " + fields[0].trim());
                    continue;
                }

                int expectedCols = expectedColumnCount(type);
                if (fields.length != expectedCols) {
                    summary.addRejected(
                            lineNumber,
                            "Expected " + expectedCols + " columns, found " + fields.length + ".");
                    continue;
                }

                validRows.add(new ParsedRow(lineNumber, type, fields));
            }
        }

        // Stable order: EMPLOYEE -> VENDOR -> INVOICE
        List<ParsedRow> orderedRows = new ArrayList<>(validRows.size());
        EntityType[] order = new EntityType[] {
                EntityType.EMPLOYEE, EntityType.VENDOR, EntityType.INVOICE
        };
        for (EntityType orderType : order) {
            for (ParsedRow row : validRows) {
                if (row.type() == orderType) {
                    orderedRows.add(row);
                }
            }
        }

        for (ParsedRow row : orderedRows) {
            try {
                Entity entity = buildEntity(row.fields());
                if (entity instanceof Invoice) {
                    entityService.registerInvoice((Invoice) entity);
                } else {
                    entityService.registerEntity(entity);
                }
                summary.addImported();
            } catch (DuplicateRecordException ex) {
                summary.addSkipped();
            } catch (InvalidEntityException | NumberFormatException
                    | DateTimeParseException | IllegalStateException ex) {
                summary.addRejected(row.lineNumber(), ex.getMessage());
            }
        }

        return summary;
    }

    public String[] splitLine(String line) {
        List<String> tokens = new ArrayList<>();
        if (line == null) {
            return new String[0];
        }

        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (ch == ',' && !inQuotes) {
                tokens.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }

        if (inQuotes) {
            throw new IllegalArgumentException("Unclosed quoted field in CSV line.");
        }

        tokens.add(current.toString().trim());
        return tokens.toArray(new String[0]);
    }

    public Entity buildEntity(String[] cols) {
        if (cols == null || cols.length == 0) {
            throw new InvalidEntityException("Missing CSV columns.");
        }

        String typeRaw = cols[0].trim().toUpperCase();
        EntityType type;
        try {
            type = EntityType.valueOf(typeRaw);
        } catch (IllegalArgumentException ex) {
            throw new InvalidEntityException("Unknown entity type: " + cols[0].trim());
        }

        int expected = expectedColumnCount(type);
        if (cols.length != expected) {
            throw new InvalidEntityException(
                    "Expected " + expected + " columns, found " + cols.length + ".");
        }

        if (type == EntityType.EMPLOYEE) {
            // EMPLOYEE, id, name, department, role, gst, phone, bank (8 cols)
            String id = cols[1].trim();
            String name = cols[2].trim();
            String department = cols[3].trim();
            String role = cols[4].trim();
            String gst = cols[5].trim().isEmpty() ? null : cols[5].trim();
            String phone = cols[6].trim();
            String bank = cols[7].trim();
            return new Employee(id, name, INITIAL_RISK_SCORE, department, role, gst, phone, bank);
        }

        if (type == EntityType.VENDOR) {
            // VENDOR, id, name, category, gst, phone, bank (7 cols)
            String id = cols[1].trim();
            String name = cols[2].trim();
            String category = cols[3].trim();
            String gst = cols[4].trim();
            String phone = cols[5].trim();
            String bank = cols[6].trim();
            return new Vendor(id, name, INITIAL_RISK_SCORE, category, gst, phone, bank);
        }

        if (type == EntityType.INVOICE) {
            // INVOICE, id, name, amount, approverId, vendorId, date (7 cols, blank date =
            // today)
            String id = cols[1].trim();
            String name = cols[2].trim();
            double amount;
            try {
                amount = Double.parseDouble(cols[3].trim());
            } catch (NumberFormatException ex) {
                throw new NumberFormatException("Invalid invoice amount: " + cols[3].trim());
            }
            String approverId = cols[4].trim();
            String vendorId = cols[5].trim();
            String dateRaw = cols[6].trim();
            LocalDate invoiceDate;
            if (dateRaw.isEmpty()) {
                invoiceDate = LocalDate.now();
            } else {
                try {
                    invoiceDate = LocalDate.parse(dateRaw);
                } catch (DateTimeParseException ex) {
                    throw new DateTimeParseException(
                            "Invalid invoice date (expected YYYY-MM-DD): " + dateRaw,
                            dateRaw,
                            0);
                }
            }
            return new Invoice(id, name, INITIAL_RISK_SCORE, amount, approverId, vendorId, invoiceDate);
        }

        throw new InvalidEntityException("Unsupported entity type: " + type);
    }

    private int expectedColumnCount(EntityType type) {
        if (type == EntityType.EMPLOYEE) {
            return 8;
        }
        if (type == EntityType.VENDOR || type == EntityType.INVOICE) {
            return 7;
        }
        throw new InvalidEntityException("Unsupported entity type: " + type);
    }
}