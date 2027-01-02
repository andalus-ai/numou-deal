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
import tech.kayys.numou.deal.application.DealEventData;
import tech.kayys.numou.deal.application.NegotiationRoundEventData;
import tech.kayys.numou.deal.application.DueDiligenceEventData;
import tech.kayys.numou.deal.application.port.out.DueDiligenceEventEnvelope;
import tech.kayys.numou.deal.domain.DealId;
import tech.kayys.numou.deal.domain.DealType;
import tech.kayys.numou.deal.domain.DealStatus;
import tech.kayys.numou.deal.domain.NegotiationRoundStatus;
import tech.kayys.numou.deal.domain.DueDiligenceStatus;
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
    static JdbcDueDiligenceEventOutbox dueDiligenceOutbox;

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
        dueDiligenceOutbox = new JdbcDueDiligenceEventOutbox();
    }

    @Test void jsonbBuilderPreservesQuotesBackslashesAndControlCharacters() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID(), party = UUID.randomUUID();
        UUID dealId = UUID.randomUUID(), resourceId = UUID.randomUUID(), diligenceCaseId = UUID.randomUUID();
        String eventType = "deal.event\nwith quote \" and slash \\";
        Instant at = Instant.parse("2026-12-30T00:00:00Z");
        tx.execute(() -> {
            dealOutbox.append(new DealEventEnvelope(UUID.randomUUID(), eventType, 2, tenant, actor, party,
                    "correlation", null, new DealId(dealId), 0, at, new DealEventData(DealType.INVESTMENT, DealStatus.DRAFT, 1, 1)));
            negotiationOutbox.append(new NegotiationEventEnvelope(UUID.randomUUID(), eventType, 2,
                    tenant, actor, party, "correlation", null, dealId, "ROUND", resourceId, 1, at,
                    new NegotiationRoundEventData(1, NegotiationRoundStatus.OPEN, 0, 0)));
            dueDiligenceOutbox.append(new DueDiligenceEventEnvelope(UUID.randomUUID(), "deal.due-diligence-opened", 2,
                    tenant, actor, party, "correlation", null, dealId, diligenceCaseId, 0, at,
                    new DueDiligenceEventData(DueDiligenceStatus.OPEN, 2, 0, 0)));
            assertEquals(eventType, payloadEventType(dealId, "DEAL", dealId));
            assertEquals(eventType, payloadEventType(dealId, "ROUND", resourceId));
            assertEquals(tenant.toString(), payloadField(dealId, "DEAL", dealId, "tenantId"));
            assertEquals(actor.toString(), payloadField(dealId, "DEAL", dealId, "actorId"));
            assertEquals(party.toString(), payloadField(dealId, "DEAL", dealId, "actorPartyId"));
            assertEquals("correlation", payloadField(dealId, "DEAL", dealId, "correlationId"));
            assertNull(payloadField(dealId, "DEAL", dealId, "causationId"));
            assertEquals(at.toString(), payloadField(dealId, "DEAL", dealId, "occurredAt"));
            assertEquals(tenant.toString(), payloadField(dealId, "ROUND", resourceId, "tenantId"));
            assertEquals(actor.toString(), payloadField(dealId, "ROUND", resourceId, "actorId"));
            assertEquals(party.toString(), payloadField(dealId, "ROUND", resourceId, "actorPartyId"));
            assertEquals(at.toString(), payloadField(dealId, "ROUND", resourceId, "occurredAt"));
            assertEquals("INVESTMENT", payloadDataField(dealId, "DEAL", dealId, "dealType"));
            assertEquals("DRAFT", payloadDataField(dealId, "DEAL", dealId, "status"));
            assertEquals("1", payloadDataField(dealId, "DEAL", dealId, "acceptedParticipantCount"));
            assertEquals("negotiationRound", payloadDataField(dealId, "ROUND", resourceId, "kind"));
            assertEquals("OPEN", payloadDataField(dealId, "ROUND", resourceId, "status"));
            assertEquals("dueDiligence", payloadDataField(dealId, "DUE_DILIGENCE", diligenceCaseId, "kind"));
            assertEquals("2", payloadDataField(dealId, "DUE_DILIGENCE", diligenceCaseId, "checklistItemCount"));
            return null;
        });
    }

    @Test void outboxAppendsParticipateInCallerRollback() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID(), party = UUID.randomUUID();
        UUID dealId = UUID.randomUUID(), resourceId = UUID.randomUUID();
        Instant at = Instant.parse("2026-12-30T00:00:00Z");
        assertThrows(IllegalStateException.class, () -> tx.execute(() -> {
            dealOutbox.append(new DealEventEnvelope(UUID.randomUUID(), "deal.created", 2,
                    tenant, actor, party, "correlation", null, new DealId(dealId), 0, at, new DealEventData(DealType.INVESTMENT, DealStatus.DRAFT, 1, 1)));
            negotiationOutbox.append(new NegotiationEventEnvelope(UUID.randomUUID(), "deal.round-opened", 2,
                    tenant, actor, party, "correlation", null, dealId, "ROUND", resourceId, 1, at,
                    new NegotiationRoundEventData(1, NegotiationRoundStatus.OPEN, 0, 0)));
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

    private static String payloadDataField(UUID dealId, String resourceType, UUID resourceId, String field) {
        try (PreparedStatement s = JdbcConnectionContext.current().prepareStatement("""
                SELECT payload -> 'data' ->> ? FROM deal_outbox
                WHERE tenant_id = current_setting('app.tenant_id')::uuid
                  AND deal_id = ? AND resource_type = ? AND resource_id = ?
                ORDER BY occurred_at DESC LIMIT 1
                """)) {
            s.setString(1, field); s.setObject(2, dealId); s.setString(3, resourceType); s.setObject(4, resourceId);
            try (ResultSet r = s.executeQuery()) { assertTrue(r.next()); return r.getString(1); }
        } catch (SQLException failure) {
            throw new AssertionError("Unable to read outbox event data", failure);
        }
    }

    private static String payloadEventType(UUID dealId, String resourceType, UUID resourceId) {
        return payloadField(dealId, resourceType, resourceId, "eventType");
    }

    private static String payloadField(UUID dealId, String resourceType, UUID resourceId, String field) {
        try (PreparedStatement s = JdbcConnectionContext.current().prepareStatement("""
                SELECT payload ->> ? FROM deal_outbox
                WHERE tenant_id = current_setting('app.tenant_id')::uuid
                  AND deal_id = ? AND resource_type = ? AND resource_id = ?
                ORDER BY occurred_at DESC LIMIT 1
                """)) {
            s.setString(1, field); s.setObject(2, dealId); s.setString(3, resourceType); s.setObject(4, resourceId);
            try (ResultSet r = s.executeQuery()) { assertTrue(r.next()); return r.getString(1); }
        } catch (SQLException failure) {
            throw new AssertionError("Unable to read outbox JSON payload", failure);
        }
    }
}
