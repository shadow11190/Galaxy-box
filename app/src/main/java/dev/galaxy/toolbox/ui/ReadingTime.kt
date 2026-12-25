package dev.galaxy.toolbox.ui

import android.text.format.DateFormat
import dev.galaxy.toolbox.model.DisplayFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Date and time of a reading without the year. Chinese writes the month first; English keeps the order of the phone's region, as the widgets do:
 * 10/28, but 28/10 in Great Britain.
 */
internal fun readingTime(epochMillis: Long, language: AppLanguage): String = if (language != AppLanguage.EN) DisplayFormat.dateTime(epochMillis)
    else DisplayFormat.dateTime(epochMillis, monthDay = DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMdd"))

/** Date and time of a stored reading in the time zone of the phone. */
internal fun formatImportTime(value: String, zone: ZoneId = ZoneId.systemDefault()): String = runCatching {
    Instant.parse(value).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"))
}.getOrElse { "時間格式無法辨識" }
