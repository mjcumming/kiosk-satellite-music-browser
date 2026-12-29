package io.github.mjcumming.musicbrowser;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.mjcumming.musicbrowser.MusicBrowser.clip;
import static io.github.mjcumming.musicbrowser.MusicBrowser.text;

/** Music Assistant supplies both the provider paths and the recommendation row IDs. */
final class Explore {
    private static final int PAGE = 24;
    private final MusicBrowser owner;
    private final Deque<Folder> parents = new ArrayDeque<>();
    private final Map<String, Link> visible = new HashMap<>();
    private String tab;
    private Folder current;
    private int generation, next;
    private boolean loading;
    List<Object> sections = new ArrayList<>();
    String note;

    Explore(MusicBrowser owner) { this.owner = owner; }

    private static final class Link {
        final String title, path, provider, id;
        Link(String title, String path, String provider, String id) {
            this.title = title;
            this.path = path;
            this.provider = provider;
            this.id = id;
        }
    }

    /** Keep compact tiles for Back, including the exact start of each page that fit. */
    private static final class Folder {
        final Link link;
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Map<String, Link> links = new HashMap<>();
        final List<Integer> starts = new ArrayList<>();
        int offset, page;
        boolean more;
        String problem;

        Folder(Link link) {
            this.link = link;
            starts.add(0);
        }

        void folder(Link target, String sub) {
            String index = String.valueOf(rows.size());
            Map<String, Object> row = new HashMap<>();
            row.put("name", target.title);
            row.put("sub", clip(sub));
            row.put("index", index);
            rows.add(row);
            links.put(index, target);
        }

        void error(String subject, String reason) {
            String message = "Couldn’t load " + subject + ". ";
            message += "too_large".equals(reason) ? "This list is too large for the kiosk."
                : clip(MusicBrowser.plain(reason));
            problem = problem == null ? message.trim() : problem + " " + message.trim();
        }
    }

    boolean active() { return current != null; }

    void close() {
        ++generation;
        current = null;
        parents.clear();
        visible.clear();
        sections = new ArrayList<>();
        note = null;
    }

    void open(String name) {
        close();
        tab = name;
        enter(name.equals("discover") ? new Link("Discover", "", "", "")
            : new Link("Browse", "root", "", ""));
    }

    void change(String action, String key, String arg) {
        if (!active() || !String.valueOf(generation).equals(key)) return;
        if ("back".equals(action) && !parents.isEmpty()) {
            current = parents.pop();
            show();
        } else if (!loading) {
            if ("refresh".equals(action)) enter(current.link);
            else if ("folder".equals(action) && visible.containsKey(arg)) {
                parents.push(current);
                enter(visible.get(arg));
            } else if ("older".equals(action) && current.page > 0) {
                current.page--;
                show();
            } else if ("newer".equals(action) && hasNext()) {
                if (++current.page == current.starts.size()) current.starts.add(next);
                if (next < current.rows.size()) show();
                else fetch();
            }
        }
    }

    private boolean hasNext() { return next < current.rows.size() || current.more; }

    Map<String, Object> controls() {
        Map<String, Object> data = new HashMap<>();
        data.put("category", tab);
        data.put("title", current.link.title);
        data.put("key", String.valueOf(generation));
        data.put("page", current.page + 1);
        data.put("older", !loading && current.page > 0);
        data.put("newer", !loading && hasNext());
        data.put("back", !parents.isEmpty());
        data.put("loading", loading);
        return data;
    }

    private boolean discovery() { return tab.equals("discover") && parents.isEmpty(); }

    private void enter(Link link) {
        current = new Folder(link);
        fetch();
    }

    private void fetch() {
        int mine = ++generation;
        loading = true;
        note = "Loading…";
        sections = new ArrayList<>();
        visible.clear();
        owner.publish();
        if (discovery()) {
            owner.ask("music/recently_added_tracks", Collections.singletonMap("limit", 12),
                (ok, result, reason) -> owner.later(() -> {
                    if (generation != mine) return;
                    if (ok && result instanceof List) add((List<?>) result);
                    else current.error("recently added tracks", reason);
                    recommendations(mine);
                }));
            return;
        }
        Link link = current.link;
        boolean browse = !link.path.isEmpty();
        boolean paged = browse && owner.pagedDetails();
        Map<String, Object> args = new HashMap<>();
        if (browse) {
            args.put("path", link.path);
            if (paged) {
                args.put("limit", PAGE + 1);
                args.put("offset", current.offset);
            }
        } else {
            args.put("provider", link.provider);
            args.put("item_id", link.id);
        }
        owner.ask(browse ? "music/browse" : "music/recommendations/items", args,
            (ok, result, reason) -> owner.later(() -> {
                if (generation != mine) return;
                if (ok && result instanceof List) {
                    List<?> rows = (List<?>) result;
                    // MA 2.10 returns a whole folder. In 2.11 even the ".." row counts toward offset.
                    current.more = paged && rows.size() > PAGE;
                    if (current.more) rows = rows.subList(0, PAGE);
                    current.offset += rows.size();
                    add(rows);
                } else {
                    current.more = false;
                    current.error("this folder", reason);
                }
                show();
            }));
    }

