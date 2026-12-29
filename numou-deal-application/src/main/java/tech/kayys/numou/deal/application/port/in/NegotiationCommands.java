package tech.kayys.numou.deal.application.port.in;

import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.domain.*;
import java.time.Instant;
import java.util.*;

public interface NegotiationCommands {
    Proposal propose(CommandContext context, DealId dealId, ProposalId proposalId, Set<UUID> recipients,
            String title, String summary, String schemaId, int schemaVersion, List<ProposalTerm> terms, Instant expiresAt);
    Proposal respond(CommandContext context, DealId dealId, ProposalId proposalId, int proposalVersion,
            boolean accepted, String reason, long expectedRevision);
    Proposal counterOffer(CommandContext context, DealId dealId, ProposalId proposalId, Set<UUID> recipients,
            String title, String summary, String schemaId, int schemaVersion, List<ProposalTerm> terms,
            Instant expiresAt, long expectedRevision);
    Proposal withdrawProposal(CommandContext context, DealId dealId, ProposalId proposalId, long expectedRevision);
    Proposal expireProposal(CommandContext context, DealId dealId, ProposalId proposalId, long expectedRevision);
    NegotiationRound openRound(CommandContext context, DealId dealId, NegotiationRoundId roundId, int number);
    NegotiationRound attachProposal(CommandContext context, DealId dealId, NegotiationRoundId roundId,
            ProposalId proposalId, long expectedRevision);
    NegotiationRound raiseIssue(CommandContext context, DealId dealId, NegotiationRoundId roundId,
            UUID issueId, String code, String description, long expectedRevision);
    NegotiationRound resolveIssue(CommandContext context, DealId dealId, NegotiationRoundId roundId,
            UUID issueId, String resolution, long expectedRevision);
    NegotiationRound withdrawIssue(CommandContext context, DealId dealId, NegotiationRoundId roundId,
            UUID issueId, long expectedRevision);
    NegotiationRound cancelRound(CommandContext context, DealId dealId, NegotiationRoundId roundId, long expectedRevision);
    NegotiationRound closeRound(CommandContext context, DealId dealId, NegotiationRoundId roundId, long expectedRevision);
}
