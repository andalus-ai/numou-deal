package tech.kayys.numou.deal.domain;
import java.time.Instant;
import java.util.*;
public final class Deal {
    private final DealId id; private final UUID tenantId; private final UUID initiatorPartyId;
    private final DealType type; private final String title; private final String description;
    private final Instant createdAt;
    private final Map<UUID, DealParticipant> participants = new LinkedHashMap<>();
    private final List<DealTransition> transitions = new ArrayList<>();
    private DealStatus status = DealStatus.DRAFT; private long revision; private long expectedStoredRevision;

    private Deal(DealId id, UUID tenantId, UUID initiatorPartyId, DealType type,
                 String title, String description, Instant createdAt) {
        this.id=Objects.requireNonNull(id); this.tenantId=Objects.requireNonNull(tenantId);
        this.initiatorPartyId=Objects.requireNonNull(initiatorPartyId); this.type=Objects.requireNonNull(type);
        this.title=requireText(title); this.description=description==null?"":description.strip();
        this.createdAt=Objects.requireNonNull(createdAt);
        participants.put(initiatorPartyId,new DealParticipant(initiatorPartyId,Set.of(ParticipantRole.INITIATOR),
                ParticipantStatus.ACCEPTED,createdAt,createdAt));
    }
    public static Deal draft(DealId id, UUID tenantId, UUID initiatorPartyId, DealType type,
                             String title, String description, Instant createdAt) {
        return new Deal(id,tenantId,initiatorPartyId,type,title,description,createdAt);
    }
    /** Rehydrates a persisted aggregate while validating its structural invariants. */
    public static Deal reconstitute(DealId id, UUID tenantId, UUID initiatorPartyId, DealType type,
                                    String title, String description, Instant createdAt,
                                    DealStatus status, long revision,
                                    Map<UUID, DealParticipant> participants,
                                    List<DealTransition> transitions) {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(participants, "participants");
        Objects.requireNonNull(transitions, "transitions");
        if (revision < 0) throw new IllegalArgumentException("revision cannot be negative");
        DealParticipant initiator = participants.get(Objects.requireNonNull(initiatorPartyId));
        if (initiator == null || initiator.status() != ParticipantStatus.ACCEPTED
                || !initiator.roles().contains(ParticipantRole.INITIATOR)) {
            throw new IllegalArgumentException("Persisted initiator must remain an accepted initiator participant");
        }
        for (var entry : participants.entrySet()) {
            if (!entry.getKey().equals(entry.getValue().partyId())) {
                throw new IllegalArgumentException("Participant map key does not match party id");
            }
        }
        long previousRevision = 0;
        for (DealTransition transition : transitions) {
            if (transition.revision() <= previousRevision || transition.revision() > revision) {
                throw new IllegalArgumentException("Persisted transition revisions must be strictly increasing and bounded by aggregate revision");
            }
            previousRevision = transition.revision();
        }
        if (transitions.isEmpty() && status != DealStatus.DRAFT) {
            throw new IllegalArgumentException("Non-draft deal must have transition history");
        }
        if (!transitions.isEmpty() && transitions.get(transitions.size() - 1).to() != status) {
            throw new IllegalArgumentException("Last persisted transition must match current status");
        }
        Deal deal = new Deal(id, tenantId, initiatorPartyId, type, title, description, createdAt);
        deal.participants.clear();
        deal.participants.putAll(participants);
        deal.status = status;
        deal.revision = revision;
        deal.expectedStoredRevision = revision;
        deal.transitions.addAll(transitions);
        return deal;
    }
    public void invite(UUID partyId, Set<ParticipantRole> roles, Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireMutable(); Objects.requireNonNull(partyId);
        if(partyId.equals(initiatorPartyId)) throw new IllegalArgumentException("Initiator is already a participant");
        if(participants.containsKey(partyId)) throw new IllegalStateException("Party already participates");
        if(status!=DealStatus.DRAFT && status!=DealStatus.INITIATED && status!=DealStatus.INVITING)
            throw new IllegalStateException("Invitations are closed after discovery");
        participants.put(partyId,new DealParticipant(partyId,roles,ParticipantStatus.INVITED,Objects.requireNonNull(at),null));
        revision++;
    }
    public void respondToInvitation(UUID partyId, boolean accepted, Instant at, long expectedRevision) {
        assertRevision(expectedRevision); requireMutable();
        DealParticipant p=requireParticipant(partyId); participants.put(partyId,p.respond(accepted,at)); revision++;
    }
    public void removeParticipant(UUID partyId,long expectedRevision) {
        assertRevision(expectedRevision); requireMutable();
        if(partyId.equals(initiatorPartyId)) throw new IllegalArgumentException("Initiator cannot be removed");
        DealParticipant p=requireParticipant(partyId);
        if(p.status()!=ParticipantStatus.REMOVED){participants.put(partyId,p.withStatus(ParticipantStatus.REMOVED));revision++;}
    }
    public void transitionTo(DealStatus next,UUID actorId,Instant at,String reason,long expectedRevision) {
        assertRevision(expectedRevision); requireMutable(); Objects.requireNonNull(next); Objects.requireNonNull(actorId); Objects.requireNonNull(at);
        if(!allowed(status,next)) throw new IllegalStateException("Invalid transition: "+status+" -> "+next);
        if(requiresMultiple(next)&&acceptedParticipantCount()<2)
            throw new IllegalStateException("At least two accepted participants are required for "+next);
        DealStatus previous=status; status=next; revision++;
        transitions.add(new DealTransition(previous,next,actorId,at,reason,revision));
    }
    private boolean requiresMultiple(DealStatus s) {
        return switch(s){case NEGOTIATION,AGREEMENT_PENDING,FORMATION_PENDING,FORMED,HANDOFF_COMPLETED->true;default->false;};
    }
    private boolean allowed(DealStatus from,DealStatus to) {
        if(from.terminal()) return false;
        if(to==DealStatus.REJECTED||to==DealStatus.WITHDRAWN||to==DealStatus.EXPIRED||to==DealStatus.CANCELLED||to==DealStatus.UNSUCCESSFUL)return true;
        return switch(from){
            case DRAFT->to==DealStatus.INITIATED;
            case INITIATED->to==DealStatus.INVITING||to==DealStatus.DISCOVERY;
            case INVITING->to==DealStatus.DISCOVERY;
            case DISCOVERY->to==DealStatus.DUE_DILIGENCE||to==DealStatus.NEGOTIATION;
            case DUE_DILIGENCE->to==DealStatus.NEGOTIATION||to==DealStatus.DISCOVERY;
            case NEGOTIATION->to==DealStatus.DUE_DILIGENCE||to==DealStatus.AGREEMENT_PENDING;
            case AGREEMENT_PENDING->to==DealStatus.NEGOTIATION||to==DealStatus.FORMATION_PENDING;
            case FORMATION_PENDING->to==DealStatus.AGREEMENT_PENDING||to==DealStatus.FORMED;
            case FORMED->to==DealStatus.HANDOFF_COMPLETED;
            default->false;
        };
    }
    private void assertRevision(long expected) {
        if(revision!=expected) throw new IllegalStateException("Stale deal revision: expected "+expected+" but was "+revision);
    }
    private void requireMutable(){if(status.terminal())throw new IllegalStateException("Terminal deal cannot be modified");}
    private DealParticipant requireParticipant(UUID id){
        DealParticipant p=participants.get(Objects.requireNonNull(id));
        if(p==null)throw new IllegalArgumentException("Party is not a participant"); return p;
    }
    private static String requireText(String s){if(s==null||s.isBlank())throw new IllegalArgumentException("title is required");return s.strip();}
    public DealId id(){return id;} public UUID tenantId(){return tenantId;} public UUID initiatorPartyId(){return initiatorPartyId;}
    public DealType type(){return type;} public String title(){return title;} public String description(){return description;}
    public Instant createdAt(){return createdAt;} public DealStatus status(){return status;} public long revision(){return revision;} public long expectedStoredRevision(){return expectedStoredRevision;}
    public Map<UUID,DealParticipant> participants(){return Collections.unmodifiableMap(new LinkedHashMap<>(participants));}
    public List<DealTransition> transitions(){return List.copyOf(transitions);}
    public long acceptedParticipantCount(){return participants.values().stream().filter(p->p.status()==ParticipantStatus.ACCEPTED).count();}
}