package com.example

import android.app.Application
import com.example.app.AppContainer

class BlaakSeekApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Note: Firebase App Check is intentionally initialized in MainActivity.onCreate()
        // with the launch Intent so FIREBASE_APPCHECK_DEBUG_TOKEN is captured cleanly.
        container = AppContainer(this)
    }
}
