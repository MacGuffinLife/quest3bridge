package com.example.bridge

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import com.example.BuildConfig
import com.example.data.AppCompatProfile
import com.example.data.AspectPreset
import com.example.data.CompatStrategy
import com.example.data.InstalledAppEntry
import com.example.data.InstalledAppScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ShizukuEngineState {
    NOT_INSTALLED,
    NOT_RUNNING,
    UNAUTHORIZED,
    BINDING,
    READY,
}

data class BridgeCommandLog(
    val id: Long = System.nanoTime(),
    val timestamp: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
    val command: String,
    val result: String,
    val isSuccess: Boolean,
)

data class ActiveSessionInfo(
    val packageName: String,
    val displayName: String,
    val strategyLabel: String,
    val appliedDpi: Int,
    val aspectLabel: String,
    val launchedWithShizuku: Boolean,
    val startedAt: Long = System.currentTimeMillis(),
)

data class LaunchOutcome(
    val success: Boolean,
    val usedPrivilegedEngine: Boolean,
    val message: String,
)

class ShizukuCompatBridge(
    private val context: Context,
    private val sessionControlManager: SessionControlManager,
) {
    private val _engineState = MutableStateFlow(ShizukuEngineState.NOT_RUNNING)
    val engineState: StateFlow<ShizukuEngineState> = _engineState.asStateFlow()

    private val _serviceUid = MutableStateFlow<Int?>(null)
    val serviceUid: StateFlow<Int?> = _serviceUid.asStateFlow()

    private val _commandLogs = MutableStateFlow<List<BridgeCommandLog>>(emptyList())
    val commandLogs: StateFlow<List<BridgeCommandLog>> = _commandLogs.asStateFlow()

    private val _activeSession = MutableStateFlow<ActiveSessionInfo?>(null)
    val activeSession: StateFlow<ActiveSessionInfo?> = _activeSession.asStateFlow()

    @Volatile
    private var shellService: IShizukuShellService? = null

    private var listenersRegistered = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, ShizukuUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("compat_bridge")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val userServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val bound = IShizukuShellService.Stub.asInterface(service)
            shellService = bound
            val uid = runCatching { bound?.uid }.getOrNull()
            _serviceUid.value = uid
            _engineState.value = ShizukuEngineState.READY
            appendLog(
                command = "bindUserService(ShizukuUserService)",
                result = "Connected (UID=${uid ?: 2000})",
                isSuccess = true,
            )
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            _serviceUid.value = null
            refreshStatus()
            appendLog(
                command = "ShizukuUserService",
                result = "Disconnected",
                isSuccess = false,
            )
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        _serviceUid.value = null
        _engineState.value = ShizukuEngineState.NOT_RUNNING
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                appendLog("shizuku.requestPermission", "GRANTED", true)
                bindUserService()
            } else {
                _engineState.value = ShizukuEngineState.UNAUTHORIZED
                appendLog("shizuku.requestPermission", "DENIED", false)
            }
        }
    }

    fun startObserving() {
        if (listenersRegistered) {
            refreshStatus()
            return
        }
        listenersRegistered = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshStatus()
    }

    fun stopObserving() {
        if (!listenersRegistered) return
        listenersRegistered = false
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            if (shellService != null) {
                Shizuku.unbindUserService(userServiceArgs, userServiceConnection, true)
            }
        }
        shellService = null
    }

    fun refreshStatus() {
        val shizukuInstalled = isShizukuAppInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

        if (!binderAlive) {
            shellService = null
            _serviceUid.value = null
            _engineState.value = if (shizukuInstalled) {
                ShizukuEngineState.NOT_RUNNING
            } else {
                ShizukuEngineState.NOT_INSTALLED
            }
            return
        }

        val permissionGranted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        if (!permissionGranted) {
            _engineState.value = ShizukuEngineState.UNAUTHORIZED
            return
        }

        if (shellService != null) {
            _engineState.value = ShizukuEngineState.READY
        } else {
            bindUserService()
        }
    }

    fun requestPermission() {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            appendLog(
                command = "shizuku.pingBinder",
                result = "Shizuku 服务未运行，请在 Quest 3 中开启无线调试并启动 Shizuku",
                isSuccess = false,
            )
            refreshStatus()
            return
        }
        runCatching {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindUserService()
            } else {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
        }.onFailure { err ->
            appendLog("shizuku.requestPermission", "ERROR: ${err.message}", false)
        }
    }

    private fun bindUserService() {
        _engineState.value = ShizukuEngineState.BINDING
        runCatching {
            Shizuku.bindUserService(userServiceArgs, userServiceConnection)
        }.onFailure { err ->
            _engineState.value = ShizukuEngineState.UNAUTHORIZED
            appendLog("bindUserService", "FAILED: ${err.message}", false)
        }
    }

    suspend fun launchWrappedApp(
        entry: InstalledAppEntry,
        profile: AppCompatProfile,
    ): LaunchOutcome = withContext(Dispatchers.IO) {
        val canUseShizuku = _engineState.value == ShizukuEngineState.READY &&
            shellService != null &&
            profile.strategy != CompatStrategy.LOSSLESS_PANEL

        var usedPrivileged = false

        if (canUseShizuku) {
            usedPrivileged = true
            // 1. Pre-grant whitelisted permissions / appops
            if (profile.autoGrantPermissions) {
                profile.permissionList.forEach { perm ->
                    if (perm.startsWith("android.permission.")) {
                        execPrivileged(arrayOf("pm", "grant", entry.packageName, perm))
                    } else {
                        execPrivileged(arrayOf("appops", "set", entry.packageName, perm, "allow"))
                    }
                }
            }

            // 2. Keep alive standby bucket
            if (profile.enableKeepAlive) {
                execPrivileged(arrayOf("am", "set-standby-bucket", entry.packageName, "active"))
            }

            // 3. Per-app DPI override
            if (profile.customDpi in 160..640) {
                execPrivileged(arrayOf("wm", "density", profile.customDpi.toString()))
            }

            // 4. Launch in freeform windowingMode 5 if enabled
            if (profile.forceFreeformWindow) {
                val componentStr = "${entry.launchComponent.packageName}/${entry.launchComponent.className}"
                val startRes = execPrivileged(
                    arrayOf("am", "start", "--windowingMode", "5", "-n", componentStr),
                )
                if (!startRes.startsWith("ERROR") && !startRes.startsWith("DENIED") && !startRes.startsWith("EXIT")) {
                    registerActiveSession(entry, profile, launchedWithShizuku = true)
                    return@withContext LaunchOutcome(
                        success = true,
                        usedPrivilegedEngine = true,
                        message = "已通过 Shizuku UID 2000 自由窗口封装启动 ${entry.label}",
                    )
                }
            }
        }

        // Layer 1 Fallback: Standard 2D Panel launch with ActivityOptions.setLaunchBounds
        val fallbackResult = withContext(Dispatchers.Main) {
            launchViaPanelWrapper(entry, profile)
        }

        if (fallbackResult.isSuccess) {
            registerActiveSession(entry, profile, launchedWithShizuku = usedPrivileged)
            LaunchOutcome(
                success = true,
                usedPrivilegedEngine = usedPrivileged,
                message = if (usedPrivileged) {
                    "已注入 Shizuku 兼容参数并通过窗口边界启动 ${entry.label}"
                } else {
                    "已通过方案一（窗口套壳 · ${profile.aspectPreset.ratioText}）无损启动 ${entry.label}"
                },
            )
        } else {
            LaunchOutcome(
                success = false,
                usedPrivilegedEngine = false,
                message = "启动失败：${fallbackResult.exceptionOrNull()?.localizedMessage ?: "未找到入口 Activity"}",
            )
        }
    }

    private fun launchViaPanelWrapper(
        entry: InstalledAppEntry,
        profile: AppCompatProfile,
    ): Result<Unit> = runCatching {
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = entry.launchComponent
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        }

        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val bounds = computeLaunchBounds(profile.aspectPreset)
            options.setLaunchBounds(bounds)
        }

        context.startActivity(launchIntent, options.toBundle())
        appendLog(
            command = "ActivityOptions.setLaunchBounds(${profile.aspectPreset.ratioText}) -> ${entry.packageName}",
            result = "Launched via Layer-1 Panel Wrapper",
            isSuccess = true,
        )
    }

    private fun computeLaunchBounds(preset: AspectPreset): Rect {
        val metrics = context.resources.displayMetrics
        val density = metrics.density.coerceAtLeast(1f)
        val screenW = metrics.widthPixels.coerceAtLeast(720)
        val screenH = metrics.heightPixels.coerceAtLeast(720)

        val desiredW = (preset.widthDp * density).toInt().coerceAtMost((screenW * 0.92f).toInt())
        val desiredH = (preset.heightDp * density).toInt().coerceAtMost((screenH * 0.90f).toInt())

        val left = ((screenW - desiredW) / 2).coerceAtLeast(0)
        val top = ((screenH - desiredH) / 2).coerceAtLeast(0)
        return Rect(left, top, left + desiredW, top + desiredH)
    }

    private fun registerActiveSession(
        entry: InstalledAppEntry,
        profile: AppCompatProfile,
        launchedWithShizuku: Boolean,
    ) {
        val session = ActiveSessionInfo(
            packageName = entry.packageName,
            displayName = entry.label,
            strategyLabel = profile.strategy.shortBadge,
            appliedDpi = profile.customDpi,
            aspectLabel = profile.aspectPreset.ratioText,
            launchedWithShizuku = launchedWithShizuku,
        )
        _activeSession.value = session
        if (profile.enableSessionControl) {
            sessionControlManager.showSessionNotification(session)
        }
    }

    suspend fun resetDisplayDpi(): String = withContext(Dispatchers.IO) {
        if (_engineState.value == ShizukuEngineState.READY && shellService != null) {
            execPrivileged(arrayOf("wm", "density", "reset"))
        } else {
            val msg = "Shizuku 未就绪，可通过 ADB 执行：adb shell wm density reset"
            appendLog("wm density reset", msg, false)
            msg
        }
    }

    suspend fun forceStopAndRecover(packageName: String): String = withContext(Dispatchers.IO) {
        sessionControlManager.dismissSessionNotification()
        if (_activeSession.value?.packageName == packageName) {
            _activeSession.value = null
        }

        if (_engineState.value == ShizukuEngineState.READY && shellService != null) {
            val stopRes = execPrivileged(arrayOf("am", "force-stop", packageName))
            execPrivileged(arrayOf("wm", "density", "reset"))
            "已强退 $packageName 并重置 DPI（$stopRes）"
        } else {
            withContext(Dispatchers.Main) {
                openAppDetailsFallback(packageName)
            }
            appendLog(
                command = "fallback.openAppDetails($packageName)",
                result = "Shizuku 未激活，已跳转应用详情页执行强行停止",
                isSuccess = true,
            )
            "Shizuku 未激活，已打开系统应用详情页以便强行停止"
        }
    }

    fun dismissActiveSession() {
        _activeSession.value = null
        sessionControlManager.dismissSessionNotification()
    }

    private fun openAppDetailsFallback(packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private fun execPrivileged(args: Array<String>): String {
        val service = shellService ?: return "ERROR: service not bound"
        val res = runCatching {
            service.execWhitelistedCommand(args)
        }.getOrElse { err ->
            "ERROR: ${err.message}"
        }
        val ok = !res.startsWith("ERROR") && !res.startsWith("DENIED") && !res.startsWith("EXIT")
        appendLog(args.joinToString(" "), res, ok)
        return res
    }

    fun buildAdbCommandScript(profile: AppCompatProfile, component: ComponentName?): String {
        val lines = mutableListOf<String>()
        if (profile.autoGrantPermissions) {
            profile.permissionList.forEach { perm ->
                if (perm.startsWith("android.permission.")) {
                    lines += "adb shell pm grant ${profile.packageName} $perm"
                } else {
                    lines += "adb shell appops set ${profile.packageName} $perm allow"
                }
            }
        }
        if (profile.enableKeepAlive) {
            lines += "adb shell am set-standby-bucket ${profile.packageName} active"
        }
        if (profile.customDpi in 160..640) {
            lines += "adb shell wm density ${profile.customDpi}"
        }
        if (component != null) {
            val compStr = "${component.packageName}/${component.className}"
            if (profile.forceFreeformWindow) {
                lines += "adb shell am start --windowingMode 5 -n $compStr"
            } else {
                lines += "adb shell am start -n $compStr"
            }
        }
        lines += "# 退出恢复默认 DPI："
        lines += "adb shell am force-stop ${profile.packageName} && adb shell wm density reset"
        return lines.joinToString("\n")
    }

    private fun isShizukuAppInstalled(): Boolean {
        val pm = context.packageManager
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    InstalledAppScanner.SHIZUKU_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(InstalledAppScanner.SHIZUKU_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    private fun appendLog(command: String, result: String, isSuccess: Boolean) {
        val entry = BridgeCommandLog(command = command, result = result, isSuccess = isSuccess)
        _commandLogs.update { existing -> (listOf(entry) + existing).take(40) }
    }

    companion object {
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 2001
    }
}
