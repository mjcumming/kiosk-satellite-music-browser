package io.github.mjcumming.musicbrowser;

import android.media.AudioDeviceInfo;
import android.media.AudioRouting;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.List;

/** One DJ sample. Player operations and disconnect warnings share a dedicated audio thread. */
final class HeadsetPlayer implements DjPreview.Player {
    private final Handler monitor;
    private final HeadsetPicker picker;
    private final int deviceId;
    private MediaPlayer player;
    private boolean released, waiting, monitorFailed;
    private long deadline;
    private Runnable watch;
    private AudioRouting.OnRoutingChangedListener listener;

    HeadsetPlayer(HeadsetPicker picker, int deviceId) {
        this.picker = picker;
        this.deviceId = deviceId;
        monitor = picker.monitor();
    }

    @Override public void dispatch(Runnable work) {
        if (Looper.myLooper() == monitor.getLooper()) work.run();
        else if (!monitor.post(work)) throw new IllegalStateException("Headset monitor stopped");
    }

    @Override public void urgent(Runnable work) {
        if (Looper.myLooper() == monitor.getLooper() || !monitor.postAtFrontOfQueue(work)) work.run();
    }

    @Override public void prepare(String url, Runnable prepared, Runnable changed, Runnable ended, Runnable failed) {
        dispatch(() -> {
            if (released) return;
            try {
                player = new MediaPlayer();
                player.setOnCompletionListener(p -> ended.run());
                player.setOnErrorListener((p, what, extra) -> { failed.run(); return true; });
                player.setOnPreparedListener(p -> prepared.run());
                listener = routing -> changed.run();
                player.addOnRoutingChangedListener(listener, monitor);
                // Also check when a device driver misses or delays a routing notification.
                watch = new Runnable() {
                    @Override public void run() {
                        if (released) return;
                        changed.run();
                        if (!released && !monitor.postDelayed(this, waiting ? 30 : 100)) {
                            // A dead monitor must never leave a player running.
                            monitorFailed = true;
                            changed.run();
                        }
                    }
                };
                player.setDataSource(url);
                player.prepareAsync();
            } catch (IOException | RuntimeException unavailable) { failed.run(); }
        });
    }

    @Override public boolean startMuted() {
        AudioDeviceInfo target = picker.device(deviceId);
        if (target == null || released) return false;
        player.setVolume(0f, 0f);
        if (!player.setPreferredDevice(target)) return false;
        player.start();
        // Android can return null until the first frames are routed. Never wait on a known wrong output.
        deadline = SystemClock.elapsedRealtime() + 500;
        return monitor.postDelayed(watch, 30);
    }

    @Override public boolean routed() {
        waiting = false;
        if (monitorFailed) return false;
        AudioDeviceInfo target = picker.device(deviceId);
        if (target == null || released) return false;
        AudioDeviceInfo actual;
        if (Build.VERSION.SDK_INT >= 36) {
            // The build uses SDK 35. API 36 adds this public list so we can refuse mirrored playback.
            try {
                List<?> outputs = (List<?>) MediaPlayer.class.getMethod("getRoutedDevices").invoke(player);
                if (outputs.size() > 1) return false;
                actual = outputs.isEmpty() ? null : (AudioDeviceInfo) outputs.get(0);
            } catch (ReflectiveOperationException unavailable) { return false; }
        } else actual = player.getRoutedDevice();
        if (actual == null) {
            waiting = SystemClock.elapsedRealtime() < deadline;
            return false;
        }
        return actual.isSink() && actual.getId() == deviceId && actual.getType() == target.getType();
    }

    @Override public boolean awaitingRoute() { return waiting; }

    @Override public void level(float fraction) {
        if (player != null) player.setVolume(fraction, fraction);
    }

    @Override public void release() {
        released = true;
        if (watch != null) monitor.removeCallbacks(watch);
        if (player == null) return;
        try {
            if (listener != null) player.removeOnRoutingChangedListener(listener);
        } finally {
            player.release();
            player = null;
        }
    }
}
