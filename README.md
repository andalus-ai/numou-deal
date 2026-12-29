# Numou Deal

Industry-neutral business deal formation and management capability for Numou.

Numou Deal coordinates the process through which people and organizations explore, evaluate, negotiate, approve and form commercial arrangements. It bridges opportunity discovery and downstream contract, partnership, venture and operational capabilities.

## Ownership

Deal owns deal identity and lifecycle; contextual participation and invitations; proposal and negotiation progression; due-diligence coordination and findings references; deal-specific decisions; and formation/handoff orchestration.

Deal does not own canonical identity, social graph or messaging, opportunity publication, document binaries, generic workflow or approval policy, contract execution, durable partnership relationships, venture identity, Sharia-specific arrangements, accounting or workspace provisioning. Those remain with their respective Numou capabilities.

## Principles

1. Neutral by default; Sharia, industry, jurisdiction and regulatory profiles are optional integrations.
2. Multi-party participation with contextual roles and representation.
3. An opportunity may produce multiple deals; a deal may produce multiple downstream records.
4. A deal is not a contract, partnership, venture or BOS workspace.
5. Candidate roles do not establish legal or contractual status.
6. Proposals and consequential decisions are versioned and attributable.
7. Unsuccessful deals remain historically addressable subject to retention and privacy policies.
8. Cross-capability operations use stable references, trusted tenant/actor context, idempotency and durable events.

## Architecture

Read AGENTS.md and the ownership, domain model, lifecycle and roadmap documents under docs/.

## Initial implementation status

The first increment establishes a framework-neutral Java 21 domain artifact with deal identity, typed classification, contextual participants, guarded lifecycle transitions and transition provenance. It has no Quarkus, persistence, HTTP, broker or sibling artifact dependency.

Application authorization, tenant-scoped persistence, idempotent command handling, transactional outbox, due-diligence adapters, governance integration, contract/partnership/venture formation and BOS handoff are not implemented. This repository is not production-ready.
