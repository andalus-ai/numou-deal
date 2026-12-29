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

## M2 — Application boundary
- [x] Trusted command context and fail-closed authorization port.
- [x] Tenant-scoped repository and unit-of-work ports.
- [x] Idempotency receipt and transactional outbox ports (adapter atomicity remains to be proven).
- [x] Create, invite, respond, transition and retrieve use cases.

## M3 — Proposals and negotiation
- [x] Immutable proposal revisions, counteroffers and schema-governed term snapshots.
- [x] Negotiation rounds, issue resolution and accepted-term snapshots.
- [x] Proposal/round application use cases, authorization actions, typed idempotency receipts, tenant-scoped repository ports and negotiation outbox port.
- [x] Versioned negotiation event envelope with resource revision distinct from Deal revision.
- [ ] Schema publication/compatibility contract and externally published negotiation event contracts.
- [ ] Production persistence, authorization and transactional outbox adapters (tracked in M6).

## M4 — Due diligence and evidence
- [x] Tenant/deal-scoped due-diligence case lifecycle and checklist definitions/status.
- [x] Metadata-only evidence references with classification (binary/document storage remains canonical Document ownership).
- [x] Findings, severity, remediation assignment/progress/resolution and authority-referenced risk acceptance.
- [x] Completion guard requiring mandatory checklist completion and all findings resolved or formally risk-accepted.
- [x] Inbound use-case port, outbound persistence/access/transaction/deduplication/outbox ports and application service.
- [ ] Production adapters, external Document access enforcement and integration with Governance authority decisions.

## Architecture hardening
- [x] Define canonical inbound/outbound port packages and dependency direction.
- [x] Wire Deal, Negotiation and Due Diligence application services through outbound port interfaces.
- [x] Document compatibility aliases and migration policy.
- [ ] Move legacy application-root services into `application.service` and remove compatibility aliases after downstream migration.
- [ ] Add architecture tests and adapter modules when build composition conventions are confirmed.

## M5 — Governance and formation
- [ ] Approval requirements, consent, delegated authority and decision evidence.
- [ ] Contract, Partnership, Venture and optional Syirkah integration.
- [ ] BOS provisioning request and acknowledged handoff.

## M6 — Production adapters
- [ ] Tenant-scoped persistence and migrations.
- [ ] Transactional outbox/inbox and versioned event contracts.
- [ ] API/runtime adapters, authentication and authorization.
- [ ] Observability, recovery and security tests.
