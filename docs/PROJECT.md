# How kiosk-satellite-music-browser is worked on

The project charter. Started 2026-12-17 from project-kit, profile `other`. The plugin was written from 2026-12-15 to 2026-12-17 inside a Home Assistant configuration repository and moved here at version 0.8.0, so this page records how it was already being worked on.

## Purpose

Two cards that make music a page of a Kiosk Satellite native dashboard: a Music page and a Music browser, both playing from Music Assistant and drawn in the dashboard's own skin. They are for people who run Kiosk Satellite with Music Assistant and want music beside their other cards.

## Non-goals

- A full Music Assistant client. The cards don't open albums or artists, edit the queue, or handle podcasts, audiobooks and sound settings. Kiosk Satellite's Now Playing and the [Music Assistant plugin](https://github.com/mark-andrew/kiosk-satellite-music-assistant) cover those.
- Code for one music provider ([ADR 0003](adr/0003-know-nothing-about-music-providers.md)).
- Anything built in for one house ([ADR 0004](adr/0004-build-in-nothing-of-one-house.md)).
- A look of its own. The cards take the dashboard's skin.

## Design of record

[spec.md](spec.md) defines behavior. Decisions and their reasons are in [adr/](adr/README.md). No decision is waiting before work can go on.

## Testing

What "tested" means here. Details and commands are in [testing.md](testing.md).

- Static checks: the Java compiler at `--release 8`, and a check that the card templates match what `tools/gen_card.py` writes.
- Automated tests: `tests/MusicBrowserTest.java` runs the plugin against a pretend Music Assistant and Home Assistant. A fault found on a kiosk gets a check there when the pretend servers can show it.
- Acceptance: the checklist in testing.md, by hand on a real kiosk, before a release that changes what a card shows or what a tap does.
- CI runs: the tests and a build on every push to `main` and every pull request. The release workflow runs them again before it attaches the package.

## Design guide

[design-guide.md](design-guide.md).

## Definition of done

A change is finished when all of these hold:

- [ ] Behavior matches `docs/spec.md`, updated in the same change if behavior changed.
- [ ] Tests cover the change, and every check in testing.md passes.
- [ ] User-facing docs describe the new behavior.
- [ ] `CHANGELOG.md` has an `[Unreleased]` entry for any user-visible change.
- [ ] A decision that future work must respect has an ADR.
- [ ] A change to a card is made in `tools/gen_card.py`, and the templates it writes are committed with it.
- [ ] `version` in `kiosk-satellite-plugin.json` is raised for a build that goes onto a kiosk.

## Release and deploy

- Versions are `major.minor.patch`. The manifest holds the version of local builds. A release takes its version from its tag.
- A release is a stable GitHub release at a commit on `main`. `.github/workflows/build.yml` tests, builds and attaches the manifest, the ZIP and its checksum. Never attach them by hand: Kiosk Satellite and Community Plugins refuse files that GitHub Actions didn't upload.
- [Community Plugins](https://github.com/jxlarrea/kiosk-satellite-plugins#submit-your-plugin) lists the plugin after one submission, and then picks up each new stable release by itself.
- The maintainer publishes releases, changes the repository's visibility and opens the submission. Agents do none of these unasked.
- The plugin ID `music-browser` stays for good. Dashboards and settings hang on it.

## Environments

- Development needs Python 3, a JDK and an Android SDK. The tests need no kiosk.
- A test build goes onto a kiosk with **Plugin Manager > Developer Tools > Install from ZIP**. A kiosk that got the plugin from a ZIP has to uninstall it before installing from GitHub, which deletes its settings.
- The maintainer's kiosks and speakers are live, in a house where people are. They are off-limits to agents unless the maintainer asks. When asked: keep every speaker at volume 0 (the − and + buttons unmute), and look at the screen before every remote tap.

## Open questions

None of these blocks work.

- Whether one tap to play is right, or a hold should open a tile first. A trial on the maintainer's kiosk is under way.
- The number of the first public release: 1.0.0, or 0.8.0 until more people have used it.
- The plugin's display name, "Music browser cards" since 0.8.0.
