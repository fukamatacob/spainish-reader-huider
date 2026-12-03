package net.awkay.spanishreader.integration

import android.app.Application

class IntegrationApplication : Application() {
    lateinit var container: AppContainer
        private set

    /**
     * Test-only seam: instrumentation replaces the container with one bound to an
     * isolated DB file before the activity composes. Production never calls it.
     */
    fun installTestContainer(container: AppContainer) {
        if (this::container.isInitialized) this.container.close()
        this.container = container
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        container.close()
        super.onTerminate()
    }
}
