package tech.kayys.numou.deal.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** An attributed issue raised during a deal negotiation round. */
public record NegotiationIssue(UUID id, UUID tenantId, DealId dealId, String code, String description,
                               UUID raisedByPartyId, NegotiationIssueStatus status, String resolution,
                               UUID resolvedByPartyId, Instant raisedAt, Instant resolvedAt, long revision,
                               UUID withdrawnByPartyId, Instant withdrawnAt) {
    /** Compatibility constructor for callers that create open or resolved issues directly. */
    public NegotiationIssue(UUID id, UUID tenantId, DealId dealId, String code, String description,
            UUID raisedByPartyId, NegotiationIssueStatus status, String resolution,
            UUID resolvedByPartyId, Instant raisedAt, Instant resolvedAt, long revision) {
        this(id, tenantId, dealId, code, description, raisedByPartyId, status, resolution,
                resolvedByPartyId, raisedAt, resolvedAt, revision, null, null);
    }

    public NegotiationIssue {
        Objects.requireNonNull(id); Objects.requireNonNull(tenantId); Objects.requireNonNull(dealId);
        code = required(code, "code"); description = required(description, "description");
        Objects.requireNonNull(raisedByPartyId); Objects.requireNonNull(status); Objects.requireNonNull(raisedAt);
        resolution = resolution == null ? "" : resolution.strip();
        if (revision < 1) throw new IllegalArgumentException("revision must be positive");
        if (status == NegotiationIssueStatus.RESOLVED
                && (resolution.isBlank() || resolvedByPartyId == null || resolvedAt == null))
            throw new IllegalArgumentException("resolved issue requires resolution provenance");
        if (status != NegotiationIssueStatus.RESOLVED
                && (resolvedByPartyId != null || resolvedAt != null))
            throw new IllegalArgumentException("only resolved issues carry resolution provenance");
        if (status == NegotiationIssueStatus.WITHDRAWN
                && (withdrawnByPartyId == null || withdrawnAt == null))
            throw new IllegalArgumentException("withdrawn issue requires withdrawal provenance");
        if (status != NegotiationIssueStatus.WITHDRAWN
                && (withdrawnByPartyId != null || withdrawnAt != null))
            throw new IllegalArgumentException("only withdrawn issues carry withdrawal provenance");
        if (resolvedAt != null && resolvedAt.isBefore(raisedAt))
            throw new IllegalArgumentException("resolution cannot precede issue creation");
        if (withdrawnAt != null && withdrawnAt.isBefore(raisedAt))
            throw new IllegalArgumentException("withdrawal cannot precede issue creation");
    }

    public static NegotiationIssue raise(Deal deal, UUID id, UUID partyId, String code,
            String description, Instant at) {
        requireParticipant(deal, partyId);
        Objects.requireNonNull(at);
        if (deal.status() != DealStatus.NEGOTIATION)
            throw new IllegalStateException("issues require an active negotiation");
        return new NegotiationIssue(id, deal.tenantId(), deal.id(), code, description, partyId,
                NegotiationIssueStatus.OPEN, "", null, at, null, 1, null, null);
    }

    public NegotiationIssue resolve(Deal deal, UUID actorId, String resolution, Instant at) {
        requireSameDeal(deal); requireParticipant(deal, actorId);
        if (status != NegotiationIssueStatus.OPEN)
            throw new IllegalStateException("only open issues can be resolved");
        Objects.requireNonNull(at);
        if (at.isBefore(raisedAt)) throw new IllegalArgumentException("resolution cannot precede issue creation");
        return new NegotiationIssue(id, tenantId, dealId, code, description, raisedByPartyId,
                NegotiationIssueStatus.RESOLVED, required(resolution, "resolution"), actorId,
                raisedAt, at, Math.addExact(revision, 1), null, null);
    }

    public NegotiationIssue withdraw(Deal deal, UUID actorId, Instant at) {
        requireSameDeal(deal);
        if (!raisedByPartyId.equals(Objects.requireNonNull(actorId)))
            throw new IllegalArgumentException("only the issue author may withdraw it");
        if (status != NegotiationIssueStatus.OPEN)
            throw new IllegalStateException("only open issues can be withdrawn");
        Objects.requireNonNull(at);
        if (at.isBefore(raisedAt)) throw new IllegalArgumentException("withdrawal cannot precede issue creation");
        return new NegotiationIssue(id, tenantId, dealId, code, description, raisedByPartyId,
                NegotiationIssueStatus.WITHDRAWN, "", null, raisedAt, null,
                Math.addExact(revision, 1), actorId, at);
    }

    private void requireSameDeal(Deal deal) {
        Objects.requireNonNull(deal);
        if (!tenantId.equals(deal.tenantId()) || !dealId.equals(deal.id()))
            throw new IllegalArgumentException("deal reference or tenant does not match issue");
        if (deal.status() != DealStatus.NEGOTIATION)
            throw new IllegalStateException("deal is not negotiating");
    }
    private static void requireParticipant(Deal deal, UUID partyId) {
        Objects.requireNonNull(deal);
        DealParticipant participant = deal.participants().get(Objects.requireNonNull(partyId));
        if (participant == null || participant.status() != ParticipantStatus.ACCEPTED)
            throw new IllegalArgumentException("actor must be an accepted deal participant");
    }
    private static String required(String value, String field) {
        Objects.requireNonNull(value, field);
        String normalized = value.strip();
        if (normalized.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return normalized;
    }
}