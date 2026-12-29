import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Fake Music Assistant 2.10 and 2.11 providers. No speaker or library commands are needed to browse. */
final class ExploreTest {
    private static final String PATH = "source_123://Music/One & Two?sort=recent";

    private static final class Host extends MusicBrowserTest.Fake {
        final boolean paged;
        volatile int recent, recommendations, opened, browsed;
        volatile boolean refuse;
        volatile CommandCallback pending;

        Host(boolean paged) throws Exception { this.paged = paged; }

        private Map<String, Object> folder(String name, String path) {
            return Map.of("media_type", "folder", "path", path, "name", name, "uri", "library://folder/1");
        }

        @Override public void maCall(String c, Map<String, Object> args, CommandCallback cb) {
            switch (c) {
                case "info":
                    cb.onResult(true, Map.of("base_url", "http://ma", "server_version", paged ? "2.11.2" : "2.10.16"), null);
                    return;
                case "music/recently_added_tracks":
                    recent++;
                    if (!args.equals(Map.of("limit", 12))) throw new AssertionError(args);
                    cb.onResult(true, List.of(Map.of("name", "New song", "uri", "library://track/77",
                        "image", Map.of("proxy_id", "x".repeat(35_000)))), null);
                    return;
                case "music/recommendations":
                    recommendations++;
                    if (refuse) cb.onResult(false, null, "2: unavailable");
                    else cb.onResult(true, List.of(Map.of("provider", "source_123", "item_id", "new/albums",
                        "name", "New albums", "uri", "library://folder/new/albums")), null);
                    return;
                case "music/recommendations/items":
                    opened++;
                    if (!args.equals(Map.of("provider", "source_123", "item_id", "new/albums")))
                        throw new AssertionError(args);
                    List<Object> albums = new ArrayList<>();
                    for (int i = 0; i < 20; ++i) albums.add(Map.of("uri", "source://album/" + i, "name", "Album " + i,
                        "image", Map.of("proxy_id", "x".repeat(2100))));
                    cb.onResult(true, albums, null);
                    return;
                case "music/browse":
                    browsed++;
                    if (paged ? !Integer.valueOf(25).equals(args.get("limit")) || !args.containsKey("offset")
                              : args.containsKey("limit") || args.containsKey("offset"))
                        throw new AssertionError(args);
                    int start = (int) args.getOrDefault("offset", 0);
                    switch ((String) args.get("path")) {
                        case "root":
                            cb.onResult(true, List.of(folder("Library", PATH), folder("Slow", "other://")), null);
                            return;
                        case "other://":
                            pending = cb;
                            return;
                        case PATH:
                            List<Object> rows = new ArrayList<>();
                            rows.add(folder("..", "root"));
                            for (int i = 0; i < 25; ++i)
                                rows.add(Map.of("name", "Song " + i, "uri", "source://track/" + i));
                            rows.add(folder("Empty", "source_123://empty"));
                            cb.onResult(true, rows.subList(start, Math.min(rows.size(), start + (paged ? 25 : rows.size()))), null);
                            return;
                        case "source_123://empty":
                            if (refuse) cb.onResult(false, null, "too_large");
                            else cb.onResult(true, List.of(folder("..", PATH)), null);
                            return;
                        default: throw new AssertionError(args);
                    }
                default:
                    if (c.startsWith("music/favorites/") || c.startsWith("music/playlists/") && !c.endsWith("/library_items"))
                        throw new AssertionError("Unexpected library request " + c);
                    super.maCall(c, args, cb);
            }
        }

        Map<String, Object> lib() { return cards.get("lib"); }
        Map<?, ?> controls() { return (Map<?, ?>) lib().getOrDefault("explore", Map.of()); }
        String key() { return (String) controls().get("key"); }
        String sections() { return lib().get("sections").toString(); }
        String note() { return String.valueOf(lib().get("note")); }
        boolean page(String title, int number) {
            Map<?, ?> data = controls();
            return title.equals(data.get("title")) && Integer.valueOf(number).equals(data.get("page"))
                && Boolean.FALSE.equals(data.get("loading"));
        }
        String firstIndex(String style) {
            for (Object section : (List<?>) lib().get("sections")) {
                Map<?, ?> data = (Map<?, ?>) section;
                if (style.equals(data.get("style")))
                    return (String) ((Map<?, ?>) ((List<?>) data.get("items")).get(0)).get("index");
            }
            throw new AssertionError(style);
        }
        void expect(BooleanSupplier condition, String what) throws Exception {
            for (int i = 0; i < 150 && !condition.getAsBoolean(); i++) Thread.sleep(20);
            if (!condition.getAsBoolean()) throw new AssertionError(what + " " + controls() + " " + note() + " " + logs);
            System.out.println("ok    " + what);
        }
    }

    static void run() throws Exception {
        for (boolean paged : List.of(false, true)) {
            Host h = new Host(paged);
            MusicBrowser p = MusicBrowserTest.started(h);
            try {
                h.expect(() -> h.recent + h.recommendations + h.browsed == 0, "Discover and Browse load on demand");
                if (paged) discover(h, p);
                browse(h, p);
            } finally { p.stop(); }
        }
    }

