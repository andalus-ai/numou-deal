package tech.kayys.numou.deal.persistence.jdbc;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tech.kayys.numou.deal.domain.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JdbcNegotiationRoundStoreIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("deal")
                    .withUsername("owner").withPassword("owner");
    static JdbcTransactionBoundary transactions;
    static JdbcDealStore deals;
    static JdbcNegotiationRoundStore rounds;

    @BeforeAll static void prepareSchema() throws Exception {
        try (Connection c = POSTGRES.createConnection(""); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE deal_app LOGIN PASSWORD 'deal_app'");
        }
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").load().migrate();
        try (Connection c = POSTGRES.createConnection(""); Statement s = c.createStatement()) {
            s.execute("GRANT USAGE ON SCHEMA public TO deal_app");
            s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO deal_app");
            s.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO deal_app");
        }
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(POSTGRES.getJdbcUrl()); ds.setUser("deal_app"); ds.setPassword("deal_app");
        transactions = new JdbcTransactionBoundary(ds);
        deals = new JdbcDealStore(); rounds = new JdbcNegotiationRoundStore();
    }

    @Test void persistsRoundAndIssueResolutionHistoryAtomically() throws Exception {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), participant = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, participant);
        transactions.execute(() -> { deals.save(deal); return null; });

        NegotiationRound opened = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(6));
        transactions.execute(() -> { rounds.save(opened); return null; });
        NegotiationRound loaded = transactions.execute(() -> rounds.findById(tenant, opened.id()).orElseThrow());
        NegotiationIssue issue = NegotiationIssue.raise(deal, UUID.randomUUID(), initiator,
                "VALUATION", "Valuation methodology needs agreement", NOW.plusSeconds(7));
        NegotiationRound raised = loaded.raiseIssue(deal, issue, NOW.plusSeconds(7), loaded.revision());
        transactions.execute(() -> { rounds.save(raised); return null; });

        NegotiationRound beforeResolution = transactions.execute(() -> rounds.findById(tenant, opened.id()).orElseThrow());
        NegotiationRound resolved = beforeResolution.resolveIssue(deal, issue.id(), participant,
                "Independent valuation will be commissioned", NOW.plusSeconds(8), beforeResolution.revision());
        transactions.execute(() -> { rounds.save(resolved); return null; });

        NegotiationRound reloaded = transactions.execute(() -> rounds.findById(tenant, opened.id()).orElseThrow());
        NegotiationIssue persisted = reloaded.issues().getFirst();
        assertEquals(NegotiationRoundStatus.OPEN, reloaded.status());
        assertEquals(3, reloaded.revision());
        assertEquals(NegotiationIssueStatus.RESOLVED, persisted.status());
        assertEquals("Independent valuation will be commissioned", persisted.resolution());
        try (Connection c = POSTGRES.createConnection("");
             PreparedStatement s = c.prepareStatement("""
                     SELECT COUNT(*) FROM negotiation_issue_history
                     WHERE tenant_id = ? AND round_id = ? AND issue_id = ?
                     """)) {
            s.setObject(1, tenant); s.setObject(2, opened.id().value()); s.setObject(3, issue.id());
            try (ResultSet r = s.executeQuery()) { assertTrue(r.next()); assertEquals(2, r.getInt(1)); }
        }
    }

    @Test void tenantScopeHidesNegotiationRounds() {
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID();
        UUID initiator = UUID.randomUUID(), participant = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, participant);
        transactions.execute(() -> { deals.save(deal); return null; });
        NegotiationRound round = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(6));
        transactions.execute(() -> { rounds.save(round); return null; });
        assertTrue(transactions.execute(() -> rounds.findById(other, round.id()).isEmpty()));
    }

    @Test void staleRoundCannotOverwriteNewerRevision() {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), participant = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, participant);
        transactions.execute(() -> { deals.save(deal); return null; });
        NegotiationRound round = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(6));
        transactions.execute(() -> { rounds.save(round); return null; });
        NegotiationRound first = transactions.execute(() -> rounds.findById(tenant, round.id()).orElseThrow());
        NegotiationRound stale = transactions.execute(() -> rounds.findById(tenant, round.id()).orElseThrow());
        NegotiationIssue a = NegotiationIssue.raise(deal, UUID.randomUUID(), initiator, "A", "First issue", NOW.plusSeconds(7));
        NegotiationIssue b = NegotiationIssue.raise(deal, UUID.randomUUID(), participant, "B", "Stale issue", NOW.plusSeconds(7));
        first = first.raiseIssue(deal, a, NOW.plusSeconds(7), first.revision());
        stale = stale.raiseIssue(deal, b, NOW.plusSeconds(7), stale.revision());
        NegotiationRound firstUpdate = first;
        NegotiationRound staleUpdate = stale;
        transactions.execute(() -> { rounds.save(firstUpdate); return null; });
        assertThrows(OptimisticLockException.class,
                () -> transactions.execute(() -> { rounds.save(staleUpdate); return null; }));
    }

    private static final Instant NOW = Instant.parse("2026-12-29T06:00:00Z");
    private static Deal negotiatingDeal(UUID tenant, UUID initiator, UUID participant) {
        Deal deal = Deal.draft(DealId.newId(), tenant, initiator, DealType.INVESTMENT,
                "Joint venture", "Negotiation round persistence fixture", NOW);
        deal.invite(participant, Set.of(ParticipantRole.INVESTOR_CANDIDATE), NOW.plusSeconds(1), 0);
        deal.respondToInvitation(participant, true, NOW.plusSeconds(2), 1);
        deal.transitionTo(DealStatus.INITIATED, initiator, NOW.plusSeconds(3), "", 2);
        deal.transitionTo(DealStatus.DISCOVERY, initiator, NOW.plusSeconds(4), "", 3);
        deal.transitionTo(DealStatus.NEGOTIATION, initiator, NOW.plusSeconds(5), "", 4);
        return deal;
    }
}
