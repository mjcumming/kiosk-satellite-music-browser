# Listening with Music Assistant Dashboard Cards

[Find music](#find-music) · [DJ Preview](#preview-and-queue-a-song) · [Queue](#manage-the-queue) · [Playlists](#edit-a-playlist) · [Rooms](#choose-which-rooms-play-together) · [Kiosk playback](#play-on-the-kiosk)

## Find music

Choose a room on the **Music page**. The room name tells you where playback will start. If it says **Group**, the speakers share a queue. Tap **Browse** for the Music browser.

**Tap a cover to start playback.** If you want to look first, tap **•••** or hold the cover. Open an album or playlist to see its songs, a podcast to pick an episode, or an artist to explore **Tracks** and **Albums**. Tap the heart in the options to change a favorite.

- Use **Search** for a request. Pick a category to see up to 25 matching items of that kind.
- Use **Discover** for recommendations or **Browse** to open folders from your connected providers. **Back** returns to the previous folder.
- In **Tracks** and **Audiobooks**, choose **All**, **Newest** or **Favorites**. Use **Previous** and **Next** to turn the page.

A cover tap on a song starts radio with similar music. For just that song, open its options and choose **Play**. See [what each browser tab plays](reference.md#browser-tabs).

## Preview and queue a song

Suppose the patio is playing *Open Windows* and someone asks for *Midnight Ferry*. You can check the song on headphones and decide where it goes in the patio queue.

1. Connect your Bluetooth headphones to the kiosk in Android. Open the song or playlist with **•••**.
2. Check the room beside **Queue**. Choose **DJ Preview** under **Preview output**. The default **Kiosk** option uses Android's normal media output, which may be the built-in speaker.
3. Lower the **Preview** slider before listening. It starts at 100% of the device's media volume after each plugin restart. Changing it affects only samples.
4. Tap **Preview** on the song row. Select your headphones by name when prompted. The sample starts muted until the plugin verifies the output. Listen for up to 30 seconds or tap **Stop**.

| While listening | After a simulated disconnect |
|---|---|
| ![Midnight Ferry playing over DJ Preview at 28 percent while the Patio plays Open Windows](images/dj-preview.jpg) | ![The sample is stopped, DJ Preview stays selected and the same Patio track remains in the player](images/dj-disconnected.jpg) |

The portrait kiosk shows a simulated headset and rooms. The top row controls the room. The **Stop** button on the song row ends only the sample.

The headset name stays at the top of the kiosk during a real session. Tap **×** there to end the session or switch headphones. If you see **Stopped · Check Bluetooth headphones**, reconnect, tap **Preview** and select the headset again. Reconnecting alone won't restart a song. The kiosk remembers the output mode across restarts and asks you to select the headset again.

DJ Preview requires Android 9 or later. Check the [Bluetooth and provider limits](reference.md#limitations) before relying on headphones for private listening. You can still queue the song if a sample is unavailable.

### Choose what happens next

| Tap on the song row | Result |
|---|---|
| **Play next** | Places the song after the current track and anything Music Assistant has already buffered. |
| **Add** | Adds it to the selected queue. With shuffle off, it goes at the end. |
| **Save** | Opens the playlist chooser. The room's queue stays as it was. |
| **Play** | Replaces the queue and starts that song now. |

**Play next** and **Add** leave the browser open for more requests. Both use the group leader's queue when speakers are together. A preview ends when you choose another song, open the queue or leave the browser.

## Manage the queue

Open **Queue** from either card. Check the speaker name under the heading. The highlighted entry is the current item. The player buttons change playback, while the arrows beside the page numbers move through eight entries at a time. Refresh returns to the current song.

| Landscape Echo Show | Portrait wall panel |
|---|---|
| ![Queue in a wide layout with transport controls and upcoming tracks](images/queue.jpg) | ![The same queue on a portrait kiosk with the current song highlighted](images/queue-portrait.jpg) |

- Tap an entry's title to start it. **Next** beside an upcoming song moves it to the first available position. Use the up and down arrows to move it one place or the trash icon to remove it.
- Skip back 15 seconds or forward 30 seconds. **Shuffle** changes the order. **Repeat** cycles through all tracks, one track and off.
- If **Sleep** appears, choose 15, 30 or 60 minutes to stop the room or group later. Music Assistant keeps the timer running after you leave the page. Tap **Off** to cancel it.
- **Clear** asks for confirmation before emptying the queue and stopping playback. The back arrow closes the queue without stopping the music.

## Edit a playlist

Tap **Save** beside a song. Choose **Add** beside an editable playlist or **Create and add** to name a new one. This saves the song for another day without changing what's playing.

<img src="images/save-song.jpg" alt="Add Midnight Ferry to Garden party or create a new playlist" width="440">

To change the order, open **•••** on a playlist and tap **Edit** beside its name. Move songs with the arrows. **Remove** asks for confirmation. If someone else has edited the playlist, tap **Refresh** before changing a position.

<details>
<summary>See the playlist editor on the Echo Show</summary>

![Playlist editor with arrows to move songs and a Remove button on each row](images/playlist.jpg)

</details>

## Choose which rooms play together

Tap **Rooms** on the Music page and select the room you want to control. This selects its player and queue without starting music. If the kitchen is playing and you want to hear it on the patio, either of these paths works.

| Selected room | Tap | What happens |
|---|---|---|
| Kitchen | **Add** on the Patio row | Patio joins the kitchen. Both play in sync. |
| Patio | **Join** on the Kitchen row | Patio joins the kitchen. Both play in sync. |
| Patio | **Move here** on the Kitchen row | The queue and playback position move to the patio. The kitchen stops. Confirm the transfer in Rooms. |

An idle room also offers **Join** and **Move here** on the player when another compatible room is playing. Open **Rooms** to pick a different source.

![The selected kiosk can join either of two simulated rooms or move their music here](images/join-or-move.jpg)

After joining, tap **Leave** to take the selected speaker out while the others keep playing. **Remove** takes another member out. On the leader, **Separate** asks before splitting the group. To join a different group or receive a transfer, first make the destination independent. Music Assistant manages permanent groups.

![The simulated kiosk follows Hall, with a Leave button and separate group and room volume controls](images/group.jpg)

For a party, select **Everywhere** and start a selection. The cards use the largest compatible set of speakers, excluding permanent group entries. Starting playback can replace separate sessions on those speakers. **Play next** and **Add** edit the displayed queue without creating a group. Pick a single room to leave Everywhere mode.

### Control playback and sound

- Drag the progress slider to seek. Tap the playing cover to open Kiosk Satellite's Now Playing view.
- In **Rooms**, use a slider for one speaker or the group buttons for all its members. Volume steps are 1% up to 10%, 2% up to 20% and 5% above that. Tap **Sound** to review the selected speaker's tone controls and sound modes. Choose **Apply** or **Cancel**.
- With more than four room buttons, **More…** shows the rest. **Music off** stops the rooms on the page or runs the action you chose in [Settings](reference.md#plugin-settings).

## Play on the kiosk

For a short sample, use [Preview](#preview-and-queue-a-song). For full songs and synchronized playback, set up the kiosk as a Music Assistant speaker.

1. In Kiosk Satellite, open **Settings > Media Player**. Select **This device** and **Sendspin Player**, then enable the receiver. Follow the [Sendspin setup instructions](https://kiosksatellite.com/docs/sendspin/#sendspin-player) if Music Assistant asks you to pair it.
2. Once the speaker appears in Music Assistant, choose it under **This kiosk’s Sendspin player** in the plugin settings.
3. On the Music page, tap **Rooms > This kiosk**. Choose music to play here, or use **Join** beside a compatible room to listen together.

The kiosk now appears in Rooms even if you have a custom list. It can participate in Everywhere. To make it the usual destination, choose it as the default room. Kiosk Satellite's [Media Player settings](https://kiosksatellite.com/docs/sendspin/) control hardware volume buttons, voice ducking and the player used by Now Playing.

[Installation and setup](../README.md#installation) · [Settings, privacy and limits](reference.md)
