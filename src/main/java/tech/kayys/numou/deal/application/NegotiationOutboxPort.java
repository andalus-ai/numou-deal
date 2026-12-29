package tech.kayys.numou.deal.application;

@FunctionalInterface
public interface NegotiationOutboxPort {
    /** Append in the same local transaction as negotiation aggregate and idempotency persistence. */
    void append(NegotiationEventEnvelope event);
}
