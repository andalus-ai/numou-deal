package tech.kayys.numou.deal.domain;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class DueDiligenceCaseTest {
    private static final Instant NOW=Instant.parse("2026-12-29T06:00:00Z");
    private final UUID tenant=UUID.randomUUID();
    private final UUID initiator=UUID.randomUUID();
    private final UUID participant=UUID.randomUUID();

    private Deal diligenceDeal() {
        Deal deal=Deal.draft(DealId.newId(),tenant,initiator,DealType.INVESTMENT,"Joint venture","Review",NOW);
        deal.invite(participant,Set.of(ParticipantRole.INVESTOR_CANDIDATE),NOW.plusSeconds(1),0);
        deal.respondToInvitation(participant,true,NOW.plusSeconds(2),1);
        deal.transitionTo(DealStatus.INITIATED,initiator,NOW.plusSeconds(3),"",2);
        deal.transitionTo(DealStatus.DISCOVERY,initiator,NOW.plusSeconds(4),"",3);
        deal.transitionTo(DealStatus.DUE_DILIGENCE,initiator,NOW.plusSeconds(5),"",4);
        return deal;
    }
    private DueDiligenceCase open(Deal deal) {
        return DueDiligenceCase.open(DueDiligenceCaseId.newId(),deal,List.of(
                DueDiligenceChecklistItem.pending("legal.registration","Verify legal registration",true,true),
                DueDiligenceChecklistItem.pending("commercial.references","Check references",false,false)),NOW.plusSeconds(6));
    }

    @Test void evidenceAndChecklistAreTenantDealBoundAndCompletionIsGuarded() {
        Deal deal=diligenceDeal(); DueDiligenceCase c=open(deal);
        EvidenceReference evidence=new EvidenceReference(UUID.randomUUID(),tenant,deal.id(),
                "document://registry/extract-123",EvidenceClassification.RESTRICTED,initiator,
                NOW.plusSeconds(7),"sha256:abc");
        c.addEvidence(deal,initiator,evidence,0);
        c.satisfyChecklistItem(deal,initiator,"legal.registration",Set.of(evidence.id()),1);
        c.markChecklistNotApplicable(deal,participant,"commercial.references","Not required for this deal",2);
        c.complete(deal,initiator,3);
        assertEquals(DueDiligenceStatus.COMPLETED,c.status());
        assertThrows(IllegalStateException.class,()->c.addEvidence(deal,initiator,
                new EvidenceReference(UUID.randomUUID(),tenant,deal.id(),"document://another",
                        EvidenceClassification.PARTICIPANT,initiator,NOW.plusSeconds(8),null),4));
    }

    @Test void unresolvedFindingsBlockCompletionUntilRemediated() {
        Deal deal=diligenceDeal(); DueDiligenceCase c=open(deal);
        EvidenceReference evidence=new EvidenceReference(UUID.randomUUID(),tenant,deal.id(),
                "document://registry/ownership",EvidenceClassification.RESTRICTED,initiator,
                NOW.plusSeconds(7),null);
        c.addEvidence(deal,initiator,evidence,0);
        c.satisfyChecklistItem(deal,initiator,"legal.registration",Set.of(evidence.id()),1);
        DueDiligenceFinding finding=DueDiligenceFinding.raise(UUID.randomUUID(),"ownership.disclosure",
                "Ownership disclosure is incomplete",FindingSeverity.HIGH,initiator,NOW.plusSeconds(8));
        c.raiseFinding(deal,finding,2);
        assertThrows(IllegalStateException.class,()->c.complete(deal,initiator,3));
        DueDiligenceFinding assigned=finding.assign(participant,"Provide verified ownership schedule",NOW.plusSeconds(9));
        c.updateFinding(deal,initiator,assigned,3);
        DueDiligenceFinding started=assigned.startRemediation(NOW.plusSeconds(10));
        c.updateFinding(deal,participant,started,4);
        DueDiligenceFinding resolved=started.resolve(participant,"Verified schedule attached",NOW.plusSeconds(11));
        c.updateFinding(deal,participant,resolved,5);
        c.complete(deal,initiator,6);
        assertEquals(DueDiligenceStatus.COMPLETED,c.status());
    }

    @Test void riskAcceptanceRequiresAuthorityDecisionReference() {
        DueDiligenceFinding finding=DueDiligenceFinding.raise(UUID.randomUUID(),"tax.exposure",
                "Potential historical tax exposure",FindingSeverity.MODERATE,initiator,NOW);
        assertThrows(IllegalArgumentException.class,()->finding.acceptRisk(" ",NOW.plusSeconds(1)));
        DueDiligenceFinding accepted=finding.acceptRisk("governance-decision://decision-42",NOW.plusSeconds(1));
        assertEquals(FindingStatus.RISK_ACCEPTED,accepted.status());
        assertEquals("governance-decision://decision-42",accepted.authorityDecisionReference());
    }

    @Test void tenantDealAndOptimisticRevisionAreEnforced() {
        Deal deal=diligenceDeal(); DueDiligenceCase c=open(deal);
        EvidenceReference foreign=new EvidenceReference(UUID.randomUUID(),UUID.randomUUID(),deal.id(),
                "document://foreign",EvidenceClassification.CONFIDENTIAL,initiator,NOW.plusSeconds(7),null);
        assertThrows(IllegalArgumentException.class,()->c.addEvidence(deal,initiator,foreign,0));
        assertThrows(IllegalStateException.class,()->c.markChecklistNotApplicable(
                deal,initiator,"commercial.references","Not needed",1));
        assertThrows(IllegalStateException.class,()->c.satisfyChecklistItem(
                deal,initiator,"commercial.references",Set.of(),1));
    }

    @Test void openingRequiresDealToEnterDueDiligence() {
        Deal deal=Deal.draft(DealId.newId(),tenant,initiator,DealType.INVESTMENT,"New deal","",NOW);
        assertThrows(IllegalStateException.class,()->DueDiligenceCase.open(
                DueDiligenceCaseId.newId(),deal,List.of(),NOW));
    }
}
