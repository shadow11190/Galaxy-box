package dev.galaxy.toolbox.ui

import android.content.Context
import androidx.core.content.edit
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** A damaged file, for example from an interrupted restore, is replaced by the copy in the preferences. */
private val Context.appearanceDataStore by preferencesDataStore(name = "appearance_v1",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() })

internal data class AppAppearance(
    val style: AppStyle = AppStyle.LIQUID_GLASS,
    val glassEnabled: Boolean = true,
    val reduceTransparency: Boolean = false,
    val glassAreas: Set<GlassArea> = GlassArea.initial,
)

/** Only appearance settings live here; existing hardware and widget stores are untouched. */
internal class AppearanceRepository(context: Context) {
    private val application = context.applicationContext
    /** The data store answers only after the first frame. These preferences hold a copy that can be read before it. */
    private val legacy = application.getSharedPreferences("display", Context.MODE_PRIVATE)

    private companion object {
        val STYLE = stringPreferencesKey("app_style")
        val GLASS = booleanPreferencesKey("glass_enabled")
        val REDUCED = booleanPreferencesKey("reduce_transparency")
        const val COPY_STYLE = "visual_style"
        const val COPY_GLASS = "liquid_glass"
        const val COPY_REDUCED = "reduce_transparency"
        /** One key for every area, the same in both places. An area that is new to an older setting starts as intended. */
        fun copyOf(area: GlassArea) = "glass_area_${area.key}"
        val AREAS = GlassArea.entries.associateWith { booleanPreferencesKey(copyOf(it)) }
    }

    fun legacySettings() = AppAppearance(
        style = AppStyle.fromPreference(legacy.getString(COPY_STYLE, null)),
        glassEnabled = legacy.getBoolean(COPY_GLASS, true),
        reduceTransparency = legacy.getBoolean(COPY_REDUCED, false),
        glassAreas = GlassArea.entries.filter { legacy.getBoolean(copyOf(it), it.initially) }.toSet(),
    )

    val settings: Flow<AppAppearance> = application.appearanceDataStore.data.map(::appearance)

    private fun appearance(stored: Preferences): AppAppearance {
        val fallback = legacySettings()
        return AppAppearance(
            style = AppStyle.fromPreference(stored[STYLE] ?: fallback.style.preferenceValue),
            glassEnabled = stored[GLASS] ?: fallback.glassEnabled,
            reduceTransparency = stored[REDUCED] ?: fallback.reduceTransparency,
            glassAreas = GlassArea.entries.filter { stored[AREAS.getValue(it)] ?: (it in fallback.glassAreas) }.toSet(),
        )
    }

    /**
     * Fill absent keys once; preserving the old SharedPreferences keeps older installs safe. Choices made before the
     * copy existed are written back to it, so that the next start already begins with them.
     */
    suspend fun migrateLegacy() {
        val stored = application.appearanceDataStore.edit { current ->
            val fallback = legacySettings()
            if (current[STYLE] == null) current[STYLE] = fallback.style.preferenceValue
            if (current[GLASS] == null) current[GLASS] = fallback.glassEnabled
            if (current[REDUCED] == null) current[REDUCED] = fallback.reduceTransparency
            AREAS.forEach { (area, key) -> if (current[key] == null) current[key] = area in fallback.glassAreas }
        }
        val chosen = appearance(stored)
        if (chosen != legacySettings()) legacy.edit {
            putString(COPY_STYLE, chosen.style.preferenceValue)
            putBoolean(COPY_GLASS, chosen.glassEnabled)
            putBoolean(COPY_REDUCED, chosen.reduceTransparency)
            GlassArea.entries.forEach { putBoolean(copyOf(it), it in chosen.glassAreas) }
        }
    }

    suspend fun setStyle(style: AppStyle) {
        legacy.edit { putString(COPY_STYLE, style.preferenceValue) }
        application.appearanceDataStore.edit { it[STYLE] = style.preferenceValue }
    }

    suspend fun setGlassEnabled(enabled: Boolean) {
        legacy.edit { putBoolean(COPY_GLASS, enabled) }
        application.appearanceDataStore.edit { it[GLASS] = enabled }
    }

    suspend fun setReduceTransparency(enabled: Boolean) {
        legacy.edit { putBoolean(COPY_REDUCED, enabled) }
        application.appearanceDataStore.edit { it[REDUCED] = enabled }
    }

    suspend fun setGlassArea(area: GlassArea, enabled: Boolean) {
        legacy.edit { putBoolean(copyOf(area), enabled) }
        application.appearanceDataStore.edit { it[AREAS.getValue(area)] = enabled }
    }
}
