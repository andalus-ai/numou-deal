package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.Deal;
import tech.kayys.numou.deal.domain.DealStatus;
import tech.kayys.numou.deal.domain.DealType;
import java.util.Objects;

/** Safe Deal lifecycle projection; excludes free-text descriptions and participant PII. */
public record DealEventData(DealType dealType, DealStatus status,
                            int participantCount, long acceptedParticipantCount) implements EventData {
    public DealEventData {
        Objects.requireNonNull(dealType, "dealType");
        Objects.requireNonNull(status, "status");
        if (participantCount < 1 || acceptedParticipantCount < 1
                || acceptedParticipantCount > participantCount) {
            throw new IllegalArgumentException("Invalid Deal event counts");
        }
    }

    public static DealEventData from(Deal deal) {
        Objects.requireNonNull(deal, "deal");
        return new DealEventData(deal.type(), deal.status(), deal.participants().size(),
                deal.acceptedParticipantCount());
    }
}
