package app.focustasks.core

import android.app.Application
import android.content.Context
import app.focustasks.core.notifications.Channels
import kotlinx.coroutines.launch

open class FocusTasksApp : Application() {
    /** Created on first use, because receivers and providers can run before [onCreate] ends. */
    val container: AppContainer by lazy { AppContainer(this, createOverrides()) }

    /** End-to-end tests return their own, see `androidTest/.../e2e/TestApp.kt`. */
    protected open fun createOverrides(): ContainerOverrides = ContainerOverrides()

    override fun onCreate() {
        super.onCreate()
        Channels.createAll(this)
        startWork()
    }

    /** Local tests switch this off, so the app's own container cannot touch the alarms of the one under test. */
    protected open fun startWork() {
        container.appScope.launch { container.onAppStart() }
    }
}

/** The container from any context: services, receivers, workers, widgets. */
val Context.appContainer: AppContainer get() = (applicationContext as FocusTasksApp).container
