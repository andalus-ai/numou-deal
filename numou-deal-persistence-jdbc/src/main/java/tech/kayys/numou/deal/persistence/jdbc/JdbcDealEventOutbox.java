package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.DealEventEnvelope;
import tech.kayys.numou.deal.application.port.out.EventOutbox;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Objects;

/** Persists Deal lifecycle events in the same transaction as the aggregate mutation. */
public final class JdbcDealEventOutbox implements EventOutbox {
 @Override public void append(DealEventEnvelope event) {
  Objects.requireNonNull(event,"event");
  try {
   JdbcConnectionContext.tenantScope(event.tenantId().toString());
   String sql="""
    INSERT INTO deal_outbox(event_id,tenant_id,event_type,schema_version,actor_id,actor_party_id,
      correlation_id,causation_id,deal_id,resource_type,resource_id,resource_revision,occurred_at,payload)
    VALUES(?,?,?,?,?,?,?,?,?,'DEAL',?,?,?,CAST(? AS jsonb))
    """;
   try(var s=JdbcConnectionContext.current().prepareStatement(sql)) {
    s.setObject(1,event.eventId());s.setObject(2,event.tenantId());s.setString(3,event.eventType());
    s.setInt(4,event.schemaVersion());s.setObject(5,event.actorId());s.setObject(6,event.actorPartyId());
    s.setString(7,event.correlationId());s.setString(8,event.causationId());
    s.setObject(9,event.aggregateId().value());s.setObject(10,event.aggregateId().value());
    s.setLong(11,event.aggregateRevision());s.setTimestamp(12,Timestamp.from(event.occurredAt()));
    s.setString(13,"{\"eventId\":\""+event.eventId()+"\",\"eventType\":\""+escape(event.eventType())
      +"\",\"schemaVersion\":"+event.schemaVersion()+",\"dealId\":\""+event.aggregateId().value()
      +"\",\"aggregateRevision\":"+event.aggregateRevision()+"}");
    s.executeUpdate();
   }
  } catch(SQLException failure) {
   JdbcConnectionContext.markRollbackOnly();
   throw new JdbcPersistenceException("Unable to append Deal event to outbox",failure);
  }
 }
 private static String escape(String value){return value.replace("\\","\\\\").replace("\"","\\\"");}
}
