package dev.galaxy.toolbox

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.galaxy.toolbox.model.*
import dev.galaxy.toolbox.widgets.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetHostTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun visible(view: View): List<View> = if (view.visibility != View.VISIBLE) emptyList() else
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { visible(view.getChildAt(it)) } else emptyList()
    private fun shown(views: RemoteViews, width: Int, height: Int): View {
        val density = context.resources.displayMetrics.density
        return views.apply(context, FrameLayout(context)).apply {
            measure(View.MeasureSpec.makeMeasureSpec((width * density).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((height * density).toInt(), View.MeasureSpec.EXACTLY))
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }
    private fun texts(view: View) = visible(view).filterIsInstance<TextView>().map { it.text.toString() }.filter(String::isNotEmpty)

    @Test fun unknownValuesAndTransparentLayerAreSafeInRealRemoteViewsHost() {
        instrumentation.runOnMainSync {
            for (kind in WidgetKind.entries) for ((width, height) in listOf(75 to 85, 160 to 185, 335 to 290)) {
                val view = shown(WidgetRenderer.create(context, kind, 77, WidgetPresentation.from(Snapshot()), width, height,
                    WidgetSettings.defaults(kind).copy(background = WidgetBackground.TRANSPARENT)), width, height)
                assertEquals(View.GONE, view.findViewById<View>(R.id.widget_background_layer).visibility)
                assertNull(view.background)
                assertTrue("$kind $width x $height ${texts(view)}", "—" in texts(view))
                assertTrue("$kind $width x $height", visible(view).none { it.id == R.id.widget_metric_progress || it.id == R.id.widget_ring_arc || it.id == R.id.widget_bar_fill })
            }
        }
    }
    /** What the user chose stays there when the widget is made smaller or larger. */
    @Test fun resourceWidgetPreservesAllFieldsWhenResized() {
        instrumentation.runOnMainSync {
            val data = WidgetPresentation.from(Snapshot(batteryPercent = 80, memory = ByteUsage.of(50, 100), storage = ByteUsage.of(25, 100)))
            val settings = WidgetSettings.defaults(WidgetKind.RESOURCES).copy(automatic = false, fields = setOf(WidgetField.BATTERY, WidgetField.MEMORY, WidgetField.STORAGE))
            for ((width, height) in listOf(200 to 110, 320 to 110, 200 to 200, 320 to 280)) {
                val texts = texts(shown(WidgetRenderer.create(context, WidgetKind.RESOURCES, 78, data, width, height, settings), width, height))
                assertTrue("$width x $height $texts", texts.containsAll(listOf("80%", "50%", "25%")))
            }
        }
    }
    @Test fun androidRecognizesAllWidgetProviders() {
        val providers = AppWidgetManager.getInstance(context).installedProviders.associateBy { it.provider }
        WidgetKind.entries.forEach { kind ->
            val info = providers[WidgetUpdates.component(context, kind)]
            assertNotNull("Missing widget: $kind", info)
            assertEquals(1800000, info!!.updatePeriodMillis)
            assertEquals("$kind", AppWidgetProviderInfo.RESIZE_BOTH, info.resizeMode)
        }
    }
    /** The arrangement of all sizes is worked out in the background, but the broadcast of the system has only ten seconds. */
    @Test fun allSizesOfAWidgetAreReadyInTime() {
        val data = WidgetPresentation.from(Snapshot(batteryPercent = 80, memory = ByteUsage.of(50, 100), storage = ByteUsage.of(25, 100)))
        val taken = WidgetKind.entries.associateWith { kind ->
            val start = SystemClock.elapsedRealtime()
            WidgetSizes.remoteViews(Bundle(), kind, WidgetComposer(context, kind, 79, data, WidgetSettings.defaults(kind))::views)
            SystemClock.elapsedRealtime() - start
        }
        instrumentation.sendStatus(0, Bundle().apply { putString("widget build ms", taken.toString()) })
        android.util.Log.i("WidgetHostTest", "build ms $taken")
        assertTrue("$taken", taken.values.all { it < 5_000 })
    }
}
