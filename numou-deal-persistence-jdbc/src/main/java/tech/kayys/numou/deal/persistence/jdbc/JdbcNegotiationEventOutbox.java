package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.NegotiationEventEnvelope;
import tech.kayys.numou.deal.application.port.out.NegotiationEventOutbox;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Objects;

/** Appends versioned negotiation events to the same transaction as aggregate writes. */
public final class JdbcNegotiationEventOutbox implements NegotiationEventOutbox {
    @Override public void append(NegotiationEventEnvelope event) {
        Objects.requireNonNull(event, "event");
        try {
            JdbcConnectionContext.tenantScope(event.tenantId().toString());
            String sql = """
                INSERT INTO deal_outbox
                (event_id, tenant_id, event_type, schema_version, actor_id, actor_party_id,
                 correlation_id, causation_id, deal_id, resource_type, resource_id,
                 resource_revision, occurred_at, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, jsonb_build_object(
                    'eventId', ?, 'eventType', ?, 'schemaVersion', ?, 'tenantId', ?, 'actorId', ?,
                    'actorPartyId', ?, 'correlationId', ?, 'causationId', ?, 'dealId', ?,
                    'resourceType', ?, 'resourceId', ?, 'resourceRevision', ?, 'occurredAt', ?) || jsonb_build_object('data', ?::jsonb))
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, event.eventId()); statement.setObject(2, event.tenantId());
                statement.setString(3, event.eventType()); statement.setInt(4, event.schemaVersion());
                statement.setObject(5, event.actorId()); statement.setObject(6, event.actorPartyId());
                statement.setString(7, event.correlationId()); statement.setString(8, event.causationId());
                statement.setObject(9, event.dealId()); statement.setString(10, event.resourceType());
                statement.setObject(11, event.resourceId()); statement.setLong(12, event.resourceRevision());
                statement.setTimestamp(13, Timestamp.from(event.occurredAt()));
                statement.setObject(14, event.eventId()); statement.setString(15, event.eventType());
                statement.setInt(16, event.schemaVersion()); statement.setObject(17, event.tenantId());
                statement.setObject(18, event.actorId()); statement.setObject(19, event.actorPartyId());
                statement.setString(20, event.correlationId()); statement.setString(21, event.causationId());
                statement.setObject(22, event.dealId()); statement.setString(23, event.resourceType());
                statement.setObject(24, event.resourceId()); statement.setLong(25, event.resourceRevision());
                statement.setString(26, event.occurredAt().toString());
                statement.setString(27, EventDataJson.encode(event.data()));
                statement.executeUpdate();
            }
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to append negotiation event to outbox", failure);
        }
    }
}
