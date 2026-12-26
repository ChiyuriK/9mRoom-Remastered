package com.ninemroom.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DisciplineStore(context: Context) {
    private val appContext = context.applicationContext
    private val ctdpFile = File(appContext.filesDir, "ctdp.json")
    private val rsipFile = File(appContext.filesDir, "rsip.json")
    private val focusIntervalPrefs = appContext.getSharedPreferences("nine_room_ctdp_focus", Context.MODE_PRIVATE)
    private val lock = Any()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private val _ctdp = MutableStateFlow(loadCtdp())
    val ctdp: StateFlow<CtdpState> = _ctdp.asStateFlow()

    private val _rsip = MutableStateFlow(loadRsip())
    val rsip: StateFlow<RsipState> = _rsip.asStateFlow()

    private val _evaluations = MutableStateFlow<Map<String, RsipRuleEvaluation>>(emptyMap())
    val evaluations: StateFlow<Map<String, RsipRuleEvaluation>> = _evaluations.asStateFlow()

    private val _pendingVerdict = MutableStateFlow<CtdpViolationEvent?>(null)
    val pendingVerdict: StateFlow<CtdpViolationEvent?> = _pendingVerdict.asStateFlow()

    @Volatile
    var onLocalMutation: (() -> Unit)? = null

    private var lastOffendingKey: String? = null
    private var offendingStartMs: Long = 0L
    private var triggeredCurrentStreak: Boolean = false

    private fun todayString(): String = synchronized(dateFormat) { dateFormat.format(Date()) }

    // ==================== CTDP ====================

    fun saveChain(chain: CtdpChain): CtdpChain = synchronized(lock) {
        val current = _ctdp.value
        val existing = current.chains.firstOrNull { it.id == chain.id }
        val normalized = chain.copy(
            name = chain.name.trim().ifBlank { "未命名任务链" },
            icon = chain.icon.trim().ifBlank { "⛓️" },
            unitType = chain.unitType.trim().ifBlank { "突击" },
            durationMinutes = chain.durationMinutes.coerceIn(1, 360),
            probeMinutes = chain.probeMinutes.coerceIn(1, 30),
            bookingDelayMinutes = chain.bookingDelayMinutes.coerceIn(1, 60),
            nodeCount = existing?.nodeCount ?: chain.nodeCount,
            auxNodeCount = existing?.auxNodeCount ?: chain.auxNodeCount,
            bestNodeCount = maxOf(existing?.bestNodeCount ?: 0, existing?.nodeCount ?: 0),
            precedents = existing?.precedents ?: chain.precedents,
            focusGuard = chain.focusGuard.copy(graceSeconds = chain.focusGuard.graceSeconds.coerceIn(3, 300)),
        )
        val updatedChains = if (existing != null) {
            current.chains.map { if (it.id == normalized.id) normalized else it }
        } else {
            current.chains + normalized
        }
        persistCtdp(current.copy(chains = updatedChains, updatedAt = System.currentTimeMillis()))
        normalized
    }

    fun deleteChain(chainId: String) = synchronized(lock) {
        val current = _ctdp.value
        val active = current.activeSession
        if (active != null && active.chainId == chainId) {
            recordEndedCtdpFocus(active)
        }
        val nextActive = if (active?.chainId == chainId) null else active
        persistCtdp(
            current.copy(
                chains = current.chains.filterNot { it.id == chainId },
                activeSession = nextActive,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun startBooking(chainId: String): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val chain = current.chains.firstOrNull { it.id == chainId } ?: return false to "未找到任务链"
        if (!chain.bookingEnabled) return false to "该任务链未开启预约辅助链"
        resetGuardStreak()
        persistCtdp(
            current.copy(
                activeSession = CtdpActiveSession(
                    chainId = chain.id,
                    phase = "booking",
                    startedAt = System.currentTimeMillis(),
                    durationMinutes = chain.bookingDelayMinutes.coerceIn(1, 60),
                ),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        true to "已发出「${chain.bookingSignal}」预约信号，${chain.bookingDelayMinutes} 分钟内落座"
    }

    fun startFocus(chainId: String, isProbe: Boolean): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val chain = current.chains.firstOrNull { it.id == chainId } ?: return false to "未找到任务链"
        resetGuardStreak()
        val fromBooking = current.activeSession?.let { it.phase == "booking" && it.chainId == chainId } == true
        val nextChains = if (fromBooking) {
            current.chains.map { if (it.id == chainId) it.copy(auxNodeCount = it.auxNodeCount + 1) else it }
        } else {
            current.chains
        }
        val duration = if (isProbe) chain.probeMinutes.coerceIn(1, 30) else chain.durationMinutes.coerceIn(1, 360)
        val logs = if (fromBooking) {
            listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "booking_convert", "预约兑现")) + current.logs
        } else {
            current.logs
        }
        persistCtdp(
            current.copy(
                chains = nextChains,
                activeSession = CtdpActiveSession(
                    chainId = chain.id,
                    phase = if (isProbe) "probe" else "focus",
                    startedAt = System.currentTimeMillis(),
                    durationMinutes = duration,
                ),
                logs = logs.take(120),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        true to if (isProbe) "已启动「${chain.name}」${duration}m 侦查试探" else "已落座「${chain.name}」主链（${duration}m）"
    }

    fun promoteProbe(): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val active = current.activeSession ?: return false to "没有进行中的侦查任务"
        if (active.phase != "probe") return false to "当前不是侦查模式"
        val chain = current.chains.firstOrNull { it.id == active.chainId } ?: return false to "任务链不存在"
        persistCtdp(
            current.copy(
                activeSession = active.copy(phase = "focus", durationMinutes = chain.durationMinutes.coerceIn(1, 360)),
                logs = (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "probe_promote", "侦查转正")) + current.logs).take(120),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        true to "侦查已转正为「${chain.name}」正式专注单元！"
    }

    fun exitProbeGuiltFree(): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val active = current.activeSession ?: return false to "没有进行中的侦查任务"
        if (active.phase != "probe") return false to "当前不是侦查模式"
        recordEndedCtdpFocus(active)
        val chain = current.chains.firstOrNull { it.id == active.chainId }
        val nextLogs = if (chain != null) {
            (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "probe_exit", "无罪退出侦查")) + current.logs).take(120)
        } else {
            current.logs
        }
        persistCtdp(current.copy(activeSession = null, logs = nextLogs, updatedAt = System.currentTimeMillis()))
        true to "已无罪退出侦查，主链计数完好保留"
    }

    fun completeActiveUnit(): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val active = current.activeSession ?: return false to "没有进行中的任务链"
        val chain = current.chains.firstOrNull { it.id == active.chainId } ?: return false to "任务链不存在"
        resetGuardStreak()
        return if (active.phase == "booking") {
            val nextChains = current.chains.map {
                if (it.id == chain.id) it.copy(auxNodeCount = it.auxNodeCount + 1) else it
            }
            persistCtdp(
                current.copy(
                    chains = nextChains,
                    activeSession = CtdpActiveSession(chain.id, "focus", System.currentTimeMillis(), chain.durationMinutes),
                    logs = (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "booking_convert", "预约兑现进入主链")) + current.logs).take(120),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            true to "预约兑现！已进入「${chain.name}」正式专注"
        } else {
            recordEndedCtdpFocus(active)
            val nextCount = chain.nodeCount + 1
            val nextChains = current.chains.map {
                if (it.id == chain.id) it.copy(nodeCount = nextCount, bestNodeCount = maxOf(it.bestNodeCount, nextCount)) else it
            }
            persistCtdp(
                current.copy(
                    chains = nextChains,
                    activeSession = null,
                    logs = (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "complete", "推进至 ${DisciplineCatalog.formatHierarchy(nextCount)}")) + current.logs).take(120),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            true to "「${chain.name}」完成！当前 ${DisciplineCatalog.formatHierarchy(nextCount)}"
        }
    }

    fun cancelActiveSession(): String = synchronized(lock) {
        val current = _ctdp.value
        val active = current.activeSession ?: return "当前无进行中会话"
        resetGuardStreak()
        recordEndedCtdpFocus(active)
        val nextChains = if (active.phase == "booking") {
            current.chains.map { if (it.id == active.chainId) it.copy(auxNodeCount = 0) else it }
        } else {
            current.chains
        }
        persistCtdp(current.copy(chains = nextChains, activeSession = null, updatedAt = System.currentTimeMillis()))
        if (active.phase == "booking") "已取消预约，辅助链已重置" else "已结束当前会话"
    }

    fun verdictAllowPrecedent(chainId: String, ruleText: String, allowedAppId: String?): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val chain = current.chains.firstOrNull { it.id == chainId } ?: return false to "未找到任务链"
        val cleanApp = allowedAppId?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
        val cleanRule = ruleText.trim().ifBlank {
            if (cleanApp != null) "专注期间允许临时使用 $cleanApp" else "允许本次例外情形"
        }
        val exists = cleanApp != null && chain.precedents.any { it.allowedAppId.equals(cleanApp, ignoreCase = true) }
        val nextChains = current.chains.map { c ->
            if (c.id == chainId && !exists) {
                c.copy(precedents = listOf(CtdpPrecedent(ruleText = cleanRule, allowedAppId = cleanApp)) + c.precedents)
            } else {
                c
            }
        }
        _pendingVerdict.value = null
        resetGuardStreak()
        persistCtdp(
            current.copy(
                chains = nextChains,
                logs = (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "precedent", "下必为例：$cleanRule")) + current.logs).take(120),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        true to "已写入「${chain.name}」判例法典，本链生命周期内永久生效"
    }

    fun verdictBreakChain(chainId: String, heirChainId: String?, reason: String): Pair<Boolean, String> = synchronized(lock) {
        val current = _ctdp.value
        val chain = current.chains.firstOrNull { it.id == chainId } ?: return false to "未找到任务链"
        val heir = heirChainId?.takeIf { it.isNotBlank() && it != chainId }?.let { hid ->
            current.chains.firstOrNull { it.id == hid && it.nodeCount > 0 }
        }
        val active = current.activeSession
        if (active != null && active.chainId == chainId) {
            recordEndedCtdpFocus(active)
        }
        val nextActive = if (active?.chainId == chainId) null else active
        _pendingVerdict.value = null
        resetGuardStreak()

        return if (heir != null) {
            val inherited = heir.nodeCount
            val nextChains = current.chains.map { c ->
                when (c.id) {
                    chain.id -> c.copy(nodeCount = inherited, bestNodeCount = maxOf(c.bestNodeCount, inherited))
                    heir.id -> c.copy(nodeCount = 0)
                    else -> c
                }
            }
            persistCtdp(
                current.copy(
                    chains = nextChains,
                    activeSession = nextActive,
                    logs = (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "heir_inherit", "储君「${heir.name}」继位保留 #$inherited")) + current.logs).take(120),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            true to "储君继位！「${heir.name}」将 #$inherited 传承给「${chain.name}」"
        } else {
            val nextChains = current.chains.map { c ->
                if (c.id == chain.id) c.copy(nodeCount = 0, precedents = emptyList()) else c
            }
            persistCtdp(
                current.copy(
                    chains = nextChains,
                    activeSession = nextActive,
                    logs = (listOf(CtdpLogEntry(System.currentTimeMillis(), chain.id, chain.name, "break", "判链断裂：$reason")) + current.logs).take(120),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            true to "「${chain.name}」已判链断裂归零，判例法典已随周期重置"
        }
    }

    fun dismissPendingVerdict() {
        _pendingVerdict.value = null
    }

    fun removePrecedent(chainId: String, precedentId: String) = synchronized(lock) {
        val current = _ctdp.value
        val nextChains = current.chains.map { c ->
            if (c.id == chainId) c.copy(precedents = c.precedents.filterNot { it.id == precedentId }) else c
        }
        persistCtdp(current.copy(chains = nextChains, updatedAt = System.currentTimeMillis()))
    }

    fun updateCtdpSyncSettings(syncToRoom: Boolean, focusTemplate: String, bookingTemplate: String) = synchronized(lock) {
        val current = _ctdp.value
        persistCtdp(
            current.copy(
                syncToRoomStatus = syncToRoom,
                statusTemplateFocus = focusTemplate.trim().ifBlank { "⛓️ {chain} #{node} {remaining}" },
                statusTemplateBooking = bookingTemplate.trim().ifBlank { "⏳ 预约 {chain} {remaining}" },
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun todayFocusIntervals(nowMs: Long = System.currentTimeMillis()): List<Pair<Long, Long>> = synchronized(lock) {
        val today = todayString()
        val todayStart = todayStartMs()
        val saved = readSavedCtdpFocusIntervals(today)
        val result = mutableListOf<Pair<Long, Long>>()
        saved.forEach { (s, e) ->
            val cs = maxOf(s, todayStart)
            val ce = minOf(e, nowMs)
            if (ce > cs) result.add(cs to ce)
        }
        val active = _ctdp.value.activeSession
        if (active != null && (active.phase == "focus" || active.phase == "probe") && active.startedAt > 0L) {
            val expectedEnd = active.startedAt + active.durationMinutes.coerceAtLeast(1) * 60_000L
            val cs = maxOf(active.startedAt, todayStart)
            val ce = minOf(nowMs, expectedEnd)
            if (ce > cs) result.add(cs to ce)
        }
        result
    }

    private fun recordEndedCtdpFocus(active: CtdpActiveSession, nowMs: Long = System.currentTimeMillis()) {
        if (active.phase != "focus" && active.phase != "probe") return
        if (active.startedAt <= 0L) return
        val today = todayString()
        val todayStart = todayStartMs()
        val expectedEnd = active.startedAt + active.durationMinutes.coerceAtLeast(1) * 60_000L
        val cs = maxOf(active.startedAt, todayStart)
        val ce = minOf(nowMs, expectedEnd)
        if (ce <= cs) return
        val list = readSavedCtdpFocusIntervals(today).toMutableList()
        list.add(cs to ce)
        val arr = JSONArray()
        list.takeLast(120).forEach { (s, e) -> arr.put(JSONArray().put(s).put(e)) }
        focusIntervalPrefs.edit()
            .putString("day", today)
            .putString("intervals", arr.toString())
            .apply()
    }

    private fun readSavedCtdpFocusIntervals(today: String): List<Pair<Long, Long>> {
        val storedDay = focusIntervalPrefs.getString("day", "").orEmpty()
        if (storedDay != today) return emptyList()
        val raw = focusIntervalPrefs.getString("intervals", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val pair = arr.optJSONArray(i) ?: continue
                    val s = pair.optLong(0, 0L)
                    val e = pair.optLong(1, 0L)
                    if (s > 0L && e > s) add(s to e)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun todayStartMs(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    // ==================== RSIP ====================

    fun canAddNodeToday(): Boolean = synchronized(lock) {
        val s = _rsip.value
        !s.strictDailyOneLimit || s.lastAddedDate != todayString()
    }

    fun addNode(node: RsipNode): Pair<Boolean, String> = synchronized(lock) {
        val current = _rsip.value
        val today = todayString()
        if (current.strictDailyOneLimit && current.lastAddedDate == today) {
            return false to "RSIP 铁律：每日限增 1 条国策（建树期可先关闭上方每日限增开关）"
        }
        val cleanParent = node.parentId?.takeIf { pid -> current.nodes.any { it.id == pid } }
        val normalized = node.copy(
            parentId = cleanParent,
            title = node.title.trim().ifBlank { "未命名国策" },
            description = node.description.trim(),
            anchorTrigger = node.anchorTrigger.trim(),
            colorHex = node.colorHex.trim().ifBlank { "#4F8CFF" },
            faultTolerance = node.faultTolerance.coerceIn(0, 10),
            createdDate = today,
        )
        persistRsip(
            current.copy(
                nodes = current.nodes + normalized,
                lastAddedDate = today,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        val prev = current.internalization[normalized.title] ?: 0
        val msg = if (prev > 0) {
            "已重新部署「${normalized.title}」（继承内化 $prev 天 Lv.${DisciplineCatalog.internalizationLevel(prev)}）"
        } else {
            "已新增国策「${normalized.title}」"
        }
        true to msg
    }

    fun updateNode(updated: RsipNode): Pair<Boolean, String> = synchronized(lock) {
        val current = _rsip.value
        val existing = current.nodes.firstOrNull { it.id == updated.id } ?: return false to "未找到国策节点"
        val subtree = subtreeIds(current.nodes, existing.id)
        if (updated.parentId != null && updated.parentId in subtree) {
            return false to "父节点不能设为自己或自己的子节点"
        }
        val normalized = updated.copy(
            title = updated.title.trim().ifBlank { "未命名国策" },
            description = updated.description.trim(),
            anchorTrigger = updated.anchorTrigger.trim(),
            colorHex = updated.colorHex.trim().ifBlank { "#4F8CFF" },
            faultTolerance = updated.faultTolerance.coerceIn(0, 10),
            faultUsed = minOf(existing.faultUsed, updated.faultTolerance.coerceIn(0, 10)),
            createdDate = existing.createdDate,
            consecutiveDays = existing.consecutiveDays,
        )
        persistRsip(
            current.copy(
                nodes = current.nodes.map { if (it.id == normalized.id) normalized else it },
                updatedAt = System.currentTimeMillis(),
            ),
        )
        true to "已更新国策「${normalized.title}」"
    }

    fun previewCascadeDelete(nodeId: String): List<RsipNode> = synchronized(lock) {
        val nodes = _rsip.value.nodes
        val ids = subtreeIds(nodes, nodeId)
        nodes.filter { it.id in ids }
    }

    fun reportViolation(nodeId: String, reason: String): Pair<Boolean, String> = synchronized(lock) {
        val current = _rsip.value
        val target = current.nodes.firstOrNull { it.id == nodeId } ?: return false to "未找到国策节点"
        val cleanReason = reason.trim().ifBlank { "未能遵守约定" }

        if (current.watertight.active) {
            val nextAlerts = current.pendingViolations.map { if (it.nodeId == nodeId) it.copy(dismissed = true) else it }
            persistRsip(current.copy(pendingViolations = nextAlerts, updatedAt = System.currentTimeMillis()))
            return true to "水密隔舱保护中，暂缓剪枝「${target.title}」"
        }

        val absorber = findFaultTolerantAncestor(current.nodes, target)
        if (absorber != null) {
            val nextNodes = current.nodes.map {
                if (it.id == absorber.id) it.copy(faultUsed = it.faultUsed + 1) else it
            }
            val nextAlerts = current.pendingViolations.map { if (it.nodeId == nodeId) it.copy(dismissed = true) else it }
            val log = RsipCollapseLog(System.currentTimeMillis(), target.title, cleanReason, emptyList(), true)
            persistRsip(
                current.copy(
                    nodes = nextNodes,
                    pendingViolations = nextAlerts,
                    collapseLogs = (listOf(log) + current.collapseLogs).take(80),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            val left = (absorber.faultTolerance - absorber.faultUsed - 1).coerceAtLeast(0)
            return true to "容错组「${absorber.title}」吸收失误（剩余 $left 次），子树保留"
        }

        val doomedIds = subtreeIds(current.nodes, target.id)
        val doomed = current.nodes.filter { it.id in doomedIds }
        val nextIntern = current.internalization.toMutableMap()
        doomed.forEach { n ->
            val prev = nextIntern[n.title] ?: 0
            nextIntern[n.title] = prev + n.consecutiveDays.coerceAtLeast(0)
        }
        val remainingNodes = current.nodes.filterNot { it.id in doomedIds }
        val nextAlerts = current.pendingViolations.map { if (it.nodeId in doomedIds) it.copy(dismissed = true) else it }
        val log = RsipCollapseLog(System.currentTimeMillis(), target.title, cleanReason, doomed.map { it.title }, false)

        persistRsip(
            current.copy(
                nodes = remainingNodes,
                stableDays = if (remainingNodes.isEmpty()) 0 else current.stableDays,
                internalization = nextIntern,
                pendingViolations = nextAlerts,
                collapseLogs = (listOf(log) + current.collapseLogs).take(80),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        val msg = if (doomed.size > 1) {
            "栈式连坐剪枝：移除「${target.title}」及 ${doomed.size - 1} 个子节点，内化进度已保留"
        } else {
            "已剪枝移除「${target.title}」，内化进度已永久保留"
        }
        true to msg
    }

    fun settleToday(): Pair<Boolean, String> = synchronized(lock) {
        val current = _rsip.value
        val today = todayString()
        if (current.lastSettledDate == today) return false to "今日（$today）已完成稳态结算"
        if (current.watertight.active) {
            persistRsip(current.copy(lastSettledDate = today, updatedAt = System.currentTimeMillis()))
            return true to "今日处于水密隔舱保护中，树体完整保持"
        }
        if (current.nodes.isEmpty()) return false to "国策树为空，先添加一条根国策吧"

        val nextIntern = current.internalization.toMutableMap()
        val nextNodes = current.nodes.map { n ->
            nextIntern[n.title] = (nextIntern[n.title] ?: 0) + 1
            n.copy(consecutiveDays = n.consecutiveDays + 1)
        }
        val nextStable = current.stableDays + 1
        persistRsip(
            current.copy(
                nodes = nextNodes,
                stableDays = nextStable,
                lastSettledDate = today,
                internalization = nextIntern,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        true to "今日结算完成！${nextNodes.size} 条国策存活，稳态累计 $nextStable 天"
    }

    fun setWatertight(active: Boolean, reason: String) = synchronized(lock) {
        val current = _rsip.value
        persistRsip(
            current.copy(
                watertight = RsipWatertightState(
                    active = active,
                    reason = if (active) reason.trim().ifBlank { "不可抗力保护" } else "",
                    startedAt = if (active) System.currentTimeMillis() else 0L,
                ),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun updateRsipPreferences(syncToRoom: Boolean, template: String, strictDailyOne: Boolean) = synchronized(lock) {
        val current = _rsip.value
        persistRsip(
            current.copy(
                syncToRoomStatus = syncToRoom,
                statusTemplate = template.trim().ifBlank { "🌳 国策 {nodes} 节点  稳态 {days} 天" },
                strictDailyOneLimit = strictDailyOne,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    fun dismissAlert(nodeId: String, date: String) = synchronized(lock) {
        val current = _rsip.value
        val next = current.pendingViolations.map {
            if (it.nodeId == nodeId && it.date == date) it.copy(dismissed = true) else it
        }
        persistRsip(current.copy(pendingViolations = next))
    }

    fun orderedTree(state: RsipState = _rsip.value): List<RsipTreeRow> {
        val result = mutableListOf<RsipTreeRow>()
        val visited = mutableSetOf<String>()
        val roots = state.nodes.filter { n -> n.parentId.isNullOrBlank() || state.nodes.none { it.id == n.parentId } }

        fun visit(node: RsipNode, depth: Int) {
            if (!visited.add(node.id)) return
            val descendants = (subtreeIds(state.nodes, node.id).size - 1).coerceAtLeast(0)
            val days = state.internalization[node.title] ?: node.consecutiveDays
            result.add(RsipTreeRow(node, depth, descendants, days, DisciplineCatalog.internalizationLevel(days)))
            state.nodes.filter { it.parentId == node.id }.forEach { visit(it, depth + 1) }
        }

        roots.forEach { visit(it, 0) }
        state.nodes.filter { it.id !in visited }.forEach { visit(it, 0) }
        return result
    }

    // ==================== 房间状态块构建 ====================

    fun buildCtdpStatusBlock(overrideTemplate: String? = null): JSONObject? {
        val state = _ctdp.value
        val session = state.activeSession ?: return null
        if (!state.syncToRoomStatus) return null
        val chain = state.chains.firstOrNull { it.id == session.chainId } ?: return null
        val template = overrideTemplate?.takeIf { it.isNotBlank() }
            ?: if (session.phase == "booking") state.statusTemplateBooking else state.statusTemplateFocus
        return JSONObject()
            .put("id", "ctdp")
            .put("type", "ctdp")
            .put("template", template)
            .put(
                "data",
                JSONObject()
                    .put("chainName", chain.name)
                    .put("unitType", chain.unitType)
                    .put("nodeCount", chain.nodeCount)
                    .put("phase", session.phase)
                    .put("startedAt", session.startedAt)
                    .put("durationMinutes", session.durationMinutes),
            )
    }

    fun buildRsipStatusBlock(overrideTemplate: String? = null): JSONObject? {
        val state = _rsip.value
        if (!state.syncToRoomStatus || state.nodes.isEmpty()) return null
        val tree = orderedTree(state)
        val maxDepth = tree.maxOfOrNull { it.depth + 1 } ?: 0
        val topNode = state.nodes.maxByOrNull { it.consecutiveDays }?.title.orEmpty()
        return JSONObject()
            .put("id", "rsip")
            .put("type", "rsip")
            .put("template", overrideTemplate?.takeIf { it.isNotBlank() } ?: state.statusTemplate)
            .put(
                "data",
                JSONObject()
                    .put("activeNodes", state.nodes.size)
                    .put("maxDepth", maxDepth)
                    .put("stableDays", state.stableDays)
                    .put("topNode", topNode),
            )
    }

    // ==================== 屏幕监控自动化评估 ====================

    fun evaluateCtdpFocusGuard(app: ForegroundApp?, appCategory: String?): CtdpViolationEvent? {
        val state = _ctdp.value
        val session = state.activeSession
        if (session == null || session.phase != "focus" || app == null) {
            resetGuardStreak()
            return null
        }
        val chain = state.chains.firstOrNull { it.id == session.chainId }
        if (chain == null || chain.focusGuard.mode == "off") {
            resetGuardStreak()
            return null
        }
        if (app.packageName == appContext.packageName) {
            resetGuardStreak()
            return null
        }

        val appId = app.id.ifBlank { app.packageName }
        if (chain.precedents.any {
                !it.allowedAppId.isNullOrBlank() &&
                    (it.allowedAppId.equals(appId, ignoreCase = true) ||
                        it.allowedAppId.equals(app.packageName, ignoreCase = true))
            }
        ) {
            resetGuardStreak()
            return null
        }

        val cat = appCategory?.takeIf { it.isNotBlank() } ?: app.category ?: "other"
        val matchesTarget = matchesTargetList(chain.focusGuard.categories, chain.focusGuard.appKeywords, cat, appId, app.name)
        val offending = when (chain.focusGuard.mode) {
            "blacklist" -> matchesTarget
            "whitelist" -> !matchesTarget
            else -> false
        }
        if (!offending) {
            resetGuardStreak()
            return null
        }

        val now = System.currentTimeMillis()
        val key = "${chain.id}:${appId.lowercase(Locale.US)}"
        if (lastOffendingKey != key) {
            lastOffendingKey = key
            offendingStartMs = now
            triggeredCurrentStreak = false
            return null
        }

        val elapsedSec = ((now - offendingStartMs) / 1000L).toInt()
        if (elapsedSec >= chain.focusGuard.graceSeconds.coerceAtLeast(3) && !triggeredCurrentStreak) {
            triggeredCurrentStreak = true
            val event = CtdpViolationEvent(chain.id, chain.name, appId, app.name, cat, elapsedSec)
            _pendingVerdict.value = event
            return event
        }
        return null
    }

    fun evaluateRsipRules(reader: UsageTimelineReader): List<RsipViolationAlert> {
        val state = _rsip.value
        if (!reader.hasPermission()) {
            _evaluations.value = state.nodes.associate { n ->
                n.id to RsipRuleEvaluation(
                    n.id,
                    "none",
                    0L,
                    0L,
                    if (n.rule.enabled && n.rule.kind != "none") "需开启使用情况访问权限" else "手动国策",
                )
            }
            return emptyList()
        }

        val today = todayString()
        val nowMs = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStartMs = cal.timeInMillis
        val clockFormat = SimpleDateFormat("HH:mm", Locale.US)

        val evalMap = mutableMapOf<String, RsipRuleEvaluation>()
        val newAlerts = mutableListOf<RsipViolationAlert>()

        for (node in state.nodes) {
            val rule = node.rule
            if (!rule.enabled || rule.kind == "none") {
                evalMap[node.id] = RsipRuleEvaluation(node.id, "none", 0L, 0L, "手动国策")
                continue
            }

            val matcher: (UsageSession) -> Boolean = { s ->
                matchesTargetList(rule.categories, rule.appKeywords, s.category, s.appId.ifBlank { s.packageName }, s.appName)
            }

            when (rule.kind) {
                "time_window_ban" -> {
                    val observed = queryTimeWindowSeconds(reader, todayStartMs, nowMs, rule.startMinute, rule.endMinute, matcher)
                    val limit = rule.graceSeconds.coerceAtLeast(1).toLong()
                    val violated = observed > limit
                    val status = when {
                        violated -> "violated"
                        observed > 0 -> "warning"
                        else -> "safe"
                    }
                    val winText = "${DisciplineCatalog.formatMinuteOfDay(rule.startMinute)}–${DisciplineCatalog.formatMinuteOfDay(rule.endMinute)}"
                    val summary = if (violated) {
                        "时段 $winText 内检测到违规 ${DisciplineCatalog.formatDuration(observed)}"
                    } else {
                        "时段禁令 $winText  今日合规"
                    }
                    evalMap[node.id] = RsipRuleEvaluation(node.id, status, observed, limit, summary)
                    if (violated) {
                        val alert = RsipViolationAlert(node.id, node.title, today, summary, observed, nowMs)
                        if (upsertAlert(alert)) newAlerts.add(alert)
                    }
                }

                "post_unlock_ban" -> {
                    val wakeStartMin = rule.wakeWindowStartMinute.coerceIn(0, 12 * 60)
                    val wakeStartText = DisciplineCatalog.formatMinuteOfDay(wakeStartMin)
                    val wakeAtMs = runCatching {
                        reader.detectMorningWakeAtMs(wakeStartMin, rule.minSleepGapMinutes)
                    }.getOrNull()
                    if (wakeAtMs == null) {
                        val waiting = if (nowMs < todayStartMs + wakeStartMin * 60_000L) {
                            "待 $wakeStartText 后识别今日醒来"
                        } else {
                            "醒后 ${rule.postUnlockMinutes}m 禁令（${wakeStartText}起算）· 待唤醒"
                        }
                        evalMap[node.id] = RsipRuleEvaluation(node.id, "safe", 0L, rule.graceSeconds.toLong(), waiting)
                    } else {
                        val wakeClock = synchronized(clockFormat) { clockFormat.format(Date(wakeAtMs)) }
                        val winEnd = minOf(nowMs, wakeAtMs + rule.postUnlockMinutes * 60_000L)
                        val observed = reader.queryRangeSeconds(wakeAtMs, winEnd, matcher)
                        val limit = rule.graceSeconds.coerceAtLeast(1).toLong()
                        val violated = observed > limit
                        val status = when {
                            violated -> "violated"
                            observed > 0 -> "warning"
                            else -> "safe"
                        }
                        val summary = if (violated) {
                            "醒来 $wakeClock 后 ${rule.postUnlockMinutes}m 内违规 ${DisciplineCatalog.formatDuration(observed)}"
                        } else {
                            "醒来 $wakeClock  前 ${rule.postUnlockMinutes}m 禁令合规"
                        }
                        evalMap[node.id] = RsipRuleEvaluation(node.id, status, observed, limit, summary)
                        if (violated) {
                            val alert = RsipViolationAlert(node.id, node.title, today, summary, observed, nowMs)
                            if (upsertAlert(alert)) newAlerts.add(alert)
                        }
                    }
                }

                "daily_category_cap" -> {
                    val observed = reader.queryRangeSeconds(todayStartMs, nowMs, matcher)
                    val capSec = (rule.dailyCapMinutes.coerceAtLeast(1) * 60L)
                    val hardLimit = capSec + rule.graceSeconds.coerceAtLeast(0)
                    val violated = observed > hardLimit
                    val warning = !violated && observed >= (capSec * 0.8).toLong()
                    val status = when {
                        violated -> "violated"
                        warning -> "warning"
                        else -> "safe"
                    }
                    val summary = "今日已用 ${DisciplineCatalog.formatDuration(observed)} / 上限 ${rule.dailyCapMinutes}m"
                    evalMap[node.id] = RsipRuleEvaluation(node.id, status, observed, capSec, summary)
                    if (violated) {
                        val alert = RsipViolationAlert(
                            node.id,
                            node.title,
                            today,
                            "超出每日上限：${DisciplineCatalog.formatDuration(observed)} > ${rule.dailyCapMinutes}m",
                            observed,
                            nowMs,
                        )
                        if (upsertAlert(alert)) newAlerts.add(alert)
                    }
                }
            }
        }

        _evaluations.value = evalMap
        return newAlerts
    }

    // ==================== Sync Key 跨端双向同步 ====================

    suspend fun syncWithServer(
        syncApi: SyncApi,
        serverUrl: String,
        syncKey: String,
        deviceId: String,
        syncCtdp: Boolean = true,
        syncRsip: Boolean = true,
    ) {
        if (syncCtdp) syncCtdp(syncApi, serverUrl, syncKey, deviceId)
        if (syncRsip) syncRsip(syncApi, serverUrl, syncKey, deviceId)
    }

    private suspend fun syncCtdp(syncApi: SyncApi, serverUrl: String, syncKey: String, deviceId: String) {
        val remote = syncApi.getBlob(serverUrl, syncKey, "ctdp")
        val local = _ctdp.value
        var baseRev = local.syncRevision
        if (remote?.payload != null) {
            val parsed = parseCtdpState(remote.payload).copy(syncRevision = remote.revision)
            if (parsed.updatedAt > local.updatedAt) {
                synchronized(lock) { persistCtdp(parsed, notifyLocal = false) }
                return
            }
            if (parsed.updatedAt == local.updatedAt && remote.revision == local.syncRevision) return
            baseRev = remote.revision
        }
        val put = syncApi.putBlob(serverUrl, syncKey, "ctdp", baseRev, deviceId, local.toJson(), force = false)
        if (put.conflict && put.serverPayload != null) {
            val serverState = parseCtdpState(put.serverPayload).copy(syncRevision = put.revision)
            if (serverState.updatedAt >= local.updatedAt) {
                synchronized(lock) { persistCtdp(serverState, notifyLocal = false) }
            } else {
                val forced = syncApi.putBlob(serverUrl, syncKey, "ctdp", put.revision, deviceId, local.toJson(), force = true)
                synchronized(lock) { persistCtdp(local.copy(syncRevision = forced.revision), notifyLocal = false) }
            }
        } else if (!put.conflict) {
            synchronized(lock) { persistCtdp(local.copy(syncRevision = put.revision), notifyLocal = false) }
        }
    }

    private suspend fun syncRsip(syncApi: SyncApi, serverUrl: String, syncKey: String, deviceId: String) {
        val remote = syncApi.getBlob(serverUrl, syncKey, "rsip")
        val local = _rsip.value
        var baseRev = local.syncRevision
        if (remote?.payload != null) {
            val parsed = parseRsipState(remote.payload).copy(syncRevision = remote.revision)
            if (parsed.updatedAt > local.updatedAt) {
                synchronized(lock) { persistRsip(parsed, notifyLocal = false) }
                return
            }
            if (parsed.updatedAt == local.updatedAt && remote.revision == local.syncRevision) return
            baseRev = remote.revision
        }
        val put = syncApi.putBlob(serverUrl, syncKey, "rsip", baseRev, deviceId, local.toJson(), force = false)
        if (put.conflict && put.serverPayload != null) {
            val serverState = parseRsipState(put.serverPayload).copy(syncRevision = put.revision)
            if (serverState.updatedAt >= local.updatedAt) {
                synchronized(lock) { persistRsip(serverState, notifyLocal = false) }
            } else {
                val forced = syncApi.putBlob(serverUrl, syncKey, "rsip", put.revision, deviceId, local.toJson(), force = true)
                synchronized(lock) { persistRsip(local.copy(syncRevision = forced.revision), notifyLocal = false) }
            }
        } else if (!put.conflict) {
            synchronized(lock) { persistRsip(local.copy(syncRevision = put.revision), notifyLocal = false) }
        }
    }

    // ==================== 内部工具 ====================

    private fun upsertAlert(alert: RsipViolationAlert): Boolean = synchronized(lock) {
        val current = _rsip.value
        val existing = current.pendingViolations.firstOrNull { it.nodeId == alert.nodeId && it.date == alert.date }
        if (existing != null) {
            if (!existing.dismissed) {
                val updated = current.pendingViolations.map {
                    if (it.nodeId == alert.nodeId && it.date == alert.date) {
                        it.copy(observedSeconds = alert.observedSeconds, reason = alert.reason)
                    } else {
                        it
                    }
                }
                persistRsip(current.copy(pendingViolations = updated))
            }
            return false
        }
        persistRsip(current.copy(pendingViolations = (listOf(alert) + current.pendingViolations).take(30)))
        true
    }

    private fun queryTimeWindowSeconds(
        reader: UsageTimelineReader,
        todayStartMs: Long,
        nowMs: Long,
        startMin: Int,
        endMin: Int,
        matcher: (UsageSession) -> Boolean,
    ): Long {
        if (startMin == endMin) return 0L
        return if (startMin < endMin) {
            val s = todayStartMs + startMin * 60_000L
            val e = minOf(nowMs, todayStartMs + endMin * 60_000L)
            reader.queryRangeSeconds(s, e, matcher)
        } else {
            val dayMs = 24L * 60 * 60_000L
            val overnightStart = todayStartMs - dayMs + startMin * 60_000L
            val overnightEnd = minOf(nowMs, todayStartMs + endMin * 60_000L)
            var total = reader.queryRangeSeconds(overnightStart, overnightEnd, matcher)
            val tonightStart = todayStartMs + startMin * 60_000L
            if (nowMs > tonightStart) {
                total += reader.queryRangeSeconds(tonightStart, nowMs, matcher)
            }
            total
        }
    }

    private fun matchesTargetList(
        categories: List<String>,
        keywords: List<String>,
        category: String,
        appId: String,
        appName: String,
    ): Boolean {
        if (categories.any { it.equals(category, ignoreCase = true) }) return true
        return keywords.any { kw ->
            val trimmed = kw.trim()
            trimmed.isNotBlank() &&
                (appId.contains(trimmed, ignoreCase = true) || appName.contains(trimmed, ignoreCase = true))
        }
    }

    private fun subtreeIds(nodes: List<RsipNode>, rootId: String): Set<String> {
        val ids = linkedSetOf(rootId)
        val queue = ArrayDeque<String>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            nodes.filter { it.parentId == cur }.forEach { child ->
                if (ids.add(child.id)) queue.add(child.id)
            }
        }
        return ids
    }

    private fun findFaultTolerantAncestor(nodes: List<RsipNode>, start: RsipNode): RsipNode? {
        val visited = mutableSetOf<String>()
        var cursor: RsipNode? = start
        while (cursor != null && visited.add(cursor.id)) {
            if (cursor.faultTolerance > 0 && cursor.faultUsed < cursor.faultTolerance) {
                return cursor
            }
            cursor = cursor.parentId?.let { pid -> nodes.firstOrNull { it.id == pid } }
        }
        return null
    }

    private fun resetGuardStreak() {
        lastOffendingKey = null
        offendingStartMs = 0L
        triggeredCurrentStreak = false
    }

    private fun loadCtdp(): CtdpState {
        if (ctdpFile.exists()) {
            runCatching {
                return parseCtdpState(JSONObject(ctdpFile.readText()))
            }
        }
        val initial = CtdpState(
            updatedAt = System.currentTimeMillis(),
            chains = emptyList(),
        )
        runCatching { ctdpFile.writeText(initial.toJson().toString()) }
        return initial
    }

    private fun loadRsip(): RsipState {
        if (rsipFile.exists()) {
            runCatching {
                return parseRsipState(JSONObject(rsipFile.readText()))
            }
        }
        val initial = RsipState(updatedAt = System.currentTimeMillis())
        runCatching { rsipFile.writeText(initial.toJson().toString()) }
        return initial
    }

    private fun persistCtdp(state: CtdpState, notifyLocal: Boolean = true) {
        _ctdp.value = state
        runCatching { ctdpFile.writeText(state.toJson().toString()) }
        if (notifyLocal) onLocalMutation?.invoke()
    }

    private fun persistRsip(state: RsipState, notifyLocal: Boolean = true) {
        _rsip.value = state
        runCatching { rsipFile.writeText(state.toJson().toString()) }
        if (notifyLocal) onLocalMutation?.invoke()
    }
}
