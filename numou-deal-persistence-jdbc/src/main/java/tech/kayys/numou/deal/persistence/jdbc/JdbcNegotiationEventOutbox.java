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
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, event.eventId()); statement.setObject(2, event.tenantId());
                statement.setString(3, event.eventType()); statement.setInt(4, event.schemaVersion());
                statement.setObject(5, event.actorId()); statement.setObject(6, event.actorPartyId());
                statement.setString(7, event.correlationId()); statement.setString(8, event.causationId());
                statement.setObject(9, event.dealId().value()); statement.setString(10, event.resourceType());
                statement.setObject(11, event.resourceId()); statement.setLong(12, event.resourceRevision());
                statement.setTimestamp(13, Timestamp.from(event.occurredAt()));
                statement.setString(14, "{\"eventId\":\"" + event.eventId()
                    + "\",\"eventType\":\"" + escape(event.eventType())
                    + "\",\"schemaVersion\":" + event.schemaVersion()
                    + ",\"dealId\":\"" + event.dealId()
                    + "\",\"resourceType\":\"" + escape(event.resourceType())
                    + "\",\"resourceId\":\"" + event.resourceId()
                    + "\",\"resourceRevision\":" + event.resourceRevision() + "}");
                statement.executeUpdate();
            }
        } catch (SQLException failure) {
            throw new JdbcPersistenceException("Unable to append negotiation event to outbox", failure);
        }
    }
    private static String escape(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\""); }
}