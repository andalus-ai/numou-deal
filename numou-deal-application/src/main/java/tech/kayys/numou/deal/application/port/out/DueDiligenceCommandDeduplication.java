package tech.kayys.numou.deal.application.port.out;
import tech.kayys.numou.deal.application.CommandContext;
import java.util.Optional;
import java.util.UUID;
public interface DueDiligenceCommandDeduplication {
    Optional<DueDiligenceCommandReceipt> find(CommandContext context);
    void record(CommandContext context, DueDiligenceCommandReceipt receipt);
    record DueDiligenceCommandReceipt(String fingerprint, UUID caseId, UUID dealId) {}
}
