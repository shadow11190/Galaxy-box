package dev.galaxy.toolbox.widgets

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.TrafficStats
import android.text.format.DateFormat
import androidx.core.content.edit
import dev.galaxy.toolbox.data.DeviceNames
import dev.galaxy.toolbox.data.BrandMarks
import dev.galaxy.toolbox.data.HardwareCatalog
import dev.galaxy.toolbox.data.HardwareRepository
import dev.galaxy.toolbox.model.Snapshot
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class OverviewWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.OVERVIEW }
class BatteryWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.BATTERY }
class ResourcesWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.RESOURCES }
class WideWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.WIDE }
class StripWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.STRIP }
class SingleWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.SINGLE }
class RowWidgetProvider : GalaxyWidgetProvider() { override val kind = WidgetKind.ROW }

abstract class GalaxyWidgetProvider : AppWidgetProvider() {
    abstract val kind: WidgetKind
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext
        work { WidgetUpdates.update(app, kind) }
    }
    /** Comes for every step while a widget is being resized. Steps that are still waiting are answered together. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val app = context.applicationContext
        if (resized.add(id)) work { resized.remove(id); WidgetUpdates.resize(app, kind, id) }
    }
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            // Further taps are ignored until the first one is answered.
            WidgetUpdates.REFRESH -> if (sampling.add(kind)) work { try { WidgetUpdates.refresh(app, kind, byHand = true) } finally { sampling.remove(kind) } }
            Intent.ACTION_LOCALE_CHANGED -> work { WidgetUpdates.redraw(app) }
            // Some phones also report every little correction of their clock. That changes nothing here and costs nothing.
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED -> work { WidgetUpdates.follow(app) }
            else -> super.onReceive(context, intent)
        }
    }
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val store = WidgetSettingsStore(context)
        appWidgetIds.forEach(store::delete)
    }
    /** The home screen of another phone has come here, and its widgets have got new numbers. Android asks for their update right afterwards. */
    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        WidgetSettingsStore(context).restore(oldWidgetIds, newWidgetIds)
        if (Build.VERSION.SDK_INT >= 30) newWidgetIds.forEach { id ->
            AppWidgetManager.getInstance(context).updateAppWidgetOptions(id, Bundle().apply { putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true) })
        }
    }
    /** The last widget of this kind is gone. */
    override fun onDisabled(context: Context) {
        val app = context.applicationContext
        work { WidgetUpdates.forget(app, kind) }
    }
    /** Android wants to hear within ten seconds that a tap has been dealt with. Work that takes longer goes on without its protection. */
    private fun work(task: () -> Unit) {
        val pending = goAsync()
        val waiting = AtomicBoolean(true)
        val finish = Runnable { if (waiting.compareAndSet(true, false)) pending?.finish() }
        main.postDelayed(finish, PATIENCE_MILLIS)
        WidgetUpdates.inBackground { try { task() } finally { main.removeCallbacks(finish); finish.run() } }
    }
    companion object {
        private const val PATIENCE_MILLIS = 8_000L
        private val main = Handler(Looper.getMainLooper())
        private val resized = ConcurrentHashMap.newKeySet<Int>()
        private val sampling = ConcurrentHashMap.newKeySet<WidgetKind>()
    }
}

object WidgetUpdates {
    const val REFRESH = "dev.galaxy.toolbox.widget.REFRESH"
    /** The shown time has no seconds, so the turning sign stays long enough to be seen; it starts as a mere dot. */
    private const val BUSY_MILLIS = 900L
    /** Values up to this age are shown again while a widget is only being resized, and in one that has just been added. */
    private const val RECENT_MILLIS = 60_000L
    /** What the update of one kind of widget has read is new enough for the updates of all others that follow. */
    private const val SHARED_MILLIS = 300_000L
    /** A new wallpaper reports its colors in several steps, and a moving one again and again. */
    private const val SETTLE_MILLIS = 1_200L
    private const val REDRAW_MILLIS = 15_000L
    private class Recent(val data: WidgetPresentation, val time: Long)
    private val recent = ConcurrentHashMap<WidgetKind, Recent>()
    /** The widgets this process has drawn. */
    private val drawn = ConcurrentHashMap.newKeySet<Int>()
    /** All widgets are drawn one after the other, so an older picture never replaces a newer one. */
    private val worker = Executors.newSingleThreadScheduledExecutor { runnable -> Thread(runnable, "GalaxyBoxWidget").apply { isDaemon = true } }
    private val redrawing = AtomicBoolean()
    @Volatile private var redrawn = -REDRAW_MILLIS

