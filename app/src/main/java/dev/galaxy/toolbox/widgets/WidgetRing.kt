package dev.galaxy.toolbox.widgets

import dev.galaxy.toolbox.R

/** Drawables and strengths of rings, bars and symbols. The launcher draws all of them itself, sharp in every size. */
internal object WidgetRing {
    fun glyph(field: WidgetField, charging: Boolean) = when (field) {
        WidgetField.BATTERY -> if (charging) R.drawable.ic_widget_charging else R.drawable.ic_widget_battery
        WidgetField.TEMPERATURE -> R.drawable.ic_widget_temperature
        WidgetField.MEMORY -> R.drawable.ic_widget_memory
        WidgetField.STORAGE -> R.drawable.ic_widget_storage
        WidgetField.CPU -> R.drawable.ic_widget_cpu
        WidgetField.TRAFFIC -> R.drawable.ic_widget_traffic
        WidgetField.UPTIME -> R.drawable.ic_widget_uptime
    }

    fun glyph(kind: ConnectedBattery.Kind) = when (kind) {
        ConnectedBattery.Kind.PHONE -> R.drawable.ic_widget_phone
        ConnectedBattery.Kind.HEADPHONES -> R.drawable.ic_widget_headphones
        ConnectedBattery.Kind.WATCH -> R.drawable.ic_widget_watch
        ConnectedBattery.Kind.ACCESSORY -> R.drawable.ic_widget_accessory
    }

    /** Alpha of the empty part of rings and bars, and of the plate behind a value without a percentage. */
    const val TRACK = 0x3D
    const val PLATE = 0x4D
    /** Image level of widget_ring_arc.xml for one percent: a full ring is 262 of 360 degrees. */
    const val ARC_LEVEL = 10000f * 262 / 360 / 100
    /** Image level of widget_ring_ends.xml and widget_bar_fill.xml for one percent. */
    const val LEVEL = 100
}