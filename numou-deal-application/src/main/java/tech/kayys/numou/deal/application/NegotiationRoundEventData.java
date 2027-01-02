package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.NegotiationRound;
import tech.kayys.numou.deal.domain.NegotiationRoundStatus;
import java.util.Objects;

/** Negotiation-round projection; issue descriptions and resolutions remain private. */
public record NegotiationRoundEventData(int number, NegotiationRoundStatus status,
                                        int proposalCount, int issueCount) implements NegotiationEventData {
    public NegotiationRoundEventData {
        Objects.requireNonNull(status, "status");
        if (number < 1 || proposalCount < 0 || issueCount < 0) {
            throw new IllegalArgumentException("Invalid negotiation-round event counts");
        }
    }

    public static NegotiationRoundEventData from(NegotiationRound round) {
        Objects.requireNonNull(round, "round");
        return new NegotiationRoundEventData(round.number(), round.status(),
                round.proposalIds().size(), round.issues().size());
    }
}
