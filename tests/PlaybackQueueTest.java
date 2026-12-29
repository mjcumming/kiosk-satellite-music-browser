import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Queue commands go through the same plugin entry point as taps on either card. */
final class PlaybackQueueTest {
    private static final class Host extends MusicBrowserTest.Fake {
        final List<String> order = new ArrayList<>();
        int current = 8;
        volatile int lastLocked = 8;
        boolean shuffle = true;
        String repeat = "all";
        boolean timers;
        volatile int timerReads;
        volatile double expiry;

        Host() throws Exception {
            speakers.get("qa").put("synced_to", "qb");
            speakers.get("qb").put("group_members", Arrays.asList("qb", "qa"));
            for (int i = 0; i < 19; i++) order.add("song-" + i);
        }

        @Override public void maCall(String c, Map<String, Object> a, CommandCallback cb) {
            if (c.equals("player_queues/get")) {
                cb.onResult(true, Map.of("items", order.size(), "current_index", current,
                    "shuffle_enabled", shuffle, "repeat_mode", repeat, "last_locked_index", lastLocked), null);
            } else if (c.equals("player_queues/items")) {
                int from = (int) a.get("offset"), limit = (int) a.get("limit");
                List<Object> page = new ArrayList<>();
                for (int i = from; i < Math.min(from + limit, order.size()); i++)
                    page.add(Map.of("queue_item_id", order.get(i), "name", "Song " + i));
                cb.onResult(true, page, null);
            } else if (c.equals("players/sleep_timer/get")) {
                timerReads++;
                cb.onResult(timers, expiry > 0 ? expiry : null, timers ? null : "Unknown command");
            } else if (c.equals("players/sleep_timer/set") || c.equals("players/sleep_timer/clear")) {
                ma.add(c + " " + new TreeMap<>(a));
                expiry = c.endsWith("/clear") ? 0 : System.currentTimeMillis() / 1000.0 + (int) a.get("seconds");
                cb.onResult(true, expiry > 0 ? expiry : null, null);
            } else if (c.startsWith("player_queues/")) {
                ma.add(c + " " + new TreeMap<>(a));
                if (c.equals("player_queues/move_item")) {
                    String item = (String) a.get("queue_item_id");
                    int old = order.indexOf(item), shift = (int) a.get("pos_shift");
                    order.add(shift == 0 ? current + 1 : old + shift, order.remove(old));
                } else if (c.equals("player_queues/play_index")) current = order.indexOf(a.get("index"));
                else if (c.equals("player_queues/shuffle")) shuffle = (boolean) a.get("shuffle_enabled");
                else if (c.equals("player_queues/repeat")) repeat = (String) a.get("repeat_mode");
                else if (c.equals("player_queues/delete_item")) { cb.onResult(false, null, "9: Already buffered."); return; }
                else if (c.equals("player_queues/clear")) { order.clear(); current = -1; }
                cb.onResult(true, null, null);
            } else super.maCall(c, a, cb);
        }

        Map<String, Object> queue() { return cards.getOrDefault("queue", Collections.emptyMap()); }
        List<?> items() { return (List<?>) queue().getOrDefault("items", Collections.emptyList()); }
        Map<?, ?> row(int i) {
            List<?> page = items();
            return page.size() > i ? (Map<?, ?>) page.get(i) : Collections.emptyMap();
        }

        void expect(BooleanSupplier ready, String what) throws Exception {
            for (int i = 0; i < 125 && !ready.getAsBoolean(); i++) Thread.sleep(20);
            MusicBrowserTest.check(ready.getAsBoolean(), what, queue() + " " + ma + " " + logs);
        }
    }

