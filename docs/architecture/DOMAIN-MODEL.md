# Domain Model

## Deal
A time-bounded, multi-party process to explore, evaluate, negotiate and form one or more commercial arrangements. Its identity and history remain addressable after the process ends.

Core attributes: stable identifier, tenant scope, title, neutral deal type, optional opportunity reference, initiator party reference, lifecycle status, optimistic revision, participants and creation time.

## Participant
A canonical person or organization reference associated with one deal. Roles are contextual, potentially multiple, and do not imply legal status. Initial roles include initiator, opportunity owner, investor candidate, entrepreneur, advisor, consultant, negotiator, reviewer, observer and authorized representative.

## Proposal boundary
A Proposal is a structured offer within a Deal, with a stable identity and monotonically increasing version. Revisions preserve prior content and authorship. Acceptance is a negotiation fact, not a substitute for contract execution. Proposal implementation follows the core lifecycle increment.

## Invariants
- A deal belongs to exactly one tenant.
- Initiator is an accepted participant with the initiator role.
- Participant references are unique within a deal.
- Only invited participants may accept or decline invitations.
- Negotiation and later formation stages require at least two accepted participants in the initial default policy.
- Lifecycle transitions are explicit; terminal outcomes cannot return to active states.
- Every state-changing operation checks the expected aggregate revision.
- Every lifecycle transition records actor and timestamp provenance.

Deal does not copy identity, document, contract, partnership, venture, finance or Sharia-owned records.