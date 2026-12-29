package tech.kayys.numou.deal.application;

import java.util.Objects;
import java.util.UUID;

/** Typed idempotency result reference for negotiation resources, independent of Deal receipts. */
public record NegotiationCommandReceipt(String fingerprint, String resourceType,
                                        UUID resourceId, UUID dealId) {
    public NegotiationCommandReceipt {
        if (fingerprint == null || fingerprint.isBlank()) throw new IllegalArgumentException("fingerprint is required");
        if (resourceType == null || resourceType.isBlank()) throw new IllegalArgumentException("resourceType is required");
        Objects.requireNonNull(resourceId, "resourceId");
        Objects.requireNonNull(dealId, "dealId");
    }
}
