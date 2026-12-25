package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.widgets.*
import dev.galaxy.toolbox.model.Snapshot
import org.junit.Assert.*
import org.junit.Test

class WidgetSettingsTest {
    @Test fun transparentRemovesEveryDecorativeLayerRegardlessOfStoredOpacity() {
        listOf(0, 40, 100).forEach { opacity ->
            val s = WidgetSettings(background = WidgetBackground.TRANSPARENT, opacity = opacity)
            assertFalse(s.drawsBackground); assertFalse(s.drawsDecoration)
        }
    }
    @Test fun solidHasNoGlassDecorationAndZeroOpacityIsTrulyEmpty() {
        assertFalse(WidgetSettings(background = WidgetBackground.SOLID).drawsDecoration)
        assertFalse(WidgetSettings(opacity = 0).drawsBackground)
        assertFalse(WidgetSettings(opacity = 0).drawsDecoration)
    }
    @Test fun settingsRoundTripAllChoicesAndEmptyFieldSelection() {
        val s = WidgetSettings(WidgetBackground.TRANSPARENT, 35, 0xFF112233.toInt(), 0xFF445566.toInt(), 0xFF778899.toInt(), false, false, emptySet(), WidgetClick.NONE,
            tone = WidgetTone.LIGHT, showDevices = true)
        assertEquals(s, WidgetSettings.decode(s.encode(), WidgetKind.OVERVIEW))
        for (kind in WidgetKind.entries) for (settings in listOf(WidgetSettings.defaults(kind), WidgetSettings.defaults(kind).copy(automatic = false), WidgetSettings.defaults(kind).copy(automatic = true)))
            assertEquals("$kind", settings, WidgetSettings.decode(settings.encode(), kind))
    }
    @Test fun malformedSettingsFallbackAndIgnoreFutureUnknownFields() {
        val s = WidgetSettings.decode(mapOf("background" to "future", "opacity" to "190", "clock" to "maybe", "fields" to "MEMORY,new", "click" to "new"), WidgetKind.BATTERY)
        assertEquals(WidgetBackground.GLASS, s.background)
        assertEquals(100, s.opacity)
        assertFalse(s.showClock)
        assertEquals(setOf(WidgetField.MEMORY), s.fields)
    }
    @Test fun everyKindIsClearGlassThatFillsItself() {
        for (kind in WidgetKind.entries) {
            val settings = WidgetSettings.defaults(kind)
            assertEquals("$kind", WidgetBackground.GLASS, settings.background)
            assertEquals("$kind", WidgetSettings.DEFAULT_OPACITY, settings.opacity)
            assertTrue("$kind", settings.drawsDecoration)
            assertNull("$kind", settings.backgroundColor); assertNull("$kind", settings.textColor); assertNull("$kind", settings.accentColor)
            // The widget of devices has no choice of values.
            assertEquals("$kind", kind != WidgetKind.STRIP, settings.automatic)
        }
        val full = WidgetSettings.defaults(WidgetKind.OVERVIEW)
        assertTrue(full.showClock); assertTrue(full.showModel)
        assertTrue(full.fields.containsAll(listOf(WidgetField.MEMORY, WidgetField.STORAGE, WidgetField.BATTERY, WidgetField.TEMPERATURE)))
        assertEquals(setOf(WidgetField.BATTERY, WidgetField.TEMPERATURE), WidgetSettings.defaults(WidgetKind.BATTERY).fields)
    }

    /** As version 0.7.5 stored them: every value of a widget, colors as numbers, no version. */
    private fun stored(background: String = "GLASS", opacity: Int = 80, color: Long = 0xFF162237, text: Long = 0xFFEDF3FF, accent: Long = 0xFF76E1C3,
        clock: Boolean = true, model: Boolean = true, fields: String = "BATTERY,TEMPERATURE,MEMORY,STORAGE", click: String = "APP") = mapOf("background" to background,
        "opacity" to "$opacity", "backgroundColor" to "${color.toInt()}", "textColor" to "${text.toInt()}", "accentColor" to "${accent.toInt()}",
        "clock" to "$clock", "model" to "$model", "fields" to fields, "click" to click, "rows" to "3", "columns" to "3")

