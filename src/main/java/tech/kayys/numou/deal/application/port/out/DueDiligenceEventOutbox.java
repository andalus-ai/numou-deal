package tech.kayys.numou.deal.application.port.out;
@FunctionalInterface
public interface DueDiligenceEventOutbox { void append(DueDiligenceEventEnvelope event); }
