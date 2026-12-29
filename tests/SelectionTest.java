import io.github.mjcumming.musicbrowser.MusicBrowser;
import io.github.mjcumming.musicbrowser.PreviewHarness;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/** Exercise the choices on an album through exactly the commands the card sends. */
final class SelectionTest {
    private static final String ALBUM = "library://album/0", SONG = "library://track/7", OTHER = "files://track/disc/2";

    private static final class Host extends MusicBrowserTest.Fake {
        volatile CommandCallback pending;
        volatile Map<String, Object> saved = Map.of();
        volatile boolean refuseSave;
        final List<String> calls = new CopyOnWriteArrayList<>();

        Host() throws Exception { favoriteAlbums = 1; }

        @Override public void updateSettings(Map<String, Object> values) {
            if (refuseSave) throw new IllegalStateException("Read only");
            saved = new HashMap<>(values);
        }

        @Override public void maCall(String c, Map<String, Object> a, CommandCallback cb) {
            calls.add(c);
            String provider = String.valueOf(a.get("provider_instance_id_or_domain"));
            String id = String.valueOf(a.get("item_id"));
            if (c.equals("music/albums/album_tracks") && provider.equals("library") && id.equals("0")) {
                cb.onResult(true, List.of(Map.of("name", "One", "uri", SONG, "duration", 123),
                    Map.of("name", "Two", "uri", OTHER)), null);
            } else if (c.equals("music/tracks/get") && provider.equals("library") && id.equals("7")) {
                cb.onResult(true, Map.of("provider_mappings", List.of(
                    Map.of("provider_instance", "offline", "item_id", "0", "available", false),
                    Map.of("provider_instance", "files", "item_id", "disc/1"))), null);
            } else if (c.equals("music/tracks/preview") && provider.equals("files")) {
                if (id.equals("disc/2")) pending = cb;
                else cb.onResult(id.equals("disc/1"), "/preview?token=fake_sample", null);
            } else super.maCall(c, a, cb);
        }

        Map<?, ?> detail() { return (Map<?, ?>) cards.get("lib").getOrDefault("detail", Map.of()); }
        Object ui(String key) { return cards.get("ui").get(key); }

        void expect(BooleanSupplier ready, String what) throws Exception {
            for (int i = 0; i < 150 && !ready.getAsBoolean(); i++) Thread.sleep(20);
            if (!ready.getAsBoolean()) throw new AssertionError(what + ": " + cards.get("ui") + " " + ma + " " + calls + " " + logs);
            System.out.println("ok    " + what);
        }
    }

