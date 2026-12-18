# 0003. Know nothing about music providers

- Status: Accepted
- Date: 2026-12-15

## Context

Music Assistant plays from many providers, and each has its own limits: Spotify plays in one place at a time, and some stations or songs can't be played at all. The first version could have checked for the known cases and worked around them.

## Decision

The plugin has no code for any one provider. It asks Music Assistant to play, and when that fails it shows Music Assistant's own reason on the tile.

## Consequences

- A new provider, or a change in an old one, needs no change here.
- The words on a failed tile are Music Assistant's and can be long or technical.
- A limit that Music Assistant reports badly is reported badly here too.

## Alternatives considered

- Special handling for Spotify: rejected, because it would need the same again for every provider and would go stale as they change.
