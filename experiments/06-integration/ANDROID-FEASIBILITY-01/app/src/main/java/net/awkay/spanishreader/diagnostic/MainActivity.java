package net.awkay.spanishreader.diagnostic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private DiagnosticApp app;
    private Spinner configSpinner;
    private TextView statusView;
    private TextView logView;
    private TextView summaryView;
    private Button coldButton;
    private Button warmButton;
    private Button readingButton;
    private Button parityButton;
    private Button inputButton;
    private Button exportButton;

    private volatile boolean busy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = DiagnosticApp.get();
        setContentView(buildUi());
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(246, 247, 249));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("Reader Huider — Android feasibility diagnostics");
        title.setTextSize(21);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.rgb(24, 44, 66));
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Offline diagnostic build. Not the production reader. "
                + "Only one configuration is loaded at a time.");
        subtitle.setTextSize(13);
        subtitle.setTextColor(Color.rgb(70, 80, 92));
        subtitle.setPadding(0, dp(6), 0, dp(14));
        root.addView(subtitle);

        TextView selectorLabel = section("Configuration");
        root.addView(selectorLabel);
        configSpinner = new Spinner(this);
        Config[] selectable = Config.selectable();
        String[] labels = new String[selectable.length];
        for (int i = 0; i < selectable.length; i++) {
            labels[i] = selectable[i].label + " — " + selectable[i].description;
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        configSpinner.setAdapter(adapter);
        Config selected = app.selectedConfig();
        configSpinner.setSelection(selected.ordinal(), false);
        configSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                Config chosen = Config.selectable()[position];
                app.selectConfig(chosen);
                refreshStatus();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        root.addView(configSpinner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        statusView = new TextView(this);
        statusView.setTextSize(12);
        statusView.setTextColor(Color.rgb(45, 55, 65));
        statusView.setPadding(0, dp(12), 0, dp(10));
        root.addView(statusView);

        LinearLayout coldRow = row();
        coldButton = button("Run cold session (one per process)");
        coldButton.setOnClickListener(v -> confirmCold());
        coldRow.addView(coldButton, weight());
        root.addView(coldRow);

        warmButton = button("Run warm benchmark (30 frozen cases)");
        warmButton.setOnClickListener(v -> runWarm());
        root.addView(warmButton, fullWidth());

        readingButton = button("Start 10-minute reading session");
        readingButton.setOnClickListener(v -> startReading());
        root.addView(readingButton, fullWidth());

        parityButton = button("Run device smoke / parity self-test (17 cases)");
        parityButton.setOnClickListener(v -> runParity());
        root.addView(parityButton, fullWidth());

        inputButton = button("Run input-only evaluation file (JSONL)");
        inputButton.setOnClickListener(v -> pickEvaluationInput());
        root.addView(inputButton, fullWidth());

        LinearLayout exportRow = row();
        exportButton = button("Export diagnostic ZIP");
        exportButton.setOnClickListener(v -> exportZip());
        exportRow.addView(exportButton, weight());
        Button restartButton = button("Restart app process");
        restartButton.setOnClickListener(v -> confirmRestart());
        exportRow.addView(restartButton, weight());
        root.addView(exportRow);

        logView = new TextView(this);
        logView.setTextSize(11);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(Color.rgb(30, 38, 46));
        logView.setBackgroundColor(Color.rgb(238, 241, 245));
        logView.setPadding(dp(8), dp(8), dp(8), dp(8));
        logView.setTextIsSelectable(true);
        logView.setMinLines(9);
        root.addView(logView, fullWidth());

        root.addView(section("Compact summary"));
        summaryView = new TextView(this);
        summaryView.setTextSize(12);
        summaryView.setTextColor(Color.rgb(35, 45, 55));
        summaryView.setPadding(0, dp(6), 0, dp(6));
        summaryView.setTextIsSelectable(true);
        root.addView(summaryView);

        TextView protocol = new TextView(this);
        protocol.setText("Cold protocol: three separate process sessions per configuration. "
                + "After a cold run, tap Restart app process (or force-stop the app) before "
                + "the next cold session. Activity recreation is not counted as a cold run. "
                + "Warm benchmark: frozen 30 cases, models resident, no result cache. "
                + "Reading mode uses the same fixed Spanish text for every configuration.");
        protocol.setTextSize(10);
        protocol.setTextColor(Color.rgb(90, 98, 108));
        protocol.setPadding(0, dp(14), 0, 0);
        root.addView(protocol);

        return scroll;
    }

    private void refreshStatus() {
        Config config = app.selectedConfig();
        String loaded = app.pipeline().loadedConfig() == null ? "not loaded"
                : app.pipeline().loadedConfig().label;
        String text = "Selected: " + config.label + "\n"
                + "Loaded in this process: " + loaded + "\n"
                + "Cold sessions saved: A=" + app.coldRunCount(Config.A)
                + "  B-INT8=" + app.coldRunCount(Config.B_INT8)
                + "  B-FP32=" + app.coldRunCount(Config.B_FP32) + "\n"
                + "Warm runs saved: A=" + app.warmRunCount(Config.A)
                + "  B-INT8=" + app.warmRunCount(Config.B_INT8)
                + "  B-FP32=" + app.warmRunCount(Config.B_FP32) + "\n"
                + "Reading sessions saved: A=" + app.readingRunCount(Config.A)
                + "  B-INT8=" + app.readingRunCount(Config.B_INT8)
                + "  B-FP32=" + app.readingRunCount(Config.B_FP32) + "\n"
                + "Process session: " + app.processSessionId() + "  PID " + app.pid();
        statusView.setText(text);
        coldButton.setEnabled(!busy && !app.hasAnyColdRunThisProcess()
                && !app.hasColdRunThisProcess(config) && app.coldRunCount(config) < 3);
        warmButton.setEnabled(!busy);
        readingButton.setEnabled(!busy);
        parityButton.setEnabled(!busy);
        inputButton.setEnabled(!busy);
        exportButton.setEnabled(true);
        summaryView.setText(Export.summaryPreview(this));
    }

    private void setBusy(boolean value) {
        busy = value;
        runOnUiThread(() -> {
            coldButton.setEnabled(!value && !app.hasAnyColdRunThisProcess()
                    && !app.hasColdRunThisProcess(app.selectedConfig())
                    && app.coldRunCount(app.selectedConfig()) < 3);
            warmButton.setEnabled(!value);
            readingButton.setEnabled(!value);
            parityButton.setEnabled(!value);
            inputButton.setEnabled(!value);
            configSpinner.setEnabled(!value);
        });
    }

    private void log(String message) {
        runOnUiThread(() -> {
            String previous = logView.getText().toString();
            String next = previous.isEmpty() ? message : previous + "\n" + message;
            String[] lines = next.split("\n");
            if (lines.length > 40) {
                StringBuilder trimmed = new StringBuilder();
                for (int i = lines.length - 40; i < lines.length; i++) {
                    if (trimmed.length() > 0) trimmed.append('\n');
                    trimmed.append(lines[i]);
                }
                next = trimmed.toString();
            }
            logView.setText(next);
        });
    }

    private void confirmCold() {
        Config config = app.selectedConfig();
        if (app.hasAnyColdRunThisProcess()) {
            log("A cold session was already measured in this process. Restart the app process first.");
            return;
        }
        if (app.coldRunCount(config) >= 3) {
            log("Three cold sessions already saved for " + config.label + ".");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Cold session " + config.label)
                .setMessage("This measures model initialization and the first tap in this process. "
                        + "Do not start another cold session before restarting the app process.")
                .setPositiveButton("Start", (dialog, which) -> runCold(config))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void runCold(Config config) {
        if (busy) return;
        setBusy(true);
        log("Cold " + config.label + ": starting");
        executor.execute(() -> {
            String sessionId = "cold-" + config.label + "-" + UUID.randomUUID();
            long sessionStart = SystemClock.elapsedRealtimeNanos();
            try {
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"cold\""
                        + ",\"status\":\"running\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"process_start_elapsed_ms\":" + (app.processStartElapsedNanos() / 1_000_000L)
                        + ",\"started_elapsed_ms\":" + (sessionStart / 1_000_000L)
                        + ",\"device\":" + app.deviceMetadataJson()
                        + ",\"model_assets\":" + app.assets().sizeJson()
                        + "}");
                long initStart = SystemClock.elapsedRealtimeNanos();
                Pipeline.LoadInfo load = app.pipeline().ensureLoaded(config, message -> log(message));
                long initMs = (SystemClock.elapsedRealtimeNanos() - initStart) / 1_000_000L;
                log("Cold " + config.label + ": model ready in " + initMs + " ms");
                Json.appendLine(app.diagnosticsFile(), "{"
                        + "\"phase\":\"cold\""
                        + ",\"tag\":\"load\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"load\":" + load.toJson()
                        + ",\"memory\":" + Metrics.sampleJson(MainActivity.this, "cold-load")
                        + "}");

                String sentence = "El niño come pan.";
                int tapStart = 3;
                int tapEnd = 7;
                long firstTapStart = SystemClock.elapsedRealtimeNanos();
                Pipeline.CaseResult result = app.pipeline().process("cold_first_tap", "COLD-SMOKE", sentence,
                        tapStart, tapEnd);
                long firstTapMs = (SystemClock.elapsedRealtimeNanos() - firstTapStart) / 1_000_000L;
                Json.appendLine(app.measurementsFile(), result.measurementJson(config.label, sessionId,
                        app.processSessionId(), app.pid()));
                Json.appendLine(app.resultsFile(), result.resultJson(config.label, sessionId));
                Json.appendLine(app.diagnosticsFile(), "{"
                        + "\"phase\":\"cold\""
                        + ",\"tag\":\"first_tap\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"first_tap_to_result_ms\":" + firstTapMs
                        + ",\"memory\":" + Metrics.sampleJson(MainActivity.this, "cold-first-tap")
                        + "}");
                app.incrementColdRun(config);
                app.markColdRunThisProcess(config);
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"cold\""
                        + ",\"status\":\"complete\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"init_ms\":" + initMs
                        + ",\"first_tap_to_result_ms\":" + firstTapMs
                        + ",\"smoke_case\":\"COLD-SMOKE\""
                        + ",\"smoke_status\":" + Json.quote(result.status)
                        + ",\"smoke_mt\":" + Json.quote(result.mt)
                        + ",\"smoke_selected_span\":" + (result.selection == null ? "null" : Pipeline.selectionJson(result.selection))
                        + ",\"smoke_a\":" + (result.a == null ? "null" : result.a.json())
                        + ",\"smoke_b\":" + (result.b == null ? "null" : result.b.json())
                        + ",\"load\":" + load.toJson()
                        + ",\"model_assets_after\":" + app.assets().sizeJson()
                        + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                        + "}");
                log("Cold " + config.label + ": saved; " + result.mt);
                log("Restart the app process before the next cold session.");
            } catch (Throwable error) {
                android.util.Log.e("DiagnosticCold", "cold run failed", error);
                log("Cold " + config.label + " failed: " + error);
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"cold\""
                            + ",\"status\":\"error\""
                            + ",\"session_id\":" + Json.quote(sessionId)
                            + ",\"configuration\":" + Json.quote(config.label)
                            + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                            + ",\"pid\":" + app.pid()
                            + ",\"error\":" + Json.quote(error.getClass().getSimpleName() + ": " + error.getMessage())
                            + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                            + "}");
                } catch (Exception ignored) {
                }
            } finally {
                setBusy(false);
                refreshOnUi();
            }
        });
    }

    private void runWarm() {
        Config config = app.selectedConfig();
        if (busy) return;
        setBusy(true);
        log("Warm " + config.label + ": starting");
        executor.execute(() -> {
            String sessionId = "warm-" + config.label + "-" + UUID.randomUUID();
            long start = SystemClock.elapsedRealtimeNanos();
            try {
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"warm\""
                        + ",\"status\":\"running\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"started_elapsed_ms\":" + (start / 1_000_000L)
                        + "}");
                Pipeline.LoadInfo load = app.pipeline().ensureLoaded(config, message -> log(message));
                log("Warm " + config.label + ": model ready");
                JSONObject warm = new JSONObject(Json.readAll(getAssets().open("cases/warm30.json")));
                JSONArray cases = warm.getJSONArray("cases");
                List<Pipeline.CaseResult> results = new ArrayList<>();
                for (int i = 0; i < cases.length(); i++) {
                    JSONObject item = cases.getJSONObject(i);
                    JSONObject tap = item.getJSONObject("tap");
                    Pipeline.CaseResult result = app.pipeline().process("warm", item.getString("case_id"),
                            item.getString("sentence"), tap.getInt("start_utf16"), tap.getInt("end_utf16"));
                    results.add(result);
                    Json.appendLine(app.measurementsFile(), result.measurementJson(config.label, sessionId,
                            app.processSessionId(), app.pid()));
                    Json.appendLine(app.resultsFile(), result.resultJson(config.label, sessionId));
                    if ((i + 1) % 5 == 0) log("Warm " + config.label + ": " + (i + 1) + "/" + cases.length());
                }
                app.incrementWarmRun(config);
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"warm\""
                        + ",\"status\":\"complete\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"cases\":" + results.size()
                        + ",\"load\":" + load.toJson()
                        + ",\"timing_summary\":" + Stats.timingJson(results)
                        + ",\"model_assets_after\":" + app.assets().sizeJson()
                        + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                        + "}");
                Json.appendLine(app.diagnosticsFile(), "{"
                        + "\"phase\":\"warm\""
                        + ",\"tag\":\"end\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"memory\":" + Metrics.sampleJson(MainActivity.this, "warm-end")
                        + "}");
                log("Warm " + config.label + ": complete");
            } catch (Throwable error) {
                log("Warm " + config.label + " failed: " + error);
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"warm\""
                            + ",\"status\":\"error\""
                            + ",\"session_id\":" + Json.quote(sessionId)
                            + ",\"configuration\":" + Json.quote(config.label)
                            + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                            + ",\"pid\":" + app.pid()
                            + ",\"error\":" + Json.quote(error.getClass().getSimpleName() + ": " + error.getMessage())
                            + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                            + "}");
                } catch (Exception ignored) {
                }
            } finally {
                setBusy(false);
                refreshOnUi();
            }
        });
    }

    private void startReading() {
        Config config = app.selectedConfig();
        Intent intent = new Intent(this, ReadingActivity.class);
        intent.putExtra("configuration", config.label);
        startActivity(intent);
    }

    private void pickEvaluationInput() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/json", "application/x-ndjson", "text/plain", "application/octet-stream"});
        startActivityForResult(intent, 7002);
    }

    private static final class EvaluationCase {
        final String caseId;
        final String sentence;
        final String surface;
        final int start;
        final int end;

        EvaluationCase(String caseId, String sentence, String surface, int start, int end) {
            this.caseId = caseId;
            this.sentence = sentence;
            this.surface = surface;
            this.start = start;
            this.end = end;
        }
    }

    private static final class InputValidationException extends Exception {
        final List<String> errors;

        InputValidationException(List<String> errors) {
            super(errors.isEmpty() ? "input validation failed" : errors.get(0));
            this.errors = errors;
        }
    }

    private void runInputOnly(Uri uri) {
        Config config = app.selectedConfig();
        if (busy) return;
        setBusy(true);
        log("Input-only " + config.label + ": validating file before inference");
        executor.execute(() -> {
            String sessionId = "eval-input-" + config.label + "-" + UUID.randomUUID();
            long start = SystemClock.elapsedRealtimeNanos();
            byte[] raw = null;
            String inputSha = null;
            List<EvaluationCase> batch;
            try {
                raw = readAllBytes(uri);
                inputSha = Json.sha256(raw);
                batch = validateEvaluationBatch(raw);
            } catch (Throwable validationError) {
                List<String> errors = validationError instanceof InputValidationException
                        ? ((InputValidationException) validationError).errors
                        : Arrays.asList(validationError.getClass().getSimpleName() + ": "
                        + validationError.getMessage());
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"eval_input\""
                            + ",\"status\":\"rejected\""
                            + ",\"session_id\":" + Json.quote(sessionId)
                            + ",\"configuration\":" + Json.quote(config.label)
                            + ",\"evaluation_candidate\":" + Json.quote(evaluationCandidate(config))
                            + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                            + ",\"pid\":" + app.pid()
                            + ",\"input_sha256\":" + Json.quote(inputSha)
                            + ",\"input_bytes\":" + (raw == null ? -1 : raw.length)
                            + ",\"cases\":0"
                            + ",\"errors\":" + errors.size()
                            + ",\"validation_errors\":" + stringArrayJson(errors)
                            + ",\"started_elapsed_ms\":" + (start / 1_000_000L)
                            + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                            + "}");
                } catch (Exception ignored) {
                }
                log("Input-only " + config.label + ": REJECTED before inference; errors=" + errors.size());
                setBusy(false);
                refreshOnUi();
                return;
            }

            int errors = 0;
            int abstains = 0;
            try {
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"eval_input\""
                        + ",\"status\":\"running\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"evaluation_candidate\":" + Json.quote(evaluationCandidate(config))
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"input_sha256\":" + Json.quote(inputSha)
                        + ",\"input_bytes\":" + raw.length
                        + ",\"cases\":" + batch.size()
                        + ",\"started_elapsed_ms\":" + (start / 1_000_000L)
                        + "}");
                Pipeline.LoadInfo load = app.pipeline().ensureLoaded(config, message -> log(message));
                for (EvaluationCase item : batch) {
                    try {
                        Pipeline.CaseResult result = app.pipeline().process("eval_input", item.caseId,
                                item.sentence, item.start, item.end);
                        Pipeline.Candidate evaluated = config == Config.A ? result.a : result.b;
                        String candidateStatus = evaluated == null ? "ERROR" : evaluated.status;
                        if ("ERROR".equals(candidateStatus)) errors++;
                        if ("ABSTAIN".equals(candidateStatus)) abstains++;
                        Json.appendLine(app.measurementsFile(), result.measurementJson(config.label, sessionId,
                                app.processSessionId(), app.pid()));
                        Json.appendLine(app.resultsFile(), result.resultJson(config.label, sessionId)
                                .replaceFirst("\\}$", ",\"input_only\":true"
                                        + ",\"evaluation_candidate\":" + Json.quote(evaluationCandidate(config))
                                        + ",\"evaluation_candidate_status\":" + Json.quote(candidateStatus)
                                        + "}"));
                    } catch (Throwable caseError) {
                        errors++;
                        String message = caseError.getClass().getSimpleName() + ": " + caseError.getMessage();
                        Json.appendLine(app.resultsFile(), "{\"phase\":\"eval_input\""
                                + ",\"configuration\":" + Json.quote(config.label)
                                + ",\"evaluation_candidate\":" + Json.quote(evaluationCandidate(config))
                                + ",\"evaluation_candidate_status\":\"ERROR\""
                                + ",\"session_id\":" + Json.quote(sessionId)
                                + ",\"case_id\":" + Json.quote(item.caseId)
                                + ",\"input_only\":true"
                                + ",\"status\":\"ERROR\""
                                + ",\"input_error\":" + Json.quote(message) + "}");
                    }
                    log("Input-only " + config.label + ": " + (batch.indexOf(item) + 1) + "/" + batch.size());
                }
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"eval_input\""
                        + ",\"status\":\"complete\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"evaluation_candidate\":" + Json.quote(evaluationCandidate(config))
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"cases\":" + batch.size()
                        + ",\"errors\":" + errors
                        + ",\"abstains\":" + abstains
                        + ",\"input_sha256\":" + Json.quote(inputSha)
                        + ",\"load\":" + load.toJson()
                        + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                        + "}");
                log("Input-only " + config.label + ": complete, cases=" + batch.size()
                        + ", candidate_errors=" + errors + ", candidate_abstains=" + abstains);
            } catch (Throwable error) {
                log("Input-only " + config.label + " failed: " + error);
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"eval_input\""
                            + ",\"status\":\"error\""
                            + ",\"session_id\":" + Json.quote(sessionId)
                            + ",\"configuration\":" + Json.quote(config.label)
                            + ",\"evaluation_candidate\":" + Json.quote(evaluationCandidate(config))
                            + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                            + ",\"pid\":" + app.pid()
                            + ",\"input_sha256\":" + Json.quote(inputSha)
                            + ",\"error\":" + Json.quote(error.getClass().getSimpleName() + ": " + error.getMessage())
                            + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                            + "}");
                } catch (Exception ignored) {
                }
            } finally {
                setBusy(false);
                refreshOnUi();
            }
        });
    }

    private static byte[] readAllBytes(Uri uri) throws Exception {
        InputStream input = DiagnosticApp.get().getContentResolver().openInputStream(uri);
        if (input == null) throw new IllegalStateException("cannot open selected input");
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
            return out.toByteArray();
        }
    }

    private static List<EvaluationCase> validateEvaluationBatch(byte[] raw) throws Exception {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(raw)).toString();
        } catch (CharacterCodingException error) {
            throw new InputValidationException(Arrays.asList("input is not valid standard UTF-8"));
        }
        if (text.startsWith("\uFEFF")) {
            throw new InputValidationException(Arrays.asList("UTF-8 BOM is not accepted"));
        }
        List<EvaluationCase> cases = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Set<String> caseIds = new HashSet<>();
        String[] lines = text.split("\r?\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            if (line.trim().isEmpty()) continue;
            int lineNumber = index + 1;
            try {
                JSONObject item = new JSONObject(line);
                if (!keys(item).equals(new HashSet<>(Arrays.asList("case_id", "sentence", "tap")))) {
                    throw new IllegalArgumentException("record keys must be exactly case_id, sentence, tap");
                }
                Object caseIdValue = item.get("case_id");
                Object sentenceValue = item.get("sentence");
                if (!(caseIdValue instanceof String)) throw new IllegalArgumentException("case_id must be a string");
                if (!(sentenceValue instanceof String)) throw new IllegalArgumentException("sentence must be a string");
                String caseId = (String) caseIdValue;
                String sentence = (String) sentenceValue;
                if (caseId.trim().isEmpty()) throw new IllegalArgumentException("case_id is blank");
                if (!caseIds.add(caseId)) throw new IllegalArgumentException("duplicate case_id: " + caseId);
                if (sentence.trim().isEmpty()) throw new IllegalArgumentException("sentence is blank");
                Object tapValue = item.get("tap");
                if (!(tapValue instanceof JSONObject)) throw new IllegalArgumentException("tap must be an object");
                JSONObject tap = (JSONObject) tapValue;
                if (!keys(tap).equals(new HashSet<>(Arrays.asList("surface", "start_utf16", "end_utf16")))) {
                    throw new IllegalArgumentException("tap keys must be exactly surface, start_utf16, end_utf16");
                }
                Object surfaceValue = tap.get("surface");
                if (!(surfaceValue instanceof String)) throw new IllegalArgumentException("tap.surface must be a string");
                String surface = (String) surfaceValue;
                if (surface.isEmpty()) throw new IllegalArgumentException("tap.surface is empty");
                int start = exactInt(tap.get("start_utf16"), "tap.start_utf16");
                int end = exactInt(tap.get("end_utf16"), "tap.end_utf16");
                if (start < 0 || end <= start || end > sentence.length()) {
                    throw new IllegalArgumentException("tap UTF-16 range is outside the sentence");
                }
                if (splitsSurrogate(sentence, start) || splitsSurrogate(sentence, end)) {
                    throw new IllegalArgumentException("tap range splits a UTF-16 surrogate pair");
                }
                if (!sentence.substring(start, end).equals(surface)) {
                    throw new IllegalArgumentException("tap.surface does not exactly match the sentence substring");
                }
                cases.add(new EvaluationCase(caseId, sentence, surface, start, end));
            } catch (Throwable error) {
                errors.add("line " + lineNumber + ": " + error.getMessage());
            }
        }
        if (cases.isEmpty() && errors.isEmpty()) errors.add("input file contains no cases");
        if (!errors.isEmpty()) throw new InputValidationException(errors);
        return cases;
    }

    private static int exactInt(Object value, String name) {
        if (!(value instanceof Integer) && !(value instanceof Long)) {
            throw new IllegalArgumentException(name + " must be an integer");
        }
        long number = ((Number) value).longValue();
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(name + " is outside the integer range");
        }
        return (int) number;
    }

    private static boolean splitsSurrogate(String text, int offset) {
        if (offset <= 0 || offset >= text.length()) return false;
        return Character.isLowSurrogate(text.charAt(offset))
                && Character.isHighSurrogate(text.charAt(offset - 1));
    }

    private static String stringArrayJson(List<String> values) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.append(',');
            out.append(Json.quote(values.get(i)));
        }
        return out.append(']').toString();
    }

    private static Set<String> keys(JSONObject object) {
        Set<String> keys = new HashSet<>();
        java.util.Iterator<String> iterator = object.keys();
        while (iterator.hasNext()) keys.add(iterator.next());
        return keys;
    }

    private static String evaluationCandidate(Config config) {
        if (config == Config.A) return "A";
        if (config == Config.B_INT8) return "B";
        if (config == Config.B_INT8_ANCHORED) return "B-ANCHORED";
        return "C";
    }

    private void runParity() {
        Config config = app.selectedConfig();
        if (busy) return;
        if (config.experimental()) {
            // The frozen parity fixture has expectations for A, B-INT8 and
            // B-FP32 only. Refusing keeps the accepted parity contract intact
            // instead of silently scoring a different candidate.
            log("Parity: " + config.label + " has no frozen expectations; "
                    + "use the cold smoke run to exercise the anchored mode.");
            return;
        }
        setBusy(true);
        log("Parity " + config.label + ": starting 17 cases");
        executor.execute(() -> {
            String sessionId = "parity-" + config.label + "-" + UUID.randomUUID();
            long start = SystemClock.elapsedRealtimeNanos();
            int passed = 0;
            List<String> failures = new ArrayList<>();
            try {
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"parity\""
                        + ",\"status\":\"running\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"started_elapsed_ms\":" + (start / 1_000_000L)
                        + "}");
                Pipeline.LoadInfo load = app.pipeline().ensureLoaded(config, message -> log(message));
                JSONObject parity = new JSONObject(Json.readAll(getAssets().open("cases/parity.json")));
                JSONArray cases = parity.getJSONArray("cases");
                for (int i = 0; i < cases.length(); i++) {
                    JSONObject item = cases.getJSONObject(i);
                    String caseId = item.getString("case_id");
                    try {
                        JSONObject tap = item.getJSONObject("tap");
                        Pipeline.CaseResult result = app.pipeline().process("parity", caseId,
                                item.getString("sentence"), tap.getInt("start_utf16"), tap.getInt("end_utf16"));
                        Json.appendLine(app.measurementsFile(), result.measurementJson(config.label, sessionId,
                                app.processSessionId(), app.pid()));
                        String expectedName = config == Config.A ? "a" : (config == Config.B_INT8 ? "b_int8" : "b_fp32");
                        JSONObject expected = item.getJSONObject(expectedName);
                        List<String> caseFailures = compareParity(item, expected, result, config);
                        if (caseFailures.isEmpty()) passed++;
                        else failures.add(caseId + ": " + String.join("; ", caseFailures));
                        Pipeline.Candidate decided = config == Config.A ? result.a : result.b;
                        JSONArray expectedPairs = expected.optJSONArray("pairs");
                        String actualPairs = decided == null || decided.pairs == null
                                ? "[]" : Pipeline.pairsJson(decided.pairs);
                        boolean pairsEqual = expectedPairs == null || expectedPairs.toString().equals(actualPairs);
                        Json.appendLine(app.resultsFile(), result.resultJson(config.label, sessionId)
                                .replaceFirst("\\}$", ",\"expected\":{\"name\":" + Json.quote(expectedName)
                                        + ",\"status\":" + Json.quote(expected.optString("status"))
                                        + ",\"target_en_span\":" + expected.opt("target_en_span")
                                        + ",\"primary_translation\":" + Json.quote(expected.isNull("primary_translation") ? null : expected.getString("primary_translation"))
                                        + "},\"parity_pass\":" + caseFailures.isEmpty()
                                        + ",\"parity_failures\":" + Json.quote(String.join("; ", caseFailures))
                                        + ",\"pairs_equal_informational\":" + pairsEqual + "}"));
                    } catch (Throwable caseError) {
                        String message = caseError.getClass().getSimpleName() + ": " + caseError.getMessage();
                        failures.add(caseId + ": HARNESS " + message);
                        try {
                            Json.appendLine(app.resultsFile(), "{\"phase\":\"parity\""
                                    + ",\"configuration\":" + Json.quote(config.label)
                                    + ",\"session_id\":" + Json.quote(sessionId)
                                    + ",\"case_id\":" + Json.quote(caseId)
                                    + ",\"status\":\"ERROR\""
                                    + ",\"harness_error\":" + Json.quote(message) + "}");
                        } catch (Exception ignored) {
                        }
                    }
                    if ((i + 1) % 4 == 0) log("Parity " + config.label + ": " + (i + 1) + "/" + cases.length());
                }
                Json.appendLine(app.sessionsFile(), "{"
                        + "\"phase\":\"parity\""
                        + ",\"status\":\"complete\""
                        + ",\"session_id\":" + Json.quote(sessionId)
                        + ",\"configuration\":" + Json.quote(config.label)
                        + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                        + ",\"pid\":" + app.pid()
                        + ",\"cases\":" + cases.length()
                        + ",\"passed\":" + passed
                        + ",\"failed\":" + (cases.length() - passed)
                        + ",\"failures\":" + Json.quote(String.join(" | ", failures))
                        + ",\"load\":" + load.toJson()
                        + ",\"model_assets_after\":" + app.assets().sizeJson()
                        + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                        + "}");
                log("Parity " + config.label + ": " + passed + "/" + cases.length() + " passed");
            } catch (Throwable error) {
                log("Parity " + config.label + " failed: " + error);
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"parity\""
                            + ",\"status\":\"error\""
                            + ",\"session_id\":" + Json.quote(sessionId)
                            + ",\"configuration\":" + Json.quote(config.label)
                            + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                            + ",\"pid\":" + app.pid()
                            + ",\"error\":" + Json.quote(error.getClass().getSimpleName() + ": " + error.getMessage())
                            + ",\"ended_elapsed_ms\":" + (SystemClock.elapsedRealtimeNanos() / 1_000_000L)
                            + "}");
                } catch (Exception ignored) {
                }
            } finally {
                setBusy(false);
                refreshOnUi();
            }
        });
    }

    private List<String> compareParity(JSONObject item, JSONObject expected, Pipeline.CaseResult result,
                                       Config config) {
        List<String> failures = new ArrayList<>();
        try {
            JSONObject expectedSelection = item.getJSONObject("selected_source_span");
            if (result.selection == null) {
                failures.add("missing selection");
            } else {
                if (result.selection.start != expectedSelection.getInt("start_utf16")
                        || result.selection.end != expectedSelection.getInt("end_utf16")
                        || !result.selection.surface.equals(expectedSelection.getString("surface"))) {
                    failures.add("selection");
                }
            }
            if (!item.getString("mt").equals(result.mt)) failures.add("mt");
            Pipeline.Candidate decided = config == Config.A ? result.a : result.b;
            if (decided == null) {
                failures.add("candidate_missing");
                return failures;
            }
            String expectedStatus = expected.getString("status");
            if (!expectedStatus.equals(decided.status)) failures.add("status");
            JSONObject expectedSpan = expected.optJSONObject("target_en_span");
            if (expectedSpan == null) {
                if (decided.span != null) failures.add("span_present");
            } else {
                if (decided.span == null
                        || decided.span.start != expectedSpan.getInt("start")
                        || decided.span.end != expectedSpan.getInt("end")
                        || !decided.span.surface.equals(expectedSpan.getString("surface"))) {
                    failures.add("span");
                }
            }
            String expectedPrimary = expected.isNull("primary_translation") ? null
                    : expected.getString("primary_translation");
            if (expectedPrimary == null && decided.primary != null) failures.add("primary");
            if (expectedPrimary != null && !expectedPrimary.equals(decided.primary)) failures.add("primary");
            String expectedReason = expected.isNull("abstention_reason") ? null
                    : expected.getString("abstention_reason");
            if (expectedReason == null && decided.reason != null) failures.add("reason");
            if (expectedReason != null && !expectedReason.equals(decided.reason)) failures.add("reason");
        } catch (Exception error) {
            failures.add("compare_error:" + error.getMessage());
        }
        return failures;
    }

    private void exportZip() {
        new AlertDialog.Builder(this)
                .setTitle("Export diagnostic ZIP")
                .setMessage("Choose a destination. The archive contains run.json, measurements.csv, "
                        + "results.jsonl, diagnostics.json and summary.json.")
                .setPositiveButton("Choose destination", (dialog, which) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/zip");
                    intent.putExtra(Intent.EXTRA_TITLE, "reader-huider-android-diagnostic.zip");
                    startActivityForResult(intent, 7001);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 7001 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            setBusy(true);
            log("Export: writing ZIP");
            executor.execute(() -> {
                try {
                    Export.writeZip(MainActivity.this, data.getData());
                    log("Export: complete");
                } catch (Throwable error) {
                    log("Export failed: " + error);
                } finally {
                    setBusy(false);
                }
            });
        }
        if (requestCode == 7002 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            runInputOnly(data.getData());
        }
    }

    private void confirmRestart() {
        new AlertDialog.Builder(this)
                .setTitle("Restart app process")
                .setMessage("Saved results stay in app storage. The process will be terminated; "
                        + "reopen Reader Huider Diagnostics for the next cold session. "
                        + "If the system blocks self-termination, use Android force-stop.")
                .setPositiveButton("Restart", (dialog, which) -> {
                    finishAffinity();
                    android.os.Process.killProcess(android.os.Process.myPid());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void refreshOnUi() {
        runOnUiThread(this::refreshStatus);
    }

    private TextView section(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(14);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setTextColor(Color.rgb(31, 92, 153));
        view.setPadding(0, dp(12), 0, dp(4));
        return view;
    }

    private Button button(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(12);
        return button;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(2), 0, dp(2));
        return row;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMargins(dp(3), 0, dp(3), 0);
        return params;
    }

    private LinearLayout.LayoutParams fullWidth() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(2), 0, dp(2));
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