    static void run() throws Exception {
        Host host = new Host();
        PreviewHarness output = new PreviewHarness();
        MusicBrowser p = output.browser;
        p.start(host, Map.of());
        try {
            host.expect(() -> host.cards.containsKey("lib") && MusicBrowserTest.browserItems(host).toString().contains(ALBUM),
                "the album appears in Favorites");
            MusicBrowserTest.run(p, "details", "open", ALBUM);
            host.expect(() -> String.valueOf(host.detail().get("items")).contains("2:03") &&
                String.valueOf(host.detail().get("items")).contains(OTHER), "opening the album lists its songs and duration");
            String key = (String) host.detail().get("key");
            MusicBrowserTest.run(p, "choose", "preview", key, "1", "-");
            host.expect(() -> host.pending != null, "a provider song keeps its full item ID");
            MusicBrowserTest.run(p, "choose", "preview", key, "0", "-");
            host.expect(() -> "playing".equals(host.ui("previewStatus")) && SONG.equals(host.ui("preview")) &&
                "http://ma/preview?token=fake_sample".equals(output.url) && host.ma.isEmpty() && host.ha.isEmpty() &&
                !host.cards.toString().contains("fake_sample"), "a library preview uses an available mapping and keeps its token off the cards");
            Runnable oldEnd = output.ended;
            host.pending.onResult(true, "https://example.invalid/late", null);
            host.pending = null;
            MusicBrowserTest.run(p, "choose", "add", key, "0", "-");
            host.expect(() -> "added".equals(host.ui("state")) && output.starts == 1 && output.url.isEmpty() &&
                host.ma.equals(List.of("player_queues/play_media {media=" + SONG + ", option=add, queue_id=qa}")),
                "Add stops the preview and an earlier reply cannot start another one");

            MusicBrowserTest.run(p, "choose", "preview", key, "1", "-");
            host.expect(() -> host.pending != null, "the second song can be tried again");
            host.pending.onResult(false, null, "no sample");
            host.expect(() -> "failed".equals(host.ui("previewStatus")) && output.starts == 1 && host.ma.size() == 1,
                "an unavailable sample never falls back to room playback");
            MusicBrowserTest.run(p, "choose", "next", key, "1", "-");
            host.expect(() -> "next".equals(host.ui("state")) && host.ma.size() == 2 &&
                host.ma.get(1).equals("player_queues/play_media {media=" + OTHER + ", option=next, queue_id=qa}"),
                "Play next remains available after a failed preview");
            MusicBrowserTest.run(p, "choose", "preview", key, "0", "-");
            host.expect(() -> output.starts == 2 && "playing".equals(host.ui("previewStatus")), "another preview starts");
            oldEnd.run();
            MusicBrowserTest.run(p, "choose", "preview", key, "0", "-");
            host.expect(() -> "".equals(host.ui("previewStatus")) && output.starts == 2 && output.url.isEmpty(),
                "a late completion leaves the new preview running until the second tap stops it");
            MusicBrowserTest.run(p, "choose", "play", "stale", "1", "-");
            MusicBrowserTest.run(p, "choose", "play", key, "0", "-");
            host.expect(() -> host.ma.size() == 3 && host.ma.get(2).equals(
                "player_queues/play_media {media=" + SONG + ", option=replace, queue_id=qa}") && output.url.isEmpty(),
                "Play ignores a stale page and plays only the chosen song without radio");
            MusicBrowserTest.run(p, "choose", "preview", key, "0", "-");
            host.expect(() -> output.starts == 3 && "playing".equals(host.ui("previewStatus")), "the preview can restart after Play");
            p.onEvent("ks.dashboard.cards", Map.of("shown", 0));
            host.expect(() -> output.url.isEmpty() && host.detail().isEmpty() && "".equals(host.ui("preview")) &&
                host.ma.size() == 3 && host.logs.isEmpty(), "leaving the browser releases its preview and closes the album");
        } finally { p.stop(); }
        previewWhilePlaying();
        djPreview();
    }

