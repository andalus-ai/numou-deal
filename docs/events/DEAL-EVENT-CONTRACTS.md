# Deal Business Event Contracts

## Contract version

New application events use `schemaVersion: 2`. Version 1 rows are historical metadata-only events and remain readable; producers must not rewrite them. Consumers must dispatch on both `eventType` and `schemaVersion`, and tolerate historical version-1 payloads that do not contain a `data` object.

The stable envelope contains:

- `eventId`, `eventType`, `schemaVersion`
- `tenantId`, `actorId`, `actorPartyId`
- `correlationId`, optional `causationId`
- `dealId`, resource type/ID/revision
- `occurredAt`

`actorId` identifies the authenticated principal. `actorPartyId` identifies the Party represented by that principal. They are separate concepts and must never be collapsed into a generic participant identifier.

## Version 2 typed data projections

The JSONB `data` member is a typed, allow-listed aggregate projection. It is not an arbitrary serialization of the aggregate and does not include user-supplied free text, proposal terms, evidence locations, or finding descriptions.

### Deal lifecycle

Resource type: `DEAL`

Java contract: `DealEventData`

- `kind`: `deal`
- `dealType`: DealType enum name
- `status`: DealStatus enum name
- `participantCount`: integer
- `acceptedParticipantCount`: integer

Event types: `deal.created`, `deal.participant-invited`, `deal.participant-response-recorded`, `deal.lifecycle-transitioned`.

### Proposal negotiation

Resource type: `PROPOSAL`

Java contract: `ProposalEventData`

- `kind`: `proposal`
- `status`: ProposalStatus enum name
- `currentProposalVersion`: integer
- `recipientCount`: integer
- `responseCount`: integer

Event types: `deal.proposal-created`, `deal.proposal-response-recorded`, `deal.proposal-countered`, `deal.proposal-withdrawn`, `deal.proposal-expired`.

### Negotiation rounds

Resource type: `ROUND`

Java contract: `NegotiationRoundEventData`

- `kind`: `negotiationRound`
- `number`: integer
- `status`: NegotiationRoundStatus enum name
- `proposalCount`: integer
- `issueCount`: integer

Event types: `deal.negotiation-round-opened`, `deal.proposal-attached-to-round`, `deal.negotiation-issue-raised`, `deal.negotiation-issue-resolved`, `deal.negotiation-issue-withdrawn`, `deal.negotiation-round-cancelled`, `deal.negotiation-round-closed`.

### Due diligence

Resource type: `DUE_DILIGENCE`

Java contract: `DueDiligenceEventData`

- `kind`: `dueDiligence`
- `status`: DueDiligenceStatus enum name
- `checklistItemCount`: integer
- `evidenceCount`: integer
- `findingCount`: integer

Event types: `deal.due-diligence-opened`, `deal.due-diligence-evidence-added`, `deal.due-diligence-checklist-satisfied`, `deal.due-diligence-checklist-not-applicable`, `deal.due-diligence-finding-raised`, `deal.due-diligence-remediation-assigned`, `deal.due-diligence-remediation-started`, `deal.due-diligence-finding-resolved`, `deal.due-diligence-risk-accepted`, `deal.due-diligence-completed`, `deal.due-diligence-cancelled`.

## Persistence and delivery

Each application service creates the typed projection from the post-mutation aggregate state and appends it in the same transaction as the aggregate and idempotency receipt. JDBC adapters serialize only the explicit data record types into the JSONB `data` member. The relay delivers the complete stored payload and envelope; it must not reconstruct business facts.

The Deal, proposal/round, and due-diligence adapters all write to the same tenant-scoped outbox. Delivery remains at-least-once; consumers deduplicate by `eventId`. Adding or removing fields from a typed data record requires a deliberate schema-version decision and compatibility tests. Breaking changes require a new schema version; do not mutate historical rows.
