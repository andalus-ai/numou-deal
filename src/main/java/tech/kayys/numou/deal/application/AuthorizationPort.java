package tech.kayys.numou.deal.application;

import tech.kayys.numou.deal.domain.DealId;
import java.util.UUID;

@FunctionalInterface
public interface AuthorizationPort {
    /** Implementations must fail closed and evaluate the trusted tenant/actor supplied by the boundary. */
    void requireAllowed(CommandContext context, DealAction action, DealId dealId, UUID targetPartyId);
}