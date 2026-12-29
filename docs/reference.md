# Card settings and playback limits

[Installation](../README.md#installation) · [Listening guide](listening.md) · [Browser tabs](#browser-tabs) · [Data and privacy](#where-your-data-goes) · [Limitations](#limitations)

## Settings

All settings are optional.

### Plugin settings

These apply to both cards. Find them under **Settings > Plugin Manager > Music Assistant Dashboard Cards**.

| Setting | Default | Use |
|---|---|---|
| Rooms | All available, enabled speakers visible to the kiosk | Which speakers to show, in which order, and a shorter name for each if you want one |
| This kiosk’s Sendspin player | None | Adds a shortcut to [play on the kiosk](listening.md#play-on-the-kiosk) |
| DJ Preview | Off | Require a Bluetooth device for samples. You can also change this from a song's options |
| Default room | Last room used | Selects an available room at startup. A shared dropdown takes priority over the default and idle timer |
| Return to default after idle time | 0 seconds, off | Returns the controls to the default room after the current room is idle and the controls are unused. Paused music keeps the room selected. The timer leaves music and groups alone |
| Everywhere button | On | Offer the largest set of compatible speakers when at least two can play together |
| Music off runs | Stops the rooms on the page | A Home Assistant action, such as a script that also stops other speakers |
| Dropdown that shares the picked room | None | A Home Assistant dropdown helper that follows the picked room and can change it, for other screens and automations. Its options are Music Assistant speakers or room names |

To hide a speaker from these cards alone, add the speakers you want to **Rooms** and leave the others out. The configured Sendspin player also appears whenever it's available.

### Music page card

| Setting | YAML key | Default | Use |
|---|---|---|---|
| Covers beside the player | `show` | `favorites` | `favorites`, `recent` or `playlists`. Each list holds up to 20 |
| Page the Browse tile opens | `browse` | None | The view with the Music browser card |
| Height, if not the screen's | `height` | The screen's height less 95 | For a dashboard with much higher or lower bars at the top and bottom |

### Music browser card

| Setting | YAML key | Default | Use |
|---|---|---|---|
| Tiles across, if not automatic | `columns` | 3 to 6, by width | 2 to 8. Genres and search results use about 60% of it |
| Show a Recent row | `recent` | On | The row of recently played items on the Playlists, Artists and Albums tabs |
| Genre buttons | `genres` | None | Home Assistant text helpers, one for each button |
| Page to open after a play | `home` | None | Also opened by a tap on the room's name |

A genre button's text helper holds `Name | subtitle | playlist`, such as `Dinner | Quiet jazz | Jazz for Dinner`. The button plays the playlist of that name from your library, or else the best match Music Assistant finds.

## Browser tabs

| Section | Shows | What a tap does |
|---|---|---|
| Favorites | Your favorite playlists, artists, albums, stations and podcasts | The selected favorite, with radio for artists |
| Discover | Recently added tracks and recommendations from Music Assistant | Opens a recommendation folder or plays a selection |
| Browse | Folders and items from connected providers | Opens a folder or plays a selection |
| Playlists | Recent ones, then all | The playlist |
| Radio | Your own genre buttons, saved stations and Music Assistant's genres | The genre's playlist, the station, or music of that genre |
| Artists | Recent ones, then all | Radio based on the artist |
| Albums | Recent ones, then all | The album from its first song |
| Tracks | Songs in your Music Assistant library | The song followed by similar music |
| Podcasts | Shows in your library, with cover art and publisher when available | Music Assistant chooses the episode and resumes from your saved position when available |
| Audiobooks | Books and authors | The book, with resume when the provider supports it |
| Search | Results across your music, podcasts and audiobooks | The selected result, with similar music after a song |

The browser refreshes its lists when you return after playing a selection or when the lists are over five minutes old. The tile shows **Starting** while the card waits for Music Assistant to confirm playback. If playback fails, the tile shows **Didn't start** and the reason.

## Where your data goes

The cards use Kiosk Satellite's connections to Music Assistant and Home Assistant. They never receive your account tokens. For a preview, the kiosk's audio player streams a sample from a temporary Music Assistant address or a provider's HTTPS address supplied by Music Assistant. The kiosk remembers the last room you picked and whether DJ Preview is on. The plugin keeps the headset name and identifier on the kiosk only for the current session.

From Home Assistant it reads the genre helpers and the dropdown you chose, sets that dropdown, and runs the Music off action. It uses nothing else there.

## Limitations

- Full playback on the kiosk requires its Sendspin player to be online. Following another player in Kiosk Satellite can take the receiver offline. Choosing a room in the cards changes the cards' target independently of Kiosk Satellite's Now Playing view.
- Sound shows the controls a player exposes to Music Assistant. Some speakers expose none. The cards leave server DSP presets alone. If only some changes succeed, reload before trying again.
- Playlist changes require write access and an editable library playlist. Reordering needs Music Assistant 2.11 and a provider that supports moving tracks. If Music Assistant accepts a request without confirming completion, check the playlist before submitting it again.
- If the provider has no separate sample, Music Assistant may need an available stream to make one. A busy account or an unreachable sample can make Preview unavailable. You can still play or queue the track.
- DJ Preview requires Android 9 or later and Kiosk Satellite's overlay capability. Android can list Bluetooth speakers alongside headphones. Check the device name before selecting it.
- DJ Preview never requests speaker playback. If Android reroutes audio before it delivers a [disconnect warning](https://developer.android.com/reference/android/media/AudioManager#ACTION_AUDIO_BECOMING_NOISY), you might hear a brief sound from the kiosk before the plugin can mute the sample.
- Music Assistant can lock a track it has already buffered. Some streams don't support skipping or seeking.
- Music Assistant 2.10 returns entire track and episode lists. Large responses can exceed Kiosk Satellite's limit. With 2.11 the cards request one page at a time.
- The main Favorites list includes up to 40 items of each kind. Songs and books have separate Favorites filters under Tracks and Audiobooks. Saving a favorite may add the item to your library and sync to the provider. It requires library write access in Music Assistant.
- The browser can show up to 240 covers at once, or fewer if it reaches Kiosk Satellite's data limit. Tracks and Audiobooks load 24 items at a time.
- Holding a volume button doesn't keep stepping, because a card can't tell when the finger lifts.
- The browser's tabs scroll away with the page, because Kiosk Satellite can't pin part of a view.
- Each time the lists load, the plugin reads every playlist, artist, album and podcast. A very large library is untested.
- The dashboard editor can draw cards in a narrower space and omit cover art. Check the dashboard itself before adjusting the column count.
