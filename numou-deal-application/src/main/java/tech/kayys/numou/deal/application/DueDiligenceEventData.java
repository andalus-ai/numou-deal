package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.DueDiligenceCase;
import tech.kayys.numou.deal.domain.DueDiligenceStatus;
import java.util.Objects;

/** Due-diligence projection excludes evidence locations and finding descriptions. */
public record DueDiligenceEventData(DueDiligenceStatus status, int checklistItemCount,
                                    int evidenceCount, int findingCount) implements EventData {
    public DueDiligenceEventData {
        Objects.requireNonNull(status, "status");
        if (checklistItemCount < 0 || evidenceCount < 0 || findingCount < 0) {
            throw new IllegalArgumentException("Invalid due-diligence event counts");
        }
    }

    public static DueDiligenceEventData from(DueDiligenceCase diligenceCase) {
        Objects.requireNonNull(diligenceCase, "diligenceCase");
        return new DueDiligenceEventData(diligenceCase.status(), diligenceCase.checklist().size(),
                diligenceCase.evidence().size(), diligenceCase.findings().size());
    }
}
