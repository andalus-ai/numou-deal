package tech.kayys.numou.deal.application;

import java.util.Optional;

/** Must enforce tenant + actor + idempotency-key uniqueness in the enclosing unit of work. */
public interface NegotiationIdempotencyStore {
    Optional<NegotiationCommandReceipt> find(CommandContext context);
    void record(CommandContext context, NegotiationCommandReceipt receipt);
}
