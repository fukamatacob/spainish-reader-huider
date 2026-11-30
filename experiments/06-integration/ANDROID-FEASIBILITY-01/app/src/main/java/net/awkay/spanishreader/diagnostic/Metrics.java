package net.awkay.spanishreader.diagnostic;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Debug;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Choreographer;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Device diagnostics. Missing values are emitted as -1, never fabricated. */
final class Metrics {
    private Metrics() {}

    static long peakRssKb() {
        return statusKb("VmHWM:");
    }

    static long currentRssKb() {
        return statusKb("VmRSS:");
    }

    private static long statusKb(String key) {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/status"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith(key)) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length >= 2) return Long.parseLong(parts[1]);
                }
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    static long totalPssKb(Context context) {
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            Debug.MemoryInfo[] info = manager.getProcessMemoryInfo(new int[]{android.os.Process.myPid()});
            if (info != null && info.length > 0) return info[0].getTotalPss();
        } catch (Exception ignored) {
        }
        return -1;
    }

    static int thermalStatus(Context context) {
        if (Build.VERSION.SDK_INT < 29) return -1;
        try {
            PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return power == null ? -1 : power.getCurrentThermalStatus();
        } catch (Exception ignored) {
            return -1;
        }
    }

    static String sampleJson(Context context, String tag) {
        Intent battery = context.registerReceiver(null,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int temperature = -1;
        int level = -1;
        int scale = -1;
        int status = -1;
        int plugged = -1;
        if (battery != null) {
            temperature = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            plugged = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
        }
        double batteryTempC = temperature < 0 ? -1.0 : temperature / 10.0;
        double batteryPercent = (level < 0 || scale <= 0) ? -1.0 : 100.0 * level / scale;
        return "{"
                + "\"tag\":" + Json.quote(tag)
                + ",\"elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                + ",\"pss_kb\":" + totalPssKb(context)
                + ",\"rss_kb\":" + currentRssKb()
                + ",\"peak_rss_kb\":" + peakRssKb()
                + ",\"thermal_status\":" + thermalStatus(context)
                + ",\"battery_temp_c\":" + fmt(batteryTempC)
                + ",\"battery_level_pct\":" + fmt(batteryPercent)
                + ",\"battery_status\":" + status
                + ",\"battery_plugged\":" + plugged
                + ",\"battery_metrics_available\":" + (battery != null)
                + "}";
    }

    static String fmt(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "-1";
        return String.format(Locale.ROOT, "%.3f", value);
    }

    static final class FrameMonitor implements Choreographer.FrameCallback {
        private final Choreographer choreographer;
        private final List<Long> intervalsNs = new ArrayList<>();
        private long lastFrameNs = 0L;
        private boolean running = false;

        FrameMonitor() {
            choreographer = Choreographer.getInstance();
        }

        void start() {
            running = true;
            lastFrameNs = 0L;
            choreographer.postFrameCallback(this);
        }

        void stop() {
            running = false;
            choreographer.removeFrameCallback(this);
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (lastFrameNs != 0L) {
                long interval = frameTimeNanos - lastFrameNs;
                if (interval > 0) intervalsNs.add(interval);
            }
            lastFrameNs = frameTimeNanos;
            choreographer.postFrameCallback(this);
        }

        String statsJson() {
            if (intervalsNs.isEmpty()) {
                return "{\"frames\":0,\"frame_metrics_available\":false}";
            }
            long[] values = new long[intervalsNs.size()];
            for (int i = 0; i < values.length; i++) values[i] = intervalsNs.get(i);
            java.util.Arrays.sort(values);
            double totalMs = 0;
            int jank16 = 0;
            int jank33 = 0;
            int jank50 = 0;
            for (long value : values) {
                double ms = value / 1_000_000.0;
                totalMs += ms;
                if (ms > 16.67) jank16++;
                if (ms > 33.33) jank33++;
                if (ms > 50.0) jank50++;
            }
            return "{"
                    + "\"frames\":" + values.length
                    + ",\"frame_metrics_available\":true"
                    + ",\"mean_frame_ms\":" + fmt(totalMs / values.length)
                    + ",\"p50_frame_ms\":" + fmt(values[values.length / 2] / 1_000_000.0)
                    + ",\"p95_frame_ms\":" + fmt(values[(int) Math.ceil(values.length * 0.95) - 1] / 1_000_000.0)
                    + ",\"p99_frame_ms\":" + fmt(values[(int) Math.ceil(values.length * 0.99) - 1] / 1_000_000.0)
                    + ",\"max_frame_ms\":" + fmt(values[values.length - 1] / 1_000_000.0)
                    + ",\"jank_over_16_67_ms\":" + jank16
                    + ",\"jank_over_33_33_ms\":" + jank33
                    + ",\"jank_over_50_ms\":" + jank50
                    + "}";
        }
    }
}
