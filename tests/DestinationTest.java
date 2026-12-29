import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Exercise the local receiver as an ordinary speaker, including when it follows another room. */
final class DestinationTest {
    private static void expect(BooleanSupplier test, String what) throws Exception {
        for (int i = 0; i < 120 && !test.getAsBoolean(); i++) Thread.sleep(25);
        if (!test.getAsBoolean()) throw new AssertionError(what);
        System.out.println("ok    " + what);
    }

    private static String selected(MusicBrowserTest.Fake host) {
        return String.valueOf(host.cards.get("room").get("name"));
    }

    private static void update(MusicBrowser plugin, MusicBrowserTest.Fake host, String id, String state) {
        Map<String, Object> speaker = host.speakers.get(id);
        speaker.put("playback_state", state);
        plugin.onEvent("ks.ma.subscription.players", Map.of("type", "event", "objectId", id,
            "event", "player_updated", "data", new HashMap<>(speaker)));
    }

    static void run() throws Exception {
        MusicBrowserTest.Fake host = new MusicBrowserTest.Fake();
        Map<String, Object> settings = new HashMap<>();
        settings.put("rooms", List.of(Map.of("speaker", "qa"), Map.of("speaker", "qb")));
        settings.put("localPlayer", "qc");
        settings.put("defaultRoom", "qb");
        settings.put("returnAfter", 1);
        java.nio.file.Files.writeString(host.kept.resolve("room"), "qa");
        MusicBrowser plugin = MusicBrowserTest.started(host, settings);
        try {
            expect(() -> selected(host).equals("Room b"), "the chosen default takes priority at startup");
            MusicBrowserTest.run(plugin, "room", "manage", "open");
            expect(() -> Boolean.TRUE.equals(host.cards.getOrDefault("rooms", Map.of()).get("local")),
                "Rooms offers This kiosk for an explicitly assigned receiver");
            String key = String.valueOf(host.cards.get("rooms").get("key"));
            MusicBrowserTest.run(plugin, "room", "manage", "local", key);
            expect(() -> selected(host).equals("Room c") && Boolean.TRUE.equals(host.cards.get("rooms").get("here")),
                "This kiosk selects the receiver even with a custom room list");
            Thread.sleep(1150);
            expect(() -> selected(host).equals("Room c") && host.ma.isEmpty(), "the timer waits while Rooms is open");
            MusicBrowserTest.run(plugin, "room", "manage", "close", String.valueOf(host.cards.get("rooms").get("key")));
            expect(() -> selected(host).equals("Room b") && host.ma.isEmpty() && host.ha.isEmpty(),
                "idle return changes only the controls");
            update(plugin, host, "qc", "playing");
            MusicBrowserTest.run(plugin, "room", "qc");
            Thread.sleep(1300);
            expect(() -> selected(host).equals("Room c"), "music playing on the kiosk keeps it selected");
            update(plugin, host, "qc", "paused");
            Thread.sleep(1300);
            expect(() -> selected(host).equals("Room c"), "pausing keeps the same target for resume");
            MusicBrowserTest.play(plugin);
            expect(() -> host.ma.size() == 1 && host.ma.get(0).contains("queue_id=qc"),
                "full kiosk playback goes to the Sendspin queue");
            host.speakers.get("qc").put("synced_to", "qa");
            update(plugin, host, "qa", "playing");
            update(plugin, host, "qc", "playing");
            MusicBrowserTest.play(plugin);
            expect(() -> host.ma.size() == 2 && host.ma.get(1).contains("queue_id=qa"),
                "a grouped kiosk follows its leader without regrouping");
            host.speakers.get("qc").put("available", false);
            update(plugin, host, "qc", "idle");
            MusicBrowserTest.run(plugin, "next");
            host.speakers.get("qc").put("available", true);
            host.speakers.get("qc").put("private", true);
            update(plugin, host, "qc", "idle");
            MusicBrowserTest.run(plugin, "playPause");
            Thread.sleep(400);
            expect(() -> host.ma.size() == 2 && "".equals(host.cards.get("room").get("target")),
                "a hidden or offline follower cannot pause or skip the group’s music");
            host.speakers.get("qc").remove("private");
            host.speakers.get("qc").remove("synced_to");
            host.speakers.get("qb").put("available", false);
            update(plugin, host, "qb", "idle");
            update(plugin, host, "qc", "idle");
            Thread.sleep(1300);
            expect(() -> selected(host).equals("Room c"), "an unavailable default never redirects playback");
            Map<String, Object> shared = new HashMap<>(settings);
            shared.put("dropdown", "input_select.room");
            plugin.configure(shared);
            host.speakers.get("qb").put("available", true);
            update(plugin, host, "qb", "idle");
            Thread.sleep(1300);
            expect(() -> selected(host).equals("Room c") && host.ha.isEmpty(),
                "a shared dropdown disables automatic room changes");
            plugin.onEvent("ks.ma.subscription.players", Map.of("type", "event", "objectId", "qc", "event", "player_removed"));
            expect(() -> "".equals(host.cards.get("room").get("target")),
                "a receiver going offline cannot redirect a tap to the first room");
            MusicBrowserTest.play(plugin);
            Thread.sleep(400);
            expect(() -> host.ma.size() == 2, "a disconnected receiver refuses playback without touching other rooms");
        } finally { plugin.stop(); }
    }
}
