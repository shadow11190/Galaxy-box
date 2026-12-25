package dev.galaxy.toolbox.widgets

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class ConnectedBattery(val name: String, val percent: Int?, val kind: Kind) : java.io.Serializable {
    enum class Kind { PHONE, HEADPHONES, WATCH, ACCESSORY }
}

/** Why there are no connected devices to show. */
enum class AccessoryStatus(val text: String) {
    NEEDS_PERMISSION("需允許藍牙裝置權限"),
    /** The same after somebody said no: only widgets that were chosen for devices still mention it. */
    REFUSED("需允許藍牙裝置權限"),
    OFF("藍牙已關閉"), UNSUPPORTED("不支援藍牙"), FAILED("藍牙資料無法讀取"), NONE("沒有已連線裝置");
    /** Allowing the app to read connected devices would help. */
    val canBeAllowed get() = this == NEEDS_PERMISSION || this == REFUSED
}

/** A short, permission-gated snapshot. Unknown remote battery levels stay unknown. */
internal object ConnectedBatteryReader {
    data class Result(val devices: List<ConnectedBattery>, val status: AccessoryStatus?)
    private data class Cache(val sampledAt: Long, val result: Result)
    @Volatile private var cache: Cache? = null

    fun isAllowed(context: Context) = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun read(context: Context, force: Boolean = false): Result {
        if (!isAllowed(context)) return Result(emptyList(), if (WidgetSettingsStore(context).devicesRefused) AccessoryStatus.REFUSED else AccessoryStatus.NEEDS_PERMISSION)
        val now = SystemClock.elapsedRealtime()
        cache?.takeIf { !force && now - it.sampledAt in 0..120_000 }?.let { return it.result }
        val result = runCatching { readGranted(context) }.getOrElse { Result(emptyList(), AccessoryStatus.FAILED) }
        cache = Cache(now, result)
        return result
    }

    @SuppressLint("MissingPermission") // read() checks BLUETOOTH_CONNECT on Android 12+.
    private fun readGranted(context: Context): Result {
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return Result(emptyList(), AccessoryStatus.UNSUPPORTED)
        val adapter = manager.adapter ?: return Result(emptyList(), AccessoryStatus.UNSUPPORTED)
        if (!adapter.isEnabled) return Result(emptyList(), AccessoryStatus.OFF)
        val connected = linkedMapOf<String, BluetoothDevice>()
        fun add(device: BluetoothDevice) { connected[device.address] = device }

        // GATT covers many wearables. A2DP/HEADSET cover active audio accessories.
        runCatching { manager.getConnectedDevices(BluetoothProfile.GATT).forEach(::add) }
        val routed = context.getSystemService(AudioManager::class.java)
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
            .filter { it.type in setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26, 27) }
        val bonded = runCatching { adapter.bondedDevices }.getOrDefault(emptySet())
        val routedAddresses = if (Build.VERSION.SDK_INT >= 28)
            routed.mapNotNull { runCatching { it.address }.getOrNull()?.takeIf(String::isNotBlank) }.toSet()
        else emptySet()
        bonded.filter { it.address in routedAddresses }.forEach(::add)

        val lock = Any()
        val remaining = CountDownLatch(2)
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                try { synchronized(lock) { proxy.connectedDevices.forEach(::add) } }
                finally { adapter.closeProfileProxy(profile, proxy); remaining.countDown() }
            }
            override fun onServiceDisconnected(profile: Int) { remaining.countDown() }
        }
        for (profile in listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
            if (!runCatching { adapter.getProfileProxy(context, listener, profile) }.getOrDefault(false)) remaining.countDown()
        }
        remaining.await(700, TimeUnit.MILLISECONDS)
        val devices = synchronized(lock) { connected.values.toList() }
        val sorted = devices.map { device ->
            // Somebody may have given the device another name in the Bluetooth settings. What its maker calls it tells more about its kind.
            val original = device.name?.trim().orEmpty()
            val name = (if (Build.VERSION.SDK_INT >= 30) device.alias?.trim() else null)?.takeIf(String::isNotBlank) ?: original.ifEmpty { "藍牙裝置" }
            val lower = original.ifEmpty { name }.lowercase()
            val kind = when {
                listOf("watch", "band", "手錶", "手环", "手環").any(lower::contains) -> ConnectedBattery.Kind.WATCH
                listOf("buds", "ear", "head", "耳機", "耳麦", "耳麥").any(lower::contains) -> ConnectedBattery.Kind.HEADPHONES
                else -> ConnectedBattery.Kind.ACCESSORY
            }
            val percent = runCatching { BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int }
                .getOrNull()?.takeIf { it in 0..100 }
            ConnectedBattery(name, percent, kind)
        }.sortedWith(compareBy({ it.kind != ConnectedBattery.Kind.HEADPHONES }, { it.kind != ConnectedBattery.Kind.WATCH }, { it.name }))
        return Result(sorted, if (sorted.isEmpty()) AccessoryStatus.NONE else null)
    }
}
