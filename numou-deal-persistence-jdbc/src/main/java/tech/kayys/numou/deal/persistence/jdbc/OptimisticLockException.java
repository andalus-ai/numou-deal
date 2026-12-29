package tech.kayys.numou.deal.persistence.jdbc;
/** Raised when a persisted Deal has changed since the aggregate was loaded. */
public final class OptimisticLockException extends RuntimeException {
 public OptimisticLockException(String message) { super(message); }
}
