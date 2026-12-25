package dev.galaxy.toolbox.data

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.galaxy.toolbox.model.CpuCoreSample
import dev.galaxy.toolbox.model.Reading
import dev.galaxy.toolbox.model.TemperatureReadStatus

object DeviceDetails {
    private fun text(value: String?) = value?.takeUnless { it.isBlank() || it.equals(Build.UNKNOWN, true) }

    fun read(context: Context, files: TemperatureFiles = AndroidTemperatureFiles()): List<Reading> = buildList {
        val identity = runCatching { HardwareCatalog.identity(context) }.onFailure(Failures::log).getOrNull()
        val unlisted = if (identity == null) TemperatureReadStatus.UNAVAILABLE else TemperatureReadStatus.NOT_LISTED
        // Build.SOC_MODEL and SOC_MANUFACTURER exist since Android 12.
        val socStatus = if (Build.VERSION.SDK_INT < 31) TemperatureReadStatus.NEEDS_NEWER_ANDROID else null
        val name = identity?.name
        val variants = identity?.exactVariants.orEmpty()
        val socModel = if (Build.VERSION.SDK_INT >= 31) text(Build.SOC_MODEL) else null
        val socVendor = if (Build.VERSION.SDK_INT >= 31) text(Build.SOC_MANUFACTURER) else null
        val chip = identity?.chip
        add(Reading("裝置名稱", name, identity?.nameSource ?: DeviceNames.SOURCE,
            "優先對照完整型號，缺少時使用同品牌的內部代號；多個市售名稱衝突時不採用。不是使用者自訂的藍牙名稱。", status = unlisted))
        add(Reading("裝置型號", text(Build.MODEL), "Build.MODEL"))
        runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }
            .getOrNull()?.trim()?.takeIf { it.isNotBlank() && !it.equals(name, true) }
            ?.let { add(Reading("系統裝置名稱", it, "Settings.Global device_name")) }
        identity?.market?.let { add(Reading("地區版本", it, variants.map { r -> r.source }.distinct().joinToString("\n"), "此為完整型號的發售版本，不代表目前位置、SIM 國家或作用中 CSC。")) }
        add(Reading("品牌 / 製造商", "${Build.BRAND} / ${Build.MANUFACTURER}", "Build.BRAND / MANUFACTURER"))
        add(Reading("內部裝置代號", text(Build.DEVICE), "Build.DEVICE", "另列供查核，不當作市售名稱。"))
        add(Reading("產品代號", text(Build.PRODUCT), "Build.PRODUCT"))
        add(Reading("主機板代號", text(Build.BOARD), "Build.BOARD"))
        if (variants.isNotEmpty()) {
            add(Reading("完整型號對照（規格參考）", variants.map { "${it.model} · ${it.device}\n${it.name}\n${it.soc}\n${it.market}" }.distinct().joinToString("\n\n"),
                variants.map { it.source }.distinct().joinToString("\n"), "不同地區、電信商與硬體版本分開收錄；此為公開規格參考，不覆蓋本機讀值。市場標示不代表作用中 CSC 或目前所在地。"))
        }
        add(Reading("處理器名稱", chip?.name, identity?.chipSource ?: "Build.SOC_MODEL / HARDWARE · 本機晶片名稱表",
            if (chip?.conflict == true) "來源有衝突，保留優先的本機硬體回報。" else "優先本機硬體資料，無法辨識時採完整型號或唯一內部代號的公開規格；不是本機實測規格。", status = unlisted))
        add(Reading("處理器製造商", socVendor ?: chip?.vendor, if (socVendor != null) "Build.SOC_MANUFACTURER · Android 12+" else chip?.source ?: "Build.SOC_MANUFACTURER",
            status = socStatus, neededAndroid = 12))
        add(Reading("SoC 原始型號", socModel, "Build.SOC_MODEL · Android 12+", status = socStatus, neededAndroid = 12))
        add(Reading("CPU 品牌／架構（規格）", chip?.cpu, chip?.source ?: "未取得可驗證的晶片規格", "CPU 品牌或架構的公開規格，非本機逐核心量測。", status = unlisted))
        add(Reading("CPU 製程（規格）", chip?.process, chip?.source ?: "未取得可驗證的晶片規格", "公開晶片規格，非本機量測；不表示手機代工廠。", status = unlisted))
        addAll(CpuSpecs.readings(chip))
        add(Reading("CPU 64 位元指令集", Build.SUPPORTED_64_BIT_ABIS.joinToString().ifBlank { null }, "Build.SUPPORTED_64_BIT_ABIS"))
        add(Reading("CPU 32 位元指令集", Build.SUPPORTED_32_BIT_ABIS.joinToString().ifBlank { null }, "Build.SUPPORTED_32_BIT_ABIS", "沒有列出時，可能是系統不支援 32 位元 App。"))
        add(Reading("CPU App 執行位元", if (android.os.Process.is64Bit()) "64 位元" else "32 位元", "Process.is64Bit", "目前 App 程序的執行模式。"))
        val gpu = GpuInfo.read()
        val glSource = "EGL14 離屏 Context · GLES20.glGetString"
        // Without a context nothing was asked; with one, an empty answer comes from the driver.
        val gpuStatus = if (gpu == null) TemperatureReadStatus.UNAVAILABLE else null
        add(Reading("GPU 名稱", gpu?.renderer, "$glSource · GL_RENDERER", "驅動實際回報名稱；ANGLE 或軟體 renderer 會如實顯示，不以晶片規格覆蓋。", status = gpuStatus))
        val gpuSpec = runCatching { HardwareCatalog.gpuSpecs(context).forChip(chip) }.getOrNull()
        add(Reading("GPU 型號（晶片規格）", gpuSpec?.gpu, gpuSpec?.source ?: "離線晶片規格表",
            "公開晶片規格，非本機正在使用的 GPU 或實際驅動回報；不覆蓋上方即時讀值。", status = TemperatureReadStatus.NOT_LISTED))
        add(Reading("GPU 廠商", gpu?.vendor, "$glSource · GL_VENDOR", status = gpuStatus))
        add(Reading("GPU OpenGL ES Context", gpu?.version, "$glSource · GL_VERSION", "離屏 GLES 2 Context 回報的驅動版本，不代表裝置最高支援版本。", status = gpuStatus))
        add(Reading("GPU GLSL", gpu?.shading, "$glSource · GL_SHADING_LANGUAGE_VERSION", status = gpuStatus))
        add(Reading("GPU 最大紋理尺寸", gpu?.maxTextureSize?.let { "$it × $it" }, "GLES20.glGetIntegerv · GL_MAX_TEXTURE_SIZE", "此 OpenGL Context 的能力。", status = gpuStatus))
        add(Reading("GPU Renderbuffer 上限", gpu?.maxRenderbufferSize?.let { "$it × $it" }, "GLES20 · GL_MAX_RENDERBUFFER_SIZE", "目前離屏 Context 的能力。", group = "OpenGL Context 能力", status = gpuStatus))
        add(Reading("GPU 頂點屬性上限", gpu?.maxVertexAttributes?.toString(), "GLES20 · GL_MAX_VERTEX_ATTRIBS", group = "OpenGL Context 能力", status = gpuStatus))
        add(Reading("GPU 紋理單元上限", gpu?.maxTextureUnits?.toString(), "GLES20 · GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS", group = "OpenGL Context 能力", status = gpuStatus))
        add(Reading("GPU OpenGL 擴充", gpu?.extensions?.split(' ')?.filter { it.isNotBlank() }?.sorted()?.joinToString("\n"), "GLES20 · GL_EXTENSIONS", "目前 Context 的驅動回報，非所有 GLES 版本的完整能力。", group = "OpenGL 擴充", status = gpuStatus))
        val config = context.getSystemService(ActivityManager::class.java).deviceConfigurationInfo
        add(Reading("GPU OpenGL ES（系統宣告）", config.glEsVersion, "ActivityManager.deviceConfigurationInfo", "系統宣告的需求支援上限，與目前建立的 Context 分列。"))
        val vulkan = context.packageManager.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version
        add(Reading("GPU Vulkan（系統宣告）", vulkan?.let { "${it ushr 22}.${(it ushr 12) and 1023}.${it and 4095}" },
            "PackageManager.FEATURE_VULKAN_HARDWARE_VERSION", "系統功能宣告；未直接建立 Vulkan 裝置驗證。"))
        add(Reading("Android / API", "${Build.VERSION.RELEASE} / ${Build.VERSION.SDK_INT}", "Build.VERSION"))
        add(Reading("安全性更新日期", text(Build.VERSION.SECURITY_PATCH), "Build.VERSION.SECURITY_PATCH"))
        add(Reading("Bootloader 版本", text(Build.BOOTLOADER), "Build.BOOTLOADER"))
        add(Reading("核心版本", text(System.getProperty("os.version")), "System.getProperty · os.version"))
        add(Reading("系統 Build 指紋", text(Build.FINGERPRINT), "Build.FINGERPRINT", "韌體 Build 識別字串，不是生物辨識指紋或裝置唯一序號。"))
        add(Reading("資料分割區 / 快閃規格", null, "一般 Android App 無通用公開 API", "Android 沒有公開快閃記憶體的規格；不由速度或容量猜 UFS 世代與廠商。", status = TemperatureReadStatus.UNSUPPORTED))
        val cpuInfo = files.read("/proc/cpuinfo", 65536)
        fun cpuLines(vararg fields: String) = cpuInfo.raw?.lineSequence()?.filter { it.substringBefore(':').trim() in fields }
        add(Reading("CPU 指令功能", cpuLines("Features", "flags")?.map { it.substringAfter(':').trim() }?.distinct()?.joinToString("\n")?.ifBlank { null },
            "/proc/cpuinfo · Features / flags", "核心公開旗標，不由晶片名稱猜測。", group = "指令與執行環境", status = cpuInfo.status))
        add(Reading("CPU 核心識別原始資料", cpuLines("processor", "CPU implementer", "CPU architecture", "CPU variant", "CPU part", "CPU revision", "model name")?.joinToString("\n")?.ifBlank { null },
            "/proc/cpuinfo", "只顯示核心公開識別欄位；不含序號，不據此猜大小核心配置。", group = "指令與執行環境", status = cpuInfo.status))
        fun file(label: String, path: String, detail: String = "", group: String? = null, value: (String) -> String? = { it }) {
            val result = files.read(path, 16384)
            add(Reading(label, text(result.raw)?.let(value), path, detail, group = group, status = result.status))
        }
        file("CPU online 核心", "/sys/devices/system/cpu/online", "啟動時快照，非持續的核心活動或使用率。", "處理器概覽")
        file("CPU present 核心", "/sys/devices/system/cpu/present", group = "處理器概覽")
        (0 until Runtime.getRuntime().availableProcessors().coerceAtMost(32)).forEach { cpu ->
            val base = "/sys/devices/system/cpu/cpu$cpu/cpufreq"
            fun mhz(result: TemperatureFileResult) = CpuCoreSample.validKHz(result.raw?.toLongOrNull())?.let { "${it / 1000} MHz" }
            val lowest = files.read("$base/cpuinfo_min_freq")
            val highest = files.read("$base/cpuinfo_max_freq")
            val min = mhz(lowest)
            val max = mhz(highest)
            add(Reading("CPU $cpu 標示頻率範圍", if (min != null && max != null) "$min – $max" else min?.let { "最低 $it" } ?: max?.let { "最高 $it" },
                "$base/cpuinfo_min_freq\n$base/cpuinfo_max_freq", "可選唯讀節點；不是即時頻率或保證持續頻率。", status = highest.status))
            file("CPU $cpu 調頻策略", "$base/scaling_governor", "僅讀取；不修改系統排程。")
            file("CPU $cpu 共享調頻核心", "$base/related_cpus", "Linux cpufreq 政策的核心編號，不從頻率猜大小核心架構。")
            file("CPU $cpu 調頻驅動", "$base/scaling_driver", group = "CPU $cpu · 調頻能力")
            file("CPU $cpu 可用頻率", "$base/scaling_available_frequencies", "kHz → MHz；部分驅動不提供離散頻率表。", "CPU $cpu · 調頻能力") { raw ->
                raw.split(Regex("\\s+")).mapNotNull { CpuCoreSample.validKHz(it.toLongOrNull()) }.joinToString { "${it / 1000} MHz" }.ifBlank { null }
            }
        }
    }
}
