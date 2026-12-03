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

    /**
     * Restores the production container after an isolated test run. Called before the
     * synthetic DB file is deleted so nothing keeps pointing at a removed database.
     */
    fun restoreProductionContainer() {
        val production = AppContainer(this)
        if (this::container.isInitialized) this.container.close()
        this.container = production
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
