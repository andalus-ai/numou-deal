package tech.kayys.numou.deal.persistence.jdbc;

import org.junit.jupiter.api.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.postgresql.ds.PGSimpleDataSource;
import tech.kayys.numou.deal.domain.*;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JdbcDealStoreIntegrationTest {
 @Container static final PostgreSQLContainer<?> POSTGRES =
   new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("deal").withUsername("owner").withPassword("owner");
 static DataSource appDataSource;
 static JdbcTransactionBoundary transactions;
 static JdbcDealStore store;
 @BeforeAll static void prepareSchema() throws Exception {
  try(Connection c=POSTGRES.createConnection(""); Statement s=c.createStatement()) {
   s.execute("CREATE ROLE deal_app LOGIN PASSWORD 'deal_app'");
   executeResource(c,"/db/migration/V001__deal_outbox_and_idempotency.sql");
   executeResource(c,"/db/migration/V002__deal_aggregate.sql");
   s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO deal_app");
   s.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO deal_app");
  }
  PGSimpleDataSource ds=new PGSimpleDataSource();
  ds.setURL(POSTGRES.getJdbcUrl()); ds.setUser("deal_app"); ds.setPassword("deal_app");
  appDataSource=ds; transactions=new JdbcTransactionBoundary(appDataSource); store=new JdbcDealStore();
 }
 private static void executeResource(Connection c,String name)throws Exception {
  String sql=new String(Objects.requireNonNull(JdbcDealStoreIntegrationTest.class.getResourceAsStream(name)).readAllBytes(),StandardCharsets.UTF_8);
  try(Statement s=c.createStatement()){for(String statement:sql.split(";"))if(!statement.isBlank())s.execute(statement);}
 }
 @Test void savesAndRehydratesAggregateIncludingParticipantsAndTransitions() {
  UUID tenant=UUID.randomUUID(), initiator=UUID.randomUUID(), invited=UUID.randomUUID();
  Deal deal=Deal.draft(DealId.newId(),tenant,initiator,DealType.INVESTMENT,"Growth capital","",Instant.parse("2026-12-29T00:00:00Z"));
  deal.transitionTo(DealStatus.INITIATED,initiator,Instant.parse("2026-12-29T00:01:00Z"),"Opened",0);
  deal.invite(invited,Set.of(ParticipantRole.INVESTOR_CANDIDATE),Instant.parse("2026-12-29T00:02:00Z"),1);
  transactions.execute(()->{store.save(deal);return null;});
  Deal loaded=transactions.execute(()->store.findById(tenant,deal.id()).orElseThrow());
  assertEquals(deal.id(),loaded.id());assertEquals(deal.status(),loaded.status());
  assertEquals(deal.revision(),loaded.revision());assertEquals(deal.participants(),loaded.participants());
  assertEquals(deal.transitions(),loaded.transitions());
 }
 @Test void rowLevelSecurityHidesOtherTenantsAggregate() {
  UUID tenantA=UUID.randomUUID(),tenantB=UUID.randomUUID(),initiator=UUID.randomUUID();
  Deal deal=Deal.draft(DealId.newId(),tenantA,initiator,DealType.PARTNERSHIP,"Tenant A","",Instant.now());
  transactions.execute(()->{store.save(deal);return null;});
  assertTrue(transactions.execute(()->store.findById(tenantB,deal.id()).isEmpty()));
 }
 @Test void optimisticLockRejectsStaleAggregateUpdate() {
  UUID tenant=UUID.randomUUID(),initiator=UUID.randomUUID();
  Deal original=Deal.draft(DealId.newId(),tenant,initiator,DealType.INVESTMENT,"Concurrent","",Instant.now());
  transactions.execute(()->{store.save(original);return null;});
  Deal first=transactions.execute(()->store.findById(tenant,original.id()).orElseThrow());
  Deal stale=transactions.execute(()->store.findById(tenant,original.id()).orElseThrow());
  first.transitionTo(DealStatus.INITIATED,initiator,Instant.now(),"first",0);
  stale.transitionTo(DealStatus.INITIATED,initiator,Instant.now(),"stale",0);
  transactions.execute(()->{store.save(first);return null;});
  assertThrows(OptimisticLockException.class,()->transactions.execute(()->{store.save(stale);return null;}));
 }
}
