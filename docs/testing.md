# Testing kiosk-satellite-music-browser

## Levels

| Level | What it proves | Command | In CI |
|---|---|---|---|
| Static | The source compiles for the Android level the package is built for, and the card templates are the ones `tools/gen_card.py` writes | `python3 tools/test.py`, `python3 tools/build.py` | yes |
| Automated | The plugin's behavior against a pretend Music Assistant and Home Assistant: plays, groups, refusals, volume, rooms, lists, sizes | `python3 tools/test.py` | yes |
| Acceptance | The cards look right and play real music on a kiosk | manual, see checklist | no |

The automated test needs `javac` and an Android platform for the stub classes the SDK compiles against. Set `JAVA_HOME` and `ANDROID_HOME` as needed.

## Run everything CI runs

```sh
python3 tools/test.py && python3 tools/build.py
```

## Acceptance checklist

Before a release that changes what a card shows or what a tap does, install the ZIP on a real kiosk and check what the change touches:

- [ ] With no settings, the Music page shows the available, enabled speakers visible to the kiosk in Music Assistant.
- [ ] A single room looks right, and so do more than four, with More….
- [ ] Rooms lists every configured speaker across pages. Pick an idle speaker and join the second of two playing rooms. Play a new selection and verify the group stays together.
- [ ] Try adding a compatible speaker, removing a follower and cancelling Separate. Check the group controls and individual levels on a test system. A permanent group offers no Leave or Separate.
- [ ] Open Tracks and Audiobooks, page forward and back, check Newest and Favorites, filter a search, and open an artist's album. Back restores the original page.
- [ ] Check recently added songs and open a recommendation in Discover. Enter nested provider folders in Browse. Try Back, Refresh and Next, then reopen the original selection.
- [ ] On a test library, create a playlist, add a track, move it if supported, cancel removal and then confirm it. Try a read-only list and change a track from another client before removing it. Check that the queue stays unchanged.
- [ ] Assign the local Sendspin receiver, select This kiosk and join and leave another speaker. Check default room startup, idle return, paused playback and an unavailable receiver.
- [ ] On a test speaker, stage sound changes, cancel them, then Apply and reload. Check another room keeps its own settings and a speaker without tone controls reports that limitation.
- [ ] Save and remove a favorite on a test account. Check the provider and library state, both cards and the reason shown with a read-only account.
- [ ] A playlist, an album, an artist, a genre, a station and a song found by search each play in the picked room.
- [ ] Podcasts lists shows with and without a heart. A favorite podcast appears in the browser's Favorites and on the Music page when it fits. A tap in either place plays in the picked room and Music Assistant resumes an unfinished episode.
- [ ] On a narrow card, the Podcasts and Search buttons fit and accept taps. On a wide card the room name still fits beside the tabs.
- [ ] Open a playlist's options. Preview a track, then stop it. Neither the current queue item nor any room's volume changes. A preview also ends on leaving the browser.
- [ ] Select DJ Preview with no headphones connected. Check that it stays selected and the kiosk plays nothing. Connect Bluetooth headphones and verify that the picker shows the correct name. Check the output route with a silent sample.
- [ ] Disconnect during loading and again during playback. Verify the sample stops, the room queues and levels stay unchanged and reconnecting does nothing until you tap Preview and select the headset again. Dismiss the headset overlay and check the same behavior. Restart the plugin and verify that DJ Preview still requires a headset.
- [ ] Play next and Add put the chosen track into the correct queue. Play starts just that track. A joined room shows the leader's queue.
- [ ] Lower preview volume without changing a speaker or system volume. Drag the progress slider on a seekable track, set a sleep timer, close and reopen the queue and clear the timer.
- [ ] Page through a test queue, move and remove upcoming entries, try shuffle, repeat and both skip buttons. Cancel Clear and check the queue still has the same items.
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

On 2026-12-28 a 1080 × 1920 portrait kiosk running Android 16 and Kiosk Satellite 2026.12.36 rendered the queue, Rooms and browser in its offscreen dashboard editor. Some icons initially appeared as empty circles. The 0.14.2 build showed a readable favorite heart and separate Save and Edit buttons. The playlist chooser opened without saving a song. The editor can omit covers and draw the rightmost tab too wide for its preview.

An isolated 0.14.2 build supplied fictional songs, two simulated playing rooms and a simulated Bluetooth headset to the same card. At a preview level of 28% it showed the sample playing, then stopped after a disconnect and late reconnect. The queue still named Patio and the player still showed Open Windows. The [listening guide](listening.md#preview-and-queue-a-song) shows both states. No audio played. The kiosk stayed asleep throughout the captures. The original 0.10.0 ZIP, its checksum and saved settings matched after restoration.

On 2026-12-28 an Echo Show 8 ran a temporary 0.14.0 build with two simulated playing rooms and a simulated Bluetooth headset. The browser showed DJ Preview playing, then stopped on headset loss. A late reconnect callback left it stopped. Neither room received a command. This test produced no audio and did not exercise Android's physical Bluetooth routing. The original 0.11.0 ZIP and settings were restored.

On 2026-12-28 the Echo Show 8 ran the 0.13.0 development ZIP against Music Assistant 2.11.2. The remote editor displayed Discover recommendations, five provider folders, a nested folder and its parent, a playlist editor with reordering enabled, Rooms and Sound. After compacting the rows, twelve playlist entries and their controls took about 900 dp of card height. The connected speakers exposed no supported equalizer controls.

A separate temporary build ran on the Echo Show with a simulated Music Assistant connection. Two simulated rooms were playing different items. Android played a silent in-memory sample at zero preview level, both before and after joining a simulated room. Leaving the group kept the two independent sessions running. The simulated playlist accepted an addition and the simulated speaker retained its bass setting after Apply and Reload. The original development ZIP and settings were restored. All five live players were idle. Their levels, group membership, queue positions and the order of 239 queue entries matched before and after testing.

On 2026-12-28 an Echo Show 8 ran the 0.11.0 development ZIP with Kiosk Satellite 2026.12.40 and Music Assistant 2.11.2. The remote dashboard editor rendered the player, browser, a multi-page queue, podcasts, an episode list and a playlist with track controls. The installed settings matched the previous ZIP.

A temporary diagnostic build supplied a silent track to the same Preview action, set the local sample's volume to zero and reported Android's playback position. Music Assistant served the sample. Playback advanced and ended after 30 seconds. Stopping a second preview early also worked. The idle players kept their volumes, groups, queue positions and queue contents. The original development ZIP was restored after the check.

The automated test covers a playing group and an independent room. A live check with another room already playing, audible output and queue edits remain unverified.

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

Physical Bluetooth disconnect timing still needs a hardware test. Other open checks include joining during single-stream playback, more than four visible rooms, light skins with cover art, saved stations and a very large library.
