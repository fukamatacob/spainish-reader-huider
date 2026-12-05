package net.awkay.spanishreader.integration

/**
 * The experimental application class.
 *
 * <p>It extends the accepted [IntegrationApplication] and installs the
 * experimental provider. The manifest points at this class only in the
 * experimental build, so the ordinary app keeps using
 * [IntegrationApplication] unchanged.
 */
class AnchoredIntegrationApplication : IntegrationApplication() {
    override fun onCreate() {
        // Installed before the container starts its first lexical read.
        AnchoredStartup.install(this)
        super.onCreate()
    }
}
