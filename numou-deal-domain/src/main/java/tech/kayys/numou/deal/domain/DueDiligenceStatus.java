package tech.kayys.numou.deal.domain;
public enum DueDiligenceStatus { OPEN, IN_PROGRESS, COMPLETED, CANCELLED;
    public boolean terminal() { return this == COMPLETED || this == CANCELLED; }
}