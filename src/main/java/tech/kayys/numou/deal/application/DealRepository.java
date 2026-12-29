package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.Deal;
import tech.kayys.numou.deal.domain.DealId;
import java.util.Optional;
import java.util.UUID;

public interface DealRepository {
    Optional<Deal> findById(UUID tenantId, DealId dealId);
    void save(Deal deal);
}