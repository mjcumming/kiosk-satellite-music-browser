# Agent instructions: kiosk-satellite-music-browser

For AI coding agents (Claude Code, Codex, Cursor, Copilot). The same rules apply to people.

TODO(kickoff): one sentence on what kiosk-satellite-music-browser is.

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

TODO(kickoff): how to build, check and test this project, in one block of commands.

## Project rules

TODO(kickoff): boundaries specific to this project: what it must never touch, sibling repositories, live systems.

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
