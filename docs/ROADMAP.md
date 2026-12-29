# Numou Deal Roadmap

## M0 — Ownership and source audit
- [x] Define Deal ownership and non-ownership.
- [x] Inspect CRM Opportunity, Marketplace checkout, Partnership CollaborationArrangement and Supply Chain Purchasing ownership; record the boundary map in [Source Ownership Audit](architecture/SOURCE-OWNERSHIP-AUDIT.md).
- [ ] Verify canonical Identity/Party, Document, Governance, Workflow, Event and History contracts.
- [ ] Confirm Maven publication and CI conventions before sibling dependencies.
- [ ] Resolve and verify the upstream Partnership application compile/authorization defect.
- [ ] Complete remaining procurement-like model inventory and record build/CI evidence.

## M1 — Deal domain foundation
- [x] Typed DealId, DealType and DealStatus.
- [x] Deal aggregate with tenant and initiator scope.
- [x] Contextual multi-party participants and invitation responses.
- [x] Guarded lifecycle transitions with actor/time provenance and optimistic revision.
- [x] Domain unit tests.
- [x] Immutable proposal revisions, counteroffers and schema-governed term snapshots.
- [x] Negotiation rounds, issue resolution and accepted-term snapshots.
- [ ] M3 application use cases, authorization, idempotency, tenant-scoped persistence and outbox.

## M2 — Application boundary
- [x] Trusted command context and fail-closed authorization port.
- [x] Tenant-scoped repository and unit-of-work ports.
- [x] Idempotency receipt and transactional outbox ports (adapter atomicity remains to be proven).
- [x] Create, invite, respond, transition and retrieve use cases.

## M3 — Proposals and negotiation
- [ ] Immutable proposal revisions, counteroffers and term negotiation.
- [ ] Negotiation rounds, issue resolution and accepted-term snapshot.

## M4 — Due diligence and evidence
- [ ] Case/checklist lifecycle, evidence references and access classification.
- [ ] Findings, risk records and remediation tracking.

## M5 — Governance and formation
- [ ] Approval requirements, consent, delegated authority and decision evidence.
- [ ] Contract, Partnership, Venture and optional Syirkah integration.
- [ ] BOS provisioning request and acknowledged handoff.

## M6 — Production adapters
- [ ] Tenant-scoped persistence and migrations.
- [ ] Transactional outbox/inbox and versioned event contracts.
- [ ] API/runtime adapters, authentication and authorization.
- [ ] Observability, recovery and security tests.