package net.awkay.spanishreader.diagnostic;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class DiagnosticApp extends Application {
    private static DiagnosticApp instance;

    private SharedPreferences prefs;
    private ModelAssets assets;
    private Pipeline pipeline;
    private String processSessionId;
    private long processStartElapsedNanos;
    private long processStartWallMillis;
    private int pid;
    private final Set<String> coldRunsThisProcess = new HashSet<>();
    private boolean anyColdRunThisProcess = false;

    public static DiagnosticApp get() {
        return instance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        processSessionId = "ps-" + UUID.randomUUID();
        processStartElapsedNanos = SystemClock.elapsedRealtimeNanos();
        processStartWallMillis = System.currentTimeMillis();
        pid = android.os.Process.myPid();
        prefs = getSharedPreferences("diagnostic_state", Context.MODE_PRIVATE);
        assets = new ModelAssets(this);
        pipeline = new Pipeline(this, assets);
        markInterruptedReading();
    }

    public SharedPreferences prefs() {
        return prefs;
    }

    public ModelAssets assets() {
        return assets;
    }

    public Pipeline pipeline() {
        return pipeline;
    }

    public String processSessionId() {
        return processSessionId;
    }

    public int pid() {
        return pid;
    }

    public long processStartElapsedNanos() {
        return processStartElapsedNanos;
    }

    public long processStartWallMillis() {
        return processStartWallMillis;
    }

    public Config selectedConfig() {
        return Config.fromLabel(prefs.getString("selected_config", Config.A.label));
    }

    public void selectConfig(Config config) {
        prefs.edit().putString("selected_config", config.label).apply();
    }

    public boolean hasColdRunThisProcess(Config config) {
        return coldRunsThisProcess.contains(config.label);
    }

    public void markColdRunThisProcess(Config config) {
        coldRunsThisProcess.add(config.label);
        anyColdRunThisProcess = true;
    }

    public boolean hasAnyColdRunThisProcess() {
        return anyColdRunThisProcess;
    }

    public int coldRunCount(Config config) {
        return prefs.getInt("cold_count_" + config.label, 0);
    }

    public void incrementColdRun(Config config) {
        prefs.edit().putInt("cold_count_" + config.label, coldRunCount(config) + 1).apply();
    }

    public int warmRunCount(Config config) {
        return prefs.getInt("warm_count_" + config.label, 0);
    }

    public void incrementWarmRun(Config config) {
        prefs.edit().putInt("warm_count_" + config.label, warmRunCount(config) + 1).apply();
    }

    public int readingRunCount(Config config) {
        return prefs.getInt("reading_count_" + config.label, 0);
    }

    public void incrementReadingRun(Config config) {
        prefs.edit().putInt("reading_count_" + config.label, readingRunCount(config) + 1).apply();
    }

    public File diagnosticsDir() {
        File dir = new File(getFilesDir(), "diagnostics");
        dir.mkdirs();
        return dir;
    }

    public File sessionsFile() {
        return new File(diagnosticsDir(), "sessions.jsonl");
    }

    public File measurementsFile() {
        return new File(diagnosticsDir(), "measurements.jsonl");
    }

    public File resultsFile() {
        return new File(diagnosticsDir(), "results.jsonl");
    }

    public File diagnosticsFile() {
        return new File(diagnosticsDir(), "diagnostics.jsonl");
    }

    public void markReadingActive(String id) {
        prefs.edit().putString("active_reading_id", id).apply();
    }

    public void markReadingFinished(String id) {
        String active = prefs.getString("active_reading_id", null);
        if (id.equals(active)) prefs.edit().remove("active_reading_id").apply();
    }

    private void markInterruptedReading() {
        String active = prefs.getString("active_reading_id", null);
        if (active == null) return;
        String json = "{"
                + "\"phase\":\"reading\""
                + ",\"status\":\"interrupted\""
                + ",\"end_reason\":\"process_restart\""
                + ",\"session_id\":" + Json.quote(active)
                + ",\"process_session_id\":" + Json.quote(processSessionId)
                + ",\"pid\":" + pid
                + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                + ",\"device_serial_available\":false"
                + "}";
        try {
            Json.appendLine(sessionsFile(), json);
        } catch (Exception ignored) {
        }
        prefs.edit().remove("active_reading_id").apply();
    }

    public String deviceMetadataJson() {
        String model = android.os.Build.MODEL == null ? "unknown" : android.os.Build.MODEL;
        String manufacturer = android.os.Build.MANUFACTURER == null ? "unknown" : android.os.Build.MANUFACTURER;
        return "{"
                + "\"manufacturer\":" + Json.quote(manufacturer)
                + ",\"model\":" + Json.quote(model)
                + ",\"device\":" + Json.quote(android.os.Build.DEVICE)
                + ",\"android_release\":" + Json.quote(android.os.Build.VERSION.RELEASE)
                + ",\"sdk\":" + android.os.Build.VERSION.SDK_INT
                + ",\"abi\":" + Json.quote(android.os.Build.SUPPORTED_ABIS.length > 0
                ? android.os.Build.SUPPORTED_ABIS[0] : "unknown")
                + ",\"is_emulator\":" + isEmulator()
                + ",\"physical_device_result\":false"
                + "}";
    }

    private boolean isEmulator() {
        return android.os.Build.FINGERPRINT.contains("generic")
                || android.os.Build.MODEL.contains("sdk_gphone")
                || android.os.Build.PRODUCT.contains("sdk");
    }
}
