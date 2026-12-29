package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.domain.*;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port. Tenant identity is mandatory on every lookup. */
public interface DealStore {
    Optional<Deal> findById(UUID tenantId, DealId dealId);
    void save(Deal deal);
}
