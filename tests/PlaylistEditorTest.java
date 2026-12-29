import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/** Send the card commands against the two playlist API versions. */
final class PlaylistEditorTest {
    private static final String LIST = "library://playlist/6", SONG = "files://track/disc/1";

    private static final class Host extends MusicBrowserTest.Fake {
        final List<String> writes = new CopyOnWriteArrayList<>();
        final boolean modern;
        volatile boolean changed, editable = true, deny, removed, taskFailure;
        volatile int checks;

        Host(boolean modern) throws Exception { this.modern = modern; }

        @Override public void maCall(String c, Map<String, Object> a, CommandCallback cb) {
            Map<String, Object> list = Map.of("name", "Evenings", "uri", LIST, "item_id", "6", "is_editable", editable,
                "supported_mediatypes", List.of("track"), "provider_mappings", List.of(Map.of("provider_instance", "files")));
            if (c.equals("info")) {
                cb.onResult(true, Map.of("server_version", modern ? "2.11.2" : "2.10.16", "base_url", "http://ma"), null);
            } else if (c.equals("music/playlists/library_items")) {
                cb.onResult(true, List.of(Map.of("name", "Read only", "item_id", "8", "is_editable", false),
                    Map.of("name", "Shows", "item_id", "9", "is_editable", true, "supported_mediatypes", List.of("podcast_episode")), list), null);
            } else if (c.equals("music/get_library_item")) {
                cb.onResult(true, list, null);
            } else if (c.equals("providers")) {
                cb.onResult(true, List.of(Map.of("instance_id", "files", "supported_features", List.of("playlist_tracks_move"))), null);
            } else if (c.equals("music/playlists/playlist_tracks")) {
                if (modern != a.containsKey("offset") || modern != a.containsKey("limit")) throw new AssertionError(a);
                if (Boolean.TRUE.equals(a.get("force_refresh"))) checks++;
                List<Object> rows = new ArrayList<>();
                int start = (int) a.getOrDefault("offset", 0);
                for (int i = start + 1; i <= Math.min(removed ? 12 : 13, start + (int) a.getOrDefault("limit", 13)); i++)
                    rows.add(Map.of("position", i, "uri", "files://track/disc/" + (changed ? i + 20 : i), "name", "Song " + i));
                cb.onResult(true, rows, null);
            } else if (c.equals("tasks/get")) {
                removed = true;
                cb.onResult(true, Map.of("id", "task", "status", "success"), null);
            } else if (c.startsWith("music/playlists/")) {
                writes.add(c.substring("music/playlists/".length()) + " " + new TreeMap<>(a));
                if (deny) cb.onResult(false, null, "5: Permission denied");
                else if (taskFailure) cb.onResult(true, Map.of("status", "failed", "last_error", "Provider unavailable"), null);
                else if (c.endsWith("create_playlist")) cb.onResult(true, Map.of("name", "Road", "item_id", "42", "is_editable", true), null);
                else if (c.endsWith("remove_playlist_tracks")) cb.onResult(true, Map.of("id", "task", "status", "pending"), null);
                else cb.onResult(true, Map.of("status", "success"), null);
            } else super.maCall(c, a, cb);
        }

        Map<?, ?> detail() { return (Map<?, ?>) cards.get("lib").getOrDefault("detail", Map.of()); }
        Map<?, ?> editor() { return cards.getOrDefault("editor", Map.of()); }
        String key() { return (String) editor().get("key"); }
        boolean ready() { return Boolean.TRUE.equals(editor().get("ready")); }
        String note() { return String.valueOf(editor().get("note")); }
        List<?> rows() { return (List<?>) editor().get("items"); }

        void expect(BooleanSupplier test, String what) throws Exception {
            for (int i = 0; i < 250 && !test.getAsBoolean(); i++) Thread.sleep(20);
            if (!test.getAsBoolean()) throw new AssertionError(what + " " + editor() + " " + writes + " " + logs);
            System.out.println("ok    " + what);
        }

        void open(MusicBrowser p, String index) {
            MusicBrowserTest.run(p, "choose", "playlist", (String) detail().get("key"), index, "-");
        }

        void edit(MusicBrowser p, String verb, String... arg) {
            if (arg.length == 0) MusicBrowserTest.run(p, "details", "edit", verb, key());
            else MusicBrowserTest.run(p, "details", "edit", verb, key(), arg[0]);
        }
    }

