package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.OutboxDelivery;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Tenant-scoped durable delivery operations for the transactional outbox. */
public interface OutboxRelayStore {
    List<OutboxDelivery> claim(UUID tenantId, UUID workerId, int batchSize, Duration lease, Instant now);
    boolean acknowledge(UUID tenantId, UUID eventId, UUID leaseToken, Instant now);
    boolean retry(UUID tenantId, UUID eventId, UUID leaseToken, Instant availableAt, String failure, Instant now);
    boolean deadLetter(UUID tenantId, UUID eventId, UUID leaseToken, String failure, Instant now);
}
