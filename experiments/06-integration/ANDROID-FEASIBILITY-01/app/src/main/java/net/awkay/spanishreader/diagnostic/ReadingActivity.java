package net.awkay.spanishreader.diagnostic;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ReadingActivity extends Activity {
    private static final long SESSION_MS = 10 * 60 * 1000L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Metrics.FrameMonitor frameMonitor = new Metrics.FrameMonitor();
    private final List<Tokenizer.Token> tokens = new ArrayList<>();

    private DiagnosticApp app;
    private Config config;
    private String sessionId;
    private String text;
    private TextView readingView;
    private TextView statusView;
    private TextView resultView;
    private TextView countdownView;
    private ScrollView readingScroll;
    private long sessionStartNanos;
    private long sessionStartElapsedMs;
    private volatile boolean ended = false;
    private volatile boolean started = false;
    private volatile int selectedIndex = -1;
    private int tapCount = 0;
    private int errorCount = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = DiagnosticApp.get();
        config = Config.fromLabel(getIntent().getStringExtra("configuration"));
        sessionId = "reading-" + config.label + "-" + UUID.randomUUID();
        app.markReadingActive(sessionId);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildUi());
        try (InputStream in = getAssets().open("cases/reading.txt")) {
            text = Json.readAll(in).trim();
        } catch (Exception error) {
            text = "No se pudo cargar el texto de lectura.";
        }
        tokens.addAll(Tokenizer.tokenize(text));
        renderReadingText();
        startSession();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(250, 249, 246));
        root.setPadding(dp(16), dp(14), dp(16), dp(10));

        TextView title = new TextView(this);
        title.setText("Reading session — " + config.label);
        title.setTextSize(18);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.rgb(28, 48, 66));
        root.addView(title);

        statusView = new TextView(this);
        statusView.setTextSize(12);
        statusView.setTextColor(Color.rgb(70, 78, 88));
        statusView.setPadding(0, dp(4), 0, dp(6));
        root.addView(statusView);

        readingScroll = new ScrollView(this);
        readingView = new TextView(this);
        readingView.setTextSize(19);
        readingView.setLineSpacing(dp(5), 1.0f);
        readingView.setTextColor(Color.rgb(24, 30, 36));
        readingView.setPadding(0, dp(8), 0, dp(20));
        readingView.setHighlightColor(Color.TRANSPARENT);
        readingView.setOnTouchListener(new ReadingTouchListener());
        readingScroll.addView(readingView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(readingScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        resultView = new TextView(this);
        resultView.setTextSize(13);
        resultView.setTextColor(Color.rgb(20, 52, 80));
        resultView.setBackgroundColor(Color.rgb(234, 241, 247));
        resultView.setPadding(dp(10), dp(8), dp(10), dp(8));
        resultView.setText("Tap any word to translate it.");
        resultView.setMaxLines(7);
        resultView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        resultView.setTextIsSelectable(true);
        root.addView(resultView);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, dp(6), 0, 0);
        countdownView = new TextView(this);
        countdownView.setTextSize(12);
        countdownView.setTextColor(Color.rgb(70, 78, 88));
        bottom.addView(countdownView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button stop = new Button(this);
        stop.setText("Stop & save");
        stop.setAllCaps(false);
        stop.setTextSize(11);
        stop.setOnClickListener(v -> endSession("stopped_early"));
        bottom.addView(stop);
        root.addView(bottom);
        return root;
    }

    private void renderReadingText() {
        SpannableString span = new SpannableString(text);
        if (selectedIndex >= 0) {
            Tokenizer.Token token = tokens.get(selectedIndex);
            span.setSpan(new BackgroundColorSpan(Color.rgb(255, 226, 143)),
                    token.start, token.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        readingView.setText(span);
    }

    /** Resolves a tap to the nearest frozen word token; drag scrolls the text. */
    private final class ReadingTouchListener implements View.OnTouchListener {
        private float downX;
        private float downY;
        private float lastY;
        private long downTime;
        private boolean dragging;
        private final int slop = ViewConfiguration.get(ReadingActivity.this).getScaledTouchSlop();

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    lastY = downY;
                    downTime = SystemClock.elapsedRealtime();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && Math.abs(event.getY() - downY) > slop) dragging = true;
                    if (dragging) {
                        readingScroll.scrollBy(0, (int) (lastY - event.getY()));
                        lastY = event.getY();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!dragging && SystemClock.elapsedRealtime() - downTime < 600) {
                        int index = tokenAt((int) event.getX(), (int) event.getY());
                        if (index >= 0) onWordTapped(index);
                    }
                    return true;
                default:
                    return false;
            }
        }

        private int tokenAt(int x, int y) {
            Layout layout = readingView.getLayout();
            if (layout == null) return -1;
            int localX = Math.max(0, x - readingView.getTotalPaddingLeft());
            int localY = Math.max(0, y - readingView.getTotalPaddingTop());
            int line = layout.getLineForVertical(localY);
            int offset = layout.getOffsetForHorizontal(line, localX);
            if (offset < 0) offset = 0;
            if (offset > text.length()) offset = text.length();
            for (Tokenizer.Token token : tokens) {
                if (offset >= token.start && offset < token.end) return token.index;
            }
            int best = -1;
            int distance = Integer.MAX_VALUE;
            for (Tokenizer.Token token : tokens) {
                int value = offset < token.start ? token.start - offset
                        : (offset >= token.end ? offset - token.end + 1 : 0);
                if (value < distance) {
                    distance = value;
                    best = token.index;
                }
            }
            return best;
        }
    }

    private void onWordTapped(int index) {
        if (ended) return;
        Tokenizer.Token token = tokens.get(index);
        selectedIndex = index;
        renderReadingText();
        resultView.setText("Selected: «" + token.surface + "»\nTranslating…");
        Sentence sentence = sentenceAround(token.start, token.end);
        int localStart = token.start - sentence.start;
        int localEnd = token.end - sentence.start;
        long tapNanos = SystemClock.elapsedRealtimeNanos();
        executor.execute(() -> {
            Pipeline.CaseResult result = app.pipeline().process("reading", "READ-" + token.index,
                    sentence.text, localStart, localEnd);
            long latency = (SystemClock.elapsedRealtimeNanos() - tapNanos) / 1_000_000L;
            tapCount++;
            // R04: the reading counters follow the candidate this configuration is
            // evaluated on, not the top-level status.
            Pipeline.Candidate evaluated = Pipeline.selectedCandidate(config, result);
            if (evaluated == null || "ERROR".equals(evaluated.status)) errorCount++;
            try {
                Json.appendLine(app.measurementsFile(), result.measurementJson(config.label, sessionId,
                        app.processSessionId(), app.pid()));
                Json.appendLine(app.resultsFile(), result.resultJson(config.label, sessionId));
            } catch (Exception ignored) {
            }
            runOnUiThread(() -> {
                if (ended) return;
                // R04: display the candidate this configuration is evaluated on.
                Pipeline.Candidate candidate = Pipeline.selectedCandidate(config, result);
                String mt = result.mt == null ? "unavailable" : result.mt;
                if (mt.length() > 180) mt = mt.substring(0, 180) + "…";
                String out = "Selected: «" + token.surface + "»\n"
                        + "MT: " + mt + "\n";
                if (candidate != null && "OK".equals(candidate.status) && candidate.span != null) {
                    out += "Result: «" + candidate.span.surface + "»";
                } else if (candidate != null && "ABSTAIN".equals(candidate.status)) {
                    out += "Abstain: " + candidate.reason;
                } else {
                    out += "Error: " + (result.error == null ? "unavailable" : result.error);
                }
                out += "\nTap-to-result: " + latency + " ms";
                resultView.setText(out);
            });
        });
    }

    private static final class Sentence {
        final String text;
        final int start;

        Sentence(String text, int start) {
            this.text = text;
            this.start = start;
        }
    }

    private Sentence sentenceAround(int start, int end) {
        int left = start;
        while (left > 0) {
            char c = text.charAt(left - 1);
            if (c == '\n' || c == '\r') break;
            if (c == '.' || c == '?' || c == '!') break;
            left--;
        }
        while (left < start && Character.isWhitespace(text.charAt(left))) left++;
        int right = end;
        while (right < text.length()) {
            char c = text.charAt(right);
            if (c == '\n' || c == '\r') break;
            right++;
            if (c == '.' || c == '?' || c == '!') break;
        }
        while (right > end && Character.isWhitespace(text.charAt(right - 1))) right--;
        if (left >= right) return new Sentence(text.substring(start, end), start);
        return new Sentence(text.substring(left, right), left);
    }

    private void startSession() {
        statusView.setText("Loading " + config.label + " model…");
        long loadStart = SystemClock.elapsedRealtimeNanos();
        executor.execute(() -> {
            try {
                Pipeline.LoadInfo info = app.pipeline().ensureLoaded(config, message -> runOnUiThread(
                        () -> statusView.setText(message)));
                sessionStartNanos = SystemClock.elapsedRealtimeNanos();
                sessionStartElapsedMs = sessionStartNanos / 1_000_000L;
                started = true;
                long loadMs = (sessionStartNanos - loadStart) / 1_000_000L;
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"reading\""
                            + ",\"status\":\"running\""
                            + ",\"session_id\":" + Json.quote(sessionId)
                            + ",\"configuration\":" + Json.quote(config.label)
                            + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                            + ",\"pid\":" + app.pid()
                            + ",\"load_ms\":" + loadMs
                            + ",\"load\":" + info.toJson()
                            + ",\"started_elapsed_ms\":" + sessionStartElapsedMs
                            + ",\"reading_text_sha256\":" + Json.quote(Json.sha256(text))
                            + "}");
                } catch (Exception ignored) {
                }
                runOnUiThread(() -> {
                    statusView.setText("Ten-minute session active. Tap words while inference runs. "
                            + "Model load " + loadMs + " ms.");
                    frameMonitor.start();
                    handler.postDelayed(memoryRunnable, 5000);
                    handler.postDelayed(endRunnable, SESSION_MS);
                    updateCountdown();
                });
            } catch (Throwable error) {
                errorCount++;
                try {
                    Json.appendLine(app.sessionsFile(), "{"
                            + "\"phase\":\"reading\""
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
                app.markReadingFinished(sessionId);
                runOnUiThread(() -> {
                    statusView.setText("Reading session could not start: " + error);
                    resultView.setText("Model load failed.");
                });
            }
        });
    }

    private final Runnable memoryRunnable = new Runnable() {
        @Override
        public void run() {
            if (ended) return;
            try {
                Json.appendLine(app.diagnosticsFile(), Metrics.sampleJson(ReadingActivity.this, "reading"));
            } catch (Exception ignored) {
            }
            handler.postDelayed(this, 5000);
        }
    };

    private final Runnable endRunnable = () -> endSession("complete");

    private void updateCountdown() {
        if (ended) return;
        long elapsed = (SystemClock.elapsedRealtimeNanos() - sessionStartNanos) / 1_000_000L;
        long remaining = Math.max(0, SESSION_MS - elapsed);
        long seconds = remaining / 1000;
        countdownView.setText(String.format(java.util.Locale.ROOT, "%02d:%02d remaining", seconds / 60, seconds % 60));
        handler.postDelayed(this::updateCountdown, 1000);
    }

    private void endSession(String reason) {
        if (ended) return;
        ended = true;
        handler.removeCallbacks(endRunnable);
        handler.removeCallbacks(memoryRunnable);
        frameMonitor.stop();
        long endNanos = SystemClock.elapsedRealtimeNanos();
        long elapsed = started ? (endNanos - sessionStartNanos) / 1_000_000L : -1;
        String frameStats = frameMonitor.statsJson();
        try {
            Json.appendLine(app.diagnosticsFile(), "{"
                    + "\"phase\":\"reading\""
                    + ",\"tag\":\"end\""
                    + ",\"session_id\":" + Json.quote(sessionId)
                    + ",\"configuration\":" + Json.quote(config.label)
                    + ",\"memory\":" + Metrics.sampleJson(this, "reading-end")
                    + ",\"frame_stats\":" + frameStats
                    + "}");
            Json.appendLine(app.sessionsFile(), "{"
                    + "\"phase\":\"reading\""
                    + ",\"status\":" + Json.quote(reason)
                    + ",\"session_id\":" + Json.quote(sessionId)
                    + ",\"configuration\":" + Json.quote(config.label)
                    + ",\"process_session_id\":" + Json.quote(app.processSessionId())
                    + ",\"pid\":" + app.pid()
                    + ",\"elapsed_ms\":" + elapsed
                    + ",\"taps\":" + tapCount
                    + ",\"errors\":" + errorCount
                    + ",\"frame_stats\":" + frameStats
                    + ",\"model_assets_after\":" + app.assets().sizeJson()
                    + ",\"ended_elapsed_ms\":" + (endNanos / 1_000_000L)
                    + "}");
        } catch (Exception ignored) {
        }
        app.incrementReadingRun(config);
        app.markReadingFinished(sessionId);
        statusView.setText("Session saved (" + reason + "). Taps: " + tapCount + ".");
        resultView.setText("Session complete. You can export the ZIP from the main screen.");
    }

    @Override
    public void onBackPressed() {
        endSession("interrupted_by_user");
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (!ended) endSession("interrupted_by_destroy");
        executor.shutdown();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
