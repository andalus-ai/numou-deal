package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.DealEventEnvelope;
import tech.kayys.numou.deal.application.port.out.EventOutbox;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Objects;

/** Persists Deal lifecycle events in the same transaction as the aggregate mutation. */
public final class JdbcDealEventOutbox implements EventOutbox {
    @Override public void append(DealEventEnvelope event) {
        Objects.requireNonNull(event, "event");
        try {
            JdbcConnectionContext.tenantScope(event.tenantId().toString());
            String sql = """
                INSERT INTO deal_outbox(event_id, tenant_id, event_type, schema_version, actor_id, actor_party_id,
                    correlation_id, causation_id, deal_id, resource_type, resource_id,
                    resource_revision, occurred_at, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DEAL', ?, ?, ?, jsonb_build_object(
                    'eventId', ?, 'eventType', ?, 'schemaVersion', ?, 'tenantId', ?, 'actorId', ?,
                    'actorPartyId', ?, 'correlationId', ?, 'causationId', ?, 'dealId', ?,
                    'aggregateRevision', ?, 'occurredAt', ?) || jsonb_build_object('data', ?::jsonb))
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, event.eventId()); statement.setObject(2, event.tenantId());
                statement.setString(3, event.eventType()); statement.setInt(4, event.schemaVersion());
                statement.setObject(5, event.actorId()); statement.setObject(6, event.actorPartyId());
                statement.setString(7, event.correlationId()); statement.setString(8, event.causationId());
                statement.setObject(9, event.aggregateId().value()); statement.setObject(10, event.aggregateId().value());
                statement.setLong(11, event.aggregateRevision()); statement.setTimestamp(12, Timestamp.from(event.occurredAt()));
                statement.setObject(13, event.eventId()); statement.setString(14, event.eventType());
                statement.setInt(15, event.schemaVersion()); statement.setObject(16, event.tenantId());
                statement.setObject(17, event.actorId()); statement.setObject(18, event.actorPartyId());
                statement.setString(19, event.correlationId()); statement.setString(20, event.causationId());
                statement.setObject(21, event.aggregateId().value());
                statement.setLong(22, event.aggregateRevision());
                statement.setString(23, event.occurredAt().toString());
                statement.setString(24, EventDataJson.encode(event.data()));
                statement.executeUpdate();
            }
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to append Deal event to outbox", failure);
        }
    }
}
