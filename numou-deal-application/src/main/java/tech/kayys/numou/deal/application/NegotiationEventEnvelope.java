package tech.kayys.numou.deal.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Versioned event metadata for proposal/round/issue resources.
 * resourceRevision is deliberately distinct from the Deal aggregate revision.
 */
public record NegotiationEventEnvelope(UUID eventId, String eventType, int schemaVersion,
        UUID tenantId, UUID actorId, UUID actorPartyId, String correlationId, String causationId,
        UUID dealId, String resourceType, UUID resourceId, long resourceRevision, Instant occurredAt,
        NegotiationEventData data) {
    public NegotiationEventEnvelope {
        Objects.requireNonNull(eventId); Objects.requireNonNull(eventType);
        Objects.requireNonNull(tenantId); Objects.requireNonNull(actorId); Objects.requireNonNull(actorPartyId);
        Objects.requireNonNull(correlationId); Objects.requireNonNull(dealId);
        Objects.requireNonNull(resourceType); Objects.requireNonNull(resourceId); Objects.requireNonNull(occurredAt);
        Objects.requireNonNull(data);
        if (schemaVersion < 1 || resourceRevision < 1) throw new IllegalArgumentException("Invalid event schema/resource revision");
        if (!("PROPOSAL".equals(resourceType) && data instanceof ProposalEventData)
                && !("ROUND".equals(resourceType) && data instanceof NegotiationRoundEventData)) {
            throw new IllegalArgumentException("Event data does not match negotiation resource type");
        }
    }
}
