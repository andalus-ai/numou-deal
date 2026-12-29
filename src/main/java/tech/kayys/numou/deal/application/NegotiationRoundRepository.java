package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.NegotiationRound;
import tech.kayys.numou.deal.domain.NegotiationRoundId;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped persistence port for negotiation rounds. */
public interface NegotiationRoundRepository {
    Optional<NegotiationRound> findById(UUID tenantId, NegotiationRoundId roundId);
    void save(NegotiationRound round);
}
