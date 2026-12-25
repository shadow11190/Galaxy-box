package dev.galaxy.toolbox.data

import android.content.Context
import androidx.core.content.edit
import dev.galaxy.toolbox.diagnostics.DeviceTest
import org.json.JSONArray
import org.json.JSONObject

/** What the person decided after a test. A skipped test is remembered too, but it is not a result. */
enum class TestVerdict(val label: String) {
    NORMAL("使用者確認正常"), PROBLEM("使用者觀察到問題"), SKIPPED("略過／未判讀")
}

internal data class DeviceTestRecord(val test: DeviceTest, val verdict: TestVerdict, val time: Long, val model: String, val version: String)

/** Verdicts of the device tests and the rest of an interrupted run. They stay until the person deletes them. */
internal class DeviceTestHistory(context: Context) {
    private val preferences = context.getSharedPreferences("device_tests", Context.MODE_PRIVATE)

    /** Newest first. An entry this version does not know, for example a test that no longer exists, is left out. */
    fun read(): List<DeviceTestRecord> {
        val records = runCatching { JSONArray(preferences.getString("history", "[]")) }.getOrElse { JSONArray() }
        return (0 until records.length()).mapNotNull { index ->
            runCatching {
                val item = records.getJSONObject(index)
                DeviceTestRecord(DeviceTest.valueOf(item.getString("test")), TestVerdict.valueOf(item.getString("result")),
                    item.getLong("time"), item.getString("model"), item.getString("version"))
            }.getOrNull()
        }
    }

    fun save(records: List<DeviceTestRecord>) {
        val items = JSONArray()
        records.forEach { record ->
            items.put(JSONObject().apply {
                put("test", record.test.name)
                put("result", record.verdict.name)
                put("time", record.time)
                put("model", record.model)
                put("version", record.version)
            })
        }
        preferences.edit { putString("history", items.toString()) }
    }

    /** Tests of a run through several tests that have no verdict yet. */
    var unfinished: List<DeviceTest>
        get() = preferences.getString("unfinished", null).orEmpty().split(',')
            .mapNotNull { name -> DeviceTest.entries.firstOrNull { it.name == name } }
        set(tests) = preferences.edit { putString("unfinished", tests.joinToString(",") { it.name }) }
}
