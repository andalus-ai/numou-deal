package tech.kayys.numou.deal.domain;

import java.time.Instant;
import java.util.*;

/** Deal-scoped negotiation round grouping proposal references and attributed issues. */
public record NegotiationRound(UUID tenantId, NegotiationRoundId id, DealId dealId, int number,
                               NegotiationRoundStatus status, Set<ProposalId> proposalIds,
                               List<NegotiationIssue> issues, Instant openedAt, Instant closedAt,
                               long revision) {
    public NegotiationRound {
        Objects.requireNonNull(tenantId); Objects.requireNonNull(id); Objects.requireNonNull(dealId);
        if (number < 1) throw new IllegalArgumentException("round number must be positive");
        Objects.requireNonNull(status);
        proposalIds = Set.copyOf(new HashSet<>(Objects.requireNonNull(proposalIds)));
        issues = List.copyOf(Objects.requireNonNull(issues));
        Objects.requireNonNull(openedAt);
        if (revision < 1) throw new IllegalArgumentException("revision must be positive");
        if ((status == NegotiationRoundStatus.CLOSED) != (closedAt != null))
            throw new IllegalArgumentException("closed round must have a close timestamp");
        for (NegotiationIssue issue : issues) {
            if (!tenantId.equals(issue.tenantId()) || !dealId.equals(issue.dealId()))
                throw new IllegalArgumentException("issue belongs to another tenant or deal");
        }
    }

    public static NegotiationRound open(Deal deal, NegotiationRoundId id, int number, Instant at) {
        requireNegotiatingDeal(deal);
        Objects.requireNonNull(at);
        return new NegotiationRound(deal.tenantId(), id, deal.id(), number,
                NegotiationRoundStatus.OPEN, Set.of(), List.of(), at, null, 1);
    }

    public NegotiationRound attachProposal(Deal deal, Proposal proposal, Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireOpen(); requireSameDeal(deal); requireTime(at);
        Objects.requireNonNull(proposal);
        if (!tenantId.equals(proposal.tenantId()) || !dealId.equals(proposal.dealId()))
            throw new IllegalArgumentException("proposal belongs to another tenant or deal");
        if (proposal.status() == ProposalStatus.WITHDRAWN || proposal.status() == ProposalStatus.EXPIRED)
            throw new IllegalArgumentException("withdrawn or expired proposals cannot be attached");
        if (proposalIds.contains(proposal.id())) throw new IllegalStateException("proposal is already attached");
        Set<ProposalId> next = new HashSet<>(proposalIds); next.add(proposal.id());
        return new NegotiationRound(tenantId, id, dealId, number, status, next, issues,
                openedAt, null, Math.addExact(revision, 1));
    }

    public NegotiationRound raiseIssue(Deal deal, NegotiationIssue issue, Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireOpen(); requireSameDeal(deal); requireTime(at);
        Objects.requireNonNull(issue);
        if (!tenantId.equals(issue.tenantId()) || !dealId.equals(issue.dealId()))
            throw new IllegalArgumentException("issue belongs to another tenant or deal");
        if (!issue.raisedAt().equals(at)) throw new IllegalArgumentException("issue timestamp must match round command time");
        if (issues.stream().anyMatch(existing -> existing.id().equals(issue.id())))
            throw new IllegalStateException("issue already exists in this round");
        List<NegotiationIssue> next = new ArrayList<>(issues); next.add(issue);
        return new NegotiationRound(tenantId, id, dealId, number, status, proposalIds, next,
                openedAt, null, Math.addExact(revision, 1));
    }

    public NegotiationRound resolveIssue(Deal deal, UUID issueId, UUID actorId, String resolution,
                                         Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireOpen(); requireSameDeal(deal); requireTime(at);
        List<NegotiationIssue> next = new ArrayList<>(issues);
        int index = -1;
        for (int i = 0; i < next.size(); i++) if (next.get(i).id().equals(issueId)) { index = i; break; }
        if (index < 0) throw new IllegalArgumentException("issue not found in this round");
        next.set(index, next.get(index).resolve(deal, actorId, resolution, at));
        return new NegotiationRound(tenantId, id, dealId, number, status, proposalIds, next,
                openedAt, null, Math.addExact(revision, 1));
    }

    public NegotiationRound withdrawIssue(Deal deal, UUID issueId, UUID actorPartyId,
                                          Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireOpen(); requireSameDeal(deal); requireTime(at);
        List<NegotiationIssue> next = new ArrayList<>(issues);
        int index = -1;
        for (int i = 0; i < next.size(); i++) if (next.get(i).id().equals(issueId)) { index = i; break; }
        if (index < 0) throw new IllegalArgumentException("issue not found in this round");
        next.set(index, next.get(index).withdraw(deal, actorPartyId, at));
        return new NegotiationRound(tenantId, id, dealId, number, status, proposalIds, next,
                openedAt, null, Math.addExact(revision, 1));
    }

    public NegotiationRound close(Deal deal, Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireOpen(); requireSameDeal(deal); requireTime(at);
        if (issues.stream().anyMatch(issue -> issue.status() == NegotiationIssueStatus.OPEN))
            throw new IllegalStateException("all negotiation issues must be resolved or withdrawn before closing");
        return new NegotiationRound(tenantId, id, dealId, number, NegotiationRoundStatus.CLOSED,
                proposalIds, issues, openedAt, at, Math.addExact(revision, 1));
    }

    public NegotiationRound cancel(Deal deal, Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireOpen(); requireSameDeal(deal); requireTime(at);
        return new NegotiationRound(tenantId, id, dealId, number, NegotiationRoundStatus.CANCELLED,
                proposalIds, issues, openedAt, null, Math.addExact(revision, 1));
    }

    private void requireSameDeal(Deal deal) {
        Objects.requireNonNull(deal);
        if (!tenantId.equals(deal.tenantId()) || !dealId.equals(deal.id()))
            throw new IllegalArgumentException("deal reference or tenant does not match round");
        requireNegotiatingDeal(deal);
    }
    private static void requireNegotiatingDeal(Deal deal) {
        Objects.requireNonNull(deal);
        if (deal.status() != DealStatus.NEGOTIATION) throw new IllegalStateException("rounds require a deal in NEGOTIATION");
    }
    private void requireOpen() { if (status != NegotiationRoundStatus.OPEN) throw new IllegalStateException("round is not open"); }
    private void requireTime(Instant at) {
        Objects.requireNonNull(at);
        if (at.isBefore(openedAt)) throw new IllegalArgumentException("operation time cannot precede round opening");
    }
    private void assertRevision(long expected) {
        if (revision != expected) throw new IllegalStateException("stale round revision: expected " + expected + " but was " + revision);
    }
}