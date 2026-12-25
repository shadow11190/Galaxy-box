package dev.galaxy.toolbox.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import dev.galaxy.toolbox.data.Failures
import dev.galaxy.toolbox.model.Reading

/** Android 13 confirms every copy by itself. Older versions say nothing, so the app does. */
internal fun copyText(context: Context, label: String, text: String): Boolean {
    val copied = runCatching {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(AppText.forContext(context, label), text))
    }.onFailure(Failures::log).isSuccess
    if (!copied) say(context, "無法複製，請重試。")
    else if (Build.VERSION.SDK_INT <= 32) say(context, "已複製")
    return copied
}

/** Opens the share sheet of the system. The text leaves the app only when the person picks a target there. */
internal fun shareText(context: Context, text: String): Boolean {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    val opened = runCatching { context.startActivity(Intent.createChooser(send, null)) }.onFailure(Failures::log).isSuccess
    if (!opened) say(context, "無法開啟分享，請重試。")
    return opened
}

/** "Name: value" the way the page shows it, in the language and temperature unit of the app. */
internal fun readingText(reading: Reading, language: AppLanguage, unit: TemperatureDisplayUnit): String {
    fun shown(text: String) = TemperatureText.display(AppText.translate(text, language), unit)
    return shown(reading.label) + (if (language == AppLanguage.EN) ": " else "：") + shown(catalogReadingValue(reading, language))
}

private fun say(context: Context, text: String) = Toast.makeText(context, AppText.forContext(context, text), Toast.LENGTH_SHORT).show()
