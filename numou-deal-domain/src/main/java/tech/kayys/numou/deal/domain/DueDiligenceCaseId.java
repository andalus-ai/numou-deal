package tech.kayys.numou.deal.domain;
import java.util.Objects;
import java.util.UUID;
public record DueDiligenceCaseId(UUID value) {
    public DueDiligenceCaseId { Objects.requireNonNull(value); }
    public static DueDiligenceCaseId newId() { return new DueDiligenceCaseId(UUID.randomUUID()); }
}