# 0007. Keep grouped speakers together when playing a selection

- Status: Accepted
- Date: 2026-12-28

## Context

After joining a room, listeners expect a new song to play on the same speakers. Play used to split the group while Add, Play next and the transport controls followed the leader. When several rooms play different music, the first offer to join can be the wrong one.

## Decision

Treat a selected room and its existing group as one playback destination. Keep the first Join and Move here offer on the player and let listeners choose another source, edit membership or separate a room explicitly under Rooms.

This supersedes the individual playback rule in [0002](0002-a-play-leaves-other-rooms-and-volumes-alone.md) and the single source restriction in [0005](0005-join-and-move-here-bring-music-from-another-room.md). Their other protections still apply. Playing a selection never adjusts volume or interrupts an unrelated room. Join synchronizes speakers, Move here transfers the queue and Leave takes a follower out of sync.

## Consequences

The player must identify the group when a selection will change its shared queue. A listener who wants the selected speaker alone has to leave or separate it before playing. Joining, moving and changing group membership use explicit room choices. Splitting a group from its leader needs confirmation.

## Alternatives considered

Asking where to play on every tap adds friction when a listener is choosing several songs. Implicitly splitting the group makes the result depend on which member the listener picked.
