package io.github.mjcumming.musicbrowser;

import static io.github.mjcumming.musicbrowser.MusicBrowser.text;

import android.media.MediaPlayer;
import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import me.jxl.kiosk.plugins.PluginHost;

/** A short sample on this kiosk. Only Music Assistant can supply its address. */
final class TrackPreview {
    interface Output {
        void start(String url, Runnable playing, Runnable ended, Runnable failed);
        void level(float fraction);
        void stop();
    }

    private final MusicBrowser owner;
    private final Output local;
    private DjPreview dj;
    private Output output;
    private int generation;
    private String uri = "";
    private boolean loading;

    TrackPreview(MusicBrowser owner) { this(owner, new LocalOutput(owner)); }
    TrackPreview(MusicBrowser owner, Output local) { this(owner, local, null); }
    TrackPreview(MusicBrowser owner, Output local, DjPreview dj) {
        this.owner = owner;
        this.output = this.local = local;
        this.dj = dj;
    }

    void initialize(PluginHost host) {
        if (dj != null) return;
        HeadsetPicker picker = new HeadsetPicker(host);
        dj = new DjPreview(picker, id -> new HeadsetPlayer(picker, id));
    }

    // The browser's worker handles callbacks. Plugin shutdown can stop the sample from another thread.
    synchronized void play(String track, String base, boolean headphones) {
        int mine = ++generation;
        if (!uri.isEmpty()) output.stop();
        output = headphones ? dj : local;
        uri = track;
        loading = true;
        owner.delay(() -> timeout(mine), 25);
        if (headphones) {
            owner.previewState(uri, "selecting");
            dj.connect(() -> owner.later(() -> request(mine, track, base)), () -> owner.later(() -> lost(mine)));
        } else request(mine, track, base);
    }

    private synchronized void lost(int mine) {
        if (mine != generation) return;
        ++generation;
        loading = false;
        owner.previewState(uri, "headset");
    }

    private synchronized void request(int mine, String track, String base) {
        if (mine != generation) return;
        owner.previewState(uri, "loading");
        String[] parts = track.split("://track/", 2);
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) { finish(mine, true); return; }
        if (!parts[0].equals("library")) sample(mine, base, parts[0], parts[1]);
        else owner.ask("music/tracks/get", trackArgs("library", parts[1]), (ok, data, reason) ->
                owner.later(() -> mapped(mine, base, ok ? data : null)));
    }

    private static Map<String, Object> trackArgs(String provider, String id) {
        Map<String, Object> args = new HashMap<>();
        args.put("provider_instance_id_or_domain", provider);
        args.put("item_id", id);
        return args;
    }

    // The server needs a provider's ID to stream the sample, even for a song in the library.
    private synchronized void mapped(int mine, String base, Object data) {
        if (mine != generation) return;
        Object mappings = data instanceof Map ? ((Map<?, ?>) data).get("provider_mappings") : null;
        if (mappings instanceof Iterable) for (Object row : (Iterable<?>) mappings) {
            if (!(row instanceof Map)) continue;
            Map<?, ?> mapping = (Map<?, ?>) row;
            if (Boolean.FALSE.equals(mapping.get("available"))) continue;
            String provider = text(mapping.get("provider_instance")), id = text(mapping.get("item_id"));
            if (provider.isEmpty()) provider = text(mapping.get("provider_domain"));
            if (provider.isEmpty() || provider.equals("library") || id.isEmpty()) continue;
            sample(mine, base, provider, id);
            return;
        }
        finish(mine, true);
    }

    private void sample(int mine, String base, String provider, String id) {
        owner.ask("music/tracks/preview", trackArgs(provider, id), (ok, data, reason) ->
                owner.later(() -> open(mine, base, ok && data instanceof String ? (String) data : "")));
    }

    private synchronized void open(int mine, String base, String url) {
        if (mine != generation) return;
        try {
            // Music Assistant returns a short-lived path on its own web server or a provider sample.
            boolean local = url.matches("/preview\\?token=[a-zA-Z0-9_-]+");
            URI address = URI.create(local ? base.replaceAll("/+$", "") + url : url);
            if (address.getHost() == null || address.getUserInfo() != null || address.getFragment() != null
                    || !("https".equalsIgnoreCase(address.getScheme()) || local && "http".equalsIgnoreCase(address.getScheme()))) {
                finish(mine, true);
                return;
            }
            output.start(address.toString(), () -> owner.later(() -> started(mine)),
                    () -> owner.later(() -> finish(mine, false)), () -> owner.later(() -> finish(mine, true)));
        } catch (RuntimeException invalid) {
            finish(mine, true);   // A URL or an exception message can contain a preview token.
        }
    }

    private synchronized void started(int mine) {
        if (mine != generation || !loading) return;
        loading = false;
        owner.delay(() -> finish(mine, false), 30);
        owner.previewState(uri, "playing");
    }

    private synchronized void timeout(int mine) { if (loading) finish(mine, true); }

    synchronized void stop() { if (!uri.isEmpty()) finish(generation, false); }

    synchronized void close() {
        stop();
        if (dj != null) dj.close();
    }

    synchronized void level(int percent) {
        local.level(percent / 100f);
        dj.level(percent / 100f);
    }

    private synchronized void finish(int mine, boolean failed) {
        if (mine != generation) return;
        ++generation;
        output.stop();
        if (!failed) uri = "";
        owner.previewState(uri, failed ? "failed" : "");
    }

    private static final class LocalOutput implements Output {
        private final MusicBrowser owner;
        private MediaPlayer player;
        private float fraction = 1f;
        private boolean prepared;

        LocalOutput(MusicBrowser owner) { this.owner = owner; }

        @Override public synchronized void start(String url, Runnable playing, Runnable ended, Runnable failed) {
            player = new MediaPlayer();
            player.setOnCompletionListener(p -> ended.run());
            player.setOnErrorListener((p, what, extra) -> { failed.run(); return true; });
            player.setOnPreparedListener(p -> owner.later(() -> {
                synchronized (LocalOutput.this) {
                    if (p != player) return;
                    try { prepared = true; p.setVolume(fraction, fraction); p.start(); playing.run(); }
                    catch (RuntimeException unavailable) { failed.run(); }
                }
            }));
            try {
                player.setDataSource(url);
                player.prepareAsync();
            } catch (IOException unavailable) {
                failed.run();
            }
        }

        @Override public synchronized void level(float fraction) {
            this.fraction = fraction;
            if (prepared && player != null) player.setVolume(fraction, fraction);
        }

        @Override public synchronized void stop() {
            prepared = false;
            if (player != null) player.release();
            player = null;
        }
    }
}
