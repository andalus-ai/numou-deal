package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.port.out.NegotiationRoundStore;
import tech.kayys.numou.deal.domain.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** PostgreSQL adapter for the negotiation-round aggregate. All writes join the caller's transaction. */
public final class JdbcNegotiationRoundStore implements NegotiationRoundStore {
    @Override
    public Optional<NegotiationRound> findById(UUID tenantId, NegotiationRoundId roundId) {
        Objects.requireNonNull(tenantId); Objects.requireNonNull(roundId);
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            Connection c = JdbcConnectionContext.current();
            try (PreparedStatement s = c.prepareStatement("""
                    SELECT deal_id, round_number, status, opened_at, closed_at, revision
                    FROM negotiation_rounds WHERE tenant_id = ? AND round_id = ?
                    """)) {
                s.setObject(1, tenantId); s.setObject(2, roundId.value());
                try (ResultSet r = s.executeQuery()) {
                    if (!r.next()) return Optional.empty();
                    DealId dealId = new DealId(r.getObject("deal_id", UUID.class));
                    int number = r.getInt("round_number");
                    NegotiationRoundStatus status = NegotiationRoundStatus.valueOf(r.getString("status"));
                    Instant openedAt = r.getTimestamp("opened_at").toInstant();
                    Timestamp closed = r.getTimestamp("closed_at");
                    long revision = r.getLong("revision");
                    return Optional.of(new NegotiationRound(tenantId, roundId, dealId, number, status,
                            loadProposalIds(c, tenantId, roundId.value()),
                            loadIssues(c, tenantId, roundId.value(), dealId),
                            openedAt, closed == null ? null : closed.toInstant(), revision));
                }
            }
        } catch (SQLException e) {
            throw new JdbcPersistenceException("Unable to load negotiation round " + roundId.value(), e);
        }
    }

    @Override
    public void save(NegotiationRound round) {
        Objects.requireNonNull(round);
        try {
            JdbcConnectionContext.tenantScope(round.tenantId().toString());
            Connection c = JdbcConnectionContext.current();
            Optional<Long> stored = storedRevision(c, round.tenantId(), round.id().value());
            if (stored.isEmpty()) {
                if (round.revision() != 1)
                    throw new OptimisticLockException("A new negotiation round must start at revision 1");
                insertRound(c, round);
            } else {
                long expected = round.revision() - 1;
                if (round.revision() <= 1 || stored.get() != expected)
                    throw new OptimisticLockException("Negotiation round " + round.id().value()
                            + " changed since revision " + expected + " was loaded");
                try (PreparedStatement s = c.prepareStatement("""
                        UPDATE negotiation_rounds
                        SET status = ?, closed_at = ?, revision = ?
                        WHERE tenant_id = ? AND round_id = ? AND revision = ?
                        """)) {
                    s.setString(1, round.status().name());
                    if (round.closedAt() == null) s.setNull(2, Types.TIMESTAMP_WITH_TIMEZONE);
                    else s.setTimestamp(2, Timestamp.from(round.closedAt()));
                    s.setLong(3, round.revision());
                    s.setObject(4, round.tenantId()); s.setObject(5, round.id().value());
                    s.setLong(6, expected);
                    if (s.executeUpdate() != 1)
                        throw new OptimisticLockException("Negotiation round was concurrently modified");
                }
            }
            appendProposalLinks(c, round);
            persistIssues(c, round);
        } catch (OptimisticLockException e) {
            JdbcConnectionContext.markRollbackOnly(); throw e;
        } catch (SQLException e) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to save negotiation round " + round.id().value(), e);
        }
    }

    private static Optional<Long> storedRevision(Connection c, UUID tenant, UUID id) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(
                "SELECT revision FROM negotiation_rounds WHERE tenant_id = ? AND round_id = ?")) {
            s.setObject(1, tenant); s.setObject(2, id);
            try (ResultSet r = s.executeQuery()) { return r.next() ? Optional.of(r.getLong(1)) : Optional.empty(); }
        }
    }

    private static void insertRound(Connection c, NegotiationRound round) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO negotiation_rounds(tenant_id, round_id, deal_id, round_number,
                    status, opened_at, closed_at, revision)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
            s.setObject(3, round.dealId().value()); s.setInt(4, round.number());
            s.setString(5, round.status().name()); s.setTimestamp(6, Timestamp.from(round.openedAt()));
            if (round.closedAt() == null) s.setNull(7, Types.TIMESTAMP_WITH_TIMEZONE);
            else s.setTimestamp(7, Timestamp.from(round.closedAt()));
            s.setLong(8, round.revision()); s.executeUpdate();
        }
        appendProposalLinks(c, round);
        persistIssues(c, round);
    }

    private static void appendProposalLinks(Connection c, NegotiationRound round) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO negotiation_round_proposals(tenant_id, round_id, proposal_id)
                VALUES (?, ?, ?) ON CONFLICT DO NOTHING
                """)) {
            for (ProposalId id : round.proposalIds()) {
                s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
                s.setObject(3, id.value()); s.addBatch();
            }
            s.executeBatch();
        }
    }

    private static void persistIssues(Connection c, NegotiationRound round) throws SQLException {
        for (NegotiationIssue issue : round.issues()) {
            Optional<Long> storedIssueRevision;
            try (PreparedStatement s = c.prepareStatement("""
                    SELECT issue_revision FROM negotiation_issues
                    WHERE tenant_id = ? AND round_id = ? AND issue_id = ?
                    """)) {
                s.setObject(1, round.tenantId()); s.setObject(2, round.id().value()); s.setObject(3, issue.id());
                try (ResultSet r = s.executeQuery()) {
                    storedIssueRevision = r.next() ? Optional.of(r.getLong(1)) : Optional.empty();
                }
            }
            if (storedIssueRevision.isEmpty()) {
                try (PreparedStatement s = c.prepareStatement("""
                        INSERT INTO negotiation_issues(tenant_id, round_id, issue_id, deal_id,
                            code, description, raised_by_party_id, status, resolution,
                            resolved_by_party_id, raised_at, resolved_at, issue_revision,
                            withdrawn_by_party_id, withdrawn_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """)) { bindIssue(s, round, issue); s.executeUpdate(); }
            } else if (storedIssueRevision.get() < issue.revision()) {
                if (storedIssueRevision.get() != issue.revision() - 1)
                    throw new OptimisticLockException("Negotiation issue history contains a revision gap");
                try (PreparedStatement s = c.prepareStatement("""
                        UPDATE negotiation_issues SET status = ?, resolution = ?,
                            resolved_by_party_id = ?, resolved_at = ?, issue_revision = ?,
                            withdrawn_by_party_id = ?, withdrawn_at = ?
                        WHERE tenant_id = ? AND round_id = ? AND issue_id = ? AND issue_revision = ?
                        """)) {
                    s.setString(1, issue.status().name()); s.setString(2, issue.resolution());
                    s.setObject(3, issue.resolvedByPartyId());
                    setInstant(s, 4, issue.resolvedAt()); s.setLong(5, issue.revision());
                    s.setObject(6, issue.withdrawnByPartyId()); setInstant(s, 7, issue.withdrawnAt());
                    s.setObject(8, round.tenantId()); s.setObject(9, round.id().value());
                    s.setObject(10, issue.id()); s.setLong(11, storedIssueRevision.get());
                    if (s.executeUpdate() != 1)
                        throw new OptimisticLockException("Negotiation issue was concurrently modified");
                }
            } else if (storedIssueRevision.get() > issue.revision()) {
                throw new OptimisticLockException("Persisted negotiation issue is ahead of the aggregate");
            }
            try (PreparedStatement s = c.prepareStatement("""
                    INSERT INTO negotiation_issue_history(tenant_id, round_id, issue_id, issue_revision,
                        status, resolution, resolved_by_party_id, resolved_at, withdrawn_by_party_id, withdrawn_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                    """)) {
                s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
                s.setObject(3, issue.id()); s.setLong(4, issue.revision());
                s.setString(5, issue.status().name()); s.setString(6, issue.resolution());
                s.setObject(7, issue.resolvedByPartyId()); setInstant(s, 8, issue.resolvedAt());
                s.setObject(9, issue.withdrawnByPartyId()); setInstant(s, 10, issue.withdrawnAt());
                s.executeUpdate();
            }
        }
    }

    private static void bindIssue(PreparedStatement s, NegotiationRound round, NegotiationIssue i)
            throws SQLException {
        s.setObject(1, round.tenantId()); s.setObject(2, round.id().value()); s.setObject(3, i.id());
        s.setObject(4, i.dealId().value()); s.setString(5, i.code()); s.setString(6, i.description());
        s.setObject(7, i.raisedByPartyId()); s.setString(8, i.status().name()); s.setString(9, i.resolution());
        s.setObject(10, i.resolvedByPartyId()); s.setTimestamp(11, Timestamp.from(i.raisedAt()));
        setInstant(s, 12, i.resolvedAt()); s.setLong(13, i.revision());
        s.setObject(14, i.withdrawnByPartyId()); setInstant(s, 15, i.withdrawnAt());
    }

    private static void setInstant(PreparedStatement s, int index, Instant value) throws SQLException {
        if (value == null) s.setNull(index, Types.TIMESTAMP_WITH_TIMEZONE);
        else s.setTimestamp(index, Timestamp.from(value));
    }

    private static Set<ProposalId> loadProposalIds(Connection c, UUID tenant, UUID round) throws SQLException {
        Set<ProposalId> ids = new LinkedHashSet<>();
        try (PreparedStatement s = c.prepareStatement("""
                SELECT proposal_id FROM negotiation_round_proposals
                WHERE tenant_id = ? AND round_id = ? ORDER BY proposal_id
                """)) {
            s.setObject(1, tenant); s.setObject(2, round);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) ids.add(new ProposalId(r.getObject(1, UUID.class)));
            }
        }
        return ids;
    }

    private static List<NegotiationIssue> loadIssues(Connection c, UUID tenant, UUID round, DealId deal)
            throws SQLException {
        List<NegotiationIssue> issues = new ArrayList<>();
        try (PreparedStatement s = c.prepareStatement("""
                SELECT issue_id, code, description, raised_by_party_id, status, resolution,
                    resolved_by_party_id, raised_at, resolved_at, issue_revision,
                    withdrawn_by_party_id, withdrawn_at
                FROM negotiation_issues WHERE tenant_id = ? AND round_id = ? ORDER BY raised_at, issue_id
                """)) {
            s.setObject(1, tenant); s.setObject(2, round);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    Timestamp resolved = r.getTimestamp("resolved_at");
                    Timestamp withdrawn = r.getTimestamp("withdrawn_at");
                    issues.add(new NegotiationIssue(r.getObject("issue_id", UUID.class), tenant, deal,
                            r.getString("code"), r.getString("description"),
                            r.getObject("raised_by_party_id", UUID.class),
                            NegotiationIssueStatus.valueOf(r.getString("status")), r.getString("resolution"),
                            r.getObject("resolved_by_party_id", UUID.class), r.getTimestamp("raised_at").toInstant(),
                            resolved == null ? null : resolved.toInstant(), r.getLong("issue_revision"),
                            r.getObject("withdrawn_by_party_id", UUID.class),
                            withdrawn == null ? null : withdrawn.toInstant()));
                }
            }
        }
        return issues;
    }
}
