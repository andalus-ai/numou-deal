package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.Proposal;
import tech.kayys.numou.deal.domain.ProposalStatus;
import java.util.Objects;

/** Proposal projection intentionally omits proposal terms, title and summary. */
public record ProposalEventData(ProposalStatus status, int currentProposalVersion,
                                int recipientCount, int responseCount) implements NegotiationEventData {
    public ProposalEventData {
        Objects.requireNonNull(status, "status");
        if (currentProposalVersion < 1 || recipientCount < 1 || responseCount < 0
                || responseCount > recipientCount * currentProposalVersion) {
            throw new IllegalArgumentException("Invalid proposal event counts");
        }
    }

    public static ProposalEventData from(Proposal proposal) {
        Objects.requireNonNull(proposal, "proposal");
        var current = proposal.currentRevision();
        return new ProposalEventData(proposal.status(), current.version(),
                current.recipientPartyIds().size(), proposal.responses().size());
    }
}
