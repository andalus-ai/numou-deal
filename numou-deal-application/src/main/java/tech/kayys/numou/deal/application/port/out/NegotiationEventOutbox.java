package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.NegotiationEventEnvelope;
@FunctionalInterface
public interface NegotiationEventOutbox { void append(NegotiationEventEnvelope event); }
