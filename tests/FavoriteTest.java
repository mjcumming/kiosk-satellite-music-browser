import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/** Favorites are saved in Music Assistant and may have a different ID from the search result. */
final class FavoriteTest {
    private static final String TRACK = "files://track/disc/8", ALBUM = "library://album/0";

    private static final class Host extends MusicBrowserTest.Fake {
        final List<String> writes = new CopyOnWriteArrayList<>();
        final List<String> unexpected = new CopyOnWriteArrayList<>();
        volatile CommandCallback pending;
        volatile int reads;
        volatile boolean deny, liked;

        Host() throws Exception { favoriteAlbums = 1; }

        @Override public void maCall(String c, Map<String, Object> args, CommandCallback cb) {
            if (c.equals("music/search")) {
                // A cached search result can still have yesterday's heart.
                cb.onResult(true, Map.of("tracks", List.of(Map.of(
                    "uri", TRACK, "name", "Song", "favorite", true))), null);
            } else if (c.equals("music/get_library_item")) {
                reads++;
                if (args.equals(Map.of("media_type", "track", "provider_instance_id_or_domain", "files", "item_id", "disc/8"))) {
                    if (reads == 1) { pending = cb; return; }
                    cb.onResult(true, Map.of("provider", "library", "item_id", "73", "media_type", "track",
                        "uri", "library://track/73", "favorite", liked), null);
                } else if (args.equals(Map.of("media_type", "album", "provider_instance_id_or_domain", "library", "item_id", "0"))) {
                    cb.onResult(true, Map.of("provider", "library", "item_id", "0", "media_type", "album",
                        "uri", ALBUM, "favorite", favoriteAlbums > 0), null);
                } else {
                    unexpected.add(c + " " + args);
                    cb.onResult(false, null, "Wrong item");
                }
            } else if (c.startsWith("music/favorites/")) {
                writes.add(c + " " + new TreeMap<>(args));
                if (deny) { cb.onResult(false, null, "7: Permission denied"); return; }
                if ("album".equals(args.get("media_type"))) favoriteAlbums = 0;
                else liked = c.equals("music/favorites/add_item");
                cb.onResult(true, null, null);
            } else if (c.equals("music/albums/album_tracks")) cb.onResult(true, List.of(), null);
            else {
                if (c.startsWith("player_queues/") || c.startsWith("players/cmd/") ||
                    c.equals("music/tracks/preview") || c.startsWith("music/library/")) unexpected.add(c);
                super.maCall(c, args, cb);
            }
        }

        Map<?, ?> detail() { return (Map<?, ?>) cards.get("lib").getOrDefault("detail", Map.of()); }
        String key() { return (String) detail().get("key"); }
        boolean heart(boolean expected) { return Boolean.valueOf(expected).equals(detail().get("favorite")); }
        void expect(BooleanSupplier ready, String what) throws Exception {
            for (int i = 0; i < 180 && !ready.getAsBoolean(); i++) Thread.sleep(20);
            if (!ready.getAsBoolean() || !unexpected.isEmpty()) throw new AssertionError(what + ": " +
                detail() + " " + writes + " " + unexpected + " " + logs);
            System.out.println("ok    " + what);
        }
    }

    static void run() throws Exception {
        Host h = new Host();
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            MusicBrowserTest.run(p, "search", "Song");
            h.expect(() -> MusicBrowserTest.browserItems(h).toString().contains(TRACK), "search finds a provider track");
            MusicBrowserTest.run(p, "details", "open", TRACK);
            h.expect(() -> h.pending != null && h.key() != null && h.detail().get("favorite") == null,
                "the heart waits for a library lookup before offering a change");
            h.pending.onResult(true, null, null);
            h.expect(() -> h.heart(false), "a missing library item overrides the stale search heart");
            String first = h.key();
            MusicBrowserTest.run(p, "details", "favorite", first);
            MusicBrowserTest.run(p, "details", "favorite", first);
            h.expect(() -> h.reads >= 2 && h.heart(true) && !first.equals(h.key()) &&
                h.writes.equals(List.of("music/favorites/add_item {item=" + TRACK + "}")),
                "a double tap saves the complete provider URI once and reads the new library state");

            h.deny = true;
            String saved = h.key();
            int reads = h.reads;
            String clear = "music/favorites/remove_item {library_item_id=73, media_type=track}";
            MusicBrowserTest.run(p, "details", "favorite", first);
            MusicBrowserTest.run(p, "details", "favorite", saved);
            h.expect(() -> h.reads > reads && h.heart(true) && h.writes.size() == 2 && clear.equals(h.writes.get(1)) &&
                String.valueOf(h.detail().get("favoriteNote")).contains("Permission denied"),
                "a refused removal uses the library ID, shows the reason and rechecks the heart");
            h.deny = false;
            MusicBrowserTest.run(p, "details", "favorite", h.key());
            h.expect(() -> h.heart(false) && h.writes.size() == 3 && clear.equals(h.writes.get(2)),
                "only a fresh tap clears the saved favorite");

            MusicBrowserTest.run(p, "tab", "favorites");
            h.expect(() -> MusicBrowserTest.browserItems(h).toString().contains(ALBUM), "the album is still a favorite");
            MusicBrowserTest.run(p, "details", "open", ALBUM);
            h.expect(() -> h.heart(true), "an album already in the library gets its own heart lookup");
            MusicBrowserTest.run(p, "details", "favorite", h.key());
            h.expect(() -> h.heart(false) && h.writes.size() == 4 &&
                h.writes.get(3).equals("music/favorites/remove_item {library_item_id=0, media_type=album}") &&
                !h.cards.get("fav").get("items").toString().contains(ALBUM), "removing an album refreshes the Music page");
            MusicBrowserTest.run(p, "details", "back", h.key());
            h.expect(() -> h.detail().isEmpty() && MusicBrowserTest.browserItems(h).isEmpty() && h.ma.isEmpty() &&
                h.ha.isEmpty() && h.actions == 0 && h.writes.size() == 4,
                "the browser's Favorites refreshes without playback, retries or library deletion");
        } finally { p.stop(); }
    }
}
