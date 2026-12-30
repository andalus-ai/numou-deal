package tech.kayys.numou.deal.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** A leased outbox record. The payload is the canonical JSON representation stored by PostgreSQL. */
public record OutboxDelivery(UUID eventId, UUID tenantId, String eventType, int schemaVersion,
        UUID dealId, String resourceType, UUID resourceId, long resourceRevision,
        Instant occurredAt, String payload, int attempts, UUID leaseOwner, UUID leaseToken, Instant leaseUntil) {
    public OutboxDelivery {
        Objects.requireNonNull(eventId); Objects.requireNonNull(tenantId);
        Objects.requireNonNull(eventType); Objects.requireNonNull(dealId);
        Objects.requireNonNull(resourceType); Objects.requireNonNull(resourceId);
        Objects.requireNonNull(occurredAt); Objects.requireNonNull(payload);
        Objects.requireNonNull(leaseOwner); Objects.requireNonNull(leaseToken); Objects.requireNonNull(leaseUntil);
        if (schemaVersion < 1 || resourceRevision < 0 || attempts < 1)
            throw new IllegalArgumentException("Invalid outbox delivery metadata");
    }
}
