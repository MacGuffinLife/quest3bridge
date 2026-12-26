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
import com.example.data.PreLaunchCleanMode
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

    private val _lastCrashDump = MutableStateFlow<String?>(null)
    val lastCrashDump: StateFlow<String?> = _lastCrashDump.asStateFlow()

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
        overrideCleanMode: PreLaunchCleanMode? = null,
    ): LaunchOutcome = withContext(Dispatchers.IO) {
        val effectiveCleanMode = overrideCleanMode ?: profile.preLaunchCleanMode
        val canUseShizuku = _engineState.value == ShizukuEngineState.READY &&
            shellService != null &&
            profile.strategy != CompatStrategy.LOSSLESS_PANEL

        var usedPrivileged = false

        if (canUseShizuku) {
            usedPrivileged = true

            // 0. Pre-launch cleanup (solves stale process/cache/storage failure on Quest 3)
            when (effectiveCleanMode) {
                PreLaunchCleanMode.NONE -> Unit
                PreLaunchCleanMode.FORCE_STOP_COLD -> {
                    execPrivileged(arrayOf("am", "force-stop", entry.packageName))
                }
                PreLaunchCleanMode.CLEAR_CACHE_ONLY -> {
                    execPrivileged(arrayOf("am", "force-stop", entry.packageName))
                    val cacheRes = execPrivileged(arrayOf("pm", "clear", "--cache-only", entry.packageName))
                    if (cacheRes.startsWith("EXIT") || cacheRes.startsWith("ERROR")) {
                        appendLog(
                            command = "hint",
                            result = "当前 Horizon OS 不支持 --cache-only，若二次仍打不开请切换为「清存储冷启动」",
                            isSuccess = false,
                        )
                    }
                }
                PreLaunchCleanMode.CLEAR_ALL_DATA -> {
                    execPrivileged(arrayOf("am", "force-stop", entry.packageName))
                    execPrivileged(arrayOf("pm", "clear", entry.packageName))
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

            // 3. Per-app DPI override
            if (profile.customDpi in 160..640) {
                execPrivileged(arrayOf("wm", "density", profile.customDpi.toString()))
            }

            // 4. Launch cleanly via Shizuku (-S forces clean cold task restart)
            val componentStr = "${entry.launchComponent.packageName}/${entry.launchComponent.className}"
            val launchArgs = if (profile.forceFreeformWindow) {
                if (effectiveCleanMode != PreLaunchCleanMode.NONE) {
                    arrayOf("am", "start", "-S", "--windowingMode", "5", "-n", componentStr)
                } else {
                    arrayOf("am", "start", "--windowingMode", "5", "-n", componentStr)
                }
            } else {
                arrayOf("am", "start", "-S", "-n", componentStr)
            }

            val startRes = execPrivileged(launchArgs)
            if (!startRes.startsWith("ERROR") && !startRes.startsWith("DENIED") && !startRes.startsWith("EXIT")) {
                registerActiveSession(entry, profile, launchedWithShizuku = true)
                val cleanNote = if (effectiveCleanMode != PreLaunchCleanMode.NONE) {
                    "（已执行${effectiveCleanMode.label}）"
                } else {
                    ""
                }
                return@withContext LaunchOutcome(
                    success = true,
                    usedPrivilegedEngine = true,
                    message = "已通过 Shizuku UID 2000 启动 ${entry.label}$cleanNote",
                )
            }
        } else if (effectiveCleanMode == PreLaunchCleanMode.CLEAR_ALL_DATA) {
            withContext(Dispatchers.Main) {
                openAppDetailsFallback(entry.packageName)
            }
            return@withContext LaunchOutcome(
                success = false,
                usedPrivilegedEngine = false,
                message = "Shizuku 未激活，无法自动清除存储；已打开 ${entry.label} 系统存储页，清除后返回启动（激活 Shizuku 可全自动完成）",
            )
        }

        // Layer 1 Fallback: Clean 2D Panel launch (avoid LAUNCH_ADJACENT which breaks portrait apps on Quest 3)
        val fallbackResult = withContext(Dispatchers.Main) {
            launchViaPanelWrapper(entry, profile, effectiveCleanMode)
        }

        if (fallbackResult.isSuccess) {
            registerActiveSession(entry, profile, launchedWithShizuku = usedPrivileged)
            LaunchOutcome(
                success = true,
                usedPrivilegedEngine = usedPrivileged,
                message = if (usedPrivileged) {
                    "已注入 Shizuku 兼容参数并通过窗口封装启动 ${entry.label}"
                } else {
                    "当前 Shizuku 未激活，已通过方案一（窗口套壳 · ${profile.aspectPreset.ratioText}）启动 ${entry.label}"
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
        cleanMode: PreLaunchCleanMode,
    ): Result<Unit> = runCatching {
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = entry.launchComponent
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (cleanMode != PreLaunchCleanMode.NONE) {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        }

        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && profile.forceFreeformWindow) {
            val bounds = computeLaunchBounds(profile.aspectPreset)
            options.setLaunchBounds(bounds)
        }

        context.startActivity(launchIntent, options.toBundle())
        appendLog(
            command = "Layer1.startActivity(${profile.aspectPreset.ratioText}, freeform=${profile.forceFreeformWindow}) -> ${entry.packageName}",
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

    suspend fun captureCrashLogs(): String = withContext(Dispatchers.IO) {
        if (_engineState.value == ShizukuEngineState.READY && shellService != null) {
            val dump = execPrivileged(arrayOf("logcat", "-d", "-b", "crash", "-t", "60"))
            _lastCrashDump.value = dump
            if (dump == "OK" || dump.isBlank()) {
                "系统 crash 缓冲区暂无新的崩溃堆栈（可能是黑屏卡死或非 Java 闪退）"
            } else {
                "已捕获最近 60 行系统闪退日志，可点击复制发给我精准定位"
            }
        } else {
            val msg = "需要激活并授权 Shizuku 才能在头显内直接读取系统闪退日志（或电脑执行 adb logcat -d -b crash -t 60）"
            _lastCrashDump.value = msg
            msg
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

    fun openAppDetailsFallback(packageName: String) {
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
        when (profile.preLaunchCleanMode) {
            PreLaunchCleanMode.NONE -> Unit
            PreLaunchCleanMode.FORCE_STOP_COLD -> {
                lines += "adb shell am force-stop ${profile.packageName}"
            }
            PreLaunchCleanMode.CLEAR_CACHE_ONLY -> {
                lines += "adb shell am force-stop ${profile.packageName}"
                lines += "adb shell pm clear --cache-only ${profile.packageName}"
            }
            PreLaunchCleanMode.CLEAR_ALL_DATA -> {
                lines += "adb shell am force-stop ${profile.packageName}"
                lines += "adb shell pm clear ${profile.packageName}"
            }
        }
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
                lines += "adb shell am start -S --windowingMode 5 -n $compStr"
            } else {
                lines += "adb shell am start -S -n $compStr"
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
