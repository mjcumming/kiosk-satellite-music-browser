# Testing kiosk-satellite-music-browser

## Levels

| Level | What it proves | Command | In CI |
|---|---|---|---|
| Static | The source compiles for the Android level the package is built for, and the card templates are the ones `tools/gen_card.py` writes | `python3 tools/test.py`, `python3 tools/build.py` | yes |
| Automated | The plugin's behavior against a pretend Music Assistant and Home Assistant: plays, groups, refusals, volume, rooms, lists, sizes | `python3 tools/test.py` | yes |
| Acceptance | The cards look right and play real music on a kiosk | manual, see checklist | no |

The automated test takes under a minute. It needs `javac`, and an Android platform for the stub classes the SDK compiles against. Set `JAVA_HOME` and `ANDROID_HOME` as needed.

## Run everything CI runs

```sh
python3 tools/test.py && python3 tools/build.py
```

## Acceptance checklist

Before a release that changes what a card shows or what a tap does, install the ZIP on a real kiosk and check what the change touches:

- [ ] With no settings, the Music page shows the speakers that are turned on in Music Assistant.
- [ ] A single room looks right, and so do more than four, with More….
- [ ] A playlist, an album, an artist, a genre, a station and a song found by search each play in the picked room.
- [ ] Everywhere joins the rooms, and its volume buttons and mute work on all of them.
- [ ] A play leaves the other rooms playing and every volume where it was.
- [ ] With music in one room and none in the picked room, the player offers it. Join plays it in step without starting it again, and Move here brings it over and stops the other room.
- [ ] A joined room shows Leave with the name of the room it follows, and it stops the joined room while that room plays on.
- [ ] A play that Music Assistant refuses shows the reason on the tile.
- [ ] The built-in skins, light and dark.
- [ ] A tall screen and a small one.
- [ ] A dock on the right, such as a timer.

To test without sound, set every speaker to volume 0. Mute isn't enough: the − and + buttons unmute.

To try another screen size on an Android kiosk, change the display size and put it back afterwards. Leave the density alone: Kiosk Satellite goes on giving the plugin the old one until it restarts, and the card's width comes out wrong.

```sh
adb shell wm size 720x1280
adb shell wm size reset
```

## Checked on a kiosk so far

On a 1280 by 800 Echo Show with Music Assistant 2.10.16 and 2.11.0, between 2026-12-15 and 2026-12-17:

- Picking rooms, play, pause, next, previous, mute, volume, the full-screen player and Music off.
- Every tab, scrolling, the letter buttons, Show more and search.
- A song, an artist, an album, playlists, genre buttons and Music Assistant's genres.
- Everywhere, a room taken out of a group, and a second room refused while a one-place provider played, with the other rooms carrying on.
- The Recent and Playlists choices for the Music page.
- With the display set to other sizes: 720 by 1280, 1280 by 720, 788 by 394 and 360 by 640.

Version 0.8.1 on 2026-12-17, on the same screen with Music Assistant 2.11.0, every speaker at volume 0 and the plays sent as plugin commands:

- Radio from an artist, a genre and a song. Each started within 3 to 13 seconds, and each queue held 25 songs by 19 to 24 artists. A playlist still played as the playlist, with its 100 songs.
- The other rooms stayed idle and every volume stayed where it was.
- A single room: the page shows no room buttons and the player takes their place.
- The four built-in skins, Default, Glass, Notebook and Wood, in dark on the screen with music playing, and in light as drawn by the dashboard editor's preview, which loads no covers. The light check found the white words on an empty player, fixed in 0.8.1.

Versions 0.9.0 and 0.10.0 on 2026-12-18 and 2026-12-19, with Music Assistant 2.11.0, a radio stream, the rooms in use at volume 0 and the buttons sent as plugin commands:

- Join played the picked room in step with the other room in about 2 seconds. Move here moved the stream and stopped the other room.
- Leave stopped the joined room within a few seconds while the other room played on. Join worked again afterwards.
- The offer and the Leave button draw correctly on the Echo Show and on a 1080 by 1920 portrait frame.

Both screens have been in daily use since, with no faults reported as of 2026-12-23.

Not covered yet: Join while a one-place provider such as Spotify plays; more than four rooms on a screen, which needs more speakers than that house has turned on; the light skins on a real screen with covers; saved stations; and a very large library.
