package tech.kayys.numou.deal.application;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.deal.domain.*;

class DealApplicationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-29T05:00:00Z");
    private final MemoryRepository repository = new MemoryRepository();
    private final MemoryIdempotency idempotency = new MemoryIdempotency();
    private final List<DealEventEnvelope> events = new ArrayList<>();
    private final DealApplicationService service = new DealApplicationService(
            repository, (context, action, dealId, partyId) -> {}, new UnitOfWork() { public <T> T execute(Work<T> work) { return work.run(); } },
            idempotency, events::add);

    private CommandContext context(UUID tenant, UUID actor, String key) {
        return context(tenant, actor, actor, key);
    }

    private CommandContext context(UUID tenant, UUID actor, UUID actorParty, String key) {
        return new CommandContext(tenant, actor, actorParty, "corr-1", null, key, NOW);
    }

    @Test void createIsTenantScopedAndIdempotent() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID();
        CommandContext first = context(tenant, actor, "create-1");
        Deal created = service.create(first, DealType.PARTNERSHIP, "Joint retail", "Pilot");
        Deal replay = service.create(first, DealType.PARTNERSHIP, "Joint retail", "Pilot");
        assertEquals(created.id(), replay.id());
        assertEquals(1, repository.size());
        assertEquals(1, events.size());
        assertEquals(tenant, events.getFirst().tenantId());
        assertEquals(actor, events.getFirst().actorId());
        assertEquals(actor, events.getFirst().actorPartyId());
        assertThrows(IdempotencyConflictException.class,
                () -> service.create(first, DealType.PARTNERSHIP, "Different title", "Pilot"));
        assertTrue(repository.findById(UUID.randomUUID(), created.id()).isEmpty());
    }

    @Test void invitationResponseAndTransitionUseAuthenticatedActor() {
        UUID tenant = UUID.randomUUID(), initiator = UUID.randomUUID(), invitee = UUID.randomUUID();
        Deal deal = service.create(context(tenant, initiator, "create-2"),
                DealType.INVESTMENT, "Venture", "");
        service.invite(context(tenant, initiator, "invite-1"), deal.id(), invitee,
                Set.of(ParticipantRole.INVESTOR_CANDIDATE), 0);
        service.transition(context(tenant, initiator, "start-1"), deal.id(), DealStatus.INITIATED, "", 1);
        service.transition(context(tenant, initiator, "invite-stage"), deal.id(), DealStatus.INVITING, "", 2);
        service.transition(context(tenant, initiator, "discover"), deal.id(), DealStatus.DISCOVERY, "", 3);
        UUID inviteeActor = UUID.randomUUID();
        Deal accepted = service.respond(context(tenant, inviteeActor, invitee, "respond-1"), deal.id(), true, 4);
        assertEquals(inviteeActor, events.get(5).actorId());
        assertEquals(invitee, events.get(5).actorPartyId());
        assertEquals(2, accepted.acceptedParticipantCount());
        Deal negotiating = service.transition(context(tenant, initiator, "negotiation"),
                deal.id(), DealStatus.NEGOTIATION, "Terms discussion", 5);
        assertEquals(DealStatus.NEGOTIATION, negotiating.status());
        assertEquals(7, events.size());
    }

    @Test void readDoesNotCrossTenantBoundary() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID();
        Deal deal = service.create(context(tenant, actor, "create-3"),
                DealType.OTHER, "Scoped", "");
        assertThrows(DealNotFoundException.class,
                () -> service.get(context(UUID.randomUUID(), actor, "read-1"), deal.id()));
    }

    @Test void authorizationIsInvokedBeforeCommandExecution() {
        UUID tenant = UUID.randomUUID(), actor = UUID.randomUUID();
        DealApplicationService denied = new DealApplicationService(repository,
                (ctx, action, id, party) -> { throw new SecurityException("denied"); },
                new UnitOfWork() { public <T> T execute(Work<T> work) { return work.run(); } }, idempotency, events::add);
        assertThrows(SecurityException.class, () -> denied.create(
                context(tenant, actor, "denied-1"), DealType.OTHER, "Denied", ""));
        assertEquals(0, repository.size());
    }

    private static final class MemoryRepository implements DealRepository {
        private final Map<String, Deal> values = new HashMap<>();
        public Optional<Deal> findById(UUID tenantId, DealId id) {
            return Optional.ofNullable(values.get(tenantId + ":" + id.value()));
        }
        public void save(Deal deal) { values.put(deal.tenantId() + ":" + deal.id().value(), deal); }
        int size() { return values.size(); }
    }

    private static final class MemoryIdempotency implements IdempotencyStore {
        private final Map<String, IdempotencyReceipt> values = new HashMap<>();
        private String key(CommandContext c) { return c.tenantId() + ":" + c.actorId() + ":" + c.idempotencyKey(); }
        public Optional<IdempotencyReceipt> find(CommandContext c) { return Optional.ofNullable(values.get(key(c))); }
        public void record(CommandContext c, IdempotencyReceipt receipt) {
            if (values.putIfAbsent(key(c), receipt) != null) throw new IllegalStateException("duplicate idempotency key");
        }
    }
}