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
        // A cold start is the only time the launch intent is adopted. After a configuration
        // change or a system recreation Android re-delivers the same launch intent; the
        // ViewModel already holds the draft/request, so replaying it would be a duplicate
        // delivery. Nothing about the shared text is stored in a Bundle or SavedState.
        if (savedInstanceState == null) {
            dispatchShare(intent)
        }
        setContent {
            ReaderHuiderApp(appViewModel)
        }
    }

    override fun onPause() {
        (application as IntegrationApplication).container.pausePronunciation()
        super.onPause()
    }

    override fun onStop() {
        (application as IntegrationApplication).container.releasePronunciation()
        super.onStop()
    }

    /**
     * Delivered by the system for a warm `singleTask` launch from another task.
     *
     * Kept public only so instrumentation can exercise the real framework entry point;
     * production behaviour is the standard Activity override. [setIntent] records the new
     * intent so the Activity observes the current one; delivery itself is still one-shot
     * per intent object and per Activity instance.
     */
    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchShare(intent)
    }

    /**
     * Reads one `ACTION_SEND text/plain` intent and hands it to the same ViewModel.
     *
     * Action and MIME are checked before the untrusted `EXTRA_TEXT` is even decoded; no
     * stream, ClipData, URI or other extra is read. A malformed extra is rejected with an
     * actionable message instead of crashing. An intent object is delivered at most once
     * per Activity instance so a repeated framework callback cannot duplicate it.
     */
    private fun dispatchShare(intent: Intent?) {
        if (intent == null || intent === deliveredShare) return
        if (intent.action != ACTION_SEND) return
        if (!isPlainText(intent.type)) return
        val parsed = try {
            parseSharedText(
                action = intent.action,
                type = intent.type,
                extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
            )
        } catch (error: RuntimeException) {
            // A hostile or broken sender can still produce a value the platform cannot
            // unmarshal; it is refused as untrusted content, never propagated as a crash.
            ShareTextParse.Rejected("The shared item could not be read.")
        }
        if (parsed is ShareTextParse.Ignored) return
        deliveredShare = intent
        appViewModel.onShareText(parsed)
    }

    private fun isPlainText(type: String?): Boolean =
        type?.substringBefore(';')?.trim().equals("text/plain", ignoreCase = true)

    private companion object {
        const val ACTION_SEND = "android.intent.action.SEND"
    }
}
