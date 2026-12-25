package dev.galaxy.toolbox.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/** Lets a monitor rest while the screen is off and wakes it as soon as somebody can see its values again. */
internal class ScreenSignals(private val context: Context) {
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private val power = context.getSystemService(PowerManager::class.java)
    private var registered = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { changed.trySend(Unit) }
    }
    val screenOn: Boolean get() = power.isInteractive

    fun register() {
        if (registered) return
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) },
            ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
    }
    fun unregister() {
        if (registered) context.unregisterReceiver(receiver)
        registered = false
    }

    /** Returns after [intervalMs] or when the screen goes on or off; with the screen off only the latter counts. */
    suspend fun awaitNext(intervalMs: Long) {
        if (screenOn) withTimeoutOrNull(intervalMs) { changed.receive() } else changed.receive()
    }
}
