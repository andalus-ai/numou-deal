package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.application.DealAction;
import tech.kayys.numou.deal.domain.DealId;
import java.util.UUID;

/** Outbound authorization policy. Implementations must fail closed. */
@FunctionalInterface
public interface AccessPolicy {
    void requireAllowed(CommandContext context, DealAction action, DealId dealId, UUID targetPartyId);
}
