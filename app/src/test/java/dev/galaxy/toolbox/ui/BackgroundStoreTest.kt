package dev.galaxy.toolbox.ui

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** An app that offers one picture, as the file picker does. */
internal class PictureProvider : ContentProvider() {
    companion object {
        val uri: Uri = Uri.parse("content://pictures/1")
        var name = "photo.png"
        var size = 100L
        var file: File? = null
        /** [file] null stands for a picture that the other app does not hand over. */
        fun offer(name: String, size: Long, file: File?) { this.name = name; this.size = size; this.file = file }
        fun register() { Robolectric.buildContentProvider(PictureProvider::class.java).create("pictures") }
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(name, size)) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file ?: throw SecurityException("Permission Denial: opening provider"), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackgroundStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(context.filesDir, "backgrounds")
    private fun picture(file: File) = file.apply {
        parentFile?.mkdirs()
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).run { outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }; recycle() }
    }
    private fun files() = folder.list().orEmpty().toSet()

    @Before fun empty() { folder.deleteRecursively(); BackgroundStore.save(context, CustomBackgroundState()) }

    @Test fun presetsSurviveReloadAndDeletingActivePresetDisablesCustomBackground() {
        val preset = BackgroundPreset("test-background", "測試", "test-background.png", "png",
            fill = BackgroundFill.CONTAIN, aspect = BackgroundAspect.WIDE,
            zoom = 1.7f, panX = .2f, blur = 4f, brightness = .8f, overlay = .4f)
        picture(BackgroundStore.file(context, preset))
        BackgroundStore.save(context, CustomBackgroundState(true, preset.id, listOf(preset)))
        val loaded = BackgroundStore.load(context)
        assertEquals(preset, loaded.active)
        assertTrue(loaded.enabled)
        val removed = BackgroundStore.delete(context, loaded, preset.id)
        assertFalse(removed.enabled)
        assertNull(removed.active)
        assertFalse(BackgroundStore.file(context, preset).exists())
        BackgroundStore.save(context, removed)
    }

    @Test fun freeCropKeepsOriginalRatioWhileScreenCropUsesDisplayRatio() {
        val media = BackgroundMedia(null, null, 1200, 800, .5f)
        val free = sourceCrop(media, BackgroundPreset("free", "", "", "png", aspect = BackgroundAspect.FREE), 9f / 16f)
        val screen = sourceCrop(media, BackgroundPreset("screen", "", "", "png", aspect = BackgroundAspect.SCREEN), 9f / 16f)
        assertEquals(1.5f, free.width() / free.height(), .0001f)
        assertEquals(9f / 16f, screen.width() / screen.height(), .0001f)
    }

    /** The backup holds names and adjustments, but not the pictures. */
    @Test fun restoredBackgroundWaitsForItsPicture() {
        val preset = BackgroundPreset("restored", "海邊", "restored.png", "png", zoom = 2f, blur = 3f)
        BackgroundStore.save(context, CustomBackgroundState(true, preset.id, listOf(preset)))
        val restored = BackgroundStore.load(context)
        assertEquals(listOf(preset.copy(missing = true)), restored.presets)
        assertNull("Nothing to show yet", restored.active)

        BackgroundStore.save(context, restored)
        picture(BackgroundStore.file(context, preset))
        assertEquals("Shown again as soon as the picture is there", preset, BackgroundStore.load(context).active)
    }

    @Test fun onlyPicturesThatNobodyNeedsAreDeleted() {
        val saved = BackgroundPreset("saved", "海邊", "saved.png", "png")
        BackgroundStore.save(context, CustomBackgroundState(true, saved.id, listOf(saved)))
        listOf("saved.png", "cropping.png", "forgotten.png").forEach { picture(File(folder, it)) }
        BackgroundStore.deleteUnused(context, inUse = "cropping.png")
        assertEquals(setOf("saved.png", "cropping.png"), files())
        BackgroundStore.deleteUnused(context, inUse = null)
        assertEquals(setOf("saved.png"), files())
    }

    @Test fun importSaysWhatIsWrongAndLeavesNothingBehind() = runBlocking {
        PictureProvider.register()
        val source = picture(File(context.cacheDir, "photo.png"))
        PictureProvider.offer("海邊.png", source.length(), source)
        val imported = BackgroundStore.import(context, PictureProvider.uri)
        assertEquals("海邊", imported.name)
        assertEquals(setOf(imported.fileName), files())
        BackgroundStore.file(context, imported).delete()

        fun problem() = runBlocking { runCatching { BackgroundStore.import(context, PictureProvider.uri) }.exceptionOrNull() }
        PictureProvider.offer("海邊.png", 21L * 1024 * 1024, source)
        assertEquals("圖片太大，請選擇較小的檔案。", (problem() as PictureProblem).message)
        PictureProvider.offer("海邊.png", 10, File(context.cacheDir, "text").apply { writeText("no picture") })
        assertEquals("不支援此圖片格式或無法解碼。", (problem() as PictureProblem).message)
        PictureProvider.offer("海邊.png", 10, null)
        assertFalse("A system message is not meant for the screen", problem() is PictureProblem)
        assertEquals(emptySet<String>(), files())
    }

    @Test fun pictureIsCoveredOnlyAsFarAsTheThemeNeedsIt() {
        fun veil(brightness: Float, dark: Boolean) = themeVeil(BackgroundPreset("", "", "", "png", luminance = brightness), dark)
        assertEquals(0f, veil(.2f, dark = true), 0f)
        assertEquals(0f, veil(.8f, dark = false), 0f)
        assertEquals(.58f, veil(1f, dark = true), .01f)
        assertEquals(.58f, veil(0f, dark = false), .01f)
        assertTrue(veil(.6f, dark = true) < veil(.9f, dark = true))
    }
}
