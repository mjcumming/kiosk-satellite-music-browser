# kiosk-satellite-music-browser: specification

The design of record. Behavior is whatever this document says. Change it before changing behavior.

## Overview

A Kiosk Satellite plugin, ID `music-browser`, that brings two cards for native dashboards: `plugin:music-browser/music`, the Music page, and `plugin:music-browser/browser`, the Music browser. Both show and play what is in Music Assistant. The [README](../README.md) describes them for the people who use them. This page adds how they work inside and the rules they keep.

## Architecture

- **The cards** are Kiosk Satellite card templates, `assets/cards/music.json` and `browser.json`. `tools/gen_card.py` writes both, because tiles and rows repeat. The dashboard draws them in its skin. They hold no logic beyond layout and what to show for the data they are given.
- **The plugin** reads the library and speakers from Music Assistant. `MusicBrowser` publishes lists and item details under `lib`, Music page lists under `fav`, the player under `room`, tap feedback under `ui` and card widths under `size`. `LibraryPage` fetches paged results and `Explore` supplies Discover and Browse. `RoomPanel`, `SoundPanel`, `PlaylistEditor` and `PlaybackQueue` publish their views under `rooms`, `sound`, `editor` and `queue`. The plugin handles commands and server replies on one worker thread. DJ Preview monitors the headset and controls the sample on a dedicated Android thread so a room update cannot delay a disconnect warning.
- **Taps** come back as plugin commands through `ks://plugin/music-browser/<command>` links in the templates. The manifest lists the commands, including `queue`, `details` and `choose`.
- **Music Assistant** commands go through the kiosk's own connection with the `ma` capability. Music Assistant supplies the base address for artwork and temporary preview paths. The plugin never sees the account token.
- **Home Assistant** is used for three optional things, with the `ha` capability: reading the text helpers behind genre buttons, following and setting a dropdown that shares the picked room, and running the Music off action.
- **On the kiosk** the plugin keeps one file in its data directory, holding the room picked last.

Kiosk Satellite gives all published data 64 KB and accepts ten changes per second. A list gets 34,000 bytes to leave space for the queue, favorites and player. After nine changes in a second the plugin waits and sends only the newest update for each name. It retries a busy Music Assistant call after 400 ms.

## Behavior

### Rooms

- A room is an available, enabled Music Assistant speaker, pair or group that has completed setup and is visible to the kiosk. The Rooms setting can pick some, order them and rename them.
- The picked room or its current group is where the next choice plays. The Music page follows that destination and remembers the picked room across restarts. A speaker that goes away stays picked, and a play there fails instead of landing in another room.
- Rooms on the Music page shows the configured speakers, what each is playing, which are together and each volume. Selecting a room changes the controls without starting music. The panel can add a compatible speaker to the picked group, remove a follower, join a playing group or move its music here. Each operation names its target. The panel confirms transfers, taking over a playing speaker and splitting a group from its leader. A change in the targeted rooms cancels stale actions. Membership changes rely on Music Assistant's reported state.
- Everywhere is offered when Music Assistant says at least two of the rooms can play together. It is forgotten when a room is picked, when the plugin restarts, and after 30 minutes away from the cards.
- For full playback on the kiosk, use Kiosk Satellite's Sendspin player as a Music Assistant speaker. An optional setting identifies that player explicitly and includes it in the room list and compatible Everywhere groups. Select it for local playback or group it with compatible speakers using the same controls as any other room. Never change receiver or pairing settings automatically. Preview remains independent of the receiver.
- An available default room takes priority on startup. After an optional idle interval the controls can return to that room. Wait for an uninterrupted idle period without commands or open controls. A shared Home Assistant dropdown takes precedence over both settings. An unavailable default leaves the selection alone. The timeout never changes playback or group membership.
- Sound controls apply to the selected individual player. Read its advertised tone controls and sound modes before offering changes. Stage changes locally until Apply, preserve unrelated settings, allow Cancel and report unsupported players or missing permissions. Switching players discards pending edits. Never write server DSP configurations.
- In a group, next, previous, pause and Music off go to the speaker that leads it, once.

