# 0004. Build in nothing of one house

- Status: Accepted
- Date: 2026-12-16

## Context

Up to version 0.4.0 the plugin was written for one house: its rooms, its speakers, its Home Assistant helpers and its screen size were in the code and the templates. Other people asked for nothing yet, but the plugin was to be released for them.

## Decision

Nothing of a particular house is in the code or the templates. Rooms come from Music Assistant's players, and the cards measure their own width. Anything a house wants different is a setting, and every setting is optional.

## Consequences

- The cards work after installation with no settings.
- A new need of one house becomes a setting that has to make sense for others, or it stays out.
- The speakers on the page are whatever Music Assistant has turned on, so hiding one is done there or in the Rooms setting.

## Alternatives considered

- Keep the house's values as defaults: rejected, because they would be wrong for everyone else and would hide what the plugin needs from its settings.
