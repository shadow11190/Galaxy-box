package dev.galaxy.toolbox.ui

import android.app.AppOpsManager
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowUsageStatsManager.EventBuilder
import java.io.File

/** The card says how it counts, and why a ranking is missing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppUsageCardTest {
    @get:Rule val rule = createComposeRule()
    private val app = RuntimeEnvironment.getApplication()
    private var dark by mutableStateOf(false)
    private var scale by mutableFloatStateOf(1f)
    private var language by mutableStateOf(AppLanguage.ZH_TW)
    private var view: View? = null

    @Before fun mapsIsOpenSinceTwoHours() {
        AppText.install(app)
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = "com.example.maps"
            applicationInfo = ApplicationInfo().apply { packageName = "com.example.maps"; nonLocalizedLabel = "Maps" }
        })
        shadowOf(app.getSystemService(UsageStatsManager::class.java)).addEvent(EventBuilder.buildEvent().setEventType(Event.ACTIVITY_RESUMED)
            .setPackage("com.example.maps").setClass("com.example.maps.Main").setTimeStamp(System.currentTimeMillis() - 2 * 3_600_000L).build())
    }

    private fun show() {
        rule.setContent {
            val density = LocalDensity.current; val current = LocalView.current
            SideEffect { view = current }
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale), LocalAppLanguage provides language) {
                GalaxyBoxTheme(dark) {
                    Box(Modifier.fillMaxSize()) {
                        GalaxyBackdrop()
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { AppUsageCard() }
                    }
                }
            }
        }
        rule.onNodeWithText("查看 App 用量").performClick()
    }
    /** The statistics are read on a worker thread. */
    private fun await(text: String) = rule.waitUntil(20_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun picture(name: String) {
        val bitmap = rule.runOnIdle { val v = view!!; Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) } }
        val file = File("build/reports/visual-checks/$name.png")
        file.parentFile?.mkdirs(); file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun todayIsNeverEmptyWhileAnAppIsInUse() {
        show()
        await("Maps")
        rule.onNodeWithText("com.example.maps").assertIsDisplayed()
        rule.onNodeWithText("此期間沒有可讀紀錄。").assertDoesNotExist()
        rule.onNodeWithText("從午夜起，依 App 進出畫面的紀錄加總。分割畫面中的 App 會同時計時。").assertIsDisplayed()
        picture("hw-usage-today")
        rule.runOnIdle { dark = true; scale = 1.6f; language = AppLanguage.EN }
        await("Maps")
        rule.onNodeWithText("Counted since midnight", substring = true).assertExists()
        picture("hw-usage-today-large-dark-en")
    }

    @Test fun aWeekSaysThatTheSystemDividesTheDays() {
        show()
        rule.onNodeWithText("本週").performClick()
        await("採用 Android 的每日統計，日界線由系統決定，不一定是午夜。分割畫面中的 App 會同時計時。")
    }

    @Test fun aFailedReadAsksToTryAgain() {
        show()
        // This test environment has no statistics of the network, so asking for them fails.
        rule.onNodeWithText("Wi-Fi").performClick()
        await("讀取失敗，請重試。")
        rule.onNodeWithText("重新讀取").assertIsDisplayed()
        picture("hw-usage-failed")
    }

    @Config(sdk = [26]) @Test fun mobileDataNamesTheVersionItNeeds() {
        show()
        rule.onNodeWithText("行動數據").performClick()
        await("行動數據 · 需要 Android 10 以上")
        assertEquals("Mobile data · Requires Android 10 or later", AppText.translate("行動數據 · 需要 Android 10 以上", AppLanguage.EN))
    }
}
