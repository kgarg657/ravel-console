package model;

public record ConcentrationFlag(
        String vendorId,
        String approverId,
        long matchCount,
        double matchAmount,
        double vendorAmount,
        double percent,
        long approverInvoices,
        long distinctApprovers
) {
}
