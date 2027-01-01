package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.OutboxDelivery;
import tech.kayys.numou.deal.application.port.out.OutboxRelayStore;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * PostgreSQL outbox leasing adapter. Call every operation inside TransactionBoundary;
 * claim uses SKIP LOCKED so independent workers can drain the same tenant concurrently.
 */
public final class JdbcOutboxRelayStore implements OutboxRelayStore {
    @Override
    public List<OutboxDelivery> claim(UUID tenantId, UUID workerId, int batchSize, Duration lease, Instant now) {
        Objects.requireNonNull(tenantId); Objects.requireNonNull(workerId);
        Objects.requireNonNull(lease); Objects.requireNonNull(now);
        if (batchSize < 1 || batchSize > 500) throw new IllegalArgumentException("batchSize must be between 1 and 500");
        if (lease.isZero() || lease.isNegative()) throw new IllegalArgumentException("lease must be positive");
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            String sql = """
                WITH candidates AS (
                    SELECT event_id
                    FROM deal_outbox
                    WHERE tenant_id = ?
                      AND published_at IS NULL
                      AND dead_lettered_at IS NULL
                      AND available_at <= ?
                      AND (locked_by IS NULL OR lease_until <= ?)
                    ORDER BY created_at, event_id
                    FOR UPDATE SKIP LOCKED
                    LIMIT ?
                ), claimed AS (
                    UPDATE deal_outbox AS event
                    SET locked_by = ?, lease_token = gen_random_uuid(), lease_until = ?, attempts = attempts + 1
                    FROM candidates
                    WHERE event.tenant_id = ? AND event.event_id = candidates.event_id
                    RETURNING event.event_id
                )
                SELECT event.event_id, event.tenant_id, event.event_type, event.schema_version,
                    event.actor_id, event.actor_party_id, event.correlation_id, event.causation_id,
                    event.deal_id, event.resource_type, event.resource_id, event.resource_revision,
                    event.occurred_at, event.payload::text, event.attempts, event.locked_by,
                    event.lease_token, event.lease_until
                FROM deal_outbox AS event
                JOIN claimed ON claimed.event_id = event.event_id
                WHERE event.tenant_id = ?
                ORDER BY event.created_at, event.event_id
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, tenantId);
                statement.setTimestamp(2, Timestamp.from(now));
                statement.setTimestamp(3, Timestamp.from(now));
                statement.setInt(4, batchSize);
                statement.setObject(5, workerId);
                statement.setTimestamp(6, Timestamp.from(now.plus(lease)));
                statement.setObject(7, tenantId);
                statement.setObject(8, tenantId);
                try (var rows = statement.executeQuery()) {
                    List<OutboxDelivery> deliveries = new ArrayList<>();
                    while (rows.next()) {
                        deliveries.add(new OutboxDelivery(rows.getObject(1, UUID.class),
                                rows.getObject(2, UUID.class), rows.getString(3), rows.getInt(4),
                                rows.getObject(5, UUID.class), rows.getObject(6, UUID.class),
                                rows.getString(7), rows.getString(8),
                                rows.getObject(9, UUID.class), rows.getString(10), rows.getObject(11, UUID.class),
                                rows.getLong(12), rows.getTimestamp(13).toInstant(), rows.getString(14),
                                rows.getInt(15), rows.getObject(16, UUID.class),
                                rows.getObject(17, UUID.class), rows.getTimestamp(18).toInstant()));
                    }
                    return List.copyOf(deliveries);
                }
            }
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to claim outbox deliveries", failure);
        }
    }

    @Override
    public boolean acknowledge(UUID tenantId, UUID eventId, UUID leaseToken, Instant now) {
        return complete(tenantId, eventId, leaseToken, now, """
            UPDATE deal_outbox SET published_at = ?, locked_by = NULL, lease_token = NULL,
                lease_until = NULL, last_error = NULL
            WHERE tenant_id = ? AND event_id = ? AND lease_token = ? AND lease_until > ?
              AND published_at IS NULL AND dead_lettered_at IS NULL
            """);
    }

    @Override
    public boolean retry(UUID tenantId, UUID eventId, UUID leaseToken, Instant availableAt,
                         String failure, Instant now) {
        Objects.requireNonNull(availableAt); Objects.requireNonNull(failure);
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            try (var statement = JdbcConnectionContext.current().prepareStatement("""
                UPDATE deal_outbox
                SET available_at = ?, last_error = ?, locked_by = NULL, lease_token = NULL, lease_until = NULL
                WHERE tenant_id = ? AND event_id = ? AND lease_token = ? AND lease_until > ?
                  AND published_at IS NULL AND dead_lettered_at IS NULL
                """)) {
                statement.setTimestamp(1, Timestamp.from(availableAt));
                statement.setString(2, truncate(failure));
                statement.setObject(3, tenantId); statement.setObject(4, eventId);
                statement.setObject(5, leaseToken); statement.setTimestamp(6, Timestamp.from(now));
                return statement.executeUpdate() == 1;
            }
        } catch (SQLException failureSql) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to reschedule outbox delivery", failureSql);
        }
    }

    @Override
    public boolean deadLetter(UUID tenantId, UUID eventId, UUID leaseToken, String failure, Instant now) {
        Objects.requireNonNull(failure);
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            try (var statement = JdbcConnectionContext.current().prepareStatement("""
                UPDATE deal_outbox
                SET dead_lettered_at = ?, last_error = ?, locked_by = NULL, lease_token = NULL, lease_until = NULL
                WHERE tenant_id = ? AND event_id = ? AND lease_token = ? AND lease_until > ?
                  AND published_at IS NULL AND dead_lettered_at IS NULL
                """)) {
                statement.setTimestamp(1, Timestamp.from(now)); statement.setString(2, truncate(failure));
                statement.setObject(3, tenantId); statement.setObject(4, eventId);
                statement.setObject(5, leaseToken); statement.setTimestamp(6, Timestamp.from(now));
                return statement.executeUpdate() == 1;
            }
        } catch (SQLException failureSql) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to dead-letter outbox delivery", failureSql);
        }
    }

    private boolean complete(UUID tenantId, UUID eventId, UUID leaseToken, Instant now, String sql) {
        try {
            JdbcConnectionContext.tenantScope(tenantId.toString());
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setTimestamp(1, Timestamp.from(now)); statement.setObject(2, tenantId);
                statement.setObject(3, eventId); statement.setObject(4, leaseToken);
                statement.setTimestamp(5, Timestamp.from(now));
                return statement.executeUpdate() == 1;
            }
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to acknowledge outbox delivery", failure);
        }
    }

    private static String truncate(String failure) {
        return failure.length() <= 4000 ? failure : failure.substring(0, 4000);
    }
}
