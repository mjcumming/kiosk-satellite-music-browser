package io.github.mjcumming.musicbrowser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import me.jxl.kiosk.plugins.CardRenderer;
import me.jxl.kiosk.plugins.CardSurface;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;

/**
 * Reads the library and the speakers from Music Assistant and publishes what the Music page and Music browser cards
 * draw. Taps come back here as commands. Everything runs on one thread.
 */
public final class MusicBrowser implements KioskPlugin {
    private static final int PAGE = 60;      // Fills whole rows at 2 to 6 tiles across.
    private static final int MOST = 240;
    private static final int ROOM = 40_000;  // Bytes for one list. Favorites, recent ones and the rest need the remainder of 64 KB.
    private static final long STALE_MS = 5 * 60_000;
    private static final long AWAY_MS = 30 * 60_000;
    private static final long PATIENCE_MS = 2 * 60_000;   // Music Assistant can take a minute when a choice is changed.
    private static final String[][] LETTERS = {
        {"", "All"}, {"a", "A–C"}, {"d", "D–F"}, {"g", "G–I"}, {"j", "J–L"}, {"m", "M–O"}, {"p", "P–R"}, {"s", "S–U"}, {"v", "V–Z"}};

    /** One kind of thing in the library: what the tab shows, and the recent ones first. */
    private static final class Shelf {
        final String kind, icon, title;
        List<Map<String, Object>> all = new ArrayList<>(), recent = new ArrayList<>();
        Shelf(String kind, String icon, String title) { this.kind = kind; this.icon = icon; this.title = title; }
    }

    private final Map<String, Shelf> shelves = new LinkedHashMap<>();
    private PluginHost host;
    private ScheduledExecutorService worker;
    private String base = "", error;
    private double width = 961, height;
    /** The cards being drawn and how wide they are, the latest last. The editor draws one beside the one on the dashboard. */
    private final Map<Ruler, Double> rulers = new LinkedHashMap<>();
    private final Map<String, Object> size = new HashMap<>();
    private long loadedAt;
    private boolean loading, read;

    private static final String SILENT = "Music Assistant gave no reason.";
    private List<Map<String, Object>> favorites = new ArrayList<>(), played = new ArrayList<>();
    private boolean favoritesRead, loadingFavorites, playedRead, shownBefore, browsing;
    /** Everywhere is picked. It lasts until a room is picked, or the cards have been away for half an hour. */
    private boolean everywhere;
    private long hiddenAt;
    /** Every player Music Assistant names, by id, as it last described them. */
    private final Map<String, Map<?, ?>> players = new LinkedHashMap<>();
    private boolean playersRead, following;
    /** The picked speaker. Kept in a file, so a restart of the kiosk doesn't forget it. */
    private String picked = "";
    /** The first of the rooms on the buttons, when there are more than fit. */
    private int firstRoom;
    private Map<String, Object> shownRoom;
    private long roomAt, joinedAt;
    private double began;
    private final java.util.Set<String> pairs = new java.util.HashSet<>();
    private final Map<String, Map<String, Object>> waiting = new LinkedHashMap<>();
    private final java.util.ArrayDeque<Long> shownAt = new java.util.ArrayDeque<>();
    private ScheduledFuture<?> flushing;
    private ScheduledFuture<?> roomLater, noteLater;
    /** What the offer of another room's music says while Join or Move here works, or why it failed. */
    private String offerNote;
    private String choices = "";
    // Settings. All of them can stay empty.
    private Map<String, Object> settings = Collections.emptyMap();
    /** A dropdown helper in Home Assistant that other screens share, the speaker behind each option, and what it last said. */
    private String dropdown = "";
    private final Map<String, String> options = new LinkedHashMap<>();
    private long wroteAt;
    /** Volumes asked for a moment ago, by speaker, so quick taps add up before Music Assistant answers. */
    private final Map<String, Integer> volumes = new HashMap<>();
    private final Map<String, Integer> sent = new HashMap<>();
    private final java.util.Set<String> unmute = new java.util.LinkedHashSet<>();
    private ScheduledFuture<?> settle, send;

    private String tab = "favorites", letter = "";
    private int show = PAGE;
    private String query = "", searchNote;
    private int searches;
    private List<Object> results = new ArrayList<>();

    private String uri = "", state = "", why;
    private Tap last;
    private ScheduledFuture<?> clear;

