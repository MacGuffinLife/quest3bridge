package com.example.bridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SessionControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()

        when (action) {
            ACTION_RESET_DPI -> {
                val bridge = BridgeHolder.bridge ?: return
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        bridge.resetDisplayDpi()
                    } finally {
                        pending.finish()
                    }
                }
            }

            ACTION_FORCE_STOP -> {
                val bridge = BridgeHolder.bridge
                if (bridge != null && packageName.isNotBlank()) {
                    val pending = goAsync()
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            bridge.forceStopAndRecover(packageName)
                        } finally {
                            pending.finish()
                        }
                    }
                }
                val launcherIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(launcherIntent)
            }
        }
    }

    companion object {
        const val ACTION_RESET_DPI = "com.example.questbridge.ACTION_RESET_DPI"
        const val ACTION_FORCE_STOP = "com.example.questbridge.ACTION_FORCE_STOP"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
    }
}

object BridgeHolder {
    @Volatile
    var bridge: ShizukuCompatBridge? = null

    fun getOrCreate(context: Context): ShizukuCompatBridge {
        return bridge ?: synchronized(this) {
            bridge ?: ShizukuCompatBridge(
                context = context.applicationContext,
                sessionControlManager = SessionControlManager(context.applicationContext),
            ).also { bridge = it }
        }
    }
}
