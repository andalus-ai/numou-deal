# Numou Deal Roadmap

## M0 — Ownership and source audit
- [x] Define Deal ownership and non-ownership.
- [ ] Inventory CRM, Marketplace, Procurement, Contract and Partnership deal-like models.
- [ ] Verify canonical Identity, Document, Governance, Workflow, Event and History contracts.
- [ ] Confirm Maven publication and CI conventions before sibling dependencies.

## M1 — Deal domain foundation
- [x] Typed DealId, DealType and DealStatus.
- [x] Deal aggregate with tenant and initiator scope.
- [x] Contextual multi-party participants and invitation responses.
- [x] Guarded lifecycle transitions with actor/time provenance and optimistic revision.
- [x] Domain unit tests.
- [ ] Proposal revisions and term negotiation model.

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