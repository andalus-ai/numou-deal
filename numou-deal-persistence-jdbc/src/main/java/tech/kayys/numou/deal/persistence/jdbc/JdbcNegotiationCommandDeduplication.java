package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.application.NegotiationCommandReceipt;
import tech.kayys.numou.deal.application.port.out.NegotiationCommandDeduplication;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped durable idempotency adapter. Call find/record inside TransactionBoundary. */
public final class JdbcNegotiationCommandDeduplication implements NegotiationCommandDeduplication {
    @Override public Optional<NegotiationCommandReceipt> find(CommandContext context) {
        Objects.requireNonNull(context, "context");
        try {
            JdbcConnectionContext.tenantScope(context.tenantId().toString());
            // A missing row cannot be protected by SELECT FOR UPDATE. Serialize the
            // tenant/actor/key tuple before lookup so concurrent first-use requests replay safely.
            try (var lock = JdbcConnectionContext.current().prepareStatement(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")) {
                lock.setString(1, context.tenantId() + ":" + context.actorId() + ":" + context.idempotencyKey());
                lock.execute();
            }
            String sql = """
                SELECT request_fingerprint, resource_type, resource_id, deal_id
                FROM deal_command_deduplication
                WHERE tenant_id = ? AND actor_id = ? AND idempotency_key = ?
                FOR UPDATE
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, context.tenantId()); statement.setObject(2, context.actorId());
                statement.setString(3, context.idempotencyKey());
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) return Optional.empty();
                    return Optional.of(new NegotiationCommandReceipt(rows.getString(1), rows.getString(2),
                            rows.getObject(3, UUID.class), rows.getObject(4, UUID.class)));
                }
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to read negotiation idempotency record", failure);
        }
    }

    @Override public void record(CommandContext context, NegotiationCommandReceipt receipt) {
        Objects.requireNonNull(context, "context"); Objects.requireNonNull(receipt, "receipt");
        try {
            JdbcConnectionContext.tenantScope(context.tenantId().toString());
            String sql = """
                INSERT INTO deal_command_deduplication
                (tenant_id, actor_id, idempotency_key, request_fingerprint, resource_type,
                 resource_id, deal_id, correlation_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, context.tenantId()); statement.setObject(2, context.actorId());
                statement.setString(3, context.idempotencyKey()); statement.setString(4, receipt.fingerprint());
                statement.setString(5, receipt.resourceType()); statement.setObject(6, receipt.resourceId());
                statement.setObject(7, receipt.dealId()); statement.setString(8, context.correlationId());
                statement.setTimestamp(9, Timestamp.from(context.occurredAt()));
                statement.executeUpdate();
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to record negotiation idempotency result", failure);
        }
    }
}