    @Test fun widgetsOfTheLastVersionBecomeClearGlassWhenNobodyChangedThem() {
        assertEquals(WidgetSettings.defaults(WidgetKind.OVERVIEW), WidgetSettings.decode(stored(), WidgetKind.OVERVIEW))
        val strip = WidgetSettings.decode(stored(opacity = 90, color = 0xFF202936, clock = false, model = false, fields = "", click = "SETTINGS"), WidgetKind.STRIP)
        assertEquals(WidgetSettings.DEFAULT_OPACITY, strip.opacity)
        assertNull(strip.backgroundColor)
        assertEquals("The settings were only its usual action because they led to the permission", WidgetClick.APP, strip.click)
        val light = WidgetSettings.decode(stored(color = 0xFFF8FBFD, text = 0xFF142537, accent = 0xFF096B56), WidgetKind.OVERVIEW)
        assertEquals("The light color set stays light", WidgetTone.LIGHT, light.tone)
        assertNull(light.backgroundColor); assertNull(light.textColor)
    }
    /** Stored by the version before this one, where the widget of devices opened its settings. */
    @Test fun theWidgetOfDevicesOpensTheAppNow() {
        assertEquals(WidgetClick.APP, WidgetSettings.defaults(WidgetKind.STRIP).click)
        fun stored(version: String, click: WidgetClick, kind: WidgetKind) = WidgetSettings.decode(WidgetSettings.defaults(kind).copy(click = click).encode() + ("version" to version), kind).click
        assertEquals(WidgetClick.APP, stored("2", WidgetClick.SETTINGS, WidgetKind.STRIP))
        assertEquals("Chosen from now on", WidgetClick.SETTINGS, stored("3", WidgetClick.SETTINGS, WidgetKind.STRIP))
        for (click in listOf(WidgetClick.REFRESH, WidgetClick.NONE)) assertEquals(click, stored("2", click, WidgetKind.STRIP))
        assertEquals("Everywhere else it was a choice", WidgetClick.SETTINGS, stored("2", WidgetClick.SETTINGS, WidgetKind.OVERVIEW))
    }
    @Test fun chosenColorsContentsAndActionsOfTheLastVersionStay() {
        val own = WidgetSettings.decode(stored("SOLID", 65, 0xFF7A1B9C, 0xFFFFEE00, 0xFF00FF88, clock = false, fields = "MEMORY,CPU", click = "NONE"), WidgetKind.OVERVIEW)
        assertEquals(WidgetSettings(WidgetBackground.SOLID, 65, 0xFF7A1B9C.toInt(), 0xFFFFEE00.toInt(), 0xFF00FF88.toInt(), false, true, setOf(WidgetField.MEMORY, WidgetField.CPU), WidgetClick.NONE), own)
        assertEquals(WidgetBackground.TRANSPARENT, WidgetSettings.decode(stored("TRANSPARENT"), WidgetKind.WIDE).background)
        // Half as strong as usual then, half as strong as usual now.
        assertEquals(WidgetSettings.DEFAULT_OPACITY / 2, WidgetSettings.decode(stored(opacity = 40), WidgetKind.OVERVIEW).opacity)
        assertEquals("An invisible background stays invisible", 0, WidgetSettings.decode(stored(opacity = 0), WidgetKind.OVERVIEW).opacity)
    }
    /** A plain background was drawn exactly in its stored color, also when that was the usual one. */
    @Test fun plainBackgroundsOfTheLastVersionKeepTheirColor() {
        val dark = WidgetSettings.decode(stored("SOLID"), WidgetKind.OVERVIEW)
        assertEquals(WidgetBackground.SOLID, dark.background); assertEquals(80, dark.opacity)
        assertEquals(0xFF162237.toInt(), dark.backgroundColor); assertEquals(0xFF76E1C3.toInt(), dark.accentColor)
        assertNull("The text chooses the better contrast", dark.textColor)
        assertEquals(0xFFFF0000.toInt(), WidgetSettings.decode(stored("SOLID", text = 0xFFFF0000), WidgetKind.OVERVIEW).textColor)
        assertEquals(0xFFF8FBFD.toInt(), WidgetSettings.decode(stored("SOLID", color = 0xFFF8FBFD, text = 0xFF142537, accent = 0xFF096B56), WidgetKind.OVERVIEW).backgroundColor)
        val nothing = WidgetSettings.decode(stored("TRANSPARENT"), WidgetKind.OVERVIEW)
        assertNull("Without a background its color must not decide about the text", nothing.backgroundColor); assertNull(nothing.accentColor)
    }

