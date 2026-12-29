# Source Ownership Audit

- **Baseline:** Numou capability repositories' current `main` branches inspected 2026-12-29.
- **Purpose:** Prevent Deal from duplicating CRM, Marketplace, Partnership, Purchasing, Contract, Identity, Document, Governance, Workflow, Event or History ownership.
- **Evidence level:** Source/document inspection only. No sibling Maven reactor or runtime tests were executed.

## Executive decision

Numou Deal should own the **deal-room process**: a bounded, multi-party process that connects an opportunity or other originating context to a negotiated and explicitly accepted formation intent. It owns deal participants in their deal-specific roles, invitations, proposals/counteroffers, negotiation rounds and issues, due-diligence coordination, deal decisions, accepted-term snapshots, and downstream formation/handoff references.

A CRM Opportunity is not a Numou Deal. A Marketplace listing/cart/checkout is not a Numou Deal. A Partnership and its CollaborationArrangement are not a Deal. A Contract is not a Deal. These capabilities may be related by stable references and versioned events, but their aggregates and authoritative state must remain separately owned.

## Verified ownership map

| Capability/repository | Verified existing responsibility | Deal boundary and integration |
|---|---|---|
| `numou-crm` | CRM owns leads, accounts, customer relationships, sales Opportunity/pipeline, sales stages, forecast inputs, sales activities and close outcome. Its architecture docs identify Opportunity as a CRM capability. | Deal references an originating CRM Opportunity when one exists. Do not import CRM Opportunity as Deal identity or duplicate CRM pipeline/forecast/customer relationship state. CRM's use of “deal lifecycle” wording in one architecture table must be interpreted as sales-opportunity lifecycle, not the multi-party Deal bounded context. |
| `numou-marketplace` | Marketplace owns seller listings/storefronts, discovery projections, buyer carts, checkout orchestration and seller-scoped orders. Pricing, Inventory, seller identity, Finance and Fulfillment remain external authorities. | Deal may reference a listing, cart, checkout or order as context/outcome. Marketplace discovery and checkout do not provide proposal negotiation, due diligence or deal formation. Do not duplicate listing, quote, reservation, cart or order state. |
| `numou-partnership` | Partnership owns durable multi-party collaboration relationships, contextual partnership participation, qualifications, and versioned CollaborationArrangements with immutable terms revisions and explicit participant approval rules. | Deal owns pre-formation exploration and negotiation. On accepted formation, it may request creation of a Partnership and/or CollaborationArrangement, passing an accepted-term snapshot/reference. Partnership owns the durable relationship and ongoing approved arrangement; Deal must not become its long-term source of truth. |
| `numou-supply-chain` | Purchasing owns requisitions, purchase orders, supplier commitments and goods-receipt contracts; Inventory, Warehouse and Fulfillment have separate owners. | A Deal may coordinate a supplier or procurement collaboration before commitment. Once the process is a purchase requisition/order or supplier commitment, reference Purchasing. Do not implement procurement execution or inventory/fulfillment in Deal. |
| `numou-identity` / canonical Party references | Identity owns authentication principals/users. CRM and Partnership documentation refer to canonical Ecosystem Party references for people and organizations. | Deal stores tenant-scoped party references and authenticated actor provenance. It must not own people, organizations, authentication, KYC or canonical contact details. Verify the current public Party contract before adding a dependency. |
| `numou-document` | The CRM and Partnership ownership documents identify Document as owner of document identity, immutable versions, storage and evidence links. | Deal stores opaque document/evidence references, classifications and review outcomes only. Do not store binaries or create a second document version registry. |
| `numou-governance` | Repository exists, but its public implementation/contract was not audited in this pass. Partnership documentation describes Council as a neutral mandate-bound review body and Sharia Council as optional. | Deal may request governance decisions through a versioned port. Do not embed a generic approval engine or assume Sharia governance is mandatory. Complete contract audit before integration. |
| Contract capability | No `numou-contract` repository was found in the current `numou` repository search. Partnership ADR-003 explicitly defers canonical Contract compatibility and signed/executed contract references. | Deal may record an accepted-term snapshot and a future contract reference. Do not create contract execution, signature, legal document or canonical contract lifecycle in Deal. A canonical Contract owner/contract must be established before integration. |
| Workflow / Events / History | CRM and Marketplace documents identify Workflow as generic workflow execution, event/outbox contracts as integration delivery, and History as cross-capability historical/audit ownership. Partnership uses application outbox ports. | Deal owns its domain lifecycle and emits versioned facts through its outbox. It does not own a workflow engine, broker, universal event registry or cross-capability audit store. Confirm exact Foundation/Event/History contracts before wiring adapters. |

