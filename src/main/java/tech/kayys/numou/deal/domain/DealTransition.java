package tech.kayys.numou.deal.domain;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
public record DealTransition(DealStatus from, DealStatus to, UUID actorId, Instant occurredAt,
                             String reason, long revision) {
    public DealTransition {
        Objects.requireNonNull(to, "to"); Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        if (revision < 1) throw new IllegalArgumentException("revision must be positive");
        reason = reason == null ? "" : reason.strip();
    }
}