    static void run() throws Exception {
        Host host = new Host();
        MusicBrowser p = MusicBrowserTest.started(host);
        try {
            MusicBrowserTest.run(p, "queue", "open", "music");
            host.expect(() -> "qb".equals(host.queue().get("id")) && host.items().size() == 8
                && Integer.valueOf(9).equals(host.row(0).get("index")) && Boolean.TRUE.equals(host.row(0).get("current"))
                && Boolean.FALSE.equals(host.row(0).get("editable")) && Boolean.TRUE.equals(host.row(1).get("editable"))
                && Boolean.TRUE.equals(host.queue().get("shuffle")) && "all".equals(host.queue().get("repeat")),
                "a joined room shows eight entries starting at the leader's current song");
            MusicBrowserTest.run(p, "queue", "newer", "qb");
            host.expect(() -> "song-16".equals(host.row(0).get("id")) && Boolean.FALSE.equals(host.queue().get("newer")),
                "the last page shows the remaining songs");
            MusicBrowserTest.run(p, "queue", "older", "qb");
            host.expect(() -> "song-8".equals(host.row(0).get("id")), "the previous page returns to the same song");
            host.expect(() -> host.timerReads == 1 && !host.queue().containsKey("sleep"),
                "a server without sleep timers still shows the queue and paging does not retry the timer");

            MusicBrowserTest.run(p, "queue", "remove", "qb", "song-8");
            MusicBrowserTest.run(p, "queue", "remove", "qb", "song-16");
            MusicBrowserTest.run(p, "queue", "next", "qb", "song-11");
            host.expect(() -> "song-11".equals(host.row(1).get("id")) && host.ma.equals(Collections.singletonList(
                "player_queues/move_item {pos_shift=0, queue_id=qb, queue_item_id=song-11}")),
                "current and stale rows cannot be removed, and Play next moves by ID without touching groups or volume");
            MusicBrowserTest.run(p, "queue", "play", "qb", "song-10");
            host.expect(() -> "song-10".equals(host.row(0).get("id")) &&
                host.ma.contains("player_queues/play_index {index=song-10, queue_id=qb}"), "play follows the song's ID after reordering");
            MusicBrowserTest.run(p, "queue", "remove", "qb", "song-12");
            host.expect(() -> "Already buffered.".equals(host.queue().get("note")) &&
                host.ma.contains("player_queues/delete_item {item_id_or_index=song-12, queue_id=qb}"), "a refused removal shows the server's reason");

            MusicBrowserTest.run(p, "queue", "clear", "qb");
            host.expect(() -> Boolean.TRUE.equals(host.queue().get("confirm")) && host.ma.size() == 3, "clear asks before stopping playback");
            MusicBrowserTest.run(p, "room", "qc");
            host.expect(() -> "qc".equals(host.queue().get("id")) && !host.items().isEmpty() &&
                Boolean.FALSE.equals(host.queue().get("confirm")), "changing rooms cancels the pending clear and loads the new queue");
            MusicBrowserTest.run(p, "queue", "confirm", "qb");
            MusicBrowserTest.run(p, "queue", "confirm", "qc");
            MusicBrowserTest.run(p, "queue", "clear", "qc");
            host.expect(() -> Boolean.TRUE.equals(host.queue().get("confirm")) && host.ma.size() == 3, "an old confirmation affects neither room");
            MusicBrowserTest.run(p, "queue", "confirm", "qc");
            host.expect(() -> host.items().isEmpty() && Integer.valueOf(0).equals(host.queue().get("total")) &&
                host.ma.size() == 4 && host.ma.contains("player_queues/clear {queue_id=qc}"), "a confirmed clear empties only the selected room's queue");
            MusicBrowserTest.run(p, "queue", "close");
            host.expect(() -> "".equals(host.queue().get("view")) && host.logs.isEmpty(), "closing hides the queue without any errors");
        } finally { p.stop(); }
        transport();
        timers();
    }

