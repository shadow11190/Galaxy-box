package dev.galaxy.toolbox.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import dev.galaxy.toolbox.diagnostics.DeviceTest
import dev.galaxy.toolbox.model.Snapshot
import dev.galaxy.toolbox.ui.PhonePage.Companion.PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.SMALL_PHONE
import dev.galaxy.toolbox.ui.PhonePage.Companion.WIDE_FOLDABLE_INSIDE
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PermissionRequestsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val microphone = listOf(Manifest.permission.RECORD_AUDIO)
    private val location = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
    private val hint = "還沒有取得權限。如果沒有出現詢問視窗，請到權限設定頁允許。"

    private fun showGate(permissions: List<String>, any: Boolean = false) =
        phone.show { Column { PermissionGate(permissions, "為了檢查", any) { GalaxyText("可以開始") } } }

    /** Android's own window with the question: the person allows [allowed], or closes it or says no. */
    private fun answer(vararg allowed: String, mayAskAgain: Boolean = false) {
        val request = shadowOf(rule.activity).lastRequestedPermission
        val asked = request.requestedPermissions
        // The real activity takes one question at a time and remembers that this one is open.
        ReflectionHelpers.setField(Activity::class.java, rule.activity, "mHasCurrentPermissionsRequest", false)
        shadowOf(app).grantPermissions(*allowed)
        asked.forEach { shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(it, mayAskAgain && it !in allowed) }
        rule.runOnUiThread { rule.activity.onRequestPermissionsResult(request.requestCode, asked,
            IntArray(asked.size) { if (asked[it] in allowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED }) }
        rule.waitForIdle()
    }

    @Test fun asksByNameAndShowsTheTestAfterAYes() {
        showGate(microphone)
        rule.onNodeWithText("為了檢查").assertIsDisplayed()
        rule.onNodeWithText("可以開始").assertDoesNotExist()
        rule.onNodeWithText("允許麥克風權限").performClick()
        assertArrayEquals(microphone.toTypedArray(), shadowOf(rule.activity).lastRequestedPermission.requestedPermissions)
        answer(Manifest.permission.RECORD_AUDIO)
        rule.onNodeWithText("可以開始").assertIsDisplayed()
    }

    @Test fun afterALastNoTheHintAndTheSettingsPageStay() {
        showGate(microphone)
        rule.onNodeWithText("允許麥克風權限").performClick()
        answer(mayAskAgain = true)
        rule.onNodeWithText(hint).assertDoesNotExist()
        rule.onNodeWithText("允許麥克風權限").performClick()
        answer()
        rule.onNodeWithText(hint).assertIsDisplayed()
        phone.everyWay(WIDE_FOLDABLE_INSIDE) { rule.onNodeWithText(hint).assertIsDisplayed() }
        // The question may still come, for example after the window was only closed.
        rule.onNodeWithText("允許麥克風權限").assertIsDisplayed()
        rule.onNodeWithText("開啟 App 權限設定").performClick()
        val page = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
        assertEquals("package:${app.packageName}", page.dataString)
        phone.leave()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        phone.comeBack()
        rule.onNodeWithText("可以開始").assertIsDisplayed()
    }

    @Test fun approximatePositionIsNamedAndTheSettingsLeadFurther() {
        showGate(location)
        rule.onNodeWithText("允許精確位置").performClick()
        answer(Manifest.permission.ACCESS_COARSE_LOCATION, mayAskAgain = true)
        rule.onNodeWithText("目前只有大概位置，這項檢測需要精確位置。").assertIsDisplayed()
        rule.onNodeWithText("可以開始").assertDoesNotExist()
        rule.onNodeWithText("改成精確位置").performClick()
        answer(Manifest.permission.ACCESS_FINE_LOCATION)
        rule.onNodeWithText("可以開始").assertIsDisplayed()
    }

    @Test fun oneOfTwoIsEnoughWhereTheTestSaysSo() {
        showGate(location, any = true)
        rule.onNodeWithText("允許位置權限").performClick()
        answer(Manifest.permission.ACCESS_COARSE_LOCATION)
        rule.onNodeWithText("可以開始").assertIsDisplayed()
    }

    @Test @Config(sdk = [26]) fun beforeAndroid13NotificationsAreSwitchedInTheSettings() {
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        notifications.setNotificationsEnabled(false)
        val changes = mutableListOf<Boolean>()
        phone.show { Column {
            val request = rememberPermissionRequest(listOf(Manifest.permission.POST_NOTIFICATIONS),
                allowed = { NotificationManagerCompat.from(app).areNotificationsEnabled() }, onChange = { changes += it })
            if (request.granted) GalaxyText("可以開始") else { GalaxyPrimaryTextButton("允許", request.ask); PermissionSettings(request) }
        } }
        rule.onNodeWithText("請到通知設定允許顯示。").assertDoesNotExist()
        rule.onNodeWithText("允許").performClick()
        rule.onNodeWithText("請到通知設定允許顯示。").assertIsDisplayed()
        rule.onNodeWithText("開啟通知設定").performClick()
        val page = shadowOf(app).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, page.action)
        assertEquals(app.packageName, page.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        phone.leave()
        notifications.setNotificationsEnabled(true)
        phone.comeBack()
        rule.onNodeWithText("可以開始").assertIsDisplayed()
        assertEquals(listOf(true), changes)
    }

    @Test fun permissionToolUsesTheNamesOfAndroidAndSaysWhatTheyAreFor() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        // The simulated phone does not know this permission by itself.
        shadowOf(app.packageManager).addPermissionInfo(PermissionInfo().apply { name = Manifest.permission.ACCESS_FINE_LOCATION; packageName = "android" })
        val rows = appPermissions(app)
        val latin = rows.filter { Regex("[A-Z_]{6,}").containsMatchIn(it.title) }
        assertTrue("${latin.map { it.title }}", latin.isEmpty())
        assertTrue("${rows.filter { it.purpose == null }.map { it.title }}", rows.all { it.purpose != null })
        assertEquals("已授權", rows.single { it.title == "麥克風" }.state)
        assertEquals("未授權", rows.single { it.title == "精確位置" }.state)
        assertEquals("未安裝 Shizuku", rows.single { it.title == "Shizuku" }.state)
    }

    /** Only to be looked at. */
    @Test fun pictures() {
        val pages = mutableListOf<Bitmap>()
        fun gates(style: AppStyle, dark: Boolean, window: String, font: Float, language: AppLanguage = AppLanguage.ZH_TW) {
            phone.show(style, dark, language) {
                Column(Modifier.fillMaxSize().background(GalaxyPalette.background).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    MicrophoneTest(); GnssTool(); CameraAccessCard(false) {}
                }
            }
            phone.resize(window, font)
            pages += phone.picture()
        }
        AppText.install(app)
        gates(AppStyle.LIQUID_GLASS, true, PHONE, 1f)
        gates(AppStyle.MIUIX, false, PHONE, 1f)
        gates(AppStyle.LIQUID_GLASS, false, SMALL_PHONE, 2f, AppLanguage.EN)
        phone.show(AppStyle.LIQUID_GLASS, false) { DeviceTestPage(DeviceTest.PERMISSIONS, Snapshot(), 1, {}, {}) {} }
        phone.resize(PHONE)
        rule.waitUntil(5000) { rule.onAllNodes(hasText("精確位置", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        pages += phone.picture()
        pictureSheet("te-permissions", pages)
    }
}
