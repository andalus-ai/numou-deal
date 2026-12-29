package tech.kayys.numou.deal.application;

import java.util.Optional;

public interface IdempotencyStore {
    Optional<IdempotencyReceipt> find(CommandContext context);
    /** Must enforce uniqueness for tenant + actor + idempotency key within the enclosing unit of work. */
    void record(CommandContext context, IdempotencyReceipt receipt);
}