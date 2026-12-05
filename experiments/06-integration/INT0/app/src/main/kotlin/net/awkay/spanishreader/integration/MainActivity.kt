package net.awkay.spanishreader.integration

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val appViewModel: AppViewModel by viewModels()

    /** The exact intent object already delivered in this Activity instance. */
    private var deliveredShare: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A cold start is the only time the launch intent may be adopted. After a
        // configuration change or a system recreation Android re-delivers the same launch
        // intent; the ViewModel already holds the draft/request, so replaying it would be
        // a duplicate delivery. Nothing about the shared text is stored in a Bundle or
        // SavedState, and the Activity never rewrites its own intent.
        if (savedInstanceState == null) {
            dispatchShare(intent)
        }
        setContent {
            ReaderHuiderApp(appViewModel)
        }
    }

    /**
     * Delivered by the system for a warm `singleTask` launch from another task.
     *
     * Kept public only so instrumentation can exercise the real framework entry point;
     * production behaviour is the standard Activity override.
     */
    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchShare(intent)
    }

    /**
     * Reads one `ACTION_SEND text/plain` intent and hands it to the same ViewModel.
     *
     * Everything but action, MIME and `EXTRA_TEXT` is ignored by [parseSharedText]: no
     * stream, ClipData, URI or extra is read here. An intent object is delivered at most
     * once per Activity instance so a repeated framework callback cannot duplicate it.
     */
    private fun dispatchShare(intent: Intent?) {
        if (intent == null || intent === deliveredShare) return
        val parsed = parseSharedText(
            action = intent.action,
            type = intent.type,
            extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
        )
        // A launcher intent must not be consumed; only a real Share result is delivered.
        if (parsed is ShareTextParse.Ignored) return
        deliveredShare = intent
        appViewModel.onShareText(parsed)
    }
}
