package dev.galaxy.toolbox.ui

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * How the picture is fitted to one screen, in the natural orientation of that screen: radii clockwise from the top left corner
 * and the distance to the edges. The outer and the inner screen of a foldable have different corners, so each keeps its own.
 */
internal data class FilmFit(val manual: Boolean = false, val corners: List<Float> = listOf(0f, 0f, 0f, 0f),
    val insetX: Float = 0f, val insetY: Float = 0f)

/** What the person has chosen for the test picture. [fits] is ordered by use and keyed by [PanelGeometry.key]. */
internal data class FilmSettings(val background: Int = 0, val ink: Int = 0, val border: Float = 4f, val cross: Boolean = true,
    val grid: Boolean = false, val label: String = "Galaxy Box", val showLabel: Boolean = true, val fits: Map<String, FilmFit> = emptyMap())

internal class FilmSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("film_assistant", Context.MODE_PRIVATE)

    fun read(): FilmSettings {
        val basic = FilmSettings()
        return runCatching {
            FilmSettings(preferences.getInt("background", basic.background), preferences.getInt("ink", basic.ink),
                preferences.getFloat("border", basic.border), preferences.getBoolean("cross", basic.cross),
                preferences.getBoolean("grid", basic.grid), preferences.getString("label", null) ?: basic.label,
                preferences.getBoolean("show_label", basic.showLabel), readFits())
        }.getOrDefault(basic)
    }

    private fun readFits(): Map<String, FilmFit> {
        val saved = runCatching { JSONObject(preferences.getString("fits", null) ?: "{}") }.getOrElse { JSONObject() }
        return buildMap {
            saved.keys().forEach { screen ->
                runCatching {
                    val item = saved.getJSONObject(screen)
                    val corners = item.getJSONArray("corners")
                    put(screen, FilmFit(item.getBoolean("manual"), List(4) { corners.getDouble(it).toFloat() },
                        item.getDouble("x").toFloat(), item.getDouble("y").toFloat()))
                }
            }
        }
    }

    /** Can be called for every step of a slider: the phone only writes the last state to its storage. */
    fun save(settings: FilmSettings) {
        val fits = JSONObject()
        settings.fits.entries.toList().takeLast(12).forEach { (screen, fit) ->
            fits.put(screen, JSONObject().put("manual", fit.manual).put("corners", JSONArray(fit.corners.map { it.toDouble() }))
                .put("x", fit.insetX.toDouble()).put("y", fit.insetY.toDouble()))
        }
        preferences.edit {
            putInt("background", settings.background); putInt("ink", settings.ink); putFloat("border", settings.border)
            putBoolean("cross", settings.cross); putBoolean("grid", settings.grid)
            putString("label", settings.label); putBoolean("show_label", settings.showLabel)
            putString("fits", fits.toString())
        }
    }
}
