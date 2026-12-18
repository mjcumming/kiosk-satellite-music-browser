# How kiosk-satellite-music-browser is worked on

The kickoff charter. Fill every `TODO(kickoff)` with the maintainer before any
code is written. Started 2026-12-17 from project-kit, profile `other`.

## Purpose

TODO(kickoff): what it does, for whom, and the problem it solves. Two or three sentences.

## Non-goals

TODO(kickoff): what it deliberately does not do. This is what stops scope creep.

## Design of record

[spec.md](spec.md) defines behavior. Decisions and their reasons are in [adr/](adr/README.md).
TODO(kickoff): list the decisions that must be made (as ADRs) before building starts.

## Testing

What "tested" means here. Details and commands are in [testing.md](testing.md).

- Static checks: TODO(kickoff)
- Automated tests: TODO(kickoff) (unit, integration, fixtures; coverage floor if any)
- Acceptance: TODO(kickoff) (the manual or live checks before a release)
- CI runs: TODO(kickoff)

## Design guide

TODO(kickoff): link [design-guide.md](design-guide.md), or write "No UI" and delete that file.

## Definition of done

A change is finished when all of these hold:

- [ ] Behavior matches `docs/spec.md`, updated in the same change if behavior changed.
- [ ] Tests cover the change, and every check in testing.md passes.
- [ ] User-facing docs describe the new behavior.
- [ ] `CHANGELOG.md` has an `[Unreleased]` entry for any user-visible change.
- [ ] A decision that future work must respect has an ADR.
- [ ] TODO(kickoff): project-specific items, or delete this line.

## Release and deploy

TODO(kickoff): versioning, where releases go (GitHub, HACS, PyPI, OTA, a live HA instance), and who triggers them.

## Environments

TODO(kickoff): where it runs, the dev and test setup, and what is live and off-limits to agents.

## Open questions

TODO(kickoff): anything undecided. Remove this marker when the list is only non-blocking items.
