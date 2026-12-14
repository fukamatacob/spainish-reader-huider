package net.awkay.spanishreader.integration

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Local route information. Android validation probes do not test the provider endpoint. */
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

        /** Only known lack of an internet-capable route rules out an explicit request. */
        val canAttemptInternet: Boolean
            get() = available || unknown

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
            ?: return@runCatching Snapshot(false, false, false, false, false, false, unknown = true)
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
        // An unavailable capability probe is not evidence that the route is down.
        Snapshot(
            false, false, false, false, false, false, unknown = true,
            error = error::class.simpleName,
        )
    }

    fun canAttemptInternet(context: Context): Boolean = snapshot(context).canAttemptInternet
}
