package tech.kayys.numou.deal.domain;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
public record DealParticipant(UUID partyId, Set<ParticipantRole> roles, ParticipantStatus status,
                              Instant invitedAt, Instant respondedAt) {
    public DealParticipant {
        Objects.requireNonNull(partyId, "partyId");
        roles = Set.copyOf(Objects.requireNonNull(roles, "roles"));
        if (roles.isEmpty()) throw new IllegalArgumentException("At least one role is required");
        Objects.requireNonNull(status, "status"); Objects.requireNonNull(invitedAt, "invitedAt");
        if ((status == ParticipantStatus.ACCEPTED || status == ParticipantStatus.DECLINED) && respondedAt == null)
            throw new IllegalArgumentException("Response time is required");
    }
    public DealParticipant respond(boolean accepted, Instant at) {
        if (status != ParticipantStatus.INVITED) throw new IllegalStateException("Only invited participants may respond");
        return new DealParticipant(partyId, roles, accepted ? ParticipantStatus.ACCEPTED : ParticipantStatus.DECLINED,
                invitedAt, Objects.requireNonNull(at, "at"));
    }
    public DealParticipant withStatus(ParticipantStatus next) {
        return new DealParticipant(partyId, roles, next, invitedAt, respondedAt);
    }
}