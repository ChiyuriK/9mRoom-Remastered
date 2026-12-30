package com.ninemroom.app

import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import com.ninemroom.app.data.AvatarData
import com.ninemroom.app.data.AvatarStore
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.data.AppCategoryStore
import com.ninemroom.app.data.AppRuleStore
import com.ninemroom.app.data.ChatLine
import com.ninemroom.app.data.ConnectionStatus
import com.ninemroom.app.data.DisciplineStore
import com.ninemroom.app.data.FocusTimerController
import com.ninemroom.app.data.ForegroundAppReader
import com.ninemroom.app.data.LocalUsageHistoryStore
import com.ninemroom.app.data.LogLine
import com.ninemroom.app.data.MediaReader
import com.ninemroom.app.data.PresenceSocket
import com.ninemroom.app.data.RoomApi
import com.ninemroom.app.data.RoomInfo
import com.ninemroom.app.data.RoomMember
import com.ninemroom.app.data.ServerAddress
import com.ninemroom.app.data.StatusBlockRule
import com.ninemroom.app.data.StatusLayoutStore
import com.ninemroom.app.data.SyncApi
import com.ninemroom.app.data.TodoStore
import com.ninemroom.app.data.UsageTimelineReader
import com.ninemroom.app.data.defaultStatusTemplate
import com.ninemroom.app.data.nowTime
import com.ninemroom.app.data.parseMember
import com.ninemroom.app.data.parseMembers
import com.ninemroom.app.data.parseAvatar
import com.ninemroom.app.service.NotificationCenter
import com.ninemroom.app.service.PresenceService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class RoomUiState(
    val status: ConnectionStatus = ConnectionStatus.Idle,
    val serverUrl: String = "",
    val roomCode: String = "",
    val roomName: String = "",
    val displayName: String = "",
    val members: List<RoomMember> = emptyList(),
    val selfId: String? = null,
    val selfMode: String = "focusing",
    val chat: List<ChatLine> = emptyList(),
    val logs: List<LogLine> = emptyList(),
    val error: String? = null,
    val showMain: Boolean = false,
    val keepOnline: Boolean = true,
    val keepAliveOnSwipe: Boolean = false,
    val overlayEnabled: Boolean = true,
    val notifyRoomEvents: Boolean = true,
    val notifyFocusDone: Boolean = true,
    val shareApp: Boolean = true,
    val shareMusic: Boolean = true,
    val mediaWhitelistEnabled: Boolean = false,
    val mediaWhitelistPackages: Set<String> = emptySet(),
    val autoStart: Boolean = true,
    val autoConnect: Boolean = true,
    val homeRoomCode: String = "",
    val homeRoomName: String = "",
    val roomKind: String = "",
    val currentTodo: String = "",
    val overlayOpacity: Float = 0.9f,
    val overlaySize: Int = 140,
    val overlayMargin: Int = 8,
    val selfAvatar: AvatarData? = null,
    val serverCapabilities: Set<String> = emptySet(),
    val studyAppReminderEnabled: Boolean = true,
    val recentServers: List<String> = emptyList(),
    val recentRooms: List<com.ninemroom.app.data.RecentRoomItem> = emptyList(),
    val canRenameRoom: Boolean = false,
) {
    val isServerRoom: Boolean
        get() = roomKind == "server"
    val hasFriendRooms: Boolean
        get() = "friend_rooms" in serverCapabilities
    val hasSyncV2: Boolean
        get() = "sync_v2" in serverCapabilities
    val hasSyncPush: Boolean
        get() = "sync_push" in serverCapabilities
    val hasHeatmap90d: Boolean
        get() = "heatmap_90d" in serverCapabilities
    val self: RoomMember?
        get() = members.firstOrNull { it.id == selfId }

    val onlineCount: Int
        get() = members.count { it.online }
}

