package tech.kayys.numou.deal.application.service;

import tech.kayys.numou.deal.application.*;

import tech.kayys.numou.deal.domain.*;
import java.util.*;
import java.util.function.Function;

/**
 * Framework-neutral application boundary for proposals and negotiation rounds.
 * Adapters supply trusted CommandContext and transactional repository/outbox implementations.
 */
public class NegotiationApplicationService implements tech.kayys.numou.deal.application.port.in.NegotiationCommands, tech.kayys.numou.deal.application.port.in.NegotiationQueries {
    private final tech.kayys.numou.deal.application.port.out.DealStore deals;
    private final tech.kayys.numou.deal.application.port.out.ProposalStore proposals;
    private final tech.kayys.numou.deal.application.port.out.NegotiationRoundStore rounds;
    private final tech.kayys.numou.deal.application.port.out.AccessPolicy authorization;
    private final tech.kayys.numou.deal.application.port.out.TransactionBoundary unitOfWork;
    private final tech.kayys.numou.deal.application.port.out.NegotiationCommandDeduplication idempotency;
    private final tech.kayys.numou.deal.application.port.out.NegotiationEventOutbox outbox;

    public NegotiationApplicationService(tech.kayys.numou.deal.application.port.out.DealStore deals,
            tech.kayys.numou.deal.application.port.out.ProposalStore proposals,
            tech.kayys.numou.deal.application.port.out.NegotiationRoundStore rounds,
            tech.kayys.numou.deal.application.port.out.AccessPolicy authorization,
            tech.kayys.numou.deal.application.port.out.TransactionBoundary unitOfWork,
            tech.kayys.numou.deal.application.port.out.NegotiationCommandDeduplication idempotency,
            tech.kayys.numou.deal.application.port.out.NegotiationEventOutbox outbox) {
        this.deals = Objects.requireNonNull(deals);
        this.proposals = Objects.requireNonNull(proposals);
        this.rounds = Objects.requireNonNull(rounds);
        this.authorization = Objects.requireNonNull(authorization);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
        this.idempotency = Objects.requireNonNull(idempotency);
        this.outbox = Objects.requireNonNull(outbox);
    }

    public Proposal propose(CommandContext context, DealId dealId, ProposalId proposalId,
            Set<UUID> recipients, String title, String summary, String schemaId, int schemaVersion,
            List<ProposalTerm> terms, java.time.Instant expiresAt) {
        authorization.requireAllowed(context, DealAction.PROPOSE, dealId, null);
        String fp = fingerprint("PROPOSE", dealId, proposalId, recipients, title, summary, schemaId,
                schemaVersion, terms, expiresAt);
        return unitOfWork.execute(() -> {
            Optional<Proposal> replay = replayProposal(context, fp);
            if (replay.isPresent()) return replay.get();
            Deal deal = requireDeal(context, dealId);
            Proposal proposal = Proposal.propose(proposalId, deal, context.actorPartyId(), recipients,
                    title, summary, schemaId, schemaVersion, terms, context.occurredAt(), expiresAt);
            proposals.save(proposal);
            record(context, fp, "PROPOSAL", proposal.id().value(), dealId);
            emit(context, dealId, "PROPOSAL", proposal.id().value(), proposal.revision(), "deal.proposal-created", ProposalEventData.from(proposal));
            return proposal;
        });
    }

