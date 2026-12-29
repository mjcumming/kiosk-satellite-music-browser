# Changelog

All notable changes are recorded here. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- Browse podcasts from your Music Assistant library and play a show with one tap. Podcasts with a heart also appear in Favorites on both cards.
- The browser offers Show more in Favorites so you can reach shows beyond the first 60 covers.
- Open a playlist, album, artist or podcast to choose a track or episode. Search also finds podcasts.
- Preview a song on the kiosk, play it now, play it next or add it to the room's queue.
- Choose Bluetooth headphones with DJ Preview. Samples start muted until the kiosk confirms the output. Losing the headset stops the sample and requires a fresh selection.
- Open the queue from either card to change tracks, skip forward or back, shuffle, repeat, rearrange or remove entries and clear the queue with confirmation.
- Choose a playing room to join or move from, add and remove speakers, and adjust each speaker or the whole group in Rooms.
- Browse tracks and audiobooks by name, date added or favorites. Open an artist's albums, filter search by category and save or remove favorites.
- Drag to seek, set a separate preview level and choose a sleep timer in the queue.
- Explore recommendations and recently added tracks in Discover. Browse folders from connected providers.
- Create playlists, save a song, remove a track with confirmation and reorder songs on supported providers.
- Select the kiosk's Sendspin player from Rooms, set a default room and optionally return to it after inactivity.
- Review and apply speaker tone controls and sound modes where Music Assistant offers them.

### Changed

- Music browser cards is now Music Assistant Dashboard Cards. The plugin ID, card keys and settings stay the same.
- Playing a new selection in a grouped room keeps the speakers together. Use Leave or Separate in Rooms to play independently.
- The plugin description and README explain how the cards follow the dashboard skin and how to move music between rooms.

### Fixed

- After a room or group change, a late tap on the previous queue's playback controls can no longer interrupt the new room.
- The browser shows **Save** on songs and **Edit** on playlists. The options button and favorite heart remain recognizable on kiosks that show empty circles for some icons.

## [0.10.1] - 2026-12-25

### Changed

- A new icon that says music.
- The README says how the cards differ from the Music Library and from other music plugins.

## [0.10.0] - 2026-12-23

The first public release.

### Added

- An icon for Community Plugins and Browse plugins.
- Join and Move here on the Music page. While the picked room plays nothing and another room plays music, the player offers to join that music in step or to move it to the picked room.
- A Leave button on the Music page, for a picked room that follows another room's group. It stops that room only.

### Fixed

- In a light skin, the room, its volume and the previous, play and next buttons could not be read on the player while no cover showed. They were white on a light card. They now take the skin's text colour when there is no cover.

### Changed

- Radio from an artist, a genre or a song is asked for as a Music Assistant radio playlist. The `radio_mode` option used before is deprecated in Music Assistant 2.11.
- The plugin's display name is "Music browser cards". Its ID stays `music-browser`.
- The plugin has its own repository, with releases built by GitHub Actions.

## Before the first release

These versions were local builds, tried on one kiosk.

- **0.7.1** (2026-12-17): the player's hint says "Tap a cover to start".
- **0.7.0** (2026-12-17): the Music page can show favorites, recently played items or playlists beside the player.
- **0.6.0** (2026-12-16): the cards find their own width and lay themselves out for the screen. The size settings are gone, apart from an optional height and number of columns.
- **0.5.0** (2026-12-16): the rooms come from Music Assistant's players. Nothing of one house is built in. Optional plugin settings choose the rooms, the Everywhere button, what Music off runs and a dropdown that shares the picked room.
- **0.4.0** (2026-12-16): a play never stops another room and never changes a volume. The plugin plays through Music Assistant only. Layout for a tall screen.
- **0.3.2** (2026-12-16): fixed a failed play that could say Playing, favorites and empty tabs that went on saying Loading, quick volume taps on Everywhere that passed Kiosk Satellite's limit on requests, and a long list that passed the size a plugin may publish.
- **0.3.1** (2026-12-16): the last tap wins while music is starting. The top of the cover is darker so the room and volume can be read. A failed play shows its reason on wide tiles too. The plugin waits up to two minutes for a slow start.
- **0.3.0** (2026-12-16): the Music page card, with a cover player, rooms, Everywhere and favorites.
- **0.2.1** (2026-12-15): the Music browser card, with favorites, playlists, radio, artists, albums and search. It asked for a second tap to play.
