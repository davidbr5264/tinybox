package com.example.tinybox

import android.app.Application
import android.content.Context
// Uncomment once :Bcore is added:
// import top.niunaijun.blackbox.BlackBoxCore
// import top.niunaijun.blackbox.app.configuration.ClientConfiguration

class App : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Install first: Bcore's attach hooks are the most likely startup crash, and a crash
        // there would otherwise never be recorded for the Diagnostic Log Viewer.
        CrashLogger.install(base)
        // Uncomment once :Bcore is added:
        /*
        BlackBoxCore.get().doAttachBaseContext(base, object : ClientConfiguration() {
            override fun getHostPackageName(): String = base.packageName
            override fun isEnableDaemonService(): Boolean = false // Lighter RAM footprint on Y6p
            override fun isHideXposed(): Boolean = true
            override fun isHideRoot(): Boolean = false
        })
        */
    }

    override fun onCreate() {
        super.onCreate()
        SandboxPrefs.warmUp(this)
        // Uncomment once :Bcore is added:
        // BlackBoxCore.get().doCreate()
    }
}
