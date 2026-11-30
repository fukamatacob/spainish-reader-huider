package net.awkay.spanishreader.diagnostic;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import java.security.MessageDigest;

final class Export {
    private Export() {}

    static String summaryPreview(Context context) {
        DiagnosticApp app = DiagnosticApp.get();
        StringBuilder out = new StringBuilder();
        out.append("Saved files: sessions=").append(size(app.sessionsFile()))
                .append(" B, measurements=").append(size(app.measurementsFile()))
                .append(" B, results=").append(size(app.resultsFile()))
                .append(" B, diagnostics=").append(size(app.diagnosticsFile())).append(" B");
        String lastParity = lastParity(app);
        if (lastParity != null) out.append("\nLast parity result: ").append(lastParity);
        out.append("\nDevice: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" / Android ").append(Build.VERSION.RELEASE)
                .append(app.deviceMetadataJson().contains("\"is_emulator\":true")
                        ? " (emulator)" : " (physical)");
        return out.toString();
    }

    private static long size(File file) {
        return file.exists() ? file.length() : 0;
    }

    private static String lastParity(DiagnosticApp app) {
        if (!app.sessionsFile().exists()) return null;
        String last = null;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(app.sessionsFile()), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("\"phase\":\"parity\"") && line.contains("\"status\":\"complete\"")) last = line;
            }
        } catch (Exception ignored) {
            return null;
        }
        if (last == null) return null;
        try {
            JSONObject object = new JSONObject(last);
            return object.optString("configuration") + " " + object.optInt("passed") + "/"
                    + object.optInt("cases") + " passed";
        } catch (Exception ignored) {
            return null;
        }
    }

    static void writeZip(Context context, Uri uri) throws Exception {
        DiagnosticApp app = DiagnosticApp.get();
        List<String> sessions = readLines(app.sessionsFile());
        List<String> measurements = readLines(app.measurementsFile());
        List<String> results = readLines(app.resultsFile());
        List<String> diagnostics = readLines(app.diagnosticsFile());

        String apkPath = context.getPackageManager().getApplicationInfo(context.getPackageName(), 0).sourceDir;
        File apk = new File(apkPath);
        String apkSha = Json.sha256(apk);

        JSONObject run = new JSONObject();
        run.put("schema_version", "reader-huider-android-diagnostic-run-v1");
        run.put("task", "ANDROID-FEASIBILITY-01");
        run.put("generated_at_utc", java.time.Instant.now().toString());
        run.put("build_identity", new JSONObject()
                .put("application_id", context.getPackageName())
                .put("version_name", BuildConfig.VERSION_NAME)
                .put("version_code", BuildConfig.VERSION_CODE)
                .put("apk_path_on_device", apkPath)
                .put("apk_bytes", apk.length())
                .put("apk_sha256", apkSha)
                .put("source_baseline", "1f865ef2ce824f31abf2c929e941ced1cc32a3cd")
                .put("bergamot_upstream", "9271618ebbdc5d21ac4dc4df9e72beb7ce644774")
                .put("native_library_sha256", nativeLibrarySha(context)));
        run.put("model_identities", new JSONObject()
                .put("bergamot_model_sha256", ModelAssets.BERGAMOT_MODEL_SHA)
                .put("bergamot_vocab_sha256", ModelAssets.BERGAMOT_VOCAB_SHA)
                .put("bergamot_shortlist_sha256", ModelAssets.BERGAMOT_SHORTLIST_SHA)
                .put("simalign_int8_sha256", Config.B_INT8.onnxSha256)
                .put("simalign_fp32_sha256", Config.B_FP32.onnxSha256)
                .put("simalign_vocab_sha256", ModelAssets.VOCAB_TXT_SHA)
                .put("simalign_tokenizer_sha256", ModelAssets.TOKENIZER_SHA)
                .put("simalign_tokenizer_config_sha256", ModelAssets.TOKENIZER_CONFIG_SHA));
        run.put("installed_sizes", new JSONObject(app.assets().sizeJson()));
        run.put("device", new JSONObject(app.deviceMetadataJson()));
        run.put("test_inputs", new JSONObject()
                .put("parity_cases_sha256", assetSha(context, "cases/parity.json"))
                .put("warm30_sha256", assetSha(context, "cases/warm30.json"))
                .put("reading_text_sha256", assetSha(context, "cases/reading.txt"))
                .put("u_inventory_sha256", assetSha(context, "inventory/u_inventory.txt"))
                .put("u_inventory_source_sha256", "89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae"));
        run.put("configuration_counts", new JSONObject()
                .put("A_cold", app.coldRunCount(Config.A))
                .put("B_INT8_cold", app.coldRunCount(Config.B_INT8))
                .put("B_FP32_cold", app.coldRunCount(Config.B_FP32))
                .put("A_warm", app.warmRunCount(Config.A))
                .put("B_INT8_warm", app.warmRunCount(Config.B_INT8))
                .put("B_FP32_warm", app.warmRunCount(Config.B_FP32))
                .put("A_reading", app.readingRunCount(Config.A))
                .put("B_INT8_reading", app.readingRunCount(Config.B_INT8))
                .put("B_FP32_reading", app.readingRunCount(Config.B_FP32)));
        run.put("protocol", new JSONObject()
                .put("cold_sessions_per_configuration", 3)
                .put("cold_session_definition", "separate process, one model initialization, one first tap; Activity recreation is not a cold run")
                .put("warm_cases", 30)
                .put("warm_cache", "disabled; models resident; no translation or alignment result cache")
                .put("reading_minutes", 10)
                .put("timing_clock", "SystemClock.elapsedRealtimeNanos (monotonic)")
                .put("percentile_method", "nearest-rank")
                .put("physical_device_result", false)
                .put("emulator_results_are_not_physical_device_results", true));
        run.put("process_sessions", jsonArray(sessions));

        JSONObject summary = buildSummary(measurements, sessions, diagnostics);
        JSONObject diagnosticsObject = buildDiagnostics(context, diagnostics, sessions, app);

        ContentResolver resolver = context.getContentResolver();
        OutputStream raw = resolver.openOutputStream(uri);
        if (raw == null) throw new IllegalStateException("cannot open export destination");
        try (ZipOutputStream zip = new ZipOutputStream(raw, StandardCharsets.UTF_8)) {
            put(zip, "run.json", run.toString(2) + "\n");
            put(zip, "measurements.csv", measurementsCsv(measurements));
            put(zip, "results.jsonl", join(results));
            put(zip, "diagnostics.json", diagnosticsObject.toString(2) + "\n");
            put(zip, "summary.json", summary.toString(2) + "\n");
        }
    }

    private static String nativeLibrarySha(Context context) {
        try {
            File extracted = new File(context.getApplicationInfo().nativeLibraryDir,
                    "libbergamot_android.so");
            if (extracted.isFile()) return Json.sha256(extracted);
            File apk = new File(context.getPackageManager().getApplicationInfo(
                    context.getPackageName(), 0).sourceDir);
            try (ZipFile zip = new ZipFile(apk)) {
                ZipEntry entry = zip.getEntry("lib/arm64-v8a/libbergamot_android.so");
                if (entry == null) return "unavailable";
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (java.io.InputStream in = zip.getInputStream(entry)) {
                    byte[] buffer = new byte[1024 * 1024];
                    int read;
                    while ((read = in.read(buffer)) >= 0) digest.update(buffer, 0, read);
                }
                StringBuilder out = new StringBuilder(64);
                for (byte b : digest.digest()) out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
                return out.toString();
            }
        } catch (Exception ignored) {
            return "unavailable";
        }
    }

    private static String assetSha(Context context, String name) {
        try (java.io.InputStream in = context.getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[1024 * 1024];
            int read;
            while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
            return Json.sha256(out.toByteArray());
        } catch (Exception ignored) {
            return "unavailable";
        }
    }

    private static void put(ZipOutputStream zip, String name, String text) throws Exception {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0);
        zip.putNextEntry(entry);
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String measurementsCsv(List<String> lines) {
        StringBuilder out = new StringBuilder();
        out.append("phase,configuration,session_id,process_session_id,pid,case_id,status,")
                .append("selection_ms,bergamot_ms,simalign_prep_ms,simalign_ms,extraction_ms,total_ms,")
                .append("selected_span,mt_sha256,error\n");
        for (String line : lines) {
            try {
                JSONObject object = new JSONObject(line);
                JSONObject timing = object.optJSONObject("timing");
                JSONObject selection = object.optJSONObject("selected_span");
                JSONObject selected = selection == null ? null : selection.optJSONObject("selected_span");
                out.append(csv(object.optString("phase"))).append(',')
                        .append(csv(object.optString("configuration"))).append(',')
                        .append(csv(object.optString("session_id"))).append(',')
                        .append(csv(object.optString("process_session_id"))).append(',')
                        .append(object.optInt("pid")).append(',')
                        .append(csv(object.optString("case_id"))).append(',')
                        .append(csv(object.optString("status"))).append(',')
                        .append(timing == null ? "" : timing.optLong("selection_ms")).append(',')
                        .append(timing == null ? "" : timing.optLong("bergamot_ms")).append(',')
                        .append(timing == null ? "" : timing.optLong("simalign_prep_ms")).append(',')
                        .append(timing == null ? "" : timing.optLong("simalign_ms")).append(',')
                        .append(timing == null ? "" : timing.optLong("extraction_ms")).append(',')
                        .append(timing == null ? "" : timing.optLong("total_ms")).append(',')
                        .append(csv(selected == null ? "" : selected.optString("surface"))).append(',')
                        .append(csv(object.optString("mt_sha256"))).append(',')
                        .append(csv(object.optString("error"))).append('\n');
            } catch (Exception error) {
                out.append(",,,,,parse_error,,,").append(csv(error.getMessage())).append('\n');
            }
        }
        return out.toString();
    }

    private static String csv(String value) {
        if (value == null) return "";
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private static JSONObject buildSummary(List<String> measurements, List<String> sessions,
                                           List<String> diagnostics) {
        Map<String, List<Long>> totals = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> statuses = new LinkedHashMap<>();
        for (String line : measurements) {
            try {
                JSONObject object = new JSONObject(line);
                String key = object.optString("configuration") + "|" + object.optString("phase");
                JSONObject timing = object.optJSONObject("timing");
                if (timing != null) {
                    totals.computeIfAbsent(key, ignored -> new ArrayList<>()).add(timing.optLong("total_ms"));
                }
                statuses.computeIfAbsent(key, ignored -> new LinkedHashMap<>())
                        .merge(object.optString("status"), 1, Integer::sum);
            } catch (Exception ignored) {
            }
        }
        JSONObject phases = new JSONObject();
        for (Map.Entry<String, List<Long>> entry : totals.entrySet()) {
            try {
                phases.put(entry.getKey(), new JSONObject()
                        .put("timing", new JSONObject(Stats.series(entry.getValue())))
                        .put("status_counts", new JSONObject(Stats.mapJson(statuses.get(entry.getKey())))));
            } catch (Exception ignored) {
            }
        }
        int parityPassed = 0;
        int parityCases = 0;
        int readingSessions = 0;
        int errors = 0;
        JSONArray sessionsArray = new JSONArray();
        for (String line : sessions) {
            try {
                JSONObject object = new JSONObject(line);
                sessionsArray.put(object);
                if (object.optString("status").equals("error")) errors++;
                if (object.optString("phase").equals("parity") && object.optString("status").equals("complete")) {
                    parityPassed += object.optInt("passed");
                    parityCases += object.optInt("cases");
                }
                if (object.optString("phase").equals("reading") && object.optString("status").startsWith("complete")) {
                    readingSessions++;
                }
            } catch (Exception ignored) {
            }
        }
        JSONObject summary = new JSONObject();
        try {
            summary.put("schema_version", "reader-huider-android-diagnostic-summary-v1");
            summary.put("phases", phases);
            summary.put("parity", new JSONObject().put("passed", parityPassed).put("cases", parityCases));
            summary.put("reading_sessions", readingSessions);
            summary.put("error_sessions", errors);
            summary.put("measurement_rows", measurements.size());
            summary.put("diagnostic_rows", diagnostics.size());
            summary.put("session_rows", sessions.size());
            summary.put("percentile_method", "nearest-rank");
            summary.put("elapsed_note", "Timings are monotonic device measurements. Emulator numbers are not physical-device results.");
        } catch (Exception ignored) {
        }
        return summary;
    }

    private static JSONObject buildDiagnostics(Context context, List<String> lines, List<String> sessions,
                                               DiagnosticApp app) {
        JSONObject result = new JSONObject();
        JSONArray samples = new JSONArray();
        long maxPeak = -1;
        long maxPss = -1;
        int lastThermal = -1;
        double maxBatteryTemp = -1;
        double minBatteryLevel = 101;
        int frameSessions = 0;
        JSONArray frames = new JSONArray();
        JSONArray errors = new JSONArray();
        for (String line : sessions) {
            try {
                JSONObject object = new JSONObject(line);
                if ("error".equals(object.optString("status"))
                        || object.optString("status").startsWith("interrupted")) {
                    errors.put(object);
                }
            } catch (Exception ignored) {
            }
        }
        for (String line : lines) {
            try {
                JSONObject object = new JSONObject(line);
                JSONObject memory = object.optJSONObject("memory");
                if (memory != null) {
                    samples.put(memory);
                    maxPeak = Math.max(maxPeak, memory.optLong("peak_rss_kb", -1));
                    maxPss = Math.max(maxPss, memory.optLong("pss_kb", -1));
                    lastThermal = memory.optInt("thermal_status", -1);
                    maxBatteryTemp = Math.max(maxBatteryTemp, memory.optDouble("battery_temp_c", -1));
                    double level = memory.optDouble("battery_level_pct", -1);
                    if (level >= 0) minBatteryLevel = Math.min(minBatteryLevel, level);
                }
            } catch (Exception ignored) {
            }
        }
        for (String line : sessions) {
            try {
                JSONObject object = new JSONObject(line);
                JSONObject frame = object.optJSONObject("frame_stats");
                if (frame != null) {
                    frames.put(frame);
                    frameSessions++;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            result.put("schema_version", "reader-huider-android-diagnostic-device-v1");
            result.put("installed_sizes", new JSONObject(app.assets().sizeJson()));
            result.put("memory_samples", samples);
            result.put("pss_max_kb", maxPss);
            result.put("peak_rss_max_kb", maxPeak);
            result.put("peak_rss_note", "VmHWM from /proc/self/status is an available sampled peak, not an exact whole-process peak at every instant.");
            result.put("frame_stats", frames);
            result.put("frame_sessions", frameSessions);
            result.put("thermal_status_last", lastThermal);
            result.put("battery_temp_max_c", maxBatteryTemp);
            result.put("battery_level_min_pct", minBatteryLevel > 100 ? -1 : minBatteryLevel);
            result.put("battery_note", "Battery values are approximate sticky-broadcast indicators.");
            result.put("metric_availability", new JSONObject()
                    .put("pss", "available")
                    .put("peak_rss", "available where /proc/self/status VmHWM is readable")
                    .put("frame_timing", "available during reading sessions only")
                    .put("thermal", "available on API 29+")
                    .put("battery", "available when the sticky battery intent is present"));
            result.put("errors", errors);
            result.put("device", new JSONObject(app.deviceMetadataJson()));
        } catch (Exception ignored) {
        }
        return result;
    }

    private static List<String> readLines(File file) {
        List<String> lines = new ArrayList<>();
        if (!file.exists()) return lines;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.trim().isEmpty()) lines.add(line);
            }
        } catch (Exception ignored) {
        }
        return lines;
    }

    private static String join(List<String> lines) {
        StringBuilder out = new StringBuilder();
        for (String line : lines) out.append(line).append('\n');
        return out.toString();
    }

    private static JSONArray jsonArray(List<String> lines) {
        JSONArray array = new JSONArray();
        for (String line : lines) {
            try {
                array.put(new JSONObject(line));
            } catch (Exception ignored) {
            }
        }
        return array;
    }
}
