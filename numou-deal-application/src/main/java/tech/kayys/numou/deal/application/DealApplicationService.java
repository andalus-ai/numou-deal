package tech.kayys.numou.deal.application;

/** @deprecated instantiate the canonical application.service implementation via inbound ports. */
@Deprecated(forRemoval = false)
public final class DealApplicationService extends tech.kayys.numou.deal.application.service.DealApplicationService {
    public DealApplicationService(
            tech.kayys.numou.deal.application.port.out.DealStore repository,
            tech.kayys.numou.deal.application.port.out.AccessPolicy authorization,
            tech.kayys.numou.deal.application.port.out.TransactionBoundary unitOfWork,
            tech.kayys.numou.deal.application.port.out.CommandDeduplication idempotency,
            tech.kayys.numou.deal.application.port.out.EventOutbox outbox) {
        super(repository, authorization, unitOfWork, idempotency, outbox);
    }
}
