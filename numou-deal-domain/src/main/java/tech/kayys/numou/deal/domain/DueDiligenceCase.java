package tech.kayys.numou.deal.domain;
import java.time.Instant;
import java.util.*;

/** Tenant-scoped due-diligence aggregate. Binary documents remain owned by Document. */
public final class DueDiligenceCase {
    private final DueDiligenceCaseId id;
    private final UUID tenantId;
    private final DealId dealId;
    private final Map<String, DueDiligenceChecklistItem> checklist = new LinkedHashMap<>();
    private final Map<UUID, EvidenceReference> evidence = new LinkedHashMap<>();
    private final Map<UUID, DueDiligenceFinding> findings = new LinkedHashMap<>();
    private final Instant openedAt;
    private DueDiligenceStatus status = DueDiligenceStatus.OPEN;
    private long revision;

    private DueDiligenceCase(DueDiligenceCaseId id, Deal deal,
            Collection<DueDiligenceChecklistItem> items, Instant at) {
        this.id=Objects.requireNonNull(id); this.tenantId=deal.tenantId(); this.dealId=deal.id();
        this.openedAt=Objects.requireNonNull(at);
        for (DueDiligenceChecklistItem item : items) {
            if (checklist.putIfAbsent(item.code(), item) != null)
                throw new IllegalArgumentException("duplicate checklist code: " + item.code());
        }
    }
    public static DueDiligenceCase open(DueDiligenceCaseId id, Deal deal,
            Collection<DueDiligenceChecklistItem> checklist, Instant at) {
        Objects.requireNonNull(deal);
        if (deal.status() != DealStatus.DUE_DILIGENCE)
            throw new IllegalStateException("deal must be in DUE_DILIGENCE before opening a case");
        if (deal.acceptedParticipantCount() < 2)
            throw new IllegalStateException("due diligence requires at least two accepted participants");
        return new DueDiligenceCase(id, deal, List.copyOf(checklist), at);
    }
    public void addEvidence(Deal deal, UUID actorPartyId, EvidenceReference ref, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal); requireParticipant(deal, actorPartyId);
        Objects.requireNonNull(ref);
        if (!tenantId.equals(ref.tenantId()) || !dealId.equals(ref.dealId()))
            throw new IllegalArgumentException("evidence belongs to a different tenant or deal");
        if (!actorPartyId.equals(ref.submittedByPartyId()))
            throw new IllegalArgumentException("evidence submitter must match the trusted actor Party");
        if (ref.submittedAt().isBefore(openedAt))
            throw new IllegalArgumentException("evidence cannot predate due-diligence case opening");
        if (evidence.putIfAbsent(ref.id(), ref) != null) throw new IllegalStateException("evidence already exists");
        status=DueDiligenceStatus.IN_PROGRESS; revision++;
    }
    public void satisfyChecklistItem(Deal deal, UUID actorPartyId, String code,
            Set<UUID> evidenceIds, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal); requireParticipant(deal, actorPartyId);
        DueDiligenceChecklistItem item=requireChecklist(code);
        Set<UUID> ids=Set.copyOf(evidenceIds == null ? Set.of() : evidenceIds);
        if (!evidence.keySet().containsAll(ids)) throw new IllegalArgumentException("checklist references unknown evidence");
        checklist.put(code, item.satisfy(ids)); status=DueDiligenceStatus.IN_PROGRESS; revision++;
    }
    public void markChecklistNotApplicable(Deal deal, UUID actorPartyId, String code,
            String reason, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal); requireParticipant(deal, actorPartyId);
        checklist.put(code, requireChecklist(code).markNotApplicable(reason)); status=DueDiligenceStatus.IN_PROGRESS; revision++;
    }
    public void raiseFinding(Deal deal, DueDiligenceFinding finding, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal);
        requireParticipant(deal, finding.raisedByPartyId());
        if (finding.raisedAt().isBefore(openedAt))
            throw new IllegalArgumentException("finding cannot predate due-diligence case opening");
        if (!tenantId.equals(deal.tenantId()) || !dealId.equals(deal.id()))
            throw new IllegalArgumentException("deal does not match due-diligence case");
        if (findings.putIfAbsent(finding.id(), finding) != null) throw new IllegalStateException("finding already exists");
        status=DueDiligenceStatus.IN_PROGRESS; revision++;
    }
    public void updateFinding(Deal deal, UUID actorPartyId, DueDiligenceFinding finding, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal); requireParticipant(deal, actorPartyId);
        DueDiligenceFinding existing=findings.get(Objects.requireNonNull(finding).id());
        if(existing==null)throw new IllegalArgumentException("finding not found");
        if(!existing.code().equals(finding.code()) || !existing.raisedByPartyId().equals(finding.raisedByPartyId()))
            throw new IllegalArgumentException("finding identity cannot change");
        if(finding.revision()!=existing.revision()+1)throw new IllegalArgumentException("finding revision must advance by one");
        if(finding.remediationOwnerPartyId()!=null) requireParticipant(deal,finding.remediationOwnerPartyId());
        findings.put(finding.id(),finding); revision++;
    }
    public void complete(Deal deal, UUID actorPartyId, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal); requireParticipant(deal, actorPartyId);
        boolean incomplete=checklist.values().stream().anyMatch(i->i.mandatory()
                && i.status()!=ChecklistItemStatus.SATISFIED && i.status()!=ChecklistItemStatus.NOT_APPLICABLE);
        if(incomplete)throw new IllegalStateException("mandatory checklist items remain incomplete");
        boolean unresolved=findings.values().stream().anyMatch(f->f.status()!=FindingStatus.RESOLVED
                && f.status()!=FindingStatus.RISK_ACCEPTED);
        if(unresolved)throw new IllegalStateException("unresolved findings remain");
        status=DueDiligenceStatus.COMPLETED; revision++;
    }
    public void cancel(Deal deal, UUID actorPartyId, String reason, long expectedRevision) {
        assertRevision(expectedRevision); requireActive(deal); requireParticipant(deal, actorPartyId);
        if(reason==null||reason.isBlank())throw new IllegalArgumentException("cancellation reason is required");
        status=DueDiligenceStatus.CANCELLED; revision++;
    }
    private void requireActive(Deal deal) {
        Objects.requireNonNull(deal);
        if(!tenantId.equals(deal.tenantId())||!dealId.equals(deal.id()))
            throw new IllegalArgumentException("deal does not match due-diligence case");
        if(status.terminal())throw new IllegalStateException("due-diligence case is terminal");
        if(deal.status()!=DealStatus.DUE_DILIGENCE)
            throw new IllegalStateException("deal is not in due-diligence phase");
    }
    private void requireParticipant(Deal deal, UUID partyId) {
        DealParticipant p=deal.participants().get(Objects.requireNonNull(partyId));
        if(p==null||p.status()!=ParticipantStatus.ACCEPTED)
            throw new IllegalArgumentException("actor must be an accepted deal participant");
    }
    private DueDiligenceChecklistItem requireChecklist(String code) {
        DueDiligenceChecklistItem item=checklist.get(Objects.requireNonNull(code));
        if(item==null)throw new IllegalArgumentException("checklist item not found: "+code);
        return item;
    }
    private void assertRevision(long expected) {
        if(revision!=expected)throw new IllegalStateException("stale due-diligence revision: expected "+expected+" but was "+revision);
    }
    public DueDiligenceCaseId id(){return id;} public UUID tenantId(){return tenantId;} public DealId dealId(){return dealId;}
    public Instant openedAt(){return openedAt;} public DueDiligenceStatus status(){return status;} public long revision(){return revision;}
    public Map<String,DueDiligenceChecklistItem> checklist(){return Collections.unmodifiableMap(new LinkedHashMap<>(checklist));}
    public Map<UUID,EvidenceReference> evidence(){return Collections.unmodifiableMap(new LinkedHashMap<>(evidence));}
    public Map<UUID,DueDiligenceFinding> findings(){return Collections.unmodifiableMap(new LinkedHashMap<>(findings));}
}
