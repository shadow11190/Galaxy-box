package dev.galaxy.toolbox.ui

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.companion.CompanionDeviceManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowCompanionDeviceManager

/** What the pages say about headphones and sound while Bluetooth is off, or on a version of Android that does not tell. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConnectedAudioTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val phone by lazy { PhonePage(rule) }
    private val app = RuntimeEnvironment.getApplication()
    private val adapter: BluetoothAdapter get() = rule.activity.getSystemService(BluetoothManager::class.java).adapter
    private fun device(last: Int) = adapter.getRemoteDevice("00:11:22:33:44:5$last")

    @Before fun allowed() { shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT) }

    private fun show(content: @Composable () -> Unit) = phone.show { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }
    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun await(text: String) = rule.waitUntil("waits for $text", 10_000) { shown(text) }
    /** As in the quick settings: the page stays where it is. */
    private fun switch(on: Boolean) {
        shadowOf(adapter).setEnabled(on)
        app.sendBroadcast(Intent(BluetoothAdapter.ACTION_STATE_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
    }

    @Test @Config(sdk = [26, 34]) fun theHeadphoneCardDoesNotWaitWhileBluetoothIsOff() {
        shadowOf(adapter).setProfileProxy(BluetoothProfile.A2DP, Shadow.newInstanceOf(BluetoothA2dp::class.java))
        shadowOf(adapter).setEnabled(false)
        show { BluetoothAudioCard() }
        rule.onNodeWithText("藍牙已關閉").assertIsDisplayed()
        switch(on = true)
        await("沒有 A2DP 已連線裝置")
        rule.onNodeWithText("藍牙已關閉").assertDoesNotExist()
        switch(on = false)
        rule.onNodeWithText("藍牙已關閉").assertIsDisplayed()
        rule.onNodeWithText("沒有 A2DP 已連線裝置").assertDoesNotExist()
    }

    @Test @Config(sdk = [26, 34]) fun pairedDevicesAreCountedOnlyWhileBluetoothIsOn() {
        shadowOf(adapter).setBondedDevices(setOf(device(1)))
        shadowOf(adapter).setEnabled(false)
        show { BluetoothTest() }
        rule.onNodeWithText("藍牙已關閉").assertIsDisplayed()
        rule.onAllNodesWithText("已配對", substring = true).assertCountEquals(0)
        switch(on = true)
        rule.onNodeWithText("藍牙 已開啟 · 已配對 1 個裝置").assertIsDisplayed()
        phone.leave(seconds = 5)
        shadowOf(adapter).setBondedDevices(setOf(device(1), device(2)))
        phone.comeBack()
        rule.onNodeWithText("藍牙 已開啟 · 已配對 2 個裝置").assertIsDisplayed()
    }

    @Test fun theCheckOfTheLinkEndsOnceItIsConfirmed() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP, true)
        val checking = "已完成系統確認，正在核對耳機關聯"
        val confirms = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                    dispatchResult(requestCode, Activity.RESULT_OK, null)
                }
            }
        }
        val headphones = device(1)
        val profile = Shadow.newInstanceOf(BluetoothA2dp::class.java)
        show { CompositionLocalProvider(LocalActivityResultRegistryOwner provides confirms) { A2dpCodecPanel(profile, headphones, "Buds", false, true) } }
        await("關聯目前耳機")
        rule.onNodeWithText("關聯目前耳機").performScrollTo().performClick()
        val system = Shadow.extract<ShadowCompanionDeviceManager>(rule.activity.getSystemService(CompanionDeviceManager::class.java))
        val window = PendingIntent.getActivity(app, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
        rule.runOnUiThread { system.lastAssociationCallback.onAssociationPending(window) }
        await(checking)
        system.addAssociation(headphones.address)
        rule.waitUntil("the check ends", 10_000) { rule.mainClock.advanceTimeBy(5_000); !shown("關聯目前耳機") }
        rule.onNodeWithText(checking).assertDoesNotExist()
    }

    @Test @Config(sdk = [26, 34]) fun olderVersionsAreNotSaidToHaveNoHardwareDecoders() {
        show { AudioMonitoringCard() }
        val decoders = "系統宣告硬體加速的音訊解碼器"
        if (Build.VERSION.SDK_INT < 29) {
            rule.onNodeWithText("$decoders · 需要 Android 10 以上").assertExists()
            rule.onNodeWithText("查看規格").assertDoesNotExist()
        } else {
            await("$decoders · 0")
            rule.onNodeWithText("查看規格").performScrollTo().performClick()
            rule.onNodeWithText("未取得系統宣告的硬體音訊解碼器。").assertExists()
        }
    }
}
