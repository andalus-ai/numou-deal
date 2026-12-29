# Proposal and Negotiation Domain

## Ownership

Deal owns negotiation intent and its history: proposal revisions, counteroffers, recipient responses, negotiation rounds, issue tracking, and the exact accepted-term snapshot. A proposal is not a contract, Partnership, purchase order, marketplace order, or BOS workspace.

The proposal schema is versioned by `schemaId` and `schemaVersion`. Deal stores typed canonical term values and does not calculate financial obligations or replace owner capabilities. Canonical Money, quotes, inventory reservations, assets, documents and contract records should be referenced through the owning capability's stable reference contract. A generic decimal term is data, not a Finance ledger or Money aggregate.

## Proposal lifecycle

- A proposal can be created only while its Deal is in `NEGOTIATION`.
- The author and all recipients must be accepted participants in the same tenant-scoped Deal.
- Every proposal/counteroffer is an immutable, ordered `ProposalRevision`. A counteroffer appends a new revision and records a `COUNTERED` response against the prior revision; it never overwrites prior terms.
- Each recipient may respond once to a given revision. Acceptance is bound to the exact revision number.
- A proposal is accepted only when every required recipient of its current revision has accepted. The resulting `AcceptedTermsSnapshot` pins the immutable revision and all required accepting parties.
- A rejection, withdrawal or expiry closes that proposal. A new proposal may be opened if negotiation continues.
- Optimistic domain revision checks protect concurrent mutation. Persistence adapters must add their own atomic compare-and-write.

## Term values

Each term has a stable schema-scoped code, label, value type and canonical value. Supported primitives are text, decimal, boolean, ISO date and opaque reference. Term codes are unique within a revision. Schema owners define semantics and compatibility. References are used for canonical values owned elsewhere; Deal does not introduce a parallel Money, quote, asset, document or contract model.

## Negotiation rounds and issues

A `NegotiationRound` groups proposal references and issues within one Deal. Rounds are explicitly opened, closed or cancelled and have their own revision. Issues record their author, description, status, resolution actor and resolution time. Only accepted deal participants may raise or resolve issues; only the author may withdraw an open issue. A round cannot close while any issue remains open.

## Downstream handoff

When terms are accepted, Deal retains the accepted snapshot as negotiation provenance. Formation orchestration may request a durable Partnership/CollaborationArrangement, Contract, Venture or other owner record. Each downstream owner remains authoritative for its own lifecycle and revisions. The handoff should include the accepted Deal proposal/revision references and use idempotent, retryable commands; it must not copy mutable downstream state back into Deal.

## Current implementation boundary

The Java artifact implements proposal revisions, counteroffers, per-recipient responses, rejection/withdrawal/expiry, accepted-term snapshots, negotiation rounds and issue resolution. The M3 application boundary now exposes proposal and round commands/queries, explicit authorization actions, tenant-scoped repository ports, negotiation-specific idempotency receipts and a versioned outbox envelope. Production persistence, authorization and transactional outbox adapters, schema publication/compatibility registry, and downstream formation adapters remain future work.
