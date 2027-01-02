package tech.kayys.numou.deal.application;

/** Marker for the supported, resource-specific negotiation event projections. */
public sealed interface NegotiationEventData extends EventData
        permits ProposalEventData, NegotiationRoundEventData {
}
