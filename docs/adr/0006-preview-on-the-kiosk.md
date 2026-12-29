# 0006. Preview songs on the kiosk and edit the active queue

- Status: Accepted
- Date: 2026-12-28

## Context

Someone choosing the next song may want to hear it while other people are listening. Playing the song in a room would replace that room's queue. A room that follows another speaker also has a queue of its own that nobody in the group hears.

## Decision

Ask Music Assistant for a short track preview and play it on the kiosk's local media output. Use the group leader's queue for edits and the selected room's own queue when it plays alone. Keep one-tap playback on a cover and put the other choices behind its options button.

## Consequences

Preview never needs a speaker command, a volume change or a queue to restore. The kiosk must be able to reach the sample. A missing preview leaves the other choices available. Queue edits use item IDs and stop accepting an old view's controls when the selected queue changes.

## Alternatives considered

Starting a song and then restoring a queue interrupts other listeners and can discard changes they made in the meantime. Registering the kiosk as a second Music Assistant player would require another player to be set up on each screen.
