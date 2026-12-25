![Music browser cards: music as a page of your dashboard](docs/images/logo.png)

# Music browser cards for Kiosk Satellite

Two cards for the native dashboards of [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) that play music from [Music Assistant](https://www.music-assistant.io/):

- The **Music page** has a cover player, your rooms and your favorites.
- The **Music browser** has playlists, radio, artists, albums and search.

The dashboard draws both in its own skin, so they sit in a view beside your other cards and look like them. They find your speakers in Music Assistant, fit themselves to the screen and play with one tap.

![The Music page on a 1280 by 800 screen](docs/images/music-page.png)

![The Artists tab of the Music browser on the same screen](docs/images/music-browser.jpg)

On a portrait screen the player goes on top and the covers below:

<img src="docs/images/music-page-portrait.jpg" alt="The Music page on a 1080 by 1920 portrait screen" width="360">

The cards are in daily use on an Echo Show 8 in landscape and a 15.6" ApoloSign frame in portrait. The layout has also been checked at sizes down to 360 by 640.

## Why another music plugin?

These cards are for picking a room and starting music with one tap, on a page that looks like the rest of your dashboard. They leave out what the others already do well:

| | Best for |
|---|---|
| Music browser cards | A music page in your dashboard's own skin, with all your rooms on it. A tap on a cover plays it, and music can join or move between rooms |
| [Music Library](https://kiosksatellite.com/docs/music-library/), built into Kiosk Satellite | Looking through a whole library on the full screen, from Music Assistant, Home Assistant or Sonos |
| [Music Assistant plugin](https://github.com/mark-andrew/kiosk-satellite-music-assistant) | Full control on a screen of its own: albums and their tracks, the queue, podcasts, audiobooks and playing on the kiosk itself |
| [Music Shelf](https://github.com/fluidman/kiosk-satellite-music-shelf) | Albums and playlists as CDs and cassettes on a shelf, for the player in the kiosk's room |

There are two cards because they do two jobs. The Music page stays up for everyday use, and the Music browser is where you go to find something else.

## What you need

- Kiosk Satellite 2026.12.18 or later, with a native dashboard.
- Music Assistant 2.10 or later, connected under **Settings > Media Player > Music Assistant** in Kiosk Satellite. The cards are tested on Music Assistant 2.11.
- A Music Assistant account for the kiosk that may control players. From Music Assistant 2.11 a guest account may not.

## Installation

### Community Plugins (Recommended)

Music browser cards is listed in [Community Plugins](https://kiosksatellite.com/plugins/). Use the button below to open it in your Kiosk Satellite and install it.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=mjcumming/kiosk-satellite-music-browser)

Or search for `Music browser cards` in **Settings > Plugin Manager > Browse plugins** in Kiosk Satellite.

### Manual

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/mjcumming/kiosk-satellite-music-browser` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

## Add the cards to a dashboard

1. In the dashboard editor, add the **Music page** card to a view, such as `music`. Give the card the view to itself: it fills the page.
2. Add the **Music browser** card to a second view, such as `browse`.
3. In the Music page card, set **Page the Browse tile opens** to the second view: `browse`.
4. In the Music browser card, set **Page to open after a play** to the link of the first view, such as `ks://dashboard/home/music`.

With no other settings, the Music page shows every speaker that is turned on in Music Assistant.

If you write the dashboard in YAML, give each card the full width. Without `grid_options` the right half of the tiles is drawn but ignores taps.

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

## The Music page

- The player shows the cover, the room and its volume as a number, mute, − and +, the song and how far it is, and previous, play and next. It follows the picked room only.
- A tap on the cover opens Kiosk Satellite's full-screen Now Playing, with the queue, lyrics, a heart, shuffle and repeat.
- Volume steps are 1% up to 10%, 2% up to 20% and 5% above that. Quick taps add up.
- Picking a room shows it, and your next choice plays there alone. An icon marks each room where music is playing.
- **Everywhere** joins all the rooms when you choose something, and its volume buttons and mute work on all of them. It shows when Music Assistant says at least two of the rooms can play together. The page forgets Everywhere when you pick a room, when the plugin restarts, or after half an hour away from the cards.
- When the picked room plays nothing and another room plays music, the player says so, with two buttons. **Join** plays that music here too, in step, without starting it again. **Move here** brings it here and stops the other room. Volumes stay as they are. A room that joined another gets a **Leave** button naming that room, which takes it out again while the other room plays on.
- With more than four room buttons, the fourth becomes **More…**, which lists the rest.
- **Music off** stops the rooms on the page, or runs the action you chose in the settings.
- The covers beside the player are your favorites: what has a heart in Music Assistant, without single songs. The page shows as many as fit, 11 on a 1280 by 800 screen, and a **Browse** tile. It can show what was played recently, or your playlists, in their place.
- While a dock such as a timer takes the right side of the screen, the page shows two columns of covers.

## The Music browser

| Tab | Shows | A tap plays |
|---|---|---|
| Favorites | What has a heart in Music Assistant | The same; an artist plays as radio |
| Playlists | Recent ones, then all | The playlist |
| Radio | Your own genre buttons, saved stations and Music Assistant's genres | The genre's playlist, the station, or music of that genre |
| Artists | Recent ones, then all | Radio based on the artist |
| Albums | Recent ones, then all | The album from its first song |
| Search | Artists, songs, albums, playlists and stations | The same; a song carries on with similar music |

- The header names the picked room. Tap it to go back to the Music page and change it.
- Long lists have letter buttons. They show 60 tiles, then **Show more**, up to 240.
- The lists load again when the page opens after a play, or when they are more than five minutes old.

## What a tap does

- One tap plays, also while something else is playing. The tile shows Starting, then Playing, or Didn't start with the reason.
- A play never stops another room and never changes a volume. Only Everywhere and Move here change another room. The plugin takes the picked room out of a group or joins the rooms for Everywhere, then asks Music Assistant to play.
- The last tap wins: choosing something else while music is starting replaces it.
- The plugin knows nothing about Spotify or any other music provider. When a provider can't play, the tile shows Music Assistant's own words. A provider that plays in one place at a time, as Spotify does, is refused in a second room until you pause the first or choose Music off.
- Music Assistant can take a minute to start some music. The plugin watches for up to two minutes while Music Assistant is still working, and says Didn't start about half a minute after it goes quiet.
- Once music starts from the browser, the kiosk goes back to the page you set.

## Settings

All settings are optional.

### Plugin settings

These apply to both cards. Find them under **Settings > Plugin Manager > Music browser cards**.

| Setting | Default | |
|---|---|---|
| Rooms | Every speaker that is turned on and not hidden in Music Assistant | Which speakers to show, in which order, and a shorter name for each if you want one |
| Everywhere button | On | Shows the Everywhere button |
| Music off runs | Stops the rooms on the page | A Home Assistant action, such as a script that also stops other speakers |
| Dropdown that shares the picked room | None | A Home Assistant dropdown helper that follows the picked room and can change it, for other screens and automations. Its options are Music Assistant speakers or room names |

To take a speaker off the page without the Rooms setting, turn it off in Music Assistant under **Settings > Players**.

### Music page card

| Setting | YAML key | Default | |
|---|---|---|---|
| Covers beside the player | `show` | `favorites` | `favorites`, `recent` or `playlists`. Each list holds up to 20 |
| Page the Browse tile opens | `browse` | None | The view with the Music browser card |
| Height, if not the screen's | `height` | The screen's height less 95 | For a dashboard with much higher or lower bars at the top and bottom |

### Music browser card

| Setting | YAML key | Default | |
|---|---|---|---|
| Tiles across, if not automatic | `columns` | 3 to 6, by width | 2 to 8. Genres and search results use about 60% of it |
| Show a Recent row | `recent` | On | The row of recently played items on the Playlists, Artists and Albums tabs |
| Genre buttons | `genres` | None | Home Assistant text helpers, one for each button |
| Page to open after a play | `home` | None | Also opened by a tap on the room's name |

A genre button's text helper holds `Name | subtitle | playlist`, such as `Dinner | Quiet jazz | Jazz for Dinner`. The button plays the playlist of that name from your library, or else the best match Music Assistant finds.

## Where your data goes

The plugin talks to Music Assistant and Home Assistant through Kiosk Satellite's own connections and never receives their tokens. It makes no network connection of its own. On the kiosk it keeps one small file, which holds the room picked last.

From Home Assistant it reads the genre helpers and the dropdown you chose, sets that dropdown, and runs the Music off action. It uses nothing else there.

## Limitations

- A tap on a tile plays it. The cards don't open an album or an artist to show what is inside.
- Holding a volume button doesn't keep stepping, because a card can't tell when the finger lifts.
- The browser's tabs scroll away with the page, because Kiosk Satellite can't pin part of a view.
- Each time the lists load, the plugin reads every playlist, artist and album. A very large library is untested.
- The dashboard editor draws a card in a narrower space than the dashboard does, so a card can look too wide there.

## Build and test

You need Python 3, JDK 17 or newer and an Android SDK with a platform and build-tools. Set `JAVA_HOME` and `ANDROID_HOME` as needed.

```sh
python3 tools/test.py
python3 tools/build.py
```

The build writes `dist/music-browser-<version>.zip`. [docs/testing.md](docs/testing.md) says what the tests cover and what to check on a kiosk before a release. [docs/spec.md](docs/spec.md) describes how the plugin works.

## License

[MIT](LICENSE). The SDK in `sdk/` and the build tool come from the [Kiosk Satellite plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins) under Apache-2.0; see [NOTICE](NOTICE).
