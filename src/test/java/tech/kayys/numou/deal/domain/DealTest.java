package tech.kayys.numou.deal.domain;
import static org.junit.jupiter.api.Assertions.*;
import java.time.Instant; import java.util.Set; import java.util.UUID;
import org.junit.jupiter.api.Test;
class DealTest {
    private static final Instant NOW=Instant.parse("2026-12-29T04:00:00Z");
    private final UUID tenant=UUID.randomUUID(),initiator=UUID.randomUUID(),investor=UUID.randomUUID();
    private Deal draft(){return Deal.draft(DealId.newId(),tenant,initiator,DealType.INVESTMENT,"Retail venture","Investor discussion",NOW);}
    @Test void initiatorIsAcceptedAndDealStartsDraft(){
        Deal d=draft();assertEquals(DealStatus.DRAFT,d.status());assertEquals(0,d.revision());assertEquals(1,d.acceptedParticipantCount());
        assertTrue(d.participants().get(initiator).roles().contains(ParticipantRole.INITIATOR));
    }
    @Test void invitationMustBeAcceptedBeforeNegotiation(){
        Deal d=draft();d.invite(investor,Set.of(ParticipantRole.INVESTOR_CANDIDATE),NOW.plusSeconds(1),0);
        d.transitionTo(DealStatus.INITIATED,initiator,NOW.plusSeconds(2),"",1);
        d.transitionTo(DealStatus.INVITING,initiator,NOW.plusSeconds(3),"",2);
        d.transitionTo(DealStatus.DISCOVERY,initiator,NOW.plusSeconds(4),"",3);
        assertThrows(IllegalStateException.class,()->d.transitionTo(DealStatus.NEGOTIATION,initiator,NOW.plusSeconds(5),"",3));
        d.respondToInvitation(investor,true,NOW.plusSeconds(6),3);
        d.transitionTo(DealStatus.NEGOTIATION,initiator,NOW.plusSeconds(7),"",4);
        assertEquals(DealStatus.NEGOTIATION,d.status());assertEquals(5,d.revision());
    }
    @Test void staleRevisionIsRejected(){
        Deal d=draft();assertThrows(IllegalStateException.class,()->d.transitionTo(DealStatus.INITIATED,initiator,NOW,"",1));
    }
    @Test void terminalDealCannotBeChanged(){
        Deal d=draft();d.transitionTo(DealStatus.CANCELLED,initiator,NOW,"Cancelled",0);
        assertTrue(d.status().terminal());assertThrows(IllegalStateException.class,()->d.invite(investor,Set.of(ParticipantRole.INVESTOR_CANDIDATE),NOW,1));
    }
    @Test void initiatorCannotBeRemoved(){
        Deal d=draft();assertThrows(IllegalArgumentException.class,()->d.removeParticipant(initiator,0));
    }
    @Test void transitionHistoryIsAppendOnlyAndRevisioned(){
        Deal d=draft();d.transitionTo(DealStatus.INITIATED,initiator,NOW,"Open",0);
        d.transitionTo(DealStatus.INVITING,initiator,NOW.plusSeconds(1),"",1);
        assertEquals(2,d.transitions().size());assertEquals(2,d.transitions().get(1).revision());
    }
}