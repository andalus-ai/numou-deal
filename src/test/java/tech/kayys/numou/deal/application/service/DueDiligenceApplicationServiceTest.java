package tech.kayys.numou.deal.application.service;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.deal.application.*;
import tech.kayys.numou.deal.application.port.out.*;
import tech.kayys.numou.deal.domain.*;

class DueDiligenceApplicationServiceTest {
    private static final Instant NOW=Instant.parse("2026-12-29T06:00:00Z");
    private final UUID tenant=UUID.randomUUID(), actor=UUID.randomUUID();
    private final UUID initiator=UUID.randomUUID(), participant=UUID.randomUUID();
    private final MemoryDeals deals=new MemoryDeals();
    private final MemoryCases cases=new MemoryCases();
    private final MemoryDedup dedup=new MemoryDedup();
    private final List<DueDiligenceEventEnvelope> events=new ArrayList<>();
    private final List<DealAction> authorized=new ArrayList<>();
    private final DueDiligenceApplicationService service=new DueDiligenceApplicationService(
            deals,cases,(ctx,action,deal,target)->authorized.add(action),
            new TransactionBoundary(){public <T>T execute(Work<T> work){return work.run();}},
            dedup,events::add);

    private CommandContext context(UUID party,String key,long seconds) {
        return new CommandContext(tenant,actor,party,"dd-correlation",null,key,NOW.plusSeconds(seconds));
    }
    private Deal diligenceDeal() {
        Deal deal=Deal.draft(DealId.newId(),tenant,initiator,DealType.INVESTMENT,"Joint venture","Review",NOW);
        deal.invite(participant,Set.of(ParticipantRole.INVESTOR_CANDIDATE),NOW.plusSeconds(1),0);
        deal.respondToInvitation(participant,true,NOW.plusSeconds(2),1);
        deal.transitionTo(DealStatus.INITIATED,initiator,NOW.plusSeconds(3),"",2);
        deal.transitionTo(DealStatus.DISCOVERY,initiator,NOW.plusSeconds(4),"",3);
        deal.transitionTo(DealStatus.DUE_DILIGENCE,initiator,NOW.plusSeconds(5),"",4);
        deals.save(deal); return deal;
    }

    @Test void useCasesAreIdempotentTenantScopedAndEmitVersionedEvents() {
        Deal deal=diligenceDeal();
        DueDiligenceCaseId id=DueDiligenceCaseId.newId();
        List<DueDiligenceChecklistItem> checklist=List.of(
                DueDiligenceChecklistItem.pending("legal.registration","Verify registration",true,true));
        CommandContext openContext=context(initiator,"open-dd",6);
        DueDiligenceCase opened=service.open(openContext,deal.id(),id,checklist);
        DueDiligenceCase replay=service.open(openContext,deal.id(),id,checklist);
        assertEquals(opened.id(),replay.id());
        assertEquals(1,events.size());
        assertEquals(actor,events.getFirst().actorId());
        assertEquals(initiator,events.getFirst().actorPartyId());

        EvidenceReference evidence=new EvidenceReference(UUID.randomUUID(),tenant,deal.id(),
                "document://registry/extract",EvidenceClassification.RESTRICTED,participant,
                NOW.plusSeconds(7),"sha256:verified");
        DueDiligenceCase withEvidence=service.addEvidence(context(participant,"evidence-1",7),
                deal.id(),id,evidence,0);
        DueDiligenceCase satisfied=service.satisfyChecklistItem(context(initiator,"checklist-1",8),
                deal.id(),id,"legal.registration",Set.of(evidence.id()),1);
        DueDiligenceCase completed=service.complete(context(initiator,"complete-dd",9),
                deal.id(),id,2);
        assertEquals(DueDiligenceStatus.COMPLETED,completed.status());
        assertEquals(4,events.size());
        assertEquals(DealAction.OPEN_DUE_DILIGENCE,authorized.get(1));
        assertEquals(DealAction.SUBMIT_DUE_DILIGENCE_EVIDENCE,authorized.get(2));
        assertEquals(DealAction.MANAGE_DUE_DILIGENCE,authorized.get(3));
        assertEquals(DealAction.COMPLETE_DUE_DILIGENCE,authorized.get(4));
        assertEquals(3,events.getLast().resourceRevision());
    }

    @Test void idempotencyKeyCannotBeReusedForDifferentCommand() {
        Deal deal=diligenceDeal();
        DueDiligenceCaseId id=DueDiligenceCaseId.newId();
        CommandContext ctx=context(initiator,"same-key",6);
        service.open(ctx,deal.id(),id,List.of());
        assertThrows(IdempotencyConflictException.class,()->service.open(ctx,deal.id(),id,
                List.of(DueDiligenceChecklistItem.pending("new.item","Different",false,false))));
    }

    private static final class MemoryDeals implements DealStore {
        private final Map<String,Deal> data=new HashMap<>();
        public Optional<Deal> findById(UUID tenantId,DealId id){return Optional.ofNullable(data.get(tenantId+":"+id.value()));}
        public void save(Deal d){data.put(d.tenantId()+":"+d.id().value(),d);}
    }
    private static final class MemoryCases implements DueDiligenceStore {
        private final Map<String,DueDiligenceCase> data=new HashMap<>();
        public Optional<DueDiligenceCase> findById(UUID tenantId,DueDiligenceCaseId id){return Optional.ofNullable(data.get(tenantId+":"+id.value()));}
        public void save(DueDiligenceCase c){data.put(c.tenantId()+":"+c.id().value(),c);}
    }
    private static final class MemoryDedup implements DueDiligenceCommandDeduplication {
        private final Map<String,DueDiligenceCommandReceipt> data=new HashMap<>();
        private String key(CommandContext c){return c.tenantId()+":"+c.actorId()+":"+c.idempotencyKey();}
        public Optional<DueDiligenceCommandReceipt> find(CommandContext c){return Optional.ofNullable(data.get(key(c)));}
        public void record(CommandContext c,DueDiligenceCommandReceipt receipt){
            if(data.putIfAbsent(key(c),receipt)!=null)throw new IllegalStateException("duplicate idempotency key");
        }
    }
}
