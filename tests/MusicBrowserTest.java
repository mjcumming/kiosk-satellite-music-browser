import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import me.jxl.kiosk.plugins.CardRenderer;
import me.jxl.kiosk.plugins.CardSurface;
import me.jxl.kiosk.plugins.PluginHost;

/** Runs the plugin against a pretend Music Assistant and Home Assistant. Run it with tools/test.py. */
public final class MusicBrowserTest {
    static class Fake implements PluginHost {
        final Map<String, Map<String, Object>> cards = new ConcurrentHashMap<>();
        final List<String> states = new CopyOnWriteArrayList<>(), ha = new CopyOnWriteArrayList<>(), logs = new CopyOnWriteArrayList<>();
        volatile boolean online = true, silent;
        volatile String refusal, joinRefusal;
        final List<String> ma = new CopyOnWriteArrayList<>();
        /** Three speakers that can play together, a television that can't, and some that must not show. */
        final Map<String, Map<String, Object>> speakers = new ConcurrentHashMap<>();
        final java.nio.file.Path kept;
        String[] offered = {};
        int actions;
        final List<Long> asked = new CopyOnWriteArrayList<>();
        final List<Long> times = new CopyOnWriteArrayList<>();
        Fake() throws Exception {
            kept = java.nio.file.Files.createTempDirectory("music");
            for (String id : new String[] {"a", "b", "c"}) speaker("q" + id, "Room " + id, "qa", "qb", "qc");
            speaker("tv", "TV");
            speaker("hidden", "Hidden").put("hide_in_ui", true);
            speaker("away", "Away").put("available", false);
            speaker("lamp", "Lamp").put("type", "light");
        }
        Map<String, Object> speaker(String id, String name, String... with) {
            Map<String, Object> p = new ConcurrentHashMap<>();
            p.put("player_id", id); p.put("name", name); p.put("type", "player"); p.put("available", true); p.put("enabled", true);
            p.put("volume_level", id.equals("qa") ? 0 : id.equals("qb") ? 3 : 20); p.put("volume_muted", false); p.put("playback_state", "idle");
            p.put("can_group_with", Arrays.asList(with)); p.put("group_members", Collections.emptyList());
            speakers.put(id, p);
            return p;
        }
        @Override public void maSubscribe(String key, Map<String, Object> filter, CommandCallback cb) { cb.onResult(true, null, null); }
        @Override public void unsubscribe(String event) {}
        @Override public String dataDirectory() { return kept.toString(); }
        @Override public void setSettingChoices(String key, String[] ids, String[] labels) { offered = ids; }
        @Override public void runAction(String setting, CommandCallback cb) { actions++; cb.onResult(true, null, null); }
        volatile int library = 3;
        volatile String item = "old";
        final List<Map<String, Object>> podcasts = new ArrayList<>();
        boolean podcastFailure;
        int favoriteAlbums, favoriteArtists;

