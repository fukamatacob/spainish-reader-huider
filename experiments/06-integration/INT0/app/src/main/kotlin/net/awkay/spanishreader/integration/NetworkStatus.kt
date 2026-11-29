package net.awkay.spanishreader.integration

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * A cheap preflight check so an explicit AI action fails immediately when the
 * device has no validated internet path. It never makes a request.
 *
 * A validated Wi-Fi network can still be unable to resolve or reach DeepSeek;
 * that is a separate failure and is presented as "Cannot reach DeepSeek".
 */
object NetworkStatus {
    data class Snapshot(
        val available: Boolean,
        val validated: Boolean,
        val wifi: Boolean,
        val cellular: Boolean,
        val ethernet: Boolean,
        val vpn: Boolean,
        val unknown: Boolean,
        val error: String? = null,
    ) {
        val hasValidatedInternet: Boolean
            get() = available && validated && !unknown

        fun forLog(): String =
            "available=$available validated=$validated wifi=$wifi cellular=$cellular " +
                "ethernet=$ethernet vpn=$vpn unknown=$unknown " +
                "error=${error ?: "none"}"
    }

    fun snapshot(context: Context): Snapshot = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching Snapshot(
                false, false, false, false, false, false, unknown = true,
                error = "ConnectivityManager unavailable",
            )
        val network = manager.activeNetwork
            ?: return@runCatching Snapshot(false, false, false, false, false, false, unknown = false)
        val capabilities = manager.getNetworkCapabilities(network)
            ?: return@runCatching Snapshot(false, false, false, false, false, false, unknown = false)
        Snapshot(
            available = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            cellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            ethernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            vpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            unknown = false,
        )
    }.getOrElse { error ->
        // Fail closed: an unknown platform/permission state must not produce an
        // HTTP attempt and a misleading Loading state. Keep a sanitized reason
        // for diagnostics; do not include user text.
        Snapshot(
            false, false, false, false, false, false, unknown = true,
            error = error::class.simpleName,
        )
    }

    fun hasValidatedInternet(context: Context): Boolean = snapshot(context).hasValidatedInternet
}
