package dev.galaxy.toolbox.data

import android.Manifest
import android.content.pm.FeatureInfo
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** What Android and Google Play see of the finished app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppPackageTest {
    private val app get() = RuntimeEnvironment.getApplication()

    /** The About page and the privacy policy say that the app cannot go online by itself. */
    @Test fun thereIsNoInternetPermission() {
        val permissions = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!
        assertTrue(Manifest.permission.CAMERA in permissions)
        assertFalse(Manifest.permission.INTERNET in permissions)
    }

    /** Google Play hides the app from devices without a required part. */
    @Test fun noHardwareIsRequired() {
        val features = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_CONFIGURATIONS).reqFeatures!!.filter { it.name != null }
        assertEquals(emptyList<String>(), features.filter { it.flags and FeatureInfo.FLAG_REQUIRED != 0 }.map { it.name })
        val names = features.map { it.name }
        for (part in listOf("bluetooth", "location", "location.gps", "wifi", "microphone", "camera", "camera.autofocus", "nfc"))
            assertTrue(part, "android.hardware.$part" in names)
    }

    /** The libraries bring some 80 more. English is their default and has no entry of its own; plain getLocales would add those of Android. */
    @Test fun onlyTheLanguagesOfTheAppAreInside() {
        val inside = ReflectionHelpers.callInstanceMethod<Array<String>>(app.assets, "getNonSystemLocales").toSet()
        assertEquals(setOf("zh-TW", "zh-CN"), inside - setOf("", "en"))
    }

    /** Every AndroidX library carries its version, so a version raised by another library shows up here. */
    @Test fun buildFileNamesTheVersionsThatAreInTheApp() {
        val build = File("build.gradle.kts").readText()
        val compose = Regex("""val compose = "(.+)"""").find(build)!!.groupValues[1]
        val checked = Regex("""\bimplementation\("(androidx\.[^:"]+):([^:"]+):([^:"]+)"\)""").findAll(build).map { match ->
            val (group, name, version) = match.destructured
            val inside = javaClass.classLoader!!.getResource("META-INF/${group}_$name.version")?.readText()?.trim()
            assertEquals("$group:$name", version.replace("\$compose", compose), inside)
            name
        }.toList()
        assertTrue("$checked", checked.containsAll(listOf("material3", "foundation", "core-ktx", "activity-compose")))
    }
}
