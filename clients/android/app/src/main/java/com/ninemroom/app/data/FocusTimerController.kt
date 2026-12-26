package com.ninemroom.app.data

import android.content.Context
import com.ninemroom.app.service.NotificationCenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.time.LocalDate
import java.time.ZoneId

enum class FocusPhase {
    FOCUS,
    BREAK,
}

data class FocusState(
    val phase: FocusPhase = FocusPhase.FOCUS,
    val focusDurationSeconds: Int = 25 * 60,
    val breakDurationSeconds: Int = 5 * 60,
    val durationSeconds: Int = 25 * 60,
    val remainingSeconds: Int = 25 * 60,
    val running: Boolean = false,
    val startedAt: Long = 0,
    val completedTodaySeconds: Long = 0,
    val completedRounds: Int = 0,
    val cycleEnabled: Boolean = false,
    val countUp: Boolean = false,
    val elapsedSeconds: Int = 0,
) {
    val progress: Float
        get() = if (countUp) {
            if (elapsedSeconds <= 0) 0f else ((elapsedSeconds % 3600).let { if (it == 0) 3600 else it }) / 3600f
        } else {
            if (durationSeconds <= 0) 0f else remainingSeconds / durationSeconds.toFloat()
        }

    val display: String
        get() {
            val sec = if (countUp) elapsedSeconds else remainingSeconds
            val h = sec / 3600
            val m = (sec % 3600) / 60
            val s = sec % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }

    val isBreak: Boolean
        get() = !countUp && phase == FocusPhase.BREAK

    val phaseName: String
        get() = if (isBreak) "休息" else "专注"
}

