package dev.galaxy.toolbox.data

import android.util.Log
import dev.galaxy.toolbox.model.TemperatureReadStatus

/** A failure explained in the app's own words. The message of every other exception stays out of sight. */
internal class ExplainedFailure(message: String) : Exception(message)

/** Turns an exception into the words people see. Its class and message only go to the system log. */
internal object Failures {
    private val logged = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun reason(error: Throwable): TemperatureReadStatus {
        log(error)
        return when (error) {
            is SecurityException -> TemperatureReadStatus.PERMISSION_DENIED
            is UnsupportedOperationException -> TemperatureReadStatus.UNSUPPORTED
            else -> TemperatureReadStatus.UNAVAILABLE
        }
    }

    /** The app's own explanation if there is one, [otherwise] a sentence that fits every other failure of this kind. */
    fun words(error: Throwable, otherwise: String): String {
        log(error)
        return (error as? ExplainedFailure)?.message ?: otherwise
    }

    /**
     * Some values are read every second, so the same failure is written only once.
     * Plain unit tests have no system log; that never becomes a second failure.
     */
    fun log(error: Throwable) {
        if (logged.size < 200 && logged.add("${error.javaClass.name}: ${error.message}")) runCatching { Log.w("GalaxyBox", error) }
    }
}
