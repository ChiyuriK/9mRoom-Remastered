package com.ninemroom.app.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Android 本地 90 天每日屏幕/专注汇总快照存储：
 * 系统 UsageStatsManager 精细事件通常只保留 7–10 天，此类将每日聚合的 totalSeconds 与 studySeconds
 * 持续落盘至 filesDir/usage_history_90d.json（最多保留 95 天，文件体积 < 5 KB），
 * 使离线模式也能随着日常使用逐步填满 90 天专注热力图。
 */
class LocalUsageHistoryStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "usage_history_90d.json")
    private val lock = Any()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private var cache: MutableMap<String, LocalUsageDayTotal>? = null

    fun loadMap(): Map<String, LocalUsageDayTotal> = synchronized(lock) {
        ensureLoadedLocked().toMap()
    }

    fun recordDays(days: List<LocalUsageDayTotal>) = synchronized(lock) {
        if (days.isEmpty()) return@synchronized
        val map = ensureLoadedLocked()
        var changed = false
        for (day in days) {
            if (day.date.length != 10) continue
            val prev = map[day.date]
            val nextTotal = maxOf(prev?.totalSeconds ?: 0L, day.totalSeconds.coerceAtLeast(0L))
            val nextStudy = maxOf(prev?.studySeconds ?: 0L, day.studySeconds.coerceAtLeast(0L))
            if (prev == null || prev.totalSeconds != nextTotal || prev.studySeconds != nextStudy) {
                map[day.date] = LocalUsageDayTotal(day.date, nextTotal, nextStudy)
                changed = true
            }
        }
        if (changed) {
            pruneAndPersistLocked(map)
        }
    }

    fun recordTodayFocus(dateKey: String, focusSeconds: Long) = synchronized(lock) {
        if (dateKey.length != 10 || focusSeconds <= 0L) return@synchronized
        val map = ensureLoadedLocked()
        val prev = map[dateKey]
        val nextStudy = maxOf(prev?.studySeconds ?: 0L, focusSeconds)
        val nextTotal = maxOf(prev?.totalSeconds ?: 0L, nextStudy)
        if (prev == null || prev.studySeconds != nextStudy || prev.totalSeconds != nextTotal) {
            map[dateKey] = LocalUsageDayTotal(dateKey, nextTotal, nextStudy)
            pruneAndPersistLocked(map)
        }
    }

    fun toFocusHistoryPayload(): JSONObject = synchronized(lock) {
        val map = ensureLoadedLocked()
        val daysObj = JSONObject()
        map.entries.sortedBy { it.key }.forEach { (date, entry) ->
            if (entry.studySeconds > 0L) {
                daysObj.put(date, entry.studySeconds)
            }
        }
        JSONObject().put("days", daysObj)
    }

    /**
     * 按天取最大值合并远端专注历史；若本机存在远端缺失或时长更高的日期，返回 true 提示回推。
     */
    fun mergeRemoteFocusHistory(payload: JSONObject): Boolean = synchronized(lock) {
        val daysObj = payload.optJSONObject("days") ?: payload
        val map = ensureLoadedLocked()
        val remoteDays = hashMapOf<String, Long>()
        var changed = false
        val keys = daysObj.keys()
        while (keys.hasNext()) {
            val date = keys.next()
            if (date.length != 10) continue
            val sec = daysObj.optLong(date, 0L).coerceAtLeast(0L)
            if (sec <= 0L) continue
            remoteDays[date] = sec
            val prev = map[date]
            val nextStudy = maxOf(prev?.studySeconds ?: 0L, sec)
            val nextTotal = maxOf(prev?.totalSeconds ?: 0L, nextStudy)
            if (prev == null || prev.studySeconds != nextStudy || prev.totalSeconds != nextTotal) {
                map[date] = LocalUsageDayTotal(date, nextTotal, nextStudy)
                changed = true
            }
        }
        if (changed) {
            pruneAndPersistLocked(map)
        }
        map.any { (date, entry) -> entry.studySeconds > 0L && entry.studySeconds > (remoteDays[date] ?: 0L) }
    }

    private fun ensureLoadedLocked(): MutableMap<String, LocalUsageDayTotal> {
        cache?.let { return it }
        val map = linkedMapOf<String, LocalUsageDayTotal>()
        if (file.exists()) {
            runCatching {
                val root = JSONObject(file.readText())
                val keys = root.keys()
                while (keys.hasNext()) {
                    val date = keys.next()
                    val obj = root.optJSONObject(date) ?: continue
                    val total = obj.optLong("total", 0L).coerceAtLeast(0L)
                    val study = obj.optLong("study", 0L).coerceAtLeast(0L)
                    if (date.length == 10 && (total > 0L || study > 0L)) {
                        map[date] = LocalUsageDayTotal(date, total, study)
                    }
                }
            }
        }
        cache = map
        return map
    }

    private fun pruneAndPersistLocked(map: MutableMap<String, LocalUsageDayTotal>) {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -95) }
        val cutoff = synchronized(dateFormat) { dateFormat.format(cal.time) }
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().key < cutoff) iter.remove()
        }
        val root = JSONObject()
        map.entries.sortedBy { it.key }.forEach { (date, entry) ->
            root.put(
                date,
                JSONObject()
                    .put("total", entry.totalSeconds)
                    .put("study", entry.studySeconds),
            )
        }
        runCatching { file.writeText(root.toString()) }
    }
}