        @Override public void executeCommand(String c, Map<String, Object> a, CommandCallback cb) { cb.onResult(false, null, "no"); }
        @Override public void subscribe(String event) {}
        @Override public void haCall(Map<String, Object> m, CommandCallback cb) {
            if ("config/entity_registry/get".equals(m.get("type"))) { cb.onResult(true, Collections.singletonMap("unique_id", "q" + String.valueOf(m.get("entity_id")).substring(13)), null); return; }
            ha.add(m.get("service") + " " + m.get("service_data"));
            cb.onResult(true, null, null);
        }
        @Override public void maCall(String c, Map<String, Object> a, CommandCallback cb) {
            long now = System.currentTimeMillis();
            if (asked.stream().filter(t -> now - t < 1000).count() >= 20) throw new IllegalStateException("At most 20 KS commands per second");
            asked.add(now);
            if (!online) { cb.onResult(false, null, "unreachable: no answer"); return; }
            if (c.equals("players/all")) { cb.onResult(true, new ArrayList<>(speakers.values()), null); return; }
            if (c.startsWith("players/cmd") || c.endsWith("play_media") || c.endsWith("transfer")) ma.add(c + " " + new TreeMap<>(a));
            if (c.endsWith("transfer") || c.equals("players/cmd/set_members") && joinRefusal != null) { cb.onResult(joinRefusal == null, null, joinRefusal); return; }
            if (c.equals("player_queues/play_media")) {
                if (refusal != null) { cb.onResult(false, null, refusal); return; }
                if (!silent) item = "new" + System.nanoTime();
                cb.onResult(true, null, null);
            } else if (c.startsWith("players/cmd/")) cb.onResult(true, null, null);
            else if (c.equals("info")) cb.onResult(true, Collections.singletonMap("base_url", "http://ma"), null);
            else if (c.equals("player_queues/get")) {
                Map<String, Object> q = new HashMap<>();
                q.put("state", "playing");
                q.put("current_item", Collections.singletonMap("queue_item_id", item));
                cb.onResult(true, q, null);
            } else if (c.equals("music/recently_played_items")) {
                List<Object> rows = new ArrayList<>();
                for (String[] r : new String[][] {{"radio", "9", "KBIA"}, {"track", "4", "A song"}, {"album", "7", "Blue"}, {"radio", "9", "KBIA"}}) {
                    Map<String, Object> row = new HashMap<>();
                    row.put("media_type", r[0]); row.put("item_id", r[1]); row.put("provider", "library"); row.put("name", r[2]);
                    rows.add(row);
                }
                cb.onResult(true, rows, null);
            } else if (c.equals("music/podcasts/library_items")) {
                if (podcastFailure || !"sort_name".equals(a.get("order_by"))) { cb.onResult(false, null, "2: unavailable"); return; }
                List<Object> rows = new ArrayList<>();
                for (Map<String, Object> show : podcasts)
                    if (!Boolean.TRUE.equals(a.get("favorite")) || Boolean.TRUE.equals(show.get("favorite"))) rows.add(show);
                int start = Math.min(rows.size(), (int) a.getOrDefault("offset", 0));
                int end = Math.min(rows.size(), start + (int) a.getOrDefault("limit", rows.size()));
                cb.onResult(true, rows.subList(start, end), null);
            } else if (Boolean.TRUE.equals(a.get("favorite")) && (c.equals("music/albums/library_items") || c.equals("music/artists/library_items"))) {
                List<Object> rows = new ArrayList<>();
                boolean album = c.contains("albums");
                for (int i = 0; i < (album ? favoriteAlbums : favoriteArtists); i++)
                    rows.add(Map.of("uri", "library://" + (album ? "album/" : "artist/") + i, "name", "Music " + i));
                cb.onResult(true, rows, null);
            } else if (c.endsWith("library_items")) {
                List<Object> rows = new ArrayList<>();
                int from = a.get("offset") == null ? 0 : (Integer) a.get("offset"), limit = (Integer) a.get("limit");
                boolean none = a.containsKey("favorite") || !c.contains("playlists");
                for (int i = from; !none && i < Math.min(library, from + limit); i++) {
                    Map<String, Object> row = new HashMap<>();
                    char[] wide = new char[60];
                    Arrays.fill(wide, 'é');
                    row.put("uri", "library://playlist/" + i);
                    row.put("name", new String(wide));
                    row.put("owner", new String(wide));
                    row.put("sort_name", new String(wide));
                    rows.add(row);
                }
                cb.onResult(true, rows, null);
            } else cb.onResult(false, null, "2: not found");
        }
        CardRenderer.Factory ruler;
        @Override public void publishCardRenderer(String key, CardRenderer.Factory factory) { ruler = factory; }
        @Override public void publishCardData(String key, Map<String, Object> data) {
            cards.put(key, data);
            long now = System.currentTimeMillis();
            times.add(now);
            if (times.stream().filter(t -> now - t < 1000).count() > 10) throw new IllegalStateException("too many changes");
            int bytes = 0;
            for (Object d : cards.values()) bytes += json(d).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (bytes > 64 * 1024) throw new IllegalArgumentException("too large: " + bytes);
            if (key.equals("ui")) states.add(String.valueOf(data.get("state")));
        }
        @Override public void showWindow(String t, String m, String b) {}
        @Override public void hideWindow() {}
        @Override public void log(String m) { logs.add(m); }
    }

