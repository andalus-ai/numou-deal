package tech.kayys.numou.deal.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A leased, versioned event delivery. The payload is the canonical JSON body;
 * envelope metadata remains explicit so transport adapters never need to
 * reinterpret business payload fields as security or tracing context.
 */
public record OutboxDelivery(
        UUID eventId,
        UUID tenantId,
        String eventType,
        int schemaVersion,
        UUID actorId,
        UUID actorPartyId,
        String correlationId,
        String causationId,
        UUID dealId,
        String resourceType,
        UUID resourceId,
        long resourceRevision,
        Instant occurredAt,
        String payload,
        int attempts,
        UUID leaseOwner,
        UUID leaseToken,
        Instant leaseUntil) {
    public OutboxDelivery {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(actorPartyId, "actorPartyId");
        Objects.requireNonNull(correlationId, "correlationId");
        Objects.requireNonNull(dealId, "dealId");
        Objects.requireNonNull(resourceType, "resourceType");
        Objects.requireNonNull(resourceId, "resourceId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(leaseOwner, "leaseOwner");
        Objects.requireNonNull(leaseToken, "leaseToken");
        Objects.requireNonNull(leaseUntil, "leaseUntil");
        if (schemaVersion < 1 || resourceRevision < 0 || attempts < 1) {
            throw new IllegalArgumentException("Invalid outbox delivery metadata");
        }
    }
}
