package tech.kayys.numou.deal.application;

/** Immutable outcome counters for one tenant-scoped relay pass. */
public record OutboxRelayResult(
        int claimed,
        int published,
        int retried,
        int deadLettered,
        int leaseLost) {
    public OutboxRelayResult {
        if (claimed < 0 || published < 0 || retried < 0 || deadLettered < 0 || leaseLost < 0)
            throw new IllegalArgumentException("Relay counters cannot be negative");
        if (published + retried + deadLettered + leaseLost > claimed)
            throw new IllegalArgumentException("Processed deliveries cannot exceed claimed deliveries");
    }
}