    static String json(Object o) {
        StringBuilder s = new StringBuilder();
        if (o instanceof Map) { for (Map.Entry<?, ?> e : ((Map<?, ?>) o).entrySet()) s.append('"').append(e.getKey()).append("\":").append(json(e.getValue())).append(','); return "{" + s + "}"; }
        if (o instanceof List) { for (Object v : (List<?>) o) s.append(json(v)).append(','); return "[" + s + "]"; }
        return o instanceof String ? '"' + (String) o + '"' : String.valueOf(o);
    }

    static Map<String, Object> sizes(double music, double browser) {
        Map<String, Object> sizes = new HashMap<>();
        sizes.put("music", music);
        sizes.put("browser", browser);
        return sizes;
    }
    /** A card drawn this many pixels wide, on an Echo Show's 1.33 pixels to a dp. */
    static CardRenderer wide(Fake host, String card, int pixels) throws Exception {
        Map<String, Object> sizes = new HashMap<>();
        sizes.put("density", 1.33125f);
        sizes.put("width", pixels);
        sizes.put("height", 1);
        CardSurface surface = (CardSurface) java.lang.reflect.Proxy.newProxyInstance(CardSurface.class.getClassLoader(), new Class<?>[] {CardSurface.class},
            (self, method, args) -> sizes.get(method.getName()));
        CardRenderer one = host.ruler.create(surface, Collections.singletonMap("card", card));
        one.onFrame(surface, 0);
        Thread.sleep(300);
        return one;
    }

    static MusicBrowser started(Fake host) throws Exception { return started(host, Collections.emptyMap()); }
    static MusicBrowser started(Fake host, Map<String, Object> settings) throws Exception {
        MusicBrowser plugin = new MusicBrowser();
        plugin.start(host, settings);
        Thread.sleep(1500);
        return plugin;
    }
    static void run(MusicBrowser p, String command, String... args) { p.execute(command, Collections.singletonMap("args", (Object) Arrays.asList(args))); }
    static void play(MusicBrowser p) { run(p, "play", "library://playlist/1", "One", "-"); }
    static void check(boolean ok, String what, Object seen) { System.out.println((ok ? "ok    " : "FAIL  ") + what + (ok ? "" : ": " + seen)); if (!ok) failed = true; }
    static boolean failed;

