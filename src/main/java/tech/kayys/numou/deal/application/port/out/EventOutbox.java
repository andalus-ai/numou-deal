package tech.kayys.numou.deal.application.port.out;

import tech.kayys.numou.deal.application.*;
@FunctionalInterface
public interface EventOutbox { void append(DealEventEnvelope event); }
