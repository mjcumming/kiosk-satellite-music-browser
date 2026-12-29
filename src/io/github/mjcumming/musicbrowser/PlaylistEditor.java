package io.github.mjcumming.musicbrowser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.mjcumming.musicbrowser.MusicBrowser.*;

/** A song opens a destination picker. A playlist opens its saved order, independent of the playing queue. */
final class PlaylistEditor {
    private static final String API = "music/playlists/";
    private static final int PAGE = 12;
    private final MusicBrowser owner;
    private final List<Map<?, ?>> items = new ArrayList<>();
    private String source, title, id;
    private boolean picking, more, canMove, busy, blocked;
    private int offset, revision, confirming = -1;

    PlaylistEditor(MusicBrowser owner) { this.owner = owner; }
    boolean isOpen() { return source != null; }

    void close() {
        if (!isOpen()) return;
        ++revision;
        source = null;
        items.clear();
        owner.show("editor", Collections.singletonMap("open", false));
    }

    void open(String uri, String name) {
        String[] parts = uri.split("://|/", 3);
        if (parts.length != 3 || parts[2].isEmpty()) return;
        picking = parts[1].equals("track");
        if (!picking && !parts[1].equals("playlist")) return;
        source = uri;
        title = clip(name);
        offset = 0;
        canMove = false;
        refresh();
    }

    void command(List<String> args) {
        if (!isOpen() || args.size() < 3 || args.size() > 4 || !args.get(2).equals(String.valueOf(revision))) return;
        String action = args.get(1);
        if (action.equals("back")) { close(); return; }
        if (busy) return;
        if (action.equals("refresh")) { refresh(); return; }
        if (blocked) return;
        if (confirming >= 0) {
            if (action.equals("cancel")) { confirming = -1; show(""); }
            else if (action.equals("confirm")) change(items.get(confirming), 0);
            return;
        }
        if (action.equals("previous") && offset > 0) { offset -= PAGE; load(""); }
        else if (action.equals("next") && more) { offset += PAGE; load(""); }
        else if (args.size() == 4) {
            String value = args.get(3).trim();
            if (picking && action.equals("create")) {
                if (value.isEmpty() || value.length() > 80) { show("Use 1 to 80 characters."); return; }
                start("Creating playlist…");
                int key = revision;
                owner.changeRooms(API + "create_playlist", Collections.singletonMap("name", value),
                    () -> revision == key, (ok, result, reason) -> owner.later(() -> {
                        if (ok) owner.playlistsChanged();
                        if (revision != key) return;
                        if (!ok) { fail(reason); return; }
                        if (!(result instanceof Map) || !acceptsTrack((Map<?, ?>) result)) {
                            fail("Check the new playlist in Music Assistant. The song wasn’t added.");
                            return;
                        }
                        add((Map<?, ?>) result);
                    }));
                return;
            }
            int i;
            try { i = Integer.parseInt(value); } catch (NumberFormatException ignored) { return; }
            if (i < 0 || i >= items.size()) return;
            Map<?, ?> row = items.get(i);
            if (picking) {
                if (action.equals("add")) add(row);
            } else if (position(row) > 0) {
                if (action.equals("remove")) {
                    confirming = i;
                    show("Remove " + label(row) + " from this playlist?");
                } else if (canMove && action.equals("up") && position(row) > 1) change(row, -1);
                else if (canMove && action.equals("down") && (i + 1 < items.size() || more)) change(row, 1);
            }
        }
    }

    private static boolean editable(Map<?, ?> list) {
        return Boolean.TRUE.equals(list.get("is_editable")) && !Boolean.TRUE.equals(list.get("is_dynamic"))
            && !text(list.get("item_id")).isEmpty();
    }

    private static boolean acceptsTrack(Map<?, ?> list) {
        Object types = list.get("supported_mediatypes");
        return editable(list) && (!(types instanceof List) || ((List<?>) types).contains("track"));
    }

