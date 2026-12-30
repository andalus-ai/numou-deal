package tech.kayys.numou.deal.application.service;

import tech.kayys.numou.deal.application.OutboxDelivery;
import tech.kayys.numou.deal.application.OutboxRelayResult;
import tech.kayys.numou.deal.application.port.out.OutboxEventPublisher;
import tech.kayys.numou.deal.application.port.out.OutboxRelayStore;
import tech.kayys.numou.deal.application.port.out.TransactionBoundary;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Drives at-least-once outbox delivery. Database transactions are deliberately
 * limited to claim and state transitions; broker/network I/O never runs inside one.
 */
public final class OutboxRelayService {
    private final OutboxRelayStore store;
    private final OutboxEventPublisher publisher;
    private final TransactionBoundary transactions;
    private final Clock clock;
    private final UUID workerId;
    private final int batchSize;
    private final Duration lease;
    private final int maxAttempts;
    private final Duration baseBackoff;
    private final Duration maxBackoff;

    public OutboxRelayService(
            OutboxRelayStore store,
            OutboxEventPublisher publisher,
            TransactionBoundary transactions,
            Clock clock,
            UUID workerId,
            int batchSize,
            Duration lease,
            int maxAttempts,
            Duration baseBackoff,
            Duration maxBackoff) {
        this.store = Objects.requireNonNull(store, "store");
        this.publisher = Objects.requireNonNull(publisher, "publisher");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.workerId = Objects.requireNonNull(workerId, "workerId");
        if (batchSize < 1 || batchSize > 500) throw new IllegalArgumentException("batchSize must be between 1 and 500");
        if (maxAttempts < 1) throw new IllegalArgumentException("maxAttempts must be positive");
        this.lease = positive(lease, "lease");
        this.baseBackoff = positive(baseBackoff, "baseBackoff");
        this.maxBackoff = positive(maxBackoff, "maxBackoff");
        if (baseBackoff.compareTo(maxBackoff) > 0) throw new IllegalArgumentException("baseBackoff cannot exceed maxBackoff");
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    public OutboxRelayResult runOnce(UUID tenantId) {
        Objects.requireNonNull(tenantId, "tenantId");
        Instant claimTime = clock.instant();
        List<OutboxDelivery> deliveries = transactions.execute(
                () -> store.claim(tenantId, workerId, batchSize, lease, claimTime));
        if (deliveries == null) throw new IllegalStateException("OutboxRelayStore.claim returned null");

        int published = 0, retried = 0, deadLettered = 0, leaseLost = 0;
        for (OutboxDelivery delivery : deliveries) {
            if (!tenantId.equals(delivery.tenantId()))
                throw new IllegalStateException("OutboxRelayStore returned a delivery for another tenant");
            try {
                publisher.publish(delivery);
            } catch (Exception failure) {
                String description = describe(failure);
                boolean transitioned;
                if (delivery.attempts() >= maxAttempts) {
                    transitioned = transactions.execute(() -> store.deadLetter(
                            tenantId, delivery.eventId(), delivery.leaseToken(), description, clock.instant()));
                    if (transitioned) deadLettered++; else leaseLost++;
                } else {
                    Instant failedAt = clock.instant();
                    Instant availableAt = failedAt.plus(backoffFor(delivery.attempts()));
                    transitioned = transactions.execute(() -> store.retry(
                            tenantId, delivery.eventId(), delivery.leaseToken(), availableAt, description, failedAt));
                    if (transitioned) retried++; else leaseLost++;
                }
                continue;
            }

            boolean acknowledged = transactions.execute(() -> store.acknowledge(
                    tenantId, delivery.eventId(), delivery.leaseToken(), clock.instant()));
            if (acknowledged) published++; else leaseLost++;
        }
        return new OutboxRelayResult(deliveries.size(), published, retried, deadLettered, leaseLost);
    }

    private Duration backoffFor(int attempts) {
        Duration delay = baseBackoff;
        for (int i = 1; i < attempts && delay.compareTo(maxBackoff) < 0; i++) {
            Duration halfMaximum = maxBackoff.dividedBy(2);
            delay = delay.compareTo(halfMaximum) >= 0 ? maxBackoff : delay.multipliedBy(2);
        }
        return delay.compareTo(maxBackoff) > 0 ? maxBackoff : delay;
    }

    private static Duration positive(Duration value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isZero() || value.isNegative()) throw new IllegalArgumentException(name + " must be positive");
        return value;
    }

    private static String describe(Exception failure) {
        String message = failure.getMessage();
        String value = failure.getClass().getName() + (message == null || message.isBlank() ? "" : ": " + message);
        return value.length() <= 4000 ? value : value.substring(0, 4000);
    }
}
