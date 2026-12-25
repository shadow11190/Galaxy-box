package dev.galaxy.toolbox.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Glass needs a window that is drawn by the graphics processor. Nothing else can take it away. */
@Composable
internal fun rememberGlassAvailable(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    var supported by remember(view) { mutableStateOf(view.isHardwareAccelerated) }
    DisposableEffect(view, lifecycle) {
        // The first composition can run before the View has an accelerated window.
        val refresh = Runnable { supported = view.isHardwareAccelerated }
        val attachment = object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) { v.post(refresh) }
            override fun onViewDetachedFromWindow(v: android.view.View) { supported = false }
        }
        view.addOnAttachStateChangeListener(attachment)
        view.post(refresh)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) supported = view.isHardwareAccelerated
        }
        lifecycle.addObserver(observer)
        onDispose {
            view.removeCallbacks(refresh); view.removeOnAttachStateChangeListener(attachment)
            lifecycle.removeObserver(observer)
        }
    }
    return supported
}

/** Coordinates are tab-center positions, independent of display density and thermal data. */
internal object NavigationDrag {
    fun positionAt(x: Float, width: Float, count: Int, rtl: Boolean): Float {
        if (width <= 0f || count <= 1 || !x.isFinite()) return 0f
        val logicalX = if (rtl) width - x else x
        return (logicalX / (width / count) - .5f).coerceIn(0f, (count - 1).toFloat())
    }
}
