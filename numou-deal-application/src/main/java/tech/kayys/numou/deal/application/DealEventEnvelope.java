package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.DealId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record DealEventEnvelope(UUID eventId, String eventType, int schemaVersion,
                                UUID tenantId, UUID actorId, UUID actorPartyId,
                                String correlationId, String causationId, DealId aggregateId,
                                long aggregateRevision, Instant occurredAt, DealEventData data) {
    public DealEventEnvelope {
        Objects.requireNonNull(eventId); Objects.requireNonNull(eventType);
        Objects.requireNonNull(tenantId); Objects.requireNonNull(actorId); Objects.requireNonNull(actorPartyId);
        Objects.requireNonNull(correlationId); Objects.requireNonNull(aggregateId);
        Objects.requireNonNull(occurredAt); Objects.requireNonNull(data);
        if (schemaVersion < 2 || aggregateRevision < 0) throw new IllegalArgumentException("Invalid event version/revision");
    }
}