package tech.kayys.numou.deal.application;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Trusted authenticated actor and the canonical party represented in this command. */
public record CommandContext(UUID tenantId, UUID actorId, UUID actorPartyId, String correlationId,
                             String causationId, String idempotencyKey, Instant occurredAt) {
    public CommandContext {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(actorPartyId, "actorPartyId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        idempotencyKey = required(idempotencyKey, "idempotencyKey");
        correlationId = correlationId == null || correlationId.isBlank() ? UUID.randomUUID().toString() : correlationId.strip();
        causationId = causationId == null || causationId.isBlank() ? null : causationId.strip();
    }
    private static String required(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.strip();
    }
}