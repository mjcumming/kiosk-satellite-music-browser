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
    private static final int ROOM = 34_000;  // Leave room for the queue, favorites and player within the shared 64 KB.
    private static final long STALE_MS = 5 * 60_000;
    private static final long AWAY_MS = 30 * 60_000;
    private static final long PATIENCE_MS = 2 * 60_000;   // Music Assistant can take a minute when a choice is changed.
    private static final String[][] LETTERS = {
        {"", "All"}, {"a", "A–C"}, {"d", "D–F"}, {"g", "G–I"}, {"j", "J–L"}, {"m", "M–O"}, {"p", "P–R"}, {"s", "S–U"}, {"v", "V–Z"}};

    /** One kind of thing in the library: what the tab shows, and the recent ones first. */
    private static final class Shelf {
        final String kind, icon, title;
        List<Map<String, Object>> all = new ArrayList<>(), recent = new ArrayList<>();
        String problem;
        Shelf(String kind, String icon, String title) { this.kind = kind; this.icon = icon; this.title = title; }
    }

    private final Map<String, Shelf> shelves = new LinkedHashMap<>();
    private final PlaybackQueue queue = new PlaybackQueue(this);
    private final RoomPanel panel = new RoomPanel(this);
    private final SoundPanel sound = new SoundPanel(this);
    private final PlaylistEditor editor = new PlaylistEditor(this);
    private final Explore explore = new Explore(this);
    private final TrackPreview preview;
    private String previewUri = "", previewStatus = "";
    private boolean djPreview;
    private String outputNote = "";
    private ScheduledFuture<?> queueTimer;
    private boolean pagedDetails;
    boolean pagedDetails() { return pagedDetails; }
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
    private List<Map<String, Object>> favoritePodcasts = Collections.emptyList();
    private boolean favoritesRead, loadingFavorites, playedRead, shownBefore, browsing;
    /** Everywhere is picked. It lasts until a room is picked, or the cards have been away for half an hour. */
    private boolean everywhere;
    private long hiddenAt;
    /** Every player Music Assistant names, by id, as it last described them. */
    private final Map<String, Map<?, ?>> players = new LinkedHashMap<>();
    private boolean playersRead, following;
    private ScheduledFuture<?> returnTimer;
    private String idlePlayer = "";
    /** The picked speaker. Kept in a file, so a restart of the kiosk doesn't forget it. */
    private String picked = "";
    /** The first of the rooms on the buttons, when there are more than fit. */
    private int firstRoom;
    private Map<String, Object> shownRoom;
    private long roomAt, joinedAt;
    private double began;
    private List<Object> playingItem;
    private int seekKey;
    private int previewLevel = 100;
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
    private final LibraryPage browse = new LibraryPage(this);

    private String uri = "", state = "", why;
    private Tap last;
    private ScheduledFuture<?> clear;

    public MusicBrowser() { preview = new TrackPreview(this); }

    MusicBrowser(TrackPreview.Output output) { preview = new TrackPreview(this, output); }
    MusicBrowser(TrackPreview.Output output, DjPreview dj) { preview = new TrackPreview(this, output, dj); }

    @Override public void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        this.settings = settings;
        djPreview = Boolean.TRUE.equals(settings.get("djPreview"));
        preview.initialize(host);
        worker = Executors.newSingleThreadScheduledExecutor();
        shelves.put("playlists", new Shelf("playlists", "mdi:playlist-music", "All playlists"));
        shelves.put("radios", new Shelf("radios", "mdi:radio-tower", "Stations"));
        shelves.put("genres", new Shelf("genres", "mdi:music-circle-outline", "More genres"));
        shelves.put("artists", new Shelf("artists", "mdi:account-music", "All artists"));
        shelves.put("albums", new Shelf("albums", "mdi:album", "All albums"));
        shelves.put("podcasts", new Shelf("podcasts", "mdi:podcast", "All podcasts"));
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
        later(() -> {
            cancelReturn();
            this.settings = settings;
            changeOutput(Boolean.TRUE.equals(settings.get("djPreview")));
            firstRoom = 0;
            followDropdown();
            if (playersRead) offerSpeakers();
            publishRoom();
        });
    }

    @Override public void stop() {
        if (worker != null) worker.shutdownNow();
        preview.close();
    }

    @Override public void onEvent(String event, Map<String, Object> payload) {
        if (event.equals("ks.ma.subscription.players")) { later(() -> player(payload)); return; }
        if (event.startsWith("ks.ha.entity.")) { later(() -> { if (event.equals("ks.ha.entity." + dropdown)) dropdown(payload); }); return; }
        if (event.equals("settings.choices")) { later(() -> loadPlayers(text(payload.get("run")))); return; }
        if (!event.equals("ks.dashboard.cards")) return;
        boolean shown = number(payload.get("shown")) > 0;
        later(() -> {
            Object cards = payload.get("cards"), browser = cards instanceof Map ? ((Map<?, ?>) cards).get("browser") : null;
            boolean open = browser instanceof Map && number(((Map<?, ?>) browser).get("shown")) > 0;
            Object music = cards instanceof Map ? ((Map<?, ?>) cards).get("music") : null;
            if (!shown || !(music instanceof Map) || number(((Map<?, ?>) music).get("shown")) == 0) {
                queue.hide("music");
                sound.close();
                panel.close();
            }
            if (!shown || !open) {
                preview.close();
                queue.hide("browser");
                if (browsing || detail != null) open("favorites");   // The next visit starts on Favorites.
            }
            browsing = open;
            if (shown) measure();
            long now = System.currentTimeMillis();
            if (shown && !shownBefore) {
                if (hiddenAt > 0 && now - hiddenAt > AWAY_MS && everywhere) { everywhere = false; publishRoom(); }
                if (now - loadedAt > STALE_MS) load(); else loadFavorites();
            }
            if (!shown && shownBefore) hiddenAt = now;
            shownBefore = shown;
            scheduleReturn();
        });
    }

    @Override public void execute(String command, Map<String, Object> arguments) {
        List<String> args = new ArrayList<>();
        if (arguments.get("args") instanceof List) for (Object a : (List<?>) arguments.get("args")) args.add(String.valueOf(a));
        String first = args.isEmpty() ? "" : args.get(0);
        later(() -> {
            cancelReturn();
            switch (command) {
                case "refresh": load(); break;
                case "more": show = Math.min(show + PAGE, MOST); publish(); break;
                case "tab":
                    if (args.size() == 1) open(first);
                    else if (detail == null && explore.active() && tab.equals(first) && (args.size() == 3 || args.size() == 4))
                        explore.change(args.get(1), args.get(2), args.size() == 4 ? args.get(3) : "");
                    else if (detail == null && (args.size() == 2 || args.size() == 3))
                        browse.change(first, args.get(1), args.size() == 3 ? args.get(2) : "");
                    break;
                case "details": details(args); break;
                case "choose": choose(args); break;
                case "queue":
                    if (first.equals("open")) { preview.close(); editor.close(); sound.close(); panel.close(); }
                    queue.command(args);
                    if (queue.isOpen() && queueTimer == null) pollQueue();
                    break;
                case "jump": letter = first.equals("all") ? "" : first; show = PAGE; publish(); break;
                case "search":
                    if (!first.trim().isEmpty()) {
                        closeDetails();
                        explore.close();
                        tab = "search";
                        browse.open(tab, first.trim());
                    }
                    break;
                case "play":
                    if (args.size() == 3 || args.size() == 4 && args.get(3).equals(destination()))
                        tap(new Tap(args, current(), everywhere ? together() : Collections.emptyList(), false));
                    break;
                case "room":
                    if (first.equals("sound") && args.size() >= 2) {
                        if (args.size() == 2 && args.get(1).equals("open") && panel.ready() && !sound.isOpen()) sound.open();
                        else if (sound.isOpen()) sound.command(args);
                    }
                    else if (first.equals("manage") && args.size() > 1 && !sound.isOpen()) {
                        if (args.get(1).equals("open") && args.size() == 2) { preview.close(); queue.hide("music"); }
                        panel.command(args);
                    }
                    else if (first.equals("more")) { firstRoom += 3; publishRoom(); }
                    else if (first.equals("everywhere")) everywhere();
                    else if (!first.isEmpty()) room(first);
                    break;
                case "everywhere": everywhere(); break;
                case "join": case "move":
                    if (!first.isEmpty() && (args.size() == 1 || args.size() == 2 && current().equals(args.get(1))))
                        bring(first, command.equals("move"));
                    break;
                case "leave":
                    if (args.isEmpty() || args.size() == 2 && current().equals(first) && queueId().equals(args.get(1))) part();
                    break;
                case "volume": volume(!first.equals("down")); break;
                case "mute": mute(); break;
                case "playPause":
                    if (args.isEmpty()) transport(command, queueId());
                    else if (args.size() == 3 && first.equals("seek")) seek(args.get(1), args.get(2));
                    break;
                case "previous": case "next": transport(command, queueId()); break;
                case "off": off(); break;
                default:
            }
            scheduleReturn();
        });
    }

    private void open(String next) {
        if (LibraryPage.TABS.stream().noneMatch(t -> next.equals(t.get("key")))) return;
        closeDetails();
        explore.close();
        browse.close();
        tab = next;
        letter = "";
        show = PAGE;
        if (next.equals("tracks") || next.equals("audiobooks")) browse.open(next, "");
        else if (next.equals("discover") || next.equals("browse")) explore.open(next);
        else publish();
    }

    // ---- Browser options and individual tracks ----

    private static final int DETAIL_PAGE = 12;
    private final Map<String, Map<?, ?>> visibleTiles = new HashMap<>();
    private Detail detail;
    private int revision;

    /** Commands name a row on this page. A late tap can't act on a new page or a different room. */
    private final class Detail {
        final String room = current(), target = queueId();
        final boolean every = everywhere;
        final Map<String, Object> main;
        final List<Map<String, Object>> rows = new ArrayList<>();
        final String[] parts;
        final Detail parent;
        String key, endpoint, note;
        String libraryId = "", favoriteNote;
        Boolean favorite;
        int offset, listRequest;
        boolean more, adding, albums;

        Detail(Map<?, ?> selection, String[] parts, Detail parent) {
            this.parent = parent;
            this.parts = parts;
            main = choice(selection, "main");
            String type = parts[1];
            if (type.equals("podcast")) endpoint = "music/podcasts/podcast_episodes";
            else if (Arrays.asList("album", "playlist", "artist").contains(type))
                endpoint = "music/" + type + "s/" + type + "_tracks";
        }

        /** Search results can have a provider ID even when the item already has a heart in the library. */
        void readFavorite() {
            if (!Arrays.asList("album", "artist", "playlist", "track", "radio", "audiobook", "podcast").contains(parts[1])) return;
            Map<String, Object> args = new HashMap<>();
            args.put("media_type", parts[1]);
            args.put("provider_instance_id_or_domain", parts[0]);
            args.put("item_id", parts[2]);
            ask("music/get_library_item", args, (ok, result, reason) -> later(() -> {
                if (!ok || result != null && !(result instanceof Map)) return;
                Map<?, ?> saved = result instanceof Map ? (Map<?, ?>) result : Collections.emptyMap();
                libraryId = text(saved.get("item_id"));
                favorite = Boolean.TRUE.equals(saved.get("favorite"));
                if (favorite && libraryId.isEmpty()) favorite = null;
                if (detail == this) publish();
            }));
        }

        void toggleFavorite() {
            if (favorite == null) return;
            boolean remove = favorite;
            Map<String, Object> args = new HashMap<>();
            if (remove) {
                args.put("media_type", parts[1]);
                args.put("library_item_id", libraryId);
            } else args.put("item", main.get("uri"));
            favorite = null;
            favoriteNote = "Saving…";
            key = String.valueOf(++revision);
            publish();
            String command = remove ? "music/favorites/remove_item" : "music/favorites/add_item";
            changeRooms(command, args, () -> detail == this, (ok, result, reason) -> later(() -> {
                favoriteNote = ok ? null : plain(reason).isEmpty() ? "Couldn’t update favorites." : clip(plain(reason));
                if (detail == this) publish();
                readFavorite();
                // Even if the provider refused the change, Music Assistant may already have saved it.
                if (parts[1].equals("track") || parts[1].equals("audiobook")) browse.refreshFavorites();
                else if (loadingFavorites) refreshFavoritesAgain = true;
                else loadFavorites();
            }));
        }

        void artistList(boolean showAlbums) {
            if (!parts[1].equals("artist") || albums == showAlbums) return;
            albums = showAlbums;
            endpoint = albums ? "music/artists/artist_albums" : "music/artists/artist_tracks";
            rows.clear(); // The 2.10 page cache belongs to the previous list.
            page(0);
        }

        void openAlbum(String index) {
            if (!albums) return;
            int i;
            try { i = Integer.parseInt(index); } catch (NumberFormatException invalid) { return; }
            int start = pagedDetails ? 0 : offset;
            if (i < start || i >= start + DETAIL_PAGE || i >= rows.size()) return;
            Map<String, Object> album = rows.get(i);
            String[] uri = text(album.get("uri")).split("://|/", 3);
            if (uri.length != 3 || !uri[1].equals("album") || uri[2].isEmpty()) return;
            detail = new Detail(album, uri, this);
            detail.page(0);
        }

        void page(int start) {
            preview.stop();
            if (key == null) readFavorite();
            key = String.valueOf(++revision);
            offset = start;
            if (endpoint == null || !pagedDetails && !rows.isEmpty()) { publish(); return; }
            int request = ++listRequest;
            note = "Loading…";
            rows.clear();
            more = false;
            publish();
            Map<String, Object> a = new HashMap<>();
            a.put("provider_instance_id_or_domain", parts[0]);
            a.put("item_id", parts[2]);
            // 2.10 returns the entire collection. 2.11 can return one page plus a lookahead.
            if (pagedDetails) { a.put("offset", start); a.put("limit", DETAIL_PAGE + 1); }
            ask(endpoint, a, (ok, data, reason) -> later(() -> {
                if (detail != this || listRequest != request) return;
                if (!ok || !(data instanceof List)) {
                    note = "too_large".equals(reason) ? "This list is too large for the kiosk." : "Couldn’t load the list. " + plain(reason);
                } else {
                    for (Object o : (List<?>) data) {
                        if (!(o instanceof Map)) continue;
                        Map<?, ?> raw = (Map<?, ?>) o;
                        Map<String, Object> t = albums ? tile(raw, "albums", "mdi:album") : tile(raw, "tracks", "mdi:music-note");
                        if (text(t.get("uri")).isEmpty()) continue;
                        String title = text(raw.get("name")).trim();
                        t.put("name", title.length() > 140 ? title.substring(0, 139) + "…" : title);
                        int seconds = (int) number(raw.get("duration"));
                        String sub = text(t.get("sub"));
                        if (albums && number(raw.get("year")) > 0)
                            sub += (sub.isEmpty() ? "" : " · ") + (int) number(raw.get("year"));
                        if (seconds > 0) sub += (sub.isEmpty() ? "" : " · ") + String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
                        t.put("sub", sub);
                        rows.add(choice(t, String.valueOf(rows.size())));
                    }
                    note = rows.isEmpty() ? "Nothing here yet." : null;
                }
                publish();
            }));
        }

        Map<String, Object> data() {
            Map<String, Object> data = new HashMap<>();
            int start = pagedDetails ? 0 : offset;
            more = rows.size() > start + DETAIL_PAGE;
            data.put("main", main);
            data.put("favorite", favorite);
            data.put("favoriteNote", favoriteNote);
            if (parts[1].equals("artist")) {
                data.put("artist", true);
                data.put("albums", albums);
            }
            data.put("key", key);
            data.put("target", target.isEmpty() ? "No speaker" : queueName());
            data.put("note", note);
            data.put("items", first(rows.subList(start, rows.size()), DETAIL_PAGE));
            data.put("older", offset > 0);
            data.put("newer", more);
            data.put("offset", offset);
            return data;
        }
    }

    private static Map<String, Object> choice(Map<?, ?> tile, String index) {
        Map<String, Object> row = new HashMap<>();
        row.put("index", index);
        for (String field : Arrays.asList("name", "sub", "uri")) row.put(field, tile.get(field));
        row.put("track", text(tile.get("uri")).contains("://track/"));
        row.put("playlist", text(tile.get("uri")).contains("://playlist/"));
        return row;
    }

    private void closeDetails() {
        editor.close();
        preview.stop();
        detail = null;
    }

    private void details(List<String> args) {
        if (!args.isEmpty() && args.get(0).equals("edit")) {
            if (detail != null && editor.isOpen()) {
                if (detail.room.equals(current()) && detail.target.equals(queueId()) && detail.every == everywhere) editor.command(args);
                else { closeDetails(); publish(); }
            }
            return;
        }
        if (editor.isOpen()) return;
        if (queue.isOpen() || args.isEmpty() || args.size() != (args.get(0).equals("openAlbum") ? 3 : 2)) return;
        String action = args.get(0), value = args.get(1);
        if (action.equals("open")) {
            Map<?, ?> tile = visibleTiles.get(value);
            String[] parts = value.split("://|/", 3);
            if (tile == null || parts.length != 3 || parts[2].isEmpty()) return;
            detail = new Detail(tile, parts, null);
            detail.page(0);
        } else if (detail != null && detail.key.equals(value)) {
            if (!detail.room.equals(current()) || !detail.target.equals(queueId()) || detail.every != everywhere) {
                closeDetails(); publish(); return;
            }
            if (action.equals("back")) {
                Detail parent = detail.parent;
                closeDetails();
                detail = parent;
                if (parent != null) parent.key = String.valueOf(++revision);
                publish();
            }
            else if (action.equals("favorite")) detail.toggleFavorite();
            else if (action.equals("albums") || action.equals("tracks")) detail.artistList(action.equals("albums"));
            else if (action.equals("openAlbum")) detail.openAlbum(args.get(2));
            else if (action.equals("older") && detail.offset > 0) detail.page(detail.offset - DETAIL_PAGE);
            else if (action.equals("newer") && detail.more) detail.page(detail.offset + DETAIL_PAGE);
        }
    }

    private void changeOutput(boolean headphones) {
        if (headphones == djPreview) return;
        preview.close();
        djPreview = headphones;
        outputNote = "";
        // A button drawn for headphones must never become a command to use the kiosk speaker.
        if (detail != null) { detail.key = String.valueOf(++revision); publish(); }
        publishUi();
    }

    private void choose(List<String> args) {
        Detail d = detail;
        if (args.size() != 4 || d == null || queue.isOpen() || editor.isOpen() || !d.key.equals(args.get(1))) return;
        if (!d.room.equals(current()) || !d.target.equals(queueId()) || d.every != everywhere) { closeDetails(); publish(); return; }
        String action = args.get(0), index = args.get(2);
        if (action.equals("output")) {
            if (!index.equals("kiosk") && !index.equals("dj")) return;
            boolean headphones = index.equals("dj");
            if (headphones == djPreview) {
                if (!outputNote.isEmpty()) { outputNote = ""; publishUi(); }
                return;
            }
            preview.close();
            try {
                host.updateSettings(Collections.singletonMap("djPreview", headphones));
                changeOutput(headphones);
            } catch (RuntimeException refused) {
                d.key = String.valueOf(++revision);
                publish();
                outputNote = "Couldn’t save the output. Choose again or use the plugin settings.";
                publishUi();
            }
            return;
        }
        if (action.equals("level")) {
            int level = percent(index);
            if (level >= 0) {
                previewLevel = level;
                preview.level(level);
                publishUi();
            }
            return;
        }
        Map<String, Object> row = d.main;
        if (!index.equals("main")) {
            int i;
            try { i = Integer.parseInt(index); } catch (NumberFormatException invalid) { return; }
            int start = pagedDetails ? 0 : d.offset;
            if (i < start || i >= start + DETAIL_PAGE || i >= d.rows.size()) return;
            row = d.rows.get(i);
        }
        String media = text(row.get("uri")), name = text(row.get("name"));
        if (action.equals("playlist")) {
            if (!Boolean.TRUE.equals(row.get("track")) && !Boolean.TRUE.equals(row.get("playlist"))) return;
            preview.stop();
            editor.open(media, name);
        } else if (action.equals("stop")) {
            if (media.equals(previewUri)) preview.stop();
        } else if (action.equals("preview")) {
            if (!Boolean.TRUE.equals(row.get("track")) || !outputNote.isEmpty()) return;
            String mode = args.get(3);
            if ((mode.equals("dj") || mode.equals("kiosk")) && mode.equals("dj") != djPreview) return;
            if (media.equals(previewUri) && !previewStatus.equals("failed") && !previewStatus.equals("headset")) preview.stop();
            else preview.play(media, base, djPreview);
        } else if (action.equals("play")) {
            tap(new Tap(Arrays.asList(media, name, args.get(3)), current(), everywhere ? together() : Collections.emptyList(), true));
        } else if ((action.equals("next") || action.equals("add")) && !d.adding) {
            preview.stop();
            if (d.target.isEmpty()) { ui(media, "failed", "No speaker available.", 8); return; }
            d.adding = true;
            ui(media, "adding", null, 30);
            Map<String, Object> params = new HashMap<>();
            params.put("queue_id", d.target);
            params.put("media", media);
            params.put("option", action);
            askQueue(d.target, "player_queues/play_media", params, (ok, result, reason) -> later(() -> {
                d.adding = false;
                if (ok) queue.refresh();
                if (detail != d || !uri.equals(media) || !state.equals("adding")) return;
                ui(media, ok ? (action.equals("add") ? "added" : "next") : "failed", ok ? null : plain(reason), 6);
            }));
        }
    }

    void previewState(String track, String status) {
        if (worker == null || worker.isShutdown()) return;
        previewUri = track;
        previewStatus = status;
        publishUi();
    }

    // ---- Playing ----

    /** A tile that was tapped, with where it should play. `together` is every speaker for Everywhere, and else empty. */
    private final class Tap {
        final String pick, title, home, room, target;
        final boolean direct;
        final List<String> together;
        final long at = System.currentTimeMillis();
        /** What the queue held when this was tapped. Every play makes new queue items, so the same one means old music. */
        String before = "";
        Tap(List<String> args, String room, List<String> together, boolean direct) {
            this.direct = direct;
            pick = args.get(0); title = args.get(1); home = args.get(2);
            this.room = room;
            this.together = together;
            target = together.isEmpty() ? queueId() : room;
        }
    }

    /** One tap plays, whatever is on. The last tap wins: answers for an earlier one are ignored. */
    private void tap(Tap tap) {
        preview.stop();
        if (state.equals("starting") && tap.pick.equals(uri) && last != null && tap.room.equals(last.room) && tap.target.equals(last.target) && tap.together.equals(last.together)) return;   // A double tap.
        last = tap;
        if (!available(tap.room)) { ui(tap.pick, "failed", tap.room.isEmpty() ? "No speaker found." : "The speaker isn’t available.", 10); return; }
        if (tap.target.isEmpty()) { failed(tap, "The group leader isn’t available."); return; }
        ui(tap.pick, "starting", null, (int) (PATIENCE_MS / 1000) + 30);
        // The queue heard by a follower belongs to the leader. Compare and start on that same queue.
        ask("player_queues/get", Collections.singletonMap("queue_id", tap.target), (found, queue, why) -> later(() -> {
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
        if (tap.together.isEmpty()) { start(tap, media); return; }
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

    private void start(Tap tap, String media) {
        if (tap != last) return;
        String type = media.replaceFirst("^.*?://", "").replaceFirst("/.*$", "");
        // An artist, a genre and a song carry on with music like it: Music Assistant makes an endless playlist from one.
        boolean radio = type.equals("artist") || type.equals("genre") || type.equals("track") && !tap.direct;
        Map<String, Object> args = new HashMap<>();
        args.put("queue_id", tap.target);
        args.put("media", radio ? "radio_playlist://playlist/" + media : media);
        args.put("option", "replace");
        PluginHost.CommandCallback done = (ok, result, reason) -> later(() -> {
            // A slow provider can take longer than the 25 seconds a call may, and still play.
            if (ok || "timeout".equals(reason)) check(tap, 15, SILENT);
            else failed(tap, plain(reason));
        });
        if (tap.together.isEmpty()) changeRooms("player_queues/play_media", args,
                () -> tap == last && tap.room.equals(current()) && tap.target.equals(queueId()) && !everywhere, done);
        else ask("player_queues/play_media", args, done);
    }

    /**
     * Music Assistant accepts a request before the speaker plays, so ask the queue whether it does. While a start is
     * under way it can still say "playing" for the music before it, so that flag has to be off. Only
     * quiet counts against it.
     */
    private void check(Tap tap, int tries, String problem) {
        if (tap != last) return;
        ask("player_queues/get", Collections.singletonMap("queue_id", tap.target), (ok, data, reason) -> later(() -> {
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
        queue.refresh();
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
    void loadPlayers(String run) {
        Map<String, Object> args = new HashMap<>();
        args.put("return_unavailable", true);
        args.put("return_disabled", false);
        ask("players/all", args, (ok, data, reason) -> later(() -> {
            if (ok && data instanceof List) {
                players.clear();
                for (Object p : (List<?>) data) if (p instanceof Map) players.put(text(((Map<?, ?>) p).get("player_id")), (Map<?, ?>) p);
                String home = text(settings.get("defaultRoom"));
                if (!playersRead && dropdown.isEmpty() && rooms().contains(home)) picked = home;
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
        scheduleReturn();
        // The first time, show the room where music is playing. After that it stays until someone picks another.
        if (picked.isEmpty()) {
            List<String> rooms = rooms();
            for (String id : rooms) if (picked.isEmpty() && "playing".equals(players.get(id) == null ? null : leader(id).get("playback_state"))) picked = id;
            if (picked.isEmpty() && !rooms.isEmpty()) picked = rooms.get(0);
        }
        joinLate();
        publishRoom();
        offerSpeakers();
    }

    private void offerSpeakers() {
        List<String> ids = usable(), names = new ArrayList<>(), defaults = rooms(), labels = new ArrayList<>();
        for (String id : ids) names.add(clip(text(speaker(id).get("name"))));
        for (String id : defaults) labels.add(clip(name(id)));
        String next = ids + "" + names + defaults + labels;
        if (choices.equals(next)) return;
        choices = next;
        offerChoices("localPlayer", ids, names);
        offerChoices("defaultRoom", defaults, labels);
        offerChoices("rooms.speaker", ids, names);
    }

    private void offerChoices(String key, List<String> ids, List<String> names) {
        int most = Math.min(200, ids.size());
        try {
            host.setSettingChoices(key, ids.subList(0, most).toArray(new String[0]), names.subList(0, most).toArray(new String[0]));
        } catch (RuntimeException old) {
            host.log("Speaker choices: " + old);
        }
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
        for (String id : players.keySet()) if (available(id)) ids.add(id);
        Collections.sort(ids, (a, b) -> text(players.get(a).get("name")).compareToIgnoreCase(text(players.get(b).get("name"))));
        return ids;
    }

    boolean available(String id) {
        Map<?, ?> p = players.get(id);
        return p != null && !Boolean.FALSE.equals(p.get("available")) && !Boolean.FALSE.equals(p.get("enabled"))
                && Arrays.asList("player", "multi_channel", "stereo_pair", "group").contains(text(p.get("type")))
                && !Boolean.TRUE.equals(p.get("hide_in_ui")) && !Boolean.TRUE.equals(p.get("private"))
                && !Boolean.TRUE.equals(p.get("needs_setup"));
    }

    /** The rooms chosen in the settings, in that order, or else every speaker. */
    private Map<String, String> chosen() {
        Map<String, String> chosen = new LinkedHashMap<>();
        if (settings.get("rooms") instanceof List) for (Object row : (List<?>) settings.get("rooms")) {
            if (row instanceof Map && !text(((Map<?, ?>) row).get("speaker")).isEmpty()) chosen.put(text(((Map<?, ?>) row).get("speaker")), text(((Map<?, ?>) row).get("name")).trim());
        }
        return chosen;
    }

    List<String> rooms() {
        Map<String, String> chosen = chosen();
        if (chosen.isEmpty()) return usable();
        List<String> ids = new ArrayList<>();
        for (String id : chosen.keySet()) if (available(id)) ids.add(id);
        String local = localPlayer();
        if (!local.isEmpty() && !ids.contains(local)) ids.add(local);
        return ids;
    }

    String localPlayer() {
        String local = text(settings.get("localPlayer"));
        return available(local) ? local : "";
    }

    String name(String id) {
        String own = chosen().get(id);
        if (own != null && !own.isEmpty()) return own;
        return players.get(id) == null ? "" : text(players.get(id).get("name"));
    }

    /** The picked room. With Everywhere it's the speaker the others follow. */
    String current() {
        if (everywhere) { List<String> all = together(); if (!all.isEmpty()) return all.get(0); }
        List<String> rooms = rooms();
        // A speaker that is away stays picked, so a choice never lands in another room by surprise.
        if (rooms.contains(picked) || !playersRead || !picked.isEmpty() &&
                (chosen().isEmpty() || chosen().containsKey(picked) || picked.equals(settings.get("localPlayer")))) return picked;
        return rooms.isEmpty() ? "" : rooms.get(0);
    }

    Map<?, ?> speaker(String id) { return players.getOrDefault(id, Collections.emptyMap()); }

    /** Never fall back to a follower's own queue while its leader is missing. */
    Map<?, ?> leader(String id) {
        Map<?, ?> p = speaker(id);
        String parent = text(p.get("synced_to"));
        if (parent.isEmpty()) parent = text(p.get("active_group"));
        return parent.isEmpty() ? p : speaker(parent);
    }

    boolean grouped(String id) {
        if (id.isEmpty()) return false;
        Map<?, ?> p = speaker(id);
        if (!text(p.get("synced_to")).isEmpty() || !text(p.get("active_group")).isEmpty() || "group".equals(p.get("type"))) return true;
        if (p.get("group_members") instanceof List)
            for (Object member : (List<?>) p.get("group_members")) if (!id.equals(member)) return true;
        for (Map<?, ?> other : players.values()) if (id.equals(other.get("synced_to"))) return true;
        return false;
    }

    boolean temporaryMember(String id) {
        Map<?, ?> p = speaker(id), lead = leader(id);
        return !text(p.get("synced_to")).isEmpty() && !lead.isEmpty() && lead != p
            && text(p.get("active_group")).isEmpty() && text(lead.get("active_group")).isEmpty()
            && !"group".equals(p.get("type")) && !"group".equals(lead.get("type"));
    }

    private static boolean lists(Map<?, ?> player, String key, String id) { return player.get(key) instanceof List && ((List<?>) player.get(key)).contains(id); }

    /**
     * Music Assistant leaves out speakers that already play together, and for up to a minute after a group stops some
     * that could. So a pair that could once still counts.
     */
    boolean joins(String a, String b) {
        Map<?, ?> one = players.get(a), two = players.get(b);
        if (one == null || two == null || leader(a).isEmpty() || leader(b).isEmpty()) return false;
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

    /** Picking a room follows its existing queue and group. */
    void room(String id) {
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
        cancelReturn();
        picked = id;
        try { Files.write(memory(), id.getBytes(StandardCharsets.UTF_8)); } catch (IOException | RuntimeException e) { host.log("The room wasn't kept: " + e); }
        publishRoom();
    }

    private void cancelReturn() {
        if (returnTimer != null) returnTimer.cancel(false);
        returnTimer = null;
        idlePlayer = "";
    }

    /** Never change the destination under an open editor or write a shared room selection on a timer. */
    private boolean canReturn(String home) {
        return playersRead && !everywhere && dropdown.isEmpty() && detail == null && !panel.isOpen()
                && !queue.isOpen() && !"starting".equals(state) && !"adding".equals(state)
                && rooms().contains(home) && !home.equals(current()) && !queueId().isEmpty()
                && "idle".equals(leader(current()).get("playback_state"));
    }

    private void scheduleReturn() {
        int seconds = (int) number(settings.get("returnAfter"));
        String home = text(settings.get("defaultRoom"));
        if (seconds <= 0 || home.isEmpty() || !canReturn(home)) { cancelReturn(); return; }
        if (returnTimer != null && idlePlayer.equals(queueId())) return;
        cancelReturn();
        idlePlayer = queueId();
        returnTimer = worker.schedule(guarded(() -> {
            boolean eligible = canReturn(home) && idlePlayer.equals(queueId());
            returnTimer = null;
            if (eligible) pick(home);
        }), seconds, TimeUnit.SECONDS);
    }

    /** A queue edit follows the same speaker as the transport buttons. It never regroups rooms. */
    String queueId() {
        String room = current();
        String id = text(leader(room).get("player_id"));
        return available(room) && available(id) ? id : "";
    }

    String queueName() {
        String id = queueId();
        return name(id) + (grouped(id) ? " · Group" : "");
    }

    private String destination() { return everywhere ? "everywhere" : queueId(); }

    boolean allRooms() { return everywhere; }

    private void pollQueue() {
        queueTimer = worker.schedule(guarded(() -> {
            queueTimer = null;
            if (queue.isOpen()) { queue.refresh(); pollQueue(); }
        }), 5, TimeUnit.SECONDS);
    }

    void askQueue(String id, String command, Map<String, Object> args, PluginHost.CommandCallback done) {
        changeRooms(command, args, () -> !id.isEmpty() && id.equals(queueId()), done);
    }

    /** Recheck the destination each time a busy kiosk is ready for another command. */
    void changeRooms(String command, Map<String, Object> args, java.util.function.BooleanSupplier valid, PluginHost.CommandCallback done) {
        if (!valid.getAsBoolean()) { done.onResult(false, null, "Room changed."); return; }
        try { host.maCall(command, args, done); }
        catch (IllegalStateException busy) {
            if (!worker.isShutdown()) worker.schedule(guarded(() -> changeRooms(command, args, valid, done)), 400, TimeUnit.MILLISECONDS);
        }
    }

    /** What a press on the player works on. */
    private List<String> targets() {
        List<String> all = everywhere ? together() : Collections.emptyList();
        return !all.isEmpty() ? all : available(current()) ? Collections.singletonList(current()) : Collections.emptyList();
    }

    void transport(String command, String id) {
        if (id.isEmpty()) return;
        String action = command.equals("playPause") ? "play_pause" : command;
        askQueue(id, "players/cmd/" + action, Collections.singletonMap("player_id", id),
                (ok, data, reason) -> { if (!ok) host.log("Music Assistant, " + action + ": " + reason); });
    }

    boolean muted(List<String> all) {
        for (String id : all) if (!Boolean.TRUE.equals(players.get(id).get("volume_muted"))) return false;
        return !all.isEmpty();
    }

    private void mute() { mute(targets()); }

    void mute(List<String> all) {
        boolean mute = !muted(all);
        for (String id : all) tell("volume_mute", id, "muted", mute);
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
    private void volume(boolean up) { volume(up, targets()); }

    Integer level(String id) {
        Object value = volumes.containsKey(id) ? volumes.get(id) : speaker(id).get("volume_level");
        return available(id) && value instanceof Number ? ((Number) value).intValue() : null;
    }

    void volume(boolean up, List<String> targets) {
        for (String speaker : targets) {
            Object level = players.get(speaker).get("volume_level");
            if (!(level instanceof Number)) continue;
            int now = volumes.containsKey(speaker) ? volumes.get(speaker) : ((Number) level).intValue();
            int step = up ? (now < 10 ? 1 : now < 20 ? 2 : 5) : (now <= 10 ? 1 : now <= 20 ? 2 : 5);
            volumes.put(speaker, Math.max(0, Math.min(100, up ? now + step : now - step)));
            if (Boolean.TRUE.equals(players.get(speaker).get("volume_muted"))) unmute.add(speaker);
        }
        scheduleLevels();
    }

    static int percent(String value) {
        if (!value.matches("[0-9]{1,3}")) return -1;
        int n = Integer.parseInt(value);
        return n <= 100 ? n : -1;
    }

    void setLevel(String id, int value) {
        if (value < 0 || value > 100 || level(id) == null) return;
        volumes.put(id, value);
        unmute.remove(id);
        scheduleLevels();
    }

    private void scheduleLevels() {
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
        sound.roomChanged();
        if (roomLater != null && !roomLater.isDone()) return;
        long wait = roomAt + 250 - System.currentTimeMillis();
        if (wait > 0) { roomLater = worker.schedule(guarded(this::publishRoomNow), wait, TimeUnit.MILLISECONDS); return; }
        publishRoomNow();
    }

    private void publishRoomNow() {
        String id = current();
        queue.roomChanged();
        panel.refresh();
        if (detail != null && (!detail.room.equals(id) || !detail.target.equals(queueId()) || detail.every != everywhere)) {
            closeDetails();
            publish();
        }
        scheduleReturn();
        List<String> all = together();
        boolean every = everywhere && !all.isEmpty();
        Map<?, ?> player = players.get(id) == null ? Collections.emptyMap() : players.get(id), lead = leader(id);
        Map<?, ?> media = lead.get("current_media") instanceof Map ? (Map<?, ?>) lead.get("current_media") : Collections.emptyMap();
        String playback = text(lead.get("playback_state"));
        boolean on = available(id) && (playback.equals("playing") || playback.equals("paused")) && !text(media.get("title")).isEmpty();
        Map<String, Object> room = new HashMap<>();
        room.put("everywhere", every);
        room.put("selected", id);
        room.put("name", every ? "Everywhere" : name(id));
        room.put("target", destination());
        room.put("group", !every && grouped(id));
        room.put("note", !playersRead ? "Loading…" : id.isEmpty() ? "No speakers found in Music Assistant" : !available(id) ? "This speaker isn’t available" : "Tap a cover to start");
        room.put("playing", on && playback.equals("playing"));
        room.put("title", on ? text(media.get("title")) : null);
        room.put("artist", text(media.get("artist")));
        String art = text(media.get("image_url"));
        room.put("art", !on || art.isEmpty() ? null : art.startsWith("/") ? base + art : art);
        room.put("level", level(id));
        room.put("muted", muted(targets()));
        progress(room, lead, media, on && playback.equals("playing"));
        room.put("rooms", buttons(id, every, !all.isEmpty()));
        if (on) offerNote = null;   // It worked.
        room.put("offer", every || on ? null : offer(id));
        String follows = text(player.get("synced_to"));
        room.put("follows", every || !available(id) || !temporaryMember(id) ? null : brief(name(follows)));
        if (room.equals(shownRoom)) return;
        roomAt = System.currentTimeMillis();
        show("room", room);
        shownRoom = room;
    }

    /** While it plays, the card counts on from when the song began, so nothing is published each second. */
    private void progress(Map<String, Object> room, Map<?, ?> lead, Map<?, ?> media, boolean playing) {
        List<Object> currentItem = seekItem(lead, media);
        if (!currentItem.equals(playingItem)) { playingItem = currentItem; seekKey++; }
        room.put("seekKey", String.valueOf(seekKey));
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

    private List<Object> seekItem(Map<?, ?> lead, Map<?, ?> media) {
        return Arrays.asList(lead.get("player_id"), media.get("queue_item_id"), media.get("uri"),
                media.get("title"), media.get("artist"), media.get("duration"));
    }

    private void seek(String key, String seconds) {
        String target = queueId();
        if (target.isEmpty() || !seconds.matches("[0-9]{1,9}")) return;
        int position = Integer.parseInt(seconds);
        Map<String, Object> args = new HashMap<>();
        args.put("player_id", target);
        args.put("position", position);
        changeRooms("players/cmd/seek", args, () -> {
            Map<?, ?> lead = leader(current());
            if (!target.equals(queueId()) || !key.equals(String.valueOf(seekKey)) ||
                    !(lead.get("current_media") instanceof Map)) return false;
            Map<?, ?> media = (Map<?, ?>) lead.get("current_media");
            return Arrays.asList("playing", "paused").contains(lead.get("playback_state")) &&
                    seekItem(lead, media).equals(playingItem) && position < number(media.get("duration"));
        }, (ok, result, reason) -> { if (!ok) host.log("Seek: " + plain(reason)); });
    }

    /** Music in another room that the picked one could join or take over, while it plays nothing itself. */
    private Map<String, Object> offer(String id) {
        if (!available(id) || grouped(id)) return null;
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
        Map<String, Object> source = offer(id);
        if (everywhere || source == null || !from.equals(source.get("key"))
                || "playing".equals(leader(id).get("playback_state")) || "paused".equals(leader(id).get("playback_state"))) return;
        note(move ? "Moving…" : "Joining…", 15);
        java.util.function.BooleanSupplier valid = () -> {
            if (everywhere || !id.equals(current()) || !"idle".equals(leader(id).get("playback_state"))) return false;
            Map<String, Object> now = offer(id);
            return now != null && from.equals(now.get("key"));
        };
        PluginHost.CommandCallback done = (ok, data, reason) -> later(() -> { if (!ok) note(plain(reason).isEmpty() ? SILENT : plain(reason), 10); });
        if (!move) {
            Map<String, Object> args = new HashMap<>();
            args.put("target_player", from);
            args.put("player_ids_to_add", Collections.singletonList(id));
            changeRooms("players/cmd/set_members", args, valid, done);
            return;
        }
        Map<String, Object> args = new HashMap<>();
        args.put("source_queue_id", from);
        args.put("target_queue_id", id);
        args.put("auto_play", true);
        changeRooms("player_queues/transfer", args, valid, done);
    }

    /** Leave: the picked room stops playing the group's music. The room it followed plays on. */
    private void part() {
        String id = current();
        String target = queueId();
        if (everywhere || !temporaryMember(id) || target.isEmpty()) return;
        changeRooms("players/cmd/ungroup", Collections.singletonMap("player_id", id),
                () -> !everywhere && id.equals(current()) && target.equals(queueId()) && temporaryMember(id),
                (ok, data, reason) -> later(() -> {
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
        scheduleReturn();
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
            String version = text(((Map<?, ?>) data).get("server_version"));
            pagedDetails = !version.isEmpty() && !version.startsWith("2.10.");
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
        if (shelf.kind.equals("genres") || shelf.kind.equals("radios") || shelf.kind.equals("podcasts")) rest.run();
        else list(shelf, "last_played_desc", 8, new ArrayList<>(), rows -> { shelf.recent = rows; rest.run(); });
    }

    void playlistsChanged() {
        if (detail != null && "playlist".equals(detail.parts[1])) {
            detail.rows.clear();
            detail.page(0);
        }
        Shelf lists = shelves.get("playlists");
        list(lists, "sort_name", Integer.MAX_VALUE, new ArrayList<>(), rows -> {
            lists.all = rows;
            publish();
            publishFavorites();
        });
    }

    private boolean refreshFavoritesAgain;

    /** What has a heart in Music Assistant. Songs and books have their own filters. */
    private void loadFavorites() {
        if (loadingFavorites || base.isEmpty()) return;
        loadingFavorites = true;
        loadFavorites(new String[] {"playlists", "artists", "albums", "radios", "podcasts"}, 0, new ArrayList<>());
    }

    private void loadFavorites(String[] kinds, int at, List<Map<String, Object>> into) {
        if (at == kinds.length) {
            loadingFavorites = false;
            if (refreshFavoritesAgain) { refreshFavoritesAgain = false; loadFavorites(); return; }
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
            if (!ok || !(data instanceof List)) {
                host.log("Favorites failed for " + shelf.kind + ": " + reason);
                // A server that can't list podcasts can still supply the music favorites.
                if (!shelf.kind.equals("podcasts")) { loadingFavorites = false; return; }
                into.addAll(favoritePodcasts);
            } else {
                int before = into.size();
                for (Object row : (List<?>) data) if (row instanceof Map) into.add(tile((Map<?, ?>) row, shelf.kind, shelf.icon));
                if (shelf.kind.equals("podcasts")) favoritePodcasts = new ArrayList<>(into.subList(before, into.size()));
            }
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
        return !favorites.isEmpty() ? null : !favoritesRead ? (error != null ? error : "Loading…") : "No favorites yet. Tap a heart in Music Assistant.";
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
            if (!ok || !(data instanceof List)) {
                if (!shelf.kind.equals("podcasts")) { failed(reason); return; }
                host.log("Podcasts failed: " + reason);
                shelf.problem = "Couldn’t load podcasts.";
                done.got(shelf.all);
                return;
            }
            shelf.problem = null;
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

    static Map<String, Object> tile(Map<?, ?> row, String kind, String icon) {
        Map<String, Object> tile = new HashMap<>();
        String sub = "";
        if (kind.equals("playlists")) sub = text(row.get("owner"));
        else if (kind.equals("podcasts")) {
            sub = text(row.get("publisher")).trim();
            if (sub.isEmpty()) sub = "Podcast";
        } else if (kind.equals("artists")) sub = "Artist radio";
        else if (kind.equals("genres")) sub = "Genre radio";
        else if (kind.equals("audiobooks")) {
            List<String> authors = new ArrayList<>();
            if (row.get("authors") instanceof List) for (Object a : (List<?>) row.get("authors")) {
                String name = a instanceof Map ? text(((Map<?, ?>) a).get("name")) : text(a);
                if (!name.isEmpty()) authors.add(name);
            }
            sub = authors.isEmpty() ? "Audiobook" : String.join(", ", authors);
        } else if (row.get("artists") instanceof List) {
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

    // ---- What the card reads ----

    static Map<String, Object> section(String title, String style, List<Map<String, Object>> tiles) {
        Map<String, Object> section = new HashMap<>();
        section.put("title", title);
        section.put("style", style);
        section.put("items", tiles);
        return section;
    }

    void publish() {
        List<Object> sections = new ArrayList<>();
        boolean more = false;
        String note = null;
        if (detail != null) {
            // Only the open page takes space in Kiosk Satellite's shared card data.
        } else if (explore.active()) {
            sections = new ArrayList<>(explore.sections);
            note = explore.note;
        } else if (browse.active()) {
            sections = new ArrayList<>(browse.sections);
            note = browse.note;
        } else if (tab.equals("favorites")) {
            if (!favorites.isEmpty()) {
                List<Map<String, Object>> shown = fitting(first(favorites, show));
                sections.add(section("Favorites", "cover", shown));
                more = shown.size() == show && favorites.size() > show && show < MOST;
            }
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
            if (shelf.problem != null) note = shelf.problem;
            more = !full && rest.size() > show && show < MOST;
        }
        List<Object> steps = new ArrayList<>();
        for (int i = 0; i < 125; i++) steps.add(i);
        Map<String, Object> lib = new HashMap<>();
        visibleTiles.clear();
        for (Object group : sections) {
            for (Object row : (List<?>) ((Map<?, ?>) group).get("items")) {
                Map<?, ?> tile = (Map<?, ?>) row;
                if (!text(tile.get("uri")).isEmpty()) visibleTiles.put(text(tile.get("uri")), tile);
            }
        }
        if (detail != null) lib.put("detail", detail.data());
        else if (explore.active()) lib.put("explore", explore.controls());
        else if (browse.active()) lib.put("browse", browse.controls());
        lib.put("steps", steps);
        lib.put("width", width);
        lib.put("height", height);
        lib.put("base", base);
        lib.put("tab", tab);
        lib.put("tabs", LibraryPage.TABS);
        lib.put("query", browse.query);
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
        ui.put("preview", previewUri);
        ui.put("previewStatus", previewStatus);
        ui.put("previewLevel", previewLevel);
        ui.put("dj", djPreview);
        ui.put("outputNote", outputNote);
        show("ui", ui);
    }

    /** Kiosk Satellite takes ten changes a second. Past nine they wait, and only the newest of each is sent. */
    void show(String key, Map<String, Object> data) {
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
    static final class TileBudget {
        private int bytes;
        List<Map<String, Object>> fitting(List<Map<String, Object>> tiles) {
            List<Map<String, Object>> fit = new ArrayList<>();
            for (Map<String, Object> tile : tiles) {
                Map<String, Object> one = new HashMap<>(tile);
                one.remove("sort");
                bytes += 3;
                for (Map.Entry<String, Object> e : one.entrySet()) bytes += e.getKey().length() + 6 + text(e.getValue()).getBytes(StandardCharsets.UTF_8).length;
                if (bytes > ROOM) break;
                fit.add(one);
            }
            return fit;
        }
    }

    private static List<Map<String, Object>> fitting(List<Map<String, Object>> tiles) {
        return new TileBudget().fitting(tiles);
    }

    private static List<Map<String, Object>> first(List<Map<String, Object>> list, int most) {
        return new ArrayList<>(list.subList(0, Math.min(most, list.size())));
    }

    /** Music Assistant's reason without the number in front of it. */
    static String plain(String reason) { return text(reason).replaceFirst("^\\d+: ", ""); }

    /** A name for a button. */
    private static String brief(String s) { return s.length() > 20 ? s.substring(0, 19) + "…" : s; }

    static String clip(String s) { return s.length() > 60 ? s.substring(0, 59) + "…" : s; }

    /** Kiosk Satellite takes 20 requests a second and 8 at a time. One too many is asked again a moment later. */
    void ask(String command, Map<String, Object> args, PluginHost.CommandCallback done) {
        try { host.maCall(command, args, done); }
        catch (IllegalStateException busy) { if (!worker.isShutdown()) worker.schedule(guarded(() -> ask(command, args, done)), 400, TimeUnit.MILLISECONDS); }
    }

    void delay(Runnable work, int seconds) {
        if (!worker.isShutdown()) worker.schedule(guarded(work), seconds, TimeUnit.SECONDS);
    }

    void later(Runnable work) {
        try { worker.execute(guarded(work)); } catch (RejectedExecutionException stopped) { /* The plugin is off. */ }
    }

    private Runnable guarded(Runnable work) {
        return () -> {
            try { work.run(); } catch (RuntimeException e) { if (!worker.isShutdown()) host.log("Music browser: " + e); }
        };
    }

    static String text(Object o) { return o == null ? "" : String.valueOf(o); }
    static double number(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : 0; }
}
