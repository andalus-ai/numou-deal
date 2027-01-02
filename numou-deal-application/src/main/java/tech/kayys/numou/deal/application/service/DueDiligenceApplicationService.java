package tech.kayys.numou.deal.application.service;

import tech.kayys.numou.deal.application.*;
import tech.kayys.numou.deal.application.port.in.DueDiligenceUseCases;
import tech.kayys.numou.deal.application.port.out.*;
import tech.kayys.numou.deal.domain.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Driving adapter implementation for the due-diligence inbound port. */
public final class DueDiligenceApplicationService implements DueDiligenceUseCases, tech.kayys.numou.deal.application.port.in.DueDiligenceQueries {
    private final DealStore deals;
    private final DueDiligenceStore cases;
    private final AccessPolicy access;
    private final TransactionBoundary transactions;
    private final DueDiligenceCommandDeduplication deduplication;
    private final DueDiligenceEventOutbox outbox;

    public DueDiligenceApplicationService(DealStore deals, DueDiligenceStore cases, AccessPolicy access,
            TransactionBoundary transactions, DueDiligenceCommandDeduplication deduplication,
            DueDiligenceEventOutbox outbox) {
        this.deals=Objects.requireNonNull(deals); this.cases=Objects.requireNonNull(cases);
        this.access=Objects.requireNonNull(access); this.transactions=Objects.requireNonNull(transactions);
        this.deduplication=Objects.requireNonNull(deduplication); this.outbox=Objects.requireNonNull(outbox);
    }

    @Override public DueDiligenceCase open(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId, List<DueDiligenceChecklistItem> checklist) {
        access.requireAllowed(context, DealAction.OPEN_DUE_DILIGENCE, dealId, null);
        String fp=fingerprint("OPEN",dealId,caseId,checklist);
        return transactions.execute(() -> {
            Optional<DueDiligenceCase> replay=replay(context,fp);
            if(replay.isPresent())return replay.get();
            Deal deal=requireDeal(context,dealId);
            DueDiligenceCase created=DueDiligenceCase.open(caseId,deal,checklist,context.occurredAt());
            cases.save(created); record(context,fp,created); emit(context,created,dealId,"deal.due-diligence-opened");
            return created;
        });
    }

    @Override public DueDiligenceCase addEvidence(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId, EvidenceReference evidence, long expectedRevision) {
        access.requireAllowed(context, DealAction.SUBMIT_DUE_DILIGENCE_EVIDENCE, dealId, null);
        return mutate(context,dealId,caseId,fingerprint("EVIDENCE",caseId,evidence,expectedRevision),
                "deal.due-diligence-evidence-added",(c,d)->c.addEvidence(d,context.actorPartyId(),evidence,expectedRevision));
    }
    @Override public DueDiligenceCase satisfyChecklistItem(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,String code,Set<UUID> evidenceIds,long expectedRevision) {
        access.requireAllowed(context,DealAction.MANAGE_DUE_DILIGENCE,dealId,null);
        return mutate(context,dealId,caseId,fingerprint("CHECKLIST_SATISFY",caseId,code,evidenceIds,expectedRevision),
                "deal.due-diligence-checklist-satisfied",(c,d)->c.satisfyChecklistItem(d,context.actorPartyId(),code,evidenceIds,expectedRevision));
    }
    @Override public DueDiligenceCase markChecklistNotApplicable(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,String code,String reason,long expectedRevision) {
        access.requireAllowed(context,DealAction.MANAGE_DUE_DILIGENCE,dealId,null);
        return mutate(context,dealId,caseId,fingerprint("CHECKLIST_NA",caseId,code,reason,expectedRevision),
                "deal.due-diligence-checklist-not-applicable",(c,d)->c.markChecklistNotApplicable(d,context.actorPartyId(),code,reason,expectedRevision));
    }
    @Override public DueDiligenceCase raiseFinding(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,UUID findingId,String code,String description,FindingSeverity severity,long expectedRevision) {
        access.requireAllowed(context,DealAction.RAISE_DUE_DILIGENCE_FINDING,dealId,null);
        return mutate(context,dealId,caseId,fingerprint("FINDING_RAISE",caseId,findingId,code,description,severity,expectedRevision),
                "deal.due-diligence-finding-raised",(c,d)->c.raiseFinding(d,
                        DueDiligenceFinding.raise(findingId,code,description,severity,context.actorPartyId(),context.occurredAt()),expectedRevision));
    }
    @Override public DueDiligenceCase assignRemediation(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,UUID findingId,UUID ownerPartyId,String plan,long expectedCaseRevision) {
        access.requireAllowed(context,DealAction.MANAGE_REMEDIATION,dealId,ownerPartyId);
        return updateFinding(context,dealId,caseId,findingId,expectedCaseRevision,
                "FINDING_ASSIGN",fingerprint("FINDING_ASSIGN",caseId,findingId,ownerPartyId,plan,expectedCaseRevision),
                "deal.due-diligence-remediation-assigned",f->f.assign(ownerPartyId,plan,context.occurredAt()));
    }
    @Override public DueDiligenceCase startRemediation(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,UUID findingId,long expectedCaseRevision) {
        access.requireAllowed(context,DealAction.MANAGE_REMEDIATION,dealId,context.actorPartyId());
        return updateFinding(context,dealId,caseId,findingId,expectedCaseRevision,
                "FINDING_START",fingerprint("FINDING_START",caseId,findingId,expectedCaseRevision),
                "deal.due-diligence-remediation-started",f->{
                    if(!context.actorPartyId().equals(f.remediationOwnerPartyId()))
                        throw new IllegalArgumentException("only remediation owner may start remediation");
                    return f.startRemediation(context.occurredAt());
                });
    }
    @Override public DueDiligenceCase resolveFinding(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,UUID findingId,String outcome,long expectedCaseRevision) {
        access.requireAllowed(context,DealAction.MANAGE_REMEDIATION,dealId,context.actorPartyId());
        return updateFinding(context,dealId,caseId,findingId,expectedCaseRevision,
                "FINDING_RESOLVE",fingerprint("FINDING_RESOLVE",caseId,findingId,outcome,expectedCaseRevision),
                "deal.due-diligence-finding-resolved",f->f.resolve(context.actorPartyId(),outcome,context.occurredAt()));
    }
    @Override public DueDiligenceCase acceptRisk(CommandContext context, DealId dealId,
            DueDiligenceCaseId caseId,UUID findingId,String decisionReference,long expectedCaseRevision) {
        access.requireAllowed(context,DealAction.ACCEPT_DUE_DILIGENCE_RISK,dealId,null);
        return updateFinding(context,dealId,caseId,findingId,expectedCaseRevision,
                "FINDING_ACCEPT_RISK",fingerprint("FINDING_ACCEPT_RISK",caseId,findingId,decisionReference,expectedCaseRevision),
                "deal.due-diligence-risk-accepted",f->f.acceptRisk(decisionReference,context.occurredAt()));
    }
    @Override public DueDiligenceCase complete(CommandContext context,DealId dealId,
            DueDiligenceCaseId caseId,long expectedRevision) {
        access.requireAllowed(context,DealAction.COMPLETE_DUE_DILIGENCE,dealId,null);
        return mutate(context,dealId,caseId,fingerprint("COMPLETE",caseId,expectedRevision),
                "deal.due-diligence-completed",(c,d)->c.complete(d,context.actorPartyId(),expectedRevision));
    }
    @Override public DueDiligenceCase cancel(CommandContext context,DealId dealId,
            DueDiligenceCaseId caseId,String reason,long expectedRevision) {
        access.requireAllowed(context,DealAction.CANCEL_DUE_DILIGENCE,dealId,null);
        return mutate(context,dealId,caseId,fingerprint("CANCEL",caseId,reason,expectedRevision),
                "deal.due-diligence-cancelled",(c,d)->c.cancel(d,context.actorPartyId(),reason,expectedRevision));
    }

