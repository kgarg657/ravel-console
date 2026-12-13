package fileio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ImportSummary {
    public record RowError(int lineNumber, String message) {
    }

    private int imported;
    private int skipped;
    private final List<RowError> rejected = new ArrayList<>();

    public void addImported() {
        imported++;
    }

    public void addSkipped() {
        skipped++;
    }

    public void addRejected(int lineNumber, String message) {
        rejected.add(new RowError(lineNumber, message));
    }

    public int getImported() {
        return imported;
    }

    public int getSkipped() {
        return skipped;
    }

    public List<RowError> getRejected() {
        return Collections.unmodifiableList(rejected);
    }
}