    internal fun inBackground(task: () -> Unit) = worker.execute { runCatching(task) }

    fun providerClass(kind: WidgetKind): Class<out GalaxyWidgetProvider> = when (kind) {
        WidgetKind.OVERVIEW -> OverviewWidgetProvider::class.java
        WidgetKind.BATTERY -> BatteryWidgetProvider::class.java
        WidgetKind.RESOURCES -> ResourcesWidgetProvider::class.java
        WidgetKind.WIDE -> WideWidgetProvider::class.java
        WidgetKind.STRIP -> StripWidgetProvider::class.java
        WidgetKind.SINGLE -> SingleWidgetProvider::class.java
        WidgetKind.ROW -> RowWidgetProvider::class.java
    }
    fun component(context: Context, kind: WidgetKind) = ComponentName(context, providerClass(kind))

    /** [byHand]: somebody tapped the button and wants to see that something happens. */
    fun refresh(context: Context, kind: WidgetKind, byHand: Boolean = false) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(component(context, kind))
        if (ids.isEmpty()) return
        val before = if (byHand) recent[kind]?.data ?: LastValues.load(context, kind) else null
        if (before != null) publish(context, manager, kind, ids, before, busy = true)
        val turning = SystemClock.elapsedRealtime()
        val data = read(context, manager, kind, ids, WidgetDataReader.sample(context), fresh = true)
        if (before != null) SystemClock.sleep((turning + BUSY_MILLIS - SystemClock.elapsedRealtime()).coerceIn(0, BUSY_MILLIS))
        publish(context, manager, kind, ids, data)
    }
    /** Android asks for new values, for every kind of widget on its own. The first one reads the phone for all of them, so they also show the same moment. */
    fun update(context: Context, kind: WidgetKind) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(component(context, kind))
        if (ids.isEmpty()) return
        if (!showAgain(context, manager, kind, ids, if (ids.all(drawn::contains)) SHARED_MILLIS else RECENT_MILLIS)) refreshAll(context)
    }
    /** Every widget with new values. */
    fun refreshAll(context: Context) = publishAll(context, WidgetDataReader.sample(context), fresh = true)
    /** One widget got another size: arrange it again at once, without asking the hardware. */
    fun resize(context: Context, kind: WidgetKind, id: Int) {
        if (!showAgain(context, AppWidgetManager.getInstance(context), kind, intArrayOf(id), RECENT_MILLIS)) refresh(context, kind)
    }
    /** Draws widgets with the values that are known, unless these are older than [age] or do not say what is needed. */
    private fun showAgain(context: Context, manager: AppWidgetManager, kind: WidgetKind, ids: IntArray, age: Long): Boolean {
        val known = recent[kind]?.takeIf { SystemClock.elapsedRealtime() - it.time in 0..age }?.data ?: return false
        if (!known.knowsDevices && ids.any { showsDevices(context, manager, kind, it) }) return false
        publish(context, manager, kind, ids, known)
        return true
    }
    /** No widget of this kind is left. */
    fun forget(context: Context, kind: WidgetKind) {
        recent.remove(kind)
        LastValues.delete(context, kind)
    }
    /** The same values once more: another wallpaper, font size or language needs new pictures. */
    fun redraw(context: Context) {
        // Only a process that has just been started does not know any values yet.
        val snapshot by lazy { WidgetDataReader.sample(context) }
        forAll(context) { manager, kind, ids -> publish(context, manager, kind, ids, recent[kind]?.data ?: read(context, manager, kind, ids, snapshot, fresh = false)) }
        WidgetPreviews.update(context)
    }
    /**
     * Glass and text colors suit one wallpaper. While the app's process is awake a new one is answered at once. Otherwise all widgets follow
     * together as soon as anything wakes the app: the next update of any of them, a tap on its button, or somebody opening the app.
     */
    fun followWallpaper(context: Context) {
        inBackground { follow(context) }
        if (Build.VERSION.SDK_INT < 27) return
        inBackground {
            WallpaperManager.getInstance(context).addOnColorsChangedListener({ _, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0 && redrawing.compareAndSet(false, true)) worker.schedule({
                    redrawing.set(false)
                    redrawn = SystemClock.elapsedRealtime()
                    runCatching { redraw(context) }
                }, (redrawn + REDRAW_MILLIS - SystemClock.elapsedRealtime()).coerceIn(SETTLE_MILLIS, REDRAW_MILLIS), TimeUnit.MILLISECONDS)
            }, Handler(Looper.getMainLooper()))
        }
    }
    /** Draws all widgets again if they were drawn for something else than there is now. */
    fun follow(context: Context) {
        if (installed(context).isNotEmpty() && WidgetSettingsStore(context).drawnFor != surroundings(context)) redraw(context)
    }
    /** Every widget with the values of [snapshot]; null when the phone could not be read. [fresh] asks for connected devices once again as well. */
    fun publishAll(context: Context, snapshot: Snapshot?, fresh: Boolean = false) {
        var ask = fresh
        forAll(context) { manager, kind, ids ->
            val data = read(context, manager, kind, ids, snapshot, ask)
            if (data.knowsDevices) ask = false
            publish(context, manager, kind, ids, data)
        }
        WidgetPreviews.update(context)
    }
    /** Draws every widget and remembers what for. */
    private fun forAll(context: Context, draw: (AppWidgetManager, WidgetKind, IntArray) -> Unit) {
        val surroundings = surroundings(context)
        val manager = AppWidgetManager.getInstance(context)
        WidgetKind.entries.forEach { kind ->
            val ids = manager.getAppWidgetIds(component(context, kind))
            if (ids.isNotEmpty()) draw(manager, kind, ids)
        }
        WidgetSettingsStore(context).drawnFor = surroundings
    }
    /** The clock of a widget follows the time zone and the choice of 12 or 24 hours by itself, the time of the sample is written once. */
    private fun surroundings(context: Context) = context.resources.configuration.let {
        "${WidgetWallpaper.read(context)} ${it.fontScale} ${it.densityDpi} ${it.uiMode and Configuration.UI_MODE_NIGHT_MASK} " +
            "${TimeZone.getDefault().id} ${DateFormat.is24HourFormat(context)}" }
    fun kindFor(context: Context, id: Int): WidgetKind? {
        val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(id) ?: return null
        return WidgetKind.entries.firstOrNull { component(context, it) == info.provider }
    }
    fun installed(context: Context): List<Pair<Int, WidgetKind>> {
        val manager = AppWidgetManager.getInstance(context)
        return WidgetKind.entries.flatMap { kind -> manager.getAppWidgetIds(component(context, kind)).map { it to kind } }
    }

    /** Without a [snapshot] the last values stay together with their time, so one attempt that failed does not turn everything into dashes. */
    private fun read(context: Context, manager: AppWidgetManager, kind: WidgetKind, ids: IntArray, snapshot: Snapshot?, fresh: Boolean): WidgetPresentation {
        val known = if (snapshot != null) null else recent[kind]?.data?.takeIf { it.sampledAtMillis != null } ?: LastValues.load(context, kind)
        val data = known?.copy(failed = true) ?: WidgetDataReader.presentation(context, snapshot ?: Snapshot(), kind,
            devices = ids.any { showsDevices(context, manager, kind, it) }, fresh = fresh)
        recent[kind] = Recent(data, SystemClock.elapsedRealtime())
        if (!data.failed && data.sampledAtMillis != null) LastValues.save(context, kind, data)
        return data
    }

    /** Asking Bluetooth takes up to a second, so only widgets that can show the answer do it. */
    private fun showsDevices(context: Context, manager: AppWidgetManager, kind: WidgetKind, id: Int) = kind == WidgetKind.STRIP ||
        WidgetSettingsStore(context).load(id, kind).let { if (it.automatic) WidgetSizes.haveRoomForDevices(manager.getAppWidgetOptions(id), kind) else it.showDevices }

    private fun publish(context: Context, manager: AppWidgetManager, kind: WidgetKind, ids: IntArray, data: WidgetPresentation, busy: Boolean = false) {
        drawn += ids.toList()
        val wallpaper = WidgetWallpaper.read(context)
        ids.forEach { id ->
            val settings = WidgetSettingsStore(context).load(id, kind)
            val composer = WidgetComposer(context, kind, id, data, settings, wallpaper = wallpaper, busy = busy)
            val options = manager.getAppWidgetOptions(id)
            // Some systems do not take all sizes together. One size is better than a widget that stays as it was, and never a reason to skip the others.
            runCatching { manager.updateAppWidget(id, WidgetSizes.remoteViews(options, kind, composer::views)) }
                .onFailure { runCatching { manager.updateAppWidget(id, WidgetSizes.simple(options, kind, composer::views)) } }
        }
    }
}