    private void recommendations(int mine) {
        owner.ask("music/recommendations", Collections.emptyMap(), (ok, result, reason) -> owner.later(() -> {
            if (generation != mine) return;
            if (ok && result instanceof List) {
                for (Object value : (List<?>) result) {
                    if (!(value instanceof Map)) continue;
                    Map<?, ?> row = (Map<?, ?>) value;
                    String provider = text(row.get("provider")), id = text(row.get("item_id"));
                    String name = clip(text(row.get("name")).trim());
                    if (name.isEmpty() || provider.isEmpty() || id.isEmpty()) continue;
                    current.folder(new Link(name, "", provider, id), text(row.get("subtitle")));
                }
            } else current.error("recommendations", reason);
            show();
        }));
    }

    private void add(List<?> rows) {
        for (Object value : rows) {
            if (!(value instanceof Map)) continue;
            Map<?, ?> row = (Map<?, ?>) value;
            String name = clip(text(row.get("name")).trim());
            if (name.isEmpty() || name.equals("..")) continue;
            String path = text(row.get("path"));
            if (!path.isEmpty() || "folder".equals(row.get("media_type"))) {
                if (!path.isEmpty() && !path.equals(current.link.path))
                    current.folder(new Link(name, path, "", ""), text(row.get("subtitle")));
                continue;
            }
            String[] parts = text(row.get("uri")).split("://|/", 3);
            if (parts.length != 3 || parts[2].isEmpty() || parts[1].equals("folder")) continue;
            Map<String, Object> item = MusicBrowser.tile(row, parts[1] + "s", icon(parts[1]));
            if (text(item.get("sub")).isEmpty()) item.put("sub", parts[1].replace('_', ' '));
            current.rows.add(item);
        }
    }

    private static String icon(String type) {
        switch (type) {
            case "artist": return "mdi:account-music";
            case "album": return "mdi:album";
            case "playlist": return "mdi:playlist-music";
            case "radio": return "mdi:radio-tower";
            case "audiobook": return "mdi:book-open-variant";
            case "podcast": case "podcast_episode": return "mdi:podcast";
            default: return "mdi:music-note";
        }
    }

    private void show() {
        ++generation;
        loading = false;
        sections = new ArrayList<>();
        visible.clear();
        int start = current.starts.get(current.page);
        // After another fetch, a short page must still end before its original lookahead.
        int end = current.page + 1 < current.starts.size() ? current.starts.get(current.page + 1)
            : Math.min(start + PAGE, current.rows.size());
        List<Map<String, Object>> page = current.rows.subList(start, end);
        List<Map<String, Object>> fit = new MusicBrowser.TileBudget().fitting(page);
        if (fit.isEmpty() && !page.isEmpty() && !text(page.get(0).get("img")).isEmpty()) {
            page.get(0).put("img", "");
            fit = new MusicBrowser.TileBudget().fitting(page);
        }
        next = start + fit.size();
        note = current.problem;
        if (fit.isEmpty() && !page.isEmpty()) {
            // A single oversized entry must not block access to the rest of the folder.
            next++;
            note = "This item is too large for the kiosk.";
        } else if (fit.isEmpty() && note == null) {
            note = discovery() ? "No recommendations or new tracks yet." : "Nothing here yet.";
        }
        List<Map<String, Object>> folders = new ArrayList<>(), items = new ArrayList<>();
        for (Map<String, Object> row : fit) {
            String index = text(row.get("index"));
            if (current.links.containsKey(index)) {
                visible.put(index, current.links.get(index));
                folders.add(row);
            } else items.add(row);
        }
        if (!discovery() && !folders.isEmpty()) sections.add(MusicBrowser.section("Folders", "folders", folders));
        if (!items.isEmpty()) sections.add(MusicBrowser.section(discovery() ? "Recently added tracks" : "Music", "flat", items));
        if (discovery() && !folders.isEmpty()) sections.add(MusicBrowser.section("Recommendations", "folders", folders));
        owner.publish();
    }
}
