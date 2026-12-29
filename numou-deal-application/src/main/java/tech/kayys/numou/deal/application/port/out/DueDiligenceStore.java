package tech.kayys.numou.deal.application.port.out;
import tech.kayys.numou.deal.domain.*;
import java.util.Optional;
import java.util.UUID;
public interface DueDiligenceStore {
    Optional<DueDiligenceCase> findById(UUID tenantId, DueDiligenceCaseId caseId);
    void save(DueDiligenceCase diligenceCase);
}
