package io.github.mjcumming.musicbrowser;

/** A confirmed headset can serve several samples. A sample can never change its output. */
final class DjPreview implements TrackPreview.Output {
    interface Picker {
        void open(Listener listener);
        void close();
    }

    interface Listener {
        void selected(int id);
        void lost();
    }

    interface Factory { Player create(int id); }

    interface Player {
        void prepare(String url, Runnable prepared, Runnable routeChanged, Runnable ended, Runnable failed);
        boolean startMuted();
        boolean routed();
        void level(float amount);
        void release();
        default void dispatch(Runnable work) { work.run(); }
        default void urgent(Runnable work) { work.run(); }
        default boolean awaitingRoute() { return false; }
    }

    private final Picker picker;
    private final Factory factory;
    private Listener session;
    private int device;
    private Runnable ready, lost, playing, ended, failed;
    private Player player;
    private boolean started, audible;
    private float fraction = 1f;

    DjPreview(Picker picker, Factory factory) {
        this.picker = picker;
        this.factory = factory;
    }

    synchronized void connect(Runnable ready, Runnable lost) {
        stop();
        this.lost = lost;
        if (device > 0) { ready.run(); return; }
        this.ready = ready;
        session = new Listener() {
            @Override public void selected(int id) {
                synchronized (DjPreview.this) {
                    if (session != this || DjPreview.this.ready == null) return;
                    if (id <= 0) { disconnect(); return; }
                    device = id;
                    Runnable task = DjPreview.this.ready;
                    DjPreview.this.ready = null;
                    task.run();
                }
            }
            @Override public void lost() {
                synchronized (DjPreview.this) {
                    if (session == this) disconnect();
                }
            }
        };
        try { picker.open(session); }
        catch (RuntimeException unavailable) { disconnect(); }
    }

    @Override public synchronized void start(String url, Runnable playing, Runnable ended, Runnable failed) {
        if (device <= 0 || session == null || lost == null) { failed.run(); return; }
        release();
        this.playing = playing;
        this.ended = ended;
        this.failed = failed;
        try {
            Player p = player = factory.create(device);
            p.prepare(url, () -> prepared(p), () -> check(p), () -> complete(p, false), () -> complete(p, true));
        } catch (RuntimeException unavailable) { disconnect(); }
    }

    private synchronized void prepared(Player p) {
        if (p != player || started) return;
        try {
            if (!p.startMuted()) { disconnect(); return; }
            if (p != player) return;
            started = true;
            check(p);
        } catch (RuntimeException error) { disconnect(); }
    }

    /** Runs directly on the route callback. Never wait for a network reply or card refresh to mute. */
    private synchronized void check(Player p) {
        if (p != player || !started) return;
        try {
            if (!p.routed()) {
                if (audible || !p.awaitingRoute()) disconnect();
                return;
            }
            if (!audible && p == player) {
                p.level(fraction);
                audible = true;
                playing.run();
            }
        } catch (RuntimeException error) { disconnect(); }
    }

    @Override public synchronized void level(float fraction) {
        this.fraction = fraction;
        Player p = player;
        if (p == null || !audible) return;
        try { p.dispatch(() -> updateLevel(p)); }
        catch (RuntimeException error) { disconnect(); }
    }

    private synchronized void updateLevel(Player p) {
        if (p != player || !audible) return;
        try {
            if (p.routed()) p.level(fraction);
            else disconnect();
        } catch (RuntimeException error) { disconnect(); }
    }

    private synchronized void complete(Player p, boolean error) {
        if (p != player) return;
        Runnable done = error ? failed : ended;
        release();
        done.run();
    }

    private void release() {
        Player p = player;
        player = null;
        started = audible = false;
        playing = ended = failed = null;
        if (p == null) return;
        p.urgent(() -> {
            try { p.level(0); } catch (RuntimeException ignored) { /* Already stopped. */ }
            try { p.release(); } catch (RuntimeException ignored) { /* Already released. */ }
        });
    }

    private void disconnect() {
        Runnable notify = lost;
        close();
        if (notify != null) notify.run();
    }

    @Override public synchronized void stop() {
        if (device == 0) close();
        else { release(); lost = null; }
    }

    synchronized void close() {
        boolean open = session != null;
        session = null;
        device = 0;
        ready = lost = null;
        release();
        if (open) try { picker.close(); } catch (RuntimeException ignored) { /* Host already closed. */ }
    }
}
