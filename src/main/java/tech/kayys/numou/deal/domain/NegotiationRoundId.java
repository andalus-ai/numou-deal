package tech.kayys.numou.deal.domain;

import java.util.Objects;
import java.util.UUID;

public record NegotiationRoundId(UUID value) {
    public NegotiationRoundId { Objects.requireNonNull(value); }
    public static NegotiationRoundId newId() { return new NegotiationRoundId(UUID.randomUUID()); }
}