class RoomController(
    context: Context,
    private val todoStore: TodoStore,
    private val appRules: AppRuleStore,
    private val appCategories: AppCategoryStore,
    private val statusLayout: StatusLayoutStore,
    private val focusTimer: FocusTimerController,
    private val disciplineStore: DisciplineStore,
    private val localUsageHistory: LocalUsageHistoryStore,
) {
    private val appContext = context.applicationContext
    private val settings = AppSettings(appContext)
    private val api = RoomApi()
    private val syncApi = SyncApi()
    private val foregroundAppReader = ForegroundAppReader(appContext)
    private val usageTimelineReader = UsageTimelineReader(appContext, foregroundAppReader, appRules)
    private val mediaReader = MediaReader(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialRoom = if (settings.autoConnect && settings.homeRoomCode.isNotBlank()) {
        settings.homeRoomCode
    } else {
        settings.roomCode
    }
    private val initialRoomName = if (initialRoom == settings.homeRoomCode && settings.homeRoomCode.isNotBlank()) {
        settings.homeRoomName
    } else {
        settings.roomName
    }
    private val _state = MutableStateFlow(
        RoomUiState(
            serverUrl = settings.serverUrl,
            roomCode = initialRoom,
            roomName = initialRoomName,
            displayName = settings.displayName,
            keepOnline = settings.keepOnline,
            keepAliveOnSwipe = settings.keepAliveOnSwipe,
            overlayEnabled = settings.overlayEnabled,
            notifyRoomEvents = settings.notifyRoomEvents,
            notifyFocusDone = settings.notifyFocusDone,
            shareApp = settings.shareApp,
            shareMusic = settings.shareMusic,
            mediaWhitelistEnabled = settings.mediaWhitelistEnabled,
            mediaWhitelistPackages = settings.mediaWhitelistPackages,
            autoStart = settings.autoStart,
            autoConnect = settings.autoConnect,
            homeRoomCode = settings.homeRoomCode,
            homeRoomName = settings.homeRoomName,
            currentTodo = todoStore.current()?.title.orEmpty(),
            overlayOpacity = settings.overlayOpacity,
            overlaySize = settings.overlaySize,
            overlayMargin = settings.overlayMargin,
            selfAvatar = AvatarStore.load(appContext),
            studyAppReminderEnabled = settings.studyAppReminderEnabled,
            recentServers = settings.getRecentServers(),
            recentRooms = settings.getRecentRooms(),
            canRenameRoom = settings.getRoomOwnerToken(settings.serverUrl, initialRoom).isNotBlank(),
        ),
    )
    val state: StateFlow<RoomUiState> = _state.asStateFlow()

    private var socket: PresenceSocket? = null
    private var cachedAvatar: AvatarData? = AvatarStore.load(appContext)
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var networkProbeJob: Job? = null
    private var socketGeneration = 0
    private var connecting = false
    private var intentionalClose = false
    private var opened = false
    private var reconnectAttempts = 0
    @Volatile
    private var lastPongAt = 0L
    @Volatile
    private var lastUsageSyncAt = 0L
    @Volatile
    private var lastRsipEvalAt = 0L
    @Volatile
    private var lastDisciplineSyncAt = 0L
    @Volatile
    private var screenOff = false
    @Volatile
    private var lockedSinceElapsedMs = 0L
    @Volatile
    private var pausedByLockTimeout = false
    private var studyCandidatePkg = ""
    private var studyCandidateSince = 0L
    private var lastStudyReminderAt = 0L
    private var mutedReminderDay = ""
    private val mutedReminderPkgsToday = mutableSetOf<String>()
    private var disciplineSyncJob: Job? = null
    private var disciplineLoopJob: Job? = null
    private var v2BlobSyncJob: Job? = null
    private val pendingV2BlobNamespaces = linkedSetOf<String>()
    @Volatile
    private var todosBlobRevision: Long = 0L
    @Volatile
    private var focusHistoryBlobRevision: Long = 0L
    @Volatile
    private var lastFocusBlobPushAtMs: Long = 0L
    private val _todayFocusSeconds = MutableStateFlow(0L)
    val todayFocusSeconds: StateFlow<Long> = _todayFocusSeconds.asStateFlow()
    private val _immersiveOverlayHidden = MutableStateFlow(false)
    val immersiveOverlayHidden: StateFlow<Boolean> = _immersiveOverlayHidden.asStateFlow()

    fun setImmersiveOverlayHidden(hidden: Boolean) {
        _immersiveOverlayHidden.value = hidden
    }
    private val focusCacheLock = Any()
    private var cachedStudyIntervals: List<Pair<Long, Long>> = emptyList()
    private var cachedStudyIntervalsAtMs: Long = 0L
    @Volatile
    private var lastHistorySnapshotAtMs: Long = 0L
    @Volatile
    private var lastSavedFocusSeconds: Long = 0L

    init {
        disciplineStore.onLocalMutation = {
            scheduleDisciplineAutoSync()
        }
        todoStore.onLocalMutation = {
            scheduleV2BlobPush("todos")
        }
        scope.launch {
            focusTimer.state.collectLatest {
                refreshDisciplineLoop()
                computeUnifiedFocusSecondsToday(forceRefreshStudy = false)
            }
        }
        scope.launch {
            disciplineStore.ctdp.collectLatest {
                refreshDisciplineLoop()
                computeUnifiedFocusSecondsToday(forceRefreshStudy = false)
            }
        }
        refreshDisciplineLoop()
        refreshTodayFocusSeconds(forceRefreshStudy = true)
    }

    fun refreshTodayFocusSeconds(forceRefreshStudy: Boolean = false) {
        scope.launch {
            runCatching { computeUnifiedFocusSecondsToday(forceRefreshStudy) }
        }
    }

    fun computeUnifiedFocusSecondsToday(forceRefreshStudy: Boolean = false): Long {
        val nowElapsed = SystemClock.elapsedRealtime()
        val studyIntervals = synchronized(focusCacheLock) {
            if (forceRefreshStudy || cachedStudyIntervalsAtMs == 0L || nowElapsed - cachedStudyIntervalsAtMs >= 10_000L) {
                cachedStudyIntervals = runCatching { usageTimelineReader.readTodayStudyIntervals() }
                    .getOrDefault(emptyList())
                cachedStudyIntervalsAtMs = nowElapsed
            }
            cachedStudyIntervals
        }
        val nowMs = System.currentTimeMillis()
        val combined = buildList {
            addAll(studyIntervals)
            addAll(focusTimer.todayFocusIntervals(nowMs))
            addAll(disciplineStore.todayFocusIntervals(nowMs))
        }
        val seconds = maxOf(
            UsageTimelineReader.mergeIntervalSeconds(combined),
            focusTimer.state.value.completedTodaySeconds,
        )
        _todayFocusSeconds.value = seconds
        if (seconds > 0L && (seconds - lastSavedFocusSeconds >= 30L || lastSavedFocusSeconds == 0L)) {
            lastSavedFocusSeconds = seconds
            localUsageHistory.recordTodayFocus(usageTimelineReader.todayKey(), seconds)
            val nowEl = SystemClock.elapsedRealtime()
            if (lastFocusBlobPushAtMs == 0L || nowEl - lastFocusBlobPushAtMs >= 3 * 60_000L) {
                lastFocusBlobPushAtMs = nowEl
                scheduleV2BlobPush("focus_history")
            }
        }
        return seconds
    }

    fun onSyncKeyUpdated(resetRevisions: Boolean = true) {
        if (resetRevisions) {
            todosBlobRevision = 0L
            focusHistoryBlobRevision = 0L
        }
        val key = settings.syncKey.trim()
        if (key.isBlank()) return
        if (_state.value.hasSyncPush) {
            socket?.sendSyncSubscribe(key)
        }
        syncV2BlobsSilently()
        scope.launch { syncDisciplineSilently() }
    }

    private fun scheduleV2BlobPush(ns: String) {
        val key = settings.syncKey.trim()
        val server = settings.effectiveSyncServerUrl(_state.value.serverUrl)
        if (key.isBlank() || server.isBlank()) return
        if (ns == "todos" && !settings.syncTodosEnabled) return
        synchronized(pendingV2BlobNamespaces) {
            pendingV2BlobNamespaces.add(ns)
        }
        v2BlobSyncJob?.cancel()
        v2BlobSyncJob = scope.launch {
            delay(1_200L)
            val batch = synchronized(pendingV2BlobNamespaces) {
                val copy = pendingV2BlobNamespaces.toList()
                pendingV2BlobNamespaces.clear()
                copy
            }
            batch.forEach { target -> pushV2Blob(target) }
        }
    }

    private suspend fun pushV2Blob(ns: String) {
        val key = settings.syncKey.trim()
        val server = settings.effectiveSyncServerUrl(_state.value.serverUrl)
        if (key.isBlank() || server.isBlank()) return
        runCatching {
            when (ns) {
                "todos" -> {
                    if (!settings.syncTodosEnabled) return@runCatching
                    val res = syncApi.putBlob(
                        serverUrl = server,
                        syncKey = key,
                        namespace = "todos",
                        baseRevision = todosBlobRevision,
                        deviceId = settings.clientId,
                        payload = todoStore.toSyncPayload(),
                        force = false,
                    )
                    if (res.conflict) {
                        val remotePayload = res.serverPayload
                            ?: syncApi.getBlob(server, key, "todos")?.payload
                        if (remotePayload != null) {
                            todoStore.mergeRemoteSyncPayload(remotePayload)
                        }
                        val forced = syncApi.putBlob(
                            serverUrl = server,
                            syncKey = key,
                            namespace = "todos",
                            baseRevision = res.revision,
                            deviceId = settings.clientId,
                            payload = todoStore.toSyncPayload(),
                            force = true,
                        )
                        if (forced.revision > 0L) todosBlobRevision = forced.revision
                    } else if (res.revision > 0L) {
                        todosBlobRevision = res.revision
                    }
                }
                "focus_history" -> {
                    val res = syncApi.putBlob(
                        serverUrl = server,
                        syncKey = key,
                        namespace = "focus_history",
                        baseRevision = focusHistoryBlobRevision,
                        deviceId = settings.clientId,
                        payload = localUsageHistory.toFocusHistoryPayload(),
                        force = false,
                    )
                    if (res.conflict) {
                        val remotePayload = res.serverPayload
                            ?: syncApi.getBlob(server, key, "focus_history")?.payload
                        if (remotePayload != null) {
                            localUsageHistory.mergeRemoteFocusHistory(remotePayload)
                        }
                        val forced = syncApi.putBlob(
                            serverUrl = server,
                            syncKey = key,
                            namespace = "focus_history",
                            baseRevision = res.revision,
                            deviceId = settings.clientId,
                            payload = localUsageHistory.toFocusHistoryPayload(),
                            force = true,
                        )
                        if (forced.revision > 0L) focusHistoryBlobRevision = forced.revision
                    } else if (res.revision > 0L) {
                        focusHistoryBlobRevision = res.revision
                    }
                }
            }
        }
    }

    private suspend fun pullV2Blob(ns: String): Boolean {
        val key = settings.syncKey.trim()
        val server = settings.effectiveSyncServerUrl(_state.value.serverUrl)
        if (key.isBlank() || server.isBlank()) return false
        return runCatching {
            val env = syncApi.getBlob(server, key, ns) ?: return@runCatching false
            val payload = env.payload ?: return@runCatching false
            when (ns) {
                "todos" -> {
                    if (!settings.syncTodosEnabled) return@runCatching false
                    val arr = payload.optJSONArray("items") ?: return@runCatching false
                    if (todosBlobRevision == 0L && arr.length() == 0 && todoStore.items.value.isNotEmpty()) {
                        return@runCatching false
                    }
                    var needsPush = false
                    if (env.revision > todosBlobRevision) {
                        todosBlobRevision = env.revision
                        needsPush = todoStore.mergeRemoteSyncPayload(payload)
                    }
                    if (needsPush) {
                        pushV2Blob("todos")
                    }
                    true
                }
                "focus_history" -> {
                    val days = payload.optJSONObject("days") ?: return@runCatching false
                    if (focusHistoryBlobRevision == 0L && days.length() == 0 && localUsageHistory.loadMap().isNotEmpty()) {
                        return@runCatching false
                    }
                    var needsPush = false
                    if (env.revision > focusHistoryBlobRevision) {
                        focusHistoryBlobRevision = env.revision
                        needsPush = localUsageHistory.mergeRemoteFocusHistory(payload)
                    }
                    if (needsPush) {
                        pushV2Blob("focus_history")
                    }
                    true
                }
                else -> false
            }
        }.getOrDefault(false)
    }

    fun syncV2BlobsSilently() {
        scope.launch {
            if (settings.syncTodosEnabled) {
                val pulledTodos = pullV2Blob("todos")
                if (!pulledTodos && todoStore.items.value.isNotEmpty()) {
                    pushV2Blob("todos")
                }
            }
            val pulledHistory = pullV2Blob("focus_history")
            if (!pulledHistory && localUsageHistory.loadMap().isNotEmpty()) {
                pushV2Blob("focus_history")
            }
        }
    }

    private fun snapshotLocalUsageHistoryIfDue(force: Boolean = false) {
        if (!usageTimelineReader.hasPermission()) return
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force && lastHistorySnapshotAtMs > 0L && nowElapsed - lastHistorySnapshotAtMs < 15 * 60_000L) {
            return
        }
        lastHistorySnapshotAtMs = nowElapsed
        scope.launch {
            runCatching {
                val (_, days) = usageTimelineReader.readRecentRange(14)
                localUsageHistory.recordDays(days)
            }
        }
    }

    private fun shouldRunDisciplineLoop(): Boolean {
        val status = _state.value.status
        return status == ConnectionStatus.Connected ||
            status == ConnectionStatus.Connecting ||
            focusTimer.state.value.running ||
            disciplineStore.ctdp.value.activeSession != null
    }

    private fun refreshDisciplineLoop() {
        if (shouldRunDisciplineLoop()) {
            if (disciplineLoopJob?.isActive == true) return
            disciplineLoopJob = scope.launch {
                while (isActive) {
                    evaluateDisciplineTick()
                    delay(3_000L)
                }
            }
        } else {
            disciplineLoopJob?.cancel()
            disciplineLoopJob = null
        }
    }

    private fun scheduleDisciplineAutoSync() {
        disciplineSyncJob?.cancel()
        disciplineSyncJob = scope.launch {
            delay(2_000L)
            syncDisciplineSilently()
        }
    }

    fun triggerDisciplineSync() {
        scope.launch { syncDisciplineSilently() }
    }

    private suspend fun syncDisciplineSilently() {
        val key = settings.syncKey.trim()
        val server = settings.effectiveSyncServerUrl(_state.value.serverUrl)
        val syncCtdp = settings.syncCtdpEnabled
        val syncRsip = settings.syncRsipEnabled
        if (key.isBlank() || server.isBlank() || (!syncCtdp && !syncRsip)) return
        runCatching {
            disciplineStore.syncWithServer(
                syncApi,
                server,
                key,
                settings.clientId,
                syncCtdp = syncCtdp,
                syncRsip = syncRsip,
            )
            lastDisciplineSyncAt = SystemClock.elapsedRealtime()
            sendPresence()
        }
    }

    fun evaluateDisciplineNow() {
        scope.launch {
            runCatching {
                val alerts = disciplineStore.evaluateRsipRules(usageTimelineReader)
                if (!disciplineStore.rsip.value.watertight.active) {
                    alerts.forEach { a ->
                        NotificationCenter.disciplineAlert(appContext, "RSIP 国策提醒：${a.nodeTitle}", a.reason)
                    }
                }
            }
            syncDisciplineSilently()
        }
    }

    private fun evaluateDisciplineTick() {
        runCatching {
            val locked = isScreenLocked()
            val fgApp = if (!locked) foregroundAppReader.current() else null
            val fgRuleCat = fgApp?.let { appRules.ruleFor(it.packageName)?.category }

            if (!locked && disciplineStore.ctdp.value.activeSession?.phase == "focus") {
                val violation = disciplineStore.evaluateCtdpFocusGuard(fgApp, fgRuleCat)
                if (violation != null) {
                    NotificationCenter.disciplineAlert(
                        appContext,
                        "CTDP 专注监考 下必为例",
                        "${violation.chainName}：切入「${violation.appName}」已达 ${violation.exceededSeconds} 秒，请回应用裁决。",
                    )
                }
            } else if (!locked &&
                settings.studyAppReminderEnabled &&
                !focusTimer.state.value.running &&
                disciplineStore.ctdp.value.activeSession == null &&
                disciplineStore.ctdp.value.chains.isNotEmpty() &&
                fgApp != null
            ) {
                val effectiveCat = (fgRuleCat ?: fgApp.category ?: "other").lowercase()
                if (effectiveCat in setOf("coding", "writing", "reading")) {
                    val today = usageTimelineReader.todayKey()
                    if (mutedReminderDay != today) {
                        mutedReminderDay = today
                        mutedReminderPkgsToday.clear()
                    }
                    val nowMs = SystemClock.elapsedRealtime()
                    val cooldownOk = lastStudyReminderAt == 0L || nowMs - lastStudyReminderAt >= 2 * 60 * 60_000L
                    if (fgApp.packageName !in mutedReminderPkgsToday && cooldownOk) {
                        if (studyCandidatePkg != fgApp.packageName) {
                            studyCandidatePkg = fgApp.packageName
                            studyCandidateSince = nowMs
                        } else if (nowMs - studyCandidateSince >= 20_000L) {
                            lastStudyReminderAt = nowMs
                            mutedReminderPkgsToday.add(fgApp.packageName)
                            NotificationCenter.disciplineAlert(
                                appContext,
                                "学习应用已就绪",
                                "检测到正在使用「${fgApp.name}」，打开 9mRoom 即可一键开始专注或 15 分钟预约。",
                            )
                        }
                    }
                } else {
                    studyCandidatePkg = ""
                }
            } else {
                studyCandidatePkg = ""
            }

            val now = SystemClock.elapsedRealtime()
            if (lastRsipEvalAt == 0L || now - lastRsipEvalAt >= 30_000L) {
                lastRsipEvalAt = now
                val alerts = disciplineStore.evaluateRsipRules(usageTimelineReader)
                if (!disciplineStore.rsip.value.watertight.active) {
                    alerts.forEach { a ->
                        NotificationCenter.disciplineAlert(appContext, "RSIP 国策提醒：${a.nodeTitle}", a.reason)
                    }
                }
            }
            if (lastDisciplineSyncAt == 0L || now - lastDisciplineSyncAt >= 60_000L) {
                lastDisciplineSyncAt = now
                scope.launch { syncDisciplineSilently() }
            }
        }
    }

    init {
        scope.launch {
            todoStore.items.collectLatest { items ->
                val current = todoStore.current()?.title.orEmpty()
                _state.update { it.copy(currentTodo = current) }
                if (_state.value.status == ConnectionStatus.Connected) {
                    sendPresence()
                }
            }
        }

        scope.launch {
            appRules.rules.collectLatest {
                synchronized(focusCacheLock) {
                    cachedStudyIntervalsAtMs = 0L
                }
                refreshTodayFocusSeconds(forceRefreshStudy = true)
                if (_state.value.status == ConnectionStatus.Connected) {
                    sendPresence()
                }
            }
        }

        scope.launch {
            appCategories.categories.collectLatest {
                if (_state.value.status == ConnectionStatus.Connected) {
                    sendPresence()
                }
            }
        }

        scope.launch {
            statusLayout.rules.collectLatest {
                if (_state.value.status == ConnectionStatus.Connected) {
                    sendPresence()
                }
            }
        }

        if (settings.autoConnect &&
            initialRoom.isNotBlank() &&
            settings.serverUrl.isNotBlank() &&
            settings.displayName.isNotBlank()
        ) {
            beginConnect()
        }
    }

    fun connect(server: String, room: String, name: String) {
        val rawServer = server.trim().trimEnd('/')
        val roomCode = room.trim().lowercase()
        val displayName = name.trim()
        if (rawServer.isBlank() || roomCode.isBlank() || displayName.isBlank()) {
            _state.update { it.copy(error = "服务器、房间码和昵称都不能为空") }
            return
        }
        if (ServerAddress.candidates(rawServer).isEmpty()) {
            _state.update { it.copy(error = "服务器地址不合法，请填写域名或 IP") }
            return
        }

        settings.saveConnection(rawServer, roomCode, displayName)
        _state.update {
            it.copy(
                serverUrl = rawServer,
                roomCode = roomCode,
                displayName = displayName,
                status = ConnectionStatus.Connecting,
                error = null,
            )
        }
        beginConnect()
    }

    fun retry() {
        if (!connecting) beginConnect()
    }

    private fun beginConnect() {
        if (connecting) return
        val snapshot = _state.value
        if (snapshot.serverUrl.isBlank() || snapshot.roomCode.isBlank() || snapshot.displayName.isBlank()) {
            _state.update { it.copy(status = ConnectionStatus.Idle, error = "请先填写连接信息") }
            return
        }

        connecting = true
        intentionalClose = false
        pausedByLockTimeout = false
        reconnectJob?.cancel()
        _state.update { it.copy(status = ConnectionStatus.Connecting, error = null) }

        scope.launch {
            try {
                val base = api.resolveServerBase(snapshot.serverUrl)
                if (base != snapshot.serverUrl) {
                    settings.saveConnection(base, snapshot.roomCode, snapshot.displayName)
                }
                val caps = api.probeCapabilities(base)
                val info = api.roomInfo(base, snapshot.roomCode)
                if (!info.exists) {
                    throw IllegalStateException("房间 ${snapshot.roomCode} 不存在")
                }
                settings.saveRoomName(info.name)
                val updatedServers = settings.recordRecentServer(base)
                val resolvedName = info.name.ifBlank { info.code }
                val updatedRooms = settings.recordRecentRoom(info.code, resolvedName, base)
                val canRename = settings.getRoomOwnerToken(base, info.code).isNotBlank()
                _state.update {
                    it.copy(
                        serverUrl = base,
                        roomName = resolvedName,
                        roomKind = info.kind,
                        serverCapabilities = caps,
                        recentServers = updatedServers,
                        recentRooms = updatedRooms,
                        canRenameRoom = canRename,
                    )
                }
                openSocket(base, info)
                refreshDisciplineLoop()
            } catch (error: Exception) {
                connecting = false
                val showMain = _state.value.showMain
                _state.update {
                    it.copy(
                        status = if (showMain) {
                            ConnectionStatus.Reconnecting
                        } else {
                            ConnectionStatus.Error
                        },
                        error = error.message ?: "连接失败",
                    )
                }
                if (settings.autoConnect || _state.value.keepOnline) {
                    scheduleReconnect()
                }
            }
        }
    }

    private fun openSocket(base: String, info: RoomInfo) {
        val generation = ++socketGeneration
        socket?.close()
        opened = false
        val snapshot = _state.value
        socket = PresenceSocket(api.webSocketClient, object : PresenceSocket.Listener {
            override fun onOpen() {
                if (generation != socketGeneration) return
                connecting = false
                opened = true
                intentionalClose = false
                reconnectAttempts = 0
                reconnectJob?.cancel()
                reconnectJob = null
                networkProbeJob?.cancel()
                lastPongAt = SystemClock.elapsedRealtime()
                _state.update {
                    it.copy(
                        status = ConnectionStatus.Connected,
                        showMain = true,
                        error = null,
                        roomName = info.name.ifBlank { info.code },
                        roomKind = info.kind,
                    )
                }
                startHeartbeat()
                sendPresence()
                cachedAvatar?.let { avatar -> socket?.sendAvatar(avatar) }
                if (_state.value.hasSyncPush && settings.syncKey.isNotBlank()) {
                    socket?.sendSyncSubscribe(settings.syncKey)
                }
                if (settings.syncKey.isNotBlank()) {
                    syncV2BlobsSilently()
                }
                startPresenceServiceIfNeeded()
            }

            override fun onMessage(message: JSONObject) {
                if (generation != socketGeneration) return
                handleMessage(message)
            }

            override fun onFailure(message: String) {
                if (generation != socketGeneration) return
                handleDisconnected(message)
            }

            override fun onClosed() {
                if (generation != socketGeneration) return
                handleDisconnected("连接已断开")
            }
        })
        socket?.connect(
            api.webSocketUrl(
                base = base,
                room = snapshot.roomCode,
                name = snapshot.displayName,
                clientId = settings.clientId,
            ),
        )
    }

    private fun handleDisconnected(message: String) {
        if (intentionalClose) return
        connecting = false
        heartbeatJob?.cancel()
        heartbeatJob = null
        val current = _state.value
        if (current.showMain || current.keepOnline || settings.autoConnect) {
            _state.update {
                it.copy(status = ConnectionStatus.Reconnecting, error = message)
            }
            scheduleReconnect()
        } else {
            _state.update {
                it.copy(status = ConnectionStatus.Error, error = message, showMain = false)
            }
        }
    }

    private fun scheduleReconnect() {
        if (intentionalClose) return
        val current = _state.value
        if (current.serverUrl.isBlank() ||
            current.roomCode.isBlank() ||
            current.displayName.isBlank()
        ) {
            return
        }
        reconnectJob?.cancel()
        val delayMs = (3_000L * (1 shl reconnectAttempts.coerceAtMost(4)))
            .coerceAtMost(30_000L)
        reconnectAttempts++
        reconnectJob = scope.launch {
            delay(delayMs)
            if (!intentionalClose) {
                beginConnect()
            }
        }
    }

    fun onNetworkAvailable(immediate: Boolean = false) {
        if (intentionalClose) return
        val current = _state.value
        if (current.serverUrl.isBlank() ||
            current.roomCode.isBlank() ||
            current.displayName.isBlank()
        ) {
            return
        }
        if (current.status == ConnectionStatus.Connected) {
            probeCurrentNetwork(immediate = immediate)
            return
        }
        reconnectAttempts = 0
        reconnectJob?.cancel()
        if (!connecting) beginConnect()
    }

    fun onKeepAliveTick() {
        if (intentionalClose || pausedByLockTimeout) return
        val current = _state.value
        if (current.serverUrl.isBlank() ||
            current.roomCode.isBlank() ||
            current.displayName.isBlank()
        ) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        when (current.status) {
            ConnectionStatus.Connected -> {
                val locked = isScreenLocked()
                val pongLimit = if (locked) 210_000L else 45_000L
                if (lastPongAt > 0L && now - lastPongAt > pongLimit) {
                    handleDisconnected("后台心跳超时")
                } else {
                    socket?.sendPing()
                    sendPresence()
                }
            }

            ConnectionStatus.Reconnecting, ConnectionStatus.Error -> {
                if (!connecting) {
                    reconnectJob?.cancel()
                    reconnectJob = null
                    beginConnect()
                }
            }

            else -> Unit
        }
    }

    fun resumeAfterServiceRestart() {
        if (intentionalClose) return
        val current = _state.value
        if (current.status == ConnectionStatus.Connected || connecting) return
        val targetRoom = current.roomCode.ifBlank { settings.homeRoomCode.ifBlank { settings.roomCode } }
        val targetServer = current.serverUrl.ifBlank { settings.serverUrl }
        val targetName = current.displayName.ifBlank { settings.displayName }
        if (settings.keepOnline &&
            targetServer.isNotBlank() &&
            targetRoom.isNotBlank() &&
            targetName.isNotBlank()
        ) {
            pausedByLockTimeout = false
            _state.update {
                it.copy(
                    serverUrl = targetServer,
                    roomCode = targetRoom,
                    displayName = targetName,
                    showMain = true,
                )
            }
            beginConnect()
        }
    }

    private fun probeCurrentNetwork(immediate: Boolean = false) {
        if (networkProbeJob?.isActive == true && !immediate) return
        networkProbeJob?.cancel()
        networkProbeJob = scope.launch {
            if (!immediate) delay(1_200)
            if (_state.value.status != ConnectionStatus.Connected || intentionalClose) return@launch
            val before = lastPongAt
            socket?.sendPing()
            delay(1_800)
            if (_state.value.status != ConnectionStatus.Connected || intentionalClose) return@launch
            if (lastPongAt == before) {
                _state.update {
                    it.copy(
                        status = ConnectionStatus.Reconnecting,
                        error = "网络已切换，正在重连",
                    )
                }
                heartbeatJob?.cancel()
                heartbeatJob = null
                opened = false
                socketGeneration++
                socket?.close()
                socket = null
                scheduleReconnect()
            }
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                val locked = isScreenLocked()
                val hasActiveTimer = focusTimer.state.value.running ||
                    disciplineStore.ctdp.value.activeSession != null
                // 开启「保持在线」或专注计时期间不主动断连；仅在关闭保持在线时锁屏 10 分钟后挂起
                if (locked &&
                    !settings.keepOnline &&
                    !hasActiveTimer &&
                    !settings.keepAliveOnSwipe &&
                    lockedSinceElapsedMs > 0L &&
                    now - lockedSinceElapsedMs >= 10 * 60_000L
                ) {
                    pausedByLockTimeout = true
                    intentionalClose = true
                    heartbeatJob?.cancel()
                    heartbeatJob = null
                    reconnectJob?.cancel()
                    reconnectJob = null
                    opened = false
                    socketGeneration++
                    socket?.close()
                    socket = null
                    _state.update { it.copy(status = ConnectionStatus.Reconnecting, error = null) }
                    return@launch
                }
                val pongLimit = if (locked) 210_000L else 45_000L
                if (lastPongAt > 0 && now - lastPongAt > pongLimit) {
                    handleDisconnected("连接超时")
                    return@launch
                }
                socket?.sendPing()
                sendPresence()
                maybeSyncDailyUsage(now)
                delay(10_000)
            }
        }
    }

    private fun maybeSyncDailyUsage(nowElapsedMs: Long) {
        snapshotLocalUsageHistoryIfDue()
        val key = settings.syncKey.trim()
        val server = settings.effectiveSyncServerUrl(_state.value.serverUrl)
        if (key.isBlank() || server.isBlank() || !settings.syncUsageEnabled) return
        if (!usageTimelineReader.hasPermission()) return
        if (lastUsageSyncAt > 0L && nowElapsedMs - lastUsageSyncAt < 10 * 60_000L) return
        lastUsageSyncAt = nowElapsedMs
        scope.launch {
            runCatching {
                val summary = usageTimelineReader.readDay(0)
                syncApi.putUsageDaily(
                    serverUrl = server,
                    syncKey = key,
                    date = usageTimelineReader.todayKey(),
                    deviceId = settings.clientId,
                    summary = summary,
                )
            }
        }
    }

    private fun sendPresence() {
        val locked = isScreenLocked()
        socket?.sendPresence(
            mode = _state.value.selfMode,
            blocks = buildStatusBlocks(),
            focusSecondsToday = computeUnifiedFocusSecondsToday(),
            locked = locked,
        )
    }

    fun onScreenOff() {
        screenOff = true
        if (lockedSinceElapsedMs == 0L) {
            lockedSinceElapsedMs = SystemClock.elapsedRealtime()
        }
        sendPresence()
    }

    fun onScreenOn() {
        val unlocked = !isScreenLocked()
        if (unlocked && pausedByLockTimeout) {
            resumeFromLockPause()
        } else {
            onNetworkAvailable(immediate = true)
            if (_state.value.status == ConnectionStatus.Connected) {
                sendPresence()
            }
        }
    }

    fun onUserPresent() {
        screenOff = false
        lockedSinceElapsedMs = 0L
        if (pausedByLockTimeout) {
            resumeFromLockPause()
        } else {
            onNetworkAvailable(immediate = true)
            if (_state.value.status == ConnectionStatus.Connected) {
                sendPresence()
            }
        }
    }

    fun onAppForegrounded() {
        val unlocked = !isScreenLocked()
        if (unlocked) {
            screenOff = false
            lockedSinceElapsedMs = 0L
            if (pausedByLockTimeout) {
                resumeFromLockPause()
                return
            }
        }
        refreshTodayFocusSeconds(forceRefreshStudy = true)
        snapshotLocalUsageHistoryIfDue()
        syncV2BlobsSilently()
        sendPresence()
    }

    private fun resumeFromLockPause() {
        pausedByLockTimeout = false
        intentionalClose = false
        val st = _state.value
        if (st.serverUrl.isNotBlank() && st.roomCode.isNotBlank() && st.displayName.isNotBlank()) {
            connect(st.serverUrl, st.roomCode, st.displayName)
        }
    }

    private fun isScreenLocked(): Boolean {
        val keyguard = appContext.getSystemService(KeyguardManager::class.java)
        val power = appContext.getSystemService(PowerManager::class.java)
        val interactive = power?.isInteractive
        val keyguardLocked = keyguard?.isKeyguardLocked
        // 以系统实时状态为准：只要亮屏且未锁屏，立刻消除过期的 screenOff 状态，杜绝使用中误显示“锁定中”
        if (interactive == true && keyguardLocked == false) {
            screenOff = false
            lockedSinceElapsedMs = 0L
            return false
        }
        val locked = (interactive == false) || (keyguardLocked == true) || screenOff
        if (locked && lockedSinceElapsedMs == 0L) {
            lockedSinceElapsedMs = SystemClock.elapsedRealtime()
        }
        return locked
    }

    private fun buildStatusBlocks(): JSONArray {
        val blocks = JSONArray()
        val current = _state.value
        val app = if (current.shareApp) foregroundAppReader.current() else null
        val appRule = app?.let { appRules.ruleFor(it.packageName) }
        val media = if (current.shareMusic) mediaReader.current() else null
        val todo = todoStore.current()?.title.orEmpty()
        val focus = focusTimer.state.value
        val focusActive = focus.running ||
            (if (focus.countUp) focus.elapsedSeconds > 0 else focus.remainingSeconds < focus.durationSeconds)

        statusLayout.rules.value.filter { it.enabled }.forEach { rule ->
            when (rule.type) {
                "app" -> {
                    if (isScreenLocked()) {
                        blocks.put(
                            JSONObject()
                                .put("id", rule.id)
                                .put("type", "app")
                                .put("template", "🔒 锁定中")
                                .put(
                                    "data",
                                    JSONObject()
                                        .put("appId", "locked")
                                        .put("category", "other")
                                        .put("name", "锁定中"),
                                ),
                        )
                    } else if (current.shareApp && app != null && appRule?.hidden != true) {
                        val categoryId = appRule?.category ?: app.category ?: "other"
                        val categoryTemplate = appCategories.find(categoryId)?.template
                            ?.takeIf { it.isNotBlank() }
                        val appTemplate = appRule?.template?.takeUnless { it == "null" }
                            ?.takeIf { it.isNotBlank() }
                            ?: categoryTemplate
                            ?: rule.template.takeUnless { it.isBlank() || it == "null" }
                            ?: defaultStatusTemplate("app")
                        blocks.put(
                            JSONObject()
                                .put("id", rule.id)
                                .put("type", "app")
                                .put("template", appTemplate.ifBlank { defaultStatusTemplate("app") })
                                .put(
                                    "data",
                                    JSONObject()
                                        .put("appId", app.id)
                                        .put("category", categoryId)
                                        .put(
                                            "name",
                                            appRule?.displayName?.takeUnless { it == "null" }
                                                ?: app.name,
                                        ),
                                ),
                        )
                    }
                }

                "media" -> {
                    if (media != null) {
                        val progress = if (media.durationMs > 0) {
                            "${formatDuration(media.positionMs)}/${formatDuration(media.durationMs)}"
                        } else {
                            ""
                        }
                        blocks.put(
                            JSONObject()
                                .put("id", rule.id)
                                .put("type", "media")
                                .put("template", rule.template.ifBlank { defaultStatusTemplate("media") })
                                .put(
                                    "data",
                                    JSONObject()
                                        .put("title", media.title)
                                        .put("artist", media.artist)
                                        .put("isPlaying", media.isPlaying)
                                        .put("positionMs", media.positionMs)
                                        .put("durationMs", media.durationMs)
                                        .put("sampledAt", System.currentTimeMillis())
                                        .put("progress", progress),
                                ),
                        )
                    }
                }

                "todo" -> {
                    if (todo.isNotBlank()) {
                        blocks.put(
                            JSONObject()
                                .put("id", rule.id)
                                .put("type", "todo")
                                .put("template", rule.template.ifBlank { defaultStatusTemplate("todo") })
                                .put("data", JSONObject().put("text", todo)),
                        )
                    }
                }

                "timer" -> {
                    if (focusActive) {
                        val elapsedSeconds = if (focus.countUp) {
                            focus.elapsedSeconds.coerceAtLeast(0)
                        } else {
                            (focus.durationSeconds - focus.remainingSeconds).coerceAtLeast(0)
                        }
                        val startedAt = System.currentTimeMillis() - elapsedSeconds * 1000L
                        blocks.put(
                            JSONObject()
                                .put("id", rule.id)
                                .put("type", "timer")
                                .put("template", rule.template.ifBlank { defaultStatusTemplate("timer") })
                                .put(
                                    "data",
                                    JSONObject()
                                        .put("mode", if (focus.countUp) "countup" else if (focus.isBreak) "break" else "focus")
                                        .put("startedAt", startedAt)
                                        .put("durationMinutes", if (focus.countUp) 0 else focus.durationSeconds / 60),
                                ),
                        )
                    }
                }

                "ctdp" -> {
                    disciplineStore.buildCtdpStatusBlock(rule.template)?.let { blocks.put(it) }
                }

                "rsip" -> {
                    disciplineStore.buildRsipStatusBlock(rule.template)?.let { blocks.put(it) }
                }

                "text" -> {
                    if (rule.template.isNotBlank()) {
                        blocks.put(
                            JSONObject()
                                .put("id", rule.id)
                                .put("type", "text")
                                .put("template", rule.template)
                                .put("data", JSONObject().put("text", rule.template)),
                        )
                    }
                }
            }
        }

        val allRules = statusLayout.rules.value
        if (blocks.length() < 8 && allRules.none { it.type == "ctdp" }) {
            disciplineStore.buildCtdpStatusBlock()?.let { blocks.put(it) }
        }
        if (blocks.length() < 8 && allRules.none { it.type == "rsip" }) {
            disciplineStore.buildRsipStatusBlock()?.let { blocks.put(it) }
        }

        return blocks
    }

    private fun formatDuration(milliseconds: Long): String {
        val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    fun setShareApp(enabled: Boolean) {
        settings.shareApp = enabled
        _state.update { it.copy(shareApp = enabled) }
        sendPresence()
    }

    fun setShareMusic(enabled: Boolean) {
        settings.shareMusic = enabled
        _state.update { it.copy(shareMusic = enabled) }
        sendPresence()
    }

    fun setMediaWhitelistEnabled(enabled: Boolean) {
        settings.mediaWhitelistEnabled = enabled
        _state.update { it.copy(mediaWhitelistEnabled = enabled) }
        sendPresence()
    }

    fun setMediaWhitelistPackages(packages: Set<String>) {
        val normalized = packages
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        settings.mediaWhitelistPackages = normalized
        _state.update { it.copy(mediaWhitelistPackages = normalized) }
        sendPresence()
    }

    fun setAutoStart(enabled: Boolean) {
        settings.autoStart = enabled
        _state.update { it.copy(autoStart = enabled) }
    }

    fun setAutoConnect(enabled: Boolean) {
        settings.autoConnect = enabled
        _state.update { it.copy(autoConnect = enabled) }
        if (enabled &&
            !_state.value.showMain &&
            _state.value.serverUrl.isNotBlank() &&
            _state.value.roomCode.isNotBlank() &&
            _state.value.displayName.isNotBlank()
        ) {
            beginConnect()
        }
    }

    fun setHomeToCurrentRoom() {
        val current = _state.value
        if (current.roomCode.isBlank()) return
        settings.homeRoomCode = current.roomCode
        settings.homeRoomName = current.roomName
        _state.update {
            it.copy(
                homeRoomCode = current.roomCode,
                homeRoomName = current.roomName,
            )
        }
    }

    fun clearHomeRoom() {
        settings.homeRoomCode = ""
        settings.homeRoomName = ""
        _state.update { it.copy(homeRoomCode = "", homeRoomName = "") }
    }

    fun refreshPresence() {
        sendPresence()
    }

    fun setMode(mode: String) {
        if (_state.value.selfMode == mode) return
        _state.update { it.copy(selfMode = mode) }
        sendPresence()
    }

    fun sendChat(text: String) {
        val message = text.trim()
        if (message.isBlank() || message.length > 500) return
        socket?.sendChat(message)
    }

    fun sendPoke(targetId: String) {
        val id = targetId.trim()
        if (id.isBlank() || id == _state.value.selfId) return
        socket?.sendPoke(id)
    }

    fun setKeepOnline(enabled: Boolean) {
        settings.keepOnline = enabled
        _state.update { it.copy(keepOnline = enabled) }
        refreshServiceState()
    }

    fun setKeepAliveOnSwipe(enabled: Boolean) {
        settings.keepAliveOnSwipe = enabled
        _state.update { it.copy(keepAliveOnSwipe = enabled) }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        settings.overlayEnabled = enabled
        _state.update { it.copy(overlayEnabled = enabled) }
        refreshServiceState()
    }

    fun setOverlayOpacity(value: Float) {
        val opacity = value.coerceIn(0.3f, 1f)
        settings.overlayOpacity = opacity
        _state.update { it.copy(overlayOpacity = opacity) }
    }

    fun setOverlaySize(value: Int) {
        val size = value.coerceIn(80, 180)
        settings.overlaySize = size
        _state.update { it.copy(overlaySize = size) }
    }

    fun setOverlayMargin(value: Int) {
        val margin = value.coerceIn(4, 24)
        settings.overlayMargin = margin
        _state.update { it.copy(overlayMargin = margin) }
    }

    fun setNotifyRoomEvents(enabled: Boolean) {
        settings.notifyRoomEvents = enabled
        _state.update { it.copy(notifyRoomEvents = enabled) }
    }

    fun setNotifyFocusDone(enabled: Boolean) {
        settings.notifyFocusDone = enabled
        _state.update { it.copy(notifyFocusDone = enabled) }
    }

    fun setStudyAppReminderEnabled(enabled: Boolean) {
        settings.studyAppReminderEnabled = enabled
        _state.update { it.copy(studyAppReminderEnabled = enabled) }
    }

    suspend fun createAndJoinFriendRoom(roomName: String): Result<RoomInfo> = runCatching {
        val base = api.resolveServerBase(_state.value.serverUrl)
        val created = api.createFriendRoom(base, roomName)
        if (created.ownerToken.isNotBlank()) {
            settings.saveRoomOwnerToken(base, created.code, created.ownerToken)
        }
        connect(base, created.code, _state.value.displayName.ifBlank { "学习者" })
        created
    }

    suspend fun createFriendRoomFromConnect(
        serverInput: String,
        roomName: String,
        displayName: String,
    ): Result<RoomInfo> = runCatching {
        val base = api.resolveServerBase(serverInput)
        val caps = api.probeCapabilities(base)
        if ("friend_rooms" !in caps) {
            error("当前服务器未开启自建好友自习室功能")
        }
        val created = api.createFriendRoom(base, roomName)
        if (created.ownerToken.isNotBlank()) {
            settings.saveRoomOwnerToken(base, created.code, created.ownerToken)
        }
        val nick = displayName.trim().ifBlank { settings.displayName.ifBlank { "学习者" } }
        connect(base, created.code, nick)
        created
    }

    suspend fun renameCurrentRoom(newName: String): Result<String> = runCatching {
        val st = _state.value
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.length > 40) {
            error("房间名需要 1–40 个字符")
        }
        val token = settings.getRoomOwnerToken(st.serverUrl, st.roomCode)
        if (token.isBlank()) {
            error("仅房间创建者可以修改房间名")
        }
        val base = api.resolveServerBase(st.serverUrl)
        val updated = api.renameFriendRoom(base, st.roomCode, token, trimmed).ifBlank { trimmed }
        settings.saveRoomName(updated)
        val updatedRooms = settings.recordRecentRoom(st.roomCode, updated, base)
        if (settings.homeRoomCode.equals(st.roomCode, ignoreCase = true)) {
            settings.homeRoomName = updated
        }
        _state.update {
            it.copy(
                roomName = updated,
                homeRoomName = if (it.homeRoomCode.equals(st.roomCode, ignoreCase = true)) updated else it.homeRoomName,
                recentRooms = updatedRooms,
            )
        }
        updated
    }

    fun buildInviteText(): String {
        val st = _state.value
        val server = ServerAddress.normalize(st.serverUrl)
        val room = st.roomCode.trim()
        if (server.isBlank() || room.isBlank()) return ""
        val roomTitle = st.roomName.ifBlank { room }
        val link = "$server/join?r=${Uri.encode(room)}"
        return "来 9mRoom+ 一起自习（$roomTitle）！\n服务器：$server\n房间码：$room\n快速加入：$link"
    }

    fun parseInviteOrJoinText(raw: String): Pair<String?, String?> {
        val text = raw.replace(Regex("[\\r\\n]+"), " ").trim()
        if (text.isBlank()) return null to null

        val urlChars = "[A-Za-z0-9._~:/?#\\[\\]@!\$&'()*+,;=%-]+"
        val httpLink = Regex("https?://[A-Za-z0-9._:-]+(?:/[A-Za-z0-9._~/-]*)?/(join|pair)\\?$urlChars", RegexOption.IGNORE_CASE).find(text)
        if (httpLink != null) {
            val uri = Uri.parse(httpLink.value)
            val origin = if (uri.scheme != null && uri.encodedAuthority != null) "${uri.scheme}://${uri.encodedAuthority}" else null
            val s = uri.getQueryParameter("s")?.trim()?.takeIf { it.isNotBlank() } ?: origin
            val r = uri.getQueryParameter("r")?.trim()?.takeIf { it.isNotBlank() }
            if (s != null || r != null) return s to r
        }

        val linkMatch = Regex("9mroom://(join|pair)\\?$urlChars", RegexOption.IGNORE_CASE).find(text)
        if (linkMatch != null) {
            val uri = Uri.parse(linkMatch.value)
            val s = uri.getQueryParameter("s")?.trim()?.takeIf { it.isNotBlank() }
            val r = uri.getQueryParameter("r")?.trim()?.takeIf { it.isNotBlank() }
            if (s != null || r != null) return s to r
        }

        val serverMatch = Regex("服务器[：:]\\s*($urlChars)").find(text)
        val roomMatch = Regex("房间码[：:]\\s*([A-Za-z0-9_-]{2,32})").find(text)
        val srv = serverMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        val rm = roomMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        return srv to rm
    }

    fun generatePairingCode(): String {
        val baseUrl = ServerAddress.normalize(settings.effectiveSyncServerUrl(_state.value.serverUrl))
        val key = Uri.encode(settings.syncKey.trim())
        val room = Uri.encode(_state.value.roomCode.trim())
        val exp = System.currentTimeMillis() / 1000L + 60L
        return if (baseUrl.isNotBlank()) {
            "$baseUrl/pair?k=$key&r=$room&exp=$exp"
        } else {
            "9mroom://pair?s=${Uri.encode(baseUrl)}&k=$key&r=$room&exp=$exp"
        }
    }

    fun handleDeepLink(uri: Uri): Result<String> {
        val raw = uri.toString()
        return when (uri.host?.lowercase()) {
            "pair" -> importPairingCode(raw)
            "join" -> {
                val server = uri.getQueryParameter("s").orEmpty().trim()
                val room = uri.getQueryParameter("r").orEmpty().trim()
                if (server.isBlank() || room.isBlank()) {
                    Result.failure(IllegalArgumentException("邀请链接缺少服务器或房间码"))
                } else {
                    val nick = _state.value.displayName.ifBlank { settings.displayName.ifBlank { "学习者" } }
                    connect(server, room, nick)
                    Result.success("正在加入房间 $room")
                }
            }
            else -> Result.failure(IllegalArgumentException("不支持的链接"))
        }
    }

    fun importPairingCode(raw: String): Result<String> = runCatching {
        val trimmed = raw.replace(Regex("[\\r\\n]+"), " ").trim()
        val urlChars = "[A-Za-z0-9._~:/?#\\[\\]@!\$&'()*+,;=%-]+"
        val httpPair = Regex("https?://[A-Za-z0-9._:-]+(?:/[A-Za-z0-9._~/-]*)?/pair\\?$urlChars", RegexOption.IGNORE_CASE).find(trimmed)
        val schemePair = Regex("9mroom://pair\\?$urlChars", RegexOption.IGNORE_CASE).find(trimmed)
        val pairUri = when {
            httpPair != null -> Uri.parse(httpPair.value)
            schemePair != null -> Uri.parse(schemePair.value)
            else -> null
        }

        if (pairUri == null) {
            val (invServer, invRoom) = parseInviteOrJoinText(trimmed)
            if (!invServer.isNullOrBlank() && !invRoom.isNullOrBlank()) {
                val nick = _state.value.displayName.ifBlank { settings.displayName.ifBlank { "学习者" } }
                connect(invServer, invRoom, nick)
                return@runCatching "已解析邀请，正在加入房间 $invRoom"
            }
            error("请粘贴配对链接或好友邀请文案")
        }

        val exp = pairUri.getQueryParameter("exp")?.toLongOrNull()
        if (exp != null && System.currentTimeMillis() / 1000L > exp) {
            error("配对码已过期（有效期 60 秒）")
        }
        val fallbackOrigin = if (httpPair != null && pairUri.scheme != null && pairUri.encodedAuthority != null) {
            "${pairUri.scheme}://${pairUri.encodedAuthority}"
        } else {
            ""
        }
        val server = pairUri.getQueryParameter("s").orEmpty().trim().ifBlank { fallbackOrigin }
        val key = pairUri.getQueryParameter("k").orEmpty().trim()
        val room = pairUri.getQueryParameter("r").orEmpty().trim()
        if (server.isNotBlank()) settings.serverUrl = server
        if (key.isNotBlank()) {
            settings.syncKey = key
            onSyncKeyUpdated(resetRevisions = true)
        }
        if (server.isNotBlank() && room.isNotBlank()) {
            connect(server, room, _state.value.displayName.ifBlank { settings.displayName.ifBlank { "学习者" } })
        }
        "配对信息已导入"
    }

    fun removeRecentRoom(code: String, server: String) {
        val updated = settings.removeRecentRoom(code, server)
        _state.update { it.copy(recentRooms = updated) }
    }

    fun removeRecentServer(server: String) {
        val updated = settings.removeRecentServer(server)
        _state.update { it.copy(recentServers = updated) }
    }

    fun refreshOverlay() {
        if (_state.value.status == ConnectionStatus.Connected) {
            startPresenceService()
        }
    }

    private fun refreshServiceState() {
        val current = _state.value
        val activeSession = current.status == ConnectionStatus.Connected ||
            current.status == ConnectionStatus.Connecting ||
            current.status == ConnectionStatus.Reconnecting
        if (!activeSession) {
            stopPresenceService()
            return
        }
        if (current.keepOnline || current.overlayEnabled) {
            startPresenceService()
        } else {
            stopPresenceService()
        }
    }

    private fun startPresenceServiceIfNeeded() {
        val current = _state.value
        if (current.keepOnline || current.overlayEnabled) {
            startPresenceService()
        }
    }

    private fun startPresenceService() {
        try {
            ContextCompat.startForegroundService(
                appContext,
                PresenceService.intent(appContext),
            )
        } catch (_: Exception) {
            // Android 12+ 在后台启动前台服务可能被系统拒绝；下次回到前台再试
        }
    }

    private fun stopPresenceService() {
        try {
            appContext.stopService(PresenceService.intent(appContext))
        } catch (_: Exception) {
            // 忽略
        }
    }

    fun setAvatar(uri: Uri) {
        scope.launch {
            val avatar = AvatarStore.create(appContext, uri)
            applyAvatar(avatar)
        }
    }

    fun setAvatar(bitmap: android.graphics.Bitmap) {
        scope.launch {
            val avatar = AvatarStore.create(bitmap)
            applyAvatar(avatar)
        }
    }

    private fun applyAvatar(avatar: AvatarData?) {
        if (avatar == null) {
            _state.update { it.copy(error = "无法读取头像，请换一张图片") }
            return
        }

        AvatarStore.save(appContext, avatar)
        cachedAvatar = avatar
        _state.update { state ->
            state.copy(
                selfAvatar = avatar,
                error = null,
                members = state.members.map { member ->
                    if (member.id == state.selfId) {
                        member.copy(avatar = avatar, avatarHash = avatar.hash)
                    } else {
                        member
                    }
                },
            )
        }
        socket?.sendAvatar(avatar)
    }

    fun disconnect() {
        intentionalClose = true
        pausedByLockTimeout = false
        lockedSinceElapsedMs = 0L
        connecting = false
        socketGeneration++
        reconnectJob?.cancel()
        networkProbeJob?.cancel()
        heartbeatJob?.cancel()
        heartbeatJob = null
        socket?.sendLeave()
        socket?.close()
        socket = null
        opened = false
        stopPresenceService()
        _state.update {
            it.copy(
                status = ConnectionStatus.Idle,
                showMain = false,
                members = emptyList(),
                selfId = null,
                chat = emptyList(),
                logs = emptyList(),
                error = null,
            )
        }
        refreshDisciplineLoop()
    }

    private fun handleMessage(message: JSONObject) {
        when (message.optString("type")) {
            "pong" -> {
                lastPongAt = SystemClock.elapsedRealtime()
            }

            "welcome" -> {
                val id = message.optJSONObject("payload")?.optString("userId").orEmpty()
                if (id.isNotBlank()) {
                    _state.update { it.copy(selfId = id) }
                }
            }

            "room.snapshot" -> {
                val payload = message.optJSONObject("payload") ?: return
                val members = parseMembers(payload.optJSONArray("members"))
                _state.update { it.copy(members = members) }
            }

            "room.renamed" -> {
                val payload = message.optJSONObject("payload") ?: return
                val newName = payload.optString("name").trim()
                if (newName.isBlank()) return
                val st = _state.value
                settings.saveRoomName(newName)
                val updatedRooms = settings.recordRecentRoom(st.roomCode, newName, st.serverUrl)
                if (settings.homeRoomCode.equals(st.roomCode, ignoreCase = true)) {
                    settings.homeRoomName = newName
                }
                _state.update {
                    it.copy(
                        roomName = newName,
                        homeRoomName = if (it.homeRoomCode.equals(st.roomCode, ignoreCase = true)) newName else it.homeRoomName,
                        recentRooms = updatedRooms,
                    )
                }
                addLog("房间已更名为「$newName」")
            }

            "presence.changed" -> {
                val member = message.optJSONObject("payload")?.optJSONObject("member") ?: return
                upsertMember(member)
            }

            "member.joined" -> {
                val json = message.optJSONObject("payload")?.optJSONObject("member") ?: return
                val member = parseMember(json) ?: return
                upsertMember(json)
                if (member.id != _state.value.selfId) {
                    addLog("${member.name} 加入了房间")
                    notifyRoomEvent("${member.name} 进入了房间")
                }
            }

            "member.left" -> {
                val id = message.optJSONObject("payload")?.optString("id").orEmpty()
                if (id.isBlank()) return
                val name = _state.value.members.firstOrNull { it.id == id }?.name
                _state.update { state -> state.copy(members = state.members.filterNot { it.id == id }) }
                if (name != null && id != _state.value.selfId) {
                    addLog("$name 离开了房间")
                    notifyRoomEvent("$name 离开了房间")
                }
            }

            "member.avatar" -> {
                val payload = message.optJSONObject("payload") ?: return
                val id = payload.optString("memberId")
                if (id.isBlank()) return
                val avatar = parseAvatar(payload.optJSONObject("avatar"))
                _state.update { state ->
                    state.copy(
                        members = state.members.map { member ->
                            if (member.id == id) {
                                member.copy(avatar = avatar, avatarHash = avatar?.hash)
                            } else {
                                member
                            }
                        },
                        selfAvatar = if (id == state.selfId) avatar else state.selfAvatar,
                    )
                }
            }

            "chat.message" -> {
                val payload = message.optJSONObject("payload") ?: return
                val line = ChatLine(
                    id = payload.optString("id"),
                    memberId = payload.optString("memberId"),
                    author = payload.optString("name").ifBlank { "匿名" },
                    device = payload.optString("device"),
                    text = payload.optString("text"),
                    at = payload.optLong("at", System.currentTimeMillis()),
                )
                if (line.text.isNotBlank()) {
                    _state.update { it.copy(chat = (it.chat + line).takeLast(200)) }
                    if (line.memberId != _state.value.selfId) {
                        NotificationCenter.chat(
                            appContext,
                            author = line.author,
                            text = line.text,
                        )
                    }
                }
            }

            "poke.received" -> {
                val payload = message.optJSONObject("payload") ?: return
                val name = payload.optJSONObject("from")
                    ?.optString("name")
                    .orEmpty()
                    .ifBlank { "有人" }
                addLog("$name 戳了你一下！")
                NotificationCenter.poke(appContext, name)
            }

            "poke.sent" -> {
                val payload = message.optJSONObject("payload") ?: return
                val target = payload.optString("targetName").ifBlank { "对方" }
                addLog("你戳了 $target 一下")
            }

            "sync.updated" -> {
                val payload = message.optJSONObject("payload") ?: return
                val updatedBy = payload.optString("updatedBy")
                if (updatedBy == settings.clientId) return
                val ns = payload.optString("namespace")
                when (ns) {
                    "ctdp" -> if (settings.syncCtdpEnabled) scope.launch { syncDisciplineSilently() }
                    "rsip" -> if (settings.syncRsipEnabled) scope.launch { syncDisciplineSilently() }
                    "todos" -> if (settings.syncTodosEnabled) scope.launch { pullV2Blob("todos") }
                    "focus_history" -> scope.launch { pullV2Blob("focus_history") }
                }
            }

            "error" -> {
                val text = message.optJSONObject("payload")?.optString("message").orEmpty()
                if (text.isNotBlank()) {
                    _state.update { it.copy(error = text) }
                }
            }
        }
    }

    private fun upsertMember(json: JSONObject) {
        var member = parseMember(json) ?: return
        _state.update { state ->
            val existing = state.members.firstOrNull { it.id == member.id }
            val existingAvatar = existing?.avatar
            if (member.avatar == null && existingAvatar?.hash == member.avatarHash) {
                member = member.copy(avatar = existingAvatar)
            }

            val members = (state.members.filterNot { it.id == member.id } + member)
                .sortedWith(compareByDescending<RoomMember> { it.online }.thenBy { it.name })
            state.copy(
                members = members,
                selfMode = if (member.id == state.selfId) member.mode else state.selfMode,
            )
        }
    }

    private fun notifyRoomEvent(text: String) {
        if (!_state.value.notifyRoomEvents) return
        NotificationCenter.roomEvent(appContext, text)
    }

    private fun addLog(text: String) {
        _state.update { it.copy(logs = (it.logs + LogLine(nowTime(), text)).takeLast(100)) }
    }
}
