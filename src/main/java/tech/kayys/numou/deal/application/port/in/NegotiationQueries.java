package tech.kayys.numou.deal.application.port.in;

import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.domain.*;
public interface NegotiationQueries {
    Proposal getProposal(CommandContext context, DealId dealId, ProposalId proposalId);
    NegotiationRound getRound(CommandContext context, DealId dealId, NegotiationRoundId roundId);
}
