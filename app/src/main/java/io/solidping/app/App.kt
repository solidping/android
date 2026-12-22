package io.solidping.app

import android.app.Application
import io.solidping.app.push.Channels
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Channels.create(this)
    }

    companion object {
        const val TAG = "SolidPing"

        /** For the one-off API calls of a screen or a button; the rest runs in WorkManager. */
        val background: ExecutorService = Executors.newCachedThreadPool()
    }
}
