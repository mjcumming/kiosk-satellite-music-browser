package io.github.mjcumming.musicbrowser;

import static io.github.mjcumming.musicbrowser.MusicBrowser.clip;
import static io.github.mjcumming.musicbrowser.MusicBrowser.plain;
import static io.github.mjcumming.musicbrowser.MusicBrowser.text;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Native player controls only. Kiosk Satellite doesn't grant plugins server configuration access. */
final class SoundPanel {
    private static final List<String> TONE = Arrays.asList("bass", "mid", "mids", "midrange", "treble",
            "bass_level", "mid_level", "treble_level", "eq_bass", "eq_mid", "eq_treble");
    private final MusicBrowser owner;
    private final List<Control> controls = new ArrayList<>();
    private String room;
    private int revision;
    private boolean busy;

    SoundPanel(MusicBrowser owner) { this.owner = owner; }

    boolean isOpen() { return room != null; }

    void close() {
        if (!isOpen()) return;
        revision++;
        controls.clear();
        room = null;
        owner.show("sound", Collections.singletonMap("open", false));
    }

    void roomChanged() {
        if (isOpen() && (!room.equals(owner.current()) || owner.allRooms() || !owner.available(room))) close();
    }

    private boolean valid(int request) {
        return request == revision && room != null && room.equals(owner.current()) && !owner.allRooms()
                && owner.available(room) && !"group".equals(owner.speaker(room).get("type"));
    }

    void open() {
        if (isOpen()) return;
        room = owner.current();
        revision++;
        if (!valid(revision)) { finish("Choose an available speaker in Rooms."); return; }
        read();
    }

    private static List<?> list(Object data) {
        return data instanceof List ? (List<?>) data : Collections.emptyList();
    }

    private static BigDecimal number(Object value) {
        if (!(value instanceof Number)) return null;
        try { return new BigDecimal(value.toString()).stripTrailingZeros(); }
        catch (NumberFormatException invalid) { return null; }
    }

    private static final class Control {
        final String key, label;
        final Object original;
        final Map<String, String> modes = new LinkedHashMap<>();
        BigDecimal min, max, step;
        boolean integer;
        Object value;

        Control(String key, String label, Object initial) {
            this.key = key;
            this.label = clip(label.isEmpty() ? key : label);
            original = value = initial;
        }

        static Control option(Map<?, ?> option) {
            String key = text(option.get("key")), label = text(option.get("name"));
            Object raw = option.get("value");
            if (!Boolean.FALSE.equals(option.get("read_only")) || !list(option.get("options")).isEmpty()) return null;
            if ("loudness".equals(key) && "boolean".equals(option.get("type")) && raw instanceof Boolean)
                return new Control(key, label, raw);
            boolean integer = "integer".equals(option.get("type"));
            if (!TONE.contains(key) || !(integer || "float".equals(option.get("type")))) return null;
            BigDecimal current = number(raw), low = number(option.get("min_value")), high = number(option.get("max_value"));
            BigDecimal step = integer && option.get("step") == null ? BigDecimal.ONE : number(option.get("step"));
            if (current == null || low == null || high == null || step == null || step.signum() <= 0
                    || low.compareTo(high) >= 0 || current.compareTo(low) < 0 || current.compareTo(high) > 0
                    || low.compareTo(BigDecimal.valueOf(-1000)) < 0 || high.compareTo(BigDecimal.valueOf(1000)) > 0
                    || current.subtract(low).remainder(step).signum() != 0
                    || integer && (low.scale() > 0 || high.scale() > 0 || step.scale() > 0)) return null;
            Control control = new Control(key, label, current);
            control.integer = integer;
            control.min = low;
            control.max = high;
            control.step = step;
            return control;
        }

        Object next(int direction) {
            if (step != null) {
                BigDecimal next = ((BigDecimal) value).add(direction > 0 ? step : step.negate());
                return next.compareTo(min) < 0 || next.compareTo(max) > 0 ? value : next.stripTrailingZeros();
            }
            if (value instanceof Boolean) return direction > 0;
            List<String> ids = new ArrayList<>(modes.keySet());
            int index = ids.indexOf(value);
            if (index < 0) return ids.get(direction > 0 ? 0 : ids.size() - 1);
            return ids.get((index + direction + ids.size()) % ids.size());
        }

        String display() {
            if (step != null) return ((BigDecimal) value).toPlainString();
            if (value instanceof Boolean) return Boolean.TRUE.equals(value) ? "On" : "Off";
            return modes.getOrDefault(value, text(value).isEmpty() ? "Choose a mode" : clip(text(value)));
        }

        Object wireValue() {
            if (step == null) return value;
            if (integer) return ((BigDecimal) value).intValueExact();
            return ((BigDecimal) value).doubleValue();
        }

        boolean changed() { return !original.equals(value); }

        boolean matches(Control fresh) {
            return key.equals(fresh.key) && original.equals(fresh.original) && modes.equals(fresh.modes)
                    && integer == fresh.integer && java.util.Objects.equals(min, fresh.min)
                    && java.util.Objects.equals(max, fresh.max) && java.util.Objects.equals(step, fresh.step);
        }
    }