    private static void djPreview() throws Exception {
        Host host = new Host();
        host.speakers.get("qa").put("synced_to", "qb");
        host.speakers.get("qb").put("group_members", List.of("qb", "qa"));
        for (String id : List.of("qb", "qc")) {
            host.speakers.get(id).put("playback_state", "playing");
            host.speakers.get(id).put("current_media", Map.of("title", "Session " + id));
        }
        PreviewHarness output = new PreviewHarness();
        MusicBrowser p = output.browser;
        p.start(host, Map.of());
        try {
            host.expect(() -> host.cards.containsKey("lib") && MusicBrowserTest.browserItems(host).toString().contains(ALBUM),
                "DJ test has a library and two playing queues");
            MusicBrowserTest.run(p, "details", "open", ALBUM);
            host.expect(() -> String.valueOf(host.detail().get("items")).contains(SONG), "DJ test opens a track list");
            String old = (String) host.detail().get("key");
            MusicBrowserTest.run(p, "choose", "output", old, "dj", "-");
            host.expect(() -> host.saved.equals(Map.of("djPreview", true)) && Boolean.TRUE.equals(host.ui("dj")) &&
                    !old.equals(host.detail().get("key")), "DJ mode saves just its own setting and expires old buttons");
            String key = (String) host.detail().get("key");
            MusicBrowserTest.run(p, "choose", "preview", old, "0", "kiosk");
            MusicBrowserTest.run(p, "choose", "preview", key, "1", "dj");
            host.expect(() -> output.selecting() && "selecting".equals(host.ui("previewStatus")) &&
                host.pending == null && output.starts == 0, "DJ waits for a headset before fetching a preview");
            output.select();
            host.expect(() -> host.pending != null, "a confirmed headset allows the sample request");
            output.disconnect();
            host.pending.onResult(true, "https://example.invalid/late", null);
            host.expect(() -> "headset".equals(host.ui("previewStatus")) && output.headphoneStarts == 0 &&
                    output.starts == 0 && !output.selecting(), "a late URL after disconnect cannot reach either output");
            MusicBrowserTest.run(p, "choose", "level", key, "27", "-");
            MusicBrowserTest.run(p, "choose", "preview", key, "0", "dj");
            host.expect(output::selecting, "retry prompts for the headset again");
            output.select();
            host.expect(() -> "playing".equals(host.ui("previewStatus")) && output.headphoneLevel == .27f &&
                    output.headphoneStarts == 1, "the independent level applies to the headphone preview");
            output.disconnect();
            MusicBrowserTest.check(output.released && output.headphoneLevel == 0,
                "disconnect silences and releases before the card can refresh", output.headphoneLevel);
            MusicBrowserTest.run(p, "choose", "stop", key, "0", "dj");
            MusicBrowserTest.run(p, "choose", "level", key, "83", "-");
            host.expect(() -> Integer.valueOf(83).equals(host.ui("previewLevel")) && output.headphoneLevel == 0 &&
                    output.starts == 0 && output.headphoneStarts == 1 && !output.selecting() &&
                    Boolean.TRUE.equals(host.ui("dj")) && host.ma.isEmpty() && host.ha.isEmpty() &&
                    "Room b".equals(MusicBrowserTest.room(host).get("follows")),
                "a delayed Stop and slider cannot restart a sample or affect a playing group");
            MusicBrowserTest.run(p, "choose", "next", key, "0", "-");
            host.expect(() -> host.ma.equals(List.of("player_queues/play_media {media=" + SONG + ", option=next, queue_id=qb}")),
                "Play next still works on the original group after headphone loss");
            host.refuseSave = true;
            MusicBrowserTest.run(p, "choose", "output", key, "kiosk", "-");
            host.expect(() -> Boolean.TRUE.equals(host.ui("dj")) && !String.valueOf(host.ui("outputNote")).isEmpty(),
                "a refused output change keeps DJ mode selected");
            String savedKey = (String) host.detail().get("key");
            host.refuseSave = false;
            MusicBrowserTest.run(p, "choose", "output", savedKey, "kiosk", "-");
            host.expect(() -> Boolean.FALSE.equals(host.ui("dj")) && !savedKey.equals(host.detail().get("key")),
                "Kiosk playback requires an explicit output change");
            String kiosk = (String) host.detail().get("key");
            MusicBrowserTest.run(p, "choose", "preview", savedKey, "0", "dj");
            MusicBrowserTest.run(p, "choose", "preview", kiosk, "0", "dj");
            MusicBrowserTest.run(p, "choose", "output", kiosk, "dj", "-");
            host.expect(() -> Boolean.TRUE.equals(host.ui("dj")) && output.starts == 0 && !output.selecting(),
                "stale DJ preview commands cannot start a kiosk sample");
        } finally { p.stop(); }

        PreviewHarness after = new PreviewHarness();
        MusicBrowser restarted = after.browser;
        Host fresh = new Host();
        restarted.start(fresh, host.saved);
        try {
            fresh.expect(() -> fresh.cards.containsKey("lib") && MusicBrowserTest.browserItems(fresh).toString().contains(ALBUM)
                    && Boolean.TRUE.equals(fresh.ui("dj")), "a restart restores DJ mode without restoring a headset");
            MusicBrowserTest.run(restarted, "details", "open", ALBUM);
            fresh.expect(() -> String.valueOf(fresh.detail().get("items")).contains(SONG), "the restarted browser has tracks");
            String key = (String) fresh.detail().get("key");
            MusicBrowserTest.run(restarted, "choose", "preview", key, "0", "dj");
            fresh.expect(after::selecting, "the restarted browser needs a new confirmation");
            after.select();
            fresh.expect(() -> after.headphoneStarts == 1, "headphones are active before leaving");
            restarted.onEvent("ks.dashboard.cards", Map.of("shown", 0));
            fresh.expect(() -> after.released && !after.selecting() && after.starts == 0 && fresh.detail().isEmpty(),
                "leaving the browser closes the picker and its player without speaker playback");
        } finally { restarted.stop(); }
    }

