package io.github.mjcumming.musicbrowser;

/** Records what the kiosk would play without opening an audio device or fetching the sample. */
public final class PreviewHarness implements TrackPreview.Output {
    public final MusicBrowser browser = new MusicBrowser(this, new DjPreview(new DjPreview.Picker() {
        @Override public void open(DjPreview.Listener listener) { picker = listener; }
        @Override public void close() { picker = null; }
    }, Headphones::new));
    private volatile DjPreview.Listener picker;
    public volatile int headphoneStarts;
    public volatile float headphoneLevel;
    public volatile boolean released;
    public boolean selecting() { return picker != null; }
    public void select() { picker.selected(7); }
    public void disconnect() { picker.lost(); }

    private final class Headphones implements DjPreview.Player {
        final int device;
        Headphones(int device) { this.device = device; }
        @Override public void prepare(String url, Runnable prepared, Runnable changed, Runnable ended, Runnable failed) {
            prepared.run();
        }
        @Override public boolean startMuted() {
            released = false;
            headphoneLevel = 0;
            headphoneStarts++;
            return device == 7;
        }
        @Override public boolean routed() { return !released && picker != null && device == 7; }
        @Override public void level(float value) { headphoneLevel = value; }
        @Override public void release() { released = true; }
    }
    public volatile String url = "";
    public volatile int starts;
    public volatile float fraction = 1f;
    public volatile Runnable ended;

    @Override public void start(String url, Runnable playing, Runnable ended, Runnable failed) {
        this.ended = ended;
        this.url = url;
        starts++;
        playing.run();
    }

    @Override public void stop() { url = ""; }
    @Override public void level(float fraction) { this.fraction = fraction; }
}
