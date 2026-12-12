package service;

import dao.AuditLogDAO;
import database.DBConnection;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import model.AuditLog;

public class AuditService {
    private static final int MAX_ACTION_LENGTH = 100;
    private static final int MAX_TARGET_LENGTH = 64;

    private final AuditLogDAO dao;
    private final List<AuditLog> memoryLogs = new ArrayList<>();
    private final AtomicLong memorySeq = new AtomicLong(1L);
    private Consumer<String> onWarning;

    public AuditService() {
        this.dao = null;
    }

    public AuditService(AuditLogDAO dao) {
        this.dao = dao;
    }

    public void setOnWarning(Consumer<String> handler) {
        this.onWarning = handler;
    }

    public void log(String action, String targetId) {
        String safeAction = trimToMax(action, MAX_ACTION_LENGTH);
        String safeTarget = trimToMax(targetId, MAX_TARGET_LENGTH);

        try {
            if (dao != null) {
                try (Connection conn = DBConnection.get()) {
                    dao.insert(conn, safeAction, safeTarget);
                }
            } else {
                long id = memorySeq.getAndIncrement();
                LocalDateTime now = LocalDateTime.now();
                synchronized (memoryLogs) {
                    memoryLogs.add(new AuditLog(id, safeAction, safeTarget, now));
                }
            }
        } catch (SQLException | RuntimeException ex) {
            warn("Audit log failed for [" + safeAction + "] on [" + safeTarget + "]: " + ex.getMessage());
        }
    }

    public List<AuditLog> findAllNewestFirst() {
        List<AuditLog> rows;
        if (dao != null) {
            List<AuditLog> fromDb = dao.findAll();
            rows = fromDb == null ? new ArrayList<>() : new ArrayList<>(fromDb);
        } else {
            synchronized (memoryLogs) {
                rows = new ArrayList<>(memoryLogs);
            }
        }

        rows.sort(Comparator.comparingLong(AuditLog::getLogId).reversed());
        return rows;
    }

    private String trimToMax(String value, int maxLen) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLen) {
            return trimmed;
        }
        return trimmed.substring(0, maxLen);
    }

    private void warn(String message) {
        if (onWarning != null) {
            onWarning.accept(message);
        }
    }
}