## Source observations

### CRM Opportunity is a sales pipeline aggregate

The inspected CRM `Opportunity` aggregate contains customer association, sales stage, estimated/weighted forecast values, probability, salesperson assignment, expected close date, product interest, competitors, next step and sales activities. Its `OpportunityStage` includes Prospecting, Qualification, Needs Analysis, Proposal, Negotiation, Closing, Won and Lost. CRM handlers create opportunities and move stages.

This overlaps in vocabulary with a business deal, but its lifecycle is a sales pipeline. It does not model multiple candidate parties, deal-room invitations, participant-specific roles, due-diligence cases, immutable counteroffers, or downstream partnership/venture formation. Keep these concepts separate.

### Partnership CollaborationArrangement is a post-formation arrangement

The inspected Partnership `CollaborationArrangement` is tied to one active Partnership. It owns ordered immutable `ArrangementTermsRevision` records, generic party commitments, explicit approval rules and active terms versioning. Amendments leave currently active terms effective until the proposed revision is approved.

This is valuable as the durable collaboration terms record. It is not a substitute for Deal's negotiation rounds, issue tracking, competing proposals/counteroffers, due-diligence coordination or formation orchestration. Avoid a second competing set of authoritative terms after handoff: the Deal should preserve its accepted negotiation snapshot and refer to the Partnership arrangement/Contract revisions created downstream.

### Marketplace is transaction orchestration, not negotiation

The Marketplace README and module tree show listings, storefronts, discovery, carts, checkout, seller-scoped orders and Pricing/Inventory/Finance/Fulfillment integration. No first-class deal negotiation or proposal/counteroffer model was identified in the inspected tree.

### Purchasing belongs to Supply Chain

The Supply Chain README assigns requisitions, purchase orders, supplier commitments and goods-receipt contracts to Purchasing. It explicitly says Purchasing does not own supplier identity, Finance payables or general contract management.

## Important upstream integration finding

The current `numou-partnership` `CollaborationArrangementService.approve` source contains two declarations of the same local variable `authorizedTarget` in one method, which is a Java compile error. The second authorization check also uses `AMEND_ARRANGEMENT` inside the approval method. The `amend` method currently has no visible authorization check before its idempotency/transaction path.

This is a blocking sibling defect for relying on the Partnership application module as a verified integration contract. It is recorded here, not changed by the Deal repository audit. Partnership maintainers should fix the duplicate declaration, authorize approval only as approval, add amendment authorization before replay, and add application tests proving the policy checks.

## Decisions for Deal M3 and later

1. Keep CRM Opportunity, Marketplace listing/order, Partnership, Contract, Venture and BOS identifiers as typed external references; never reuse them as DealId.
2. Model an explicit originating-context reference with owner capability, resource type, tenant and stable resource ID. Do not force every deal to originate from a CRM Opportunity or Marketplace listing.
3. Make proposal revisions and negotiation rounds Deal-owned, immutable, actor-attributed and independently versioned.
4. Keep accepted terms as an immutable Deal snapshot with provenance. Handoff sends references/snapshot to downstream owners; it does not transfer or duplicate their aggregate state.
5. Treat legal execution, durable partnership terms, venture identity, finance obligations, procurement orders and BOS workspace provisioning as separate outcomes with idempotent, retryable handoffs.
6. Keep Sharia/jurisdiction/industry governance as optional versioned profiles and external decisions, not hardcoded Deal rules.

## Remaining M0 work

- [x] CRM, Marketplace, Partnership and Supply Chain ownership/source map inspected.
- [x] Deal versus CRM Opportunity, Marketplace checkout and Partnership arrangement boundaries documented.
- [ ] Inspect actual Identity/Party, Document, Governance, Workflow, Event and History public contracts and versioning conventions.
- [ ] Verify Maven publication coordinates and resolvability for intended integration contracts.
- [ ] Resolve the Partnership application compile/authorization defect upstream and verify its reactor/CI.
- [ ] Inspect any additional procurement-like models and document their authoritative owner.
- [ ] Run no sibling builds in this audit; record CI/build evidence before marking M0 complete.

Do not mark M0 complete until the remaining items have evidence. Repository existence and documentation statements alone do not prove production-ready runtime behavior.
