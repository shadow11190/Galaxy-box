package dev.galaxy.toolbox.widgets

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.UUID

class WidgetSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("widget_settings_v1", Context.MODE_PRIVATE)
    init { receive(context.getSharedPreferences("widget_device", Context.MODE_PRIVATE)) }
    fun load(id: Int, kind: WidgetKind) = WidgetSettings.decode(preferences.all.filterKeys { it.startsWith("$id/") }
        .mapKeys { it.key.substringAfter('/') }.mapValues { it.value.toString() }, kind)
    fun save(id: Int, settings: WidgetSettings) {
        require(id > 0)
        preferences.edit { settings.encode().forEach { (key, value) -> putString("$id/$key", value) } }
    }
    fun delete(id: Int) { preferences.edit { preferences.all.keys.filter { it.startsWith("$id/") }.forEach(::remove) } }
    /**
     * Settings from a backup belong to widgets of another phone. Here their numbers may be those of quite different widgets, so the settings
     * wait under other names until Android tells which widget has got which number. A backup only takes this file along, but not [here];
     * that shows where the settings are from.
     */
    private fun receive(here: SharedPreferences) {
        synchronized(WidgetSettingsStore::class.java) {
            val owner = preferences.getString(OWNER, null)
            if (owner != null && owner == here.getString(OWNER, null)) return
            val me = UUID.randomUUID().toString()
            here.edit(commit = true) { putString(OWNER, me) }
            preferences.edit(commit = true) {
                // Without an owner they were stored by a version before 0.7.7, and these never took part in a backup.
                if (owner != null) {
                    val brought = preferences.all.filterKeys { it.first().isDigit() }
                    preferences.all.keys.filter { it.startsWith(BROUGHT) || it in brought }.forEach(::remove)
                    brought.forEach { (key, value) -> putString(BROUGHT + key, value.toString()) }
                }
                putString(OWNER, me)
            }
        }
    }
    /** The widgets that had the numbers [old] on the other phone have the numbers [new] here. */
    fun restore(old: IntArray, new: IntArray) {
        val all = preferences.all
        preferences.edit {
            for ((from, to) in old.zip(new)) for ((key, value) in all) if (key.startsWith("$BROUGHT$from/")) putString("$to/${key.substringAfterLast('/')}", value.toString())
        }
    }
    /** Wallpaper, text size and way of writing the time that all widgets were last drawn for. */
    var drawnFor: String?
        get() = preferences.getString("drawn_for", null)
        set(value) = preferences.edit { putString("drawn_for", value) }
    /** Somebody does not want the widgets to show connected devices. */
    var devicesRefused: Boolean
        get() = preferences.getBoolean("devices_refused", false)
        set(value) = preferences.edit { putBoolean("devices_refused", value) }
    private companion object {
        const val OWNER = "phone"
        const val BROUGHT = "brought/"
    }
}
