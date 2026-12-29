# Application Boundary

## Trust boundary

An adapter creates `CommandContext` only after authenticating the caller. Tenant and authenticated actor identifiers must come from trusted authentication/session context, not command-body fields. The canonical party represented by that actor is a separate trusted context value; never assume actor/principal ID equals Party ID. Correlation, causation and idempotency metadata are transport metadata validated by the adapter. The context is immutable and requires a tenant, authenticated actor, represented Party, timestamp and idempotency key.

## Ports

- `AuthorizationPort`: fail-closed decision for an action and optional deal/party target.
- `DealRepository`: every lookup requires the tenant identifier; adapters must enforce tenant scope in the query and storage constraints.
- `UnitOfWork`: one local transaction boundary for aggregate writes, idempotency receipt and outbox append.
- `IdempotencyStore`: uniqueness is tenant + actor + idempotency key; a key reused with a different command fingerprint is rejected.
- `OutboxPort`: append a versioned Deal event envelope carrying event, tenant, authenticated actor, represented Party, correlation, causation, Deal aggregate and Deal revision metadata.
- `ProposalRepository` and `NegotiationRoundRepository`: tenant-scoped lookup and persistence for proposal and round aggregates. Implementations must bind tenant predicates to every query and write.
- `NegotiationIdempotencyStore`: a negotiation-specific typed receipt (`PROPOSAL` or `ROUND`) so the Deal-only receipt cannot be misused for another aggregate. Uniqueness remains tenant + authenticated actor + idempotency key.
- `NegotiationOutboxPort`: append a versioned negotiation envelope. Its `resourceRevision` is the proposal or round revision and is intentionally not the Deal aggregate revision.

## Command flow

1. Authenticate the request and construct trusted `CommandContext`.
2. Authorize the requested action. Authorization must fail closed.
3. Enter the unit of work and check the idempotency receipt.
4. For a new command, load by both tenant and deal ID, apply the domain operation, save the aggregate, append the outbox event and record the receipt.
5. Commit all local writes atomically. A unique idempotency constraint resolves concurrent duplicate requests; a losing transaction reloads the committed receipt and returns its result.
6. Publish outbox events asynchronously with at-least-once delivery and consumer-side deduplication. Do not claim distributed ACID semantics.

Create follows the same receipt/outbox sequence but creates the aggregate inside the unit of work. Read authorizes and performs a tenant-scoped lookup without creating a command receipt.

Proposal and round commands follow the same local command sequence. Proposal commands authorize the action, load the Deal in the trusted tenant, and enforce the Party identity from `actorPartyId`; `actorId` remains the authenticated principal for authorization, idempotency ownership and audit. Negotiation events identify both Deal and the changed proposal/round resource, including the latter's own revision. Counteroffers remain append-only domain revisions. Round issue resolution and close operations use the round's optimistic revision.

## Adapter obligations and limitations

The repository contains ports and orchestration services, not a database or security implementation. Production adapters must prove:
- tenant predicate enforcement on every read, update and delete, including database-level constraints where applicable;
- transactional atomicity of aggregate, idempotency receipt and outbox record;
- unique idempotency-key enforcement and safe concurrent retry behavior;
- authenticated actor provenance and authorization policy evaluation;
- event schema compatibility, retention, redelivery, monitoring and dead-letter/manual recovery.

The test fakes are intentionally in-memory and do not prove any of these production guarantees.
\n\n## Hexagonal package placement\n\nThe canonical driving contracts are in `application.port.in`; persistence, access policy, transaction, deduplication and outbox contracts are in `application.port.out`. Deal and negotiation use-case implementations now consume these outbound interfaces. Due diligence follows the same boundary and exposes `DueDiligenceUseCases`. See [Hexagonal Architecture](HEXAGONAL-ARCHITECTURE.md) for dependency rules and compatibility migration policy.\n