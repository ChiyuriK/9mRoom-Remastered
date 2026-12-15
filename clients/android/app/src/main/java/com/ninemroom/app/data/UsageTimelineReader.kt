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
)

data class LocalUsageDayTotal(
    val date: String,
    val totalSeconds: Long,
)

class UsageTimelineReader(
    private val context: Context,
    private val foregroundReader: ForegroundAppReader,
    private val appRules: AppRuleStore,
) {
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun hasPermission(): Boolean = foregroundReader.hasPermission()

    fun todayKey(): String = dateFormat.format(Date())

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
            dayTotals.add(
                LocalUsageDayTotal(
                    date = dateKey,
                    totalSeconds = parsed.sessions.sumOf { it.durationSec },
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
        val catMap = mutableMapOf<String, Long>()
        val appMap = mutableMapOf<String, Triple<String, String, Long>>()
        val appPkgMap = mutableMapOf<String, String>()
        val hourly = LongArray(24)

        val cal = Calendar.getInstance()
        for (session in sessions) {
            val sec = session.durationSec
            if (sec <= 0L) continue
            total += sec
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
        val dateKey = dateFormat.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val endMs = minOf(cal.timeInMillis, System.currentTimeMillis())
        return Triple(startMs, endMs, dateKey)
    }
}
