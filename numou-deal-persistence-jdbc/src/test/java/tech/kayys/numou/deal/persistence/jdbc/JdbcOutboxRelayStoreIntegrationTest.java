package tech.kayys.numou.deal.persistence.jdbc;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.sql.*;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JdbcOutboxRelayStoreIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("deal")
                    .withUsername("owner").withPassword("owner");
    static JdbcTransactionBoundary tx;
    static JdbcOutboxRelayStore relay;
    static final Instant NOW = Instant.parse("2026-12-30T00:00:00Z");

    @BeforeAll static void setup() throws Exception {
        try (Connection c = POSTGRES.createConnection(""); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE deal_app LOGIN PASSWORD 'deal_app'");
        }
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), "owner", "owner")
                .locations("classpath:db/migration").load().migrate();
        try (Connection c = POSTGRES.createConnection(""); Statement s = c.createStatement()) {
            s.execute("GRANT USAGE ON SCHEMA public TO deal_app");
            s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO deal_app");
            s.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO deal_app");
        }
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(POSTGRES.getJdbcUrl()); ds.setUser("deal_app"); ds.setPassword("deal_app");
        tx = new JdbcTransactionBoundary(ds);
        relay = new JdbcOutboxRelayStore();
    }

    @Test void claimsAndAcknowledgesOnlyForCurrentLeaseOwner() {
        UUID tenant = UUID.randomUUID(), event = insertEvent(tenant);
        UUID worker = UUID.randomUUID();
        List<tech.kayys.numou.deal.application.OutboxDelivery> claimed =
                tx.execute(() -> relay.claim(tenant, worker, 10, Duration.ofSeconds(30), NOW));
        assertEquals(1, claimed.size());
        assertEquals(1, claimed.getFirst().attempts());
        assertNotNull(claimed.getFirst().actorId());
        assertEquals(claimed.getFirst().actorId(), claimed.getFirst().actorPartyId());
        assertEquals("correlation", claimed.getFirst().correlationId());
        assertNull(claimed.getFirst().causationId());
        assertFalse(tx.execute(() -> relay.acknowledge(tenant, event, UUID.randomUUID(), NOW.plusSeconds(1))));
        assertTrue(tx.execute(() -> relay.acknowledge(tenant, event,
                claimed.getFirst().leaseToken(), NOW.plusSeconds(1))));
        assertTrue(tx.execute(() -> relay.claim(tenant, UUID.randomUUID(), 10,
                Duration.ofSeconds(30), NOW.plusSeconds(2))).isEmpty());
    }

    @Test void expiredLeaseCanBeReclaimedAndOldOwnerCannotAcknowledge() {
        UUID tenant = UUID.randomUUID(), event = insertEvent(tenant);
        UUID sameWorker = UUID.randomUUID();
        var original = tx.execute(() -> relay.claim(tenant, sameWorker, 1, Duration.ofSeconds(10), NOW));
        var reclaimed = tx.execute(() -> relay.claim(tenant, sameWorker, 1,
                Duration.ofSeconds(10), NOW.plusSeconds(11)));
        assertEquals(1, original.size());
        assertEquals(1, reclaimed.size());
        assertEquals(2, reclaimed.getFirst().attempts());
        assertNotEquals(original.getFirst().leaseToken(), reclaimed.getFirst().leaseToken());
        assertFalse(tx.execute(() -> relay.acknowledge(tenant, event,
                original.getFirst().leaseToken(), NOW.plusSeconds(12))));
        assertTrue(tx.execute(() -> relay.acknowledge(tenant, event,
                reclaimed.getFirst().leaseToken(), NOW.plusSeconds(12))));
    }

    @Test void retryHonorsAvailabilityAndDeadLetterIsTerminal() {
        UUID tenant = UUID.randomUUID(), event = insertEvent(tenant), worker = UUID.randomUUID();
        var firstClaim = tx.execute(() -> relay.claim(tenant, worker, 1, Duration.ofMinutes(1), NOW));
        assertTrue(tx.execute(() -> relay.retry(tenant, event, firstClaim.getFirst().leaseToken(),
                NOW.plusSeconds(60), "temporary broker outage", NOW.plusSeconds(1))));
        assertTrue(tx.execute(() -> relay.claim(tenant, UUID.randomUUID(), 1,
                Duration.ofMinutes(1), NOW.plusSeconds(59))).isEmpty());
        UUID retryWorker = UUID.randomUUID();
        var secondClaim = tx.execute(() -> relay.claim(tenant, retryWorker, 1,
                Duration.ofMinutes(1), NOW.plusSeconds(60)));
        assertEquals(2, secondClaim.getFirst().attempts());
        assertTrue(tx.execute(() -> relay.deadLetter(tenant, event, secondClaim.getFirst().leaseToken(),
                "retry limit reached", NOW.plusSeconds(61))));
        assertTrue(tx.execute(() -> relay.claim(tenant, UUID.randomUUID(), 1,
                Duration.ofMinutes(1), NOW.plusSeconds(120))).isEmpty());
    }

    @Test void tenantScopePreventsCrossTenantClaims() {
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID();
        insertEvent(tenant);
        assertTrue(tx.execute(() -> relay.claim(other, UUID.randomUUID(), 10,
                Duration.ofSeconds(30), NOW)).isEmpty());
    }

    private static UUID insertEvent(UUID tenant) {
        UUID event = UUID.randomUUID(), actor = UUID.randomUUID(), deal = UUID.randomUUID();
        tx.execute(() -> {
            try {
                JdbcConnectionContext.tenantScope(tenant.toString());
                try (PreparedStatement s = JdbcConnectionContext.current().prepareStatement("""
                    INSERT INTO deal_outbox(event_id, tenant_id, event_type, schema_version,
                        actor_id, actor_party_id, correlation_id, deal_id, resource_type,
                        resource_id, resource_revision, occurred_at, payload, available_at)
                    VALUES (?, ?, 'test.event', 1, ?, ?, 'correlation', ?, 'DEAL', ?, 0, ?, '{}'::jsonb, ?)
                    """)) {
                    s.setObject(1, event); s.setObject(2, tenant); s.setObject(3, actor);
                    s.setObject(4, actor); s.setObject(5, deal); s.setObject(6, deal);
                    s.setTimestamp(7, Timestamp.from(NOW)); s.setTimestamp(8, Timestamp.from(NOW));
                    s.executeUpdate();
                }
                return null;
            } catch (SQLException failure) {
                JdbcConnectionContext.markRollbackOnly();
                throw new JdbcPersistenceException("Unable to insert outbox test fixture", failure);
            }
        });
        return event;
    }
}
