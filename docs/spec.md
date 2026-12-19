# kiosk-satellite-music-browser: specification

The design of record. Behavior is whatever this document says. Change it before changing behavior.

## Overview

A Kiosk Satellite plugin, ID `music-browser`, that brings two cards for native dashboards: `plugin:music-browser/music`, the Music page, and `plugin:music-browser/browser`, the Music browser. Both show and play what is in Music Assistant. The [README](../README.md) describes them for the people who use them. This page adds how they work inside and the rules they keep.

## Architecture

- **The cards** are Kiosk Satellite card templates, `assets/cards/music.json` and `browser.json`. `tools/gen_card.py` writes both, because tiles and rows repeat. The dashboard draws them in its skin. They hold no logic beyond layout and what to show for the data they are given.
- **The plugin** is one Java class, `MusicBrowser`. It reads the library and the speakers from Music Assistant and publishes what the cards draw, under five names: `lib` (the browser's lists), `fav` (favorites, recent and playlists for the Music page), `room` (the rooms and the player), `ui` (the tile that is starting, playing or failed) and `size` (each card's width). All its work runs on one thread.
- **Taps** come back as plugin commands through `ks://plugin/music-browser/<command>` links in the templates: `play`, `room`, `everywhere`, `join`, `move`, `leave`, `volume`, `mute`, `previous`, `playPause`, `next`, `off`, `tab`, `jump`, `more`, `search` and `refresh`.
- **Music Assistant** is reached through the kiosk's own connection, with the `ma` capability. The plugin never sees the address or the token.
- **Home Assistant** is used for three optional things, with the `ha` capability: reading the text helpers behind genre buttons, following and setting a dropdown that shares the picked room, and running the Music off action.
- **On the kiosk** the plugin keeps one file in its data directory, holding the room picked last.

Kiosk Satellite sets limits the plugin keeps to: everything published shares 64 KB, at most ten changes a second are published, and Music Assistant calls are limited in number at a time and per second. One list gets 40,000 bytes of the 64 KB, changes past nine a second wait and only the newest of each name is sent, and a call that is refused as busy is tried again after 400 ms.

## Behavior

### Rooms

- A room is a Music Assistant player that is available, turned on and not hidden. The Rooms setting can pick some, order them and rename them.
- The picked room is where the next choice plays, and the only room the player on the Music page shows and steers. It outlives a restart of the plugin. A speaker that goes away stays picked, and a play there fails instead of landing in another room.
- Everywhere is offered when Music Assistant says at least two of the rooms can play together. It is forgotten when a room is picked, when the plugin restarts, and after 30 minutes away from the cards.
- In a group, next, previous, pause and Music off go to the speaker that leads it, once.

### Playing

- One tap plays. The last tap wins: a tap while another start is under way replaces it.
- A play never stops another room and never changes a volume ([ADR 0002](adr/0002-a-play-leaves-other-rooms-and-volumes-alone.md)).
- Playing in one room that is in a group takes it out of the group first. If it leads the group, the others are taken out.
- Playing Everywhere stops what the other rooms were playing on their own, joins them to the first room, and plays. Music Assistant can leave a speaker out of a new group for about a minute after a group stops, without an error. The plugin adds such a speaker when it can.
- A playlist, an album and a station play as they are, replacing the queue. An artist, a genre and a song play as radio: the plugin asks for `radio_playlist://playlist/<the item's address>`, Music Assistant's endless playlist of similar music.
- Music Assistant accepts a request before the speaker plays. The plugin asks the room's queue until it reports the new music, and only then says Playing. It keeps asking for up to two minutes while Music Assistant is still working, and says Didn't start about half a minute after it goes quiet.
- A refused or failed play shows Music Assistant's reason on the tile. The plugin has no code for any one music provider ([ADR 0003](adr/0003-know-nothing-about-music-providers.md)).
- After a play from the browser, the kiosk opens the page in the card's `home` setting.

### Music from another room

- When the picked room plays nothing and another room plays music, the player says which room and what song, with two buttons: Join and Move here. With Everywhere picked it doesn't. The other room is the first of the rooms, in their order, that is playing, isn't already in the picked room's group, and can play together with it as Music Assistant says.
- Join adds the picked room to the other room's group, led by the speaker that leads it there. The music carries on without starting again, and the picked room plays it in step. No volume changes. A provider that plays in one place at a time still plays, because the group shares one stream.
- Move here hands the other room's queue to the picked room with Music Assistant's queue transfer: the songs, the place in the song and the play settings. The other room stops and its queue is emptied. A picked room that follows a group leaves it first. This and Everywhere are the only times a tap changes another room ([ADR 0005](adr/0005-join-and-move-here-bring-music-from-another-room.md)).
- While Music Assistant works, the player says Joining or Moving, for up to 15 seconds. A refusal shows Music Assistant's reason there for 10 seconds.
- A picked room that follows another speaker's group gets a button beside Music off that names that speaker, such as Leave Master Bedroom. It asks Music Assistant to ungroup the picked room only: it stops, and the room it followed plays on. With Everywhere picked, or in a room that leads a group, the button doesn't show. A refusal is logged and shows in the player for 10 seconds when the offer to join is back up.

### Volume

- Steps are 1% up to 10%, 2% up to 20% and 5% above. Quick taps add up into one change for each speaker.
- On Everywhere, the volume buttons and mute work on every room.

### Lists

- Favorites are what has a heart in Music Assistant, without single songs: playlists, artists, albums, then stations, each by name.
- Recent is what Music Assistant played last, newest first and once each: playlists, albums, artists and stations.
- A tab shows 60 tiles, then Show more, up to 240. Letter buttons jump within a long list.
- Lists load again when a card comes up after a play, or when they are more than five minutes old.
- A genre button plays the playlist it names: the library's own if one has that name, or else the best match Music Assistant finds.

### Size

- A template can't ask how wide its card is, but a `texture` block is told. Each card holds an empty one, a pixel high, and the plugin publishes its width. The block has to sit in a column: in a stack it gets the width of what is drawn.
- Nothing tells a card how high the page is. The Music page takes the screen's height less 95 for the bars, and its `height` setting overrides that.
- The card drawn last sets the width, so the dashboard editor's preview doesn't change the card on the dashboard once the editor closes.

### Settings

Nothing of one house is built in ([ADR 0004](adr/0004-build-in-nothing-of-one-house.md)). With no settings at all, the cards work with the speakers Music Assistant has.

## Limitations

- The cards don't open an album or an artist.
- A held volume button doesn't keep stepping, because a card can't tell when a finger lifts.
- The browser's tabs scroll away with the page, because Kiosk Satellite can't pin part of a view.
- Every playlist, artist and album is read each time the lists load. A very large library is untested.