    @Override public void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        this.settings = settings;
        worker = Executors.newSingleThreadScheduledExecutor();
        shelves.put("playlists", new Shelf("playlists", "mdi:playlist-music", "All playlists"));
        shelves.put("radios", new Shelf("radios", "mdi:radio-tower", "Stations"));
        shelves.put("genres", new Shelf("genres", "mdi:music-circle-outline", "More genres"));
        shelves.put("artists", new Shelf("artists", "mdi:account-music", "All artists"));
        shelves.put("albums", new Shelf("albums", "mdi:album", "All albums"));
        later(this::publishUi);
        try { picked = new String(Files.readAllBytes(memory()), StandardCharsets.UTF_8).trim(); } catch (IOException | RuntimeException none) { /* Nothing picked yet. */ }
        later(this::publishRoom);
        later(this::publishFavorites);
        measure();
        host.publishCardRenderer("ruler", (surface, args) -> new Ruler(text(args.get("card"))));
        host.subscribe("dashboard.cards");
        later(this::followDropdown);
        later(this::load);
    }

    @Override public void configure(Map<String, Object> settings) {
        later(() -> { this.settings = settings; firstRoom = 0; followDropdown(); publishRoom(); });
    }

    @Override public void stop() { if (worker != null) worker.shutdownNow(); }

    @Override public void onEvent(String event, Map<String, Object> payload) {
        if (event.equals("ks.ma.subscription.players")) { later(() -> player(payload)); return; }
        if (event.startsWith("ks.ha.entity.")) { later(() -> { if (event.equals("ks.ha.entity." + dropdown)) dropdown(payload); }); return; }
        if (event.equals("settings.choices")) { later(() -> loadPlayers(text(payload.get("run")))); return; }
        if (!event.equals("ks.dashboard.cards")) return;
        boolean shown = number(payload.get("shown")) > 0;
        later(() -> {
            Object cards = payload.get("cards"), browser = cards instanceof Map ? ((Map<?, ?>) cards).get("browser") : null;
            boolean open = browser instanceof Map && number(((Map<?, ?>) browser).get("shown")) > 0;
            if (browsing && !open) open("favorites");   // The next visit starts on Favorites.
            browsing = open;
            if (shown) measure();
            long now = System.currentTimeMillis();
            if (shown && !shownBefore) {
                if (hiddenAt > 0 && now - hiddenAt > AWAY_MS && everywhere) { everywhere = false; publishRoom(); }
                if (now - loadedAt > STALE_MS) load(); else loadFavorites();
            }
            if (!shown && shownBefore) hiddenAt = now;
            shownBefore = shown;
        });
    }

    @Override public void execute(String command, Map<String, Object> arguments) {
        List<String> args = new ArrayList<>();
        if (arguments.get("args") instanceof List) for (Object a : (List<?>) arguments.get("args")) args.add(String.valueOf(a));
        String first = args.isEmpty() ? "" : args.get(0);
        later(() -> {
            switch (command) {
                case "refresh": load(); break;
                case "more": show = Math.min(show + PAGE, MOST); publish(); break;
                case "tab": open(first); break;
                case "jump": letter = first.equals("all") ? "" : first; show = PAGE; publish(); break;
                case "search": if (!first.trim().isEmpty()) search(first.trim()); break;
                case "play": if (args.size() == 3) tap(new Tap(args, current(), everywhere ? together() : Collections.emptyList())); break;
                case "room":
                    if (first.equals("more")) { firstRoom += 3; publishRoom(); }
                    else if (first.equals("everywhere")) everywhere();
                    else if (!first.isEmpty()) room(first);
                    break;
                case "everywhere": everywhere(); break;
                case "join": case "move": if (!first.isEmpty()) bring(first, command.equals("move")); break;
                case "leave": part(); break;
                case "volume": volume(!first.equals("down")); break;
                case "mute": mute(); break;
                case "previous": case "next": case "playPause": transport(command); break;
                case "off": off(); break;
                default:
            }
        });
    }

    private void open(String next) {
        if (!Arrays.asList("favorites", "playlists", "radio", "artists", "albums").contains(next)) return;
        tab = next;
        letter = "";
        show = PAGE;
        publish();
    }

    // ---- Playing ----

    /** A tile that was tapped, with where it should play. `together` is every speaker for Everywhere, and else empty. */
    private static final class Tap {
        final String pick, title, home, room;
        final List<String> together;
        final long at = System.currentTimeMillis();
        /** What the queue held when this was tapped. Every play makes new queue items, so the same one means old music. */
        String before = "";
        Tap(List<String> args, String room, List<String> together) {
            pick = args.get(0); title = args.get(1); home = args.get(2);
            this.room = room;
            this.together = together;
        }
    }

    /** One tap plays, whatever is on. The last tap wins: answers for an earlier one are ignored. */
    private void tap(Tap tap) {
        if (state.equals("starting") && tap.pick.equals(uri) && last != null && tap.room.equals(last.room) && tap.together.equals(last.together)) return;   // A double tap.
        last = tap;
        if (!available(tap.room)) { ui(tap.pick, "failed", tap.room.isEmpty() ? "No speaker found." : "The speaker isn’t available.", 10); return; }
        ui(tap.pick, "starting", null, (int) (PATIENCE_MS / 1000) + 30);
        // A speaker's own queue has the speaker's id, also while it plays along with another.
        ask("player_queues/get", Collections.singletonMap("queue_id", tap.room), (found, queue, why) -> later(() -> {
            if (found && queue instanceof Map) tap.before = item((Map<?, ?>) queue);
        }));
        if (tap.pick.startsWith("find:")) find(tap);
        else play(tap, tap.pick);
    }

    private void failed(Tap tap, String reason) { if (tap == last) ui(tap.pick, "failed", reason, 10); }

    /** A genre button names its playlist: the library's own first, else the best match Music Assistant finds. */
    private void find(Tap tap) {
        String name = tap.pick.substring(5).trim();
        if (name.contains("://")) { play(tap, name); return; }
        for (Map<String, Object> p : shelves.get("playlists").all) {
            if (name.equalsIgnoreCase(text(p.get("name")))) { play(tap, text(p.get("uri"))); return; }
        }
        Map<String, Object> args = new HashMap<>();
        args.put("search_query", name);
        args.put("media_types", Collections.singletonList("playlist"));
        args.put("limit", 1);
        ask("music/search", args, (ok, data, reason) -> later(() -> {
            Object found = ok && data instanceof Map ? ((Map<?, ?>) data).get("playlists") : null;
            if (found instanceof List && !((List<?>) found).isEmpty()) play(tap, text(((Map<?, ?>) ((List<?>) found).get(0)).get("uri")));
            else failed(tap, ok ? "No playlist called " + name + "." : plain(reason));
        }));
    }

    /**
     * Groups the rooms as picked, then plays. Other rooms are left alone and volumes aren't touched: when a provider
     * can only play in one place, Music Assistant refuses and the tile shows what it says.
     */
    private void play(Tap tap, String media) {
        if (tap != last) return;
        if (tap.together.isEmpty()) { alone(tap, () -> start(tap, media)); return; }
        List<String> others = new ArrayList<>(tap.together);
        others.remove(tap.room);
        Map<String, Object> args = new HashMap<>();
        args.put("target_player", tap.room);
        args.put("player_ids_to_add", others);
        // A room that joins with music of its own, even paused, keeps hold of it, and a provider that plays in one place
        // then refuses. It's about to play the new choice, so its own ends here.
        List<String> stop = new ArrayList<>();
        for (String id : others) if (leader(id) != leader(tap.room)) stop.add(id);
        quiet(tap, stop, () -> ask("players/cmd/set_members", args, (ok, result, reason) -> later(() -> { if (ok) start(tap, media); else failed(tap, plain(reason)); })));
    }

    private void quiet(Tap tap, List<String> rooms, Runnable then) {
        if (tap != last) return;
        if (rooms.isEmpty()) { then.run(); return; }
        ask("players/cmd/stop", Collections.singletonMap("player_id", rooms.get(0)), (ok, data, reason) -> later(() -> {
            if (!ok) host.log("Stop: " + reason);
            quiet(tap, rooms.subList(1, rooms.size()), then);
        }));
    }

    /** Takes the room out of its group, or the others out of the group it leads. */
    private void alone(Tap tap, Runnable then) {
        ask("players/get", Collections.singletonMap("player_id", tap.room), (ok, data, reason) -> later(() -> {
            if (tap != last) return;
            Map<?, ?> player = ok && data instanceof Map ? (Map<?, ?>) data : Collections.emptyMap();
            List<String> leave = new ArrayList<>();
            if ("group".equals(player.get("type"))) { then.run(); return; }   // Its speakers belong to it.
            if (!text(player.get("synced_to")).isEmpty()) leave.add(tap.room);
            else if (player.get("group_members") instanceof List)
                for (Object m : (List<?>) player.get("group_members")) if (!tap.room.equals(text(m))) leave.add(text(m));
            ungroup(tap, leave, then);
        }));
    }

    private void ungroup(Tap tap, List<String> leave, Runnable then) {
        if (tap != last) return;
        if (leave.isEmpty()) { then.run(); return; }
        ask("players/cmd/ungroup", Collections.singletonMap("player_id", leave.get(0)), (ok, data, reason) -> later(() -> {
            if (!ok) host.log("Ungroup: " + reason);
            ungroup(tap, leave.subList(1, leave.size()), then);
        }));
    }

    private void start(Tap tap, String media) {
        if (tap != last) return;
        String type = media.replaceFirst("^.*?://", "").replaceFirst("/.*$", "");
        // An artist, a genre and a song carry on with music like it: Music Assistant makes an endless playlist from one.
        boolean radio = Arrays.asList("artist", "genre", "track").contains(type);
        Map<String, Object> args = new HashMap<>();
        args.put("queue_id", tap.room);
        args.put("media", radio ? "radio_playlist://playlist/" + media : media);
        args.put("option", "replace");
        ask("player_queues/play_media", args, (ok, result, reason) -> later(() -> {
            // A slow provider can take longer than the 25 seconds a call may, and still play.
            if (ok || "timeout".equals(reason)) check(tap, 15, SILENT);
            else failed(tap, plain(reason));
        }));
    }

    /**
     * Music Assistant accepts a request before the speaker plays, so ask the queue whether it does. While a start is
     * under way it can still say "playing" for the music before it, so that flag has to be off. Only
     * quiet counts against it.
     */
    private void check(Tap tap, int tries, String problem) {
        if (tap != last) return;
        ask("player_queues/get", Collections.singletonMap("queue_id", tap.room), (ok, data, reason) -> later(() -> {
            if (tap != last) return;
            Map<?, ?> queue = ok && data instanceof Map ? (Map<?, ?>) data : Collections.emptyMap();
            Object extra = queue.get("extra_attributes");
            boolean busy = extra instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) extra).get("play_action_in_progress"));
            boolean old = !tap.before.isEmpty() && tap.before.equals(item(queue));
            if ("playing".equals(queue.get("state")) && !busy && !old) playing(tap);
            else if (tries > 0 && System.currentTimeMillis() - tap.at < PATIENCE_MS)
                worker.schedule(guarded(() -> check(tap, busy ? tries : tries - 1, problem)), 2, TimeUnit.SECONDS);
            else failed(tap, problem);
        }));
    }

    private static String item(Map<?, ?> queue) {
        Object now = queue.get("current_item");
        return now instanceof Map ? text(((Map<?, ?>) now).get("queue_item_id")) : "";
    }

    private void playing(Tap tap) {
        ui(tap.pick, "playing", null, 8);
        loadedAt = 0;   // The Recent rows have changed.
        if (tap.home.startsWith("ks://")) worker.schedule(guarded(() -> { if (tap == last) leave(tap.home); }), 1500, TimeUnit.MILLISECONDS);
    }

    /** Back to the page with the player, unless the browser has been left already. */
    private void leave(String home) {
        if (!browsing) return;
        host.executeCommand("openKioskLink", Collections.singletonMap("url", home), (done, d, r) -> { if (!done) host.log("Open " + home + ": " + r); });
    }

    // ---- The speakers, as Music Assistant reports them ----

    private Path memory() { return Paths.get(host.dataDirectory(), "room"); }

    private void follow() {
        if (following) return;
        following = true;
        Map<String, Object> filter = new HashMap<>();
        filter.put("events", Arrays.asList("player_added", "player_updated", "player_removed"));
        host.maSubscribe("players", filter, (ok, data, reason) -> { if (!ok) host.log("Following the speakers: " + reason); });
    }

    /** Reads every speaker. `run` is a refresh asked for on the settings page, or empty. */
    private void loadPlayers(String run) {
        Map<String, Object> args = new HashMap<>();
        args.put("return_unavailable", true);
        args.put("return_disabled", false);
        ask("players/all", args, (ok, data, reason) -> later(() -> {
            if (ok && data instanceof List) {
                players.clear();
                for (Object p : (List<?>) data) if (p instanceof Map) players.put(text(((Map<?, ?>) p).get("player_id")), (Map<?, ?>) p);
                playersRead = true;
                playersChanged();
            } else host.log("Speakers failed: " + reason);
            if (!run.isEmpty()) host.setupResult(run, ok ? "success" : "error", ok ? usable().size() + " found." : "Music Assistant: " + plain(reason));
        }));
    }

    private void player(Map<String, Object> event) {
        String type = text(event.get("type"));
        if (!type.equals("event")) { if (!type.equals("disconnected")) loadPlayers(""); return; }   // Something may have been missed.
        String id = text(event.get("objectId"));
        if ("player_removed".equals(event.get("event"))) players.remove(id);
        else if (event.get("data") instanceof Map) players.put(id, (Map<?, ?>) event.get("data"));
        else return;
        if (playersRead) playersChanged();
    }

    private void playersChanged() {
        // The first time, show the room where music is playing. After that it stays until someone picks another.
        if (picked.isEmpty()) {
            List<String> rooms = rooms();
            for (String id : rooms) if (picked.isEmpty() && "playing".equals(players.get(id) == null ? null : leader(id).get("playback_state"))) picked = id;
            if (picked.isEmpty() && !rooms.isEmpty()) picked = rooms.get(0);
        }
        joinLate();
        publishRoom();
        List<String> ids = usable(), names = new ArrayList<>();
        for (String id : ids) { String name = text(players.get(id).get("name")); names.add(name.length() > 80 ? name.substring(0, 80) : name); }
        if (choices.equals(ids + "" + names)) return;
        choices = ids + "" + names;
        int most = Math.min(200, ids.size());
        try { host.setSettingChoices("rooms.speaker", ids.subList(0, most).toArray(new String[0]), names.subList(0, most).toArray(new String[0])); }
        catch (RuntimeException old) { host.log("Speaker choices: " + old); }
    }

    /**
     * Just after a group stops, Music Assistant leaves out speakers it isn't ready for, without saying so. They are added
     * when it is, but only for two minutes, so a room that someone takes out later stays out.
     */
    private void joinLate() {
        long now = System.currentTimeMillis();
        if (last == null || last.together.isEmpty() || !everywhere || now - last.at > PATIENCE_MS || now - joinedAt < 5000) return;
        Map<?, ?> lead = players.get(last.room);
        if (lead == null || !"playing".equals(lead.get("playback_state"))) return;
        List<String> missing = new ArrayList<>();
        for (String id : last.together) if (available(id) && leader(id) != leader(last.room) && lists(lead, "can_group_with", id)) missing.add(id);
        if (missing.isEmpty()) return;
        joinedAt = now;
        Map<String, Object> args = new HashMap<>();
        args.put("target_player", last.room);
        args.put("player_ids_to_add", missing);
        ask("players/cmd/set_members", args, (ok, data, reason) -> { if (!ok) host.log("Joining late: " + reason); });
    }

    /** Speakers that can play, by name. What Music Assistant hides, and anything that isn't a speaker, stays out. */
    private List<String> usable() {
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, Map<?, ?>> e : players.entrySet()) {
            Map<?, ?> p = e.getValue();
            if (Arrays.asList("player", "multi_channel", "stereo_pair", "group").contains(text(p.get("type"))) && available(e.getKey())
                && !Boolean.TRUE.equals(p.get("hide_in_ui")) && !Boolean.TRUE.equals(p.get("private")) && !Boolean.TRUE.equals(p.get("needs_setup"))) ids.add(e.getKey());
        }
        Collections.sort(ids, (a, b) -> text(players.get(a).get("name")).compareToIgnoreCase(text(players.get(b).get("name"))));
        return ids;
    }

    private boolean available(String id) {
        Map<?, ?> p = players.get(id);
        return p != null && !Boolean.FALSE.equals(p.get("available")) && !Boolean.FALSE.equals(p.get("enabled"));
    }

    /** The rooms chosen in the settings, in that order, or else every speaker. */
    private Map<String, String> chosen() {
        Map<String, String> chosen = new LinkedHashMap<>();
        if (settings.get("rooms") instanceof List) for (Object row : (List<?>) settings.get("rooms")) {
            if (row instanceof Map && !text(((Map<?, ?>) row).get("speaker")).isEmpty()) chosen.put(text(((Map<?, ?>) row).get("speaker")), text(((Map<?, ?>) row).get("name")).trim());
        }
        return chosen;
    }

    private List<String> rooms() {
        Map<String, String> chosen = chosen();
        if (chosen.isEmpty()) return usable();
        List<String> ids = new ArrayList<>();
        for (String id : chosen.keySet()) if (available(id)) ids.add(id);
        return ids;
    }

    private String name(String id) {
        String own = chosen().get(id);
        if (own != null && !own.isEmpty()) return own;
        return players.get(id) == null ? "" : text(players.get(id).get("name"));
    }

    /** The picked room. With Everywhere it's the speaker the others follow. */
    private String current() {
        if (everywhere) { List<String> all = together(); if (!all.isEmpty()) return all.get(0); }
        List<String> rooms = rooms();
        // A speaker that is away stays picked, so a choice never lands in another room by surprise.
        if (rooms.contains(picked) || players.containsKey(picked) && (chosen().isEmpty() || chosen().containsKey(picked)) || !playersRead) return picked;
        return rooms.isEmpty() ? "" : rooms.get(0);
    }

    /** The speaker whose music this one plays: itself, or the one it follows. */
    private Map<?, ?> leader(String id) {
        Map<?, ?> p = players.get(id);
        if (p == null) return Collections.emptyMap();
        for (String key : new String[] {"synced_to", "active_group"}) {
            Map<?, ?> lead = players.get(text(p.get(key)));
            if (lead != null) return lead;
        }
        return p;
    }

    private static boolean lists(Map<?, ?> player, String key, String id) { return player.get(key) instanceof List && ((List<?>) player.get(key)).contains(id); }

    /**
     * Music Assistant leaves out speakers that already play together, and for up to a minute after a group stops some
     * that could. So a pair that could once still counts.
     */
    private boolean joins(String a, String b) {
        Map<?, ?> one = players.get(a), two = players.get(b);
        String pair = a.compareTo(b) < 0 ? a + " " + b : b + " " + a;
        if (lists(one, "can_group_with", b) || lists(two, "can_group_with", a) || leader(a) == leader(b)) pairs.add(pair);
        return pairs.contains(pair);
    }

    /** The speakers Everywhere plays on, the leading one first. Empty when no two can play together. */
    private List<String> together() {
        List<String> best = Collections.emptyList();
        if (Boolean.FALSE.equals(settings.get("everywhere"))) return best;
        List<String> rooms = rooms();
        rooms.removeIf(id -> "group".equals(players.get(id).get("type")));
        for (String lead : rooms) {
            List<String> all = new ArrayList<>(Collections.singletonList(lead));
            for (String other : rooms) if (!other.equals(lead) && joins(lead, other)) all.add(other);
            if (all.size() > 1 && all.size() > best.size()) best = all;
        }
        return best;
    }

    // ---- Rooms and volume ----

    private void tell(String command, String id, String key, Object value) {
        Map<String, Object> args = new HashMap<>();
        args.put("player_id", id);
        if (key != null) args.put(key, value);
        ask("players/cmd/" + command, args, (ok, data, reason) -> { if (!ok) host.log("Music Assistant, " + command + ": " + reason); });
    }

    /** Picking a room only shows it. The next choice plays there alone. */
    private void room(String id) {
        if (!rooms().contains(id)) return;
        everywhere = false;
        pick(id);
        writeDropdown();
    }

    private void everywhere() {
        List<String> all = together();
        if (all.isEmpty()) return;
        everywhere = true;
        pick(all.get(0));
        writeDropdown();
    }

    private void pick(String id) {
        picked = id;
        try { Files.write(memory(), id.getBytes(StandardCharsets.UTF_8)); } catch (IOException | RuntimeException e) { host.log("The room wasn't kept: " + e); }
        publishRoom();
    }

    /** What a press on the player works on. */
    private List<String> targets() {
        List<String> all = everywhere ? together() : Collections.emptyList();
        return !all.isEmpty() ? all : available(current()) ? Collections.singletonList(current()) : Collections.emptyList();
    }

    private void transport(String command) {
        String id = text(leader(current()).get("player_id"));
        if (!id.isEmpty()) tell(command.equals("playPause") ? "play_pause" : command, id, null, null);
    }

    private boolean muted() {
        List<String> all = targets();
        for (String id : all) if (!Boolean.TRUE.equals(players.get(id).get("volume_muted"))) return false;
        return !all.isEmpty();
    }

    private void mute() {
        boolean mute = !muted();
        for (String id : targets()) tell("volume_mute", id, "muted", mute);
    }

    /** Music off: what the settings say, or else every room that plays. */
    private void off() {
        if (settings.get("off") instanceof Map && !((Map<?, ?>) settings.get("off")).isEmpty()) {
            host.runAction("off", (ok, data, reason) -> { if (!ok) host.log("Music off: " + reason); });
            return;
        }
        java.util.Set<String> playing = new java.util.LinkedHashSet<>();
        for (String id : rooms()) {
            Map<?, ?> lead = leader(id);
            if (Arrays.asList("playing", "paused").contains(text(lead.get("playback_state")))) playing.add(text(lead.get("player_id")));
        }
        for (String id : playing) tell("stop", id, null, null);
    }

    /** Steps are small when it's quiet. */
    private void volume(boolean up) {
        for (String speaker : targets()) {
            Object level = players.get(speaker).get("volume_level");
            if (!(level instanceof Number)) continue;
            int now = volumes.containsKey(speaker) ? volumes.get(speaker) : ((Number) level).intValue();
            int step = up ? (now < 10 ? 1 : now < 20 ? 2 : 5) : (now <= 10 ? 1 : now <= 20 ? 2 : 5);
            volumes.put(speaker, Math.max(0, Math.min(100, up ? now + step : now - step)));
            if (Boolean.TRUE.equals(players.get(speaker).get("volume_muted"))) unmute.add(speaker);
        }
        publishRoom();
        // Kiosk Satellite allows 8 requests at a time, so quick taps on every speaker are sent as one change.
        if (send != null) send.cancel(false);
        send = worker.schedule(guarded(this::sendVolumes), 200, TimeUnit.MILLISECONDS);
        if (settle != null) settle.cancel(false);
        settle = worker.schedule(guarded(() -> { volumes.clear(); sent.clear(); publishRoom(); }), 3, TimeUnit.SECONDS);
    }

    private void sendVolumes() {
        for (String speaker : unmute) tell("volume_mute", speaker, "muted", false);
        unmute.clear();
        for (Map.Entry<String, Integer> v : volumes.entrySet())
            if (!v.getValue().equals(sent.put(v.getKey(), v.getValue()))) tell("volume_set", v.getKey(), "volume_level", v.getValue());
    }

    // ---- The shared dropdown, when one is set ----

    private void followDropdown() {
        String next = text(settings.get("dropdown"));
        if (next.equals(dropdown)) return;
        if (!dropdown.isEmpty()) host.unsubscribe("ha.entity." + dropdown);
        dropdown = next;
        options.clear();
        if (!next.isEmpty()) host.subscribe("ha.entity." + next);
    }

    /** Its options are speakers in Home Assistant, which keeps Music Assistant's id for each, or the names of rooms. */
    private void dropdown(Map<String, Object> entity) {
        if (!"available".equals(entity.get("status"))) return;
        Object attributes = entity.get("attributes"), list = attributes instanceof Map ? ((Map<?, ?>) attributes).get("options") : null;
        String state = text(entity.get("state"));
        if (list instanceof List) for (Object o : (List<?>) list) {
            String option = text(o);
            if (!option.startsWith("media_player.") || options.containsKey(option)) continue;
            options.put(option, "");
            Map<String, Object> entry = new HashMap<>();
            entry.put("type", "config/entity_registry/get");
            entry.put("entity_id", option);
            host.haCall(entry, (ok, data, reason) -> later(() -> {
                if (ok && data instanceof Map) options.put(option, text(((Map<?, ?>) data).get("unique_id")));
                else { options.remove(option); host.log("No id for " + option + ": " + reason); }
                if (option.equals(state)) chose(option);
            }));
        }
        chose(state);
    }

    private void chose(String option) {
        String id = text(options.get(option));
        if (id.isEmpty()) for (String room : rooms()) if (name(room).equalsIgnoreCase(option)) id = room;
        // Its answer to a change made here can be late, and must not undo the next one.
        if (id.isEmpty() || id.equals(picked) || System.currentTimeMillis() - wroteAt < 2000) return;
        everywhere = false;
        pick(id);
    }

    private void writeDropdown() {
        if (dropdown.isEmpty()) return;
        String option = null;
        for (Map.Entry<String, String> o : options.entrySet()) if (o.getValue().equals(picked)) option = o.getKey();
        if (option == null) option = name(picked);
        wroteAt = System.currentTimeMillis();
        Map<String, Object> data = new HashMap<>(), message = new HashMap<>();
        data.put("entity_id", dropdown);
        data.put("option", option);
        message.put("type", "call_service");
        message.put("domain", "input_select");
        message.put("service", "select_option");
        message.put("service_data", data);
        host.haCall(message, (ok, result, reason) -> { if (!ok) host.log("The dropdown: " + reason); });
    }

    // ---- What the player and the room buttons read ----

    /** At most four changes a second, which leaves room for the lists. */
    private void publishRoom() {
        if (roomLater != null && !roomLater.isDone()) return;
        long wait = roomAt + 250 - System.currentTimeMillis();
        if (wait > 0) { roomLater = worker.schedule(guarded(this::publishRoomNow), wait, TimeUnit.MILLISECONDS); return; }
        publishRoomNow();
    }

    private void publishRoomNow() {
        String id = current();
        List<String> all = together();
        boolean every = everywhere && !all.isEmpty();
        Map<?, ?> player = players.get(id) == null ? Collections.emptyMap() : players.get(id), lead = leader(id);
        Map<?, ?> media = lead.get("current_media") instanceof Map ? (Map<?, ?>) lead.get("current_media") : Collections.emptyMap();
        String playback = text(lead.get("playback_state"));
        boolean on = available(id) && (playback.equals("playing") || playback.equals("paused")) && !text(media.get("title")).isEmpty();
        Map<String, Object> room = new HashMap<>();
        room.put("everywhere", every);
        room.put("name", every ? "Everywhere" : name(id));
        room.put("note", !playersRead ? "Loading…" : id.isEmpty() ? "No speakers found in Music Assistant" : !available(id) ? "This speaker isn’t available" : "Tap a cover to start");
        room.put("playing", on && playback.equals("playing"));
        room.put("title", on ? text(media.get("title")) : null);
        room.put("artist", text(media.get("artist")));
        String art = text(media.get("image_url"));
        room.put("art", !on || art.isEmpty() ? null : art.startsWith("/") ? base + art : art);
        Object level = volumes.containsKey(id) ? volumes.get(id) : player.get("volume_level");
        room.put("level", available(id) && level instanceof Number ? ((Number) level).intValue() : null);
        room.put("muted", muted());
        progress(room, lead, media, on && playback.equals("playing"));
        room.put("rooms", buttons(id, every, !all.isEmpty()));
        if (on) offerNote = null;   // It worked.
        room.put("offer", every || on ? null : offer(id));
        String follows = text(player.get("synced_to"));
        room.put("follows", every || !available(id) || !players.containsKey(follows) ? null : brief(name(follows)));
        if (room.equals(shownRoom)) return;
        roomAt = System.currentTimeMillis();
        show("room", room);
        shownRoom = room;
    }

    /** While it plays, the card counts on from when the song began, so nothing is published each second. */
    private void progress(Map<String, Object> room, Map<?, ?> lead, Map<?, ?> media, boolean playing) {
        boolean own = media.get("elapsed_time") instanceof Number;
        double elapsed = number(own ? media.get("elapsed_time") : lead.get("elapsed_time")), length = number(media.get("duration"));
        double at = number(own ? media.get("elapsed_time_last_updated") : lead.get("elapsed_time_last_updated"));
        room.put("duration", length > 0 ? length : null);
        if (!playing || at <= 0) { room.put("began", null); room.put("elapsed", Math.floor(elapsed)); return; }
        // The reports differ by a little each time. Only a real jump, such as the next song, moves it.
        if (Math.abs(at - elapsed - began) > 2) began = at - elapsed;
        room.put("began", began);
        room.put("elapsed", null);
    }

    /** Music in another room that the picked one could join or take over, while it plays nothing itself. */
    private Map<String, Object> offer(String id) {
        if (!available(id)) return null;
        for (String other : rooms()) {
            Map<?, ?> lead = leader(other);
            String from = text(lead.get("player_id"));
            if (other.equals(id) || from.isEmpty() || lead == leader(id) || !"playing".equals(lead.get("playback_state")) || !joins(id, from)) continue;
            Map<?, ?> media = lead.get("current_media") instanceof Map ? (Map<?, ?>) lead.get("current_media") : Collections.emptyMap();
            if (text(media.get("title")).isEmpty()) continue;
            String artist = text(media.get("artist"));
            Map<String, Object> offer = new HashMap<>();
            offer.put("key", from);
            offer.put("room", name(rooms().contains(from) ? from : other));
            offer.put("song", clip(text(media.get("title")) + (artist.isEmpty() ? "" : " · " + artist)));
            offer.put("note", offerNote);
            return offer;
        }
        return null;
    }

    /** Join plays the other room's music here too, in step. Move here takes it over, and the other room stops. */
    private void bring(String from, boolean move) {
        String id = current();
        if (everywhere || id.isEmpty() || id.equals(from) || !available(id) || !players.containsKey(from)) return;
        note(move ? "Moving…" : "Joining…", 15);
        PluginHost.CommandCallback done = (ok, data, reason) -> later(() -> { if (!ok) note(plain(reason).isEmpty() ? SILENT : plain(reason), 10); });
        if (!move) {
            Map<String, Object> args = new HashMap<>();
            args.put("target_player", from);
            args.put("player_ids_to_add", Collections.singletonList(id));
            ask("players/cmd/set_members", args, done);
            return;
        }
        Map<String, Object> args = new HashMap<>();
        args.put("source_queue_id", from);
        args.put("target_queue_id", id);
        args.put("auto_play", true);
        Runnable transfer = () -> ask("player_queues/transfer", args, done);
        if (text(players.get(id).get("synced_to")).isEmpty()) transfer.run();
        else ask("players/cmd/ungroup", Collections.singletonMap("player_id", id), (ok, data, reason) -> later(() -> { if (ok) transfer.run(); else done.onResult(false, null, reason); }));
    }

    /** Leave: the picked room stops playing the group's music. The room it followed plays on. */
    private void part() {
        String id = current();
        if (everywhere || id.isEmpty() || !players.containsKey(id) || text(players.get(id).get("synced_to")).isEmpty()) return;
        ask("players/cmd/ungroup", Collections.singletonMap("player_id", id), (ok, data, reason) -> later(() -> {
            if (!ok) { host.log("Leave: " + reason); note(plain(reason).isEmpty() ? SILENT : plain(reason), 10); }
        }));
    }

    private void note(String note, int seconds) {
        if (noteLater != null) noteLater.cancel(false);
        offerNote = note;
        publishRoom();
        noteLater = worker.schedule(guarded(() -> { offerNote = null; publishRoom(); }), seconds, TimeUnit.SECONDS);
    }

    /** Four fit. With more, the last one shows the next ones. */
    private List<Object> buttons(String id, boolean every, boolean canJoin) {
        List<String> keys = new ArrayList<>(rooms());
        if (canJoin) keys.add("everywhere");
        if (keys.size() > 4) {
            if (firstRoom >= keys.size()) firstRoom = 0;
            keys = new ArrayList<>(keys.subList(firstRoom, Math.min(firstRoom + 3, keys.size())));
            keys.add("more");
        }
        List<Object> buttons = new ArrayList<>();
        for (String key : keys) {
            boolean special = key.equals("everywhere") || key.equals("more");
            Map<String, Object> one = new HashMap<>();
            one.put("key", key);
            one.put("name", key.equals("everywhere") ? "Everywhere" : key.equals("more") ? "More…" : brief(name(key)));
            one.put("on", every ? key.equals("everywhere") : key.equals(id));
            one.put("playing", !special && "playing".equals(leader(key).get("playback_state")));
            buttons.add(one);
        }
        return buttons;
    }

    private void ui(String pick, String next, String reason, int seconds) {
        if (clear != null) clear.cancel(false);
        uri = pick;
        state = next;
        why = reason;
        if (next.equals("failed")) host.log("Play failed: " + reason);
        publishUi();
        clear = worker.schedule(guarded(() -> { uri = ""; state = ""; why = null; publishUi(); }), seconds, TimeUnit.SECONDS);
    }

    // ---- The library ----

    /** Asked again whenever the cards come or go or change width, because a screen can be turned. */
    private void measure() {
        try { screen(); }
        // Kiosk Satellite takes 20 commands a second, and the lists ask for many when it starts.
        catch (IllegalStateException busy) { worker.schedule(guarded(this::measure), 1500, TimeUnit.MILLISECONDS); }
    }

    private void screen() {
        host.executeCommand("getDeviceInfo", Collections.emptyMap(), (ok, data, reason) -> later(() -> {
            if (!ok || !(data instanceof Map)) return;
            double pixels = number(((Map<?, ?>) data).get("screenWidth")), tall = number(((Map<?, ?>) data).get("screenHeight")), density = number(((Map<?, ?>) data).get("screenDensity"));
            if (pixels <= 0 || density <= 0) return;
            double w = Math.floor(pixels / density), h = Math.floor(tall / density);
            if (w == width && h == height) return;
            width = w;
            height = h;
            publish();
        }));
    }

    /** An empty pixel line in a card, there because Kiosk Satellite tells a texture how wide it is. */
    private final class Ruler implements CardRenderer {
        private final String card;
        Ruler(String card) { this.card = card; }

        @Override public void onFrame(CardSurface surface, long frameTimeNanos) {
            android.graphics.Canvas canvas = surface.lockCanvas();
            if (canvas != null) {
                canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
                surface.unlockCanvasAndPost(canvas);
            }
            onResize(surface, surface.width(), surface.height());
        }

        @Override public void onResize(CardSurface surface, int pixels, int high) {
            double wide = Math.floor(pixels / (double) surface.density() + 0.01);
            later(() -> { rulers.remove(this); rulers.put(this, wide); resize(card); });
        }

        @Override public void onDestroy() { later(() -> { rulers.remove(this); resize(card); }); }
    }

    private void resize(String card) {
        Double wide = null;
        for (Map.Entry<Ruler, Double> one : rulers.entrySet()) if (one.getKey().card.equals(card)) wide = one.getValue();
        if (wide == null || wide < 100 || wide.equals(size.get(card))) return;
        size.put(card, wide);
        show("size", new HashMap<>(size));
        measure();   // The screen may have been turned.
    }

    private void load() {
        if (loading) return;
        loading = true;
        ask("info", Collections.emptyMap(), (ok, data, reason) -> later(() -> {
            if (!ok || !(data instanceof Map)) { failed(reason); return; }
            base = text(((Map<?, ?>) data).get("base_url")).replaceAll("/+$", "");
            follow();
            loadPlayers("");
            loadFavorites();
            loadShelf(new ArrayList<>(shelves.values()), 0);
        }));
    }

    private void loadShelf(List<Shelf> order, int at) {
        if (at == order.size()) {
            loading = false;
            read = true;
            error = null;
            loadedAt = System.currentTimeMillis();
            publish();
            publishFavorites();   // The Music page can show the playlists.
            return;
        }
        Shelf shelf = order.get(at);
        Runnable rest = () -> list(shelf, "sort_name", Integer.MAX_VALUE, new ArrayList<>(), rows -> {
            shelf.all = rows;
            publish();
            loadShelf(order, at + 1);
        });
        if (shelf.kind.equals("genres") || shelf.kind.equals("radios")) rest.run();
        else list(shelf, "last_played_desc", 8, new ArrayList<>(), rows -> { shelf.recent = rows; rest.run(); });
    }

    /** What has a heart in Music Assistant. Songs stay out: hundreds of them would bury the rest. */
    private void loadFavorites() {
        if (loadingFavorites || base.isEmpty()) return;
        loadingFavorites = true;
        loadFavorites(new String[] {"playlists", "artists", "albums", "radios"}, 0, new ArrayList<>());
    }

    private void loadFavorites(String[] kinds, int at, List<Map<String, Object>> into) {
        if (at == kinds.length) {
            loadingFavorites = false;
            favoritesRead = true;
            favorites = into;
            publishFavorites();
            if (tab.equals("favorites")) publish();
            loadPlayed();
            return;
        }
        Shelf shelf = shelves.get(kinds[at]);
        Map<String, Object> args = new HashMap<>();
        args.put("favorite", true);
        args.put("limit", 40);
        args.put("order_by", "sort_name");
        ask("music/" + shelf.kind + "/library_items", args, (ok, data, reason) -> later(() -> {
            // Keep what is on the screen when Music Assistant doesn't answer.
            if (!ok || !(data instanceof List)) { loadingFavorites = false; host.log("Favorites failed: " + reason); return; }
            for (Object row : (List<?>) data) if (row instanceof Map) into.add(tile((Map<?, ?>) row, shelf.kind, shelf.icon));
            loadFavorites(kinds, at + 1, into);
        }));
    }

    /** What was played last, newest first: playlists, albums, artists and stations, not single songs. */
    private void loadPlayed() {
        Map<String, Object> args = new HashMap<>();
        args.put("limit", 40);
        args.put("media_types", Arrays.asList("playlist", "album", "artist", "radio"));
        args.put("fully_played_only", false);
        ask("music/recently_played_items", args, (ok, data, reason) -> later(() -> {
            if (!ok || !(data instanceof List)) { host.log("Recent failed: " + reason); return; }
            List<Map<String, Object>> into = new ArrayList<>();
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Object row : (List<?>) data) {
                if (!(row instanceof Map)) continue;
                Map<?, ?> r = (Map<?, ?>) row;
                Shelf shelf = shelves.get(text(r.get("media_type")) + "s");
                if (shelf == null) continue;
                Map<String, Object> tile = tile(r, shelf.kind, shelf.icon);
                if (text(tile.get("uri")).isEmpty()) tile.put("uri", text(r.get("provider")) + "://" + text(r.get("media_type")) + "/" + text(r.get("item_id")));
                if (seen.add(text(tile.get("uri")))) into.add(tile);
            }
            playedRead = true;
            played = into;
            publishFavorites();
        }));
    }

    /** The Music page shows one of these, as its card's setting says: the favorites, what was played last, or the playlists. */
    private void publishFavorites() {
        Shelf lists = shelves.get("playlists");
        List<Map<String, Object>> mine = new ArrayList<>(lists.recent);
        for (Map<String, Object> p : lists.all) if (mine.size() < 20 && !mine.stream().anyMatch(m -> m.get("uri").equals(p.get("uri")))) mine.add(p);
        Map<String, Object> fav = new HashMap<>();
        fav.put("items", fitting(first(favorites, 20)));
        fav.put("note", favoritesNote());
        fav.put("recent", fitting(first(played, 20)));
        fav.put("recentNote", !played.isEmpty() ? null : !playedRead ? (error != null ? error : "Loading…") : "Nothing played yet.");
        fav.put("lists", fitting(first(mine, 20)));
        fav.put("listsNote", !mine.isEmpty() ? null : !read ? (error != null ? error : "Loading…") : "No playlists yet. Add some to the library in Music Assistant.");
        show("fav", fav);
    }

    private String favoritesNote() {
        return !favorites.isEmpty() ? null : !favoritesRead ? (error != null ? error : "Loading…") : "No favorites yet. Tap the heart on a playlist, artist or album in Music Assistant.";
    }

    private interface Rows { void got(List<Map<String, Object>> rows); }

    /** Pages of 100 stay well under the 512 KB a Music Assistant result may have. */
    private void list(Shelf shelf, String order, int want, List<Map<String, Object>> into, Rows done) {
        int limit = Math.min(100, want - into.size());
        Map<String, Object> args = new HashMap<>();
        args.put("limit", limit);
        args.put("offset", into.size());
        args.put("order_by", order);
        if (shelf.kind.equals("genres")) args.put("hide_empty", true);
        ask("music/" + shelf.kind + "/library_items", args, (ok, data, reason) -> later(() -> {
            if (!ok || !(data instanceof List)) { failed(reason); return; }
            int got = ((List<?>) data).size();
            for (Object row : (List<?>) data) into.add(row instanceof Map ? tile((Map<?, ?>) row, shelf.kind, shelf.icon) : new HashMap<>());
            if (got == limit && into.size() < want) list(shelf, order, want, into, done);
            else done.got(into);
        }));
    }

    private void failed(String reason) {
        loading = false;
        error = "Couldn’t reach Music Assistant. Trying again…";
        host.log("Library failed: " + reason);
        publish();
        publishFavorites();
        worker.schedule(guarded(this::load), 30, TimeUnit.SECONDS);
    }

    private Map<String, Object> tile(Map<?, ?> row, String kind, String icon) {
        Map<String, Object> tile = new HashMap<>();
        String sub = "";
        if (kind.equals("playlists")) sub = text(row.get("owner"));
        else if (kind.equals("artists")) sub = "Artist radio";
        else if (kind.equals("genres")) sub = "Genre radio";
        else if (row.get("artists") instanceof List) {
            List<String> names = new ArrayList<>();
            for (Object a : (List<?>) row.get("artists")) if (a instanceof Map) names.add(text(((Map<?, ?>) a).get("name")));
            sub = String.join(", ", names);
        }
        tile.put("uri", text(row.get("uri")));
        tile.put("name", clip(text(row.get("name")).trim()));
        tile.put("sub", clip(sub));
        tile.put("sort", text(row.get("sort_name")).toLowerCase(Locale.ROOT));
        tile.put("img", kind.equals("genres") ? "" : image(row));
        tile.put("icon", icon);
        return tile;
    }

    /** The cover's id on Music Assistant's own image proxy, so the kiosk gets it sized for a tile. */
    private static String image(Map<?, ?> row) {
        Object metadata = row.get("metadata"), images = metadata instanceof Map ? ((Map<?, ?>) metadata).get("images") : null;
        Map<?, ?> best = row.get("image") instanceof Map ? (Map<?, ?>) row.get("image") : null;
        if (images instanceof List) for (Object i : (List<?>) images) {
            if (!(i instanceof Map)) continue;
            if (best == null || "thumb".equals(((Map<?, ?>) i).get("type")) && !"thumb".equals(best.get("type"))) best = (Map<?, ?>) i;
        }
        // An album often has no picture of its own in a search result, but a song's album does.
        if (best == null && row.get("album") instanceof Map) return image((Map<?, ?>) row.get("album"));
        return best == null ? "" : text(best.get("proxy_id"));
    }

    // ---- Search ----

    private void search(String words) {
        int mine = ++searches;
        tab = "search";
        query = words;
        results = new ArrayList<>();
        searchNote = "Searching for “" + words + "”…";
        publish();
        Map<String, Object> args = new HashMap<>();
        args.put("search_query", words);
        args.put("media_types", Arrays.asList("artist", "track", "album", "playlist", "radio"));
        args.put("limit", 6);
        ask("music/search", args, (ok, data, reason) -> later(() -> {
            if (mine != searches) return;
            if (!ok || !(data instanceof Map)) searchNote = "The search didn’t work: " + plain(reason);
            else {
                Map<?, ?> found = (Map<?, ?>) data;
                group(found, "artists", "artists", "mdi:account-music", "Artists", 3);
                group(found, "tracks", "tracks", "mdi:music-note", "Songs", 6);
                group(found, "albums", "albums", "mdi:album", "Albums", 6);
                group(found, "playlists", "playlists", "mdi:playlist-music", "Playlists", 6);
                group(found, "radio", "radios", "mdi:radio-tower", "Stations", 6);
                searchNote = results.isEmpty() ? "Nothing found for “" + words + "”. Check the spelling or try fewer words." : null;
            }
            if (tab.equals("search")) publish();
        }));
    }

    private void group(Map<?, ?> found, String key, String kind, String icon, String title, int most) {
        List<Map<String, Object>> tiles = new ArrayList<>();
        if (found.get(key) instanceof List) for (Object row : (List<?>) found.get(key)) {
            if (row instanceof Map && tiles.size() < most) tiles.add(tile((Map<?, ?>) row, kind, icon));
        }
        if (!tiles.isEmpty()) results.add(section(title, "flat", tiles));
    }

    // ---- What the card reads ----

    private static Map<String, Object> section(String title, String style, List<Map<String, Object>> tiles) {
        Map<String, Object> section = new HashMap<>();
        section.put("title", title);
        section.put("style", style);
        section.put("items", tiles);
        return section;
    }

    private void publish() {
        List<Object> sections = new ArrayList<>();
        boolean more = false;
        String note = null;
        if (tab.equals("search")) {
            sections = results;
            note = searchNote;
        } else if (tab.equals("favorites")) {
            if (!favorites.isEmpty()) sections.add(section("Favorites", "cover", first(favorites, PAGE)));
            note = favoritesNote();
        } else if (tab.equals("radio")) {
            Shelf stations = shelves.get("radios"), genres = shelves.get("genres");
            Map<String, Object> saved = section(stations.title, "flat", first(stations.all, PAGE));
            if (stations.all.isEmpty()) saved.put("note", "No saved stations yet. Add some to the library in Music Assistant.");
            sections.add(saved);
            if (!genres.all.isEmpty()) sections.add(section(genres.title, "flat", first(genres.all, PAGE)));
        } else {
            Shelf shelf = shelves.get(tab);
            String style = tab.equals("artists") ? "round" : "cover";
            int from = 0;
            boolean full = false;
            while (!letter.isEmpty() && from < shelf.all.size() && text(shelf.all.get(from).get("sort")).compareTo(letter) < 0) from++;
            List<Map<String, Object>> rest = shelf.all.subList(from, shelf.all.size());
            if (letter.isEmpty() && !shelf.recent.isEmpty()) sections.add(section("Recent", style, shelf.recent));
            if (!shelf.all.isEmpty()) {
                List<Map<String, Object>> shown = fitting(first(rest, show));
                full = shown.size() < Math.min(show, rest.size());
                Map<String, Object> all = section(shelf.title + " (" + shelf.all.size() + ")", style, shown);
                if (shelf.all.size() > PAGE) all.put("letters", letters());
                sections.add(all);
            } else note = error != null ? error : !read ? "Loading…" : "Nothing here yet.";
            more = !full && rest.size() > show && show < MOST;
        }
        List<Object> steps = new ArrayList<>();
        for (int i = 0; i < 125; i++) steps.add(i);
        Map<String, Object> lib = new HashMap<>();
        lib.put("steps", steps);
        lib.put("width", width);
        lib.put("height", height);
        lib.put("base", base);
        lib.put("tab", tab);
        lib.put("query", query);
        lib.put("sections", sections);
        lib.put("more", more);
        lib.put("note", note);
        show("lib", lib);
    }

    private List<Object> letters() {
        List<Object> letters = new ArrayList<>();
        for (String[] l : LETTERS) {
            Map<String, Object> one = new HashMap<>();
            one.put("key", l[0].isEmpty() ? "all" : l[0]);
            one.put("label", l[1]);
            one.put("on", l[0].equals(letter));
            letters.add(one);
        }
        return letters;
    }

    private void publishUi() {
        Map<String, Object> ui = new HashMap<>();
        ui.put("uri", uri);
        ui.put("state", state);
        ui.put("why", why);
        show("ui", ui);
    }

    /** Kiosk Satellite takes ten changes a second. Past nine they wait, and only the newest of each is sent. */
    private void show(String key, Map<String, Object> data) {
        waiting.remove(key);
        waiting.put(key, data);
        flush();
    }

    private void flush() {
        long now = System.currentTimeMillis();
        while (!shownAt.isEmpty() && now - shownAt.peekFirst() > 1050) shownAt.removeFirst();
        while (!waiting.isEmpty() && shownAt.size() < 9) {
            String key = waiting.keySet().iterator().next();
            shownAt.addLast(now);
            host.publishCardData(key, waiting.remove(key));
        }
        if (!waiting.isEmpty() && (flushing == null || flushing.isDone()))
            flushing = worker.schedule(guarded(() -> { flushing = null; flush(); }), shownAt.peekFirst() + 1060 - now, TimeUnit.MILLISECONDS);
    }

    // ---- Small helpers ----

    /** As many tiles as fit, without the sort name the card doesn't read. Everything published shares 64 KB. */
    private static List<Map<String, Object>> fitting(List<Map<String, Object>> tiles) {
        List<Map<String, Object>> fit = new ArrayList<>();
        int bytes = 0;
        for (Map<String, Object> tile : tiles) {
            Map<String, Object> one = new HashMap<>(tile);
            one.remove("sort");
            for (Map.Entry<String, Object> e : one.entrySet()) bytes += e.getKey().length() + 6 + text(e.getValue()).getBytes(StandardCharsets.UTF_8).length;
            if (bytes > ROOM) break;
            fit.add(one);
        }
        return fit;
    }

    private static List<Map<String, Object>> first(List<Map<String, Object>> list, int most) {
        return new ArrayList<>(list.subList(0, Math.min(most, list.size())));
    }

    /** Music Assistant's reason without the number in front of it. */
    private static String plain(String reason) { return text(reason).replaceFirst("^\\d+: ", ""); }

    /** A name for a button. */
    private static String brief(String s) { return s.length() > 20 ? s.substring(0, 19) + "…" : s; }

    private static String clip(String s) { return s.length() > 60 ? s.substring(0, 59) + "…" : s; }

    /** Kiosk Satellite takes 20 requests a second and 8 at a time. One too many is asked again a moment later. */
    private void ask(String command, Map<String, Object> args, PluginHost.CommandCallback done) {
        try { host.maCall(command, args, done); }
        catch (IllegalStateException busy) { if (!worker.isShutdown()) worker.schedule(guarded(() -> ask(command, args, done)), 400, TimeUnit.MILLISECONDS); }
    }

    private void later(Runnable work) {
        try { worker.execute(guarded(work)); } catch (RejectedExecutionException stopped) { /* The plugin is off. */ }
    }

    private Runnable guarded(Runnable work) {
        return () -> {
            try { work.run(); } catch (RuntimeException e) { if (!worker.isShutdown()) host.log("Music browser: " + e); }
        };
    }

    private static String text(Object o) { return o == null ? "" : String.valueOf(o); }
    private static double number(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : 0; }
}
