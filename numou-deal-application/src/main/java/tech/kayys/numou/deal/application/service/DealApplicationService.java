package tech.kayys.numou.deal.application.service;

import tech.kayys.numou.deal.application.*;

import tech.kayys.numou.deal.domain.*;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Framework-neutral command/query boundary. Adapters must construct CommandContext
 * from authenticated identity and trusted request metadata, never request-body actor/tenant fields.
 */
public class DealApplicationService implements tech.kayys.numou.deal.application.port.in.DealCommands, tech.kayys.numou.deal.application.port.in.DealQueries {
    private final tech.kayys.numou.deal.application.port.out.DealStore repository;
    private final tech.kayys.numou.deal.application.port.out.AccessPolicy authorization;
    private final tech.kayys.numou.deal.application.port.out.TransactionBoundary unitOfWork;
    private final tech.kayys.numou.deal.application.port.out.CommandDeduplication idempotency;
    private final tech.kayys.numou.deal.application.port.out.EventOutbox outbox;

    public DealApplicationService(tech.kayys.numou.deal.application.port.out.DealStore repository,
                                  tech.kayys.numou.deal.application.port.out.AccessPolicy authorization,
                                  tech.kayys.numou.deal.application.port.out.TransactionBoundary unitOfWork,
                                  tech.kayys.numou.deal.application.port.out.CommandDeduplication idempotency,
                                  tech.kayys.numou.deal.application.port.out.EventOutbox outbox) {
        this.repository = Objects.requireNonNull(repository);
        this.authorization = Objects.requireNonNull(authorization);
        this.unitOfWork = Objects.requireNonNull(unitOfWork);
        this.idempotency = Objects.requireNonNull(idempotency);
        this.outbox = Objects.requireNonNull(outbox);
    }

    public Deal create(CommandContext context, DealType type, String title, String description) {
        authorization.requireAllowed(context, DealAction.CREATE, null, null);
        String fingerprint = fingerprint("CREATE", String.valueOf(type), normalize(title), normalize(description));
        return unitOfWork.execute(() -> {
            Optional<Deal> replay = replay(context, fingerprint);
            if (replay.isPresent()) return replay.get();
            Deal deal = Deal.draft(DealId.newId(), context.tenantId(), context.actorPartyId(),
                    type, title, description, context.occurredAt());
            repository.save(deal);
            emit(context, deal, "deal.created");
            idempotency.record(context, new IdempotencyReceipt(fingerprint, deal.id()));
            return deal;
        });
    }

    public Deal invite(CommandContext context, DealId dealId, UUID partyId,
                       Set<ParticipantRole> roles, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.INVITE_PARTICIPANT, dealId, partyId);
        String fingerprint = fingerprint("INVITE", dealId.value().toString(), partyId.toString(), roles.stream().sorted().map(Enum::name).toList().toString(), Long.toString(expectedRevision));
        return mutate(context, dealId, fingerprint, "deal.participant-invited", deal -> {
            deal.invite(partyId, roles, context.occurredAt(), expectedRevision);
            return deal;
        });
    }

    public Deal respond(CommandContext context, DealId dealId, boolean accepted, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.RESPOND_TO_INVITATION, dealId, context.actorPartyId());
        String fingerprint = fingerprint("RESPOND", dealId.value().toString(), context.actorPartyId().toString(), Boolean.toString(accepted), Long.toString(expectedRevision));
        return mutate(context, dealId, fingerprint, "deal.participant-response-recorded", deal -> {
            deal.respondToInvitation(context.actorPartyId(), accepted, context.occurredAt(), expectedRevision);
            return deal;
        });
    }

    public Deal transition(CommandContext context, DealId dealId, DealStatus next,
                           String reason, long expectedRevision) {
        authorization.requireAllowed(context, DealAction.TRANSITION, dealId, null);
        String fingerprint = fingerprint("TRANSITION", dealId.value().toString(), String.valueOf(next), normalize(reason), Long.toString(expectedRevision));
        return mutate(context, dealId, fingerprint, "deal.lifecycle-transitioned", deal -> {
            deal.transitionTo(next, context.actorId(), context.occurredAt(), reason, expectedRevision);
            return deal;
        });
    }

    public Deal get(CommandContext context, DealId dealId) {
        authorization.requireAllowed(context, DealAction.READ, dealId, null);
        return unitOfWork.execute(() -> repository.findById(context.tenantId(), dealId)
                .orElseThrow(() -> new DealNotFoundException(dealId)));
    }

    private Deal mutate(CommandContext context, DealId dealId, String fingerprint,
                        String eventType, java.util.function.UnaryOperator<Deal> command) {
        return unitOfWork.execute(() -> {
            Optional<Deal> replay = replay(context, fingerprint);
            if (replay.isPresent()) return replay.get();
            Deal deal = repository.findById(context.tenantId(), dealId)
                    .orElseThrow(() -> new DealNotFoundException(dealId));
            command.apply(deal);
            repository.save(deal);
            emit(context, deal, eventType);
            idempotency.record(context, new IdempotencyReceipt(fingerprint, deal.id()));
            return deal;
        });
    }

    private Optional<Deal> replay(CommandContext context, String fingerprint) {
        return idempotency.find(context).map(receipt -> {
            if (!receipt.fingerprint().equals(fingerprint)) throw new IdempotencyConflictException(context.idempotencyKey());
            return repository.findById(context.tenantId(), receipt.dealId())
                    .orElseThrow(() -> new IllegalStateException("Idempotency receipt references a missing deal"));
        });
    }

    private void emit(CommandContext context, Deal deal, String eventType) {
        outbox.append(new DealEventEnvelope(UUID.randomUUID(), eventType, 1, context.tenantId(),
                context.actorId(), context.actorPartyId(), context.correlationId(), context.causationId(), deal.id(),
                deal.revision(), context.occurredAt(), DealEventData.from(deal)));
    }

    private static String fingerprint(String... fields) {
        StringBuilder value = new StringBuilder();
        for (String field : fields) {
            String normalized = field == null ? "" : field;
            value.append(normalized.length()).append(':').append(normalized);
        }
        return value.toString();
    }

    private static String normalize(String value) { return value == null ? "" : value.strip(); }
}