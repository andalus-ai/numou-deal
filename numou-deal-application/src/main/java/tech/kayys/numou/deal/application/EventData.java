package tech.kayys.numou.deal.application;

/** Marker for immutable, allow-listed business snapshots carried by outbox events. */
public sealed interface EventData permits DealEventData, NegotiationEventData, DueDiligenceEventData {
}