    private void refresh() {
        if (picking) { load(""); return; }
        start("Loading playlist…");
        int key = revision;
        String[] parts = source.split("://|/", 3);
        Map<String, Object> args = new HashMap<>();
        args.put("media_type", "playlist");
        args.put("provider_instance_id_or_domain", parts[0]);
        args.put("item_id", parts[2]);
        owner.ask("music/get_library_item", args, (ok, result, reason) -> owner.later(() -> {
            if (revision != key) return;
            if (!ok) { fail(reason); return; }
            if (!(result instanceof Map) || !editable((Map<?, ?>) result)) {
                fail("Only editable playlists in your library can be changed.");
                return;
            }
            Map<?, ?> list = (Map<?, ?>) result;
            id = text(list.get("item_id"));
            canMove = false;
            Object mappings = list.get("provider_mappings");
            if (!owner.pagedDetails() || !(mappings instanceof List)) { load(""); return; }
            owner.ask("providers", Collections.singletonMap("provider_type", "music"), (available, providers, error) -> owner.later(() -> {
                if (revision != key) return;
                if (available && providers instanceof List)
                    canMove = supportsMove((List<?>) mappings, (List<?>) providers);
                load("");
            }));
        }));
    }

    private static boolean supportsMove(List<?> mappings, List<?> providers) {
        for (Object provider : providers) if (provider instanceof Map) {
            Map<?, ?> p = (Map<?, ?>) provider;
            Object features = p.get("supported_features");
            String instance = text(p.get("instance_id"));
            if (instance.isEmpty() || Boolean.FALSE.equals(p.get("available")) ||
                    !(features instanceof List) || !((List<?>) features).contains("playlist_tracks_move")) continue;
            for (Object mapping : mappings)
                if (mapping instanceof Map && instance.equals(((Map<?, ?>) mapping).get("provider_instance"))) return true;
        }
        return false;
    }

    private Map<String, Object> tracks(int start, int count) {
        Map<String, Object> args = new HashMap<>();
        args.put("item_id", id);
        args.put("provider_instance_id_or_domain", "library");
        args.put("force_refresh", true);
        if (owner.pagedDetails()) {
            args.put("offset", start);
            args.put("limit", count);
        }
        return args;
    }

    private void load(String note) {
        start("Loading…");
        int key = revision;
        Map<String, Object> args = new HashMap<>();
        if (picking) {
            args.put("order_by", "sort_name");
            args.put("offset", offset);
            args.put("limit", PAGE + 1);
        } else args = tracks(offset, PAGE + 1);
        owner.ask(API + (picking ? "library_items" : "playlist_tracks"), args, (ok, data, reason) -> owner.later(() -> {
            if (revision != key) return;
            if (!ok || !(data instanceof List)) { fail(reason); return; }
            List<?> rows = (List<?>) data;
            int start = picking || owner.pagedDetails() ? 0 : offset;
            more = rows.size() > start + PAGE;
            for (int i = start; i < Math.min(start + PAGE, rows.size()); i++) {
                Object row = rows.get(i);
                if (row instanceof Map && (!picking || acceptsTrack((Map<?, ?>) row))) items.add((Map<?, ?>) row);
            }
            if (!picking && items.isEmpty() && offset > 0 && !note.isEmpty()) {
                // Removing the final song on the last page takes the listener back one page.
                offset -= PAGE;
                load(note);
                return;
            }
            busy = false;
            String empty = picking ? "No editable playlists on this page." : "No songs on this page.";
            show(items.isEmpty() ? (note + " " + empty).trim() : note);
        }));
    }

    private void add(Map<?, ?> playlist) {
        Map<String, Object> args = new HashMap<>();
        args.put("db_playlist_id", text(playlist.get("item_id")));
        args.put("uris", Collections.singletonList(source));
        start("Adding song…");
        write("add_playlist_tracks", args, "Added to " + clip(text(playlist.get("name"))) + ".");
    }

    // Positions come from the provider. An index in a page is never a safe substitute.
    private static int position(Map<?, ?> row) {
        double p = number(row.get("position"));
        return p > 0 && p == (int) p && !text(row.get("uri")).isEmpty() ? (int) p : 0;
    }

