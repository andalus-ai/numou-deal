package tech.kayys.numou.deal.application;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.deal.domain.*;

class NegotiationApplicationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-29T06:00:00Z");
    private final UUID tenant = UUID.randomUUID();
    private final UUID initiatorParty = UUID.randomUUID();
    private final UUID investorParty = UUID.randomUUID();
    private final MemoryDeals deals = new MemoryDeals();
    private final MemoryProposals proposals = new MemoryProposals();
    private final MemoryRounds rounds = new MemoryRounds();
    private final MemoryKeys keys = new MemoryKeys();
    private final List<NegotiationEventEnvelope> events = new ArrayList<>();
    private final List<DealAction> authorized = new ArrayList<>();
    private final NegotiationApplicationService service = new NegotiationApplicationService(
            deals, proposals, rounds,
            (context, action, dealId, target) -> authorized.add(action),
            new UnitOfWork() { public <T> T execute(Work<T> work) { return work.run(); } },
            keys, events::add);

    private CommandContext context(UUID actor, UUID party, String key, long seconds) {
        return new CommandContext(tenant, actor, party, "corr-negotiation", null,
                key, NOW.plusSeconds(seconds));
    }

    private Deal negotiatingDeal() {
        Deal deal = Deal.draft(DealId.newId(), tenant, initiatorParty,
                DealType.INVESTMENT, "Joint venture", "Exploration", NOW);
        deal.invite(investorParty, Set.of(ParticipantRole.INVESTOR_CANDIDATE), NOW.plusSeconds(1), 0);
        deal.respondToInvitation(investorParty, true, NOW.plusSeconds(2), 1);
        deal.transitionTo(DealStatus.INITIATED, initiatorParty, NOW.plusSeconds(3), "", 2);
        deal.transitionTo(DealStatus.DISCOVERY, initiatorParty, NOW.plusSeconds(4), "", 3);
        deal.transitionTo(DealStatus.NEGOTIATION, initiatorParty, NOW.plusSeconds(5), "", 4);
        deals.save(deal);
        return deal;
    }

    private List<ProposalTerm> terms(String share) {
        return List.of(new ProposalTerm("commercial.share", "Proposed share",
                ProposalValueType.DECIMAL, share, "percent"));
    }

    @Test void proposalCommandsAreTenantScopedIdempotentAndEmitResourceRevision() {
        Deal deal = negotiatingDeal();
        UUID principal = UUID.randomUUID();
        CommandContext create = context(principal, initiatorParty, "proposal-1", 6);
        ProposalId proposalId = ProposalId.newId();
        Proposal proposal = service.propose(create, deal.id(), proposalId, Set.of(investorParty),
                "Investment terms", "Initial proposal", "urn:numou:proposal:investment", 1,
                terms("25"), NOW.plusSeconds(3600));
        Proposal replay = service.propose(create, deal.id(), proposalId, Set.of(investorParty),
                "Investment terms", "Initial proposal", "urn:numou:proposal:investment", 1,
                terms("25"), NOW.plusSeconds(3600));
        assertEquals(proposal.id(), replay.id());
        assertEquals(1, events.size());
        assertEquals(principal, events.getFirst().actorId());
        assertEquals(initiatorParty, events.getFirst().actorPartyId());
        assertEquals(proposal.revision(), events.getFirst().resourceRevision());
        assertEquals("PROPOSAL", events.getFirst().resourceType());

        CommandContext response = context(UUID.randomUUID(), investorParty, "response-1", 7);
        Proposal accepted = service.respond(response, deal.id(), proposalId, 1,
                true, "", 1);
        assertEquals(ProposalStatus.ACCEPTED, accepted.status());
        assertEquals(Set.of(investorParty), accepted.acceptedTerms().orElseThrow().acceptedByPartyIds());
        assertEquals(2, events.size());
        assertEquals(investorParty, events.getLast().actorPartyId());
        assertTrue(authorized.contains(DealAction.PROPOSE));
        assertTrue(authorized.contains(DealAction.RESPOND_TO_PROPOSAL));
        assertThrows(DealNotFoundException.class, () -> service.getProposal(
                context(principal, initiatorParty, "read-other-tenant", 8),
                new DealId(UUID.randomUUID()), proposalId));
    }

    @Test void roundLifecycleAndIssueResolutionUseActorParty() {
        Deal deal = negotiatingDeal();
        NegotiationRoundId roundId = NegotiationRoundId.newId();
        NegotiationRound opened = service.openRound(
                context(UUID.randomUUID(), initiatorParty, "round-open", 6), deal.id(), roundId, 1);
        UUID issueId = UUID.randomUUID();
        NegotiationRound raised = service.raiseIssue(
                context(UUID.randomUUID(), investorParty, "issue-raise", 7), deal.id(), roundId,
                issueId, "governance.scope", "Clarify reserved decisions", 1);
        assertEquals(1, raised.issues().size());
        NegotiationRound resolved = service.resolveIssue(
                context(UUID.randomUUID(), initiatorParty, "issue-resolve", 8), deal.id(), roundId,
                issueId, "Reserved matters will be scheduled.", 2);
        assertEquals(NegotiationIssueStatus.RESOLVED, resolved.issues().getFirst().status());
        NegotiationRound closed = service.closeRound(
                context(UUID.randomUUID(), initiatorParty, "round-close", 9), deal.id(), roundId, 3);
        assertEquals(NegotiationRoundStatus.CLOSED, closed.status());
        assertEquals(4, events.size());
        assertEquals(raised.revision(), events.get(1).resourceRevision());
        assertEquals(DealAction.RESOLVE_NEGOTIATION_ISSUE, authorized.get(2));
        assertThrows(IllegalStateException.class, () -> service.closeRound(
                context(UUID.randomUUID(), initiatorParty, "round-close-again", 10),
                deal.id(), roundId, 3));
    }

    @Test void issueAuthorCanWithdrawAndRoundCanBeCancelled() {
        Deal deal = negotiatingDeal();
        NegotiationRoundId roundId = NegotiationRoundId.newId();
        service.openRound(context(UUID.randomUUID(), initiatorParty, "round-cancel-open", 6),
                deal.id(), roundId, 2);
        UUID issueId = UUID.randomUUID();
        service.raiseIssue(context(UUID.randomUUID(), investorParty, "issue-withdraw-raise", 7),
                deal.id(), roundId, issueId, "scope.detail", "Clarify scope", 1);
        NegotiationRound withdrawn = service.withdrawIssue(
                context(UUID.randomUUID(), investorParty, "issue-withdraw", 8),
                deal.id(), roundId, issueId, 2);
        assertEquals(NegotiationIssueStatus.WITHDRAWN, withdrawn.issues().getFirst().status());
        NegotiationRound cancelled = service.cancelRound(
                context(UUID.randomUUID(), initiatorParty, "round-cancel", 9),
                deal.id(), roundId, 3);
        assertEquals(NegotiationRoundStatus.CANCELLED, cancelled.status());
    }

    private static final class MemoryDeals implements DealRepository {
        private final Map<String, Deal> values = new HashMap<>();
        public Optional<Deal> findById(UUID tenantId, DealId id) {
            return Optional.ofNullable(values.get(tenantId + ":" + id.value()));
        }
        public void save(Deal deal) { values.put(deal.tenantId() + ":" + deal.id().value(), deal); }
    }
    private static final class MemoryProposals implements ProposalRepository {
        private final Map<String, Proposal> values = new HashMap<>();
        public Optional<Proposal> findById(UUID tenantId, ProposalId id) {
            return Optional.ofNullable(values.get(tenantId + ":" + id.value()));
        }
        public void save(Proposal proposal) { values.put(proposal.tenantId() + ":" + proposal.id().value(), proposal); }
    }
    private static final class MemoryRounds implements NegotiationRoundRepository {
        private final Map<String, NegotiationRound> values = new HashMap<>();
        public Optional<NegotiationRound> findById(UUID tenantId, NegotiationRoundId id) {
            return Optional.ofNullable(values.get(tenantId + ":" + id.value()));
        }
        public void save(NegotiationRound round) { values.put(round.tenantId() + ":" + round.id().value(), round); }
    }
    private static final class MemoryKeys implements NegotiationIdempotencyStore {
        private final Map<String, NegotiationCommandReceipt> values = new HashMap<>();
        private String key(CommandContext context) {
            return context.tenantId() + ":" + context.actorId() + ":" + context.idempotencyKey();
        }
        public Optional<NegotiationCommandReceipt> find(CommandContext context) {
            return Optional.ofNullable(values.get(key(context)));
        }
        public void record(CommandContext context, NegotiationCommandReceipt receipt) {
            if (values.putIfAbsent(key(context), receipt) != null)
                throw new IllegalStateException("duplicate idempotency key");
        }
    }
}
