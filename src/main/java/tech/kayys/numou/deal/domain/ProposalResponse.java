package tech.kayys.numou.deal.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record ProposalResponse(int revisionVersion, UUID partyId, ProposalResponseDecision decision,
                               Instant respondedAt, String reason) {
    public ProposalResponse {
        if (revisionVersion < 1) throw new IllegalArgumentException("revisionVersion must be positive");
        Objects.requireNonNull(partyId, "partyId");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(respondedAt, "respondedAt");
        reason = reason == null ? "" : reason.strip();
    }
}