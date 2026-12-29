package tech.kayys.numou.deal.persistence.jdbc;

import org.junit.jupiter.api.*;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.flywaydb.core.Flyway;
import tech.kayys.numou.deal.domain.*;
import javax.sql.DataSource;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class JdbcProposalStoreIntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine").withDatabaseName("deal")
                    .withUsername("owner").withPassword("owner");
    static JdbcTransactionBoundary transactions;
    static JdbcDealStore deals;
    static JdbcProposalStore proposals;

    @BeforeAll static void prepareSchema() throws Exception {
        try (Connection connection = POSTGRES.createConnection(""); Statement statement = connection.createStatement()) {
            statement.execute("CREATE ROLE deal_app LOGIN PASSWORD 'deal_app'");
        }
        Flyway.configure().dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration").load().migrate();
        try (Connection connection = POSTGRES.createConnection(""); Statement statement = connection.createStatement()) {
            statement.execute("GRANT USAGE ON SCHEMA public TO deal_app");
            statement.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO deal_app");
            statement.execute("GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO deal_app");
        }
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser("deal_app");
        dataSource.setPassword("deal_app");
        transactions = new JdbcTransactionBoundary(dataSource);
        deals = new JdbcDealStore();
        proposals = new JdbcProposalStore();
    }

    @Test void persistsImmutableCounterofferHistoryAndAcceptedSnapshot() {
        UUID tenant = UUID.randomUUID();
        UUID initiator = UUID.randomUUID();
        UUID investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        transactions.execute(() -> { deals.save(deal); return null; });

        Proposal proposal = Proposal.propose(ProposalId.newId(), deal, initiator, Set.of(investor),
                "Investment terms", "Initial offer", "urn:numou:proposal:investment", 1,
                terms("25"), NOW.plusSeconds(5), NOW.plusSeconds(3600));
        transactions.execute(() -> { proposals.save(proposal); return null; });
        Proposal loaded = transactions.execute(() -> proposals.findById(tenant, proposal.id()).orElseThrow());
        assertEquals(proposal.revisions(), loaded.revisions());
        assertEquals(proposal.responses(), loaded.responses());

        loaded.counterOffer(deal, investor, Set.of(initiator), "Counteroffer", "Revised offer",
                "urn:numou:proposal:investment", 1, terms("30"),
                NOW.plusSeconds(6), NOW.plusSeconds(3600), loaded.revision());
        transactions.execute(() -> { proposals.save(loaded); return null; });
        Proposal countered = transactions.execute(() -> proposals.findById(tenant, proposal.id()).orElseThrow());
        assertEquals(2, countered.revisions().size());
        assertEquals(1, countered.currentRevision().supersedesVersion());
        assertEquals(ProposalResponseDecision.COUNTERED, countered.responses().getFirst().decision());
        assertEquals("25", countered.revisions().getFirst().terms().getFirst().canonicalValue());

        countered.accept(deal, initiator, 2, NOW.plusSeconds(7), countered.revision());
        transactions.execute(() -> { proposals.save(countered); return null; });
        Proposal accepted = transactions.execute(() -> proposals.findById(tenant, proposal.id()).orElseThrow());
        assertEquals(ProposalStatus.ACCEPTED, accepted.status());
        assertEquals(2, accepted.acceptedTerms().orElseThrow().acceptedRevision().version());
        assertEquals(Set.of(initiator), accepted.acceptedTerms().orElseThrow().acceptedByPartyIds());
        assertEquals(3, accepted.revision());
    }

    @Test void tenantScopeHidesProposalFromAnotherTenant() {
        UUID tenant = UUID.randomUUID();
        UUID otherTenant = UUID.randomUUID();
        UUID initiator = UUID.randomUUID();
        UUID investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        transactions.execute(() -> { deals.save(deal); return null; });
        Proposal proposal = Proposal.propose(ProposalId.newId(), deal, initiator, Set.of(investor),
                "Tenant proposal", "Private", "urn:numou:proposal:investment", 1,
                terms("10"), NOW.plusSeconds(5), null);
        transactions.execute(() -> { proposals.save(proposal); return null; });
        assertTrue(transactions.execute(() -> proposals.findById(otherTenant, proposal.id()).isEmpty()));
    }

    @Test void staleProposalCannotOverwriteNewerNegotiationRevision() {
        UUID tenant = UUID.randomUUID();
        UUID initiator = UUID.randomUUID();
        UUID investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        transactions.execute(() -> { deals.save(deal); return null; });
        Proposal proposal = Proposal.propose(ProposalId.newId(), deal, initiator, Set.of(investor),
                "Concurrent proposal", "Initial", "urn:numou:proposal:investment", 1,
                terms("10"), NOW.plusSeconds(5), null);
        transactions.execute(() -> { proposals.save(proposal); return null; });
        Proposal first = transactions.execute(() -> proposals.findById(tenant, proposal.id()).orElseThrow());
        Proposal stale = transactions.execute(() -> proposals.findById(tenant, proposal.id()).orElseThrow());
        first.counterOffer(deal, investor, Set.of(initiator), "First counter", "First",
                "urn:numou:proposal:investment", 1, terms("20"), NOW.plusSeconds(6), null, 1);
        stale.counterOffer(deal, investor, Set.of(initiator), "Stale counter", "Stale",
                "urn:numou:proposal:investment", 1, terms("30"), NOW.plusSeconds(6), null, 1);
        transactions.execute(() -> { proposals.save(first); return null; });
        assertThrows(OptimisticLockException.class,
                () -> transactions.execute(() -> { proposals.save(stale); return null; }));
    }

    @Test void databaseRejectsMutationOfProposalRevisionHistory() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID initiator = UUID.randomUUID();
        UUID investor = UUID.randomUUID();
        Deal deal = negotiatingDeal(tenant, initiator, investor);
        transactions.execute(() -> { deals.save(deal); return null; });
        Proposal proposal = Proposal.propose(ProposalId.newId(), deal, initiator, Set.of(investor),
                "Append only", "Immutable revision", "urn:numou:proposal:investment", 1,
                terms("15"), NOW.plusSeconds(5), null);
        transactions.execute(() -> { proposals.save(proposal); return null; });
        assertThrows(JdbcPersistenceException.class, () -> transactions.execute(() -> {
            try (Connection connection = POSTGRES.createConnection("");
                 PreparedStatement statement = connection.prepareStatement(
                         "UPDATE proposal_revisions SET title = 'tampered' WHERE tenant_id = ? AND proposal_id = ?")) {
                statement.setObject(1, tenant);
                statement.setObject(2, proposal.id().value());
                statement.executeUpdate();
            } catch (SQLException failure) {
                throw new JdbcPersistenceException("Expected immutable history trigger", failure);
            }
            return null;
        }));
    }

    private static final Instant NOW = Instant.parse("2026-12-29T06:00:00Z");

    private static Deal negotiatingDeal(UUID tenant, UUID initiator, UUID investor) {
        Deal deal = Deal.draft(DealId.newId(), tenant, initiator, DealType.INVESTMENT,
                "Joint venture", "Negotiation persistence fixture", NOW);
        deal.invite(investor, Set.of(ParticipantRole.INVESTOR_CANDIDATE), NOW.plusSeconds(1), 0);
        deal.respondToInvitation(investor, true, NOW.plusSeconds(2), 1);
        deal.transitionTo(DealStatus.INITIATED, initiator, NOW.plusSeconds(3), "", 2);
        deal.transitionTo(DealStatus.DISCOVERY, initiator, NOW.plusSeconds(4), "", 3);
        deal.transitionTo(DealStatus.NEGOTIATION, initiator, NOW.plusSeconds(5), "", 4);
        return deal;
    }

    private static List<ProposalTerm> terms(String amount) {
        return List.of(new ProposalTerm("commercial.share", "Proposed share",
                ProposalValueType.DECIMAL, amount, "percent"));
    }
}