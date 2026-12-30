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
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import com.example.data.AppCompatProfile
import com.example.data.AspectPreset
import com.example.data.CompatStrategy
import com.example.data.InstalledAppEntry
import com.example.data.InstalledAppScanner
import com.example.data.PreLaunchCleanMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

@Immutable
data class BridgeCommandLog(
    val id: Long = System.nanoTime(),
    val timestamp: String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
    val command: String,
    val result: String,
    val isSuccess: Boolean,
)

@Immutable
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

/**
 * Unified compatibility bridge supporting:
 * 1) Built-in StandaloneAdbEngine (Scheme 4 — 100% self-contained, zero Shizuku needed)
 * 2) Optional external Shizuku AIDL UserService (Scheme 2)
 * 3) Graceful zero-privilege Layer-1 Panel Wrapper fallback (Scheme 1)
 */
class ShizukuCompatBridge(
    private val context: Context,
    private val sessionControlManager: SessionControlManager,
) {
    val standaloneEngine = StandaloneAdbEngine(context)
    val standaloneStatus: StateFlow<StandaloneEngineStatus> = standaloneEngine.status

    private val _engineState = MutableStateFlow(ShizukuEngineState.NOT_RUNNING)
    val engineState: StateFlow<ShizukuEngineState> = _engineState.asStateFlow()

    private val _serviceUid = MutableStateFlow<Int?>(null)
    val serviceUid: StateFlow<Int?> = _serviceUid.asStateFlow()

    private val _commandLogs = MutableStateFlow<List<BridgeCommandLog>>(emptyList())
    val commandLogs: StateFlow<List<BridgeCommandLog>> = _commandLogs.asStateFlow()

    private val _activeSession = MutableStateFlow<ActiveSessionInfo?>(null)
    val activeSession: StateFlow<ActiveSessionInfo?> = _activeSession.asStateFlow()

    private val _lastCrashDump = MutableStateFlow<String?>(null)
    val lastCrashDump: StateFlow<String?> = _lastCrashDump.asStateFlow()

    @Volatile
    private var shellService: IShizukuShellService? = null

    private var listenersRegistered = false

    private val isShizukuReady: Boolean
        get() = _engineState.value == ShizukuEngineState.READY && shellService != null

    val hasAnyPrivilegedEngine: Boolean
        get() = standaloneEngine.isConnected || isShizukuReady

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

    suspend fun connectStandaloneEngine(
        host: String = StandaloneEngineStatus.DEFAULT_HOST,
        port: Int = StandaloneEngineStatus.DEFAULT_PORT,
    ): String {
        val result = standaloneEngine.connect(host, port)
        val msg = result.getOrElse { standaloneEngine.status.value.detail }
        appendLog("standalone.connect($host:$port)", msg, result.isSuccess)
        return msg
    }

    suspend fun ensureStandaloneReady(): Boolean {
        if (standaloneEngine.isConnected) return true
        if (!standaloneEngine.shouldAutoReconnect) return false
        val healed = standaloneEngine.ensureConnectedIfEnabled()
        if (healed) {
            appendLog(
                command = "standalone.autoReconnect",
                result = "已自动重连本地引擎 (${standaloneEngine.status.value.host}:${standaloneEngine.status.value.port})",
                isSuccess = true,
            )
        }
        return healed
    }

    suspend fun disconnectStandaloneEngine() {
        standaloneEngine.disconnect()
        appendLog("standalone.disconnect", "已断开独立引擎", true)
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
                result = "未检测到外部 Shizuku 服务（推荐直接使用上方的「完全独立内置引擎」，无需安装 Shizuku）",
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
        overrideCleanMode: PreLaunchCleanMode? = null,
    ): LaunchOutcome = withContext(Dispatchers.IO) {
        val effectiveCleanMode = overrideCleanMode ?: profile.preLaunchCleanMode
        val wantsPrivileged = profile.strategy != CompatStrategy.LOSSLESS_PANEL
        if (wantsPrivileged && !hasAnyPrivilegedEngine && standaloneEngine.shouldAutoReconnect) {
            ensureStandaloneReady()
        }

        val canUsePrivileged = wantsPrivileged && hasAnyPrivilegedEngine
        val engineName = if (standaloneEngine.isConnected) "内置独立引擎" else "Shizuku"

        var usedPrivileged = false

        if (canUsePrivileged) {
            usedPrivileged = true

            // 0. Pre-launch cleanup (solves stale process/cache/storage failure on Quest 3)
            when (effectiveCleanMode) {
                PreLaunchCleanMode.NONE -> Unit
                PreLaunchCleanMode.FORCE_STOP_COLD -> {
                    execPrivileged(arrayOf("am", "force-stop", entry.packageName))
                    delay(120L)
                }
                PreLaunchCleanMode.CLEAR_CACHE_ONLY -> {
                    execPrivileged(arrayOf("am", "force-stop", entry.packageName))
                    val cacheRes = execPrivileged(arrayOf("pm", "clear", "--cache-only", entry.packageName))
                    if (cacheRes.startsWith("EXIT") || cacheRes.startsWith("ERROR") || cacheRes.contains("Unknown option", ignoreCase = true)) {
                        appendLog(
                            command = "hint",
                            result = "当前 Horizon OS 不支持 --cache-only，建议在配置切为「清存储冷启动」",
                            isSuccess = false,
                        )
                    }
                    delay(180L)
                }
                PreLaunchCleanMode.CLEAR_ALL_DATA -> {
                    execPrivileged(arrayOf("am", "force-stop", entry.packageName))
                    execPrivileged(arrayOf("pm", "clear", entry.packageName))
                    // Settle delay so PackageManager finishes recreating clean app data dir
                    delay(360L)
                }
            }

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

            // 3. Per-app DPI override (avoid mutating global DPI unless explicitly requested to prevent Horizon OS black screen)
            if (profile.customDpi in 160..640) {
                execPrivileged(arrayOf("wm", "density", profile.customDpi.toString()))
                delay(180L)
            } else if ((_activeSession.value?.appliedDpi ?: 0) > 0) {
                execPrivileged(arrayOf("wm", "density", "reset"))
                delay(150L)
            }
        } else if (effectiveCleanMode == PreLaunchCleanMode.CLEAR_ALL_DATA) {
            withContext(Dispatchers.Main) {
                openAppDetailsFallback(entry.packageName)
            }
            return@withContext LaunchOutcome(
                success = false,
                usedPrivilegedEngine = false,
                message = "内置独立引擎未连接，已为你打开 ${entry.label} 系统存储页；前往「引擎」页一键连接 127.0.0.1:5555 即可全自动清存储启动",
            )
        }

        // Launch via QuestBridge's native Horizon OS 2D Panel context!
        // Launching directly from UID 2000 `am start --windowingMode 5` often creates an orphaned
        // headless VirtualDisplay surface (black screen freeze) on Quest 3 VrShell.
        val panelResult = withContext(Dispatchers.Main) {
            launchViaPanelWrapper(entry, profile, effectiveCleanMode)
        }

        if (panelResult.isSuccess) {
            registerActiveSession(entry, profile, launchedWithPrivileged = usedPrivileged)
            val cleanNote = if (usedPrivileged && effectiveCleanMode != PreLaunchCleanMode.NONE) {
                "（已执行${effectiveCleanMode.label}）"
            } else {
                ""
            }
            return@withContext LaunchOutcome(
                success = true,
                usedPrivilegedEngine = usedPrivileged,
                message = if (usedPrivileged) {
                    "已通过${engineName}预处理并由原生面板拉起 ${entry.label}$cleanNote"
                } else {
                    "独立引擎未连接，已降级方案一（原生面板）启动 ${entry.label}"
                },
            )
        }

        // Secondary fallback: standard ACTION_MAIN/CATEGORY_LAUNCHER via privileged shell
        if (canUsePrivileged) {
            val componentStr = "${entry.launchComponent.packageName}/${entry.launchComponent.className}"
            val fallbackArgs = arrayOf(
                "am", "start",
                "-a", "android.intent.action.MAIN",
                "-c", "android.intent.category.LAUNCHER",
                "-n", componentStr,
                "--activity-clear-task",
            )
            val startRes = execPrivileged(fallbackArgs)
            if (!startRes.startsWith("ERROR") && !startRes.startsWith("DENIED") && !startRes.startsWith("EXIT")) {
                registerActiveSession(entry, profile, launchedWithPrivileged = true)
                return@withContext LaunchOutcome(
                    success = true,
                    usedPrivilegedEngine = true,
                    message = "已通过${engineName}兜底拉起 ${entry.label}",
                )
            }
        }

        LaunchOutcome(
            success = false,
            usedPrivilegedEngine = false,
            message = "启动失败：${panelResult.exceptionOrNull()?.localizedMessage ?: "未找到入口 Activity"}",
        )
    }

    private fun launchViaPanelWrapper(
        entry: InstalledAppEntry,
        profile: AppCompatProfile,
        cleanMode: PreLaunchCleanMode,
    ): Result<Unit> = runCatching {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(entry.packageName)
            ?: Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = entry.launchComponent
            }

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (cleanMode != PreLaunchCleanMode.NONE) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && profile.forceFreeformWindow) {
            val options = ActivityOptions.makeBasic()
            options.setLaunchBounds(computeLaunchBounds(profile.aspectPreset))
            context.startActivity(launchIntent, options.toBundle())
        } else {
            context.startActivity(launchIntent)
        }

        appendLog(
            command = "HorizonPanel.startActivity(freeform=${profile.forceFreeformWindow}) -> ${entry.packageName}",
            result = "Launched cleanly inside Horizon OS 2D Panel",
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
        launchedWithPrivileged: Boolean,
    ) {
        val session = ActiveSessionInfo(
            packageName = entry.packageName,
            displayName = entry.label,
            strategyLabel = profile.strategy.shortBadge,
            appliedDpi = profile.customDpi,
            aspectLabel = profile.aspectPreset.ratioText,
            launchedWithShizuku = launchedWithPrivileged,
        )
        _activeSession.value = session
        if (profile.enableSessionControl) {
            sessionControlManager.showSessionNotification(session)
        }
    }

    suspend fun captureCrashLogs(): String = withContext(Dispatchers.IO) {
        if (!hasAnyPrivilegedEngine && standaloneEngine.shouldAutoReconnect) {
            ensureStandaloneReady()
        }
        if (hasAnyPrivilegedEngine) {
            val dump = execPrivileged(arrayOf("logcat", "-d", "-b", "crash", "-t", "60"))
            _lastCrashDump.value = dump
            if (dump == "OK" || dump.isBlank()) {
                "系统 crash 缓冲区暂无新的崩溃堆栈（可能是黑屏卡死或非 Java 闪退）"
            } else if (dump.contains("Looper\$Observer.messageDispatchStarting", ignoreCase = true)) {
                "已确诊：Horizon OS 魔改 Looper\$Observer 与应用 APM 监控冲突！请使用「清存储冷启动」绕过"
            } else {
                "已捕获最近 60 行系统闪退日志，可点击复制发给我精准定位"
            }
        } else {
            val msg = "请先点击上方「一键直连内置引擎」后再捕获闪退日志（无需 Shizuku）"
            _lastCrashDump.value = msg
            msg
        }
    }

    suspend fun resetDisplayDpi(): String = withContext(Dispatchers.IO) {
        if (!hasAnyPrivilegedEngine && standaloneEngine.shouldAutoReconnect) {
            ensureStandaloneReady()
        }
        if (hasAnyPrivilegedEngine) {
            execPrivileged(arrayOf("wm", "density", "reset"))
        } else {
            val msg = "内置独立引擎未连接，可通过 ADB 执行：adb -d shell wm density reset"
            appendLog("wm density reset", msg, false)
            msg
        }
    }

    suspend fun forceStopAndRecover(packageName: String): String = withContext(Dispatchers.IO) {
        sessionControlManager.dismissSessionNotification()
        if (_activeSession.value?.packageName == packageName) {
            _activeSession.value = null
        }

        if (!hasAnyPrivilegedEngine && standaloneEngine.shouldAutoReconnect) {
            ensureStandaloneReady()
        }
        if (hasAnyPrivilegedEngine) {
            val stopRes = execPrivileged(arrayOf("am", "force-stop", packageName))
            execPrivileged(arrayOf("wm", "density", "reset"))
            "已强退 $packageName 并重置 DPI（$stopRes）"
        } else {
            withContext(Dispatchers.Main) {
                openAppDetailsFallback(packageName)
            }
            appendLog(
                command = "fallback.openAppDetails($packageName)",
                result = "独立引擎未连接，已跳转系统应用详情页以便强行停止",
                isSuccess = true,
            )
            "独立引擎未连接，已打开系统应用详情页以便强行停止"
        }
    }

    fun dismissActiveSession() {
        _activeSession.value = null
        sessionControlManager.dismissSessionNotification()
    }

    fun openAppDetailsFallback(packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private suspend fun execPrivileged(args: Array<String>): String {
        val cmdText = args.joinToString(" ")
        if (standaloneEngine.isConnected || standaloneEngine.shouldAutoReconnect) {
            val res = standaloneEngine.execWhitelistedShell(args).getOrElse { err ->
                "ERROR: ${err.message}"
            }
            val ok = !res.startsWith("ERROR") && !res.startsWith("DENIED") && !res.startsWith("EXIT")
            appendLog("[独立引擎] $cmdText", res, ok)
            if (ok || shellService == null) {
                return res
            }
        }

        val service = shellService ?: return "ERROR: no privileged engine connected"
        val res = runCatching {
            service.execWhitelistedCommand(args)
        }.getOrElse { err ->
            "ERROR: ${err.message}"
        }
        val ok = !res.startsWith("ERROR") && !res.startsWith("DENIED") && !res.startsWith("EXIT")
        appendLog("[Shizuku] $cmdText", res, ok)
        return res
    }

    fun buildAdbCommandScript(profile: AppCompatProfile, component: ComponentName?): String {
        val lines = mutableListOf<String>()
        when (profile.preLaunchCleanMode) {
            PreLaunchCleanMode.NONE -> Unit
            PreLaunchCleanMode.FORCE_STOP_COLD -> {
                lines += "adb -d shell am force-stop ${profile.packageName}"
            }
            PreLaunchCleanMode.CLEAR_CACHE_ONLY -> {
                lines += "adb -d shell am force-stop ${profile.packageName}"
                lines += "adb -d shell pm clear --cache-only ${profile.packageName}"
            }
            PreLaunchCleanMode.CLEAR_ALL_DATA -> {
                lines += "adb -d shell am force-stop ${profile.packageName}"
                lines += "adb -d shell pm clear ${profile.packageName}"
            }
        }
        if (profile.autoGrantPermissions) {
            profile.permissionList.forEach { perm ->
                if (perm.startsWith("android.permission.")) {
                    lines += "adb -d shell pm grant ${profile.packageName} $perm"
                } else {
                    lines += "adb -d shell appops set ${profile.packageName} $perm allow"
                }
            }
        }
        if (profile.enableKeepAlive) {
            lines += "adb -d shell am set-standby-bucket ${profile.packageName} active"
        }
        if (profile.customDpi in 160..640) {
            lines += "adb -d shell wm density ${profile.customDpi}"
        }
        if (component != null) {
            val compStr = "${component.packageName}/${component.className}"
            if (profile.forceFreeformWindow) {
                lines += "adb -d shell am start -S --windowingMode 5 -n $compStr"
            } else {
                lines += "adb -d shell am start -S -n $compStr"
            }
        }
        lines += "# 退出恢复默认 DPI："
        lines += "adb -d shell am force-stop ${profile.packageName} && adb -d shell wm density reset"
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
