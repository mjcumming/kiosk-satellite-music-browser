package io.github.mjcumming.musicbrowser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Tracks and books stay on the server until requested. Search shares the same filters and tile layout. */
final class LibraryPage {
    private static final int PAGE = 24;

    private enum Kind {
        ARTIST("artist", "Artists", "mdi:account-music"),
        TRACK("track", "Tracks", "mdi:music-note"),
        ALBUM("album", "Albums", "mdi:album"),
        PLAYLIST("playlist", "Playlists", "mdi:playlist-music"),
        RADIO("radio", "Stations", "mdi:radio-tower"),
        PODCAST("podcast", "Podcasts", "mdi:podcast"),
        AUDIOBOOK("audiobook", "Audiobooks", "mdi:book-open-variant");

        final String type, key, title, icon;

        Kind(String type, String title, String icon) {
            this.type = type;
            key = type.equals("radio") ? type : type + "s";
            this.title = title;
            this.icon = icon;
        }
    }

    private final MusicBrowser owner;
    static final List<Map<String, String>> TABS = new ArrayList<>();
    private static final List<Map<String, String>> SEARCH = new ArrayList<>();
    private static final List<Map<String, String>> FILTERS = Arrays.asList(
        label("all", "All"), label("recent", "Newest"), label("favorites", "Favorites"));

    static {
        TABS.add(label("favorites", "Favorites"));
        TABS.add(label("discover", "Discover"));
        TABS.add(label("browse", "Browse"));
        SEARCH.add(label("all", "All"));
        for (Kind kind : Arrays.asList(Kind.PLAYLIST, Kind.ARTIST, Kind.ALBUM, Kind.TRACK, Kind.RADIO, Kind.PODCAST, Kind.AUDIOBOOK)) {
            TABS.add(label(kind.key, kind == Kind.RADIO ? "Radio" : kind.title));
            SEARCH.add(label(kind.key, kind.title));
        }
    }

    private static Map<String, String> label(String key, String title) {
        Map<String, String> item = new HashMap<>();
        item.put("key", key);
        item.put("label", title);
        return item;
    }
    private String tab = "", filter;
    private int request, page;
    private boolean loading, more;
    private MusicBrowser.TileBudget budget;
    String query = "", note;
    List<Object> sections = new ArrayList<>();

    LibraryPage(MusicBrowser owner) { this.owner = owner; }

    boolean active() { return !tab.isEmpty(); }

    void refreshFavorites() {
        if (active() && "favorites".equals(filter)) load(tab.equals("tracks") ? Kind.TRACK : Kind.AUDIOBOOK);
    }

    void close() {
        ++request;
        tab = query = "";
        sections = new ArrayList<>();
    }

    void open(String name, String words) {
        tab = name;
        query = words;
        change(name, "all", "");
    }

    void change(String name, String action, String key) {
        if (!active() || !tab.equals(name) || !key.isEmpty() && !key.equals(String.valueOf(request))) return;
        if (tab.equals("search")) {
            if (action.equals("radios")) action = "radio";
            List<String> types = new ArrayList<>();
            for (Kind kind : Kind.values()) if (action.equals("all") || action.equals(kind.key)) types.add(kind.type);
            if (types.isEmpty()) return;
            filter = action;
            page = 1;
            search(types);
            return;
        }
        if (action.equals("older") && page > 1 && !loading) page--;
        else if (action.equals("newer") && more && !loading) page++;
        else if (Arrays.asList("all", "recent", "favorites").contains(action)) {
            filter = action;
            page = 1;
        } else return;
        load(tab.equals("tracks") ? Kind.TRACK : Kind.AUDIOBOOK);
    }

    Map<String, Object> controls() {
        Map<String, Object> data = new HashMap<>();
        data.put("category", tab);
        data.put("key", String.valueOf(request));
        data.put("filter", filter);
        data.put("options", tab.equals("search") ? SEARCH : FILTERS);
        data.put("page", page);
        data.put("older", !loading && page > 1);
        data.put("newer", more);
        data.put("loading", loading);
        return data;
    }

    private int begin(String message) {
        ++request;
        loading = true;
        more = false;
        budget = new MusicBrowser.TileBudget();
        note = message;
        sections = new ArrayList<>();
        owner.publish();
        return request;
    }

    private void load(Kind kind) {
        int mine = begin("Loading…");
        Map<String, Object> args = new HashMap<>();
        args.put("limit", PAGE + 1); // One extra item indicates another page without a second query.
        args.put("offset", (page - 1) * PAGE);
        args.put("order_by", filter.equals("recent") ? "timestamp_added_desc" : "sort_name");
        if (filter.equals("favorites")) args.put("favorite", true);
        owner.ask("music/" + kind.key + "/library_items", args, (ok, result, reason) -> owner.later(() -> {
            if (request != mine) return;
            loading = false;
            if (!ok || !(result instanceof List)) note = "Couldn’t load this page. " + MusicBrowser.plain(reason);
            else {
                List<?> rows = (List<?>) result;
                more = rows.size() > PAGE;
                add(kind, rows, PAGE);
                note = sections.isEmpty() ? "Nothing here yet." : null;
            }
            owner.publish();
        }));
    }

    private void search(List<String> types) {
        int mine = begin("Searching for “" + query + "”…");
        int limit = types.size() == 1 ? 25 : 6;
        Map<String, Object> args = new HashMap<>();
        args.put("search_query", query);
        args.put("media_types", types);
        args.put("limit", limit);
        owner.ask("music/search", args, (ok, result, reason) -> owner.later(() -> {
            if (request != mine) return;
            loading = false;
            if (!ok || !(result instanceof Map)) note = "The search didn’t work. " + MusicBrowser.plain(reason);
            else {
                for (Kind kind : Kind.values()) if (types.contains(kind.type)) {
                    Object rows = ((Map<?, ?>) result).get(kind.key);
                    if (rows instanceof List)
                        add(kind, (List<?>) rows, kind == Kind.ARTIST && types.size() > 1 ? 3 : limit);
                }
                note = sections.isEmpty() ? "Nothing found for “" + query + "”. Try fewer words." : null;
            }
            owner.publish();
        }));
    }

    private void add(Kind kind, List<?> rows, int count) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Object row : rows.subList(0, Math.min(count, rows.size()))) {
            if (!(row instanceof Map)) continue;
            Map<String, Object> item = MusicBrowser.tile((Map<?, ?>) row, kind.type + "s", kind.icon);
            if (!MusicBrowser.text(item.get("uri")).isEmpty()) items.add(item);
        }
        String style = kind == Kind.AUDIOBOOK && !tab.equals("search") ? "cover" : "flat";
        List<Map<String, Object>> visible = budget.fitting(items);
        if (!visible.isEmpty()) sections.add(MusicBrowser.section(kind.title, style, visible));
    }
}