    static void run() throws Exception {
        for (boolean modern : new boolean[] {true, false}) {
            Host h = new Host(modern);
            MusicBrowser p = new MusicBrowser();
            p.start(h, Map.of());
            try {
                h.expect(() -> h.cards.containsKey("lib") && MusicBrowserTest.browserItems(h).toString().contains(LIST),
                    "a saved playlist is available in Favorites");
                MusicBrowserTest.run(p, "details", "open", LIST);
                h.expect(() -> String.valueOf(h.detail().get("items")).contains(SONG), "the playlist opens for playback");
                h.open(p, "main");
                h.expect(() -> h.ready() && h.rows().size() == 12 && Boolean.valueOf(modern).equals(((Map<?, ?>) h.rows().get(0)).get("down")),
                    "move buttons follow the server version and provider capability");
                if (modern) {
                    h.edit(p, "down", "0");
                    h.expect(() -> h.ready() && h.note().contains("moved") && h.writes.equals(List.of(
                        "move_playlist_track {db_playlist_id=6, from_position=1, to_position=2, uri=" + SONG + "}")),
                        "one native move checks the displayed URI");
                    h.writes.clear();
                } else h.edit(p, "down", "0");
                h.edit(p, "next");
                h.expect(() -> h.ready() && h.rows().size() == 1 && h.rows().toString().contains("13. Song 13"),
                    "the second page preserves provider positions");
                h.edit(p, "remove", "0");
                h.expect(() -> h.note().contains("Remove 13.") && h.writes.isEmpty(), "removal asks before writing");
                String stale = h.key();
                h.edit(p, "cancel");
                h.expect(h::ready, "cancel restores the list");
                MusicBrowserTest.run(p, "details", "edit", "confirm", stale);
                h.edit(p, "remove", "0");
                h.expect(() -> h.note().contains("Remove 13."), "an old confirmation cannot remove a song");
                h.changed = true;
                h.edit(p, "confirm");
                h.expect(() -> h.note().contains("changed") && h.writes.isEmpty(), "a changed position blocks removal");
                h.changed = false;
                h.edit(p, "refresh");
                h.expect(h::ready, "refresh rechecks the current playlist");
                h.edit(p, "remove", "0");
                h.expect(() -> h.note().contains("Remove 13."), "the current track can be confirmed");
                String key = h.key();
                for (int i = 0; i < 2; i++) MusicBrowserTest.run(p, "details", "edit", "confirm", key);
                h.expect(() -> h.ready() && h.note().contains("Removed") && h.rows().size() == 12 && h.checks >= 5 && h.writes.equals(List.of(
                    "remove_playlist_tracks {db_playlist_id=6, positions_to_remove=[13]" + (modern ? ", uris=[files://track/disc/13]" : "") + "}")),
                    "double taps remove once, with a server URI guard on 2.11, then check task completion");
                h.writes.clear();
                if (modern) {
                    h.edit(p, "back");
                    h.expect(() -> Boolean.FALSE.equals(h.editor().get("open")), "Back returns to playlist options");
                    h.open(p, "0");
                    h.expect(() -> h.ready() && h.rows().size() == 1 && h.rows().toString().contains("Evenings"),
                        "only editable playlists supporting songs are offered");
                    h.deny = true;
                    h.edit(p, "add", "0");
                    h.expect(() -> h.note().equals("Permission denied") && h.writes.equals(List.of(
                        "add_playlist_tracks {db_playlist_id=6, uris=[" + SONG + "]}")), "a refusal blocks further writes until refresh");
                    h.edit(p, "add", "0");
                    h.deny = false;
                    h.edit(p, "refresh");
                    h.expect(h::ready, "the picker can be refreshed");
                    h.edit(p, "create", "Road");
                    h.expect(() -> h.note().equals("Added to Road.") && h.writes.size() == 3 &&
                        h.writes.get(1).equals("create_playlist {name=Road}") &&
                        h.writes.get(2).equals("add_playlist_tracks {db_playlist_id=42, uris=[" + SONG + "]}"),
                        "create and add uses the new library id exactly once");
                    h.taskFailure = true;
                    h.edit(p, "refresh");
                    h.expect(h::ready, "a new destination can be chosen");
                    h.edit(p, "add", "0");
                    h.expect(() -> h.note().contains("Provider unavailable") && !h.ready() && h.writes.size() == 4,
                        "a failed background task reports the provider error without retrying");
                } else {
                    h.editable = false;
                    h.edit(p, "refresh");
                    h.expect(() -> h.note().contains("Only editable") && h.writes.isEmpty(), "a read-only playlist blocks editing");
                }
                h.expect(() -> h.ma.isEmpty() && h.ha.isEmpty() && h.logs.isEmpty(), "playlist edits leave speakers and playback alone");
            } finally { p.stop(); }
        }
    }
}
