package tech.kayys.numou.deal.domain;
import java.time.Instant;
import java.util.*;

/** Finding and remediation provenance; formal risk acceptance requires an external authority decision reference. */
public record DueDiligenceFinding(UUID id, String code, String description, FindingSeverity severity,
        UUID raisedByPartyId, FindingStatus status, UUID remediationOwnerPartyId, String remediationPlan,
        String resolution, String authorityDecisionReference, Instant raisedAt, Instant updatedAt, long revision) {
    public DueDiligenceFinding {
        Objects.requireNonNull(id); code = required(code, "code"); description = required(description, "description");
        Objects.requireNonNull(severity); Objects.requireNonNull(raisedByPartyId); Objects.requireNonNull(status);
        remediationPlan = remediationPlan == null ? "" : remediationPlan.strip();
        resolution = resolution == null ? "" : resolution.strip();
        authorityDecisionReference = authorityDecisionReference == null || authorityDecisionReference.isBlank()
                ? null : authorityDecisionReference.strip();
        Objects.requireNonNull(raisedAt); Objects.requireNonNull(updatedAt);
        if (updatedAt.isBefore(raisedAt) || revision < 1) throw new IllegalArgumentException("invalid finding chronology/revision");
        if ((status == FindingStatus.REMEDIATION_ASSIGNED || status == FindingStatus.REMEDIATION_IN_PROGRESS)
                && (remediationOwnerPartyId == null || remediationPlan.isBlank()))
            throw new IllegalArgumentException("assigned remediation requires owner and plan");
        if (status == FindingStatus.RESOLVED && resolution.isBlank())
            throw new IllegalArgumentException("resolved finding requires resolution");
        if (status == FindingStatus.RISK_ACCEPTED && authorityDecisionReference == null)
            throw new IllegalArgumentException("risk acceptance requires an authority decision reference");
    }
    public static DueDiligenceFinding raise(UUID id, String code, String description, FindingSeverity severity,
            UUID actorPartyId, Instant at) {
        return new DueDiligenceFinding(id, code, description, severity, actorPartyId, FindingStatus.OPEN,
                null, "", "", null, at, at, 1);
    }
    public DueDiligenceFinding assign(UUID owner, String plan, Instant at) {
        requireOpen(); chronology(at);
        return new DueDiligenceFinding(id, code, description, severity, raisedByPartyId,
                FindingStatus.REMEDIATION_ASSIGNED, Objects.requireNonNull(owner), required(plan, "plan"),
                "", null, raisedAt, at, Math.addExact(revision, 1));
    }
    public DueDiligenceFinding startRemediation(Instant at) {
        if (status != FindingStatus.REMEDIATION_ASSIGNED) throw new IllegalStateException("remediation must be assigned first");
        chronology(at);
        return new DueDiligenceFinding(id, code, description, severity, raisedByPartyId,
                FindingStatus.REMEDIATION_IN_PROGRESS, remediationOwnerPartyId, remediationPlan,
                "", null, raisedAt, at, Math.addExact(revision, 1));
    }
    public DueDiligenceFinding resolve(UUID actor, String outcome, Instant at) {
        if (status != FindingStatus.REMEDIATION_IN_PROGRESS && status != FindingStatus.REMEDIATION_ASSIGNED)
            throw new IllegalStateException("finding must have assigned remediation before resolution");
        if (!remediationOwnerPartyId.equals(Objects.requireNonNull(actor)))
            throw new IllegalArgumentException("only the remediation owner may submit resolution");
        chronology(at);
        return new DueDiligenceFinding(id, code, description, severity, raisedByPartyId,
                FindingStatus.RESOLVED, remediationOwnerPartyId, remediationPlan, required(outcome, "resolution"),
                null, raisedAt, at, Math.addExact(revision, 1));
    }
    public DueDiligenceFinding acceptRisk(String decisionReference, Instant at) {
        requireOpen(); chronology(at);
        return new DueDiligenceFinding(id, code, description, severity, raisedByPartyId,
                FindingStatus.RISK_ACCEPTED, null, "", "", required(decisionReference, "decisionReference"),
                raisedAt, at, Math.addExact(revision, 1));
    }
    private void requireOpen() { if (status != FindingStatus.OPEN) throw new IllegalStateException("finding is not open"); }
    private void chronology(Instant at) { Objects.requireNonNull(at); if (at.isBefore(updatedAt)) throw new IllegalArgumentException("timestamp moved backwards"); }
    private static String required(String v, String n) { if(v==null||v.isBlank())throw new IllegalArgumentException(n+" is required");return v.strip(); }
}
