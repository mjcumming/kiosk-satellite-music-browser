import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Exercise Rooms through the same commands and player updates as the card. */
final class RoomPanelTest {
    private static final class Host extends MusicBrowserTest.Fake {
        Host() throws Exception {}

        Map<String, Object> panel() { return cards.getOrDefault("rooms", Map.of()); }
        String key() { return (String) panel().getOrDefault("key", ""); }
        boolean ready() { return Boolean.TRUE.equals(panel().get("open")) && !Boolean.TRUE.equals(panel().get("busy")); }
        boolean confirming() { return panel().get("confirm") instanceof String && !panel().get("confirm").toString().isEmpty(); }
        List<?> rows() { return (List<?>) panel().getOrDefault("rows", List.of()); }
        Map<?, ?> row(String id) {
            for (Object item : rows()) if (id.equals(((Map<?, ?>) item).get("id"))) return (Map<?, ?>) item;
            return Map.of();
        }
        boolean flag(String id, String field) { return Boolean.TRUE.equals(row(id).get(field)); }

        void expect(BooleanSupplier test, String what) throws Exception {
            for (int i = 0; i < 150 && !test.getAsBoolean(); i++) Thread.sleep(20);
            if (!test.getAsBoolean()) throw new AssertionError(what + " " + panel() + " " + ma + " " + logs);
            System.out.println("ok    " + what);
        }

        void open(MusicBrowser p) throws Exception {
            MusicBrowserTest.run(p, "room", "qa");
            MusicBrowserTest.run(p, "room", "manage", "open");
            expect(() -> ready() && !key().isEmpty() && flag("qa", "selected") && ma.isEmpty(),
                "Rooms opens on the selected speaker without changing playback");
        }

        void tap(MusicBrowser p, String action, String... row) {
            if (row.length == 0) MusicBrowserTest.run(p, "room", "manage", action, key());
            else MusicBrowserTest.run(p, "room", "manage", action, key(), row[0]);
        }

        // Music Assistant reports membership separately from accepting the command.
        void membership(MusicBrowser p, String leader, String follower, boolean joined) throws Exception {
            speakers.get(leader).put("group_members", joined ? List.of(leader, follower) : List.of());
            if (joined) speakers.get(follower).put("synced_to", leader);
            else speakers.get(follower).remove("synced_to");
            MusicBrowserTest.update(p, this, leader);
            MusicBrowserTest.update(p, this, follower);
        }
    }

    static void run() throws Exception {
        sources();
        members();
        separate();
        fixedGroup();
    }

