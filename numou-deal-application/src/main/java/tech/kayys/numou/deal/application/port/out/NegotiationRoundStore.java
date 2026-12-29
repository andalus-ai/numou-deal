package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.domain.*;
import java.util.Optional;
import java.util.UUID;
public interface NegotiationRoundStore {
    Optional<NegotiationRound> findById(UUID tenantId, NegotiationRoundId roundId);
    void save(NegotiationRound round);
}
