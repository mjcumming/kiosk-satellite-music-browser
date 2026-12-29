import io.github.mjcumming.musicbrowser.MusicBrowser;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Native player options, including an incompatible TV and a grouped speaker. */
final class SoundPanelTest {
    private static final class Host extends MusicBrowserTest.Fake {
        volatile String readError, reject;
        volatile boolean busy;
        volatile int retries;
        final Map<String, Object> bass = new java.util.concurrent.ConcurrentHashMap<>(Map.of(
                "key", "bass", "name", "Bass", "type", "integer", "value", 9, "read_only", false,
                "min_value", -10, "max_value", 10, "step", 1));

        Host() throws Exception {
            Map<String, Object> player = speakers.get("qa");
            player.put("synced_to", "qb");
            player.put("supported_features", List.of("options", "select_sound_mode"));
            player.put("options", List.of(bass,
                    Map.of("key", "treble", "type", "float", "value", -0.5, "read_only", false,
                            "min_value", -2, "max_value", 2, "step", 0.5),
                    Map.of("key", "loudness", "type", "boolean", "value", true, "read_only", false),
                    Map.of("key", "mid", "type", "integer", "value", 2, "read_only", true,
                            "min_value", -10, "max_value", 10, "step", 1),
                    Map.of("key", "eq_mid", "type", "integer", "value", 0, "read_only", false),
                    Map.of("key", "volume", "type", "integer", "value", 0, "read_only", false,
                            "min_value", 0, "max_value", 100, "step", 1)));
            player.put("active_sound_mode", "normal");
            player.put("sound_mode_list", List.of(Map.of("id", "normal", "name", "Normal", "passive", false),
                    Map.of("id", "tv", "name", "TV", "passive", true),
                    Map.of("id", "music/stereo", "name", "Stereo", "passive", false)));
        }

        @Override public void maCall(String command, Map<String, Object> args, CommandCallback cb) {
            if ("players/get".equals(command)) {
                cb.onResult(readError == null, speakers.get(args.get("player_id")), readError);
            } else if (command.equals("players/cmd/set_option") || command.equals("players/cmd/select_sound_mode")) {
                if (busy) { retries++; throw new IllegalStateException("busy"); }
                Object value = args.get("option_value");
                ma.add(command + " " + new TreeMap<>(args) + (value == null ? "" : " " + value.getClass().getSimpleName()));
                boolean denied = reject != null && reject.equals(args.get("option_key"));
                cb.onResult(!denied, null, denied ? "4: Permission denied" : null);
            } else super.maCall(command, args, cb);
        }

        Map<String, Object> panel() { return cards.getOrDefault("sound", Map.of()); }
        boolean open() { return Boolean.TRUE.equals(panel().get("open")); }
        String key() { return String.valueOf(panel().get("key")); }
        String note() { return String.valueOf(panel().get("note")); }
        List<?> rows() { return (List<?>) panel().getOrDefault("rows", List.of()); }
        boolean ready() { return rows().size() == 4; }
        Object value(int index) { return ((Map<?, ?>) rows().get(index)).get("value"); }

        void expect(BooleanSupplier test, String label) throws Exception {
            for (int i = 0; i < 200 && !test.getAsBoolean(); i++) Thread.sleep(20);
            if (!test.getAsBoolean()) throw new AssertionError(label + " " + panel() + " " + ma + " " + logs);
            System.out.println("ok    " + label);
        }

        void tap(MusicBrowser p, String action) { MusicBrowserTest.run(p, "room", "sound", action, key()); }
        void edit(MusicBrowser p, String action, String index) {
            MusicBrowserTest.run(p, "room", "sound", action, key(), index);
        }
    }

    static void run() throws Exception {
        Host h = new Host();
        MusicBrowser p = MusicBrowserTest.started(h);
        try {
            MusicBrowserTest.run(p, "room", "qa");
            MusicBrowserTest.run(p, "room", "manage", "open");
            MusicBrowserTest.run(p, "room", "sound", "open");
            h.expect(() -> h.ready() && h.ma.isEmpty(), "Sound shows only supported, writable native controls");
            h.edit(p, "up", "0");
            h.edit(p, "up", "0");
            h.edit(p, "down", "22");
            h.expect(() -> h.ready() && h.value(0).equals("10") && h.ma.isEmpty(), "edits are staged and respect speaker limits");
            String stale = h.key();
            h.tap(p, "cancel");
            h.expect(() -> !h.open() && h.ma.isEmpty(), "Cancel discards pending changes");
            MusicBrowserTest.run(p, "room", "sound", "open");
            h.expect(() -> h.ready() && h.value(0).equals("9"), "reopening uses the reported value");
            h.edit(p, "down", "0");
            h.edit(p, "down", "1");
            h.edit(p, "down", "2");
            h.edit(p, "up", "3");
            MusicBrowserTest.run(p, "room", "sound", "apply", stale);
            h.expect(() -> h.ready() && h.value(3).equals("Stereo") && h.ma.isEmpty(), "passive modes and stale Apply taps are ignored");
            h.tap(p, "apply");
            h.expect(() -> h.note().contains("Changes sent") && h.ma.equals(List.of(
                    "players/cmd/set_option {option_key=bass, option_value=8, player_id=qa} Integer",
                    "players/cmd/set_option {option_key=treble, option_value=-1.0, player_id=qa} Double",
                    "players/cmd/set_option {option_key=loudness, option_value=false, player_id=qa} Boolean",
                    "players/cmd/select_sound_mode {player_id=qa, sound_mode=music/stereo}")),
                    "Apply sends only typed player commands to the selected follower and leaves its leader alone");
            h.ma.clear();
            h.tap(p, "reload");
            h.expect(h::ready, "reload returns to the current sound settings");
            h.edit(p, "up", "0");
            h.bass.put("value", 3);
            h.tap(p, "apply");
            h.expect(() -> h.note().contains("settings changed") && h.ma.isEmpty(), "a conflicting external edit stops Apply");
            h.readError = "4: Not authorized";
            h.tap(p, "reload");
            h.expect(() -> h.note().contains("Not authorized") && h.rows().isEmpty(), "Sound shows missing read permission");
            h.readError = null;
            h.reject = "treble";
            h.tap(p, "reload");
            h.expect(h::ready, "retry reads available controls");
            h.edit(p, "up", "0");
            h.edit(p, "up", "1");
            h.edit(p, "up", "3");
            h.tap(p, "apply");
            h.expect(() -> h.note().contains("Some changes") && h.note().contains("Permission denied") && h.ma.size() == 2,
                    "a partial failure stops further writes and reports the reason");
            h.ma.clear();
            h.tap(p, "reload");
            h.expect(h::ready, "reloading recovers after a refused edit");
            h.busy = true;
            h.edit(p, "up", "0");
            h.tap(p, "apply");
            h.expect(() -> h.retries > 0, "the host can defer an edit");
            MusicBrowserTest.run(p, "room", "tv");
            h.busy = false;
            h.expect(() -> !h.open(), "a room change closes Sound");
            MusicBrowserTest.run(p, "room", "sound", "open");
            h.expect(() -> h.note().contains("no adjustable") && h.rows().isEmpty(), "unsupported speakers show an explanation");
            Thread.sleep(500);
            h.expect(() -> h.ma.isEmpty() && h.logs.isEmpty(), "a deferred edit never reaches a different speaker");
        } finally { p.stop(); }
    }
}
