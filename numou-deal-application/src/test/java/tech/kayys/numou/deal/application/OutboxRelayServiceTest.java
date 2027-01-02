package tech.kayys.numou.deal.application;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.deal.application.port.out.OutboxRelayStore;
import tech.kayys.numou.deal.application.port.out.TransactionBoundary;
import tech.kayys.numou.deal.application.service.OutboxRelayService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class OutboxRelayServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-31T00:00:00Z");
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID WORKER = UUID.randomUUID();

    @Test
    void publishesOutsideTransactionAndAcknowledgesWithLeaseToken() {
        OutboxDelivery delivery = delivery(1);
        MemoryStore store = new MemoryStore(List.of(delivery));
        AtomicReference<Boolean> transactionActive = new AtomicReference<>(false);
        TransactionBoundary tx = new TransactionBoundary() {
            @Override public <T> T execute(Work<T> work) {
                transactionActive.set(true);
                try { return work.run(); } finally { transactionActive.set(false); }
            }
        };
        OutboxRelayService relay = relay(store, event -> {
            assertFalse(transactionActive.get(), "publisher must run outside database transaction");
        }, tx);

        OutboxRelayResult result = relay.runOnce(TENANT);

        assertEquals(new OutboxRelayResult(1, 1, 0, 0, 0), result);
        assertEquals(delivery.leaseToken(), store.ackToken);
    }

    @Test
    void schedulesBoundedExponentialRetry() {
        OutboxDelivery delivery = delivery(3);
        MemoryStore store = new MemoryStore(List.of(delivery));
        OutboxRelayService relay = relay(store, event -> { throw new IllegalStateException("broker unavailable"); }, directTx());

        OutboxRelayResult result = relay.runOnce(TENANT);

        assertEquals(new OutboxRelayResult(1, 0, 1, 0, 0), result);
        assertEquals(NOW.plusSeconds(40), store.availableAt);
        assertEquals("java.lang.IllegalStateException: broker unavailable", store.failure);
    }

    @Test
    void deadLettersAtMaximumAttempt() {
        OutboxDelivery delivery = delivery(5);
        MemoryStore store = new MemoryStore(List.of(delivery));
        OutboxRelayService relay = relay(store, event -> { throw new IllegalArgumentException("invalid envelope"); }, directTx());

        OutboxRelayResult result = relay.runOnce(TENANT);

        assertEquals(new OutboxRelayResult(1, 0, 0, 1, 0), result);
        assertEquals(delivery.leaseToken(), store.deadLetterToken);
    }

    @Test
    void reportsLostLeaseWhenAcknowledgementIsRejected() {
        OutboxDelivery delivery = delivery(1);
        MemoryStore store = new MemoryStore(List.of(delivery));
        store.acknowledgeResult = false;
        OutboxRelayService relay = relay(store, event -> {}, directTx());

        assertEquals(new OutboxRelayResult(1, 0, 0, 0, 1), relay.runOnce(TENANT));
    }

    private static OutboxRelayService relay(MemoryStore store,
            tech.kayys.numou.deal.application.port.out.OutboxEventPublisher publisher,
            TransactionBoundary tx) {
        return new OutboxRelayService(store, publisher, tx,
                Clock.fixed(NOW, ZoneOffset.UTC), WORKER, 25, Duration.ofSeconds(30),
                5, Duration.ofSeconds(10), Duration.ofSeconds(40));
    }

    private static TransactionBoundary directTx() {
        return new TransactionBoundary() {
            @Override public <T> T execute(Work<T> work) { return work.run(); }
        };
    }

    private static OutboxDelivery delivery(int attempts) {
        return new OutboxDelivery(UUID.randomUUID(), TENANT, "deal.created", 2,
                UUID.randomUUID(), UUID.randomUUID(), "correlation", null,
                UUID.randomUUID(), "DEAL", UUID.randomUUID(), 0, NOW,
                "{\"eventId\":\"sample\",\"data\":{\"kind\":\"deal\"}}",
                attempts, WORKER, UUID.randomUUID(), NOW.plusSeconds(30));
    }

    private static final class MemoryStore implements OutboxRelayStore {
        private final List<OutboxDelivery> claimed;
        private UUID ackToken, deadLetterToken;
        private Instant availableAt;
        private String failure;
        private boolean acknowledgeResult = true;

        private MemoryStore(List<OutboxDelivery> claimed) { this.claimed = new ArrayList<>(claimed); }
        @Override public List<OutboxDelivery> claim(UUID tenantId, UUID workerId, int batchSize, Duration lease, Instant now) {
            assertEquals(TENANT, tenantId);
            assertEquals(WORKER, workerId);
            return claimed;
        }
        @Override public boolean acknowledge(UUID tenantId, UUID eventId, UUID leaseToken, Instant now) {
            ackToken = leaseToken; return acknowledgeResult;
        }
        @Override public boolean retry(UUID tenantId, UUID eventId, UUID leaseToken, Instant availableAt, String failure, Instant now) {
            this.availableAt = availableAt; this.failure = failure; return true;
        }
        @Override public boolean deadLetter(UUID tenantId, UUID eventId, UUID leaseToken, String failure, Instant now) {
            deadLetterToken = leaseToken; this.failure = failure; return true;
        }
    }
}
