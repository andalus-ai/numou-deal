package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.*;
import java.util.Optional;
public interface CommandDeduplication {
    Optional<IdempotencyReceipt> find(CommandContext context);
    void record(CommandContext context, IdempotencyReceipt receipt);
}