    @Override public DueDiligenceCase get(CommandContext context, DealId dealId, DueDiligenceCaseId caseId) {
        access.requireAllowed(context, DealAction.READ, dealId, null);
        requireDeal(context, dealId);
        return requireCase(context, caseId, dealId);
    }

    private DueDiligenceCase updateFinding(CommandContext context,DealId dealId,DueDiligenceCaseId caseId,
            UUID findingId,long expectedCaseRevision,String command,String fp,String eventType,
            java.util.function.UnaryOperator<DueDiligenceFinding> operation) {
        return mutate(context,dealId,caseId,fp,eventType,(c,d)->{
            DueDiligenceFinding current=c.findings().get(findingId);
            if(current==null)throw new IllegalArgumentException("finding not found");
            c.updateFinding(d,context.actorPartyId(),operation.apply(current),expectedCaseRevision);
        });
    }
    private DueDiligenceCase mutate(CommandContext context,DealId dealId,DueDiligenceCaseId caseId,
            String fp,String eventType,java.util.function.BiConsumer<DueDiligenceCase,Deal> operation) {
        return transactions.execute(()->{
            Optional<DueDiligenceCase> replay=replay(context,fp);
            if(replay.isPresent())return replay.get();
            DueDiligenceCase diligenceCase=requireCase(context,caseId,dealId);
            operation.accept(diligenceCase,requireDeal(context,dealId));
            cases.save(diligenceCase); record(context,fp,diligenceCase);
            emit(context,diligenceCase,dealId,eventType);
            return diligenceCase;
        });
    }
    private Deal requireDeal(CommandContext context,DealId id) {
        return deals.findById(context.tenantId(),id).orElseThrow(()->new DealNotFoundException(id));
    }
    private DueDiligenceCase requireCase(CommandContext context,DueDiligenceCaseId id,DealId dealId) {
        return cases.findById(context.tenantId(),id).filter(c->c.dealId().equals(dealId))
                .orElseThrow(()->new IllegalArgumentException("due-diligence case not found"));
    }
    private Optional<DueDiligenceCase> replay(CommandContext context,String fp) {
        return deduplication.find(context).map(receipt->{
            if(!receipt.fingerprint().equals(fp))throw new IdempotencyConflictException(context.idempotencyKey());
            return cases.findById(context.tenantId(),new DueDiligenceCaseId(receipt.caseId()))
                    .filter(c->c.dealId().value().equals(receipt.dealId()))
                    .orElseThrow(()->new IllegalStateException("idempotency receipt references missing case"));
        });
    }
    private void record(CommandContext context,String fp,DueDiligenceCase c) {
        deduplication.record(context,new DueDiligenceCommandDeduplication.DueDiligenceCommandReceipt(
                fp,c.id().value(),c.dealId().value()));
    }
    private void emit(CommandContext context,DueDiligenceCase c,DealId dealId,String type) {
        outbox.append(new DueDiligenceEventEnvelope(UUID.randomUUID(),type,2,context.tenantId(),
                context.actorId(),context.actorPartyId(),context.correlationId(),context.causationId(),
                dealId.value(),c.id().value(),c.revision(),context.occurredAt(),DueDiligenceEventData.from(c)));
    }
    private static String fingerprint(Object... values) {
        StringBuilder out=new StringBuilder();
        for(Object value:values) {
            String normalized=value==null?"":value instanceof Collection<?> c
                    ? c.stream().map(String::valueOf).sorted().toList().toString():String.valueOf(value);
            out.append(normalized.length()).append(':').append(normalized);
        }
        return out.toString();
    }
}
