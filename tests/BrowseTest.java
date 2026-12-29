import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Requests and responses for large library tabs and filtered search. */
final class BrowseTest {
    private static class Host extends MusicBrowserTest.Fake {
        volatile int loads;
        volatile CommandCallback pending;
        volatile Map<String, Object> request = Map.of();
        Host() throws Exception {}

        @Override public void maCall(String c, Map<String, Object> a, CommandCallback cb) {
            if (c.equals("music/tracks/library_items") || c.equals("music/audiobooks/library_items")) {
                loads++;
                request = a;
                int start = (int) a.get("offset");
                int total = Boolean.TRUE.equals(a.get("favorite")) ? 1 : 28;
                List<Object> rows = new ArrayList<>();
                for (int i = start; i < Math.min(total, start + (int) a.get("limit")); i++)
                    rows.add(c.contains("/tracks/")
                        ? Map.of("name", "Track " + i, "uri", "library://track/" + i,
                            "artists", List.of(Map.of("name", "Artist " + i)))
                        : Map.of("name", "Book " + i, "uri", "library://audiobook/" + i,
                            "authors", List.of("Author A", Map.of("name", "Author B"))));
                cb.onResult(true, rows, null);
            } else if (c.equals("music/search")) {
                request = a;
                if ("slow".equals(a.get("search_query"))) { pending = cb; return; }
                if ("large".equals(a.get("search_query"))) {
                    Map<String, Object> groups = new HashMap<>();
                    for (String kind : List.of("artists", "tracks", "albums", "playlists", "radio", "podcasts", "audiobooks"))
                        groups.put(kind, Collections.nCopies(6, Map.of("name", "A long result", "uri", "files://track/3",
                            "image", Map.of("proxy_id", "x".repeat(2300)))));
                    cb.onResult(true, groups, null);
                    return;
                }
                List<Object> tracks = new ArrayList<>();
                for (int i = 0; i < 30; i++) tracks.add(Map.of("name", "Song " + i, "uri", "files://track/" + i));
                cb.onResult(true, Map.of("tracks", tracks, "audiobooks", List.of(
                    Map.of("name", "Book result", "uri", "library://audiobook/1", "authors", List.of("Pat")))), null);
            } else super.maCall(c, a, cb);
        }

        Map<?, ?> controls() { return (Map<?, ?>) cards.get("lib").getOrDefault("browse", Map.of()); }
        Map<?, ?> detail() { return (Map<?, ?>) cards.get("lib").getOrDefault("detail", Map.of()); }
        String key() { return (String) controls().get("key"); }
        List<?> items() { return MusicBrowserTest.browserItems(this); }
        void expect(BooleanSupplier condition, String what) throws Exception {
            for (int i = 0; i < 150 && !condition.getAsBoolean(); i++) Thread.sleep(20);
            if (!condition.getAsBoolean()) throw new AssertionError(what + ": " + controls() + " " + request + " " + logs);
            System.out.println("ok    " + what);
        }
    }

