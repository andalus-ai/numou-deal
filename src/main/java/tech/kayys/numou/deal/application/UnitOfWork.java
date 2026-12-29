package tech.kayys.numou.deal.application;

public interface UnitOfWork {
    <T> T execute(Work<T> work);
    @FunctionalInterface interface Work<T> { T run(); }
}