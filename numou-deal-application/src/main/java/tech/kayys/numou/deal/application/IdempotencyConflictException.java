package tech.kayys.numou.deal.application;

public final class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException(String key) { super("Idempotency key was already used for a different command: " + key); }
}