    public static void main(String[] x) throws Exception {
        Fake host = new Fake();
        MusicBrowser p = started(host);
        play(p);
        Thread.sleep(500);
        check(host.states.contains("playing"), "a play that starts says Playing", host.states);
        check(host.ha.isEmpty() && host.ma.size() == 1, "a play leaves the other rooms and every volume alone", host.ha + " " + host.ma);
        run(p, "tab", "albums");
        Thread.sleep(200);
        check("Nothing here yet.".equals(host.cards.get("lib").get("note")), "an empty shelf says so, also after a play", host.cards.get("lib").get("note"));
        check(host.ma.get(0).contains("media=library://playlist/1,"), "a playlist plays as it is", host.ma);
        host.ma.clear();
        run(p, "play", "library://artist/3", "Three", "-");
        Thread.sleep(500);
        check(host.ma.toString().contains("media=radio_playlist://playlist/library://artist/3,") && !host.ma.toString().contains("radio_mode"),
            "an artist carries on with music like it, as a radio playlist", host.ma);
        p.stop();

        host = new Fake();
        p = started(host);
        host.silent = true;
        play(p);
        Thread.sleep(34_000);
        check(!host.states.contains("playing") && host.states.contains("failed"), "a failed play doesn't count the old music", host.states);
        p.stop();

        host = new Fake();
        p = started(host);
        host.refusal = "12: Busy on A. Stop it there first.";
        play(p);
        Thread.sleep(300);
        check("Busy on A. Stop it there first.".equals(host.cards.get("ui").get("why")), "a refused play shows the reason given", host.cards.get("ui"));
        p.stop();

        host = new Fake();
        p = started(host);
        host.speakers.get("qa").put("group_members", Arrays.asList("qa", "qb", "qc"));
        update(p, host, "qa");
        play(p);
        Thread.sleep(300);
        check(host.ma.size() == 1 && host.ma.get(0).contains("queue_id=qa"), "Play on a group leader keeps its followers", host.ma);
        host.ma.clear();
        host.speakers.get("qa").put("group_members", Collections.emptyList());
        host.speakers.get("qa").put("synced_to", "qb");
        update(p, host, "qa");
        run(p, "play", "library://playlist/1", "Stale", "-", "qa");
        run(p, "play", "library://playlist/2", "Two", "-");
        Thread.sleep(300);
        check(host.ma.size() == 1 && host.ma.get(0).contains("queue_id=qb") && host.ma.get(0).contains("playlist/2"),
            "a follower plays on the shared queue and ignores a tap from the old destination", host.ma);
        host.ma.clear();
        host.speakers.get("qa").put("synced_to", "missing");
        update(p, host, "qa");
        play(p);
        Thread.sleep(300);
        check(host.ma.isEmpty() && host.states.contains("failed"), "a missing group leader never redirects Play to the follower", host.ma);
        host.speakers.get("qa").remove("synced_to");
        update(p, host, "qa");
        run(p, "everywhere");
        play(p);
        Thread.sleep(400);
        check(host.ma.size() == 4 && host.ma.toString().startsWith("[players/cmd/stop {player_id=qb}, players/cmd/stop {player_id=qc}, players/cmd/set_members {player_ids_to_add=[qb, qc], target_player=qa}"), "Everywhere ends what its rooms played, then joins them, and leaves the television alone", host.ma);
        host.ma.clear();
        host.speakers.get("qa").put("playback_state", "playing");
        host.speakers.get("qb").put("synced_to", "qa");
        update(p, host, "qb");
        update(p, host, "qa");
        update(p, host, "qc");
        check(host.ma.toString().equals("[players/cmd/set_members {player_ids_to_add=[qc], target_player=qa}]"), "a room that was left out joins when it can", host.ma);
        p.stop();

        host = new Fake();
        p = started(host);
        check(room(host).get("offer") == null, "no other room is offered while none plays", room(host));
        Map<String, Object> song = new HashMap<>();
        song.put("title", "Crab"); song.put("artist", "Pool Girl");
        host.speakers.get("qb").put("playback_state", "playing");
        host.speakers.get("qb").put("current_media", song);
        update(p, host, "qb");
        Map<?, ?> offer = (Map<?, ?>) room(host).get("offer");
        check(offer != null && "qb".equals(offer.get("key")) && "Room b".equals(offer.get("room")) && "Crab · Pool Girl".equals(offer.get("song")), "an idle room is offered the music of a room that plays", room(host));
        run(p, "join", "qb");
        Thread.sleep(300);
        check(host.ma.toString().equals("[players/cmd/set_members {player_ids_to_add=[qa], target_player=qb}]"), "Join adds the picked room to the other room's group", host.ma);
        check("Joining…".equals(((Map<?, ?>) room(host).get("offer")).get("note")), "the player says Joining while Music Assistant works", room(host));
        host.ma.clear();
        run(p, "move", "qb", "qc");
        Thread.sleep(100);
        check(host.ma.isEmpty(), "a Move here button from another room has expired", host.ma);
        run(p, "move", "qb", "qa");
        Thread.sleep(300);
        check(host.ma.toString().equals("[player_queues/transfer {auto_play=true, source_queue_id=qb, target_queue_id=qa}]"), "Move here hands the other room's queue to the picked room", host.ma);
        host.ma.clear();
        host.joinRefusal = "Can't group those.";
        run(p, "join", "qb");
        Thread.sleep(300);
        check("Can't group those.".equals(((Map<?, ?>) room(host).get("offer")).get("note")), "a refused Join shows the reason", room(host));
        host.speakers.get("qa").put("synced_to", "qb");
        host.speakers.get("qa").put("playback_state", "playing");
        update(p, host, "qa");
        check(room(host).get("offer") == null && "Crab".equals(room(host).get("title")), "once joined, the player shows the music and no offer", room(host));
        check("Room b".equals(room(host).get("follows")), "a joined room says whose group it follows", room(host));
        host.ma.clear();
        run(p, "leave", "qa", "qc");
        Thread.sleep(100);
        check(host.ma.isEmpty(), "a Leave button from a different group has expired", host.ma);
        run(p, "leave", "qa", "qb");
        Thread.sleep(300);
        check(host.ma.toString().equals("[players/cmd/ungroup {player_id=qa}]"), "Leave takes only the picked room out of the group", host.ma);
        host.speakers.get("qa").remove("synced_to");
        host.speakers.get("qa").put("playback_state", "idle");
        update(p, host, "qa");
        check(room(host).get("follows") == null && room(host).get("offer") != null, "after Leave, the room is offered the music again", room(host));
        host.ma.clear();
        run(p, "leave");
        Thread.sleep(300);
        check(host.ma.isEmpty(), "Leave does nothing in a room that follows no group", host.ma);
        run(p, "everywhere");
        Thread.sleep(400);
        check(room(host).get("offer") == null, "Everywhere offers no other room", room(host));
        p.stop();

        host = new Fake();
        p = started(host);
        Thread.sleep(300);
        Map<String, Object> fav = host.cards.get("fav");
        check(String.valueOf(fav.get("recent")).matches(".*library://radio/9.*library://album/7.*") && !String.valueOf(fav.get("recent")).contains("song")
              && ((List<?>) fav.get("recent")).size() == 2, "Recent is newest first, once each, without single songs", fav.get("recent"));
        check(((List<?>) fav.get("lists")).size() == 3 && fav.get("listsNote") == null, "Playlists has the library's playlists", fav.get("lists"));
        p.stop();

        host = new Fake();
        host.online = false;
        p = started(host);
        check(String.valueOf(host.cards.get("fav").get("note")).startsWith("Couldn"), "Favorites says when Music Assistant is away", host.cards.get("fav"));
        p.stop();

        host = new Fake();
        p = started(host);
        run(p, "everywhere");
        for (int i = 0; i < 5; i++) run(p, "volume", "up");
        Thread.sleep(600);
        check(host.ma.size() == 3 && host.ma.toString().contains("volume_level=5}") && host.ma.toString().contains("volume_level=8}") && host.ma.toString().contains("volume_level=45}"), "five quick volume taps become one change a speaker", host.ma);
        p.stop();

        host = new Fake();
        host.library = 2500;   // More pages than may be asked for in a second.
        p = started(host);
        run(p, "tab", "playlists");
        for (int i = 0; i < 3; i++) run(p, "more");
        Thread.sleep(400);
        Thread.sleep(1200);
        check(host.logs.isEmpty() && "playlists".equals(host.cards.get("lib").get("tab")), "a big library fits in what may be published", host.logs);
        p.stop();
        podcasts();
        PlaybackQueueTest.run();
        RoomPanelTest.run();
        BrowseTest.run();
        FavoriteTest.run();
        DestinationTest.run();
        ExploreTest.run();
        PlaylistEditorTest.run();
        SoundPanelTest.run();
        SelectionTest.run();
        io.github.mjcumming.musicbrowser.DjPreviewTest.run();
        rooms();
        System.exit(failed ? 1 : 0);
    }

