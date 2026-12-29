package tech.kayys.numou.deal.domain;

import java.util.Objects;
import java.util.UUID;

public record ProposalId(UUID value) {
    public ProposalId { Objects.requireNonNull(value, "value"); }
    public static ProposalId newId() { return new ProposalId(UUID.randomUUID()); }
}