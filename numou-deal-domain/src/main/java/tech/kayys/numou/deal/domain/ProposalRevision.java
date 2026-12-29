package tech.kayys.numou.deal.domain;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable proposal/counteroffer snapshot. Responses are recorded separately. */
public record ProposalRevision(int version, int supersedesVersion, UUID proposedByPartyId,
                               Set<UUID> recipientPartyIds, String title, String summary,
                               String schemaId, int schemaVersion, List<ProposalTerm> terms,
                               Instant proposedAt, Instant expiresAt) {
    public ProposalRevision {
        if (version < 1 || supersedesVersion < 0 || supersedesVersion >= version)
            throw new IllegalArgumentException("invalid proposal revision lineage");
        Objects.requireNonNull(proposedByPartyId, "proposedByPartyId");
        Objects.requireNonNull(recipientPartyIds, "recipientPartyIds");
        recipientPartyIds = Set.copyOf(new HashSet<>(recipientPartyIds));
        if (recipientPartyIds.isEmpty() || recipientPartyIds.contains(proposedByPartyId))
            throw new IllegalArgumentException("proposal must target at least one different party");
        title = required(title, "title");
        summary = required(summary, "summary");
        schemaId = required(schemaId, "schemaId");
        if (schemaVersion < 1) throw new IllegalArgumentException("schemaVersion must be positive");
        Objects.requireNonNull(terms, "terms");
        terms = List.copyOf(terms);
        if (terms.isEmpty()) throw new IllegalArgumentException("at least one term is required");
        if (terms.stream().map(ProposalTerm::code).distinct().count() != terms.size())
            throw new IllegalArgumentException("term codes must be unique within a revision");
        Objects.requireNonNull(proposedAt, "proposedAt");
        if (expiresAt != null && !expiresAt.isAfter(proposedAt))
            throw new IllegalArgumentException("expiresAt must be after proposedAt");
    }
    private static String required(String value, String field) {
        Objects.requireNonNull(value, field);
        String normalized = value.strip();
        if (normalized.isEmpty()) throw new IllegalArgumentException(field + " cannot be blank");
        return normalized;
    }
}