    static List<?> browserItems(Fake host) {
        List<?> sections = (List<?>) host.cards.get("lib").get("sections");
        return sections.isEmpty() ? Collections.emptyList() : (List<?>) ((Map<?, ?>) sections.get(0)).get("items");
    }

    static void openPodcasts(MusicBrowser p, Fake host) throws Exception {
        run(p, "tab", "podcasts");
        for (int i = 0; i < 100 && !"podcasts".equals(host.cards.get("lib").get("tab")); i++) Thread.sleep(20);
    }

    static void podcasts() throws Exception {
        Map<String, Object> show = Map.of("uri", "library://podcast/9", "name", "Night Sky", "sort_name", "night sky",
            "publisher", "Observatory", "image", Map.of("proxy_id", "moon"), "favorite", true);
        Fake host = new Fake();
        host.favoriteAlbums = 1;
        host.podcasts.add(Map.of("uri", "library://podcast/4", "name", "Birds", "sort_name", "birds", "favorite", false));
        host.podcasts.add(show);
        MusicBrowser p = started(host);
        for (Object items : Arrays.asList(host.cards.get("fav").get("items"), browserItems(host)))
            check(((List<?>) items).size() == 2 && items.toString().matches(".*library://album/0.*library://podcast/9.*"),
                "Favorites includes the album and only the podcast with a heart", items);
        openPodcasts(p, host);
        List<?> shows = browserItems(host);
        check(shows.size() == 2 && shows.toString().matches(".*library://podcast/4.*library://podcast/9.*"),
            "Podcasts shows the library in name order, including shows without a heart", shows);
        if (shows.size() == 2) {
            Map<?, ?> tile = (Map<?, ?>) shows.get(1);
            Map<?, ?> bare = (Map<?, ?>) shows.get(0);
            check("Night Sky".equals(tile.get("name")) && "Observatory".equals(tile.get("sub")) && "moon".equals(tile.get("img"))
                && "Podcast".equals(bare.get("sub")) && "mdi:podcast".equals(bare.get("icon")), "a podcast shows its publisher and cover or icon", shows);
            run(p, "room", "qb");
            run(p, "play", (String) tile.get("uri"), (String) tile.get("name"), "-");
            for (int i = 0; i < 100 && host.ma.isEmpty(); i++) Thread.sleep(20);
            check(host.ma.toString().equals("[player_queues/play_media {media=library://podcast/9, option=replace, queue_id=qb}]"),
                "one tap plays the podcast itself in the picked room", host.ma);
        }
        p.stop();

        host = new Fake();
        host.favoriteAlbums = host.favoriteArtists = 30;
        host.podcasts.add(show);
        p = started(host);
        check(browserItems(host).size() == 60 && Boolean.TRUE.equals(host.cards.get("lib").get("more")), "a full page of favorites offers Show more", browserItems(host).size());
        run(p, "more");
        for (int i = 0; i < 100 && browserItems(host).size() == 60; i++) Thread.sleep(20);
        check(browserItems(host).size() == 61 && browserItems(host).get(60).toString().contains("library://podcast/9")
            && Boolean.FALSE.equals(host.cards.get("lib").get("more")), "Show more reaches the podcast after 60 music favorites", browserItems(host).size());
        p.stop();

        host = new Fake();
        host.favoriteAlbums = 1;
        host.podcastFailure = true;
        p = started(host);
        Map<?, ?> fav = host.cards.get("fav");
        check(browserItems(host).toString().contains("library://album/0") && fav.get("items").toString().contains("library://album/0")
            && ((List<?>) fav.get("lists")).size() == 3 && fav.get("recentNote") == null, "a failed podcast request leaves music favorites, playlists and Recent available", fav);
        openPodcasts(p, host);
        check("Couldn’t load podcasts.".equals(host.cards.get("lib").get("note")), "the podcast tab reports the failure", host.cards.get("lib").get("note"));
        p.stop();
    }

