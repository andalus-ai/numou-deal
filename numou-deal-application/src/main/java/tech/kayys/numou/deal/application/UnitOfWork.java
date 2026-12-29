package tech.kayys.numou.deal.application;

/** @deprecated use the canonical outbound TransactionBoundary port. */
@Deprecated(forRemoval = false)
public interface UnitOfWork extends tech.kayys.numou.deal.application.port.out.TransactionBoundary {}