    private static void sources() throws Exception {
        Host h = new Host();
        for (String id : List.of("qb", "qc")) {
            h.speakers.get(id).put("playback_state", "playing");
            h.speakers.get(id).put("current_media", Map.of("title", "Song " + id));
        }
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            h.open(p);
            h.expect(() -> h.flag("qb", "join") && h.flag("qc", "join") && h.flag("qc", "move")
                && String.valueOf(h.row("qc").get("sub")).contains("Song qc") && !h.flag("tv", "add"),
                "both playing sources can be chosen while the incompatible TV stays separate");
            h.tap(p, "add", "qb");
            h.expect(() -> h.confirming() && h.ma.isEmpty(), "adding a speaker already playing asks before replacing its music");
            h.tap(p, "cancel");
            h.expect(() -> !h.confirming() && h.ma.isEmpty(), "cancelling the add leaves the playing speaker alone");
            h.tap(p, "add", "tv");
            h.tap(p, "move", "qc");
            h.expect(() -> h.confirming() && h.ma.isEmpty(), "an incompatible add is ignored and Move here waits for confirmation");
            h.tap(p, "cancel");
            h.expect(() -> h.ready() && !h.confirming() && h.ma.isEmpty(), "cancelling a move leaves both queues intact");
            h.tap(p, "move", "qc");
            h.expect(h::confirming, "a fresh transfer needs its own confirmation");
            String stale = h.key();
            MusicBrowserTest.run(p, "room", "qb");
            h.expect(() -> h.ready() && !h.confirming() && h.flag("qb", "selected") && !h.key().equals(stale),
                "changing the selected room cancels a pending transfer");
            MusicBrowserTest.run(p, "room", "manage", "confirm", stale);
            MusicBrowserTest.run(p, "room", "manage", "mute", stale, "qc");
            h.tap(p, "pick", "qa");
            h.expect(() -> h.ready() && h.flag("qa", "selected") && h.ma.isEmpty(),
                "stale controls are ignored and picking a room keeps the panel open");
            h.tap(p, "join", "qc");
            h.expect(() -> h.ma.equals(List.of("players/cmd/set_members {player_ids_to_add=[qa], target_player=qc}")),
                "Join follows the second playing source without stopping either queue");
            h.membership(p, "qc", "qa", true);
            h.expect(() -> h.ready() && h.flag("qa", "remove"), "a joined room can leave the source it follows");
            h.tap(p, "remove", "qa");
            h.expect(() -> h.ma.size() == 2 && h.ma.get(1).equals("players/cmd/ungroup {player_id=qa}"),
                "leaving detaches just the selected follower");
            h.membership(p, "qc", "qa", false);
            h.expect(() -> h.ready() && h.flag("qc", "move"), "the source remains available after leaving");
            h.tap(p, "move", "qc");
            h.expect(() -> h.confirming() && h.ma.size() == 2, "the chosen source waits for a confirmed transfer");
            h.tap(p, "confirm");
            h.expect(() -> h.ma.size() == 3 && h.ma.get(2).equals(
                "player_queues/transfer {auto_play=true, source_queue_id=qc, target_queue_id=qa}"),
                "Move here transfers only the second source to the selected room");
        } finally { p.stop(); }
    }

    private static void members() throws Exception {
        Host h = new Host();
        for (String id : List.of("d", "e", "f")) h.speaker(id, "Room " + id);
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            h.open(p);
            h.expect(() -> h.rows().size() == 6 && Boolean.TRUE.equals(h.panel().get("newer")),
                "six rooms fit on the first page");
            h.tap(p, "newer");
            h.expect(() -> h.rows().size() == 1 && !h.row("tv").isEmpty() && Boolean.TRUE.equals(h.panel().get("older")),
                "the last room is available on the next page");
            h.tap(p, "older");
            h.expect(() -> h.flag("qb", "add") && h.ma.isEmpty(), "paging back keeps the selected room");
            h.tap(p, "add", "qb");
            h.expect(() -> h.ma.equals(List.of("players/cmd/set_members {player_ids_to_add=[qb], target_player=qa}")),
                "adding a compatible idle speaker creates a custom group without starting playback");
            h.membership(p, "qa", "qb", true);
            h.expect(() -> h.ready() && Boolean.TRUE.equals(h.panel().get("group")) && h.flag("qb", "member")
                && h.flag("qb", "remove") && !h.flag("qc", "member"), "Rooms shows the membership Music Assistant reported");
            h.ma.clear();
            MusicBrowserTest.run(p, "room", "manage", "level", h.key(), "qb", "101");
            MusicBrowserTest.run(p, "room", "manage", "level", h.key(), "qb", "-1");
            MusicBrowserTest.run(p, "room", "manage", "level", h.key(), "qb", "4");
            h.expect(() -> h.ma.equals(List.of("players/cmd/volume_set {player_id=qb, volume_level=4}")),
                "a member slider adjusts just that speaker");
            h.speakers.get("qb").put("volume_level", 4);
            MusicBrowserTest.update(p, h, "qb");
            h.ma.clear();
            h.tap(p, "up");
            h.expect(() -> h.ma.size() == 2 && h.ma.contains("players/cmd/volume_set {player_id=qa, volume_level=1}")
                && h.ma.contains("players/cmd/volume_set {player_id=qb, volume_level=5}"),
                "group volume preserves individual levels and leaves unrelated speakers untouched");
            h.ma.clear();
            h.tap(p, "solo");
            h.expect(() -> h.confirming() && h.ma.isEmpty(), "separating a group from its leader needs confirmation");
            h.tap(p, "cancel");
            h.expect(() -> !h.confirming() && h.flag("qb", "remove") && h.ma.isEmpty(), "cancel keeps the custom group together");
            h.tap(p, "remove", "qb");
            h.expect(() -> h.ma.equals(List.of("players/cmd/ungroup {player_id=qb}")), "remove targets only the chosen group member");
            h.membership(p, "qa", "qb", false);
            h.expect(() -> h.ready() && !h.flag("qb", "member") && h.flag("qb", "add"), "the removed speaker can join again");
            h.tap(p, "close");
            h.expect(() -> !Boolean.TRUE.equals(h.panel().get("open")) && h.logs.isEmpty(), "Rooms closes cleanly");
        } finally { p.stop(); }
    }

    private static void separate() throws Exception {
        Host h = new Host();
        h.speakers.get("qa").put("group_members", List.of("qa", "qb"));
        h.speakers.get("qb").put("synced_to", "qa");
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            h.open(p);
            h.tap(p, "solo");
            h.expect(h::confirming, "the leader asks before removing its followers");
            String stale = h.key();
            h.speakers.get("qa").put("group_members", List.of("qa", "qb", "qc"));
            h.speakers.get("qc").put("synced_to", "qa");
            MusicBrowserTest.update(p, h, "qa");
            MusicBrowserTest.update(p, h, "qc");
            h.expect(() -> !h.confirming() && h.flag("qc", "member") && Boolean.TRUE.equals(h.panel().get("solo")),
                "a new follower cancels the pending split");
            MusicBrowserTest.run(p, "room", "manage", "confirm", stale);
            h.tap(p, "solo");
            h.expect(() -> h.confirming() && h.ma.isEmpty(), "an old confirmation cannot separate a changed group");
            h.tap(p, "confirm");
            h.expect(() -> h.ma.equals(List.of("players/cmd/set_members {player_ids_to_remove=[qb, qc], target_player=qa}")),
                "separation removes the current followers in one command and keeps the leader playing");
        } finally { p.stop(); }
    }

    private static void fixedGroup() throws Exception {
        Host h = new Host();
        Map<String, Object> fixed = h.speaker("fixed", "Fixed rooms");
        fixed.put("type", "group");
        fixed.put("group_members", List.of("qa", "qb"));
        h.speakers.get("qa").put("active_group", "fixed");
        h.speakers.get("qb").put("synced_to", "fixed");
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            h.open(p);
            h.expect(() -> h.flag("qa", "member") && h.flag("qb", "member")
                && !h.flag("qa", "remove") && !h.flag("qb", "remove"), "neither kind of fixed group member can leave");
            h.tap(p, "remove", "qa");
            h.tap(p, "pick", "fixed");
            h.expect(() -> h.flag("fixed", "selected") && !Boolean.TRUE.equals(h.panel().get("solo")),
                "a fixed group has no separate button");
            h.tap(p, "solo");
            h.tap(p, "remove", "qb");
            h.tap(p, "close");
            h.expect(() -> !Boolean.TRUE.equals(h.panel().get("open")) && !h.confirming() && h.ma.isEmpty(),
                "fixed groups ignore stale split and remove controls");
        } finally { p.stop(); }
    }
}