    public Proposal respond(CommandContext context, DealId dealId, ProposalId proposalId,
            int proposalVersion, boolean accepted, String reason, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.RESPOND_TO_PROPOSAL, dealId, context.actorPartyId());
        String fp = fingerprint("RESPOND", dealId, proposalId, proposalVersion, accepted, reason, expectedRevision);
        return mutateProposal(context, dealId, proposalId, fp, "deal.proposal-response-recorded", proposal -> {
            if (accepted) proposal.accept(requireDeal(context, dealId), context.actorPartyId(),
                    proposalVersion, context.occurredAt(), expectedRevision);
            else proposal.reject(requireDeal(context, dealId), context.actorPartyId(),
                    proposalVersion, reason, context.occurredAt(), expectedRevision);
            return proposal;
        });
    }

    public Proposal counterOffer(CommandContext context, DealId dealId, ProposalId proposalId,
            Set<UUID> recipients, String title, String summary, String schemaId, int schemaVersion,
            List<ProposalTerm> terms, java.time.Instant expiresAt, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.COUNTER_PROPOSAL, dealId, null);
        String fp = fingerprint("COUNTER", dealId, proposalId, recipients, title, summary, schemaId,
                schemaVersion, terms, expiresAt, expectedRevision);
        return mutateProposal(context, dealId, proposalId, fp, "deal.proposal-countered", proposal -> {
            proposal.counterOffer(requireDeal(context, dealId), context.actorPartyId(), recipients,
                    title, summary, schemaId, schemaVersion, terms, context.occurredAt(),
                    expiresAt, expectedRevision);
            return proposal;
        });
    }

    public Proposal withdrawProposal(CommandContext context, DealId dealId, ProposalId proposalId,
                                     long expectedRevision) {
        authorization.requireAllowed(context, DealAction.WITHDRAW_PROPOSAL, dealId, null);
        String fp = fingerprint("WITHDRAW_PROPOSAL", dealId, proposalId, expectedRevision);
        return mutateProposal(context, dealId, proposalId, fp, "deal.proposal-withdrawn", proposal -> {
            proposal.withdraw(context.actorPartyId(), context.occurredAt(), expectedRevision);
            return proposal;
        });
    }

    public Proposal expireProposal(CommandContext context, DealId dealId, ProposalId proposalId,
                                    long expectedRevision) {
        authorization.requireAllowed(context, DealAction.EXPIRE_PROPOSAL, dealId, null);
        String fp = fingerprint("EXPIRE_PROPOSAL", dealId, proposalId, expectedRevision);
        return mutateProposal(context, dealId, proposalId, fp, "deal.proposal-expired", proposal -> {
            proposal.expire(context.occurredAt(), expectedRevision);
            return proposal;
        });
    }

    public NegotiationRound openRound(CommandContext context, DealId dealId,
                                      NegotiationRoundId roundId, int number) {
        authorization.requireAllowed(context, DealAction.OPEN_NEGOTIATION_ROUND, dealId, null);
        String fp = fingerprint("OPEN_ROUND", dealId, roundId, number);
        return unitOfWork.execute(() -> {
            Optional<NegotiationRound> replay = replayRound(context, fp);
            if (replay.isPresent()) return replay.get();
            Deal deal = requireDeal(context, dealId);
            NegotiationRound round = NegotiationRound.open(deal, roundId, number, context.occurredAt());
            rounds.save(round);
            record(context, fp, "ROUND", round.id().value(), dealId);
            emit(context, dealId, "ROUND", round.id().value(), round.revision(), "deal.negotiation-round-opened", NegotiationRoundEventData.from(round));
            return round;
        });
    }

    public NegotiationRound attachProposal(CommandContext context, DealId dealId,
            NegotiationRoundId roundId, ProposalId proposalId, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.MANAGE_NEGOTIATION_ROUND, dealId, null);
        String fp = fingerprint("ATTACH_PROPOSAL", dealId, roundId, proposalId, expectedRevision);
        return mutateRound(context, dealId, roundId, fp, "deal.proposal-attached-to-round", round -> {
            Proposal proposal = proposals.findById(context.tenantId(), proposalId)
                    .orElseThrow(() -> new IllegalArgumentException("proposal not found"));
            return round.attachProposal(requireDeal(context, dealId), proposal,
                    context.occurredAt(), expectedRevision);
        });
    }

    public NegotiationRound raiseIssue(CommandContext context, DealId dealId,
            NegotiationRoundId roundId, UUID issueId, String code, String description,
            long expectedRevision) {
        authorization.requireAllowed(context, DealAction.MANAGE_NEGOTIATION_ROUND, dealId, null);
        String fp = fingerprint("RAISE_ISSUE", dealId, roundId, issueId, code, description, expectedRevision);
        return mutateRound(context, dealId, roundId, fp, "deal.negotiation-issue-raised", round -> {
            Deal deal = requireDeal(context, dealId);
            NegotiationIssue issue = NegotiationIssue.raise(deal, issueId, context.actorPartyId(),
                    code, description, context.occurredAt());
            return round.raiseIssue(deal, issue, context.occurredAt(), expectedRevision);
        });
    }

    public NegotiationRound resolveIssue(CommandContext context, DealId dealId,
            NegotiationRoundId roundId, UUID issueId, String resolution, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.RESOLVE_NEGOTIATION_ISSUE, dealId, null);
        String fp = fingerprint("RESOLVE_ISSUE", dealId, roundId, issueId, resolution, expectedRevision);
        return mutateRound(context, dealId, roundId, fp, "deal.negotiation-issue-resolved", round ->
                round.resolveIssue(requireDeal(context, dealId), issueId, context.actorPartyId(),
                        resolution, context.occurredAt(), expectedRevision));
    }

    public NegotiationRound withdrawIssue(CommandContext context, DealId dealId,
            NegotiationRoundId roundId, UUID issueId, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.WITHDRAW_NEGOTIATION_ISSUE, dealId, null);
        String fp = fingerprint("WITHDRAW_ISSUE", dealId, roundId, issueId, expectedRevision);
        return mutateRound(context, dealId, roundId, fp, "deal.negotiation-issue-withdrawn", round ->
                round.withdrawIssue(requireDeal(context, dealId), issueId, context.actorPartyId(),
                        context.occurredAt(), expectedRevision));
    }

    public NegotiationRound cancelRound(CommandContext context, DealId dealId,
            NegotiationRoundId roundId, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.CANCEL_NEGOTIATION_ROUND, dealId, null);
        String fp = fingerprint("CANCEL_ROUND", dealId, roundId, expectedRevision);
        return mutateRound(context, dealId, roundId, fp, "deal.negotiation-round-cancelled", round ->
                round.cancel(requireDeal(context, dealId), context.occurredAt(), expectedRevision));
    }

    public NegotiationRound closeRound(CommandContext context, DealId dealId,
            NegotiationRoundId roundId, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.CLOSE_NEGOTIATION_ROUND, dealId, null);
        String fp = fingerprint("CLOSE_ROUND", dealId, roundId, expectedRevision);
        return mutateRound(context, dealId, roundId, fp, "deal.negotiation-round-closed", round ->
                round.close(requireDeal(context, dealId), context.occurredAt(), expectedRevision));
    }

    public Proposal getProposal(CommandContext context, DealId dealId, ProposalId proposalId) {
        authorization.requireAllowed(context, DealAction.READ, dealId, null);
        return unitOfWork.execute(() -> {
            requireDeal(context, dealId);
            return proposals.findById(context.tenantId(), proposalId)
                    .filter(p -> p.dealId().equals(dealId))
                    .orElseThrow(() -> new IllegalArgumentException("proposal not found"));
        });
    }

    public NegotiationRound getRound(CommandContext context, DealId dealId, NegotiationRoundId roundId) {
        authorization.requireAllowed(context, DealAction.READ, dealId, null);
        return unitOfWork.execute(() -> {
            requireDeal(context, dealId);
            return rounds.findById(context.tenantId(), roundId)
                    .filter(r -> r.dealId().equals(dealId))
                    .orElseThrow(() -> new IllegalArgumentException("negotiation round not found"));
        });
    }

    private Proposal mutateProposal(CommandContext context, DealId dealId, ProposalId id, String fp,
            String eventType, Function<Proposal, Proposal> command) {
        return unitOfWork.execute(() -> {
            Optional<Proposal> replay = replayProposal(context, fp);
            if (replay.isPresent()) return replay.get();
            Proposal proposal = proposals.findById(context.tenantId(), id)
                    .filter(p -> p.dealId().equals(dealId))
                    .orElseThrow(() -> new IllegalArgumentException("proposal not found"));
            command.apply(proposal);
            proposals.save(proposal);
            record(context, fp, "PROPOSAL", id.value(), dealId);
            emit(context, dealId, "PROPOSAL", id.value(), proposal.revision(), eventType, ProposalEventData.from(proposal));
            return proposal;
        });
    }

    private NegotiationRound mutateRound(CommandContext context, DealId dealId, NegotiationRoundId id,
            String fp, String eventType, Function<NegotiationRound, NegotiationRound> command) {
        return unitOfWork.execute(() -> {
            Optional<NegotiationRound> replay = replayRound(context, fp);
            if (replay.isPresent()) return replay.get();
            NegotiationRound round = rounds.findById(context.tenantId(), id)
                    .filter(r -> r.dealId().equals(dealId))
                    .orElseThrow(() -> new IllegalArgumentException("negotiation round not found"));
            NegotiationRound updated = command.apply(round);
            rounds.save(updated);
            record(context, fp, "ROUND", id.value(), dealId);
            emit(context, dealId, "ROUND", id.value(), updated.revision(), eventType, NegotiationRoundEventData.from(updated));
            return updated;
        });
    }

    private Deal requireDeal(CommandContext context, DealId dealId) {
        return deals.findById(context.tenantId(), dealId)
                .orElseThrow(() -> new DealNotFoundException(dealId));
    }

    private Optional<Proposal> replayProposal(CommandContext context, String fp) {
        return idempotency.find(context).map(receipt -> {
            verifyFingerprint(context, receipt, fp, "PROPOSAL");
            return proposals.findById(context.tenantId(), new ProposalId(receipt.resourceId()))
                    .filter(p -> p.dealId().value().equals(receipt.dealId()))
                    .orElseThrow(() -> new IllegalStateException("idempotency receipt references a missing proposal"));
        });
    }

    private Optional<NegotiationRound> replayRound(CommandContext context, String fp) {
        return idempotency.find(context).map(receipt -> {
            verifyFingerprint(context, receipt, fp, "ROUND");
            return rounds.findById(context.tenantId(), new NegotiationRoundId(receipt.resourceId()))
                    .filter(r -> r.dealId().value().equals(receipt.dealId()))
                    .orElseThrow(() -> new IllegalStateException("idempotency receipt references a missing round"));
        });
    }

    private void verifyFingerprint(CommandContext context, NegotiationCommandReceipt receipt,
                                   String fp, String resourceType) {
        if (!receipt.fingerprint().equals(fp) || !receipt.resourceType().equals(resourceType))
            throw new IdempotencyConflictException(context.idempotencyKey());
    }

    private void record(CommandContext context, String fp, String type, UUID resourceId, DealId dealId) {
        idempotency.record(context, new NegotiationCommandReceipt(fp, type, resourceId, dealId.value()));
    }

    private void emit(CommandContext context, DealId dealId, String type, UUID id,
                      long revision, String eventType, NegotiationEventData data) {
        outbox.append(new NegotiationEventEnvelope(UUID.randomUUID(), eventType, 2,
                context.tenantId(), context.actorId(), context.actorPartyId(), context.correlationId(),
                context.causationId(), dealId.value(), type, id, revision, context.occurredAt(), data));
    }

    private static String fingerprint(Object... fields) {
        StringBuilder result = new StringBuilder();
        for (Object field : fields) {
            String value = field == null ? "" : field instanceof Collection<?> collection
                    ? collection.stream().map(String::valueOf).sorted().toList().toString()
                    : String.valueOf(field);
            result.append(value.length()).append(':').append(value);
        }
        return result.toString();
    }
}
