package io.github.seanlmccullough.localwearable

import android.app.Application
import io.github.seanlmccullough.localwearable.ble.RingConnector
import io.github.seanlmccullough.localwearable.data.WearableDatabase
import io.github.seanlmccullough.localwearable.debug.EventLog

class WearableApp : Application() {
    val dao by lazy { WearableDatabase.open(this).dao() }
    val log by lazy { EventLog(filesDir) }
    val connector by lazy { RingConnector(this, log::add) }

    override fun onCreate() {
        super.onCreate()
        val crash = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            log.add("Crash on ${thread.name}: ${error.stackTraceToString()}")
            crash?.uncaughtException(thread, error)
        }
    }
}
