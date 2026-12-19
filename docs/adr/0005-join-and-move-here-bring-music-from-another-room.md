# 0005. Join and Move here bring music from another room

- Status: Accepted
- Date: 2026-12-18

## Context

Music often starts in one room and people then want it somewhere else: a song that plays in a bedroom should be heard downstairs too, or follow someone who goes downstairs. Up to version 0.8.1 the only way to play in more than one room was Everywhere, and it starts a new choice, so the music that was playing ended. [ADR 0002](0002-a-play-leaves-other-rooms-and-volumes-alone.md) keeps a play from stopping other rooms.

Music Assistant can add a speaker to a playing group without starting the music again, and can hand a queue from one player to another. Tried on WiiM speakers with Music Assistant 2.11.0 on 2026-12-18: a speaker that joined played in step within about six seconds while the leader played on, and a transfer carried the music to the other speaker and stopped the first.

## Decision

When the picked room plays nothing and another room plays music, the player offers two buttons. **Join** adds the picked room to that room's group. **Move here** transfers that room's queue to the picked room, which stops the other room.

## Consequences

- Music moves between rooms with one tap, without being chosen again.
- Move here is a second case, after Everywhere, where a tap changes another room: it stops it. The button says so, and it acts only on the room named above it.
- Join changes no room's music and no volume, so ADR 0002 holds for it.
- A joined room needs a way back out. Leave, added on 2026-12-19, ungroups the picked room only, so the room it followed plays on and ADR 0002 holds for it too.
- Only one other room is offered: the first in the rooms' order that plays.

## Alternatives considered

- Pick the room to join from a list: rejected for now. In a house with a few speakers there is rarely more than one room playing, and a list costs a second tap.
- Join only: rejected, because following music to another room would then leave the first room playing to nobody.
