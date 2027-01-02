# Hexagonal Architecture

## Maven module boundaries

The repository is a Maven reactor with explicit capability layers:

- `numou-deal-domain`: framework-neutral aggregates, entities, value objects and domain invariants.
- `numou-deal-application`: inbound use-case ports, outbound ports, command context and application services. Depends on Domain only.
- `numou-deal-persistence-jdbc`: outbound JDBC adapters and database migrations. Depends inward on Application; never referenced by Domain or Application.
- A future REST/runtime adapter is introduced only when its transport and composition requirements are concrete. It must depend on Application and must not bypass inbound ports.

## Dependency rule

Dependencies point inward only:

- Domain has no dependency on Application, adapters, Quarkus, CDI, persistence, HTTP, brokers or vendor SDKs.
- Application depends on Domain and application-owned contracts only.
- Inbound adapters translate transport input into trusted command context and invoke inbound ports. They do not call aggregates as an alternate write path.
- Outbound adapters implement Application outbound ports.
- Composition/bootstrap wires implementations. Domain and Application never discover adapters or instantiate infrastructure.

## Package layout

```
numou-deal-domain/
  src/main/java/tech/kayys/numou/deal/domain/
numou-deal-application/
  src/main/java/tech/kayys/numou/deal/application/
    port/in/       # driving use-case interfaces
    port/out/      # driven infrastructure contracts
    service/       # use-case implementations
numou-deal-persistence-jdbc/
  src/main/java/tech/kayys/numou/deal/persistence/jdbc/
  src/main/resources/db/migration/
```

## Inbound ports

- `DealCommands` and `DealQueries` define Deal operations.
- `NegotiationCommands` and `NegotiationQueries` define proposal and negotiation-round operations.
- `DueDiligenceUseCases` defines due-diligence commands and queries.

Callers depend on these interfaces, not concrete application service classes. Transport DTOs must not leak into Domain.

## Outbound ports

- `DealStore`, `ProposalStore`, `NegotiationRoundStore`, `DueDiligenceStore` for tenant-scoped persistence.
- `AccessPolicy` for fail-closed authorization.
- `TransactionBoundary` for local atomic work.
- Typed command deduplication ports for idempotency.
- Resource-specific outbox ports for versioned event envelopes.

Adapters must enforce tenant scope in every query and write, uniqueness constraints for idempotency, optimistic concurrency, and atomic persistence of aggregate + receipt + outbox row. Event publication is asynchronous and at-least-once; consumers deduplicate by event ID.

## Compatibility

Earlier application-root interfaces are deprecated aliases extending canonical `application.port.out` contracts. They exist temporarily for source compatibility. New code must depend on `application.port.in` and `application.port.out` types only. Remove aliases after downstream usage is audited.

## Verification

The Maven reactor is the build boundary. Domain and Application tests run independently of infrastructure. Architecture tests must enforce Domain independence and prohibit Application-to-adapter dependencies. Adapter integration tests must exercise the actual database boundary; in-memory tests do not prove JDBC behavior.


## Proposal persistence guarantees

`ProposalStore` is implemented by the JDBC persistence module. Proposal heads use optimistic revision checks; proposal revisions, recipient sets, typed terms, responses and the accepted-terms snapshot are append-only database records. Counteroffers append a new revision linked to the immediately superseded revision, while responses remain attached to the exact revision they answer. The accepted snapshot references the exact accepted revision and all required recipients. Every proposal table has forced row-level tenant security, and database triggers reject updates or deletes to historical proposal records. Proposal queries execute inside the application transaction boundary so tenant session scope and the JDBC connection are shared with the Deal lookup.


## Negotiation-round persistence guarantees

`NegotiationRoundStore` is implemented by the JDBC persistence module. Round heads use optimistic revision checks and are tenant-scoped. Proposal references are append-only and constrained to existing tenant-owned proposals. Issue state is stored as a current projection, while each raised/resolved/withdrawn transition is recorded in an append-only issue-history table. Issue identity fields cannot be rewritten, and terminal transitions require provenance. Withdrawal now records its actor and timestamp in the domain model so that the audit record is complete. All round, proposal-reference, issue and issue-history tables enforce forced row-level tenant security. The adapter participates in the same JDBC transaction as Deal, Proposal, command idempotency and the negotiation outbox.

## Transactional outbox delivery

The application-owned `OutboxRelayStore` port exposes tenant-scoped claim, acknowledge, retry and dead-letter operations. The JDBC adapter claims ordered batches with PostgreSQL `FOR UPDATE SKIP LOCKED`, assigns a worker owner, a unique per-claim lease token and an expiry, and increments the attempt count atomically. Acknowledge/retry/dead-letter transitions require the current lease token and an unexpired lease; stale executions cannot complete a reclaimed delivery, even when the same worker process reclaims it. Retry scheduling is explicit through `available_at`; dead-lettered and published records are terminal. Relay work must run inside `TransactionBoundary` and set tenant scope for every operation. A worker must process one tenant scope at a time and use stable event IDs for downstream idempotency. The publisher call itself must happen outside the database transaction; claim, publish, and acknowledge are separate steps to avoid holding row locks during network I/O. Delivery is at-least-once: a process crash after publish but before acknowledge can cause redelivery.

The application-level OutboxRelayService coordinates the relay through OutboxRelayStore and OutboxEventPublisher. It claims a bounded batch in a short transaction, publishes each event with no database transaction held, and then acknowledges in a new transaction. Publisher failures are retried using capped exponential backoff until the configured maximum attempt count, after which the record is dead-lettered. A rejected acknowledgement/retry/dead-letter transition is reported as a lost lease, not as successful delivery. The service is tenant-scoped per invocation and returns counters for claimed, published, retried, dead-lettered and lease-lost deliveries. The publisher is deliberately transport-neutral; a broker-specific adapter and runtime scheduler belong in a future composition/adapter module.


## Published outbox event envelope

Every outbox delivery exposes the stable envelope separately from its event body: event ID, event type, schema version, tenant ID, authenticated actor ID, represented actor Party ID, correlation ID, optional causation ID, Deal/resource identity and revision, and occurrence time. actorId and actorPartyId are separate fields and must never be collapsed or mapped to a generic participant identifier. The JDBC relay reads these values from their authoritative columns and returns them explicitly on OutboxDelivery; it does not ask consumers to recover tracing or authorization context from arbitrary JSON.

The JSONB payload repeats the same envelope metadata alongside the resource-specific identity/revision fields. This makes a persisted event independently inspectable and allows transport serializers to preserve the exact versioned envelope. Schema evolution is additive: consumers dispatch by eventType plus schemaVersion, and must not infer a newer body shape from a newer producer deployment. The event body remains limited to data explicitly supplied by the owning application event; transport metadata is not a substitute for a typed business-event body.


## Typed business event payloads

Deal lifecycle, proposal, negotiation-round, and due-diligence application events carry schema-version-2 typed aggregate projections. The projections are explicit allow-lists: they include current state and bounded counts, not free-text negotiation content, evidence locations, or finding descriptions. The JDBC adapters serialize the typed data under the JSONB data member; due diligence uses its own adapter implementing the same outbox contract. Historical schema-version-1 metadata-only rows remain immutable and consumers must tolerate their missing data member. See [Deal Business Event Contracts](../events/DEAL-EVENT-CONTRACTS.md) for exact fields and event type mappings.
