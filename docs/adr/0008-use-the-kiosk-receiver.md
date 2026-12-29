# 0008. Use the kiosk's Sendspin receiver for full playback

- Status: Accepted
- Date: 2026-12-28

## Context

Music Assistant can send a full queue to Kiosk Satellite's own Sendspin player. A second receiver would introduce another player identity, pairing process and volume control on the same device.

## Decision

Use the existing receiver as a Music Assistant destination. Let each dashboard identify its local player explicitly. Use the local sample player from [0006](0006-preview-on-the-kiosk.md) only for previews.

## Consequences

Full playback, grouping and transfer follow the same rules as other rooms. Kiosk Satellite owns receiver setup and audio routing. The receiver must be connected and visible in Music Assistant. The plugin never changes receiver settings or guesses a player from its name.

## Alternatives considered

An independent receiver could work without the built-in one. It would need its own discovery, credentials, synchronization and audio lifecycle on every kiosk.
