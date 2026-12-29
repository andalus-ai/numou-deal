package tech.kayys.numou.deal.domain;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Deal-owned proposal negotiation aggregate. Revisions and responses are append-only;
 * the accepted snapshot pins the exact revision and required recipients.
 */
public final class Proposal {
    private final ProposalId id;
    private final UUID tenantId;
    private final DealId dealId;
    private final Instant createdAt;
    private final List<ProposalRevision> revisions = new ArrayList<>();
    private final List<ProposalResponse> responses = new ArrayList<>();
    private ProposalStatus status = ProposalStatus.OPEN;
    private AcceptedTermsSnapshot acceptedTerms;
    private Instant updatedAt;
    private long revision;

    private Proposal(ProposalId id, Deal deal, ProposalRevision initial) {
        this.id = Objects.requireNonNull(id);
        this.tenantId = deal.tenantId();
        this.dealId = deal.id();
        this.createdAt = initial.proposedAt();
        this.updatedAt = initial.proposedAt();
        this.revisions.add(initial);
        this.revision = 1;
    }

    public static Proposal propose(ProposalId id, Deal deal, UUID proposerPartyId,
            Set<UUID> recipientPartyIds, String title, String summary, String schemaId,
            int schemaVersion, List<ProposalTerm> terms, Instant at, Instant expiresAt) {
        requireNegotiatingDeal(deal);
        requireActiveParticipant(deal, proposerPartyId);
        requireActiveRecipients(deal, proposerPartyId, recipientPartyIds);
        ProposalRevision first = new ProposalRevision(1, 0, proposerPartyId, recipientPartyIds,
                title, summary, schemaId, schemaVersion, terms, at, expiresAt);
        return new Proposal(id, deal, first);
    }

    public void accept(Deal deal, UUID partyId, int proposalVersion, Instant at, long expectedRevision) {
        assertRevision(expectedRevision);
        requireOpenAndCurrent(deal, proposalVersion, at);
        ProposalRevision current = latestRevision();
        requireRecipient(current, partyId);
        requireActiveParticipant(deal, partyId);
        requireNoResponse(current.version(), partyId);
        responses.add(new ProposalResponse(current.version(), partyId, ProposalResponseDecision.ACCEPTED, at, ""));
        if (acceptedBy(current.version()).containsAll(current.recipientPartyIds())) {
            acceptedTerms = new AcceptedTermsSnapshot(id, dealId, current,
                    current.recipientPartyIds(), at);
            status = ProposalStatus.ACCEPTED;
        }
        touch(at);
    }

    public void reject(Deal deal, UUID partyId, int proposalVersion, String reason,
                       Instant at, long expectedRevision) {
        assertRevision(expectedRevision);
        requireOpenAndCurrent(deal, proposalVersion, at);
        ProposalRevision current = currentRevision();
        requireRecipient(current, partyId);
        requireActiveParticipant(deal, partyId);
        requireNoResponse(current.version(), partyId);
        responses.add(new ProposalResponse(current.version(), partyId, ProposalResponseDecision.REJECTED, at, reason));
        status = ProposalStatus.REJECTED;
        touch(at);
    }

    public void counterOffer(Deal deal, UUID proposerPartyId, Set<UUID> recipientPartyIds,
            String title, String summary, String schemaId, int schemaVersion,
            List<ProposalTerm> terms, Instant at, Instant expiresAt, long expectedRevision) {
        assertRevision(expectedRevision);
        requireOpenAndCurrent(deal, latestRevision().version(), at);
        ProposalRevision previous = latestRevision();
        requireRecipient(previous, proposerPartyId);
        requireActiveParticipant(deal, proposerPartyId);
        requireNoResponse(previous.version(), proposerPartyId);
        requireActiveRecipients(deal, proposerPartyId, recipientPartyIds);
        responses.add(new ProposalResponse(previous.version(), proposerPartyId,
                ProposalResponseDecision.COUNTERED, at, "Counteroffer issued"));
        ProposalRevision next = new ProposalRevision(previous.version() + 1, previous.version(),
                proposerPartyId, recipientPartyIds, title, summary, schemaId, schemaVersion, terms, at, expiresAt);
        revisions.add(next);
        touch(at);
    }

