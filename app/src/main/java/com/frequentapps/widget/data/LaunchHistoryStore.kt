package com.frequentapps.widget.data

import android.content.Context
import com.frequentapps.widget.model.DailyAppHistory
import org.json.JSONObject
import java.io.File

/**
 * Atomic JSON store for per-package daily launch counts and last launch timestamp.
 */
class LaunchHistoryStore(context: Context) {

    private val file = File(context.filesDir, FILE_NAME)
    private val tmpFile = File(context.filesDir, "$FILE_NAME.tmp")

    fun load(): Map<String, DailyAppHistory> = synchronized(FILE_LOCK) {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(file.readText())
            val result = LinkedHashMap<String, DailyAppHistory>(root.length())
            val keys = root.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val obj = root.optJSONObject(pkg) ?: continue
                val lastLaunch = obj.optLong(KEY_LAST_LAUNCH, 0L)
                val daysObj = obj.optJSONObject(KEY_DAYS)
                val dayMap = LinkedHashMap<Long, Int>()
                if (daysObj != null) {
                    val dayKeys = daysObj.keys()
                    while (dayKeys.hasNext()) {
                        val dStr = dayKeys.next()
                        val d = dStr.toLongOrNull() ?: continue
                        val c = daysObj.optInt(dStr, 0)
                        if (c > 0) dayMap[d] = c
                    }
                }
                result[pkg] = DailyAppHistory(dailyCounts = dayMap, lastLaunchMs = lastLaunch)
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun save(history: Map<String, DailyAppHistory>) = synchronized(FILE_LOCK) {
        val root = JSONObject()
        for ((pkg, entry) in history) {
            val obj = JSONObject()
            obj.put(KEY_LAST_LAUNCH, entry.lastLaunchMs)
            val daysObj = JSONObject()
            for ((day, count) in entry.dailyCounts) {
                if (count > 0) {
                    daysObj.put(day.toString(), count)
                }
            }
            obj.put(KEY_DAYS, daysObj)
            root.put(pkg, obj)
        }
        tmpFile.writeText(root.toString())
        if (!tmpFile.renameTo(file)) {
            file.writeText(root.toString())
            tmpFile.delete()
        }
    }

    fun clear() = synchronized(FILE_LOCK) {
        file.delete()
        tmpFile.delete()
    }

    companion object {
        private val FILE_LOCK = Any()
        private const val FILE_NAME = "launch_history.json"
        private const val KEY_LAST_LAUNCH = "lastLaunchMs"
        private const val KEY_DAYS = "days"
    }
}
