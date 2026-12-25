package dev.galaxy.toolbox.data

import android.app.usage.UsageEvents.Event
import org.junit.Assert.assertEquals
import org.junit.Test

/** How the entries of Android's log are added up. Times are minutes after the beginning of the period. */
class TimeInFrontTest {
    private val from = 1_700_000_000_000L
    private fun at(minute: Double) = from + Math.round(minute * 60_000)
    private fun shown(minute: Double, app: String = "a", window: String = "Main") = ScreenEvent(Event.ACTIVITY_RESUMED, at(minute), app, window)
    private fun left(minute: Double, app: String = "a", window: String = "Main") = ScreenEvent(Event.ACTIVITY_PAUSED, at(minute), app, window)
    private fun stopped(minute: Double, app: String = "a", window: String = "Main") = ScreenEvent(Event.ACTIVITY_STOPPED, at(minute), app, window)
    private fun screenOff(minute: Double) = ScreenEvent(Event.SCREEN_NON_INTERACTIVE, at(minute))
    private fun minutes(vararg events: ScreenEvent, until: Double = 600.0) =
        timeInFront(events.toList(), from, at(until)).mapValues { it.value / 60_000.0 }

    @Test fun everyVisitCounts() {
        assertEquals(mapOf("a" to 25.0, "b" to 5.0), minutes(shown(10.0), left(25.0), stopped(25.1),
            shown(25.2, "b"), left(30.2, "b"), shown(31.0), left(41.0)))
    }

    @Test fun anAppOpenOverMidnightCountsFromMidnightOnly() {
        assertEquals(mapOf("a" to 30.0), minutes(shown(-60.0), left(30.0)))
        assertEquals(mapOf("a" to 600.0), minutes(shown(-60.0)))
        assertEquals(emptyMap<String, Double>(), minutes(shown(-60.0), left(-30.0)))
    }

    @Test fun anAppStillOpenCountsUntilNow() {
        assertEquals(mapOf("a" to 12.0), minutes(shown(10.0), until = 22.0))
    }

    @Test fun switchingTheScreenOffEndsTheTimeEvenWhenThePauseComesLate() {
        assertEquals(mapOf("a" to 24.0), minutes(shown(0.0), screenOff(20.0), left(20.1), shown(100.0), left(104.0)))
        assertEquals(mapOf("a" to 20.0), minutes(shown(0.0), screenOff(20.0)))
    }

    @Test fun aPhoneThatWasSwitchedOffDoesNotCount() {
        assertEquals(mapOf("a" to 15.0), minutes(shown(0.0), ScreenEvent(Event.DEVICE_SHUTDOWN, at(5.0)), shown(60.0), left(70.0)))
    }

    @Test fun aNewWindowOfTheSameNameGoesOnWhenTheOldOneIsStopped() {
        assertEquals("opened from a list", mapOf("a" to 30.0),
            minutes(shown(0.0), left(10.0), shown(10.0), stopped(10.05), left(30.0), stopped(30.05)))
        assertEquals("another window of the app", mapOf("a" to 30.0),
            minutes(shown(0.0), left(10.0), shown(10.0, window = "Detail"), stopped(10.05), left(30.0, window = "Detail")))
    }

    @Test fun anAppThatCrashedIsNotCountedForTheRestOfTheDay() {
        assertEquals(mapOf("a" to 12.0), minutes(shown(0.0), stopped(12.0)))
        assertEquals("paused for a dialog a while before", mapOf("a" to 15.0),
            minutes(shown(0.0), left(5.0), shown(6.0), stopped(16.0)))
    }

    @Test fun appsNextToEachOtherBothCount() {
        assertEquals(mapOf("a" to 20.0, "b" to 25.0), minutes(shown(0.0), shown(5.0, "b"), left(20.0), left(30.0, "b")))
        assertEquals("two windows of one app are not counted twice", mapOf("a" to 30.0),
            minutes(shown(0.0), shown(10.0, window = "Second"), left(20.0), left(30.0, window = "Second")))
    }
}