    static Map<?, ?> room(Fake host) { return host.cards.get("room"); }
    static String names(Fake host) {
        StringBuilder s = new StringBuilder();
        for (Object b : (List<?>) room(host).get("rooms")) s.append(((Map<?, ?>) b).get("name")).append(((Map<?, ?>) b).get("on") == Boolean.TRUE ? "* " : " ");
        return s.toString().trim();
    }
    static void update(MusicBrowser p, Fake host, String id) throws Exception {
        Map<String, Object> e = new HashMap<>();
        e.put("type", "event"); e.put("event", "player_updated"); e.put("objectId", id); e.put("data", new HashMap<>(host.speakers.get(id)));
        p.onEvent("ks.ma.subscription.players", e);
        Thread.sleep(400);
    }
    static Map<String, Object> row(String id, String name) { Map<String, Object> r = new HashMap<>(); r.put("speaker", id); r.put("name", name); return r; }

    /** The rooms, as found and as set. */
    static void rooms() throws Exception {
        Fake host = new Fake();
        MusicBrowser p = started(host);
        check(names(host).equals("Room a* Room b Room c More…"), "every usable speaker shows, and the rest wait behind More", names(host));
        check(host.offered.length == 4, "the settings offer the same speakers", host.offered.length);
        run(p, "room", "more");
        Thread.sleep(400);
        check(names(host).equals("TV Everywhere More…"), "More shows the next ones", names(host));
        run(p, "room", "qb");
        Thread.sleep(300);
        p.stop();
        host.speakers.remove("tv");
        p = started(host);
        check("Room b".equals(room(host).get("name")) && names(host).equals("Room a Room b* Room c Everywhere"), "the picked room outlives a restart", names(host));

        Map<String, Object> media = new HashMap<>();
        media.put("title", "Song"); media.put("image_url", "/imageproxy/x"); media.put("duration", 200);
        host.speakers.get("qa").put("current_media", media);
        host.speakers.get("qa").put("playback_state", "playing");
        host.speakers.get("qa").put("group_members", Arrays.asList("qa", "qb"));
        host.speakers.get("qb").put("synced_to", "qa");
        host.speakers.get("qb").put("can_group_with", Collections.emptyList());
        update(p, host, "qa");
        update(p, host, "qb");
        check("Song".equals(room(host).get("title")) && "http://ma/imageproxy/x".equals(room(host).get("art")), "a room that follows another shows its song", room(host));
        check(names(host).endsWith("Everywhere"), "Everywhere stays while rooms play together", names(host));
        String currentSeek = (String) room(host).get("seekKey");
        host.ma.clear();
        run(p, "playPause", "seek", currentSeek, "80");
        run(p, "playPause", "seek", currentSeek, "200");
        run(p, "playPause", "seek", currentSeek, "-1");
        Thread.sleep(300);
        check(host.ma.equals(List.of("players/cmd/seek {player_id=qa, position=80}")),
              "dragging progress seeks on the leader within the track duration", host.ma);
        host.ma.clear();
        host.speakers.get("qa").put("current_media", Map.of("title", "Other", "duration", 200));
        update(p, host, "qa");
        run(p, "playPause", "seek", currentSeek, "55");
        Thread.sleep(300);
        check(host.ma.isEmpty(), "a late slider release cannot seek a new track", host.ma);
        host.ma.clear();
        run(p, "next");
        run(p, "off");
        Thread.sleep(300);
        check(host.ma.toString().equals("[players/cmd/next {player_id=qa}, players/cmd/stop {player_id=qa}]"), "next and Music off go to the speaker that leads, once", host.ma);
        for (String id : new String[] {"qa", "qb", "qc"}) {
            host.speakers.get(id).put("can_group_with", Collections.emptyList());
            host.speakers.get(id).remove("synced_to");
            update(p, host, id);
        }
        check(names(host).endsWith("Everywhere"), "Everywhere stays while Music Assistant forgets who can join", names(host));
        host.speakers.get("qb").put("available", false);
        update(p, host, "qb");
        check("Room b".equals(room(host).get("name")) && room(host).get("title") == null, "a speaker that goes away stays picked", room(host));
        host.ma.clear();
        play(p);
        Thread.sleep(300);
        check(host.ma.isEmpty() && host.states.contains("failed"), "and a play there doesn't land in another room", host.ma);
        p.stop();

        host = new Fake();
        Map<String, Object> set = new HashMap<>();
        set.put("rooms", Arrays.asList(row("qc", "Patio"), row("tv", "")));
        set.put("dropdown", "input_select.x");
        set.put("off", Collections.singletonMap("type", "x"));
        p = started(host, set);
        check(names(host).equals("Patio* TV"), "chosen rooms keep their order and names, without Everywhere if they can't join", names(host));
        Map<String, Object> entity = new HashMap<>();
        entity.put("status", "available"); entity.put("state", "TV"); entity.put("attributes", Collections.singletonMap("options", Arrays.asList("Patio", "TV")));
        p.onEvent("ks.ha.entity.input_select.x", entity);
        Thread.sleep(400);
        check(names(host).equals("Patio TV*") && host.ha.isEmpty(), "the dropdown picks the room", names(host));
        run(p, "room", "qc");
        run(p, "off");
        Thread.sleep(300);
        check(host.ha.toString().contains("option=Patio") && host.actions == 1 && host.ma.isEmpty(), "a pick sets the dropdown, and Music off runs the chosen action", host.ha + " " + host.ma);
        p.stop();

        host = new Fake();
        host.speakers.clear();
        p = started(host);
        check("No speakers found in Music Assistant".equals(room(host).get("note")), "no speakers says so", room(host));
        CardRenderer live = wide(host, "music", 1099), browser = wide(host, "browser", 800);
        check(host.cards.get("size").equals(sizes(825, 600)), "each card gets the width it is drawn at", host.cards.get("size"));
        CardRenderer editor = wide(host, "music", 806);
        check(host.cards.get("size").equals(sizes(605, 600)), "the card drawn last counts", host.cards.get("size"));
        editor.onDestroy();
        browser.onDestroy();
        Thread.sleep(400);
        check(host.cards.get("size").equals(sizes(825, 600)), "and the one on the dashboard again when the editor closes", host.cards.get("size"));
        p.stop();
    }
}
