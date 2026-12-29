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
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("deal").withUsername("owner").withPassword("owner");
    static JdbcTransactionBoundary tx;
    static JdbcDealStore deals;
    static JdbcProposalStore proposals;
    static JdbcNegotiationRoundStore rounds;
    private static final Instant NOW = Instant.parse("2026-12-29T06:00:00Z");

    @BeforeAll static void setup() throws Exception {
        try (Connection c = POSTGRES.createConnection(""); Statement s = c.createStatement()) {
            s.execute("CREATE ROLE deal_app LOGIN PASSWORD 'deal_app'");
        }
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), "owner", "owner").locations("classpath:db/migration").load().migrate();
        try (Connection c = POSTGRES.createConnection(""); Statement s = c.createStatement()) {
            s.execute("GRANT USAGE ON SCHEMA public TO deal_app");
            s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO deal_app");
            s.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO deal_app");
        }
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setURL(POSTGRES.getJdbcUrl()); ds.setUser("deal_app"); ds.setPassword("deal_app");
        tx = new JdbcTransactionBoundary(ds); deals = new JdbcDealStore();
        proposals = new JdbcProposalStore(); rounds = new JdbcNegotiationRoundStore();
    }

    @Test void persistsRoundProposalReferencesAndCompleteIssueHistory() throws Exception {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        tx.execute(() -> { deals.save(deal); return null; });
        Proposal proposal = Proposal.propose(ProposalId.newId(), deal, initiator, Set.of(investor),
                "Terms", "Initial proposal", "urn:numou:proposal:investment", 1,
                List.of(new ProposalTerm("share", "Share", ProposalValueType.DECIMAL, "20", "percent")),
                NOW.plusSeconds(6), null);
        tx.execute(() -> { proposals.save(proposal); return null; });

        NegotiationRound round = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(7));
        NegotiationRoundId roundId = round.id();
        persist(round);
        round = round.attachProposal(deal, proposal, NOW.plusSeconds(8), round.revision());
        persist(round);
        NegotiationIssue issue1 = NegotiationIssue.raise(deal, UUID.randomUUID(), initiator,
                "VALUATION", "Clarify valuation basis", NOW.plusSeconds(9));
        round = round.raiseIssue(deal, issue1, NOW.plusSeconds(9), round.revision());
        persist(round);

        round = load(tenant, roundId);
        round = round.resolveIssue(deal, issue1.id(), investor, "Independent valuation agreed",
                NOW.plusSeconds(10), round.revision());
        persist(round);
        NegotiationIssue issue2 = NegotiationIssue.raise(deal, UUID.randomUUID(), investor,
                "TIMELINE", "Discuss optional timeline", NOW.plusSeconds(11));
        round = round.raiseIssue(deal, issue2, NOW.plusSeconds(11), round.revision());
        persist(round);
        round = round.withdrawIssue(deal, issue2.id(), investor, NOW.plusSeconds(12), round.revision());
        persist(round);
        round = round.close(deal, NOW.plusSeconds(13), round.revision());
        persist(round);

        NegotiationRound loaded = load(tenant, roundId);
        assertEquals(NegotiationRoundStatus.CLOSED, loaded.status());
        assertEquals(Set.of(proposal.id()), loaded.proposalIds());
        NegotiationIssue resolved = loaded.issues().stream().filter(i -> i.id().equals(issue1.id())).findFirst().orElseThrow();
        assertEquals(NegotiationIssueStatus.RESOLVED, resolved.status());
        assertEquals(investor, resolved.resolvedByPartyId());
        assertEquals("Independent valuation agreed", resolved.resolution());
        NegotiationIssue withdrawn = loaded.issues().stream().filter(i -> i.id().equals(issue2.id())).findFirst().orElseThrow();
        assertEquals(NegotiationIssueStatus.WITHDRAWN, withdrawn.status());
        assertEquals(investor, withdrawn.withdrawnByPartyId());
        assertEquals(NOW.plusSeconds(12), withdrawn.withdrawnAt());
        assertEquals(List.of("RAISED", "RESOLVED", "RAISED", "WITHDRAWN"), history(tenant, roundId));
    }

    @Test void tenantScopeHidesRoundFromAnotherTenant() {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        tx.execute(() -> { deals.save(deal); return null; });
        NegotiationRound round = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(7));
        persist(round);
        assertTrue(tx.execute(() -> rounds.findById(UUID.randomUUID(), round.id()).isEmpty()));
    }

    @Test void staleRoundCannotOverwriteNewerState() {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        tx.execute(() -> { deals.save(deal); return null; });
        NegotiationRound original = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(7));
        persist(original);
        NegotiationRound first = load(tenant, original.id()), stale = load(tenant, original.id());
        NegotiationRound cancelled = first.cancel(deal, NOW.plusSeconds(8), first.revision());
        NegotiationRound closed = stale.close(deal, NOW.plusSeconds(8), stale.revision());
        persist(cancelled);
        assertThrows(OptimisticLockException.class, () -> persist(closed));
    }

    @Test void roundAndIssueHistoryRollbackTogether() throws Exception {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        tx.execute(() -> { deals.save(deal); return null; });
        NegotiationRound round = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(7));
        NegotiationIssue issue = NegotiationIssue.raise(deal, UUID.randomUUID(), initiator,
                "RISK", "Clarify delivery risk", NOW.plusSeconds(8));
        NegotiationRound withIssue = round.raiseIssue(deal, issue, NOW.plusSeconds(8), round.revision());
        assertThrows(IllegalStateException.class, () -> tx.execute(() -> {
            rounds.save(withIssue); throw new IllegalStateException("force rollback");
        }));
        assertTrue(tx.execute(() -> rounds.findById(tenant, round.id()).isEmpty()));
        assertEquals(List.of(), history(tenant, round.id()));
    }

    private static void persist(NegotiationRound round) {
        tx.execute(() -> { rounds.save(round); return null; });
    }
    private static NegotiationRound load(UUID tenant, NegotiationRoundId id) {
        return tx.execute(() -> rounds.findById(tenant, id).orElseThrow());
    }
    private static List<String> history(UUID tenant, NegotiationRoundId id) throws SQLException {
        try (Connection c = POSTGRES.createConnection(""); PreparedStatement scope =
                c.prepareStatement("SELECT set_config('app.tenant_id', ?, false)")) {
            scope.setString(1, tenant.toString()); scope.execute();
            try (PreparedStatement s = c.prepareStatement("""
                    SELECT event_type FROM negotiation_issue_history
                    WHERE tenant_id = ? AND round_id = ? ORDER BY occurred_at, issue_id, issue_revision
                    """)) {
                s.setObject(1, tenant); s.setObject(2, id.value());
                try (ResultSet r = s.executeQuery()) {
                    List<String> events = new ArrayList<>(); while (r.next()) events.add(r.getString(1));
                    return events;
                }
            }
        }
    }
    private static Deal negotiatingDeal(UUID tenant, UUID initiator, UUID investor) {
        Deal deal = Deal.draft(DealId.newId(), tenant, initiator, DealType.INVESTMENT,
                "Joint venture", "Negotiation round persistence fixture", NOW);
        deal.invite(investor, Set.of(ParticipantRole.INVESTOR_CANDIDATE), NOW.plusSeconds(1), 0);
        deal.respondToInvitation(investor, true, NOW.plusSeconds(2), 1);
        deal.transitionTo(DealStatus.INITIATED, initiator, NOW.plusSeconds(3), "", 2);
        deal.transitionTo(DealStatus.DISCOVERY, initiator, NOW.plusSeconds(4), "", 3);
        deal.transitionTo(DealStatus.NEGOTIATION, initiator, NOW.plusSeconds(5), "", 4);
        return deal;
    }
}