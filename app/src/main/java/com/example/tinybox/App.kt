package com.example.tinybox

import android.app.Application
import android.content.Context
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.app.configuration.ClientConfiguration

/**
 * This class is instantiated in EVERY process of the app: the main UI process, the engine's
 * service process, and one process per running sandboxed app. [BlackBoxCore] works out which one
 * it is, so keep UI-only work behind [BlackBoxCore.isMainProcess].
 */
class App : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Install first: the engine's attach hooks are the most likely startup crash, and a crash
        // there would otherwise never be recorded for the Diagnostic Log Viewer.
        CrashLogger.install(base)
        BlackBoxCore.get().doAttachBaseContext(base, object : ClientConfiguration() {
            override fun getHostPackageName(): String = base.packageName

            // Lighter RAM footprint on a 2-3 GB phone. Trade-off: sandboxed apps stop receiving
            // pushes soon after they leave the foreground; enable this if background delivery matters.
            override fun isEnableDaemonService(): Boolean = false
            override fun isHideRoot(): Boolean = false

            // Never upload logs anywhere (the engine's default pointed at a third-party chat).
            override fun getLogSenderChatId(): String? = null
        })
    }

    override fun onCreate() {
        super.onCreate()
        if (BlackBoxCore.get().isMainProcess) SandboxPrefs.warmUp(this)
        BlackBoxCore.get().doCreate()
    }
}
