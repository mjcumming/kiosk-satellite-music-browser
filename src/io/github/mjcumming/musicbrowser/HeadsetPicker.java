package io.github.mjcumming.musicbrowser;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

/** The visible overlay owns the Bluetooth selection and both disconnect monitors. */
final class HeadsetPicker implements DjPreview.Picker {
    private final PluginHost host;
    private final AtomicReference<Session> active = new AtomicReference<>();
    private final AtomicInteger serial = new AtomicInteger();

    HeadsetPicker(PluginHost host) { this.host = host; }

    @Override public void open(DjPreview.Listener listener) {
        close();
        if (Build.VERSION.SDK_INT < 28) { listener.lost(); return; }
        Session session = new Session(listener);
        active.set(session);
        try {
            host.showOverlay(session.key, OverlaySpec.at(OverlaySpec.TOP).inset(6), session);
        } catch (RuntimeException unavailable) { session.lost(); }
    }

    @Override public void close() {
        Session old = active.getAndSet(null);
        if (old != null) old.dismiss();
    }

    Handler monitor() {
        Session session = active.get();
        if (session == null || session.monitor == null) throw new IllegalStateException("No headset monitor");
        return session.monitor;
    }

    /** Resolve the original endpoint again before asking Android to use it. */
    AudioDeviceInfo device(int id) {
        Session session = active.get();
        AudioDeviceInfo choice = session == null ? null : session.selected;
        if (choice == null || choice.getId() != id) return null;
        try {
            AudioDeviceInfo current = session.resolve(choice);
            return active.get() == session ? current : null;
        } catch (RuntimeException unavailable) { return null; }
    }

    private static boolean eligible(AudioDeviceInfo info) {
        return info.isSink() && (info.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || info.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET);
    }

    private final class Session implements OverlayFactory {
        // A delayed hide or destroy of the old overlay must never affect a new selection.
        final String key = "dj" + serial.incrementAndGet();
        final Handler main = new Handler(Looper.getMainLooper());
        final DjPreview.Listener listener;
        volatile AudioDeviceInfo selected;
        private HandlerThread thread;
        private volatile Handler monitor;
        private Context context;
        private AudioManager audio;
        private boolean listening, registered;

        Session(DjPreview.Listener listener) { this.listener = listener; }

        private final BroadcastReceiver noisy = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent event) {
                if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(event.getAction())) lost();
            }
        };

        private final AudioDeviceCallback devices = new AudioDeviceCallback() {
            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                for (AudioDeviceInfo info : removed) {
                    if (selected == null ? eligible(info) : info.getId() == selected.getId()) {
                        lost();
                        return;
                    }
                }
            }
        };

        @Override public View create(Context ui, KsTheme theme) {
            LinearLayout panel = new LinearLayout(ui);
            if (active.get() != this) return panel;
            if (context != null) { lost(); return panel; }
            try {
                context = ui.getApplicationContext();
                audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
                // Audio warnings must not wait behind a busy dashboard or a Music Assistant request.
                thread = new HandlerThread("DJ Preview");
                thread.start();
                monitor = new Handler(thread.getLooper());
                IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(noisy, filter, null, monitor, Context.RECEIVER_NOT_EXPORTED);
                else context.registerReceiver(noisy, filter, null, monitor);
                listening = true;
                audio.registerAudioDeviceCallback(devices, monitor);
                registered = true;
                panel.setOrientation(LinearLayout.VERTICAL);
                panel.setGravity(Gravity.CENTER_HORIZONTAL);
                render(panel, theme);
            } catch (RuntimeException unavailable) { lost(); }
            return panel;
        }

        private AudioDeviceInfo resolve(AudioDeviceInfo original) {
            for (AudioDeviceInfo info : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                if (eligible(info) && info.getId() == original.getId() && info.getType() == original.getType()
                        && Objects.equals(info.getAddress(), original.getAddress())
                        && Objects.equals(info.getProductName(), original.getProductName())) return info;
            }
            return null;
        }

        private void select(LinearLayout panel, KsTheme theme, AudioDeviceInfo info) {
            if (active.get() != this || selected != null) return;
            try {
                selected = resolve(info);
                if (selected == null) { lost(); return; }
                render(panel, theme);
                if (active.get() == this) listener.selected(selected.getId());
            } catch (RuntimeException unavailable) { lost(); }
        }

        private void render(LinearLayout panel, KsTheme theme) {
            panel.removeAllViews();
            panel.setBackground(theme.card());
            if (selected != null) {
                panel.setPadding(0, 0, 0, 0);
                TextView close = button(panel, theme, "DJ · " + selected.getProductName() + "   ×", false);
                close.setContentDescription("End DJ Preview on " + selected.getProductName());
                close.setOnClickListener(v -> lost());
                return;
            }
            int pad = theme.px(14);
            panel.setPadding(pad, pad, pad, 0);
            TextView title = new TextView(panel.getContext());
            theme.styleText(title, 16, 600, "onSurface");
            title.setText("DJ Preview · Choose your headphones");
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, 0, 0, theme.px(8));
            panel.addView(title);
            for (AudioDeviceInfo info : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                if (!eligible(info)) continue;
                String name = MusicBrowser.text(info.getProductName()).trim();
                if (name.isEmpty()) continue;
                button(panel, theme, name, true).setOnClickListener(v -> select(panel, theme, info));
            }
            if (panel.getChildCount() == 1) { lost(); return; }
            button(panel, theme, "Cancel", false).setOnClickListener(v -> lost());
        }

        private TextView button(LinearLayout panel, KsTheme theme, String text, boolean filled) {
            TextView button = new TextView(panel.getContext());
            theme.stylePill(button, filled);
            button.setText(text);
            button.setMaxWidth(theme.px(320));
            button.setFocusable(true);
            panel.addView(button);
            return button;
        }

        @Override public void onThemeChanged(View view, KsTheme theme) {
            if (active.get() != this) return;
            try { render((LinearLayout) view, theme); }
            catch (RuntimeException unavailable) { lost(); }
        }

        @Override public void onDestroy(View view) { lost(); }

        void lost() {
            if (!active.compareAndSet(this, null)) return;
            // Stop the sample before posting any overlay work, even on the early noisy warning.
            try { listener.lost(); } finally { dismiss(); }
        }

        void dismiss() {
            main.post(() -> {
                // KS can destroy a view from inside an overlay callback. Hide only after returning.
                if (registered) try { audio.unregisterAudioDeviceCallback(devices); } catch (RuntimeException ignored) {}
                if (listening) try { context.unregisterReceiver(noisy); } catch (RuntimeException ignored) {}
                if (thread != null) thread.quitSafely();
                try { host.hideOverlay(key); } catch (RuntimeException ignored) {}
            });
        }
    }
}