    private static void previewWhilePlaying() throws Exception {
        Host host = new Host();
        host.speakers.get("qa").put("synced_to", "qb");
        host.speakers.get("qb").put("group_members", List.of("qb", "qa"));
        for (String id : List.of("qb", "qc")) {
            host.speakers.get(id).put("playback_state", "playing");
            host.speakers.get(id).put("current_media", Map.of("title", "Playing in " + id, "duration", 240));
            host.speakers.get(id).put("elapsed_time", 40);
        }
        PreviewHarness output = new PreviewHarness();
        MusicBrowser p = output.browser;
        p.start(host, Map.of());
        try {
            host.expect(() -> host.cards.containsKey("lib") && MusicBrowserTest.browserItems(host).toString().contains(ALBUM)
                && "Room b".equals(MusicBrowserTest.room(host).get("follows")) && Double.valueOf(40).equals(MusicBrowserTest.room(host).get("elapsed")),
                "the selected speaker follows an active group while another room plays independently");
            MusicBrowserTest.run(p, "details", "open", ALBUM);
            host.expect(() -> String.valueOf(host.detail().get("items")).contains(SONG), "the album opens over active playback");
            String key = (String) host.detail().get("key");
            host.calls.clear();
            MusicBrowserTest.run(p, "choose", "preview", key, "0", "-");
            host.expect(() -> "playing".equals(host.ui("previewStatus")) && output.starts == 1, "a local preview starts alongside both queues");
            MusicBrowserTest.run(p, "choose", "level", key, "35", "-");
            host.expect(() -> Integer.valueOf(35).equals(host.ui("previewLevel")) && output.fraction == .35f &&
                output.starts == 1 && !output.url.isEmpty(), "the sample gets an independent volume without restarting");
            MusicBrowserTest.run(p, "choose", "level", key, "150", "-");
            MusicBrowserTest.run(p, "choose", "level", "stale", "0", "-");
            for (String id : List.of("qb", "qc")) {
                host.speakers.get(id).put("elapsed_time", 45);
                MusicBrowserTest.update(p, host, id);
            }
            host.expect(() -> "playing".equals(host.ui("previewStatus")) && "Playing in qb".equals(MusicBrowserTest.room(host).get("title"))
                && Double.valueOf(45).equals(MusicBrowserTest.room(host).get("elapsed")) && "Room b".equals(MusicBrowserTest.room(host).get("follows")),
                "the group retains its song, advances and stays joined during preview");
            output.ended.run();
            host.expect(() -> output.url.isEmpty() && "".equals(host.ui("previewStatus")) && output.fraction == .35f,
                "the preview ignores invalid levels and releases its local output on completion");
            MusicBrowserTest.run(p, "room", "qc");
            host.expect(() -> "Playing in qc".equals(MusicBrowserTest.room(host).get("title"))
                && Double.valueOf(45).equals(MusicBrowserTest.room(host).get("elapsed"))
                && host.calls.equals(List.of("music/tracks/get", "music/tracks/preview"))
                && host.ha.isEmpty() && host.actions == 0 && host.logs.isEmpty(),
                "the independent room advances and preview sends no player, volume, group or queue command");
        } finally { p.stop(); }
    }
}
