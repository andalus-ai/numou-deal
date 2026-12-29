# Hexagonal Architecture

## Dependency rule

Dependencies point inward only:

- Domain owns business invariants and has no dependency on application, adapters, Quarkus, CDI, persistence, HTTP, brokers or vendor SDKs.
- Application owns use cases, inbound ports, outbound port contracts and orchestration. It may depend on Domain and application-owned contracts only.
- Inbound adapters (REST, messaging, CLI, scheduled jobs) translate transport input into trusted command context and invoke inbound ports. They do not call domain aggregates as an alternate write path.
- Outbound adapters implement application outbound ports for persistence, authorization, transactions, event outbox, document access and external integrations.
- Composition/bootstrap wires implementations. Domain and application never discover adapters or instantiate infrastructure.

## Package layout

```
tech.kayys.numou.deal
├── domain/                         # aggregates, entities, value objects, policies
├── application/
│   ├── port/in/                    # driving use-case interfaces
│   ├── port/out/                   # driven infrastructure contracts
│   ├── service/                    # use-case implementations
│   └── ...                         # trusted command context and shared application types
└── adapter/
    ├── in/                         # future REST, messaging, scheduled adapters
    └── out/                        # future persistence, security, outbox, document adapters
```

The current framework-neutral application services implement inbound ports and depend on outbound port interfaces. No runtime adapter is assumed to exist until implemented and tested.

## Inbound ports

- `DealCommands` and `DealQueries` define Deal operations.
- `NegotiationCommands` and `NegotiationQueries` define proposal and negotiation-round operations.
- `DueDiligenceUseCases` defines due-diligence commands.

Callers depend on these interfaces, not concrete application service classes. Transport DTOs must not leak into the domain.

## Outbound ports

- `DealStore`, `ProposalStore`, `NegotiationRoundStore`, `DueDiligenceStore` for tenant-scoped persistence.
- `AccessPolicy` for fail-closed authorization.
- `TransactionBoundary` for local atomic work.
- Typed command deduplication ports for idempotency.
- Resource-specific outbox ports for versioned event envelopes.

Adapters must enforce tenant scope in every query and write, uniqueness constraints for idempotency, optimistic concurrency, and atomic persistence of aggregate + receipt + outbox row. Event publication is asynchronous and at-least-once; consumers deduplicate by event ID.

## Compatibility

Earlier application-root interfaces are deprecated aliases extending the canonical `application.port.out` contracts. They exist temporarily so existing adapter/test implementations can migrate without a flag day. New code must depend on `application.port.in` and `application.port.out` types only. Remove aliases after downstream usage is audited.

## Architecture verification

- Domain must not import `application` or `adapter`.
- Application must not import `adapter`.
- Inbound adapters depend on inbound ports.
- Outbound adapters implement outbound ports.
- Composition is the only layer allowed to know both adapter implementations and application services.
- Add architecture tests when adapter modules/build conventions are introduced; do not pretend package naming alone proves runtime isolation.
