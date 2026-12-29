package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.domain.*;
import java.util.Optional;
import java.util.UUID;
public interface ProposalStore {
    Optional<Proposal> findById(UUID tenantId, ProposalId proposalId);
    void save(Proposal proposal);
}