    private static void timers() throws Exception {
        Host host = new Host();
        host.timers = true;
        MusicBrowser p = MusicBrowserTest.started(host);
        try {
            MusicBrowserTest.run(p, "queue", "open", "music");
            host.expect(() -> Integer.valueOf(0).equals(host.queue().get("sleep")) && host.items().size() == 8,
                "a supported sleep timer starts off when no expiry is set");
            MusicBrowserTest.run(p, "queue", "sleep", "qa", "15");
            MusicBrowserTest.run(p, "queue", "sleep", "qb", "999");
            for (int minutes : List.of(15, 30, 60)) {
                MusicBrowserTest.run(p, "queue", "sleep", "qb", String.valueOf(minutes));
                host.expect(() -> Integer.valueOf(minutes).equals(host.queue().get("sleep")) &&
                    host.ma.contains("players/sleep_timer/set {player_id=qb, seconds=" + minutes * 60 + "}"),
                    "sleep for " + minutes + " minutes uses the group leader's server timer");
            }
            MusicBrowserTest.run(p, "queue", "close");
            host.expect(() -> "".equals(host.queue().get("view")) && host.ma.size() == 3 && host.expiry > 0,
                "closing leaves the server timer running and invalid durations and stale rooms were ignored");
            MusicBrowserTest.run(p, "queue", "open", "browser");
            host.expect(() -> Integer.valueOf(60).equals(host.queue().get("sleep")) && host.items().size() == 8
                && host.timerReads == 2, "the browser reads the existing timer when its queue opens");
            MusicBrowserTest.run(p, "queue", "sleep", "qb", "0");
            host.expect(() -> Integer.valueOf(0).equals(host.queue().get("sleep")) && host.ma.size() == 4 &&
                host.ma.get(3).equals("players/sleep_timer/clear {player_id=qb}") && host.timerReads == 2,
                "Off cancels the timer without changing playback");
        } finally { p.stop(); }
    }

    private static void transport() throws Exception {
        Host host = new Host();
        host.lastLocked = 10;
        MusicBrowser p = MusicBrowserTest.started(host);
        try {
            MusicBrowserTest.run(p, "queue", "open", "browser");
            host.expect(() -> Boolean.FALSE.equals(host.row(2).get("editable")) &&
                Boolean.TRUE.equals(host.row(3).get("editable")) && Boolean.FALSE.equals(host.row(3).get("canMoveUp")) &&
                Boolean.TRUE.equals(host.row(4).get("canMoveUp")), "buffered songs are protected through the last locked index");
            MusicBrowserTest.run(p, "queue", "remove", "qb", "song-10");
            MusicBrowserTest.run(p, "queue", "up", "qb", "song-11");
            MusicBrowserTest.run(p, "queue", "shuffle", "qb");
            host.expect(() -> Boolean.FALSE.equals(host.queue().get("shuffle")) &&
                host.ma.equals(List.of("player_queues/shuffle {queue_id=qb, shuffle_enabled=false}")),
                "locked edits are ignored and shuffle toggles on the group leader");
            for (String next : List.of("one", "off", "all")) {
                MusicBrowserTest.run(p, "queue", "repeat", "qb");
                host.expect(() -> next.equals(host.queue().get("repeat")) &&
                    host.ma.contains("player_queues/repeat {queue_id=qb, repeat_mode=" + next + "}"),
                    "repeat changes to " + next);
            }
            for (int seconds : new int[]{-15, 30}) {
                MusicBrowserTest.run(p, "queue", seconds < 0 ? "back15" : "forward30", "qb");
                host.expect(() -> host.ma.contains("player_queues/skip {queue_id=qb, seconds=" + seconds + "}") &&
                    host.queue().get("note") == null, "skip sends " + seconds + " seconds to the active queue");
            }
            host.ma.clear();
            List<String> buttons = List.of("previous", "playPause", "skipNext");
            for (String button : buttons) MusicBrowserTest.run(p, "queue", button, "qb");
            host.expect(() -> host.ma.equals(List.of("players/cmd/previous {player_id=qb}",
                "players/cmd/play_pause {player_id=qb}", "players/cmd/next {player_id=qb}")),
                "queue transport controls the displayed group leader");
            host.ma.clear();
            MusicBrowserTest.run(p, "room", "qc");
            for (String button : buttons) MusicBrowserTest.run(p, "queue", button, "qb");
            host.expect(() -> "qc".equals(host.queue().get("id")) && !host.items().isEmpty(),
                "the new room's queue opens while taps from the previous view arrive");
            MusicBrowserTest.run(p, "queue", "next", "qc");
            MusicBrowserTest.run(p, "queue", "playPause", "qc");
            host.expect(() -> host.ma.equals(List.of("players/cmd/play_pause {player_id=qc}")),
                "stale transport and a row Next without a song cannot skip or pause the new room");
        } finally { p.stop(); }
    }
}
