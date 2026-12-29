package tech.kayys.numou.deal.domain;
import java.util.Objects;
import java.util.UUID;
public record DealId(UUID value) {
    public DealId { Objects.requireNonNull(value, "value"); }
    public static DealId newId() { return new DealId(UUID.randomUUID()); }
    public static DealId of(String value) { return new DealId(UUID.fromString(value)); }
}