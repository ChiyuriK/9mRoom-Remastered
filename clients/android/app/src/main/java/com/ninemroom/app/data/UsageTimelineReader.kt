package com.ninemroom.app.data

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class UsageSession(
    val date: String,
    val packageName: String,
    val appId: String,
    val appName: String,
    val category: String,
    val startMs: Long,
    val endMs: Long,
) {
    val durationSec: Long
        get() = ((endMs - startMs).coerceAtLeast(0L) + 500L) / 1000L
}

data class LocalUsageCategory(
    val category: String,
    val seconds: Long,
)

data class LocalUsageApp(
    val appId: String,
    val packageName: String,
    val name: String,
    val category: String,
    val seconds: Long,
)

data class LocalUsageSummary(
    val label: String,
    val totalSeconds: Long,
    val categories: List<LocalUsageCategory>,
    val topApps: List<LocalUsageApp>,
    val hourlySeconds: LongArray,
    val firstUnlockAtMs: Long?,
    val studySeconds: Long = 0L,
)

data class LocalUsageDayTotal(
    val date: String,
    val totalSeconds: Long,
    val studySeconds: Long = 0L,
)

class UsageTimelineReader(
    private val context: Context,
    private val foregroundReader: ForegroundAppReader,
    private val appRules: AppRuleStore,
) {
    companion object {
        val STUDY_CATEGORIES: Set<String> = setOf(
            "coding", "writing", "reading", "meeting", "study",
        )

        fun isStudyCategory(category: String?): Boolean =
            !category.isNullOrBlank() && category.trim().lowercase(Locale.US) in STUDY_CATEGORIES

        /**
         * 合并可能重叠的时间区间 [startMs, endMs] 并返回总秒数，避免番茄钟/CTDP 与学习应用叠加重复计入。
         */
        fun mergeIntervalSeconds(intervals: List<Pair<Long, Long>>): Long {
            val valid = intervals
                .filter { (s, e) -> e > s }
                .sortedBy { it.first }
            if (valid.isEmpty()) return 0L
            var totalMs = 0L
            var curStart = valid[0].first
            var curEnd = valid[0].second
            for (i in 1 until valid.size) {
                val (s, e) = valid[i]
                if (s <= curEnd) {
                    if (e > curEnd) curEnd = e
                } else {
                    totalMs += curEnd - curStart
                    curStart = s
                    curEnd = e
                }
            }
            totalMs += curEnd - curStart
            return (totalMs + 500L) / 1000L
        }
    }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun hasPermission(): Boolean = foregroundReader.hasPermission()

    fun todayKey(): String = synchronized(dateFormat) { dateFormat.format(Date()) }

    fun readTodayStudyIntervals(): List<Pair<Long, Long>> {
        if (!hasPermission()) return emptyList()
        val (startMs, endMs, dateKey) = dayBounds(0)
        val parsed = reconstructSessions(startMs, endMs, dateKey)
        return parsed.sessions
            .filter { isStudyCategory(it.category) && it.endMs > it.startMs }
            .map { it.startMs to it.endMs }
    }

    fun readDay(dayOffset: Int = 0): LocalUsageSummary {
        val (startMs, endMs, dateKey) = dayBounds(dayOffset)
        val parsed = reconstructSessions(startMs, endMs, dateKey)
        return aggregate(dateKey, parsed.sessions, parsed.firstUnlockAtMs)
    }

    fun readRecentRange(days: Int = 7): Pair<LocalUsageSummary, List<LocalUsageDayTotal>> {
        val clamped = days.coerceIn(1, 30)
        val allSessions = mutableListOf<UsageSession>()
        val dayTotals = mutableListOf<LocalUsageDayTotal>()
        var todayUnlock: Long? = null

        for (offset in (clamped - 1) downTo 0) {
            val (startMs, endMs, dateKey) = dayBounds(-offset)
            val parsed = reconstructSessions(startMs, endMs, dateKey)
            if (offset == 0) {
                todayUnlock = parsed.firstUnlockAtMs
            }
            allSessions.addAll(parsed.sessions)
            val totalSec = parsed.sessions.sumOf { it.durationSec }
            val studySec = parsed.sessions
                .filter { isStudyCategory(it.category) }
                .sumOf { it.durationSec }
            dayTotals.add(
                LocalUsageDayTotal(
                    date = dateKey,
                    totalSeconds = totalSec,
                    studySeconds = studySec,
                ),
            )
        }

        val label = if (dayTotals.size >= 2) {
            "${dayTotals.first().date}..${dayTotals.last().date}"
        } else {
            todayKey()
        }
        return aggregate(label, allSessions, todayUnlock) to dayTotals
    }

    /**
     * 供 Phase 2 RSIP 自动化规则（电子宵禁 / 先发制人 / 分类限额）直接查询任意时间窗内的使用秒数。
     */
    fun queryRangeSeconds(
        startMs: Long,
        endMs: Long,
        predicate: (UsageSession) -> Boolean,
    ): Long {
        if (!hasPermission() || endMs <= startMs) return 0L
        val dateKey = dateFormat.format(Date(startMs))
        val parsed = reconstructSessions(startMs, endMs, dateKey)
        return parsed.sessions
            .filter(predicate)
            .sumOf { session ->
                val overlapStart = maxOf(startMs, session.startMs)
                val overlapEnd = minOf(endMs, session.endMs)
                if (overlapEnd > overlapStart) (overlapEnd - overlapStart + 500L) / 1000L else 0L
            }
    }

    /**
     * 智能识别今日清晨真正醒来时间：
     * 1. 早于 wakeWindowStartMinute（默认 04:00）视为昨夜熬夜延续，不误判为今日醒来；
     * 2. 从昨晚 20:00 起扫描解锁/活动事件，优先寻找长睡眠空窗（>= minSleepGapMinutes，默认 3 小时）后在 04:00–15:00 的首次亮屏解锁；
     * 3. 若无前置记录，退回到 wakeWindowStartMinute 后的首次解锁或首个前台应用事件。
     */
    fun detectMorningWakeAtMs(
        wakeWindowStartMinute: Int = 4 * 60,
        minSleepGapMinutes: Int = 180,
    ): Long? {
        if (!hasPermission()) return null
        val nowMs = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStartMs = cal.timeInMillis
        val wakeBoundaryMs = todayStartMs + wakeWindowStartMinute.coerceIn(0, 12 * 60) * 60_000L
        if (nowMs < wakeBoundaryMs) return null

        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val scanStartMs = todayStartMs - 4 * 3_600_000L
        val dynamicCutoffMs = todayStartMs + 15 * 3_600_000L
        val minGapMs = minSleepGapMinutes.coerceIn(30, 600) * 60_000L

        val events = runCatching { manager.queryEvents(scanStartMs, nowMs) }.getOrNull() ?: return null
        val event = UsageEvents.Event()

        var lastActiveMs = 0L
        var dynamicWakeMs: Long? = null
        var firstAfterBoundaryMs: Long? = null

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            if (ts < scanStartMs || ts > nowMs) continue
            val type = event.eventType
            val isWakeSignal = type == UsageEvents.Event.KEYGUARD_HIDDEN ||
                type == UsageEvents.Event.SCREEN_INTERACTIVE ||
                type == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == UsageEvents.Event.ACTIVITY_RESUMED)
            val isSleepSignal = type == UsageEvents.Event.SCREEN_NON_INTERACTIVE ||
                type == UsageEvents.Event.KEYGUARD_SHOWN ||
                type == UsageEvents.Event.MOVE_TO_BACKGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == UsageEvents.Event.ACTIVITY_PAUSED)

            if (isWakeSignal) {
                if (ts >= wakeBoundaryMs && firstAfterBoundaryMs == null) {
                    firstAfterBoundaryMs = ts
                }
                if (lastActiveMs > 0L &&
                    ts >= wakeBoundaryMs &&
                    ts <= dynamicCutoffMs &&
                    ts - lastActiveMs >= minGapMs
                ) {
                    dynamicWakeMs = ts
                }
                lastActiveMs = maxOf(lastActiveMs, ts)
            } else if (isSleepSignal) {
                lastActiveMs = maxOf(lastActiveMs, ts)
            }
        }

        return dynamicWakeMs ?: firstAfterBoundaryMs
    }

    private data class ReconstructedDay(
        val sessions: List<UsageSession>,
        val firstUnlockAtMs: Long?,
    )

    private fun reconstructSessions(
        startMs: Long,
        endMs: Long,
        dateKey: String,
    ): ReconstructedDay {
        if (!hasPermission() || endMs <= startMs) {
            return ReconstructedDay(emptyList(), null)
        }

        val manager = context.getSystemService(UsageStatsManager::class.java)
            ?: return ReconstructedDay(emptyList(), null)

        val events = runCatching { manager.queryEvents(startMs, endMs) }.getOrNull()
            ?: return ReconstructedDay(emptyList(), null)

        val event = UsageEvents.Event()
        val sessions = mutableListOf<UsageSession>()
        var activePackage: String? = null
        var activeStartMs = 0L
        var firstUnlockAtMs: Long? = null

        fun closeActive(atMs: Long) {
            val pkg = activePackage ?: return
            val clampedEnd = atMs.coerceIn(activeStartMs, endMs)
            val durationMs = clampedEnd - activeStartMs
            activePackage = null
            // 过滤掉异常单段（小于 1 秒或大于 6 小时未收到熄屏事件的脏数据）
            if (durationMs < 1_000L || durationMs > 6 * 3_600_000L) return

            val resolved = foregroundReader.resolvePackage(pkg)
            if (resolved.id == "desktop") return
            val rule = appRules.ruleFor(pkg)
            if (rule?.hidden == true) return

            val displayName = rule?.displayName?.takeIf { it.isNotBlank() && it != "null" } ?: resolved.name
            val category = rule?.category?.takeIf { it.isNotBlank() } ?: resolved.category.ifBlank { "other" }
            val appId = if (resolved.id == "other") pkg else resolved.id

            sessions.add(
                UsageSession(
                    date = dateKey,
                    packageName = pkg,
                    appId = appId,
                    appName = displayName,
                    category = category,
                    startMs = activeStartMs,
                    endMs = clampedEnd,
                ),
            )
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            if (ts < startMs || ts > endMs) continue

            val type = event.eventType
            val isResumed = type == UsageEvents.Event.MOVE_TO_FOREGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == UsageEvents.Event.ACTIVITY_RESUMED)
            val isPaused = type == UsageEvents.Event.MOVE_TO_BACKGROUND ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == UsageEvents.Event.ACTIVITY_PAUSED)
            val isScreenOff = type == UsageEvents.Event.SCREEN_NON_INTERACTIVE ||
                type == UsageEvents.Event.KEYGUARD_SHOWN ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type == UsageEvents.Event.DEVICE_SHUTDOWN)
            val isUnlock = type == UsageEvents.Event.KEYGUARD_HIDDEN ||
                type == UsageEvents.Event.SCREEN_INTERACTIVE

            if (isUnlock && firstUnlockAtMs == null) {
                firstUnlockAtMs = ts
            }

            when {
                isResumed -> {
                    val pkg = event.packageName.orEmpty()
                    if (pkg.isBlank()) continue
                    if (activePackage != pkg) {
                        closeActive(ts)
                        activePackage = pkg
                        activeStartMs = ts
                    }
                }
                isPaused -> {
                    if (activePackage == event.packageName) {
                        closeActive(ts)
                    }
                }
                isScreenOff -> {
                    closeActive(ts)
                }
            }
        }

        // 若查询范围包含当前时刻且最后一个应用仍在打开，截断到 endMs
        val now = System.currentTimeMillis()
        if (activePackage != null && endMs >= now - 5_000L) {
            closeActive(now)
        }

        return ReconstructedDay(sessions, firstUnlockAtMs)
    }

    private fun aggregate(
        label: String,
        sessions: List<UsageSession>,
        firstUnlockAtMs: Long?,
    ): LocalUsageSummary {
        var total = 0L
        var studyTotal = 0L
        val catMap = mutableMapOf<String, Long>()
        val appMap = mutableMapOf<String, Triple<String, String, Long>>()
        val appPkgMap = mutableMapOf<String, String>()
        val hourly = LongArray(24)

        val cal = Calendar.getInstance()
        for (session in sessions) {
            val sec = session.durationSec
            if (sec <= 0L) continue
            total += sec
            if (isStudyCategory(session.category)) {
                studyTotal += sec
            }
            catMap[session.category] = (catMap[session.category] ?: 0L) + sec

            val prev = appMap[session.appId]
            appMap[session.appId] = Triple(
                session.appName,
                session.category,
                (prev?.third ?: 0L) + sec,
            )
            appPkgMap[session.appId] = session.packageName

            var cursor = session.startMs
            var remaining = sec
            while (remaining > 0L) {
                cal.timeInMillis = cursor
                val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.add(Calendar.HOUR_OF_DAY, 1)
                val nextHourMs = cal.timeInMillis
                val secsToNextHour = ((nextHourMs - cursor) / 1000L).coerceAtLeast(1L)
                val take = minOf(remaining, secsToNextHour)
                hourly[hour] += take
                remaining -= take
                cursor += take * 1000L
            }
        }

        val sortedCats = catMap.entries
            .sortedByDescending { it.value }
            .map { LocalUsageCategory(it.key, it.value) }

        val sortedApps = appMap.entries
            .sortedByDescending { it.value.third }
            .take(30)
            .map { (appId, triple) ->
                LocalUsageApp(
                    appId = appId,
                    packageName = appPkgMap[appId].orEmpty(),
                    name = triple.first,
                    category = triple.second,
                    seconds = triple.third,
                )
            }

        return LocalUsageSummary(
            label = label,
            totalSeconds = total,
            categories = sortedCats,
            topApps = sortedApps,
            hourlySeconds = hourly,
            firstUnlockAtMs = firstUnlockAtMs,
            studySeconds = studyTotal,
        )
    }

    private fun dayBounds(dayOffset: Int): Triple<Long, Long, String> {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        val startMs = cal.timeInMillis
        val dateKey = synchronized(dateFormat) { dateFormat.format(cal.time) }
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val endMs = minOf(cal.timeInMillis, System.currentTimeMillis())
        return Triple(startMs, endMs, dateKey)
    }
}
