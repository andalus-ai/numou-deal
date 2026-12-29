package tech.kayys.numou.deal.domain;
import java.util.*;

/** Immutable checklist definition and completion state. */
public record DueDiligenceChecklistItem(String code, String description, boolean mandatory,
        boolean evidenceRequired, ChecklistItemStatus status, Set<UUID> evidenceIds, String disposition) {
    public DueDiligenceChecklistItem {
        code = required(code, "code"); description = required(description, "description");
        Objects.requireNonNull(status); evidenceIds = Set.copyOf(evidenceIds == null ? Set.of() : evidenceIds);
        disposition = disposition == null ? "" : disposition.strip();
        if (status == ChecklistItemStatus.SATISFIED && evidenceRequired && evidenceIds.isEmpty())
            throw new IllegalArgumentException("evidence is required to satisfy checklist item");
        if (status == ChecklistItemStatus.NOT_APPLICABLE && disposition.isBlank())
            throw new IllegalArgumentException("not-applicable disposition is required");
    }
    public static DueDiligenceChecklistItem pending(String code, String description,
            boolean mandatory, boolean evidenceRequired) {
        return new DueDiligenceChecklistItem(code, description, mandatory, evidenceRequired,
                ChecklistItemStatus.PENDING, Set.of(), "");
    }
    public DueDiligenceChecklistItem satisfy(Set<UUID> evidence) {
        return new DueDiligenceChecklistItem(code, description, mandatory, evidenceRequired,
                ChecklistItemStatus.SATISFIED, evidence, "");
    }
    public DueDiligenceChecklistItem markNotApplicable(String reason) {
        if (mandatory) throw new IllegalStateException("mandatory checklist item cannot be waived as not applicable");
        return new DueDiligenceChecklistItem(code, description, false, evidenceRequired,
                ChecklistItemStatus.NOT_APPLICABLE, Set.of(), reason);
    }
    private static String required(String v, String n) {
        if (v == null || v.isBlank()) throw new IllegalArgumentException(n + " is required");
        return v.strip();
    }
}
