package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.DueDiligenceEventData;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
public record DueDiligenceEventEnvelope(UUID eventId, String eventType, int schemaVersion,
        UUID tenantId, UUID actorId, UUID actorPartyId, String correlationId, String causationId,
        UUID dealId, UUID caseId, long resourceRevision, Instant occurredAt,
        DueDiligenceEventData data) {
    public DueDiligenceEventEnvelope {
        Objects.requireNonNull(eventId); Objects.requireNonNull(eventType); Objects.requireNonNull(tenantId);
        Objects.requireNonNull(actorId); Objects.requireNonNull(actorPartyId); Objects.requireNonNull(correlationId);
        Objects.requireNonNull(dealId); Objects.requireNonNull(caseId); Objects.requireNonNull(occurredAt);
        Objects.requireNonNull(data);
        if(schemaVersion<1||resourceRevision<0)throw new IllegalArgumentException("invalid schema/resource revision");
    }
}
