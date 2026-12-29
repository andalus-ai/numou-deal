package tech.kayys.numou.deal.application;

@FunctionalInterface
public interface OutboxPort {
    /** Append to the same local transaction as aggregate and idempotency persistence. */
    void append(DealEventEnvelope event);
}