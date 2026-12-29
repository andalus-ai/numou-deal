package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.DealId;
import java.util.Objects;

public record IdempotencyReceipt(String fingerprint, DealId dealId) {
    public IdempotencyReceipt {
        if (fingerprint == null || fingerprint.isBlank()) throw new IllegalArgumentException("fingerprint is required");
        Objects.requireNonNull(dealId, "dealId");
    }
}