package tech.kayys.numou.deal.application;

/** @deprecated use the canonical outbound CommandDeduplication port. */
@Deprecated(forRemoval = false)
public interface IdempotencyStore extends tech.kayys.numou.deal.application.port.out.CommandDeduplication {}
