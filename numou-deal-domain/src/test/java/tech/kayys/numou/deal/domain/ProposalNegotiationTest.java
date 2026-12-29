package tech.kayys.numou.deal.domain;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProposalNegotiationTest {
    private static final Instant NOW = Instant.parse("2026-12-29T06:00:00Z");
    private final UUID tenant = UUID.randomUUID();
    private final UUID initiator = UUID.randomUUID();
    private final UUID investor = UUID.randomUUID();

    private Deal negotiatingDeal() {
        Deal deal = Deal.draft(DealId.newId(), tenant, initiator, DealType.INVESTMENT,
                "Joint venture", "Exploration", NOW);
        deal.invite(investor, Set.of(ParticipantRole.INVESTOR_CANDIDATE), NOW, 0);
        deal.respondToInvitation(investor, true, NOW.plusSeconds(1), 1);
        deal.transitionTo(DealStatus.INITIATED, initiator, NOW.plusSeconds(2), "", 2);
        deal.transitionTo(DealStatus.DISCOVERY, initiator, NOW.plusSeconds(3), "", 3);
        deal.transitionTo(DealStatus.NEGOTIATION, initiator, NOW.plusSeconds(4), "", 4);
        return deal;
    }

    private List<ProposalTerm> terms(String amount) {
        return List.of(
                new ProposalTerm("commercial.share", "Proposed share", ProposalValueType.DECIMAL, amount, "percent"),
                new ProposalTerm("delivery.model", "Delivery model", ProposalValueType.TEXT, "phased", null));
    }

    private Proposal proposal(Deal deal) {
        return Proposal.propose(ProposalId.newId(), deal, initiator, Set.of(investor),
                "Investment proposal", "Initial terms", "urn:numou:proposal:investment", 1,
                terms("25.00"), NOW.plusSeconds(5), NOW.plusSeconds(3600));
    }

    @Test void acceptedTermsPinTheExactImmutableRevision() {
        Deal deal = negotiatingDeal();
        Proposal proposal = proposal(deal);
        proposal.accept(deal, investor, 1, NOW.plusSeconds(6), 1);
        assertEquals(ProposalStatus.ACCEPTED, proposal.status());
        AcceptedTermsSnapshot snapshot = proposal.acceptedTerms().orElseThrow();
        assertEquals(1, snapshot.acceptedRevision().version());
        assertEquals(Set.of(investor), snapshot.acceptedByPartyIds());
        assertEquals("25", snapshot.acceptedRevision().terms().getFirst().canonicalValue());
        assertThrows(IllegalStateException.class,
                () -> proposal.accept(deal, investor, 1, NOW.plusSeconds(7), 2));
    }

    @Test void counterofferAppendsRevisionWithoutMutatingPriorTerms() {
        Deal deal = negotiatingDeal();
        Proposal proposal = proposal(deal);
        proposal.counterOffer(deal, investor, Set.of(initiator), "Counteroffer",
                "Revised terms", "urn:numou:proposal:investment", 1,
                terms("30"), NOW.plusSeconds(6), NOW.plusSeconds(3600), 1);
        assertEquals(2, proposal.currentRevision().version());
        assertEquals(1, proposal.currentRevision().supersedesVersion());
        assertEquals("25", proposal.revisions().getFirst().terms().getFirst().canonicalValue());
        assertEquals(ProposalResponseDecision.COUNTERED, proposal.responses().getFirst().decision());
        proposal.accept(deal, initiator, 2, NOW.plusSeconds(7), 2);
        assertEquals(ProposalStatus.ACCEPTED, proposal.status());
        assertEquals(2, proposal.acceptedTerms().orElseThrow().acceptedRevision().version());
    }

    @Test void rejectsResponsesFromNonRecipientsAndStaleRevisions() {
        Deal deal = negotiatingDeal();
        Proposal proposal = proposal(deal);
        assertThrows(IllegalArgumentException.class,
                () -> proposal.accept(deal, initiator, 1, NOW.plusSeconds(6), 1));
        assertThrows(IllegalArgumentException.class,
                () -> proposal.reject(deal, UUID.randomUUID(), 1, "Outsider", NOW.plusSeconds(6), 1));
        assertThrows(IllegalStateException.class,
                () -> proposal.accept(deal, investor, 2, NOW.plusSeconds(6), 1));
    }

    @Test void rejectionAndExpiryAreTerminal() {
        Deal rejectedDeal = negotiatingDeal();
        Proposal rejected = proposal(rejectedDeal);
        rejected.reject(rejectedDeal, investor, 1, "Not acceptable", NOW.plusSeconds(6), 1);
        assertEquals(ProposalStatus.REJECTED, rejected.status());
        assertThrows(IllegalStateException.class,
                () -> rejected.accept(rejectedDeal, investor, 1, NOW.plusSeconds(7), 2));

        Deal expiringDeal = negotiatingDeal();
        Proposal expiring = proposal(expiringDeal);
        expiring.expire(NOW.plusSeconds(3600), 1);
        assertEquals(ProposalStatus.EXPIRED, expiring.status());
    }

    @Test void negotiationRoundRequiresIssuesToBeResolvedBeforeClosing() {
        Deal deal = negotiatingDeal();
        Proposal proposal = proposal(deal);
        NegotiationRound round = NegotiationRound.open(deal, NegotiationRoundId.newId(), 1, NOW.plusSeconds(5));
        round = round.attachProposal(deal, proposal, NOW.plusSeconds(6), 1);
        NegotiationIssue issue = NegotiationIssue.raise(deal, UUID.randomUUID(), investor,
                "governance.scope", "Clarify reserved decisions", NOW.plusSeconds(7));
        round = round.raiseIssue(deal, issue, NOW.plusSeconds(7), 2);
        NegotiationRound openWithIssue = round;
        assertThrows(IllegalStateException.class, () -> openWithIssue.close(deal, NOW.plusSeconds(8), 3));
        round = round.resolveIssue(deal, issue.id(), initiator, "Reserved matters will be listed in the schedule.",
                NOW.plusSeconds(8), 3);
        round = round.close(deal, NOW.plusSeconds(9), 4);
        assertEquals(NegotiationRoundStatus.CLOSED, round.status());
        assertEquals(NegotiationIssueStatus.RESOLVED, round.issues().getFirst().status());
        NegotiationRound closedRound = round;
        assertThrows(IllegalStateException.class, () -> closedRound.cancel(deal, NOW.plusSeconds(10), 5));
    }

    @Test void proposalTermsValidateTypedCanonicalValues() {
        assertEquals("12.5", new ProposalTerm("metric.ratio", "Ratio", ProposalValueType.DECIMAL, "12.500", null).canonicalValue());
        assertThrows(IllegalArgumentException.class,
                () -> new ProposalTerm("metric.flag", "Flag", ProposalValueType.BOOLEAN, "yes", null));
        assertThrows(IllegalArgumentException.class,
                () -> new ProposalTerm("metric.ratio", "Ratio", ProposalValueType.DECIMAL, "not-a-number", null));
    }
}