### Playing

- One tap plays. The last tap wins: a tap while another start is under way replaces it.
- Play, Play next and Add follow the existing group leader. Playing a selection keeps group membership and volume intact and leaves unrelated rooms alone ([ADR 0007](adr/0007-keep-rooms-together.md)). A missing leader prevents playback. Use Leave or separate the leader from its followers under Rooms to play independently.
- Playing Everywhere stops what the other rooms were playing on their own, joins them to the first room, and plays. Music Assistant can leave a speaker out of a new group for about a minute after a group stops, without an error. The plugin adds such a speaker when it can.
- A playlist, an album and a station play as they are, replacing the queue. An artist, a genre and a song play as radio: the plugin asks for `radio_playlist://playlist/<the item's address>`, Music Assistant's endless playlist of similar music.
- A tap on a podcast sends the show's URI to Music Assistant to replace the queue in the picked room. Music Assistant chooses the episode and resume point.
- Music Assistant accepts a request before the speaker plays. The plugin asks the room's queue until it reports the new music, and only then says Playing. It keeps asking for up to two minutes while Music Assistant is still working, and says Didn't start about half a minute after it goes quiet.
- A refused or failed play shows Music Assistant's reason on the tile. The plugin has no code for any one music provider ([ADR 0003](adr/0003-know-nothing-about-music-providers.md)).
- After a play from the browser, the kiosk opens the page in the card's `home` setting.

### Queue and selection

- Queue opens on either card for the selected speaker or its group leader. It starts at the current item and pages through eight entries at a time. Opening, refreshing or adding to the queue never groups or ungroups speakers or changes volume.
- Tap a queue entry to play it. Upcoming entries can move up, down or to the front of the upcoming list, or be removed. Use Music Assistant queue item IDs so reordering never redirects an action to a different song. Music Assistant may lock an item already buffered for playback.
- The queue offers transport, 15 seconds back, 30 seconds forward, shuffle and repeat. Each transport button targets the queue shown on the card. Ignore a tap if the selected room or group now uses a different queue. Clearing the queue stops playback and needs confirmation. Switching rooms or closing the view cancels confirmation and discards stale results. Only an open queue requests updates.
- The player progress slider seeks within the current item when its duration is known. A change of item or queue invalidates a pending seek. Sleep timers in the queue use Music Assistant's own timer for the queue owner, so the timer can keep running when the dashboard closes. The listener can choose 15, 30 or 60 minutes or clear the timer.
- In the browser, open a tile's options to play it now, play it next or add it to the queue. Albums, playlists, artists and podcasts also list tracks or episodes. Back returns to the original list. An explicit song choice plays that song directly.
- An artist's options can switch between tracks and albums. Opening an album lists its tracks. Back returns to the same artist and page before returning to the original list.
- Play next and Add use the selected speaker's existing queue, or its group leader's queue. With shuffle off, Add places the selection at the end. The browser stays open. Errors appear on the card. A new choice cannot silently target a different room after a room change.
- Preview asks Music Assistant for a sample of the selected track and plays it on the kiosk's own audio output for at most 30 seconds at the current device volume. It never sends a command to a room or queue. Stop, another selection, leaving the browser, losing the visible card or stopping the plugin releases the preview. If the sample is unavailable, the browser says so and offers the regular track actions.

### Music from another room

- When the picked room is idle and independent, the player offers Join and Move here for the first compatible playing room. Rooms lists the other available sources. Leave the current group before joining a different one.
- Join adds the picked room to the other room's group, led by the speaker that leads it there. The music carries on without starting again, and the picked room plays it in step. No volume changes. A provider that plays in one place at a time still plays, because the group shares one stream.
- Move here hands the other room's queue to the picked room with Music Assistant's queue transfer. The songs, the place in the song and the play settings move. The other room stops and its queue is emptied. The destination must be independent. Leave or separate its temporary group first.
- While Music Assistant works, the player says Joining or Moving, for up to 15 seconds. A refusal shows Music Assistant's reason there for 10 seconds.
- A picked room that follows another speaker's group gets a button beside Music off that names that speaker, such as Leave Master Bedroom. It asks Music Assistant to ungroup the picked room only: it stops, and the room it followed plays on. With Everywhere picked, or in a room that leads a group, the button doesn't show. A refusal is logged and shows in the player for 10 seconds when the offer to join is back up.

