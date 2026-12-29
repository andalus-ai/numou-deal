package tech.kayys.numou.deal.domain;
public enum DealStatus {
    DRAFT, INITIATED, INVITING, DISCOVERY, DUE_DILIGENCE, NEGOTIATION,
    AGREEMENT_PENDING, FORMATION_PENDING, FORMED, HANDOFF_COMPLETED,
    REJECTED, WITHDRAWN, EXPIRED, CANCELLED, UNSUCCESSFUL;
    public boolean terminal() {
        return switch (this) {
            case HANDOFF_COMPLETED, REJECTED, WITHDRAWN, EXPIRED, CANCELLED, UNSUCCESSFUL -> true;
            default -> false;
        };
    }
}