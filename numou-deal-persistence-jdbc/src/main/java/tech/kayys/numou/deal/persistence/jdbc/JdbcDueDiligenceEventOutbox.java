package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.port.out.DueDiligenceEventEnvelope;
import tech.kayys.numou.deal.application.port.out.DueDiligenceEventOutbox;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Objects;

/** Appends due-diligence events atomically with their case mutations. */
public final class JdbcDueDiligenceEventOutbox implements DueDiligenceEventOutbox {
    @Override public void append(DueDiligenceEventEnvelope event) {
        Objects.requireNonNull(event, "event");
        try {
            JdbcConnectionContext.tenantScope(event.tenantId().toString());
            String sql = """
                INSERT INTO deal_outbox
                (event_id, tenant_id, event_type, schema_version, actor_id, actor_party_id,
                 correlation_id, causation_id, deal_id, resource_type, resource_id,
                 resource_revision, occurred_at, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DUE_DILIGENCE', ?, ?, ?, (
                    jsonb_build_object(
                        'eventId', ?, 'eventType', ?, 'schemaVersion', ?, 'tenantId', ?,
                        'actorId', ?, 'actorPartyId', ?, 'correlationId', ?, 'causationId', ?,
                        'dealId', ?, 'resourceType', 'DUE_DILIGENCE', 'resourceId', ?,
                        'resourceRevision', ?, 'occurredAt', ?
                    ) || jsonb_build_object('data', ?::jsonb)
                ))
                """;
            try (var statement = JdbcConnectionContext.current().prepareStatement(sql)) {
                statement.setObject(1, event.eventId()); statement.setObject(2, event.tenantId());
                statement.setString(3, event.eventType()); statement.setInt(4, event.schemaVersion());
                statement.setObject(5, event.actorId()); statement.setObject(6, event.actorPartyId());
                statement.setString(7, event.correlationId()); statement.setString(8, event.causationId());
                statement.setObject(9, event.dealId()); statement.setObject(10, event.caseId());
                statement.setLong(11, event.resourceRevision()); statement.setTimestamp(12, Timestamp.from(event.occurredAt()));
                statement.setObject(13, event.eventId()); statement.setString(14, event.eventType());
                statement.setInt(15, event.schemaVersion()); statement.setObject(16, event.tenantId());
                statement.setObject(17, event.actorId()); statement.setObject(18, event.actorPartyId());
                statement.setString(19, event.correlationId()); statement.setString(20, event.causationId());
                statement.setObject(21, event.dealId()); statement.setObject(22, event.caseId());
                statement.setLong(23, event.resourceRevision()); statement.setString(24, event.occurredAt().toString());
                statement.setString(25, EventDataJson.encode(event.data()));
                statement.executeUpdate();
            }
        } catch (SQLException failure) {
            JdbcConnectionContext.markRollbackOnly();
            throw new JdbcPersistenceException("Unable to append due-diligence event to outbox", failure);
        }
    }
}
