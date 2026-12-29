package tech.kayys.numou.deal.application.port.in;

import tech.kayys.numou.deal.application.CommandContext;
import tech.kayys.numou.deal.domain.*;
import java.util.Set;
import java.util.UUID;

/** Inbound driving port for Deal commands. */
public interface DealCommands {
    Deal create(CommandContext context, DealType type, String title, String description);
    Deal invite(CommandContext context, DealId dealId, UUID partyId, Set<ParticipantRole> roles, long expectedRevision);
    Deal respond(CommandContext context, DealId dealId, boolean accepted, long expectedRevision);
    Deal transition(CommandContext context, DealId dealId, DealStatus next, String reason, long expectedRevision);
}
