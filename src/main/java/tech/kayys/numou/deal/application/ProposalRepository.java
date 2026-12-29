package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.Proposal;
import tech.kayys.numou.deal.domain.ProposalId;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped persistence port for Deal-owned proposal aggregates. */
public interface ProposalRepository {
    Optional<Proposal> findById(UUID tenantId, ProposalId proposalId);
    void save(Proposal proposal);
}
