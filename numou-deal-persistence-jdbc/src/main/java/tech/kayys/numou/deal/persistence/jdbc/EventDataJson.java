package tech.kayys.numou.deal.persistence.jdbc;

import tech.kayys.numou.deal.application.*;
import java.util.Objects;

/** Explicit serializer for the allow-listed event projections; no reflection or arbitrary object serialization. */
final class EventDataJson {
    private EventDataJson() {}

    static String encode(EventData data) {
        Objects.requireNonNull(data, "data");
        if (data instanceof DealEventData value) {
            return "{\"kind\":\"deal\",\"dealType\":\"" + value.dealType().name()
                    + "\",\"status\":\"" + value.status().name()
                    + "\",\"participantCount\":" + value.participantCount()
                    + ",\"acceptedParticipantCount\":" + value.acceptedParticipantCount() + "}";
        }
        if (data instanceof ProposalEventData value) {
            return "{\"kind\":\"proposal\",\"status\":\"" + value.status().name()
                    + "\",\"currentProposalVersion\":" + value.currentProposalVersion()
                    + ",\"recipientCount\":" + value.recipientCount()
                    + ",\"responseCount\":" + value.responseCount() + "}";
        }
        if (data instanceof NegotiationRoundEventData value) {
            return "{\"kind\":\"negotiationRound\",\"number\":" + value.number()
                    + ",\"status\":\"" + value.status().name()
                    + "\",\"proposalCount\":" + value.proposalCount()
                    + ",\"issueCount\":" + value.issueCount() + "}";
        }
        if (data instanceof DueDiligenceEventData value) {
            return "{\"kind\":\"dueDiligence\",\"status\":\"" + value.status().name()
                    + "\",\"checklistItemCount\":" + value.checklistItemCount()
                    + ",\"evidenceCount\":" + value.evidenceCount()
                    + ",\"findingCount\":" + value.findingCount() + "}";
        }
        throw new IllegalArgumentException("Unsupported event data type: " + data.getClass().getName());
    }
}
