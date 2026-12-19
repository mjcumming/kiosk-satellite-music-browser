# 0002. A play leaves other rooms and volumes alone

- Status: Accepted
- Date: 2026-12-16

## Context

Up to version 0.3.2 the plugin played through a script of the house it was written in. Before each play that script stopped the music in the other rooms and raised a silent speaker to an audible level. In a house with several people, a tap in one room then ended someone else's music or made a speaker loud that had been turned down on purpose.

## Decision

A play acts on the picked room only. It never stops music in another room and never changes a volume. The plugin asks Music Assistant directly and uses no script.

## Consequences

- A tap is safe to make anywhere in the house.
- A provider that plays in one place at a time, as Spotify does, is refused in a second room. The tile shows Music Assistant's reason, and the person decides what to stop.
- A speaker at volume 0 stays silent after a play. Nothing warns about it beyond the number on the player.
- Everywhere is one case where other rooms change, because joining them is what was asked for. Move here is the other ([ADR 0005](0005-join-and-move-here-bring-music-from-another-room.md)).

## Alternatives considered

- Stop the other rooms so a one-place provider always plays: rejected, because it ends other people's music without asking.
- Raise a silent speaker when playing: rejected, because a volume is someone's choice.
