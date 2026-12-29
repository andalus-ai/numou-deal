package tech.kayys.numou.deal.application.port.in;
import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.domain.*;
import java.util.*;
public interface DueDiligenceUseCases {
    DueDiligenceCase open(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            List<DueDiligenceChecklistItem> checklist);
    DueDiligenceCase addEvidence(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            EvidenceReference evidence, long expectedRevision);
    DueDiligenceCase satisfyChecklistItem(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            String code, Set<UUID> evidenceIds, long expectedRevision);
    DueDiligenceCase markChecklistNotApplicable(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            String code, String reason, long expectedRevision);
    DueDiligenceCase raiseFinding(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            UUID findingId, String code, String description, FindingSeverity severity, long expectedRevision);
    DueDiligenceCase assignRemediation(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            UUID findingId, UUID ownerPartyId, String plan, long expectedCaseRevision);
    DueDiligenceCase startRemediation(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            UUID findingId, long expectedCaseRevision);
    DueDiligenceCase resolveFinding(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            UUID findingId, String outcome, long expectedCaseRevision);
    DueDiligenceCase acceptRisk(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            UUID findingId, String authorityDecisionReference, long expectedCaseRevision);
    DueDiligenceCase complete(CommandContext context, DealId dealId, DueDiligenceCaseId caseId, long expectedRevision);
    DueDiligenceCase cancel(CommandContext context, DealId dealId, DueDiligenceCaseId caseId,
            String reason, long expectedRevision);
}
