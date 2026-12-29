package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.port.out.DealStore;
import tech.kayys.numou.deal.domain.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** PostgreSQL adapter; parent and child rows are persisted atomically in the caller's transaction. */
public final class JdbcDealStore implements DealStore {
 @Override public Optional<Deal> findById(UUID tenantId, DealId dealId) {
  Objects.requireNonNull(tenantId); Objects.requireNonNull(dealId);
  try {
   JdbcConnectionContext.tenantScope(tenantId.toString());
   Connection c=JdbcConnectionContext.current();
   try(PreparedStatement s=c.prepareStatement("""
    SELECT initiator_party_id,deal_type,title,description,created_at,status,revision
    FROM deals WHERE tenant_id=? AND deal_id=?""")) {
    s.setObject(1,tenantId); s.setObject(2,dealId.value());
    try(ResultSet r=s.executeQuery()) {
     if(!r.next()) return Optional.empty();
     UUID initiator=r.getObject("initiator_party_id",UUID.class);
     DealType type=DealType.valueOf(r.getString("deal_type"));
     String title=r.getString("title"), description=r.getString("description");
     Instant created=r.getTimestamp("created_at").toInstant();
     DealStatus status=DealStatus.valueOf(r.getString("status")); long revision=r.getLong("revision");
     return Optional.of(Deal.reconstitute(dealId,tenantId,initiator,type,title,description,created,status,
       revision,loadParticipants(c,tenantId,dealId.value()),loadTransitions(c,tenantId,dealId.value())));
    }
   }
  } catch(SQLException e) { throw new JdbcPersistenceException("Unable to load Deal "+dealId.value(),e); }
 }
 @Override public void save(Deal deal) {
  Objects.requireNonNull(deal);
  try {
   JdbcConnectionContext.tenantScope(deal.tenantId().toString());
   Connection c=JdbcConnectionContext.current();
   Optional<Long> stored=currentRevision(c,deal.tenantId(),deal.id().value());
   if(stored.isEmpty()) insert(c,deal);
   else {
    String sql="UPDATE deals SET status=?,revision=?,title=?,description=? WHERE tenant_id=? AND deal_id=? AND revision=?";
    try(PreparedStatement s=c.prepareStatement(sql)) {
     s.setString(1,deal.status().name()); s.setLong(2,deal.revision());
     s.setString(3,deal.title()); s.setString(4,deal.description());
     s.setObject(5,deal.tenantId()); s.setObject(6,deal.id().value()); s.setLong(7,deal.expectedStoredRevision());
     if(s.executeUpdate()!=1) throw new OptimisticLockException("Deal "+deal.id().value()+" changed since revision "+deal.expectedStoredRevision()+" was loaded");
    }
    replaceChildren(c,deal);
   }
  } catch(OptimisticLockException e) { JdbcConnectionContext.markRollbackOnly(); throw e; }
    catch(SQLException e) { JdbcConnectionContext.markRollbackOnly(); throw new JdbcPersistenceException("Unable to save Deal "+deal.id().value(),e); }
 }
 private static Optional<Long> currentRevision(Connection c,UUID tenant,UUID id)throws SQLException {
  try(PreparedStatement s=c.prepareStatement("SELECT revision FROM deals WHERE tenant_id=? AND deal_id=?")) {
   s.setObject(1,tenant); s.setObject(2,id);
   try(ResultSet r=s.executeQuery()){return r.next()?Optional.of(r.getLong(1)):Optional.empty();}
  }
 }
 private static void insert(Connection c,Deal d)throws SQLException {
  try(PreparedStatement s=c.prepareStatement("""
   INSERT INTO deals(tenant_id,deal_id,initiator_party_id,deal_type,title,description,created_at,status,revision)
   VALUES(?,?,?,?,?,?,?,?,?)""")) {
   s.setObject(1,d.tenantId());s.setObject(2,d.id().value());s.setObject(3,d.initiatorPartyId());
   s.setString(4,d.type().name());s.setString(5,d.title());s.setString(6,d.description());
   s.setTimestamp(7,Timestamp.from(d.createdAt()));s.setString(8,d.status().name());s.setLong(9,d.revision());s.executeUpdate();
  }
  replaceChildren(c,d);
 }
 private static void replaceChildren(Connection c,Deal d)throws SQLException {
  try(PreparedStatement p=c.prepareStatement("DELETE FROM deal_participants WHERE tenant_id=? AND deal_id=?");
      PreparedStatement t=c.prepareStatement("DELETE FROM deal_transitions WHERE tenant_id=? AND deal_id=?")) {
   p.setObject(1,d.tenantId());p.setObject(2,d.id().value());p.executeUpdate();
   t.setObject(1,d.tenantId());t.setObject(2,d.id().value());t.executeUpdate();
  }
  try(PreparedStatement s=c.prepareStatement("""
   INSERT INTO deal_participants(tenant_id,deal_id,party_id,roles,participant_status,invited_at,responded_at)
   VALUES(?,?,?,?,?,?,?)""")) {
   for(DealParticipant p:d.participants().values()) {
    s.setObject(1,d.tenantId());s.setObject(2,d.id().value());s.setObject(3,p.partyId());
    String[] roles=p.roles().stream().map(Enum::name).sorted().toArray(String[]::new);
    s.setArray(4,c.createArrayOf("text",roles));s.setString(5,p.status().name());
    s.setTimestamp(6,Timestamp.from(p.invitedAt()));
    if(p.respondedAt()==null)s.setNull(7,Types.TIMESTAMP_WITH_TIMEZONE);else s.setTimestamp(7,Timestamp.from(p.respondedAt()));
    s.addBatch();
   } s.executeBatch();
  }
  try(PreparedStatement s=c.prepareStatement("""
   INSERT INTO deal_transitions(tenant_id,deal_id,transition_revision,from_status,to_status,actor_id,occurred_at,reason)
   VALUES(?,?,?,?,?,?,?,?)""")) {
   for(DealTransition t:d.transitions()) {
    s.setObject(1,d.tenantId());s.setObject(2,d.id().value());s.setLong(3,t.revision());
    if(t.from()==null)s.setNull(4,Types.VARCHAR);else s.setString(4,t.from().name());
    s.setString(5,t.to().name());s.setObject(6,t.actorId());s.setTimestamp(7,Timestamp.from(t.occurredAt()));
    s.setString(8,t.reason());s.addBatch();
   } s.executeBatch();
  }
 }
 private static Map<UUID,DealParticipant> loadParticipants(Connection c,UUID tenant,UUID id)throws SQLException {
  Map<UUID,DealParticipant> out=new LinkedHashMap<>();
  try(PreparedStatement s=c.prepareStatement("""
   SELECT party_id,roles,participant_status,invited_at,responded_at FROM deal_participants
   WHERE tenant_id=? AND deal_id=? ORDER BY party_id""")) {
   s.setObject(1,tenant);s.setObject(2,id);
   try(ResultSet r=s.executeQuery()){while(r.next()){
    UUID party=r.getObject("party_id",UUID.class); java.sql.Array a=r.getArray("roles");
    String[] names=(String[])a.getArray();Set<ParticipantRole> roles=new LinkedHashSet<>();
    for(String name:names)roles.add(ParticipantRole.valueOf(name));a.free();
    Timestamp response=r.getTimestamp("responded_at");
    out.put(party,new DealParticipant(party,roles,ParticipantStatus.valueOf(r.getString("participant_status")),
      r.getTimestamp("invited_at").toInstant(),response==null?null:response.toInstant()));
   }}
  } return out;
 }
 private static List<DealTransition> loadTransitions(Connection c,UUID tenant,UUID id)throws SQLException {
  List<DealTransition> out=new ArrayList<>();
  try(PreparedStatement s=c.prepareStatement("""
   SELECT from_status,to_status,actor_id,occurred_at,reason,transition_revision FROM deal_transitions
   WHERE tenant_id=? AND deal_id=? ORDER BY transition_revision""")) {
   s.setObject(1,tenant);s.setObject(2,id);
   try(ResultSet r=s.executeQuery()){while(r.next()){
    String from=r.getString("from_status");
    out.add(new DealTransition(from==null?null:DealStatus.valueOf(from),DealStatus.valueOf(r.getString("to_status")),
     r.getObject("actor_id",UUID.class),r.getTimestamp("occurred_at").toInstant(),r.getString("reason"),r.getLong("transition_revision")));
   }}
  } return out;
 }
}