class FocusTimerController(private val context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("nine_room_focus", Context.MODE_PRIVATE)
    private val settings = AppSettings(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val intervalLock = Any()
    private var intervalDay: String = LocalDate.now().toString()
    private val focusIntervals = mutableListOf<Pair<Long, Long>>()
    private var activeSegmentStartMs: Long = 0L
    private val _state = MutableStateFlow(load())
    val state: StateFlow<FocusState> = _state.asStateFlow()
    private var ticker: Job? = null

    init {
        val current = _state.value
        when {
            current.running && !current.countUp && current.remainingSeconds <= 0 -> {
                if (completeCurrent()) startTicker()
            }
            current.running -> startTicker()
        }
    }

    fun startCurrent() {
        if (_state.value.countUp) {
            startCountUp()
        } else if (_state.value.isBreak) {
            startBreak(_state.value.breakDurationSeconds / 60)
        } else {
            startFocus(_state.value.focusDurationSeconds / 60)
        }
    }

    fun startCountUp() {
        val now = System.currentTimeMillis()
        closeActiveFocusSegment(now)
        ensureTodayLocked()
        synchronized(intervalLock) {
            activeSegmentStartMs = now
        }
        _state.value = _state.value.copy(
            countUp = true,
            phase = FocusPhase.FOCUS,
            elapsedSeconds = 0,
            running = true,
            startedAt = now,
        )
        persist()
        startTicker()
    }

    fun finishCountUp() {
        val st = _state.value
        if (!st.countUp) return
        val now = System.currentTimeMillis()
        val elapsed = if (st.running) currentElapsed() else st.elapsedSeconds
        closeActiveFocusSegment(now)
        ticker?.cancel()
        ticker = null
        _state.value = st.copy(
            running = false,
            startedAt = 0L,
            elapsedSeconds = 0,
            completedTodaySeconds = st.completedTodaySeconds + elapsed.coerceAtLeast(0),
            completedRounds = if (elapsed >= 60) st.completedRounds + 1 else st.completedRounds,
        )
        persist()
    }

    fun startFocus(minutes: Int = _state.value.focusDurationSeconds / 60) {
        val now = System.currentTimeMillis()
        closeActiveFocusSegment(now)
        ensureTodayLocked()
        val duration = minutes.coerceIn(1, 180) * 60
        synchronized(intervalLock) {
            activeSegmentStartMs = now
        }
        _state.value = _state.value.copy(
            phase = FocusPhase.FOCUS,
            focusDurationSeconds = duration,
            durationSeconds = duration,
            remainingSeconds = duration,
            running = true,
            startedAt = now,
        )
        persist()
        startTicker()
    }

    fun startBreak(minutes: Int = _state.value.breakDurationSeconds / 60) {
        closeActiveFocusSegment(System.currentTimeMillis())
        val duration = minutes.coerceIn(1, 60) * 60
        _state.value = _state.value.copy(
            phase = FocusPhase.BREAK,
            breakDurationSeconds = duration,
            durationSeconds = duration,
            remainingSeconds = duration,
            running = true,
            startedAt = System.currentTimeMillis(),
        )
        persist()
        startTicker()
    }

    fun setPhase(phase: FocusPhase) {
        if (_state.value.phase == phase) return
        closeActiveFocusSegment(System.currentTimeMillis())
        ticker?.cancel()
        ticker = null
        val duration = if (phase == FocusPhase.BREAK) {
            _state.value.breakDurationSeconds
        } else {
            _state.value.focusDurationSeconds
        }
        _state.value = _state.value.copy(
            phase = phase,
            durationSeconds = duration,
            remainingSeconds = duration,
            running = false,
            startedAt = 0,
        )
        persist()
    }

    fun setDuration(minutes: Int) {
        closeActiveFocusSegment(System.currentTimeMillis())
        ticker?.cancel()
        ticker = null
        val duration = if (_state.value.isBreak) {
            minutes.coerceIn(1, 60) * 60
        } else {
            minutes.coerceIn(1, 180) * 60
        }
        _state.value = if (_state.value.isBreak) {
            _state.value.copy(
                breakDurationSeconds = duration,
                durationSeconds = duration,
                remainingSeconds = duration,
                running = false,
                startedAt = 0,
            )
        } else {
            _state.value.copy(
                focusDurationSeconds = duration,
                durationSeconds = duration,
                remainingSeconds = duration,
                running = false,
                startedAt = 0,
            )
        }
        persist()
    }

    fun applySettings(
        focusMinutes: Int,
        breakMinutes: Int,
        cycleEnabled: Boolean,
        countUp: Boolean = false,
    ) {
        closeActiveFocusSegment(System.currentTimeMillis())
        ticker?.cancel()
        ticker = null
        val focusDuration = focusMinutes.coerceIn(1, 180) * 60
        val breakDuration = breakMinutes.coerceIn(1, 60) * 60
        val nextPhase = if (countUp) FocusPhase.FOCUS else _state.value.phase
        val duration = if (nextPhase == FocusPhase.BREAK) breakDuration else focusDuration
        _state.value = _state.value.copy(
            countUp = countUp,
            phase = nextPhase,
            focusDurationSeconds = focusDuration,
            breakDurationSeconds = breakDuration,
            cycleEnabled = if (countUp) false else cycleEnabled,
            durationSeconds = duration,
            remainingSeconds = duration,
            elapsedSeconds = 0,
            running = false,
            startedAt = 0,
        )
        persist()
    }

    fun pause() {
        if (!_state.value.running) return
        val now = System.currentTimeMillis()
        closeActiveFocusSegment(now)
        ticker?.cancel()
        ticker = null
        _state.value = if (_state.value.countUp) {
            _state.value.copy(
                running = false,
                elapsedSeconds = currentElapsed(),
                startedAt = 0,
            )
        } else {
            _state.value.copy(
                running = false,
                remainingSeconds = currentRemaining(),
                startedAt = 0,
            )
        }
        persist()
    }

    fun resume() {
        val st = _state.value
        if (st.running) return
        if (!st.countUp && st.remainingSeconds <= 0) return
        val now = System.currentTimeMillis()
        if (!st.isBreak) {
            ensureTodayLocked()
            synchronized(intervalLock) {
                activeSegmentStartMs = now
            }
        }
        val started = if (st.countUp) {
            now - st.elapsedSeconds * 1000L
        } else {
            val elapsed = st.durationSeconds - st.remainingSeconds
            now - elapsed * 1000L
        }
        _state.value = st.copy(
            running = true,
            startedAt = started,
        )
        persist()
        startTicker()
    }

    fun reset() {
        closeActiveFocusSegment(System.currentTimeMillis())
        ticker?.cancel()
        ticker = null
        _state.value = _state.value.copy(
            remainingSeconds = _state.value.durationSeconds,
            elapsedSeconds = 0,
            running = false,
            startedAt = 0,
        )
        persist()
    }

    fun todayFocusIntervals(nowMs: Long = System.currentTimeMillis()): List<Pair<Long, Long>> {
        ensureTodayLocked()
        val todayStart = todayStartMs()
        val state = _state.value
        val result = mutableListOf<Pair<Long, Long>>()
        synchronized(intervalLock) {
            focusIntervals.forEach { (s, e) ->
                val cs = maxOf(s, todayStart)
                val ce = minOf(e, nowMs)
                if (ce > cs) result.add(cs to ce)
            }
            if (state.running && !state.isBreak) {
                val segStart = if (activeSegmentStartMs > 0L) activeSegmentStartMs else state.startedAt
                if (segStart > 0L) {
                    val expectedEnd = if (!state.countUp && state.startedAt > 0L) {
                        state.startedAt + state.durationSeconds * 1000L
                    } else {
                        nowMs
                    }
                    val cs = maxOf(segStart, todayStart)
                    val ce = minOf(nowMs, expectedEnd)
                    if (ce > cs) result.add(cs to ce)
                }
            }
        }
        return result
    }

    fun focusSecondsToday(): Long {
        val merged = UsageTimelineReader.mergeIntervalSeconds(todayFocusIntervals())
        val state = _state.value
        return maxOf(merged, state.completedTodaySeconds)
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(1000)
                val st = _state.value
                if (st.countUp) {
                    _state.value = st.copy(elapsedSeconds = currentElapsed())
                } else {
                    val remaining = currentRemaining()
                    if (remaining <= 0) {
                        if (!completeCurrent()) break
                    } else {
                        _state.value = st.copy(remainingSeconds = remaining)
                    }
                }
            }
        }
    }

    private fun completeCurrent(): Boolean {
        val current = _state.value
        val now = System.currentTimeMillis()
        var continueCycle = false
        if (current.phase == FocusPhase.FOCUS) {
            val expectedEnd = if (current.startedAt > 0L) {
                minOf(now, current.startedAt + current.durationSeconds * 1000L)
            } else {
                now
            }
            closeActiveFocusSegment(expectedEnd)
            continueCycle = current.cycleEnabled
            val next = current.copy(
                phase = FocusPhase.BREAK,
                durationSeconds = current.breakDurationSeconds,
                remainingSeconds = current.breakDurationSeconds,
                running = continueCycle,
                startedAt = if (continueCycle) now else 0,
                completedTodaySeconds = current.completedTodaySeconds + current.focusDurationSeconds,
                completedRounds = current.completedRounds + 1,
            )
            _state.value = next
            if (settings.notifyFocusDone) {
                NotificationCenter.focusDone(
                    context,
                    if (continueCycle) {
                        "这一轮完成了，已开始 ${current.breakDurationSeconds / 60} 分钟休息。"
                    } else {
                        "这一轮完成了，起来活动一下。"
                    },
                )
            }
        } else {
            continueCycle = current.cycleEnabled
            if (continueCycle) {
                ensureTodayLocked()
                synchronized(intervalLock) {
                    activeSegmentStartMs = now
                }
            }
            val next = current.copy(
                phase = FocusPhase.FOCUS,
                durationSeconds = current.focusDurationSeconds,
                remainingSeconds = current.focusDurationSeconds,
                running = continueCycle,
                startedAt = if (continueCycle) now else 0,
            )
            _state.value = next
            if (settings.notifyFocusDone) {
                NotificationCenter.breakDone(
                    context,
                    if (continueCycle) "休息结束，已开始下一轮专注。" else "准备好开始下一轮专注了吗？",
                )
            }
        }
        persist()
        return continueCycle
    }

    private fun closeActiveFocusSegment(endMs: Long) {
        ensureTodayLocked()
        synchronized(intervalLock) {
            val start = activeSegmentStartMs
            activeSegmentStartMs = 0L
            if (start > 0L && endMs > start) {
                val todayStart = todayStartMs()
                val clampedStart = maxOf(start, todayStart)
                if (endMs > clampedStart) {
                    focusIntervals.add(clampedStart to endMs)
                }
            }
        }
    }

    private fun ensureTodayLocked() {
        val today = LocalDate.now().toString()
        synchronized(intervalLock) {
            if (intervalDay != today) {
                intervalDay = today
                focusIntervals.clear()
                if (_state.value.completedTodaySeconds != 0L) {
                    _state.value = _state.value.copy(completedTodaySeconds = 0L)
                }
            }
        }
    }

    private fun todayStartMs(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun serializeIntervals(items: List<Pair<Long, Long>>): String {
        val arr = JSONArray()
        items.takeLast(200).forEach { (s, e) ->
            arr.put(JSONArray().put(s).put(e))
        }
        return arr.toString()
    }

    private fun parseIntervals(raw: String?): List<Pair<Long, Long>> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONArray(i) ?: continue
                    val s = item.optLong(0, 0L)
                    val e = item.optLong(1, 0L)
                    if (s > 0L && e > s) add(s to e)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun currentRemaining(): Int {
        val state = _state.value
        if (!state.running || state.startedAt <= 0) return state.remainingSeconds
        val elapsed = ((System.currentTimeMillis() - state.startedAt) / 1000).toInt()
        return (state.durationSeconds - elapsed).coerceAtLeast(0)
    }

    private fun currentElapsed(): Int {
        val state = _state.value
        if (!state.running || state.startedAt <= 0) return state.elapsedSeconds
        return ((System.currentTimeMillis() - state.startedAt) / 1000).toInt().coerceAtLeast(0)
    }

    private fun load(): FocusState {
        val today = LocalDate.now().toString()
        val storedDay = preferences.getString("day", today).orEmpty()
        intervalDay = today
        val completed = if (storedDay == today) {
            synchronized(intervalLock) {
                focusIntervals.clear()
                focusIntervals.addAll(parseIntervals(preferences.getString("focus_intervals_today", null)))
                activeSegmentStartMs = preferences.getLong("active_segment_start", 0L)
            }
            preferences.getLong("completed_today", 0)
        } else {
            synchronized(intervalLock) {
                focusIntervals.clear()
                activeSegmentStartMs = 0L
            }
            preferences.edit()
                .putString("day", today)
                .putLong("completed_today", 0)
                .putString("focus_intervals_today", "[]")
                .putLong("active_segment_start", 0L)
                .apply()
            0
        }
        val storedDuration = preferences.getInt("duration", 25 * 60)
        val focusDuration = preferences.getInt("focus_duration", storedDuration)
            .coerceIn(60, 180 * 60)
        val breakDuration = preferences.getInt("break_duration", 5 * 60)
            .coerceIn(60, 60 * 60)
        val phase = runCatching {
            FocusPhase.valueOf(preferences.getString("phase", FocusPhase.FOCUS.name).orEmpty())
        }.getOrDefault(FocusPhase.FOCUS)
        val duration = if (phase == FocusPhase.BREAK) breakDuration else focusDuration
        val running = preferences.getBoolean("running", false)
        val startedAt = preferences.getLong("started_at", 0)
        val pausedRemaining = preferences.getInt("remaining", duration)
        val completedRounds = preferences.getInt("completed_rounds", 0)
        val cycleEnabled = preferences.getBoolean("cycle_enabled", false)
        val countUp = preferences.getBoolean("count_up", false)
        val savedElapsed = preferences.getInt("elapsed_seconds", 0).coerceAtLeast(0)
        if (running && startedAt > 0) {
            if ((countUp || phase == FocusPhase.FOCUS) && activeSegmentStartMs <= 0L) {
                activeSegmentStartMs = startedAt
            }
            val elapsed = ((System.currentTimeMillis() - startedAt) / 1000).toInt().coerceAtLeast(0)
            val remaining = (duration - elapsed).coerceAtLeast(0)
            return FocusState(
                phase = if (countUp) FocusPhase.FOCUS else phase,
                focusDurationSeconds = focusDuration,
                breakDurationSeconds = breakDuration,
                durationSeconds = duration,
                remainingSeconds = remaining,
                running = true,
                startedAt = startedAt,
                completedTodaySeconds = completed,
                completedRounds = completedRounds,
                cycleEnabled = if (countUp) false else cycleEnabled,
                countUp = countUp,
                elapsedSeconds = if (countUp) elapsed else 0,
            )
        }
        synchronized(intervalLock) {
            activeSegmentStartMs = 0L
        }
        return FocusState(
            phase = if (countUp) FocusPhase.FOCUS else phase,
            focusDurationSeconds = focusDuration,
            breakDurationSeconds = breakDuration,
            durationSeconds = duration,
            remainingSeconds = pausedRemaining.coerceIn(0, duration),
            running = false,
            startedAt = 0,
            completedTodaySeconds = completed,
            completedRounds = completedRounds,
            cycleEnabled = if (countUp) false else cycleEnabled,
            countUp = countUp,
            elapsedSeconds = if (countUp) savedElapsed else 0,
        )
    }

    private fun persist() {
        val state = _state.value
        val (intervalsJson, activeSeg) = synchronized(intervalLock) {
            serializeIntervals(focusIntervals) to activeSegmentStartMs
        }
        preferences.edit()
            .putString("phase", state.phase.name)
            .putInt("focus_duration", state.focusDurationSeconds)
            .putInt("break_duration", state.breakDurationSeconds)
            .putInt("duration", state.durationSeconds)
            .putInt("remaining", state.remainingSeconds)
            .putBoolean("running", state.running)
            .putLong("started_at", state.startedAt)
            .putLong("completed_today", state.completedTodaySeconds)
            .putInt("completed_rounds", state.completedRounds)
            .putBoolean("cycle_enabled", state.cycleEnabled)
            .putBoolean("count_up", state.countUp)
            .putInt("elapsed_seconds", state.elapsedSeconds)
            .putString("day", LocalDate.now().toString())
            .putString("focus_intervals_today", intervalsJson)
            .putLong("active_segment_start", activeSeg)
            .apply()
    }
}
