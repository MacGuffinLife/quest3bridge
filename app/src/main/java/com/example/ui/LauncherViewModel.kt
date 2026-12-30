package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.bridge.ActiveSessionInfo
import com.example.bridge.BridgeCommandLog
import com.example.bridge.BridgeHolder
import com.example.bridge.SessionControlManager
import com.example.bridge.ShizukuEngineState
import com.example.bridge.StandaloneEngineStatus
import com.example.data.AppCompatProfile
import com.example.data.AppProfileRepository
import com.example.data.BuiltInCompatRules
import com.example.data.CompatStrategy
import com.example.data.DeviceEnvironmentSnapshot
import com.example.data.InstalledAppEntry
import com.example.data.InstalledAppScanner
import com.example.data.PreLaunchCleanMode
import com.example.data.QuestBridgeDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppFilterMode {
    ALL,
    MATCHED,
    GMS,
    FAVORITES,
}

enum class LauncherDestination {
    APPS,
    PROFILES,
    ENGINE,
    DIAGNOSTICS,
}

@Immutable
data class AppWithProfile(
    val app: InstalledAppEntry,
    val profile: AppCompatProfile,
    val isCustomized: Boolean,
)

data class LauncherUiState(
    val isScanning: Boolean = true,
    val destination: LauncherDestination = LauncherDestination.APPS,
    val searchQuery: String = "",
    val filterMode: AppFilterMode = AppFilterMode.ALL,
    val showSystemApps: Boolean = false,
    val allApps: List<AppWithProfile> = emptyList(),
    val savedProfiles: List<AppCompatProfile> = emptyList(),
    val standaloneStatus: StandaloneEngineStatus = StandaloneEngineStatus(),
    val shizukuState: ShizukuEngineState = ShizukuEngineState.NOT_RUNNING,
    val shizukuUid: Int? = null,
    val activeSession: ActiveSessionInfo? = null,
    val commandLogs: List<BridgeCommandLog> = emptyList(),
    val lastCrashDump: String? = null,
    val environment: DeviceEnvironmentSnapshot? = null,
    val editingTarget: AppWithProfile? = null,
    val launchingPackage: String? = null,
) {
    val filteredApps: List<AppWithProfile>
        get() = allApps.filter { item ->
            val matchesSystem = showSystemApps || !item.app.isSystemApp || item.app.hasBuiltInRule || item.profile.isFavorite
            val query = searchQuery.trim()
            val matchesQuery = query.isEmpty() ||
                item.app.label.contains(query, ignoreCase = true) ||
                item.app.packageName.contains(query, ignoreCase = true) ||
                item.profile.ruleTag.contains(query, ignoreCase = true)

            val matchesFilter = when (filterMode) {
                AppFilterMode.ALL -> true
                AppFilterMode.MATCHED -> item.app.hasBuiltInRule || item.isCustomized
                AppFilterMode.GMS -> item.profile.strategy == CompatStrategy.GMS_MICROG_GUIDE
                AppFilterMode.FAVORITES -> item.profile.isFavorite
            }
            matchesSystem && matchesQuery && matchesFilter
        }
}

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val scanner = InstalledAppScanner(application)
    private val repository = AppProfileRepository(
        QuestBridgeDatabase.getInstance(application).appProfileDao(),
    )
    private val sessionControlManager = SessionControlManager(application)
    val bridge = BridgeHolder.getOrCreate(application)

    private val _uiState = MutableStateFlow(
        LauncherUiState(standaloneStatus = bridge.standaloneStatus.value),
    )
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var cachedInstalledApps: List<InstalledAppEntry> = emptyList()
    private var cachedSavedProfiles: Map<String, AppCompatProfile> = emptyMap()

    init {
        sessionControlManager.ensureChannel()
        bridge.startObserving()
        refreshEnvironment()
        observeEngineFlows()
        observeProfiles()
        scanInstalledApps()
        viewModelScope.launch {
            bridge.ensureStandaloneReady()
        }
    }

    private fun observeEngineFlows() {
        viewModelScope.launch {
            bridge.engineState.collectLatest { state ->
                _uiState.update { it.copy(shizukuState = state) }
            }
        }
        viewModelScope.launch {
            bridge.serviceUid.collectLatest { uid ->
                _uiState.update { it.copy(shizukuUid = uid) }
            }
        }
        viewModelScope.launch {
            bridge.commandLogs.collectLatest { logs ->
                _uiState.update { it.copy(commandLogs = logs) }
            }
        }
        viewModelScope.launch {
            bridge.activeSession.collectLatest { session ->
                _uiState.update { it.copy(activeSession = session) }
            }
        }
        viewModelScope.launch {
            bridge.lastCrashDump.collectLatest { dump ->
                _uiState.update { it.copy(lastCrashDump = dump) }
            }
        }
        viewModelScope.launch {
            bridge.standaloneStatus.collectLatest { status ->
                _uiState.update { it.copy(standaloneStatus = status) }
            }
        }
    }

    private fun observeProfiles() {
        viewModelScope.launch {
            repository.savedProfiles.collectLatest { savedList ->
                cachedSavedProfiles = savedList.associateBy { it.packageName }
                if (cachedInstalledApps.isNotEmpty()) {
                    rebuildMergedApps(savedList)
                } else {
                    _uiState.update { it.copy(savedProfiles = savedList) }
                }
            }
        }
    }

    fun scanInstalledApps() {
        viewModelScope.launch {
            if (cachedInstalledApps.isEmpty()) {
                _uiState.update { it.copy(isScanning = true) }
            }
            cachedInstalledApps = scanner.scanLaunchableApps()
            rebuildMergedApps(cachedSavedProfiles.values.toList())
            _uiState.update { it.copy(isScanning = false) }
            refreshEnvironment()
        }
    }

    private suspend fun rebuildMergedApps(savedList: List<AppCompatProfile>) {
        val installedSnapshot = cachedInstalledApps
        val savedMapSnapshot = cachedSavedProfiles
        val merged = withContext(Dispatchers.Default) {
            installedSnapshot.map { app ->
                val saved = savedMapSnapshot[app.packageName]
                val profile = saved ?: BuiltInCompatRules.defaultProfileFor(app.packageName, app.label)
                AppWithProfile(
                    app = app,
                    profile = profile,
                    isCustomized = saved != null,
                )
            }.sortedWith(
                compareByDescending<AppWithProfile> { it.profile.isFavorite }
                    .thenByDescending { it.profile.lastLaunchedAt }
                    .thenByDescending { it.app.hasBuiltInRule || it.isCustomized }
                    .thenBy { it.app.label.lowercase() },
            )
        }

        _uiState.update { state ->
            val updatedEditing = state.editingTarget?.let { target ->
                merged.firstOrNull { it.app.packageName == target.app.packageName } ?: target
            }
            state.copy(
                allApps = merged,
                savedProfiles = savedList,
                editingTarget = updatedEditing,
            )
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch(Dispatchers.IO) {
            val env = scanner.inspectDeviceEnvironment()
            bridge.refreshStatus()
            _uiState.update { it.copy(environment = env) }
        }
    }

    fun onAppResumed() {
        refreshEnvironment()
        viewModelScope.launch(Dispatchers.IO) {
            bridge.ensureStandaloneReady()
        }
    }

    fun selectDestination(destination: LauncherDestination) {
        _uiState.update { it.copy(destination = destination) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectFilter(mode: AppFilterMode) {
        _uiState.update { it.copy(filterMode = mode) }
    }

    fun toggleShowSystemApps() {
        _uiState.update { it.copy(showSystemApps = !it.showSystemApps) }
    }

    fun openProfileEditor(item: AppWithProfile) {
        _uiState.update { it.copy(editingTarget = item) }
    }

    fun closeProfileEditor() {
        _uiState.update { it.copy(editingTarget = null) }
    }

    fun saveProfile(profile: AppCompatProfile) {
        viewModelScope.launch {
            repository.saveProfile(profile)
            _uiState.update { it.copy(editingTarget = null) }
            _snackbarEvents.tryEmit("已保存 ${profile.displayName} 兼容档案")
        }
    }

    fun resetProfile(packageName: String, displayName: String) {
        viewModelScope.launch {
            repository.resetToDefault(packageName, displayName)
            _uiState.update { it.copy(editingTarget = null) }
            _snackbarEvents.tryEmit("已恢复 $displayName 默认兼容策略")
        }
    }

    fun toggleFavorite(item: AppWithProfile) {
        viewModelScope.launch {
            repository.toggleFavorite(item.app.packageName, item.app.label)
        }
    }

    fun launchWrapped(item: AppWithProfile) {
        if (_uiState.value.launchingPackage != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(launchingPackage = item.app.packageName) }
            try {
                val outcome = bridge.launchWrappedApp(item.app, item.profile)
                if (outcome.success) {
                    repository.recordLaunch(item.profile)
                }
                _snackbarEvents.tryEmit(outcome.message)
            } finally {
                _uiState.update { it.copy(launchingPackage = null) }
            }
        }
    }

    fun launchWithCleanOverride(item: AppWithProfile, mode: PreLaunchCleanMode) {
        if (_uiState.value.launchingPackage != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(editingTarget = null, launchingPackage = item.app.packageName) }
            try {
                val outcome = bridge.launchWrappedApp(item.app, item.profile, overrideCleanMode = mode)
                if (outcome.success) {
                    repository.recordLaunch(item.profile)
                }
                _snackbarEvents.tryEmit(outcome.message)
            } finally {
                _uiState.update { it.copy(launchingPackage = null) }
            }
        }
    }

    fun captureCrashLogs() {
        viewModelScope.launch {
            val message = bridge.captureCrashLogs()
            _snackbarEvents.tryEmit(message)
        }
    }

    fun connectStandaloneEngine(host: String, port: Int) {
        viewModelScope.launch {
            val message = bridge.connectStandaloneEngine(host.trim().ifBlank { "127.0.0.1" }, port)
            _snackbarEvents.tryEmit(message)
        }
    }

    fun disconnectStandaloneEngine() {
        viewModelScope.launch {
            bridge.disconnectStandaloneEngine()
            _snackbarEvents.tryEmit("已断开内置独立引擎")
        }
    }

    fun requestShizukuAuthorization() {
        bridge.requestPermission()
    }

    fun openShizukuApp() {
        val pm = getApplication<Application>().packageManager
        val intent = pm.getLaunchIntentForPackage(InstalledAppScanner.SHIZUKU_PACKAGE)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        } else {
            _snackbarEvents.tryEmit("设备未安装 Shizuku，请在 Quest 3 侧载 Shizuku APK 后激活无线调试")
        }
    }

    fun resetDisplayDpi() {
        viewModelScope.launch {
            val result = bridge.resetDisplayDpi()
            _snackbarEvents.tryEmit(result)
        }
    }

    fun forceStopActiveSession() {
        val active = _uiState.value.activeSession ?: return
        viewModelScope.launch {
            val result = bridge.forceStopAndRecover(active.packageName)
            _snackbarEvents.tryEmit(result)
        }
    }

    fun dismissActiveSession() {
        bridge.dismissActiveSession()
    }

    fun buildAdbScriptFor(item: AppWithProfile): String {
        return bridge.buildAdbCommandScript(item.profile, item.app.launchComponent)
    }

    fun notifyMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }

    override fun onCleared() {
        // Keep process-singleton standalone ADB socket & heartbeat alive across Activity/ViewModel lifecycles
        super.onCleared()
    }
}
