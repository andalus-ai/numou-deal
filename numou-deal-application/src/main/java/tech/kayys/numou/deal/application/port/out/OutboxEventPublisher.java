package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.OutboxDelivery;

/** Publishes one already-claimed outbox event to an external event transport. */
@FunctionalInterface
public interface OutboxEventPublisher {
    void publish(OutboxDelivery delivery) throws Exception;
}
