# 0001. Record architecture decisions

- Status: Accepted
- Date: 2026-12-17

## Context

Decisions made in conversation or in an agent session get lost, and later work
reverses them without knowing why they were made.

## Decision

Every decision that later work must respect is recorded as an ADR in `docs/adr/`,
using the template, before or together with the change that depends on it.

## Consequences

Agents and people read the index before changing direction. Reversing a decision
takes a new ADR, which makes the change visible.

## Alternatives considered

Decisions kept only in commit messages or chat history: they can't be found or cited.
