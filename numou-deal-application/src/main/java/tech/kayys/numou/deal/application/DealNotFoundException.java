package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.DealId;

public final class DealNotFoundException extends RuntimeException {
    public DealNotFoundException(DealId id) { super("Deal not found: " + id.value()); }
}