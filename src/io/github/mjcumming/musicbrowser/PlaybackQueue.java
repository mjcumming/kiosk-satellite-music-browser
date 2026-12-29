package io.github.mjcumming.musicbrowser;

import static io.github.mjcumming.musicbrowser.MusicBrowser.clip;
import static io.github.mjcumming.musicbrowser.MusicBrowser.number;
import static io.github.mjcumming.musicbrowser.MusicBrowser.plain;
import static io.github.mjcumming.musicbrowser.MusicBrowser.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One page of the selected room's queue. All changes run on the browser's worker. */
final class PlaybackQueue {
    private static final int PAGE = 8;
    private static final List<Integer> SLEEP_MINUTES = Arrays.asList(15, 30, 60, 0);
    private final MusicBrowser owner;
    private String view = "", id = "", repeat = "off";
    private int generation, total, offset, current = -1, locked = -1;
    private boolean busy, confirm, shuffle, follow;
    private int sleepRequest;
    private double sleepUntil;
    private boolean hasTimer;
    private List<Map<String, Object>> items = Collections.emptyList();
    private Map<String, Object> shown;

    PlaybackQueue(MusicBrowser owner) { this.owner = owner; }

    boolean isOpen() { return !view.isEmpty(); }

    void hide(String card) {
        if (isOpen() && view.equals(card)) open("");
    }

    void roomChanged() {
        if (isOpen() && !id.equals(owner.queueId())) open(view);
    }

    private void open(String card) {
        ++generation;   // Even if the user leaves and returns to the same room before the reply.
        view = card;
        id = isOpen() ? owner.queueId() : "";
        total = offset = 0;
        current = locked = -1;
        busy = confirm = shuffle = false;
        hasTimer = false;
        sleepUntil = 0;
        repeat = "off";
        items = Collections.emptyList();
        if (!isOpen()) publish(null);
        else if (id.isEmpty()) publish("No speaker available.");
        else { publish("Loading…"); load(-1); timer("get", 0); }
    }

    void refresh() {
        if (!isOpen()) return;
        if (!id.equals(owner.queueId())) { open(view); return; }
        if (!id.isEmpty() && !busy && !confirm) load(follow ? -1 : offset);
    }

    void command(List<String> args) {
        if (args.isEmpty()) return;
        String action = args.get(0);
        if (action.equals("open")) {
            if (args.size() == 2 && ("music".equals(args.get(1)) || "browser".equals(args.get(1)))) open(args.get(1));
            return;
        }
        if (action.equals("close") && args.size() == 1) { hide(view); return; }
        if (!isOpen() || args.size() < 2 || args.size() > 3) return;
        roomChanged();
        if (id.isEmpty() || !id.equals(args.get(1))) return;
        // Transport stays available during a queue poll. A row's Next moves a song instead.
        if (!confirm && args.size() == 2) {
            switch (action) {
                case "previous": case "playPause": owner.transport(action, id); return;
                case "skipNext": owner.transport("next", id); return;
            }
        }
        if (busy) return;
        if (confirm) {
            if (args.size() != 2) return;
            if (action.equals("cancel")) { confirm = false; publish(null); }
            if (action.equals("confirm")) { confirm = false; change("clear", new HashMap<>(), true); }
            return;
        }
        Map<String, Object> params = new HashMap<>();
        if (args.size() == 3) {
            if (action.equals("sleep")) {
                if (hasTimer) for (int minutes : SLEEP_MINUTES)
                    if (String.valueOf(minutes).equals(args.get(2))) timer(minutes == 0 ? "clear" : "set", minutes);
                return;
            }
            // Never translate a stale position into an action on a different song.
            String item = args.get(2);
            for (Map<String, Object> row : items) {
                if (!item.equals(row.get("id"))) continue;
                if (action.equals("play")) {
                    params.put("index", item);
                    change("play_index", params, true);
                    return;
                }
                if (!Boolean.TRUE.equals(row.get("editable"))) return;
                int index = (int) number(row.get("index")) - 1;
                if (action.equals("remove")) {
                    params.put("item_id_or_index", item);
                    change("delete_item", params, false);
                } else if (action.equals("next") || action.equals("up") || action.equals("down")) {
                    if (action.equals("down") ? index >= total - 1 : index <= locked + 1) return;
                    params.put("queue_item_id", item);
                    params.put("pos_shift", action.equals("next") ? 0 : action.equals("up") ? -1 : 1);
                    change("move_item", params, action.equals("next"));
                }
                return;
            }
            return;
        }
        switch (action) {
            case "refresh": load(-1); timer("get", 0); break;
            case "older": if (offset > 0) load(Math.max(0, offset - PAGE)); break;
            case "newer": if (offset + PAGE < total) load(offset + PAGE); break;
            case "clear": if (total > 0) { confirm = true; publish(null); } break;
            case "shuffle":
                params.put("shuffle_enabled", !shuffle);
                change("shuffle", params, true);
                break;
            case "repeat":
                params.put("repeat_mode", repeat.equals("off") ? "all" : repeat.equals("all") ? "one" : "off");
                change("repeat", params, false);
                break;
            case "back15": case "forward30":
                if (current < 0) return;
                params.put("seconds", action.equals("back15") ? -15 : 30);
                change("skip", params, false);
                break;
            default:
        }
    }

    private boolean active(int request) {
        return request == generation && isOpen() && id.equals(owner.queueId());
    }