    static void run() throws Exception {
        Host h = new Host();
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            h.expect(() -> h.loads == 0, "tracks and audiobooks stay unloaded until requested");
            MusicBrowserTest.run(p, "tab", "tracks");
            h.expect(() -> h.items().size() == 24 && h.items().get(0).toString().contains("Artist 0") &&
                Boolean.TRUE.equals(h.controls().get("newer")) && h.request.equals(Map.of(
                    "limit", 25, "offset", 0, "order_by", "sort_name")), "Tracks requests a single page and one lookahead");
            String old = h.key();
            MusicBrowserTest.run(p, "tab", "tracks", "newer", old);
            h.expect(() -> h.items().size() == 4 && h.items().get(0).toString().contains("Track 24") &&
                Boolean.FALSE.equals(h.controls().get("newer")), "the next page starts with the lookahead track");
            MusicBrowserTest.run(p, "tab", "tracks", "older", old);
            MusicBrowserTest.run(p, "details", "open", "library://track/24");
            h.expect(() -> h.detail().get("main") instanceof Map &&
                Boolean.TRUE.equals(((Map<?, ?>) h.detail().get("main")).get("track")) && h.loads == 2 &&
                h.controls().isEmpty(), "a stale page command cannot displace the chosen track or its preview");
            MusicBrowserTest.run(p, "details", "back", (String) h.detail().get("key"));
            h.expect(() -> Integer.valueOf(2).equals(h.controls().get("page")) && h.loads == 2,
                "Back returns to the same page without loading it again");
            MusicBrowserTest.run(p, "tab", "tracks", "older", h.key());
            h.expect(() -> h.items().size() == 24 && Integer.valueOf(1).equals(h.controls().get("page")),
                "Previous returns to page one");
            MusicBrowserTest.run(p, "tab", "tracks", "favorites", h.key());
            h.expect(() -> h.items().size() == 1 && Boolean.TRUE.equals(h.request.get("favorite")),
                "Tracks can show only songs with a heart");
            MusicBrowserTest.run(p, "tab", "tracks", "recent", h.key());
            h.expect(() -> h.items().size() == 24 && "timestamp_added_desc".equals(h.request.get("order_by")) &&
                !h.request.containsKey("favorite"), "newly added tracks use the library's date order");
            MusicBrowserTest.run(p, "tab", "audiobooks");
            h.expect(() -> "audiobooks".equals(h.controls().get("category")) && !h.items().isEmpty() &&
                h.items().get(0).toString().contains("Author A, Author B") && "all".equals(h.controls().get("filter")),
                "Audiobooks show authors from names and artist records");
            MusicBrowserTest.run(p, "details", "open", "library://audiobook/0");
            h.expect(() -> h.detail().get("main") instanceof Map &&
                Boolean.FALSE.equals(((Map<?, ?>) h.detail().get("main")).get("track")), "books offer playback without a song preview");
            MusicBrowserTest.run(p, "choose", "play", (String) h.detail().get("key"), "main", "-");
            h.expect(() -> h.ma.equals(List.of("player_queues/play_media {media=library://audiobook/0, option=replace, queue_id=qa}")),
                "Music Assistant receives the whole book for playback and resume");
            MusicBrowserTest.run(p, "search", "slow");
            h.expect(() -> h.pending != null, "the first search is pending");
            MusicBrowserTest.run(p, "search", "new");
            h.expect(() -> h.items().size() == 6 && h.cards.get("lib").get("sections").toString().contains("Book result") &&
                ((List<?>) h.request.get("media_types")).contains("audiobook"), "mixed search includes books and songs");
            MusicBrowserTest.run(p, "tab", "search", "tracks", h.key());
            h.expect(() -> h.items().size() == 25 && h.request.equals(Map.of("media_types", List.of("track"),
                "search_query", "new", "limit", 25)) && !h.cards.get("lib").get("sections").toString().contains("Book result")
                && h.logs.isEmpty(), "a category requests up to 25 matches for the latest search");
            h.pending.onResult(false, null, "old search");
            MusicBrowserTest.run(p, "details", "open", "files://track/24");
            h.expect(() -> h.detail().get("main") instanceof Map && h.detail().toString().contains("Song 24"),
                "a late search reply leaves the newer result selectable");
            MusicBrowserTest.run(p, "search", "large");
            h.expect(() -> "large".equals(h.cards.get("lib").get("query")) && h.items().size() == 3 &&
                MusicBrowserTest.json(h.cards.get("lib").get("sections")).length() < 35_000 && h.logs.isEmpty(),
                "mixed search sections share one card data budget");
        } finally { p.stop(); }
        artist(false);
        artist(true);
    }

    private static final class ArtistHost extends Host {
        final boolean paged;
        int albums, opened;

        ArtistHost(boolean paged) throws Exception { this.paged = paged; favoriteArtists = 1; }

        @Override public void maCall(String c, Map<String, Object> args, CommandCallback cb) {
            if (c.equals("info")) {
                cb.onResult(true, Map.of("base_url", "http://ma", "server_version", paged ? "2.11.2" : "2.10.16"), null);
                return;
            }
            boolean opening = c.equals("music/albums/album_tracks");
            if (!opening && !c.equals("music/artists/artist_tracks") && !c.equals("music/artists/artist_albums")) {
                super.maCall(c, args, cb);
                return;
            }
            int offset = (int) args.getOrDefault("offset", 0);
            if (paged ? !Integer.valueOf(13).equals(args.get("limit")) || !args.containsKey("offset")
                      : args.containsKey("limit") || args.containsKey("offset"))
                throw new AssertionError("Unsupported pagination " + args);
            if (opening) {
                opened++;
                if (!"files".equals(args.get("provider_instance_id_or_domain")) || !"disc/12".equals(args.get("item_id")))
                    throw new AssertionError("Wrong album " + args);
                cb.onResult(true, List.of(Map.of("name", "Inside", "uri", "files://track/8")), null);
                return;
            }
            if (!"library".equals(args.get("provider_instance_id_or_domain")) || !"0".equals(args.get("item_id")))
                throw new AssertionError("Wrong artist " + args);
            if (c.equals("music/artists/artist_tracks")) {
                cb.onResult(true, List.of(Map.of("name", "Single", "uri", "files://track/7")), null);
            } else {
                albums++;
                List<Object> rows = new ArrayList<>();
                for (int i = offset; i < 13; i++)
                    rows.add(Map.of("name", "Album " + i, "year", 2000 + i, "uri", "files://album/disc/" + i));
                cb.onResult(true, rows, null);
            }
        }

        String detailKey() { return (String) detail().get("key"); }
        List<?> rows() {
            Object rows = detail().get("items");
            return rows instanceof List ? (List<?>) rows : List.of();
        }
    }

    private static void artist(boolean paged) throws Exception {
        ArtistHost h = new ArtistHost(paged);
        MusicBrowser p = MusicBrowserTest.started(h);
        String version = paged ? "2.11" : "2.10";
        try {
            MusicBrowserTest.run(p, "details", "open", "library://artist/0");
            h.expect(() -> Boolean.TRUE.equals(h.detail().get("artist")) && h.rows().toString().contains("Single"),
                version + " opens an artist on Tracks");
            MusicBrowserTest.run(p, "details", "albums", h.detailKey());
            h.expect(() -> Boolean.TRUE.equals(h.detail().get("albums")) && h.rows().size() == 12 &&
                Boolean.TRUE.equals(h.detail().get("newer")), version + " lists the first 12 albums");
            String first = h.detailKey();
            MusicBrowserTest.run(p, "details", "openAlbum", first, "12");
            MusicBrowserTest.run(p, "details", "newer", first);
            h.expect(() -> Integer.valueOf(12).equals(h.detail().get("offset")) && h.rows().toString().contains("2012")
                && h.opened == 0 && h.albums == (paged ? 2 : 1), version + " pages albums and rejects an offscreen choice");
            String page = h.detailKey();
            String index = (String) ((Map<?, ?>) h.rows().get(0)).get("index");
            MusicBrowserTest.run(p, "details", "openAlbum", first, "0");
            MusicBrowserTest.run(p, "details", "openAlbum", page, index);
            h.expect(() -> h.rows().toString().contains("Inside") && h.opened == 1 && h.ma.isEmpty() &&
                h.detail().get("main").toString().contains("Album 12"), version + " opens the selected album without playback");
            MusicBrowserTest.run(p, "details", "back", h.detailKey());
            h.expect(() -> h.rows().toString().contains("Album 12") && !page.equals(h.detailKey()) &&
                Integer.valueOf(12).equals(h.detail().get("offset")) && h.albums == (paged ? 2 : 1),
                version + " Back restores the artist's album page with a fresh key");
            MusicBrowserTest.run(p, "details", "tracks", h.detailKey());
            h.expect(() -> h.rows().toString().contains("Single") && Integer.valueOf(0).equals(h.detail().get("offset")),
                version + " switching back to Tracks discards the album list");
            MusicBrowserTest.run(p, "details", "back", h.detailKey());
            h.expect(() -> h.detail().isEmpty() && h.items().toString().contains("library://artist/0") && h.logs.isEmpty(),
                version + " Back from the artist restores Favorites");
        } finally { p.stop(); }
    }
}
