package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.port.out.NegotiationRoundStore;
import tech.kayys.numou.deal.domain.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** PostgreSQL adapter for negotiation rounds and their append-only issue audit trail. */
public final class JdbcNegotiationRoundStore implements NegotiationRoundStore {
    @Override
    public Optional<NegotiationRound> findById(UUID tenantId, NegotiationRoundId roundId) {
        Objects.requireNonNull(tenantId); Objects.requireNonNull(roundId);
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            Connection connection = JdbcConnectionContext.current();
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT deal_id, round_number, status, opened_at, closed_at, revision
                    FROM negotiation_rounds WHERE tenant_id = ? AND round_id = ?
                    """)) {
                statement.setObject(1, tenantId);
                statement.setObject(2, roundId.value());
                try (ResultSet row = statement.executeQuery()) {
                    if (!row.next()) return Optional.empty();
                    DealId dealId = new DealId(row.getObject("deal_id", UUID.class));
                    Set<ProposalId> proposalIds = loadProposalIds(connection, tenantId, roundId.value());
                    List<NegotiationIssue> issues = loadIssues(connection, tenantId, roundId.value());
                    Timestamp closed = row.getTimestamp("closed_at");
                    return Optional.of(new NegotiationRound(tenantId, roundId, dealId,
                            row.getInt("round_number"), NegotiationRoundStatus.valueOf(row.getString("status")),
                            proposalIds, issues, row.getTimestamp("opened_at").toInstant(),
                            closed == null ? null : closed.toInstant(), row.getLong("revision")));
                }
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to load negotiation round " + roundId.value(), failure);
        }
    }

    @Override
    public void save(NegotiationRound round) {
        Objects.requireNonNull(round);
        try {
            JdbcConnectionContext.tenantScope(round.tenantId().toString());
            Connection connection = JdbcConnectionContext.current();
            Optional<Long> stored = currentRevision(connection, round.tenantId(), round.id().value());
            long previousRevision;
            if (stored.isEmpty()) {
                if (round.revision() != 1)
                    throw new OptimisticLockException("New negotiation round must begin at revision one");
                insertRound(connection, round);
                previousRevision = 0;
            } else {
                previousRevision = stored.get();
                if (round.revision() != previousRevision + 1)
                    throw new OptimisticLockException("Negotiation round " + round.id().value()
                            + " changed since revision " + previousRevision + " was loaded");
                try (PreparedStatement statement = connection.prepareStatement("""
                        UPDATE negotiation_rounds
                        SET status = ?, closed_at = ?, revision = ?
                        WHERE tenant_id = ? AND round_id = ? AND revision = ?
                        """)) {
                    statement.setString(1, round.status().name());
                    if (round.closedAt() == null) statement.setNull(2, Types.TIMESTAMP_WITH_TIMEZONE);
                    else statement.setTimestamp(2, Timestamp.from(round.closedAt()));
                    statement.setLong(3, round.revision());
                    statement.setObject(4, round.tenantId());
                    statement.setObject(5, round.id().value());
                    statement.setLong(6, previousRevision);
                    if (statement.executeUpdate() != 1)
                        throw new OptimisticLockException("Negotiation round was concurrently modified");
                }
            }
            appendProposalReferences(connection, round);
            appendIssues(connection, round, previousRevision == 0);
        } catch (OptimisticLockException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw failure;
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to save negotiation round " + round.id().value(), failure);
        } catch (RuntimeException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw failure;
        }
    }

    private static Optional<Long> currentRevision(Connection c, UUID tenant, UUID round) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(
                "SELECT revision FROM negotiation_rounds WHERE tenant_id = ? AND round_id = ?")) {
            s.setObject(1, tenant); s.setObject(2, round);
            try (ResultSet r = s.executeQuery()) { return r.next() ? Optional.of(r.getLong(1)) : Optional.empty(); }
        }
    }

    private static void insertRound(Connection c, NegotiationRound round) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO negotiation_rounds(
                    tenant_id, round_id, deal_id, round_number, status, opened_at, closed_at, revision)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
            s.setObject(3, round.dealId().value()); s.setInt(4, round.number());
            s.setString(5, round.status().name()); s.setTimestamp(6, Timestamp.from(round.openedAt()));
            if (round.closedAt() == null) s.setNull(7, Types.TIMESTAMP_WITH_TIMEZONE);
            else s.setTimestamp(7, Timestamp.from(round.closedAt()));
            s.setLong(8, round.revision()); s.executeUpdate();
        }
    }

    private static void appendProposalReferences(Connection c, NegotiationRound round) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO negotiation_round_proposals(tenant_id, round_id, proposal_id)
                VALUES (?, ?, ?) ON CONFLICT (tenant_id, round_id, proposal_id) DO NOTHING
                """)) {
            for (ProposalId id : round.proposalIds()) {
                s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
                s.setObject(3, id.value()); s.addBatch();
            }
            s.executeBatch();
        }
        long count;
        try (PreparedStatement s = c.prepareStatement("""
                SELECT COUNT(*) FROM negotiation_round_proposals
                WHERE tenant_id = ? AND round_id = ?
                """)) {
            s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
            try (ResultSet r = s.executeQuery()) { r.next(); count = r.getLong(1); }
        }
        if (count != round.proposalIds().size())
            throw new IllegalStateException("persisted round proposal references differ from aggregate");
    }

    private static void appendIssues(Connection c, NegotiationRound round, boolean newRound) throws SQLException {
        for (NegotiationIssue issue : round.issues()) {
            Optional<NegotiationIssue> stored = loadIssues(c, round.tenantId(), round.id().value())
                    .stream().filter(existing -> existing.id().equals(issue.id())).findFirst();
            if (stored.isEmpty()) {
                if (issue.revision() != 1)
                    throw new OptimisticLockException("New negotiation issue must begin at revision one");
                insertIssue(c, round, issue);
                appendIssueEvent(c, round, issue, "RAISED", issue.raisedByPartyId(), issue.raisedAt());
            } else if (issue.revision() == stored.get().revision()) {
                if (!stored.get().equals(issue))
                    throw new IllegalStateException("negotiation issue state is immutable within a revision");
            } else if (issue.revision() == stored.get().revision() + 1) {
                NegotiationIssue previous = stored.get();
                if (previous.status() != NegotiationIssueStatus.OPEN
                        || !previous.code().equals(issue.code())
                        || !previous.description().equals(issue.description())
                        || !previous.raisedByPartyId().equals(issue.raisedByPartyId())
                        || !previous.raisedAt().equals(issue.raisedAt()))
                    throw new IllegalStateException("negotiation issue identity and terminal state are immutable");
                updateIssue(c, round, issue, previous.revision());
                if (issue.status() == NegotiationIssueStatus.RESOLVED)
                    appendIssueEvent(c, round, issue, "RESOLVED", issue.resolvedByPartyId(), issue.resolvedAt());
                else if (issue.status() == NegotiationIssueStatus.WITHDRAWN)
                    appendIssueEvent(c, round, issue, "WITHDRAWN", issue.withdrawnByPartyId(), issue.withdrawnAt());
                else throw new IllegalStateException("unsupported negotiation issue state transition");
            } else {
                throw new OptimisticLockException("Negotiation issue history contains a revision gap");
            }
        }
        if (!newRound) {
            long persistedCount;
            try (PreparedStatement s = c.prepareStatement("""
                    SELECT COUNT(*) FROM negotiation_round_issues WHERE tenant_id = ? AND round_id = ?
                    """)) {
                s.setObject(1, round.tenantId()); s.setObject(2, round.id().value());
                try (ResultSet r = s.executeQuery()) { r.next(); persistedCount = r.getLong(1); }
            }
            if (persistedCount != round.issues().size())
                throw new IllegalStateException("negotiation issue removal is not supported");
        }
    }

    private static void insertIssue(Connection c, NegotiationRound round, NegotiationIssue issue) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO negotiation_round_issues(
                    tenant_id, round_id, issue_id, deal_id, code, description, raised_by_party_id,
                    status, resolution, resolved_by_party_id, raised_at, resolved_at,
                    withdrawn_by_party_id, withdrawn_at, revision)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            bindIssue(s, round, issue); s.executeUpdate();
        }
    }

    private static void updateIssue(Connection c, NegotiationRound round, NegotiationIssue issue,
                                    long expectedRevision) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                UPDATE negotiation_round_issues SET status = ?, resolution = ?,
                    resolved_by_party_id = ?, resolved_at = ?, withdrawn_by_party_id = ?,
                    withdrawn_at = ?, revision = ?
                WHERE tenant_id = ? AND round_id = ? AND issue_id = ? AND revision = ?
                """)) {
            s.setString(1, issue.status().name()); s.setString(2, issue.resolution());
            s.setObject(3, issue.resolvedByPartyId());
            if (issue.resolvedAt() == null) s.setNull(4, Types.TIMESTAMP_WITH_TIMEZONE);
            else s.setTimestamp(4, Timestamp.from(issue.resolvedAt()));
            s.setObject(5, issue.withdrawnByPartyId());
            if (issue.withdrawnAt() == null) s.setNull(6, Types.TIMESTAMP_WITH_TIMEZONE);
            else s.setTimestamp(6, Timestamp.from(issue.withdrawnAt()));
            s.setLong(7, issue.revision()); s.setObject(8, round.tenantId());
            s.setObject(9, round.id().value()); s.setObject(10, issue.id()); s.setLong(11, expectedRevision);
            if (s.executeUpdate() != 1) throw new OptimisticLockException("Negotiation issue was concurrently modified");
        }
    }

    private static void bindIssue(PreparedStatement s, NegotiationRound round, NegotiationIssue issue)
            throws SQLException {
        s.setObject(1, round.tenantId()); s.setObject(2, round.id().value()); s.setObject(3, issue.id());
        s.setObject(4, issue.dealId().value()); s.setString(5, issue.code()); s.setString(6, issue.description());
        s.setObject(7, issue.raisedByPartyId()); s.setString(8, issue.status().name());
        s.setString(9, issue.resolution()); s.setObject(10, issue.resolvedByPartyId());
        s.setTimestamp(11, Timestamp.from(issue.raisedAt()));
        if (issue.resolvedAt() == null) s.setNull(12, Types.TIMESTAMP_WITH_TIMEZONE);
        else s.setTimestamp(12, Timestamp.from(issue.resolvedAt()));
        s.setObject(13, issue.withdrawnByPartyId());
        if (issue.withdrawnAt() == null) s.setNull(14, Types.TIMESTAMP_WITH_TIMEZONE);
        else s.setTimestamp(14, Timestamp.from(issue.withdrawnAt()));
        s.setLong(15, issue.revision());
    }

    private static void appendIssueEvent(Connection c, NegotiationRound round, NegotiationIssue issue,
                                         String eventType, UUID actorId, Instant occurredAt) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("""
                INSERT INTO negotiation_issue_history(
                    tenant_id, round_id, issue_id, issue_revision, event_type, actor_party_id,
                    occurred_at, resolution)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            s.setObject(1, round.tenantId()); s.setObject(2, round.id().value()); s.setObject(3, issue.id());
            s.setLong(4, issue.revision()); s.setString(5, eventType); s.setObject(6, actorId);
            s.setTimestamp(7, Timestamp.from(occurredAt));
            s.setString(8, issue.status() == NegotiationIssueStatus.RESOLVED ? issue.resolution() : "");
            s.executeUpdate();
        }
    }

    private static Set<ProposalId> loadProposalIds(Connection c, UUID tenant, UUID round) throws SQLException {
        Set<ProposalId> result = new LinkedHashSet<>();
        try (PreparedStatement s = c.prepareStatement("""
                SELECT proposal_id FROM negotiation_round_proposals
                WHERE tenant_id = ? AND round_id = ? ORDER BY proposal_id
                """)) {
            s.setObject(1, tenant); s.setObject(2, round);
            try (ResultSet r = s.executeQuery()) { while (r.next()) result.add(new ProposalId(r.getObject(1, UUID.class))); }
        }
        return Set.copyOf(result);
    }

    private static List<NegotiationIssue> loadIssues(Connection c, UUID tenant, UUID round) throws SQLException {
        List<NegotiationIssue> result = new ArrayList<>();
        try (PreparedStatement s = c.prepareStatement("""
                SELECT issue_id, deal_id, code, description, raised_by_party_id, status, resolution,
                       resolved_by_party_id, raised_at, resolved_at, withdrawn_by_party_id, withdrawn_at, revision
                FROM negotiation_round_issues WHERE tenant_id = ? AND round_id = ? ORDER BY raised_at, issue_id
                """)) {
            s.setObject(1, tenant); s.setObject(2, round);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) {
                    Timestamp resolved = r.getTimestamp("resolved_at");
                    Timestamp withdrawn = r.getTimestamp("withdrawn_at");
                    result.add(new NegotiationIssue(r.getObject("issue_id", UUID.class), tenant,
                            new DealId(r.getObject("deal_id", UUID.class)), r.getString("code"),
                            r.getString("description"), r.getObject("raised_by_party_id", UUID.class),
                            NegotiationIssueStatus.valueOf(r.getString("status")), r.getString("resolution"),
                            r.getObject("resolved_by_party_id", UUID.class), r.getTimestamp("raised_at").toInstant(),
                            resolved == null ? null : resolved.toInstant(), r.getLong("revision"),
                            r.getObject("withdrawn_by_party_id", UUID.class),
                            withdrawn == null ? null : withdrawn.toInstant()));
                }
            }
        }
        return List.copyOf(result);
    }
}