# Numou Deal Contributor Guidelines

The Numou Core AGENTS.md, capability catalog, Domain Capability Matrix and Capability Packaging and Composition Contract also apply.

## Before changing code
1. Read this file, README and relevant architecture documents.
2. Inspect Numou Core and sibling public contracts before adding concepts or dependencies.
3. Confirm the invariant belongs to Deal; do not duplicate Identity, Opportunity, Social, Document, Workflow, Governance, Contract, Partnership, Venture, Syirkah, Finance or BOS.
4. Verify Maven parent/BOM versions and published artifacts. Do not invent coordinates or assume a root reactor.
5. Inspect sibling repository Maven skeletons and module boundaries before creating or moving modules.
6. Make coherent, testable increments with explicit acceptance criteria.

## Architecture
- Follow the [Hexagonal Architecture](docs/architecture/HEXAGONAL-ARCHITECTURE.md) dependency rule and the repository Maven reactor.
- Keep separate `numou-deal-domain`, `numou-deal-application` and infrastructure adapter artifacts.
- Domain depends on nothing outside Domain; Application depends only on Domain and application-owned ports/contracts.
- Callers depend on inbound ports under `application.port.in`; application services implement them and depend on outbound ports under `application.port.out`.
- Infrastructure belongs in adapter modules and depends inward on Application/Domain. Never import infrastructure into Domain or Application.
- Add a REST/runtime module only with a concrete adapter/composition implementation, not as empty speculative scaffolding.

## Boundaries
- Deal owns deal formation and negotiation progression, not opportunity publication or contract execution.
- Reference canonical people, organizations and external records by stable identifiers.
- Participant roles are contextual and do not establish legal, employment, investment or partnership status.
- Support multi-party deals and multiple downstream records.
- Keep Sharia, industry, jurisdictional and regulatory policies optional and versioned.
- Domain code remains independent of Quarkus, CDI, HTTP, persistence, brokers and vendor SDKs.

## Engineering
- Enforce tenant isolation and trusted actor context at application boundaries.
- Use typed identifiers, explicit transitions, optimistic concurrency and immutable proposal/decision history.
- Version contracts/events and carry tenant, actor, correlation, causation and event identity where applicable.
- Use outbox/inbox when durable side-effect delivery is required.
- Define retries, compensation, reconciliation and manual resolution; do not claim distributed ACID transactions.
- Do not imply investment suitability, solvency, regulatory approval or Sharia certification.

## Testing
Test lifecycle invariants, multi-party participation, tenant boundaries, authorization, idempotency, concurrency, proposal revision and event/outbox behavior as layers are introduced. Run the full root Maven reactor and adapter integration tests when available. Report exact commands and results; never claim unverified checks passed.


## Business event contract policy

Read [Deal Business Event Contracts](docs/events/DEAL-EVENT-CONTRACTS.md) before changing event types, envelope metadata, payload projections, or outbox serialization. New application events use schema version 2 typed projections. Keep payloads allow-listed and avoid free-text proposal terms, evidence locations, and finding descriptions. Keep Deal, negotiation, and due-diligence JDBC outbox adapters aligned with the same envelope contract. Add compatibility and JSONB integration tests for every schema change.
