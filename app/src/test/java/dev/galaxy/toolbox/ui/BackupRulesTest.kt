package dev.galaxy.toolbox.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import dev.galaxy.toolbox.R
import dev.galaxy.toolbox.widgets.WidgetSettings
import dev.galaxy.toolbox.widgets.WidgetSettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

/** Settings come back after a new installation or on a new phone. Measured data and pictures stay where they are. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRulesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val saved = setOf("sharedpref/display.xml", "file/datastore/appearance_v1.preferences_pb",
        "sharedpref/widget_settings_v1.xml", "sharedpref/custom_background.xml")

    private fun rules(id: Int): Map<String, Set<String>> {
        val parser = context.resources.getXml(id)
        val found = mutableMapOf<String, MutableSet<String>>()
        var section = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) if (parser.eventType == XmlPullParser.START_TAG) when (parser.name) {
            "include" -> found.getOrPut(section) { mutableSetOf() } +=
                "${parser.getAttributeValue(null, "domain")}/${parser.getAttributeValue(null, "path")}"
            "exclude" -> error("Everything that is not included already stays on the phone.")
            else -> section = parser.name
        }
        return found
    }

    @Test fun `only settings are saved`() {
        assertTrue(context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
        assertEquals(mapOf("full-backup-content" to saved), rules(R.xml.backup_rules))
        assertEquals(mapOf("cloud-backup" to saved, "device-transfer" to saved), rules(R.xml.data_extraction_rules))
    }

    /** The store of the look exists once in a process. A test before this one may have left it with the folder it had. */
    private fun forgetTheStoreOfOtherTests() {
        val delegate = Class.forName("dev.galaxy.toolbox.ui.AppearanceRepositoryKt").getDeclaredField("appearanceDataStore\$delegate").apply { isAccessible = true }.get(null)!!
        delegate.javaClass.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(delegate, null)
    }

    @After fun restoreStyle() = runBlocking { AppearanceRepository(context).setStyle(AppStyle.LIQUID_GLASS) }

    @Test fun `the rules name the files that the app really writes`() = runBlocking {
        forgetTheStoreOfOtherTests()
        AppearanceRepository(context).setStyle(AppStyle.MIUIX)
        WidgetSettingsStore(context).save(7, WidgetSettings())
        BackgroundStore.save(context, CustomBackgroundState())
        saved.forEach { rule ->
            val (domain, path) = rule.split('/', limit = 2)
            if (domain == "file") assertTrue(rule, File(context.filesDir, path).isFile)
            else assertTrue(rule, context.getSharedPreferences(path.removeSuffix(".xml"), 0).all.isNotEmpty())
        }
    }
}
