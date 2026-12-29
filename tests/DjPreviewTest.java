package io.github.mjcumming.musicbrowser;

/** Exercise the actual DJ output with deterministic picker, audio route and player callbacks. */
public final class DjPreviewTest {
    private static final int HEADSET = 17, OTHER_HEADSET = 23, SPEAKER = 2, UNKNOWN = 0;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("ok    " + what);
    }

    private static final class Rig implements DjPreview.Picker {
        final DjPreview dj = new DjPreview(this, id -> player = new Sample(id));
        DjPreview.Listener listener;
        Sample player;
        int ready, lost, playing, ended, failed, route = HEADSET;
        boolean watching;

        @Override public void open(DjPreview.Listener next) {
            watching = true;
            listener = next;
        }

        @Override public void close() { watching = false; }

        void connect() { dj.connect(() -> ready++, () -> lost++); }

        void select() {
            connect();
            listener.selected(HEADSET);
        }

        Sample prepare() {
            dj.start("https://example.invalid/sample", () -> playing++, () -> ended++, () -> failed++);
            return player;
        }

        Sample play() {
            select();
            Sample s = prepare();
            s.prepared.run();
            return s;
        }

        final class Sample implements DjPreview.Player {
            final int requested;
            Runnable prepared, changed, ended, failed, pending;
            boolean accept = true, queryError, started, released, waiting, delayed, stoppedMonitor;
            float volume;
            int checks, unmuted;

            Sample(int id) { requested = id; }

            @Override public void prepare(String url, Runnable prepared, Runnable changed, Runnable ended, Runnable failed) {
                this.prepared = prepared;
                this.changed = changed;
                this.ended = ended;
                this.failed = failed;
            }

            @Override public boolean startMuted() {
                if (started || released) throw new AssertionError("A stale callback started an old sample");
                started = true;
                return accept;
            }

            @Override public boolean routed() {
                if (released) throw new AssertionError("Queried a released player");
                if (queryError) throw new IllegalStateException("Route query unavailable");
                checks++;
                return started && accept && route == requested;
            }

            @Override public boolean awaitingRoute() { return waiting; }

            @Override public void dispatch(Runnable work) {
                if (stoppedMonitor) throw new IllegalStateException("Monitor unavailable");
                if (delayed) pending = work;
                else work.run();
            }

            @Override public void level(float amount) {
                if (released) throw new AssertionError("Changed a released player");
                if (amount > 0) {
                    if (!started || !accept || checks == 0 || !watching || route != HEADSET || requested != HEADSET)
                        throw new AssertionError("Unmuted an unverified output");
                    unmuted++;
                }
                volume = amount;
            }

            @Override public void release() {
                if (released) throw new AssertionError("Released the same player twice");
                released = true;
                volume = 0;
            }

            void lateCallbacks() {
                prepared.run();
                changed.run();
                ended.run();
                failed.run();
            }
        }
    }

    public static void run() {
        noHeadset();
        selection();
        mutedWindow();
        badStart(SPEAKER, true, "the kiosk speaker");
        badStart(OTHER_HEADSET, true, "another Bluetooth headset");
        badStart(UNKNOWN, true, "an unknown route");
        badStart(HEADSET, false, "a refused device preference");
        disconnect();
        changedRoute();
        superseded();
    }

    private static void noHeadset() {
        Rig r = new Rig();
        r.connect();
        r.listener.lost();
        check(!r.watching && r.ready == 0 && r.lost == 1 && r.player == null,
                "DJ refuses to fetch or play without an available headset");
        r.select();
        r.dj.stop();
        DjPreview.Listener stale = r.listener;
        stale.lost();
        r.connect();
        stale.selected(HEADSET);
        check(r.ready == 1 && r.player == null && r.watching,
                "a headset disconnect between requests invalidates the previous selection");
        r.dj.close();
        DjPreview unsupported = new DjPreview(new DjPreview.Picker() {
            public void open(DjPreview.Listener listener) { throw new UnsupportedOperationException(); }
            public void close() {}
        }, id -> { throw new AssertionError("Player created without a picker"); });
        unsupported.connect(() -> r.ready++, () -> r.lost++);
        check(r.ready == 1 && r.lost == 2, "a refused overlay never permits automatic playback");
    }

    private static void mutedWindow() {
        Rig r = new Rig();
        r.select();
        Rig.Sample s = r.prepare();
        r.route = UNKNOWN;
        s.waiting = true;
        s.prepared.run();
        r.dj.level(.45f);
        s.changed.run();
        check(s.started && !s.released && s.unmuted == 0 && r.playing == 0 && r.lost == 0,
                "an unresolved startup route stays muted even when the preview slider changes");
        r.route = HEADSET;
        s.changed.run();
        check(s.unmuted == 1 && s.volume == .45f && r.playing == 1,
                "a route confirmation unmutes the pending sample at the latest level");
        r.route = UNKNOWN;
        s.changed.run();
        check(s.released && r.lost == 1, "the startup grace period never applies after unmuting");

        r = new Rig();
        r.select();
        s = r.prepare();
        r.route = UNKNOWN;
        s.waiting = true;
        s.prepared.run();
        check(!s.released && s.unmuted == 0, "DJ can wait silently for the initial route");
        s.waiting = false;
        s.changed.run();
        r.route = HEADSET;
        s.changed.run();
        check(s.released && s.unmuted == 0 && r.playing == 0 && r.lost == 1 && !r.watching,
                "an initial route timeout cancels playback even if the headset appears later");
    }

    private static void selection() {
        Rig r = new Rig();
        r.connect();
        DjPreview.Listener stale = r.listener;
        check(r.watching && r.ready == 0 && r.player == null, "DJ waits for explicit headset selection");
        r.dj.close();
        r.connect();
        stale.selected(HEADSET);
        stale.lost();
        check(r.ready == 0 && r.lost == 0 && r.watching, "a dismissed picker cannot authorize or close a new session");
        r.listener.selected(HEADSET);
        r.dj.level(.35f);
        Rig.Sample s = r.prepare();
        s.changed.run();
        check(r.ready == 1 && s.requested == HEADSET && !s.started && s.unmuted == 0,
                "a routing event during preparation cannot start or unmute the sample");
        s.prepared.run();
        check(r.playing == 1 && s.checks > 0 && s.volume == .35f,
                "DJ verifies the muted player's actual output before applying preview volume");
        r.dj.stop();
        check(s.released && r.watching, "Stop releases the sample and retains the monitored choice");
        r.connect();
        check(r.ready == 2, "another track can use the continuously monitored headset");
        r.dj.close();
    }

    private static void badStart(int route, boolean accept, String problem) {
        Rig r = new Rig();
        r.select();
        Rig.Sample s = r.prepare();
        r.route = route;
        s.accept = accept;
        s.prepared.run();
        check(s.unmuted == 0 && s.released && r.playing == 0 && r.lost == 1 && !r.watching,
                "DJ stays silent and drops the selection on " + problem);
    }

    private static void disconnect() {
        Rig r = new Rig();
        r.select();
        Rig.Sample early = r.prepare();
        r.listener.lost();
        early.lateCallbacks();
        check(early.released && !early.started && r.playing == 0 && r.lost == 1,
                "a headset removed before preparation completes cannot start later");

        r = new Rig();
        Rig.Sample s = r.play();
        DjPreview.Listener old = r.listener;
        old.lost(); // A noisy-output warning arrives while the headset is still routed.
        check(s.released && s.volume == 0 && r.lost == 1 && !r.watching,
                "a disconnect warning immediately releases DJ playback before the speaker switch");
        r.route = SPEAKER;
        r.dj.level(.8f);
        s.lateCallbacks();
        r.route = HEADSET;
        old.selected(HEADSET);
        old.lost();
        check(r.ready == 1 && r.playing == 1 && r.lost == 1 && r.ended == 0 && r.failed == 0 && r.player == s,
                "reconnection and late playback callbacks cannot resume the sample");
        r.connect();
        check(r.ready == 1 && r.watching, "the same reconnected device requires a fresh selection");
        r.listener.selected(HEADSET);
        Rig.Sample next = r.prepare();
        next.prepared.run();
        old.lost();
        check(r.ready == 2 && r.playing == 2 && !next.released, "a late disconnect belongs only to its original session");
        r.dj.close();
        next.lateCallbacks();
        check(!r.watching && next.released && r.playing == 2, "closing the browser drops the headset and the active player");
    }

    private static void changedRoute() {
        for (int route : new int[] { SPEAKER, OTHER_HEADSET, UNKNOWN }) {
            Rig r = new Rig();
            Rig.Sample s = r.play();
            r.route = route;
            s.changed.run();
            check(s.released && s.volume == 0 && r.lost == 1 && !r.watching,
                    "DJ stops on a route change to " + (route == SPEAKER ? "the speaker" :
                        route == OTHER_HEADSET ? "a different headset" : "an unknown output"));
        }
        Rig r = new Rig();
        r.dj.level(0);
        Rig.Sample s = r.play();
        r.route = SPEAKER; // The slider event arrives before Android's route callback.
        r.dj.level(1);
        check(s.unmuted == 0 && s.released && r.lost == 1, "raising the preview level cannot unmute a fallback speaker");

        r = new Rig();
        s = r.play();
        s.queryError = true;
        s.changed.run();
        check(s.released && r.lost == 1 && !r.watching, "a failed route check stops the sample");

        r = new Rig();
        s = r.play();
        s.delayed = true;
        r.dj.level(.75f);
        s.delayed = false;
        r.listener.lost();
        r.route = SPEAKER;
        s.pending.run();
        check(s.released && r.lost == 1 && s.volume == 0, "a delayed volume change cannot revive a disconnected sample");
        r = new Rig();
        s = r.play();
        s.stoppedMonitor = true;
        r.dj.level(.4f);
        check(s.released && r.lost == 1 && s.volume == 0, "loss of the monitor silences and releases the sample");
        r = new Rig();
        s = r.play();
        s.delayed = true;
        r.dj.level(.9f);
        r.dj.stop();
        check(s.released && s.volume == 0, "urgent stop does not queue behind a delayed volume callback");
        s.pending.run();
        check(s.unmuted == 1, "a delayed callback after urgent stop cannot apply volume");
    }

    private static void superseded() {
        Rig r = new Rig();
        r.select();
        Rig.Sample first = r.prepare();
        r.dj.stop();
        r.connect();
        Rig.Sample second = r.prepare();
        second.prepared.run();
        first.lateCallbacks();
        check(first.released && !first.started && !second.released && r.playing == 1 && r.ended == 0 && r.failed == 0,
                "a rapid track change ignores the previous player's prepare, route, completion and error callbacks");
        r.dj.close();
    }
}