### Volume

- Steps are 1% up to 10%, 2% up to 20% and 5% above. Quick taps add up into one change for each speaker.
- On Everywhere, the volume buttons and mute work on every room.
- In Rooms, a slider sets one speaker's level without unmuting it. Group volume changes only the members of the current group, preserving separate levels. The buttons use the existing step sizes. A speaker without a reported volume has no level controls.
- Preview has its own level, initially 100% of the kiosk media volume. Lowering this level affects only the sample. The setting lasts until the plugin restarts.
- The preview output can be Kiosk (the normal media route, initially selected) or DJ Preview. Save that choice on the kiosk. Changing it stops any sample and invalidates previous buttons. Never leave DJ mode automatically. A disconnected headset cannot turn the next Preview into a kiosk speaker request.
- DJ Preview requires Android 9 or later. On the first preview, show a native kiosk overlay to confirm one connected Bluetooth media output. Only offer A2DP or BLE headset sinks. Keep the choice for the current browser visit while the overlay monitors it. The user identifies the headphones because Android also reports some speakers as A2DP. Never pair, change system volume, reroute the system or use a Music Assistant player for a sample.
- Check that the selected output is still present before starting. Request it on the sample player, start muted and verify actual routing before applying the sample level. Monitor the route during playback and recheck before every level change. Stop and release on a noisy-output warning, device removal, missing or changed route, monitor failure, overlay dismissal, browser departure or shutdown. Cancel pending requests. Reconnection alone never resumes a sample. Report the failure and keep the queue controls available. See [ADR 0009](adr/0009-guard-dj-preview.md).

### Lists

- Discover shows Music Assistant recommendations and recently added music. Browse walks folders from connected providers. Both use the kiosk's Music Assistant connection, request content only when opened, support returning to the parent page and keep large results within the shared card budget. Choosing a playable result offers the same controls as a library item.
- The browser uses text for the options dots, favorite heart and playlist buttons so they remain identifiable even while icons load. Save on a song opens the playlist chooser. Edit on a playlist opens its track list for editing.
- Playlist editing is separate from queue editing. Add a chosen song to an editable playlist or create a new playlist. The editor lists the songs in order, supports changing their order where allowed and asks before removing a track. Recheck the exact entry before changing a position. Read-only lists stay playable. Reopen or refresh after a refused or uncertain write instead of silently repeating it.

- Favorites on both cards include playlists, artists, albums, stations and podcasts with a heart in Music Assistant, in that order and by name within each group. The browser offers Show more when the favorites run past the first page. The Music page takes the first covers that fit.
- The options for a song, album, artist, playlist, station, podcast or audiobook have a heart. Look up the library entry before offering a change. Add by URI and clear by library ID. A change refreshes the favorite lists. Songs and books have their own Favorites filters in Tracks and Audiobooks. On a refusal, show the reason and check the saved state again without repeating the write.
- Podcasts lists the shows in the Music Assistant library by name, with cover art and publisher when available. If the podcast request fails, the other lists and favorites still load.
- Tracks and Audiobooks fetch a page at a time only while browsing. They show the name and artist or author. Favorites and recently added filters apply to the current list. The listener can preview and queue individual songs. Tapping an audiobook sends the book to Music Assistant for playback and resume when supported.
- Search includes tracks, artists, albums, playlists, stations, podcasts and audiobooks. Narrowing the search to one category asks for up to 25 results of that kind. The browser shows a collection's tracks or episodes in pages of 12. Music Assistant 2.10 supplies the entire collection, while 2.11 can send one page at a time.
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

- A held volume button doesn't keep stepping, because a card can't tell when a finger lifts.
- The browser's tabs scroll away with the page, because Kiosk Satellite can't pin part of a view.
- Every playlist, artist, album and podcast is read each time the lists load. A very large library is untested.
