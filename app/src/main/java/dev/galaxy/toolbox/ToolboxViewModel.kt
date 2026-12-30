package dev.galaxy.toolbox

import android.app.Application
import android.app.KeyguardManager
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.Display
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.update
import dev.galaxy.toolbox.data.HardwareRepository
import dev.galaxy.toolbox.data.TemperatureHistory
import dev.galaxy.toolbox.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.os.SystemClock
import android.os.BatteryManager
import dev.galaxy.toolbox.data.ChargingTestHistory
import dev.galaxy.toolbox.data.Failures
import dev.galaxy.toolbox.widgets.WidgetUpdates
import dev.galaxy.toolbox.diagnostics.*

data class ToolboxState(
    val snapshot: Snapshot = Snapshot(),
    val hardware: List<Reading> = emptyList(),
    val hardwareLoadedAtMs: Long? = null,
    /** The last read of these pages failed; their rows are still those of the read before. */
    val outdated: Set<HardwareCategory> = emptySet(),
    val cameraBusy: Boolean = false,
    val shizuku: ShizukuAvailability = ShizukuAvailability(),
    val privilegedBusy: Boolean = false,
    val privilegedKind: ProbeKind? = null,
    val privilegedBattery: PrivilegedSnapshot? = null,
    val privilegedGpu: PrivilegedSnapshot? = null,
    val privilegedError: String? = null,
    /** The share of the memory in use, from 0 to 1, as it went during the last hour. */
    val history: List<TimePoint> = emptyList(),
    val monitorError: String? = null,
    val chargingTest: ChargingTestState = ChargingTestState(),
    val temperatures: List<TemperatureReading> = emptyList(),
    /** The temperature files have been read at least once; before that nothing can be said about missing sensors. */
    val temperatureSourcesRead: Boolean = false,
    val temperatureHistory: Map<String, List<TemperaturePoint>> = emptyMap(),
    val temperatureNowMs: Long = System.currentTimeMillis()
)

class ToolboxViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = HardwareRepository(application)
    private val chargingTestHistory = ChargingTestHistory(application)
    private val mutable = MutableStateFlow(ToolboxState())
    private var chargingTestStart = 0L
    private var chargingTestOptions: Triple<Boolean, Boolean, Boolean>? = null
    val state = mutable.asStateFlow()
    private var privilegedJob: Job? = null
    private var pendingPrivileged: ProbeKind? = null
    private var permissionPending: ProbeKind? = null
    private val shizukuClient = ShizukuDiagnosticsClient(application) { granted ->
        val kind = permissionPending; permissionPending = null
        if (granted && kind != null) readPrivileged(kind)
        else if (!granted) mutable.update { it.copy(privilegedError = "未授權；一般模式仍可使用。") }
    }
    private var staticJob: Job? = null
    private var cameraJob: Job? = null
    private var displayJob: Job? = null
    private var monitor: Job? = null
    private var lastWidgetUpdate = -30_000L
    private val temperatureHistory = TemperatureHistory()
    private val temperatureHistoryMutex = Mutex()
    private var temperatureVisible = false
    /** The app only has a part of the screen, so the widgets may be visible next to it. */
    var sharesScreen = false
    private var hidden = false
    private var inUseElsewhereSince: Long? = null
    private var interimSavedAt: Long? = null
    /** With their curves the records are too long to be read on the way to the first picture. */
    private val chargingRecords = viewModelScope.launch {
        val records = withContext(Dispatchers.IO) { chargingTestHistory.read() }
        mutable.update { it.copy(chargingTest = it.chargingTest.copy(history = records)) }
    }
    init {
        viewModelScope.launch { shizukuClient.availability.collect { next -> mutable.update { it.copy(shizuku = next) } } }
        staticJob = viewModelScope.launch {
            val hardware = withContext(Dispatchers.IO) {
                runCatching { repository.staticHardware() }.getOrElse {
                    listOf(Reading("硬體資訊", null, "公開 API", "請關閉 App 後重新開啟，再讀取一次。", status = Failures.reason(it)))
                }
            }
            // The rows about the screen come from the window and may already be there.
            mutable.update { old -> old.copy(hardware = hardware + old.hardware.filter { HardwareCategory.of(it) == HardwareCategory.DISPLAY },
                hardwareLoadedAtMs = System.currentTimeMillis()) }
        }
    }
    fun refreshShizuku() { shizukuClient.refresh() }
    fun requestPrivileged(kind: ProbeKind) {
        if (privilegedJob?.isActive == true) return
        mutable.update { it.copy(privilegedKind = kind, privilegedError = null) }
        val availability = shizukuClient.refresh()
        if (availability.connection == ShizukuConnection.READY) readPrivileged(kind)
        else if (availability.connection == ShizukuConnection.NEED_PERMISSION && !availability.permissionBlocked) {
            permissionPending = kind
            runCatching { shizukuClient.requestPermission() }.onFailure {
                permissionPending = null; mutable.update { old -> old.copy(privilegedError = "無法請求 Shizuku 授權，請確認服務狀態。") }
            }
        }
    }
    /**
     * The battery page is in front. If the phone itself has no cycle count and the user has already allowed Shizuku, the count is read
     * through ADB without another tap. Every read starts a process, so that happens once an hour at most.
     */
    fun readCyclesIfDue() {
        val cycles = mutable.value.snapshot.battery.firstOrNull { it.label == BatteryPresentation.CYCLES }
        if (!cyclesDue(cycles, repository.cyclesReadAt(), System.currentTimeMillis())) return
        if (shizukuClient.refresh().connection == ShizukuConnection.READY) readPrivileged(ProbeKind.BATTERY)
    }
    private fun readPrivileged(kind: ProbeKind) {
        if (monitor?.isActive != true) { pendingPrivileged = kind; return }
        pendingPrivileged = null
        if (privilegedJob?.isActive == true) return
        privilegedJob = viewModelScope.launch {
            mutable.update { it.copy(privilegedBusy = true, privilegedKind = kind, privilegedError = null) }
            if (kind == ProbeKind.BATTERY) repository.readingCycles(System.currentTimeMillis())
            try {
                val result = shizukuClient.collect(kind)
                val kept = result.cycles?.let { withContext(Dispatchers.IO) { repository.keepCycles(it) } }
                mutable.update { old ->
                    if (kind != ProbeKind.BATTERY) old.copy(privilegedGpu = result)
                    // The next sample would show it as well, but not before the button is back.
                    else old.copy(privilegedBattery = result, snapshot = if (kept == null) old.snapshot else old.snapshot.copy(
                        battery = old.snapshot.battery.map { if (BatteryPresentation.needsAdb(it)) kept else it }),
                        privilegedError = if (result.cycles == null && !result.reportRead) "系統沒有交出完整的電池報告，請再試一次。" else null)
                }
            } catch (e: TimeoutCancellationException) { mutable.update { it.copy(privilegedError = "讀取逾時；已停止讀取服務。") } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val message = Failures.words(e, "讀取失敗，請確認 Shizuku 仍在執行後再試一次。")
                mutable.update { it.copy(privilegedError = message) }
            }
            finally { mutable.update { it.copy(privilegedBusy = false) } }
        }
    }
    fun cancelPrivileged() { privilegedJob?.cancel(); shizukuClient.disconnect() }
    /** What was read before stays when a new read fails; the page then says that it is not the latest. */
    private fun replaceRows(category: HardwareCategory, read: Result<List<Reading>>) {
        val rows = read.onFailure(Failures::log).getOrNull()
        mutable.update { old ->
            if (rows == null) old.copy(outdated = old.outdated + category)
            else old.copy(hardware = old.hardware.filterNot { HardwareCategory.of(it) == category } + rows, outdated = old.outdated - category)
        }
    }
    fun refreshConnectionDetails(category: HardwareCategory) {
        if (category !in listOf(HardwareCategory.NETWORK, HardwareCategory.AUDIO)) return
        viewModelScope.launch {
            val details = withContext(Dispatchers.IO) {
                runCatching { if (category == HardwareCategory.NETWORK) dev.galaxy.toolbox.data.ConnectionDetails.network(getApplication())
                    else dev.galaxy.toolbox.data.ConnectionDetails.audio(getApplication()) }
            }
            replaceRows(category, details)
        }
    }
    /** The caller hands over the screen its window is on and a copy of its measures; the activity itself is not kept. */
    fun refreshDisplayDetails(display: Display, metrics: DisplayMetrics, fontScale: Float) {
        displayJob?.cancel()
        displayJob = viewModelScope.launch {
            val details = withContext(Dispatchers.IO) { dev.galaxy.toolbox.data.HardwareDetails.display(display, metrics, fontScale) }
            mutable.update { old -> old.copy(hardware = old.hardware.filterNot { HardwareCategory.of(it) == HardwareCategory.DISPLAY } + details) }
        }
    }
    fun refreshCameras() {
        if (cameraJob?.isActive == true) return
        cameraJob = viewModelScope.launch {
            mutable.update { it.copy(cameraBusy = true) }
            try {
                staticJob?.join()
                val cameras = withContext(Dispatchers.IO) {
                    runCatching {
                        dev.galaxy.toolbox.data.CameraDetails.read(getApplication<Application>().getSystemService(android.hardware.camera2.CameraManager::class.java))
                    }
                }
                replaceRows(HardwareCategory.CAMERA, cameras)
            } finally { mutable.update { it.copy(cameraBusy = false) } }
        }
    }
    /** A window of the app is visible. A permission dialog or the other half of a split screen does not change that. */
    fun startMonitoring() {
        hidden = false; inUseElsewhereSince = null
        if (monitor?.isActive == true) return
        pendingPrivileged?.let { kind -> viewModelScope.launch { yield(); readPrivileged(kind) } }
        monitor = viewModelScope.launch {
            // A charging test needs a battery reading to start and adds itself to the records in the end.
            chargingRecords.join()
            var opened = true
            while (isActive) {
                if (hidden) {
                    if (!mayStayHidden()) { stopMonitoring(); return@launch }
                    keepInterimResult()
                }
                try {
                    val pollTemperatures = temperatureVisible
                    val rawNext = withContext(Dispatchers.IO) { repository.sample(includeTemperatures = pollTemperatures) }
                    val next = rawNext.copy(systemThermal = rawNext.systemThermal.copy(lastSuccessAtMs =
                        rawNext.systemThermal.lastSuccessAtMs ?: mutable.value.snapshot.systemThermal.lastSuccessAtMs))
                    val temperatureNow = System.currentTimeMillis()
                    val (readings, series) = withContext(Dispatchers.Default) {
                        temperatureHistoryMutex.withLock {
                            temperatureHistory.update(next.temperatureReadings, temperatureNow, next.temperatureFilesPolled)
                            temperatureHistory.readings() to temperatureHistory.series()
                        }
                    }
                    mutable.value = mutable.value.copy(monitorError = null,
                        snapshot = next.copy(battery = BatteryPresentation.withLatestCycles(next.battery, mutable.value.snapshot.battery)),
                        history = mutable.value.history.recent(TimePoint(temperatureNow, next.memoryUsed?.toDouble()), temperatureNow),
                        temperatures = readings, temperatureHistory = series, temperatureNowMs = temperatureNow,
                        temperatureSourcesRead = mutable.value.temperatureSourcesRead || next.temperatureFilesPolled)
                    sampleChargingTest(next.chargingPower)
                    val now = SystemClock.elapsedRealtime()
                    // Usually the app hides the home screen, so its widgets get the first values and, when it is left, the last ones.
                    if ((opened || sharesScreen) && now - lastWidgetUpdate >= 30_000L) {
                        withContext(Dispatchers.IO) { runCatching { WidgetUpdates.publishAll(getApplication(), next) } }
                        lastWidgetUpdate = now
                        opened = false
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    Failures.log(e)
                    if (mutable.value.chargingTest.active) sampleChargingTest(null)
                    val now = System.currentTimeMillis()
                    val previous = mutable.value.temperatures
                    val (readings, series) = withContext(Dispatchers.Default) {
                        temperatureHistoryMutex.withLock {
                            temperatureHistory.update(previous.map { it.copy(raw = null, celsius = null, status = TemperatureReadStatus.UNAVAILABLE, attemptedAtMs = now) }, now)
                            temperatureHistory.readings() to temperatureHistory.series()
                        }
                    }
                    mutable.value = mutable.value.copy(monitorError = "即時數值讀取失敗，稍後會自動重試。", temperatures = readings,
                        temperatureHistory = series, temperatureNowMs = now)
                }
                delay(2000)
            }
        }
        monitor?.invokeOnCompletion {
            val last = mutable.value.snapshot
            if (last.sampledAtMillis != null) WidgetUpdates.inBackground { WidgetUpdates.publishAll(getApplication(), last) }
        }
    }
    /**
     * No window of the app is visible any more, and it is not just being rebuilt for another size. Closing a foldable or
     * pressing the power button stops the window as well, so a running charging test or privileged read goes on
     * until the phone is really used for something else. How long that works with the screen off is up to the system.
     * Other screens of the app, like the settings of a widget, do not count as something else.
     */
    fun onAppHidden() {
        if (monitor?.isActive != true) return
        hidden = true; inUseElsewhereSince = null; interimSavedAt = null
        if (measuring()) keepInterimResult() else stopMonitoring()
    }
    private fun stopMonitoring() {
        monitor?.cancel()
        monitor = null
        finishChargingTest("已離開 App，檢測已結束。")
        cancelPrivileged()
    }
    private fun measuring() = mutable.value.chargingTest.active || privilegedJob?.isActive == true
    private fun mayStayHidden(): Boolean {
        if (!measuring()) return false
        val app = getApplication<Application>()
        if ((app as? GalaxyBoxApplication)?.screens?.any == true || app.getSystemService(PowerManager::class.java)?.isInteractive == false ||
            app.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) {
            inUseElsewhereSince = null
            return true
        }
        val now = SystemClock.elapsedRealtime()
        val since = inUseElsewhereSince ?: now.also { inUseElsewhereSince = it }
        return now - since < LEFT_AFTER_MS
    }
    /** The system may end a hidden app without a word. What the test has measured by then stays in the records. */
    private fun keepInterimResult() {
        val now = SystemClock.elapsedRealtime()
        if (interimSavedAt?.let { now - it < INTERIM_EVERY_MS } == true) return
        interimSavedAt = now
        val test = mutable.value.chargingTest
        if (!test.active) return
        val history = test.recorded(measuredSoFar(test))
        if (history != test.history) chargingTestHistory.save(history)
    }

    fun startChargingTest() {
        val current = mutable.value
        if (current.chargingTest.active) return
        val reading = current.snapshot.chargingPower
        val now = System.currentTimeMillis()
        val message = when {
            !reading.fresh(now) -> "正在等待電池資料。"
            reading.full -> "電池已充滿。"
            reading.connected != true -> "請先接上充電器。"
            reading.statusCode != BatteryManager.BATTERY_STATUS_CHARGING -> "已接電，但目前未充電。"
            else -> null
        }
        if (message != null) {
            mutable.update { it.copy(chargingTest = it.chargingTest.copy(message = message)) }
            return
        }
        chargingTestStart = SystemClock.elapsedRealtime()
        chargingTestOptions = reading.testOptions()
        val test = ChargingTestState(active = true,
            result = ChargingTestResult(startedAt = now, startPercent = reading.batteryPercent),
            history = current.chargingTest.history).addReading(reading, 0)
        mutable.update { it.copy(chargingTest = test) }
    }

    fun stopChargingTest() = finishChargingTest("檢測已結束。")

    /** Removes one record for good. If it is the test that has just ended, its result leaves the screen as well. */
    fun deleteChargingTest(startedAt: Long) {
        val test = mutable.value.chargingTest
        val history = test.history.filterNot { it.startedAt == startedAt }
        if (history.size == test.history.size) return
        chargingTestHistory.save(history)
        val shown = !test.active && test.result?.startedAt == startedAt
        mutable.update { it.copy(chargingTest = if (shown) ChargingTestState(history = history) else test.copy(history = history)) }
    }

    private fun sampleChargingTest(reading: ChargingPowerReading?) {
        val current = mutable.value.chargingTest
        if (!current.active) return
        val stop = when {
            reading?.connected == false -> "電源已拔除，檢測已結束。"
            reading?.full == true -> "電池已充滿，檢測已結束。"
            reading != null && reading.testOptions() != chargingTestOptions -> "電池讀取設定已變更，檢測已結束。"
            else -> null
        }
        if (stop != null) finishChargingTest(stop)
        else {
            val elapsed = SystemClock.elapsedRealtime() - chargingTestStart
            val available = reading?.takeIf { it.connected == true }
            mutable.update { it.copy(chargingTest = current.addReading(available, elapsed)) }
        }
    }

    private fun finishChargingTest(message: String) {
        val test = mutable.value.chargingTest
        if (!test.active) return
        val completed = measuredSoFar(test)
        val history = test.recorded(completed)
        mutable.update { it.copy(chargingTest = test.copy(active = false, result = completed, history = history, message = message)) }
        if (history != test.history) chargingTestHistory.save(history)
    }
    private fun measuredSoFar(test: ChargingTestState) =
        test.result?.copy(durationMs = SystemClock.elapsedRealtime() - chargingTestStart, points = test.points)
    private fun ChargingTestState.recorded(result: ChargingTestResult?) =
        if (result != null && result.samples > 0) (listOf(result) + history).take(20) else history

    private fun ChargingPowerReading.testOptions() = Triple(invertCurrent, estimateVoltageEnabled, dualCell)
    fun rescanGpuSources() { repository.rescanGpuSources(); repository.rescanTemperatureSources() }
    fun rescanTemperatureSources() { repository.rescanTemperatureSources() }
    fun setTemperatureVisible(visible: Boolean) { temperatureVisible = visible }
    override fun onCleared() { stopMonitoring(); shizukuClient.close(); super.onCleared() }
    companion object {
        /** Switching screens while folding takes a moment; whoever uses the phone this long without the app has left it. */
        internal const val LEFT_AFTER_MS = 6_000L
        internal const val CYCLES_GOOD_FOR_MS = 3_600_000L
        internal fun cyclesDue(cycles: Reading?, readAt: List<Long?>, now: Long): Boolean = cycles != null && BatteryPresentation.needsAdb(cycles) &&
            readAt.none { it != null && now - it in 0 until CYCLES_GOOD_FOR_MS }
        internal const val INTERIM_EVERY_MS = 30_000L
    }
}
