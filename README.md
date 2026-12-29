<img src="assets/icon.png" alt="" align="right" width="96">

# Music Assistant Dashboard Cards for Kiosk Satellite

Browse your [Music Assistant](https://www.music-assistant.io/) library, choose which speakers play together and manage the queue from a [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) native dashboard. Both cards follow your dashboard's skin, including its fonts and light or dark colors.

[Install](#installation) · [Add the cards](#add-the-cards-to-a-dashboard) · [Choose a skin](#choose-a-skin) · [Listening guide](docs/listening.md) · [Settings](docs/reference.md) · [Limitations](docs/reference.md#limitations)

![The Music page in landscape with album art, room controls and favorite covers](docs/images/music-page.png)

The **Music page** puts the player, room buttons and favorites on one screen. Open the **Music browser** to find a song, explore providers and recommendations, or pick a podcast episode or audiobook.

## Preview a request before you queue it

With **DJ Preview**, you can listen to a sample on Bluetooth headphones while the room keeps playing. Open a song with **•••**, select **DJ Preview**, lower the preview level and tap **Preview**. Confirm your headphones by name. Use **Play next** to put the song near the front, **Add** to queue it or **Save** to keep it in a playlist.

| Choose a song on a portrait panel | Manage the queue on an Echo Show |
|---|---|
| ![Song options on a portrait kiosk with separate output, preview and queue controls](docs/images/song-options.jpg) | ![A landscape queue showing the current track, upcoming songs, reorder controls and sleep timer](docs/images/queue.jpg) |

If the headset disconnects, DJ Preview stops the sample and waits for you to choose headphones again. See [the headset setup and disconnect screenshots](docs/listening.md#preview-and-queue-a-song) and [Android routing limits](docs/reference.md#limitations).

## Take the music with you

If the kitchen is playing and you're heading outside, select the patio. **Join** keeps both rooms playing in sync. **Move here** transfers the queue and your place in the song to the patio and stops the kitchen. Open **Rooms** to pick a different source, adjust individual levels or leave a group.

[Group speakers](docs/listening.md#choose-which-rooms-play-together) · [Play full songs on the kiosk](docs/listening.md#play-on-the-kiosk) · [Edit playlists](docs/listening.md#edit-a-playlist) · [Manage the queue](docs/listening.md#manage-the-queue)

## What you need

- Kiosk Satellite 2026.12.18 or later, with a native dashboard.
- Music Assistant 2.10 or later, connected under **Settings > Media Player > Music Assistant** in Kiosk Satellite. The cards are tested on Music Assistant 2.11.
- A Music Assistant account with permission to control players. If you use a guest account, check its permissions.
- For DJ Preview, Android 9 or later, Bluetooth headphones connected to the kiosk and permission for the plugin to show a headset picker.

## Installation

Community Plugins and the GitHub installer use the latest published release. This branch includes features still in development. To try them before release, use a [test ZIP](#install-a-test-build).

### Community Plugins

Open the [Community Plugins](https://kiosksatellite.com/plugins/) listing on your kiosk to install the latest release.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=mjcumming/kiosk-satellite-music-browser)

You can also look for the plugin under **Settings > Plugin Manager > Browse plugins**.

### Install from GitHub

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/mjcumming/kiosk-satellite-music-browser` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

### Install a test build

Use **Settings > Plugin Manager > Developer Tools > Install from ZIP** and select a ZIP from a trusted [local build](#build-and-test). Use a test kiosk if possible. Switching from a ZIP installation to GitHub requires uninstalling the plugin, which deletes its saved settings. Record your room choices and other settings first.

## Add the cards to a dashboard

1. In the dashboard editor, add the **Music page** card to a view, such as `music`. Give the card the full view.
2. Add the **Music browser** card to a second view, such as `browse`.
3. In the Music page card, set **Page the Browse tile opens** to the path of the second view, such as `browse`.
4. In the Music browser card, set **Page to open after a play** to the link of the first view, such as `ks://dashboard/home/music`.

The cards use the Music Assistant connection already on your kiosk and discover your speakers automatically. You can rename or reorder rooms in [Settings](docs/reference.md#plugin-settings). Home Assistant helpers are optional.

If you use YAML, put each example in its own view and replace `home` in the link with your dashboard path. Give each card all 12 columns so the full tile responds to taps.

```yaml
- type: plugin:music-browser/music
  browse: browse
  grid_options:
    columns: 12
```

```yaml
- type: plugin:music-browser/browser
  home: ks://dashboard/home/music
  grid_options:
    columns: 12
```

Open the Music page, choose a room and tap **Browse**. Open **•••** on a song to check that the correct room appears beside **Queue** without starting playback.

## Choose a skin

Both cards are native to Kiosk Satellite. Choose a skin under **Settings > Native Dashboards > User Interface > Skin**. The player and browser pick up the dashboard's font and colors in light and dark mode. Change the skin once and both cards follow. A dark gradient keeps the controls legible over bright cover art.

The same cards fit a landscape Echo Show and a portrait wall panel. On a tall screen the player sits above your favorites. When a timer dock takes up space, the covers rearrange to fit.

<img src="docs/images/music-page-portrait.jpg" alt="The portrait Music page with the player above the room buttons and favorites" width="300">

## Compare music options for Kiosk Satellite

| Option | Choose it when you want to… |
|---|---|
| Music Assistant Dashboard Cards | Browse providers, preview songs on headphones, edit a playlist or queue and control rooms in your dashboard's skin |
| [Music Library](https://kiosksatellite.com/docs/music-library/), built into Kiosk Satellite | Switch between Music Assistant, Home Assistant and Sonos, or drag tracks to reorder them |
| [Music Assistant plugin](https://github.com/mark-andrew/kiosk-satellite-music-assistant) | Use a dedicated player with its own receiver, lyrics view and hardware volume settings |
| [Music Shelf](https://github.com/fluidman/kiosk-satellite-music-shelf) | Flip through albums as CDs, playlists as cassettes, audiobooks as books and podcasts as magazines |

## Build and test

Use Python 3.10 or newer. The build workflow uses JDK 21 and Android SDK Platform 35 with Build Tools 35.0.0. Set `JAVA_HOME` and `ANDROID_HOME` to your installations.

```sh
python3 tools/test.py
python3 tools/build.py --android-platform 35
```

The build writes `dist/music-browser-<version>.zip` and its SHA-256 checksum. See the [testing checklist](docs/testing.md) and [design specification](docs/spec.md).

## License

[MIT](LICENSE). The SDK and build tools come from the [Kiosk Satellite plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins) under Apache-2.0. See [NOTICE](NOTICE).
