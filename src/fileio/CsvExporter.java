package fileio;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import model.AuditLog;
import model.Entity;

public class CsvExporter {
    private static final int WATCHLIST_MIN_RISK_SCORE = 40;

    private CsvExporter() {
    }

    public static <T> int export(
            Path file,
            String[] header,
            Collection<? extends T> items,
            Function<? super T, String[]> toRow) throws IOException {
        Objects.requireNonNull(file, "Export file path cannot be null.");
        Objects.requireNonNull(toRow, "Row mapper function cannot be null.");

        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        int writtenCount = 0;
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            if (header != null && header.length > 0) {
                writer.write(formatCsvLine(header));
                writer.newLine();
            }

            if (items != null) {
                for (T item : items) {
                    if (item == null) {
                        continue;
                    }
                    String[] row = toRow.apply(item);
                    if (row != null) {
                        writer.write(formatCsvLine(row));
                        writer.newLine();
                        writtenCount++;
                    }
                }
            }
        }
        return writtenCount;
    }

    public static int exportWatchlist(List<Entity> all, Path file) throws IOException {
        String[] header = {"id", "type", "name", "risk_score", "risk_tier"};
        List<Entity> watchlist = (all == null)
                ? List.of()
                : all.stream()
                        .filter(Objects::nonNull)
                        .filter(e -> e.getRiskScore() >= WATCHLIST_MIN_RISK_SCORE)
                        .sorted(Comparator.comparingInt(Entity::getRiskScore).reversed()
                                .thenComparing(Entity::getName, Comparator.nullsLast(String::compareToIgnoreCase)))
                        .collect(Collectors.toList());

        return export(file, header, watchlist, e -> new String[]{
                safeStr(e.getId()),
                e.getType() != null ? e.getType().name() : "",
                safeStr(e.getName()),
                String.valueOf(e.getRiskScore()),
                safeStr(e.getRiskTier())
        });
    }

    public static int exportAuditLog(List<AuditLog> rows, Path file) throws IOException {
        String[] header = {"log_id", "action", "target_id", "created_at"};
        List<AuditLog> safeRows = (rows == null)
                ? List.of()
                : rows.stream().filter(Objects::nonNull).collect(Collectors.toList());

        return export(file, header, safeRows, log -> new String[]{
                String.valueOf(log.getLogId()),
                safeStr(log.getAction()),
                safeStr(log.getTargetId()),
                log.getTimestamp() != null ? log.getTimestamp().toString() : ""
        });
    }

    private static String formatCsvLine(String[] fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsvField(fields[i]));
        }
        return sb.toString();
    }

    private static String escapeCsvField(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String safeStr(String value) {
        return value == null ? "" : value;
    }
}
