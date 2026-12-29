package tech.kayys.numou.deal.application;

/** @deprecated instantiate the canonical application.service implementation via inbound ports. */
@Deprecated(forRemoval = false)
public final class NegotiationApplicationService extends tech.kayys.numou.deal.application.service.NegotiationApplicationService {
    public NegotiationApplicationService(public NegotiationApplicationService(tech.kayys.numou.deal.application.port.out.DealStore deals, tech.kayys.numou.deal.application.port.out.ProposalStore proposals,
            tech.kayys.numou.deal.application.port.out.NegotiationRoundStore rounds, tech.kayys.numou.deal.application.port.out.AccessPolicy authorization, tech.kayys.numou.deal.application.port.out.TransactionBoundary unitOfWork,
            Negotiationtech.kayys.numou.deal.application.port.out.CommandDeduplication idempotency, Negotiationtech.kayys.numou.deal.application.port.out.EventOutbox outbox) {
        super(deals, proposals, rounds, authorization, unitOfWork, idempotency, outbox);
    }) {}
}
