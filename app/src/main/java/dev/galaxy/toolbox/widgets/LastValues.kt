package dev.galaxy.toolbox.widgets

import android.content.Context
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

/**
 * What the widgets of each kind show at the moment. Android often ends the app soon after an update; without this a tap on the button would have nothing
 * to answer with until the whole phone has been read again. The names of connected devices are part of it, so it stays in the app's own folder, is never
 * backed up, and goes with the last widget of its kind.
 */
internal object LastValues {
    private fun file(context: Context, kind: WidgetKind) = File(context.noBackupFilesDir, "widget-${kind.name}")
    fun save(context: Context, kind: WidgetKind, data: WidgetPresentation) {
        runCatching { file(context, kind).outputStream().buffered().use { ObjectOutputStream(it).run { writeObject(data); flush() } } }
    }
    /** Null before the first update, and after an update of the app that stores other values. */
    fun load(context: Context, kind: WidgetKind): WidgetPresentation? =
        runCatching { file(context, kind).inputStream().buffered().use { ObjectInputStream(it).readObject() as WidgetPresentation } }.getOrNull()
    fun delete(context: Context, kind: WidgetKind) { file(context, kind).delete() }
}