object WidgetDataReader {
    private data class DeviceLabel(val model: String, val mark: String?)
    @Volatile private var resolvedDevice: DeviceLabel? = null
    /** Finding the name of the phone means reading very long tables, so it is kept until the system or the app has been updated. */
    private fun device(context: Context): DeviceLabel = resolvedDevice ?: run {
        val store = context.getSharedPreferences("widget_device", Context.MODE_PRIVATE)
        val version = "${Build.FINGERPRINT} ${context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime}"
        val kept = if (store.getString("version", null) == version) store.getString("model", null)?.let { DeviceLabel(it, store.getString("mark", null)) } else null
        (kept ?: run {
            val found = runCatching { HardwareCatalog.identity(context, reports = emptyList()).name }
            val verified = found.getOrNull()?.takeUnless { it.isBlank() || it == "—" || DeviceNames.looksLikeModelCode(it, Build.MODEL) }
            DeviceLabel(verified ?: Build.MODEL.takeUnless { it.isBlank() || it == Build.UNKNOWN } ?: "—",
                verified?.let { BrandMarks.resolve(Build.MANUFACTURER, Build.BRAND, it) }).also {
                if (found.isSuccess) store.edit { putString("version", version); putString("model", it.model); putString("mark", it.mark) }
            }
        }).also { resolvedDevice = it }
    }
    /** [devices] adds the phone and everything connected to it; [fresh] asks again instead of using an answer of the last two minutes. */
    fun presentation(context: Context, snapshot: Snapshot, kind: WidgetKind = WidgetKind.OVERVIEW, devices: Boolean = false, fresh: Boolean = false): WidgetPresentation {
        val traffic = runCatching {
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            if (rx < 0 || tx < 0) null else Math.addExact(rx, tx)
        }.getOrNull()
        val label = if (kind == WidgetKind.STRIP) null else device(context)
        val base = WidgetPresentation.from(snapshot, model = label?.model ?: "—", trafficBytes = traffic,
            brandMark = label?.mark, uptimeMillis = SystemClock.elapsedRealtime())
        if (!devices) return base
        val remote = ConnectedBatteryReader.read(context, fresh)
        return base.copy(connectedBatteries = listOf(ConnectedBattery("手機", snapshot.batteryPercent?.takeIf { it in 0..100 }, ConnectedBattery.Kind.PHONE)) + remote.devices,
            accessoryStatus = remote.status)
    }
    /** Null when the phone could not be read. */
    internal fun sample(context: Context): Snapshot? = runCatching { HardwareRepository(context).sample(includeGpu = false) }.getOrNull()
    /** For the previews, which can show every size. When the phone cannot be read, the values [before] stay. */
    fun read(context: Context, kind: WidgetKind = WidgetKind.OVERVIEW, before: WidgetPresentation? = null): WidgetPresentation {
        val snapshot = sample(context)
        if (snapshot == null && before?.sampledAtMillis != null) return before.copy(failed = true)
        return presentation(context, snapshot ?: Snapshot(), kind, devices = true, fresh = kind == WidgetKind.STRIP)
    }
}
