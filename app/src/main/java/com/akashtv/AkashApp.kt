package com.akashtv

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.akashtv.data.sync.ForegroundRefresh

class AkashApp : Application(), Configuration.Provider {
    lateinit var graph: AppGraph
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(Log.WARN).build()

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        com.akashtv.ui.images.Images.install(this, graph)
        graph.sync.schedule(this)
        // The staleness check runs each time the app comes to the front, the first start included.
        ProcessLifecycleOwner.get().lifecycle.addObserver(ForegroundRefresh { graph.sync.onForeground() })
    }
}

val Context.graph: AppGraph get() = (applicationContext as AkashApp).graph
