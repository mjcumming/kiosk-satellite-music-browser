# Agent instructions: kiosk-satellite-music-browser

For AI coding agents (Claude Code, Codex, Cursor, Copilot). The same rules apply to people.

kiosk-satellite-music-browser is a Kiosk Satellite plugin with two cards for native dashboards, the Music page and the Music browser, that play music from Music Assistant.

## Before any code

[docs/PROJECT.md](docs/PROJECT.md) records how this project is worked on: purpose,
scope, testing, design guide and definition of done. While it still contains
`TODO(kickoff)`, write no code and no scaffolding. Work through the open items
with the maintainer and fill them in first. Later changes to how the project is
worked on (testing, layout, rules) start as an edit to PROJECT.md or a new ADR,
in a commit of their own.

## Read first

- [docs/spec.md](docs/spec.md) is the design of record. Change it before changing behavior.
- [docs/adr/README.md](docs/adr/README.md) lists the accepted decisions. They stay binding until a new ADR supersedes one. Never reverse one silently.
- Read only the sections a task needs.

## Commands (profile: other)

Python 3, a JDK and an Android SDK with a platform and build-tools. Set `JAVA_HOME` and `ANDROID_HOME` as needed.

```sh
python3 tools/gen_card.py   # after a change to a card: writes assets/cards/*.json
python3 tools/test.py       # the template check and the automated test, under a minute
python3 tools/build.py      # dist/music-browser-<version>.zip, for Install from ZIP
```

## Project rules

- Change a card in `tools/gen_card.py`, never in `assets/cards/*.json`, and commit what it writes.
- `sdk/`, `tools/build.py`, `tools/android_sdk.py`, `tools/plugin_manifest.py`, `tools/plugin_assets.py` and `.github/workflows/build.yml` are copies from the [plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins). Don't edit them. To update them, copy them again from there. Its `docs/` are the reference for the SDK, card templates and release rules.
- The plugin ID `music-browser` never changes.
- The maintainer publishes releases, changes the repository's visibility and submits to Community Plugins. Never attach files to a release by hand.
- The maintainer's kiosks and speakers are live, in a house where people are. Touch them only when asked. Then keep every speaker at volume 0 (the − and + buttons unmute), and look at the screen before every remote tap.
- A setting whose name is longer than about 60 characters makes the plugin fail to install with "Invalid name".
- In a card template, two `repeat` blocks nested in one row draw only the first, without an error.

<!-- kit:shared:begin (from project-kit; change it there, not here) -->
## Working rules

- Do not commit, push, tag, publish, deploy, or open issues or pull requests unless the maintainer asks.
- Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`, `ci:`), one logical change per commit.
- A change is finished when the [definition of done](docs/PROJECT.md#definition-of-done) holds. Code, tests, docs and `CHANGELOG.md` move together.
- Take dates from the system (`date`). Never guess them in ADRs or the changelog.
- Before calling something missing or broken, check the code and the tests. Docs and roadmaps can be stale.
- Never test against a live system (a live Home Assistant, real devices, real people's phones) unless the maintainer asks.

## Writing docs

Docs are for people, not for the next agent.

- Start from the reader's questions: what does it do, what would I use it for, why does it exist, how does it work, how do I set it up, and what doesn't it do. Get the answers from the code. Other docs may be stale.
- One page, one job: a tutorial, a how-to, reference, or an explanation (Diátaxis). The README is the front door: what it is, why you'd want it, how to install it, and where to go next.
- Write in a plain, professional voice. Never use the first person, and never name the maintainer in the docs. The product is the subject, and guides talk to the reader as "you". Contractions are fine where they read naturally. No hype, no slogans, no jokes.
- Say each thing once. Caveats go in one limitations section, not in every paragraph.
- Keep these out of user docs: inline ADR, rule or scenario numbers; version history; test counts and coverage; hard-wrapped prose.
- Cut the AI tells: "X, not Y" contrasts, a bold label on every bullet, lists of three for rhythm, noun piles, passive voice that hides who does what, and stock words like robust, seamless, comprehensive, leverage and ensure.
- When behavior changes, edit the section that owns it rather than bolting a new section on wherever is handy.
- Don't invent facts. If something needs the maintainer's knowledge, ask before writing it.
<!-- kit:shared:end -->
