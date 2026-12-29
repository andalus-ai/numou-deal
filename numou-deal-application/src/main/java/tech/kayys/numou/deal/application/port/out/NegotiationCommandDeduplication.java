package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.*;
import java.util.Optional;
public interface NegotiationCommandDeduplication {
    Optional<NegotiationCommandReceipt> find(CommandContext context);
    void record(CommandContext context, NegotiationCommandReceipt receipt);
}