    private void change(Map<?, ?> row, int step) {
        int from = position(row);
        String uri = text(row.get("uri"));
        start("Checking playlist…");
        int key = revision;
        owner.ask(API + "playlist_tracks", tracks(from - 1, 1), (ok, data, reason) -> owner.later(() -> {
            if (revision != key) return;
            if (!ok || !(data instanceof List)) { fail(reason); return; }
            List<?> rows = (List<?>) data;
            int i = owner.pagedDetails() ? 0 : from - 1;
            Object current = i < rows.size() ? rows.get(i) : null;
            if (!(current instanceof Map) || position((Map<?, ?>) current) != from || !uri.equals(((Map<?, ?>) current).get("uri"))) {
                fail("The playlist changed. Refresh before editing.");
                return;
            }
            Map<String, Object> args = new HashMap<>();
            args.put("db_playlist_id", id);
            if (step == 0) {
                args.put("positions_to_remove", Collections.singletonList(from));
                if (owner.pagedDetails()) args.put("uris", Collections.singletonList(uri));
                write("remove_playlist_tracks", args, "Removed from playlist.");
            } else {
                args.put("from_position", from);
                args.put("to_position", from + step);
                args.put("uri", uri);
                write("move_playlist_track", args, "Song moved.");
            }
        }));
    }

    private void write(String action, Map<String, Object> args, String success) {
        int key = revision;
        owner.changeRooms(API + action, args, () -> revision == key, (ok, result, reason) -> owner.later(() -> {
            if (revision != key) return;
            if (!ok) { fail(reason); return; }
            if (action.equals("move_playlist_track")) saved(success);
            else task(result, success, 8);
        }));
    }

    /** Add and remove return a background task. A transport success alone says nothing about its outcome. */
    private void task(Object result, String success, int attempts) {
        Map<?, ?> job = result instanceof Map ? (Map<?, ?>) result : Collections.emptyMap();
        String status = text(job.get("status")), taskId = text(job.get("id"));
        if (status.equals("success")) { saved(success); return; }
        if (status.equals("failed") || status.equals("cancelled") || status.equals("partial_success")) {
            String message = status.equals("partial_success") ? "Only part of the update succeeded." : "Playlist update " + status + ".";
            fail((message + " " + text(job.get("last_error"))).trim());
            return;
        }
        if (taskId.isEmpty() || attempts == 0) {
            fail("Request accepted. Check the playlist before editing again.");
            return;
        }
        int key = revision;
        owner.delay(() -> {
            if (revision == key) owner.ask("tasks/get", Collections.singletonMap("task_id", taskId), (ok, data, reason) ->
                owner.later(() -> { if (revision == key) task(ok ? data : null, success, attempts - 1); }));
        }, 1);
    }

    private void saved(String note) {
        owner.playlistsChanged();
        if (picking) { busy = false; blocked = true; show(note); }
        else load(note);
    }

    private void start(String note) {
        busy = true;
        blocked = more = false;
        confirming = -1;
        items.clear();
        show(note);
    }

    private void fail(String reason) {
        busy = false;
        blocked = true;
        String message = "too_large".equals(reason) ? "This list is too large for the kiosk." : plain(reason);
        show(message.isEmpty() ? "Couldn’t verify the playlist. Refresh before editing." : message);
    }

    private String label(Map<?, ?> row) {
        String name = clip(text(row.get("name")));
        return picking || position(row) == 0 ? name : position(row) + ". " + name;
    }

    private void show(String note) {
        Map<String, Object> data = new HashMap<>();
        data.put("open", true);
        data.put("key", String.valueOf(++revision));
        data.put("title", title);
        data.put("picking", picking);
        data.put("note", note.length() > 180 ? note.substring(0, 179) + "…" : note);
        data.put("busy", busy);
        data.put("confirm", confirming >= 0);
        boolean ready = !busy && !blocked && confirming < 0;
        data.put("ready", ready);
        data.put("previous", ready && offset > 0);
        data.put("next", ready && more);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; ready && i < items.size(); i++) {
            Map<?, ?> raw = items.get(i);
            Map<String, Object> row = new HashMap<>();
            row.put("index", String.valueOf(i));
            row.put("title", label(raw));
            row.put("sub", tile(raw, picking ? "playlists" : "tracks", "").get("sub"));
            row.put("remove", !picking && position(raw) > 0);
            row.put("up", canMove && position(raw) > 1);
            row.put("down", canMove && position(raw) > 0 && (i + 1 < items.size() || more));
            rows.add(row);
        }
        data.put("items", rows);
        owner.show("editor", data);
    }
}