    public void withdraw(UUID proposerPartyId, Instant at, long expectedRevision) {
        assertRevision(expectedRevision);
        requireOpen();
        if (!latestRevision().proposedByPartyId().equals(Objects.requireNonNull(proposerPartyId)))
            throw new IllegalArgumentException("only the current proposer may withdraw the proposal");
        requireTime(at);
        status = ProposalStatus.WITHDRAWN;
        touch(at);
    }

    public void expire(Instant at, long expectedRevision) {
        assertRevision(expectedRevision);
        requireOpen();
        requireTime(at);
        Instant expiresAt = latestRevision().expiresAt();
        if (expiresAt == null || at.isBefore(expiresAt))
            throw new IllegalStateException("proposal has not reached its expiry time");
        status = ProposalStatus.EXPIRED;
        touch(at);
    }

    private void requireOpenAndCurrent(Deal deal, int version, Instant at) {
        requireOpen();
        requireSameDeal(deal);
        requireNegotiatingDeal(deal);
        requireTime(at);
        if (version != currentRevision().version()) throw new IllegalStateException("response must target the current proposal revision");
        Instant expiresAt = currentRevision().expiresAt();
        if (expiresAt != null && !at.isBefore(expiresAt)) throw new IllegalStateException("proposal revision has expired");
    }

    private void requireSameDeal(Deal deal) {
        Objects.requireNonNull(deal, "deal");
        if (!tenantId.equals(deal.tenantId()) || !dealId.equals(deal.id()))
            throw new IllegalArgumentException("deal reference or tenant does not match proposal");
    }

    private static void requireNegotiatingDeal(Deal deal) {
        Objects.requireNonNull(deal, "deal");
        if (deal.status() != DealStatus.NEGOTIATION)
            throw new IllegalStateException("proposals require a deal in NEGOTIATION");
    }

    private static void requireActiveParticipant(Deal deal, UUID partyId) {
        DealParticipant participant = deal.participants().get(Objects.requireNonNull(partyId));
        if (participant == null || participant.status() != ParticipantStatus.ACCEPTED)
            throw new IllegalArgumentException("proposal author must be an accepted deal participant");
    }

    private static void requireActiveRecipients(Deal deal, UUID proposer, Set<UUID> recipients) {
        Objects.requireNonNull(recipients, "recipientPartyIds");
        if (recipients.isEmpty() || recipients.contains(proposer))
            throw new IllegalArgumentException("proposal must target at least one other participant");
        for (UUID recipient : recipients) requireActiveParticipant(deal, recipient);
    }

    private static void requireRecipient(ProposalRevision proposal, UUID partyId) {
        if (!proposal.recipientPartyIds().contains(Objects.requireNonNull(partyId)))
            throw new IllegalArgumentException("party is not a recipient of this proposal revision");
    }

    private void requireNoResponse(int version, UUID partyId) {
        if (responses.stream().anyMatch(r -> r.revisionVersion() == version && r.partyId().equals(partyId)))
            throw new IllegalStateException("party has already responded to this proposal revision");
    }

    private Set<UUID> acceptedBy(int version) {
        return responses.stream().filter(r -> r.revisionVersion() == version
                && r.decision() == ProposalResponseDecision.ACCEPTED)
                .map(ProposalResponse::partyId).collect(Collectors.toUnmodifiableSet());
    }

    private ProposalRevision latestRevision() { return revisions.get(revisions.size() - 1); }
    private void requireOpen() { if (status != ProposalStatus.OPEN) throw new IllegalStateException("proposal is not open"); }
    private void requireTime(Instant at) {
        Objects.requireNonNull(at, "at");
        if (at.isBefore(updatedAt)) throw new IllegalArgumentException("operation time cannot precede updatedAt");
    }
    private void assertRevision(long expected) {
        if (revision != expected) throw new IllegalStateException("stale proposal revision: expected " + expected + " but was " + revision);
    }
    private void touch(Instant at) { updatedAt = at; revision = Math.addExact(revision, 1); }

    public ProposalId id() { return id; }
    public UUID tenantId() { return tenantId; }
    public DealId dealId() { return dealId; }
    public ProposalStatus status() { return status; }
    public long revision() { return revision; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public List<ProposalRevision> revisions() { return List.copyOf(revisions); }
    public List<ProposalResponse> responses() { return List.copyOf(responses); }
    public ProposalRevision currentRevision() { return latestRevision(); }
    public Optional<AcceptedTermsSnapshot> acceptedTerms() { return Optional.ofNullable(acceptedTerms); }
}