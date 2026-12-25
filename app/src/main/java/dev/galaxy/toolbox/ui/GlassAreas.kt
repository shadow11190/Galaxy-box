package dev.galaxy.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The parts of the app that can be glass, each with a switch of its own. The [key] is stored with the choice and must stay
 * as it is. Cards begin as plain surfaces: glass only pays off there with a background picture to look through to.
 */
internal enum class GlassArea(val key: String, val label: String, val initially: Boolean = true) {
    NAVIGATION("navigation", "導覽列"),
    HEADER("header", "右上角按鈕"),
    TABS("tabs", "分頁列"),
    CARDS("cards", "內容卡片", initially = false),
    SETTINGS("settings", "設定面板"),
    DIALOGS("dialogs", "對話框");

    companion object {
        val initial: Set<GlassArea> = entries.filter { it.initially }.toSet()
    }
}

/** Where the person wants glass. Counts only while glass is switched on at all. */
internal val LocalGlassAreas = staticCompositionLocalOf { GlassArea.initial }

@Composable internal fun glassTier(area: GlassArea): GlassTier =
    if (area in LocalGlassAreas.current) LocalGlassTier.current else GlassTier.OFF

/** Everything inside belongs to [area] and is a plain surface if its glass is switched off. */
@Composable internal fun GlassAreaContent(area: GlassArea, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalGlassTier provides glassTier(area), content = content)