    @Test fun trafficMissingAndZeroAreDifferentAndPeriodIsExplicit() {
        assertEquals("—", WidgetPresentation.from(Snapshot(), trafficBytes = -1).traffic)
        assertEquals("0.0 GiB", WidgetPresentation.from(Snapshot(), trafficBytes = 0).traffic)
        assertTrue(WidgetField.TRAFFIC.title.contains("自開機累計"))
        assertEquals("—", WidgetPresentation.from(Snapshot()).metric(WidgetField.STORAGE).value)
    }
    @Test fun colorInputRequiresSixHexDigits() {
        assertEquals(0xFF123ABC.toInt(), WidgetSettings.parseColor("#123abc"))
        assertNull(WidgetSettings.parseColor("#12")); assertNull(WidgetSettings.parseColor("GGGGGG"))
    }
    @Test fun uptimeCanBeDisplayedAsTheOnlyMetric() {
        val widget = WidgetSettings(fields = setOf(WidgetField.UPTIME))
        assertEquals(widget, WidgetSettings.decode(widget.encode(), WidgetKind.OVERVIEW))
        fun shown(days: Int, hours: Int, minutes: Int) = WidgetPresentation.from(Snapshot(), uptimeMillis = ((days * 24L + hours) * 60 + minutes) * 60_000 + 59_000).metric(WidgetField.UPTIME)
        // With a colon it would look like the time at which the phone was started.
        assertEquals(listOf("2 天 3 小時", "2 天", "3 小時 4 分鐘", "3 小時", "4 分鐘", "0 分鐘"), listOf(shown(2, 3, 4), shown(2, 0, 4), shown(0, 3, 4), shown(0, 3, 0), shown(0, 0, 4), shown(0, 0, 0)).map { it.value })
        assertEquals("已開機", shown(0, 3, 4).label)
        assertEquals("—", WidgetPresentation.from(Snapshot(), uptimeMillis = -1).metric(WidgetField.UPTIME).value)
    }
    /** Everything behind a number is its unit and gets smaller; numbers of a text without units stay as they are. */
    @Test fun everyUnitOfAValueIsFound() {
        fun units(value: String) = WidgetMeasures.units(value).map(value::substring)
        assertEquals(listOf(" 天", " 小時"), units("2 天 4 小時"))
        assertEquals(listOf(" d", " h"), units("2 d 4 h"))
        assertEquals(listOf(" °C"), units("-3.5 °C")); assertEquals(listOf("%"), units("78%")); assertEquals(listOf(" GiB"), units("12.4 GiB"))
        for (whole in listOf("—", "78", "")) assertEquals(emptyList<String>(), units(whole))
    }
    /** What all devices have in common goes first, and two watches of the same model never get the same name. */
    @Test fun shortNamesKeepWhatTellsDevicesApart() {
        assertEquals(listOf("手機", "Buds3 Pro", "Watch"), shortNames(listOf("手機", "Galaxy Buds3 Pro (A1B2)", "Galaxy Watch (13BD)")))
        assertEquals(listOf("手機", "Watch 13BD", "Watch 7C2A"), shortNames(listOf("手機", "Galaxy Watch (13BD)", "Galaxy Watch (7C2A)")))
        assertEquals(listOf("Watch8…13BD", "Watch8…7C2A", "Buds3"), shortNames(listOf("Galaxy Watch8 Classic (13BD)", "Galaxy Watch8 Classic (7C2A)", "Galaxy Buds3")))
        assertEquals(listOf("WH-1000XM5", "Jabra Elit…", "Mom's (old)"), shortNames(listOf("WH-1000XM5", "Jabra Elite 85t", "Mom's (old)")))
        assertEquals("The brand is all that differs", listOf("Galaxy Watch".take(10).trim() + "…", "Watch"), shortNames(listOf("Galaxy Watch", "Watch")))
    }
}
