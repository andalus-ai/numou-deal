package tech.kayys.numou.deal.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable record of the exact proposal revision accepted by every required recipient. */
public record AcceptedTermsSnapshot(ProposalId proposalId, DealId dealId, ProposalRevision acceptedRevision,
                                    Set<UUID> acceptedByPartyIds, Instant acceptedAt) {
    public AcceptedTermsSnapshot {
        Objects.requireNonNull(proposalId, "proposalId");
        Objects.requireNonNull(dealId, "dealId");
        Objects.requireNonNull(acceptedRevision, "acceptedRevision");
        acceptedByPartyIds = Set.copyOf(new HashSet<>(Objects.requireNonNull(acceptedByPartyIds)));
        if (!acceptedByPartyIds.equals(acceptedRevision.recipientPartyIds()))
            throw new IllegalArgumentException("all required recipients must accept the exact revision");
        Objects.requireNonNull(acceptedAt, "acceptedAt");
    }
}