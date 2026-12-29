package tech.kayys.numou.deal.persistence.jdbc;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tech.kayys.numou.deal.application.DealEventEnvelope;
import tech.kayys.numou.deal.application.NegotiationEventEnvelope;
import tech.kayys.numou.deal.domain.DealId;
import java.sql.*;
import java.time.Instant;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JdbcOutboxJsonIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("deal")
                    .withUsername("owner").withPassword("owner");
    static JdbcTransactionBoundary tx;
    static JdbcDealEventOutbox dealOutbox;
    static JdbcNegotiationEventOutbox negotiationOutbox;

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
        dealOutbox = new JdbcDealEventOutbox();
        negotiationOutbox = new JdbcNegotiationEventOutbox();
    }

    @Test void jsonbBuilderPreservesQuotesBackslashesAndControlCharacters() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID(), party = UUID.randomUUID();
        UUID dealId = UUID.randomUUID(), resourceId = UUID.randomUUID();
        String eventType = "deal.event\nwith quote \" and slash \\";
        Instant at = Instant.parse("2026-12-30T00:00:00Z");
        tx.execute(() -> {
            dealOutbox.append(new DealEventEnvelope(UUID.randomUUID(), eventType, 1, tenant, actor, party,
                    "correlation", null, new DealId(dealId), 0, at));
            negotiationOutbox.append(new NegotiationEventEnvelope(UUID.randomUUID(), eventType, 1,
                    tenant, actor, party, "correlation", null, dealId, "ROUND", resourceId, 1, at));
            assertEquals(eventType, payloadEventType(dealId, "DEAL", dealId));
            assertEquals(eventType, payloadEventType(dealId, "ROUND", resourceId));
            return null;
        });
    }

    @Test void outboxAppendsParticipateInCallerRollback() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID(), party = UUID.randomUUID();
        UUID dealId = UUID.randomUUID(), resourceId = UUID.randomUUID();
        Instant at = Instant.parse("2026-12-30T00:00:00Z");
        assertThrows(IllegalStateException.class, () -> tx.execute(() -> {
            dealOutbox.append(new DealEventEnvelope(UUID.randomUUID(), "deal.created", 1,
                    tenant, actor, party, "correlation", null, new DealId(dealId), 0, at));
            negotiationOutbox.append(new NegotiationEventEnvelope(UUID.randomUUID(), "deal.round-opened", 1,
                    tenant, actor, party, "correlation", null, dealId, "ROUND", resourceId, 1, at));
            throw new IllegalStateException("rollback probe");
        }));
        tx.execute(() -> {
            setTenantScope(tenant);
            assertEquals(0, outboxCount(tenant));
            return null;
        });
    }

    private static void setTenantScope(UUID tenant) {
        try {
            JdbcConnectionContext.tenantScope(tenant.toString());
        } catch (SQLException failure) {
            throw new AssertionError("Unable to set tenant scope", failure);
        }
    }

    private static int outboxCount(UUID tenant) {
        try (PreparedStatement s = JdbcConnectionContext.current().prepareStatement(
                "SELECT COUNT(*) FROM deal_outbox WHERE tenant_id = ?")) {
            s.setObject(1, tenant);
            try (ResultSet r = s.executeQuery()) { assertTrue(r.next()); return r.getInt(1); }
        } catch (SQLException failure) {
            throw new AssertionError("Unable to count outbox events", failure);
        }
    }

    private static String payloadEventType(UUID dealId, String resourceType, UUID resourceId) {
        try (PreparedStatement s = JdbcConnectionContext.current().prepareStatement("""
                SELECT payload ->> 'eventType' FROM deal_outbox
                WHERE tenant_id = current_setting('app.tenant_id')::uuid
                  AND deal_id = ? AND resource_type = ? AND resource_id = ?
                ORDER BY occurred_at DESC LIMIT 1
                """)) {
            s.setObject(1, dealId); s.setString(2, resourceType); s.setObject(3, resourceId);
            try (ResultSet r = s.executeQuery()) { assertTrue(r.next()); return r.getString(1); }
        } catch (SQLException failure) {
            throw new AssertionError("Unable to read outbox JSON payload", failure);
        }
    }
}
