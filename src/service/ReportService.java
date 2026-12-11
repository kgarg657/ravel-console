package service;

import exception.InvalidEntityException;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import model.ConcentrationFlag;
import model.Entity;
import model.Invoice;

public class ReportService {
    public static final int MIN_INVOICES_AUTO = 8;
    public static final int MIN_SHARE_PERCENT = 75;
    public static final int MIN_LARGE_BY_APPROVER = 2;

    private final EntityService entityService;

    public ReportService(EntityService entityService) {
        this.entityService = entityService;
    }

    public List<Entity> top5() {
        if (entityService == null || entityService.getAllEntities() == null) {
            return Collections.emptyList();
        }
        return entityService.getAllEntities().stream()
                .filter(e -> e != null)
                .sorted(Comparator.comparingInt(Entity::getRiskScore).reversed()
                        .thenComparing(Entity::getName, Comparator.nullsLast(String::compareToIgnoreCase)))
                .limit(5)
                .collect(Collectors.toList());
    }

    public List<ConcentrationFlag> approvalConcentration() {
        List<Invoice> invoices = getValidInvoices();
        if (invoices.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, List<Invoice>> byVendor = invoices.stream()
                .collect(Collectors.groupingBy(Invoice::getVendorId));

        return byVendor.entrySet().stream()
                .filter(entry -> entry.getValue().size() > MIN_INVOICES_AUTO)
                .flatMap(entry -> {
                    String vendorId = entry.getKey();
                    List<Invoice> vendorInvoices = entry.getValue();
                    long totalInvoices = vendorInvoices.size();
                    long vendorTotalPaise = sumPaise(vendorInvoices);
                    long distinctApprovers = countDistinctApprovers(vendorInvoices);

                    Map<String, Long> countByApprover = vendorInvoices.stream()
                            .collect(Collectors.groupingBy(
                                    Invoice::getApproverId,
                                    Collectors.counting()));

                    return countByApprover.entrySet().stream()
                            .filter(appEntry -> appEntry.getValue() * 100L > totalInvoices * MIN_SHARE_PERCENT)
                            .map(appEntry -> {
                                String approverId = appEntry.getKey();
                                long matchCount = appEntry.getValue();
                                long matchPaise = sumPaiseForApprover(vendorInvoices, approverId);
                                double percent = (matchCount * 100.0) / totalInvoices;

                                return new ConcentrationFlag(
                                        vendorId,
                                        approverId,
                                        matchCount,
                                        fromPaise(matchPaise),
                                        fromPaise(vendorTotalPaise),
                                        percent,
                                        matchCount,
                                        distinctApprovers);
                            });
                })
                .sorted(flagComparator())
                .collect(Collectors.toList());
    }

    public List<ConcentrationFlag> largeInvoiceConcentration(double minAmount) {
        if (minAmount <= 0) {
            throw new InvalidEntityException("Amount must be greater than 0.");
        }

        List<Invoice> invoices = getValidInvoices();
        if (invoices.isEmpty()) {
            return Collections.emptyList();
        }

        final long thresholdPaise = toPaise(minAmount);

        Map<String, List<Invoice>> byVendor = invoices.stream()
                .collect(Collectors.groupingBy(Invoice::getVendorId));

        return byVendor.entrySet().stream()
                .flatMap(entry -> {
                    String vendorId = entry.getKey();
                    List<Invoice> vendorInvoices = entry.getValue();
                    long vendorTotalPaise = sumPaise(vendorInvoices);
                    if (vendorTotalPaise <= 0) {
                        return Stream.empty();
                    }
                    long distinctApprovers = countDistinctApprovers(vendorInvoices);

                    Map<String, List<Invoice>> largeByApprover = vendorInvoices.stream()
                            .filter(inv -> toPaise(inv.getAmount()) >= thresholdPaise)
                            .collect(Collectors.groupingBy(Invoice::getApproverId));

                    return largeByApprover.entrySet().stream()
                            .filter(appEntry -> {
                                long largeCount = appEntry.getValue().size();
                                long largePaise = sumPaise(appEntry.getValue());
                                return largeCount >= MIN_LARGE_BY_APPROVER
                                        && largePaise * 100L > vendorTotalPaise * MIN_SHARE_PERCENT;
                            })
                            .map(appEntry -> {
                                String approverId = appEntry.getKey();
                                List<Invoice> largeInvoices = appEntry.getValue();
                                long largeCount = largeInvoices.size();
                                long largePaise = sumPaise(largeInvoices);
                                double percent = (largePaise * 100.0) / vendorTotalPaise;
                                long approverTotalInvoices = vendorInvoices.stream()
                                        .filter(inv -> approverId.equals(inv.getApproverId()))
                                        .count();

                                return new ConcentrationFlag(
                                        vendorId,
                                        approverId,
                                        largeCount,
                                        fromPaise(largePaise),
                                        fromPaise(vendorTotalPaise),
                                        percent,
                                        approverTotalInvoices,
                                        distinctApprovers);
                            });
                })
                .sorted(flagComparator())
                .collect(Collectors.toList());
    }

    private List<Invoice> getValidInvoices() {
        if (entityService == null || entityService.getAllEntities() == null) {
            return Collections.emptyList();
        }
        return entityService.getAllEntities().stream()
                .filter(e -> e instanceof Invoice)
                .map(e -> (Invoice) e)
                .filter(inv -> inv.getApproverId() != null && !inv.getApproverId().isBlank()
                        && inv.getVendorId() != null && !inv.getVendorId().isBlank())
                .collect(Collectors.toList());
    }

    private long countDistinctApprovers(List<Invoice> vendorInvoices) {
        return vendorInvoices.stream()
                .map(Invoice::getApproverId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .count();
    }

    private long sumPaiseForApprover(List<Invoice> vendorInvoices, String approverId) {
        return vendorInvoices.stream()
                .filter(inv -> approverId.equals(inv.getApproverId()))
                .mapToLong(inv -> toPaise(inv.getAmount()))
                .sum();
    }

    private long sumPaise(List<Invoice> list) {
        return list.stream()
                .mapToLong(inv -> toPaise(inv.getAmount()))
                .sum();
    }

    private long toPaise(double amount) {
        return Math.round(amount * 100.0);
    }

    private double fromPaise(long paise) {
        return paise / 100.0;
    }

    private Comparator<ConcentrationFlag> flagComparator() {
        return Comparator.comparingDouble(ConcentrationFlag::percent).reversed()
                .thenComparingDouble(ConcentrationFlag::matchAmount).reversed()
                .thenComparing(ConcentrationFlag::vendorId, Comparator.nullsLast(String::compareToIgnoreCase));
    }
}