    private List<Control> supported(Object response) {
        List<Control> result = new ArrayList<>();
        if (!(response instanceof Map)) return result;
        Map<?, ?> player = (Map<?, ?>) response;
        if (!room.equals(player.get("player_id")) || Boolean.FALSE.equals(player.get("available"))
                || Boolean.FALSE.equals(player.get("enabled")) || "group".equals(player.get("type"))) return result;
        List<?> features = list(player.get("supported_features"));
        if (features.contains("options")) {
            for (Object option : list(player.get("options"))) if (option instanceof Map) {
                Control c = Control.option((Map<?, ?>) option);
                if (c == null) continue;
                for (Control other : result) if (other.key.equals(c.key)) return Collections.emptyList();
                result.add(c);
            }
        }
        if (features.contains("select_sound_mode")) {
            Control mode = new Control("", "Sound mode", text(player.get("active_sound_mode")));
            for (Object entry : list(player.get("sound_mode_list"))) if (entry instanceof Map) {
                Map<?, ?> row = (Map<?, ?>) entry;
                String id = text(row.get("id")), name = text(row.get("name"));
                if (Boolean.FALSE.equals(row.get("passive")) && !id.isEmpty())
                    mode.modes.put(id, clip(name.isEmpty() ? id : name));
            }
            if (!mode.modes.isEmpty() && !mode.next(1).equals(mode.value)) result.add(mode);
        }
        return result;
    }

    private void read() {
        controls.clear();
        busy = true;
        int request = ++revision;
        show("Loading…");
        owner.changeRooms("players/get", Collections.singletonMap("player_id", room), () -> valid(request),
                (ok, data, error) -> owner.later(() -> {
                    if (request != revision) return;
                    if (!valid(request)) { close(); return; }
                    if (ok) controls.addAll(supported(data));
                    finish(!ok ? "Can’t read sound settings. " + plain(error)
                            : controls.isEmpty() ? "This speaker offers no adjustable tone controls or sound modes." : "");
                }));
    }

    void command(List<String> args) {
        if (!isOpen() || args.size() < 3 || !String.valueOf(revision).equals(args.get(2))) return;
        String action = args.get(1);
        if ("cancel".equals(action) && args.size() == 3 && !busy) { close(); return; }
        if (busy || !valid(revision)) return;
        if ("reload".equals(action) && args.size() == 3 && controls.isEmpty()) { read(); return; }
        if ("apply".equals(action) && args.size() == 3 && dirty()) {
            busy = true;
            revision++;
            show("Applying…");
            applyNext(0);
        } else if (args.size() == 4 && ("up".equals(action) || "down".equals(action))) {
            for (int i = 0; i < controls.size(); i++) if (String.valueOf(i).equals(args.get(3))) {
                Control c = controls.get(i);
                c.value = c.next("up".equals(action) ? 1 : -1);
                show("");
                return;
            }
        }
    }

    /** The player API has no batch command. Recheck each setting and stop on the first conflict. */
    private void applyNext(int sent) {
        for (Control c : controls) if (c.changed()) {
            int request = revision;
            owner.changeRooms("players/get", Collections.singletonMap("player_id", room), () -> valid(request),
                    (ok, data, error) -> owner.later(() -> {
                        if (revision != request) return;
                        if (!valid(request)) { close(); return; }
                        if (!ok) { failure(sent, plain(error)); return; }
                        for (Control fresh : supported(data)) if (c.matches(fresh)) {
                            send(c, sent);
                            return;
                        }
                        failure(sent, "The speaker’s settings changed. Reload to try again.");
                    }));
            return;
        }
        controls.clear();
        finish("Changes sent to " + clip(owner.name(room)) + ".");
    }

    private void send(Control c, int sent) {
        Map<String, Object> args = new HashMap<>();
        args.put("player_id", room);
        if (c.key.isEmpty()) args.put("sound_mode", c.value);
        else {
            args.put("option_key", c.key);
            args.put("option_value", c.wireValue());
        }
        int request = revision;
        owner.changeRooms(c.key.isEmpty() ? "players/cmd/select_sound_mode" : "players/cmd/set_option",
                args, () -> valid(request), (ok, data, error) -> owner.later(() -> {
                    if (revision != request) return;
                    if (!valid(request)) { close(); return; }
                    if (!ok) { failure(sent, plain(error)); return; }
                    controls.remove(c);
                    applyNext(sent + 1);
                }));
    }

    private void failure(int sent, String reason) {
        controls.clear();
        finish((sent > 0 ? "Some changes were sent. " : "Couldn’t apply changes. ") + reason);
    }

    private boolean dirty() {
        for (Control c : controls) if (c.changed()) return true;
        return false;
    }

    private void finish(String note) {
        busy = false;
        revision++;
        show(note);
    }

    private void show(String note) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (!busy) for (Control c : controls) {
            Map<String, Object> row = new HashMap<>();
            row.put("index", String.valueOf(rows.size()));
            row.put("name", c.label);
            row.put("value", clip(c.display()));
            row.put("down", !c.next(-1).equals(c.value));
            row.put("up", !c.next(1).equals(c.value));
            row.put("mode", c.key.isEmpty());
            row.put("changed", c.changed());
            rows.add(row);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("open", true);
        data.put("busy", busy);
        data.put("title", owner.allRooms() ? "Everywhere" : clip(owner.name(room)));
        data.put("key", String.valueOf(revision));
        data.put("note", note.length() <= 200 ? note : note.substring(0, 199) + "…");
        data.put("dirty", dirty());
        data.put("rows", rows);
        owner.show("sound", data);
    }
}
