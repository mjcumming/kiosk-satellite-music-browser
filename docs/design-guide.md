# kiosk-satellite-music-browser: design guide

## Purpose test

Every element on screen must serve a concrete task. For each proposed or changed
element, name the task it serves and the page that owns that task. Remove
elements with no concrete benefit, and justify every extra tap or navigation step.

## Conventions

- **Skin:** the cards use the dashboard's skin for colours, type and corners. Words and buttons on a cover are white, and take the skin's text colour when no cover shows. Beyond that the cards set no colours of their own except the dark band that keeps text readable on a cover.
- **Layout** keeps the player and rooms beside the covers on a wide screen and above them on a tall one, or in a card under 520 wide. Under 480 the rooms go into two columns. The browser fits ten, five, three or two tabs per row as space allows. Narrow cards place playlist actions beneath the title.
- **Rooms:** selecting a speaker follows its queue. Show the group in the player title and place membership changes in Rooms. Mark the selected speaker and link its followers visually. Keep a speaker's slider separate from the group controls.
- **Covers first:** a tile is its cover with the name under it, on one line. Things without a cover, such as genres, get a wide tile with an icon.
- **Naming:** a speaker is a "room" on the page, under its Music Assistant name unless the Rooms setting gives a shorter one. All rooms together are "Everywhere".
- **Wording:** plain and short, in sentence case: Starting, Playing, Didn't start, Nothing here yet. A failure shows the reason in Music Assistant's own words.
- **One tap:** a tap on a cover plays it. The browser also offers explicit options for exploring tracks and episodes, previewing a song locally or queueing a selection. Clearing a queue needs a second tap because it also stops playback.
- Keep **Kiosk** and **DJ Preview** beside the sample level. Show the selected headset in a dismissible overlay and any disconnect message on the song row. Leave the room's queue actions available.
- **States:** an empty list says so. A list that is loading says Loading, and stops saying it when Music Assistant is away or the list turns out to be empty. A tile shows Starting until Music Assistant reports music, then Playing, or Didn't start with the reason.
- **Readability:** the room's name and volume sit on the cover, so the top of the cover is darkened.
