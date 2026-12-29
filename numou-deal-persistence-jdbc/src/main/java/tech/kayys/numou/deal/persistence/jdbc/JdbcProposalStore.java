package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.port.out.ProposalStore;
import tech.kayys.numou.deal.domain.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** PostgreSQL adapter. Proposal history rows are append-only; only the aggregate head is updated. */
public final class JdbcProposalStore implements ProposalStore {
    @Override
    public Optional<Proposal> findById(UUID tenantId, ProposalId proposalId) {
        Objects.requireNonNull(tenantId);
        Objects.requireNonNull(proposalId);
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            Connection connection = JdbcConnectionContext.current();
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT deal_id, status, revision, created_at, updated_at
                    FROM proposals WHERE tenant_id = ? AND proposal_id = ?
                    """)) {
                statement.setObject(1, tenantId);
                statement.setObject(2, proposalId.value());
                try (ResultSet row = statement.executeQuery()) {
                    if (!row.next()) return Optional.empty();
                    DealId dealId = new DealId(row.getObject("deal_id", UUID.class));
                    ProposalStatus status = ProposalStatus.valueOf(row.getString("status"));
                    long revision = row.getLong("revision");
                    Instant createdAt = row.getTimestamp("created_at").toInstant();
                    Instant updatedAt = row.getTimestamp("updated_at").toInstant();
                    List<ProposalRevision> revisions = loadRevisions(connection, tenantId, proposalId.value());
                    List<ProposalResponse> responses = loadResponses(connection, tenantId, proposalId.value());
                    AcceptedTermsSnapshot accepted = loadAcceptedTerms(connection, tenantId, proposalId, dealId);
                    return Optional.of(Proposal.reconstitute(proposalId, tenantId, dealId, status,
                            revision, revision, createdAt, updatedAt, revisions, responses, accepted));
                }
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to load Proposal " + proposalId.value(), failure);
        }
    }

    @Override
    public void save(Proposal proposal) {
        Objects.requireNonNull(proposal);
        try {
            JdbcConnectionContext.tenantScope(proposal.tenantId().toString());
            Connection connection = JdbcConnectionContext.current();
            Optional<Long> storedRevision = currentRevision(connection, proposal.tenantId(), proposal.id().value());
            if (storedRevision.isEmpty()) {
                if (proposal.expectedStoredRevision() != 0)
                    throw new OptimisticLockException("Proposal was loaded from a persisted state but no row exists");
                insertHead(connection, proposal);
                appendHistory(connection, proposal, 0);
            } else {
                long expected = proposal.expectedStoredRevision();
                if (storedRevision.get() != expected || proposal.revision() <= expected)
                    throw new OptimisticLockException("Proposal " + proposal.id().value()
                            + " changed since revision " + expected + " was loaded");
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE proposals SET status = ?, revision = ?, updated_at = ?
                        WHERE tenant_id = ? AND proposal_id = ? AND revision = ?
                        """)) {
                    statement.setString(1, proposal.status().name());
                    statement.setLong(2, proposal.revision());
                    statement.setTimestamp(3, Timestamp.from(proposal.updatedAt()));
                    statement.setObject(4, proposal.tenantId());
                    statement.setObject(5, proposal.id().value());
                    statement.setLong(6, expected);
                    if (statement.executeUpdate() != 1)
                        throw new OptimisticLockException("Proposal " + proposal.id().value()
                                + " was concurrently modified");
                }
                appendHistory(connection, proposal, maxRevision(connection, proposal.tenantId(), proposal.id().value()));
            }
            persistAcceptedTerms(connection, proposal);
        } catch (OptimisticLockException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw failure;
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to save Proposal " + proposal.id().value(), failure);
        }
    }

    private static Optional<Long> currentRevision(Connection connection, UUID tenantId, UUID proposalId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT revision FROM proposals WHERE tenant_id = ? AND proposal_id = ?")) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(row.getLong(1)) : Optional.empty();
            }
        }
    }

    private static long maxRevision(Connection connection, UUID tenantId, UUID proposalId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COALESCE(MAX(version), 0) FROM proposal_revisions
                WHERE tenant_id = ? AND proposal_id = ?
                """)) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getLong(1);
            }
        }
    }

    private static void insertHead(Connection connection, Proposal proposal) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposals(tenant_id, proposal_id, deal_id, status, revision, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setObject(1, proposal.tenantId());
            statement.setObject(2, proposal.id().value());
            statement.setObject(3, proposal.dealId().value());
            statement.setString(4, proposal.status().name());
            statement.setLong(5, proposal.revision());
            statement.setTimestamp(6, Timestamp.from(proposal.createdAt()));
            statement.setTimestamp(7, Timestamp.from(proposal.updatedAt()));
            statement.executeUpdate();
        }
    }

    private static void appendHistory(Connection connection, Proposal proposal, long lastStoredVersion)
            throws SQLException {
        if (lastStoredVersion > proposal.revisions().size())
            throw new OptimisticLockException("Persisted proposal history is ahead of the aggregate");
        for (ProposalRevision revision : proposal.revisions()) {
            if (revision.version() <= lastStoredVersion) continue;
            if (revision.version() != lastStoredVersion + 1)
                throw new IllegalStateException("proposal revisions must be appended without gaps");
            insertRevision(connection, proposal, revision);
            lastStoredVersion = revision.version();
        }
        for (ProposalResponse response : proposal.responses()) {
            if (!responseExists(connection, proposal, response))
                insertResponse(connection, proposal, response);
        }
    }

    private static void insertRevision(Connection connection, Proposal proposal, ProposalRevision revision)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposal_revisions(
                    tenant_id, proposal_id, version, supersedes_version, proposed_by_party_id,
                    title, summary, schema_id, schema_version, proposed_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setObject(1, proposal.tenantId());
            statement.setObject(2, proposal.id().value());
            statement.setInt(3, revision.version());
            statement.setInt(4, revision.supersedesVersion());
            statement.setObject(5, revision.proposedByPartyId());
            statement.setString(6, revision.title());
            statement.setString(7, revision.summary());
            statement.setString(8, revision.schemaId());
            statement.setInt(9, revision.schemaVersion());
            statement.setTimestamp(10, Timestamp.from(revision.proposedAt()));
            if (revision.expiresAt() == null) statement.setNull(11, Types.TIMESTAMP_WITH_TIMEZONE);
            else statement.setTimestamp(11, Timestamp.from(revision.expiresAt()));
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposal_revision_recipients(tenant_id, proposal_id, revision_version, party_id)
                VALUES (?, ?, ?, ?)
                """)) {
            for (UUID recipient : revision.recipientPartyIds()) {
                statement.setObject(1, proposal.tenantId());
                statement.setObject(2, proposal.id().value());
                statement.setInt(3, revision.version());
                statement.setObject(4, recipient);
                statement.addBatch();
            }
            statement.executeBatch();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposal_revision_terms(
                    tenant_id, proposal_id, revision_version, ordinal, term_code, label,
                    value_type, canonical_value, unit_code)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            int ordinal = 0;
            for (ProposalTerm term : revision.terms()) {
                statement.setObject(1, proposal.tenantId());
                statement.setObject(2, proposal.id().value());
                statement.setInt(3, revision.version());
                statement.setInt(4, ordinal++);
                statement.setString(5, term.code());
                statement.setString(6, term.label());
                statement.setString(7, term.valueType().name());
                statement.setString(8, term.canonicalValue());
                statement.setString(9, term.unitCode());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static boolean responseExists(Connection connection, Proposal proposal, ProposalResponse response)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT decision, responded_at, reason FROM proposal_responses
                WHERE tenant_id = ? AND proposal_id = ? AND revision_version = ? AND party_id = ?
                """)) {
            statement.setObject(1, proposal.tenantId());
            statement.setObject(2, proposal.id().value());
            statement.setInt(3, response.revisionVersion());
            statement.setObject(4, response.partyId());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return false;
                boolean same = response.decision().name().equals(row.getString("decision"))
                        && response.respondedAt().equals(row.getTimestamp("responded_at").toInstant())
                        && response.reason().equals(row.getString("reason"));
                if (!same) throw new IllegalStateException("persisted proposal response is immutable");
                return true;
            }
        }
    }

    private static void insertResponse(Connection connection, Proposal proposal, ProposalResponse response)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposal_responses(
                    tenant_id, proposal_id, revision_version, party_id, decision, responded_at, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """)) {
            statement.setObject(1, proposal.tenantId());
            statement.setObject(2, proposal.id().value());
            statement.setInt(3, response.revisionVersion());
            statement.setObject(4, response.partyId());
            statement.setString(5, response.decision().name());
            statement.setTimestamp(6, Timestamp.from(response.respondedAt()));
            statement.setString(7, response.reason());
            statement.executeUpdate();
        }
    }

    private static void persistAcceptedTerms(Connection connection, Proposal proposal) throws SQLException {
        Optional<AcceptedTermsSnapshot> accepted = proposal.acceptedTerms();
        if (accepted.isEmpty()) return;
        AcceptedTermsSnapshot snapshot = accepted.get();
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposal_accepted_terms(tenant_id, proposal_id, revision_version, accepted_at)
                VALUES (?, ?, ?, ?) ON CONFLICT (tenant_id, proposal_id) DO NOTHING
                """)) {
            statement.setObject(1, proposal.tenantId());
            statement.setObject(2, proposal.id().value());
            statement.setInt(3, snapshot.acceptedRevision().version());
            statement.setTimestamp(4, Timestamp.from(snapshot.acceptedAt()));
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO proposal_accepted_recipients(tenant_id, proposal_id, party_id)
                VALUES (?, ?, ?) ON CONFLICT (tenant_id, proposal_id, party_id) DO NOTHING
                """)) {
            for (UUID partyId : snapshot.acceptedByPartyIds()) {
                statement.setObject(1, proposal.tenantId());
                statement.setObject(2, proposal.id().value());
                statement.setObject(3, partyId);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static List<ProposalRevision> loadRevisions(Connection connection, UUID tenantId, UUID proposalId)
            throws SQLException {
        List<ProposalRevision> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT version, supersedes_version, proposed_by_party_id, title, summary,
                       schema_id, schema_version, proposed_at, expires_at
                FROM proposal_revisions WHERE tenant_id = ? AND proposal_id = ? ORDER BY version
                """)) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    int version = rows.getInt("version");
                    Set<UUID> recipients = loadRecipients(connection, tenantId, proposalId, version);
                    List<ProposalTerm> terms = loadTerms(connection, tenantId, proposalId, version);
                    Timestamp expiresAt = rows.getTimestamp("expires_at");
                    result.add(new ProposalRevision(version, rows.getInt("supersedes_version"),
                            rows.getObject("proposed_by_party_id", UUID.class), recipients,
                            rows.getString("title"), rows.getString("summary"), rows.getString("schema_id"),
                            rows.getInt("schema_version"), terms, rows.getTimestamp("proposed_at").toInstant(),
                            expiresAt == null ? null : expiresAt.toInstant()));
                }
            }
        }
        return List.copyOf(result);
    }

    private static Set<UUID> loadRecipients(Connection connection, UUID tenantId, UUID proposalId, int version)
            throws SQLException {
        Set<UUID> result = new LinkedHashSet<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT party_id FROM proposal_revision_recipients
                WHERE tenant_id = ? AND proposal_id = ? AND revision_version = ? ORDER BY party_id
                """)) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId);
            statement.setInt(3, version);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(rows.getObject(1, UUID.class));
            }
        }
        return Set.copyOf(result);
    }

    private static List<ProposalTerm> loadTerms(Connection connection, UUID tenantId, UUID proposalId, int version)
            throws SQLException {
        List<ProposalTerm> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT term_code, label, value_type, canonical_value, unit_code
                FROM proposal_revision_terms
                WHERE tenant_id = ? AND proposal_id = ? AND revision_version = ? ORDER BY ordinal
                """)) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId);
            statement.setInt(3, version);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new ProposalTerm(rows.getString("term_code"),
                        rows.getString("label"), ProposalValueType.valueOf(rows.getString("value_type")),
                        rows.getString("canonical_value"), rows.getString("unit_code")));
            }
        }
        return List.copyOf(result);
    }

    private static List<ProposalResponse> loadResponses(Connection connection, UUID tenantId, UUID proposalId)
            throws SQLException {
        List<ProposalResponse> result = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT revision_version, party_id, decision, responded_at, reason
                FROM proposal_responses WHERE tenant_id = ? AND proposal_id = ?
                ORDER BY revision_version, responded_at, party_id
                """)) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) result.add(new ProposalResponse(rows.getInt("revision_version"),
                        rows.getObject("party_id", UUID.class),
                        ProposalResponseDecision.valueOf(rows.getString("decision")),
                        rows.getTimestamp("responded_at").toInstant(), rows.getString("reason")));
            }
        }
        return List.copyOf(result);
    }

    private static AcceptedTermsSnapshot loadAcceptedTerms(Connection connection, UUID tenantId,
            ProposalId proposalId, DealId dealId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT revision_version, accepted_at FROM proposal_accepted_terms
                WHERE tenant_id = ? AND proposal_id = ?
                """)) {
            statement.setObject(1, tenantId);
            statement.setObject(2, proposalId.value());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) return null;
                int version = row.getInt("revision_version");
                ProposalRevision acceptedRevision = loadRevisions(connection, tenantId, proposalId.value())
                        .stream().filter(revision -> revision.version() == version).findFirst()
                        .orElseThrow(() -> new IllegalStateException("accepted revision is missing"));
                Set<UUID> acceptedBy = new LinkedHashSet<>();
                try (PreparedStatement recipients = connection.prepareStatement("""
                        SELECT party_id FROM proposal_accepted_recipients
                        WHERE tenant_id = ? AND proposal_id = ? ORDER BY party_id
                        """)) {
                    recipients.setObject(1, tenantId);
                    recipients.setObject(2, proposalId.value());
                    try (ResultSet rows = recipients.executeQuery()) {
                        while (rows.next()) acceptedBy.add(rows.getObject(1, UUID.class));
                    }
                }
                return new AcceptedTermsSnapshot(proposalId, dealId, acceptedRevision,
                        acceptedBy, row.getTimestamp("accepted_at").toInstant());
            }
        }
    }
}