    /** The server owns the deadline. Read it on open and manual refresh, never on each queue poll. */
    private void timer(String action, int minutes) {
        int request = generation, mine = ++sleepRequest;
        boolean read = action.equals("get");
        Map<String, Object> args = new HashMap<>();
        args.put("player_id", id);
        if (minutes > 0) args.put("seconds", minutes * 60);
        if (!read) { busy = true; publish("Updating sleep timer…"); }
        owner.askQueue(id, "players/sleep_timer/" + action, args, (ok, result, reason) -> owner.later(() -> {
            if (!active(request) || mine != sleepRequest) return;
            if (!read) busy = false;
            if (!ok) {
                // A server without timer support must still show its queue.
                if (!read) publish(plain(reason).isEmpty() ? "Couldn’t update the sleep timer." : clip(plain(reason)));
                return;
            }
            hasTimer = true;
            sleepUntil = action.equals("clear") ? 0 : number(result);
            publish(read ? (String) shown.get("note") : null);
        }));
    }

    private void change(String action, Map<String, Object> params, boolean returnToCurrent) {
        int request = generation;
        busy = true;
        params.put("queue_id", id);
        publish("Updating…");
        owner.askQueue(id, "player_queues/" + action, params, (ok, result, reason) -> owner.later(() -> {
            if (!active(request)) return;
            if (!ok) { failed(reason); return; }
            load(returnToCurrent || follow ? -1 : offset);
        }));
    }

    /** A negative start follows playback. Once paged away, refresh the page the user is reading. */
    private void load(int start) {
        int request = generation;
        busy = true;
        owner.ask("player_queues/get", Collections.singletonMap("queue_id", id), (ok, data, reason) -> owner.later(() -> {
            if (!active(request)) return;
            if (!ok || !(data instanceof Map)) { failed(reason); return; }
            Map<?, ?> queue = (Map<?, ?>) data;
            total = Math.max(0, (int) number(queue.get("items")));
            current = queue.get("current_index") instanceof Number ? (int) number(queue.get("current_index")) : -1;
            Object boundary = queue.containsKey("last_locked_index") ? queue.get("last_locked_index") : queue.get("index_in_buffer");
            locked = boundary instanceof Number ? Math.max(current, (int) number(boundary)) : current;
            shuffle = Boolean.TRUE.equals(queue.get("shuffle_enabled"));
            repeat = text(queue.get("repeat_mode")).toLowerCase(Locale.ROOT);
            if (!repeat.equals("one") && !repeat.equals("all")) repeat = "off";
            follow = start < 0 || start >= total;
            offset = follow ? Math.max(0, current) : start;
            items = Collections.emptyList();
            if (total == 0) { busy = false; publish("Queue is empty."); return; }
            Map<String, Object> params = new HashMap<>();
            params.put("queue_id", id);
            params.put("offset", offset);
            params.put("limit", PAGE);
            owner.ask("player_queues/items", params, (got, page, error) -> owner.later(() -> {
                if (!active(request)) return;
                if (!got || !(page instanceof List)) { failed(error); return; }
                items = rows((List<?>) page);
                busy = false;
                publish(items.isEmpty() ? "Queue changed. Refresh to try again." : null);
            }));
        }));
    }

    private List<Map<String, Object>> rows(List<?> page) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < Math.min(page.size(), PAGE); i++) {
            if (!(page.get(i) instanceof Map)) continue;
            Map<?, ?> entry = (Map<?, ?>) page.get(i);
            String item = text(entry.get("queue_item_id"));
            if (item.isEmpty()) continue;
            Map<?, ?> media = entry.get("media_item") instanceof Map ? (Map<?, ?>) entry.get("media_item") : Collections.emptyMap();
            String name = text(media.get("name"));
            List<String> artists = new ArrayList<>();
            if (media.get("artists") instanceof List) for (Object artist : (List<?>) media.get("artists"))
                if (artist instanceof Map) artists.add(text(((Map<?, ?>) artist).get("name")));
            if (artists.isEmpty() && media.get("podcast") instanceof Map) artists.add(text(((Map<?, ?>) media.get("podcast")).get("name")));
            Map<String, Object> row = new HashMap<>();
            row.put("id", item);
            row.put("name", clip(name.isEmpty() ? text(entry.get("name")) : name));
            row.put("sub", clip(String.join(", ", artists)));
            row.put("index", offset + i + 1);
            row.put("current", offset + i == current);
            row.put("editable", offset + i > locked);
            row.put("canMoveUp", offset + i > locked + 1);
            row.put("canMoveDown", offset + i < total - 1);
            rows.add(row);
        }
        return rows;
    }

    private void failed(String reason) {
        busy = false;
        String why = plain(reason);
        publish(why.isEmpty() ? "Couldn’t read or update the queue." : clip(why));
    }

    private void publish(String note) {
        Map<String, Object> data = new HashMap<>();
        data.put("view", view);
        data.put("id", id);
        data.put("name", id.isEmpty() ? "" : clip(owner.queueName()));
        data.put("items", items);
        data.put("older", offset > 0);
        data.put("newer", offset + PAGE < total);
        data.put("total", total);
        data.put("shuffle", shuffle);
        data.put("repeat", repeat);
        if (hasTimer) {
            data.put("sleep", Math.max(0, (int) Math.ceil((sleepUntil - System.currentTimeMillis() / 1000.0) / 60)));
            data.put("durations", SLEEP_MINUTES);
        }
        data.put("note", note);
        data.put("confirm", confirm);
        if (data.equals(shown)) return;
        shown = data;
        owner.show("queue", data);
    }
}
