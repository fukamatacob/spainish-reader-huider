package net.awkay.spanishreader.integration

import android.app.Application

open class IntegrationApplication : Application() {
    lateinit var container: AppContainer
        private set

    /**
     * Test-only seam for the one-shot startup resume.
     *
     * It lives on the Application because `by viewModels()` requires the ViewModel to be
     * constructed with the Application alone, and an instrumentation test must install
     * the hook before that constructor starts its first Library read. Production never
     * assigns a hook, so the startup path is unchanged outside tests.
     */
    val startupResumeSeams = StartupResumeTestSeams()

    /**
     * Test-only seam: an explicit Activity Result registry for the one file picker.
     *
     * Production leaves it null and the composition registers the picker on the real
     * Activity registry. Instrumentation installs a recording registry so the *actual*
     * registered callback can be dispatched through the framework path, including across
     * an Activity recreation, instead of calling the ViewModel directly.
     */
    @Volatile
    var filePickerRegistryForTest: androidx.activity.result.ActivityResultRegistry? = null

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

    /**
     * Optional startup hook for an experimental source set.
     *
     * <p>The ordinary build leaves it unset, so the accepted startup path is
     * unchanged. The experimental entry point sets it once before [onCreate] and
     * installs its provider there; this is the only product hook.
     */
    @Volatile
    var experimentalStartup: ((Application) -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        experimentalStartup?.invoke(this)
    }

    override fun onTerminate() {
        container.close()
        super.onTerminate()
    }
}
