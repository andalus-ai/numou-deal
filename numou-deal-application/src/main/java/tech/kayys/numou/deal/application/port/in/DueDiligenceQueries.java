package tech.kayys.numou.deal.application.port.in;
import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.domain.*;
public interface DueDiligenceQueries {
    DueDiligenceCase get(CommandContext context, DealId dealId, DueDiligenceCaseId caseId);
}
