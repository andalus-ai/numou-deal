package tech.kayys.numou.deal.application;

/** @deprecated use the canonical outbound EventOutbox port. */
@Deprecated(forRemoval = false)
@FunctionalInterface
public interface OutboxPort extends tech.kayys.numou.deal.application.port.out.EventOutbox {}