    private static void discover(Host h, MusicBrowser p) throws Exception {
        MusicBrowserTest.run(p, "tab", "discover");
        h.expect(() -> h.page("Discover", 1) && h.sections().contains("New song") && !h.sections().contains("xxxxx") &&
            h.sections().contains("New albums") && !h.sections().contains("library://folder/") && h.opened == 0,
            "Discover keeps recent tracks with oversized artwork and loads recommendations on demand");
        MusicBrowserTest.run(p, "tab", "discover", "folder", h.key(), h.firstIndex("folders"));
        h.expect(() -> h.page("New albums", 1) && Boolean.TRUE.equals(h.controls().get("newer")) && h.opened == 1 &&
            MusicBrowserTest.json(h.lib().get("sections")).length() < 34_000, "a recommendation page fits the card budget");
        int shown = MusicBrowserTest.browserItems(h).size();
        MusicBrowserTest.run(p, "tab", "discover", "newer", h.key());
        h.expect(() -> h.page("New albums", 2) && MusicBrowserTest.browserItems(h).size() == 20 - shown &&
            MusicBrowserTest.browserItems(h).get(0).toString().contains("Album " + shown) && h.opened == 1,
            "the next page starts at the first album that did not fit");
        MusicBrowserTest.run(p, "tab", "discover", "back", h.key());
        h.expect(() -> h.page("Discover", 1) && h.recent == 1 && h.recommendations == 1,
            "Back restores Discover without refetching recommendations");
        h.refuse = true;
        MusicBrowserTest.run(p, "tab", "discover", "refresh", h.key());
        h.expect(() -> h.page("Discover", 1) && h.sections().contains("New song") && h.note().contains("unavailable"),
            "recent tracks stay available if recommendations fail");
        h.refuse = false;
    }

    private static void browse(Host h, MusicBrowser p) throws Exception {
        String version = h.paged ? "2.11" : "2.10";
        MusicBrowserTest.run(p, "tab", "browse");
        h.expect(() -> h.page("Browse", 1) && !h.sections().contains(PATH), version + " exposes only folder indexes");
        String root = h.key();
        MusicBrowserTest.run(p, "tab", "browse", "folder", root, PATH);
        MusicBrowserTest.run(p, "tab", "browse", "folder", root, "0");
        h.expect(() -> h.page("Library", 1) && h.browsed == 2 && !h.sections().contains("name=..") &&
            h.sections().contains("Song 0") && Boolean.TRUE.equals(h.controls().get("newer")),
            version + " uses the provider path and hides its parent row");
        String first = h.key(), firstRows = h.sections();
        MusicBrowserTest.run(p, "tab", "browse", "newer", first);
        int loads = h.paged ? 3 : 2;
        h.expect(() -> h.page("Library", 2) && h.browsed == loads && h.sections().contains("Song 24") &&
            Boolean.FALSE.equals(h.controls().get("newer")), version + " reaches the final track and nested folder");
        MusicBrowserTest.run(p, "tab", "browse", "older", first);
        MusicBrowserTest.run(p, "details", "open", "source://track/24");
        h.expect(() -> String.valueOf(h.lib().get("detail")).contains("track=true") && h.controls().isEmpty(),
            version + " a stale tap leaves the selected provider song available for preview and queueing");
        MusicBrowserTest.run(p, "details", "back", (String) ((Map<?, ?>) h.lib().get("detail")).get("key"));
        h.expect(() -> h.page("Library", 2), version + " Back from options returns to the same provider page");
        MusicBrowserTest.run(p, "tab", "browse", "folder", h.key(), h.firstIndex("folders"));
        h.expect(() -> h.page("Empty", 1) && h.note().contains("Nothing"), version + " reports an empty folder");
        h.refuse = true;
        MusicBrowserTest.run(p, "tab", "browse", "refresh", h.key());
        h.expect(() -> h.page("Empty", 1) && h.note().contains("too large"), version + " explains an oversized result");
        MusicBrowserTest.run(p, "tab", "browse", "back", h.key());
        h.expect(() -> h.page("Library", 2) && h.browsed == loads + 2, version + " Back restores the parent page");
        MusicBrowserTest.run(p, "tab", "browse", "older", h.key());
        h.expect(() -> h.page("Library", 1) && !first.equals(h.key()) && firstRows.equals(h.sections()),
            version + " Previous restores the original page boundary with a fresh key");
        MusicBrowserTest.run(p, "tab", "browse", "back", h.key());
        h.expect(() -> h.page("Browse", 1), version + " returns to provider roots");
        MusicBrowserTest.run(p, "tab", "browse", "folder", h.key(), "1");
        h.expect(() -> h.pending != null && "Slow".equals(h.controls().get("title")), version + " provider request pending");
        MusicBrowserTest.run(p, "tab", "browse", "back", h.key());
        h.pending.onResult(false, null, "old error");
        MusicBrowserTest.run(p, "tab", "favorites");
        h.expect(() -> "favorites".equals(h.lib().get("tab")) && h.controls().isEmpty() &&
            !h.note().contains("old error") && h.ma.isEmpty() && h.ha.isEmpty() && h.logs.isEmpty(),
            version + " a late provider reply leaves Favorites and speakers alone");
    }
}
