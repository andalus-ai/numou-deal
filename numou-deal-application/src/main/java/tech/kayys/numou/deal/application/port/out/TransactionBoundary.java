package tech.kayys.numou.deal.application.port.out;

/** Outbound local transaction boundary. */
@FunctionalInterface
public interface TransactionBoundary {
    <T> T execute(Work<T> work);
    @FunctionalInterface interface Work<T> { T run(); }
}
