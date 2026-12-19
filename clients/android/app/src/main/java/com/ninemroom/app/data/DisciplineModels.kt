package com.ninemroom.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CtdpFocusGuard(
    val mode: String = "blacklist", // off | blacklist | whitelist
    val categories: List<String> = listOf("game", "media", "social"),
    val appKeywords: List<String> = emptyList(),
    val graceSeconds: Int = 15,
)

data class CtdpPrecedent(
    val id: String = shortId(),
    val ruleText: String = "",
    val allowedAppId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

data class CtdpChain(
    val id: String = shortId(10),
    val name: String = "核心专注链",
    val icon: String = "⚔️",
    val unitType: String = "突击",
    val role: String = "elite", // elite | normal | heir
    val sacredSeat: String = "坐上书桌椅，深呼吸 3 次并收起手机",
    val durationMinutes: Int = 45,
    val allowProbeMode: Boolean = true,
    val probeMinutes: Int = 5,
    val bookingEnabled: Boolean = true,
    val bookingSignal: String = "打一个响指",
    val bookingDelayMinutes: Int = 15,
    val nodeCount: Int = 0,
    val auxNodeCount: Int = 0,
    val bestNodeCount: Int = 0,
    val focusGuard: CtdpFocusGuard = CtdpFocusGuard(),
    val precedents: List<CtdpPrecedent> = emptyList(),
)

data class CtdpActiveSession(
    val chainId: String,
    val phase: String, // focus | booking | probe
    val startedAt: Long,
    val durationMinutes: Int,
)

data class CtdpLogEntry(
    val timestamp: Long,
    val chainId: String,
    val chainName: String,
    val eventType: String,
    val detail: String,
)

data class CtdpState(
    val version: Int = 1,
    val syncRevision: Long = 0L,
    val updatedAt: Long = 0L,
    val syncToRoomStatus: Boolean = true,
    val statusTemplateFocus: String = "⛓️ {chain} #{node} {remaining}",
    val statusTemplateBooking: String = "⏳ 预约 {chain} {remaining}",
    val chains: List<CtdpChain> = emptyList(),
    val activeSession: CtdpActiveSession? = null,
    val logs: List<CtdpLogEntry> = emptyList(),
)

data class CtdpViolationEvent(
    val chainId: String,
    val chainName: String,
    val appId: String,
    val appName: String,
    val category: String,
    val exceededSeconds: Int,
)

data class RsipAutomationRule(
    val kind: String = "none", // none | time_window_ban | post_unlock_ban | daily_category_cap
    val enabled: Boolean = false,
    val startMinute: Int = 23 * 60 + 30,
    val endMinute: Int = 7 * 60,
    val postUnlockMinutes: Int = 30,
    val wakeWindowStartMinute: Int = 4 * 60, // 默认 04:00 起算，避免熬夜过 0 点误判
    val minSleepGapMinutes: Int = 180,       // 连续息屏/空闲 >= 3 小时动态识别醒来
    val dailyCapMinutes: Int = 45,
    val categories: List<String> = listOf("game", "media"),
    val appKeywords: List<String> = emptyList(),
    val graceSeconds: Int = 30,
)

data class RsipNode(
    val id: String = shortId(10),
    val parentId: String? = null,
    val title: String = "",
    val description: String = "",
    val nodeType: String = "passive", // passive | semi_passive | active | group | watertight
    val anchorTrigger: String = "",
    val colorHex: String = "#4F8CFF",
    val faultTolerance: Int = 0,
    val faultUsed: Int = 0,
    val createdDate: String = "",
    val consecutiveDays: Int = 0,
    val rule: RsipAutomationRule = RsipAutomationRule(),
)

data class RsipWatertightState(
    val active: Boolean = false,
    val reason: String = "",
    val startedAt: Long = 0L,
)

data class RsipViolationAlert(
    val nodeId: String,
    val nodeTitle: String,
    val date: String,
    val reason: String,
    val observedSeconds: Long,
    val detectedAt: Long,
    val dismissed: Boolean = false,
)

data class RsipCollapseLog(
    val timestamp: Long,
    val triggerNodeTitle: String,
    val reason: String,
    val removedTitles: List<String> = emptyList(),
    val absorbedByFaultTolerance: Boolean = false,
)

data class RsipState(
    val version: Int = 1,
    val syncRevision: Long = 0L,
    val updatedAt: Long = 0L,
    val syncToRoomStatus: Boolean = true,
    val statusTemplate: String = "🌳 国策 {nodes} 节点 · 稳态 {days} 天",
    val strictDailyOneLimit: Boolean = true,
    val lastAddedDate: String = "",
    val stableDays: Int = 0,
    val lastSettledDate: String = "",
    val watertight: RsipWatertightState = RsipWatertightState(),
    val nodes: List<RsipNode> = emptyList(),
    val internalization: Map<String, Int> = emptyMap(),
    val pendingViolations: List<RsipViolationAlert> = emptyList(),
    val collapseLogs: List<RsipCollapseLog> = emptyList(),
)

data class RsipRuleEvaluation(
    val nodeId: String,
    val status: String, // none | safe | warning | violated
    val observedSeconds: Long,
    val limitSeconds: Long,
    val summary: String,
)

data class RsipTreeRow(
    val node: RsipNode,
    val depth: Int,
    val descendantCount: Int,
    val internalizationDays: Int,
    val internalizationLevel: Int,
)

data class CtdpChainPreset(
    val label: String,
    val chain: CtdpChain,
)

data class RsipNodePreset(
    val label: String,
    val node: RsipNode,
)

object DisciplineCatalog {
    val unitTypes = listOf("突击", "侦查", "指挥", "特勤", "工程", "炊事", "潜行", "学术")

    val chainRoles = listOf(
        "elite" to "精英主链",
        "normal" to "普通任务链",
        "heir" to "储君继承链",
    )

    val guardModes = listOf(
        "off" to "关闭自动监考",
        "blacklist" to "黑名单拦截",
        "whitelist" to "白名单严格模式",
    )

    val nodeTypes = listOf(
        "passive" to "被动国策",
        "semi_passive" to "半被动（锚定）",
        "active" to "主动国策",
        "group" to "容错国策组",
        "watertight" to "水密隔舱",
    )

    val ruleKinds = listOf(
        "none" to "纯手动打卡",
        "time_window_ban" to "时段禁令",
        "post_unlock_ban" to "醒后禁令",
        "daily_category_cap" to "每日时长上限",
    )

    val categories = listOf(
        "game" to "游戏",
        "media" to "影音",
        "social" to "社交",
        "browser" to "浏览器",
        "life" to "生活",
        "dev" to "开发",
        "study" to "学习",
        "docs" to "文档",
        "design" to "设计",
        "other" to "其他",
    )

    val nodeColors = listOf(
        "#4F8CFF",
        "#2E9E6E",
        "#E68A00",
        "#D64550",
        "#8B5CF6",
        "#0097A7",
        "#E05A9F",
    )

    fun categoryLabel(key: String): String =
        categories.firstOrNull { it.first.equals(key, ignoreCase = true) }?.second ?: key

    fun ctdpPresets(): List<CtdpChainPreset> = listOf(
        CtdpChainPreset(
            label = "深度主链 45m",
            chain = CtdpChain(
                name = "深度专注主链",
                icon = "⚔️",
                unitType = "突击",
                role = "elite",
                sacredSeat = "坐上书桌椅，深呼吸 3 次并收起手机",
                durationMinutes = 45,
                probeMinutes = 5,
                bookingSignal = "打一个响指",
                bookingDelayMinutes = 15,
                focusGuard = CtdpFocusGuard("blacklist", listOf("game", "media", "social"), emptyList(), 15),
            ),
        ),
        CtdpChainPreset(
            label = "储君链 30m",
            chain = CtdpChain(
                name = "轻量维护储君链",
                icon = "👑",
                unitType = "指挥",
                role = "heir",
                sacredSeat = "打开今日清单，整理最关键一件事",
                durationMinutes = 30,
                probeMinutes = 5,
                bookingSignal = "喝一口温水",
                bookingDelayMinutes = 10,
                focusGuard = CtdpFocusGuard("blacklist", listOf("game", "media"), emptyList(), 20),
            ),
        ),
    )

    fun rsipPresets(): List<RsipNodePreset> = listOf(
        RsipNodePreset(
            label = "先发制人（醒后30m）",
            node = RsipNode(
                title = "先发制人",
                description = "早晨首次解锁后 30 分钟内不打开游戏与娱乐影音",
                nodeType = "passive",
                colorHex = "#4F8CFF",
                rule = RsipAutomationRule(
                    kind = "post_unlock_ban",
                    enabled = true,
                    postUnlockMinutes = 30,
                    categories = listOf("game", "media"),
                    graceSeconds = 30,
                ),
            ),
        ),
        RsipNodePreset(
            label = "电子宵禁（23:30–07:00）",
            node = RsipNode(
                title = "电子宵禁",
                description = "23:30 至次日 07:00 禁止打开游戏与影音，保护睡眠",
                nodeType = "passive",
                colorHex = "#8B5CF6",
                rule = RsipAutomationRule(
                    kind = "time_window_ban",
                    enabled = true,
                    startMinute = 23 * 60 + 30,
                    endMinute = 7 * 60,
                    categories = listOf("game", "media"),
                    graceSeconds = 30,
                ),
            ),
        ),
    )

    fun formatHierarchy(nodeCount: Int): String {
        if (nodeCount <= 0) return "#0"
        var n = nodeCount
        val l4 = n / 27
        n %= 27
        val l3 = n / 9
        n %= 9
        val l2 = n / 3
        val l1 = n % 3
        val parts = buildList {
            if (l4 > 0) add("####×$l4")
            if (l3 > 0) add("###×$l3")
            if (l2 > 0) add("##×$l2")
            if (l1 > 0) add("#×$l1")
        }
        return "#$nodeCount (${parts.joinToString(" · ")})"
    }

    fun internalizationLevel(totalDays: Int): Int = when {
        totalDays >= 60 -> 5
        totalDays >= 35 -> 4
        totalDays >= 21 -> 3
        totalDays >= 10 -> 2
        totalDays >= 3 -> 1
        else -> 0
    }

    fun formatMinuteOfDay(minute: Int): String {
        val norm = ((minute % 1440) + 1440) % 1440
        return "%02d:%02d".format(norm / 60, norm % 60)
    }

    fun parseMinuteOfDay(text: String): Int? {
        val parts = text.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun formatDuration(seconds: Long): String {
        if (seconds < 60) return "${seconds}s"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }
}

private fun shortId(len: Int = 8): String =
    UUID.randomUUID().toString().replace("-", "").take(len)

// ==================== JSON 序列化（与 Windows System.Text.Json 100% 互通） ====================

fun CtdpState.toJson(): JSONObject = JSONObject().apply {
    put("version", version)
    put("syncRevision", syncRevision)
    put("updatedAt", updatedAt)
    put("syncToRoomStatus", syncToRoomStatus)
    put("statusTemplateFocus", statusTemplateFocus)
    put("statusTemplateBooking", statusTemplateBooking)
    put("chains", JSONArray().apply { chains.forEach { put(it.toJson()) } })
    if (activeSession != null) {
        put(
            "activeSession",
            JSONObject()
                .put("chainId", activeSession.chainId)
                .put("phase", activeSession.phase)
                .put("startedAt", activeSession.startedAt)
                .put("durationMinutes", activeSession.durationMinutes),
        )
    } else {
        put("activeSession", JSONObject.NULL)
    }
    put(
        "logs",
        JSONArray().apply {
            logs.take(120).forEach { log ->
                put(
                    JSONObject()
                        .put("timestamp", log.timestamp)
                        .put("chainId", log.chainId)
                        .put("chainName", log.chainName)
                        .put("eventType", log.eventType)
                        .put("detail", log.detail),
                )
            }
        },
    )
}

private fun CtdpChain.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("icon", icon)
    put("unitType", unitType)
    put("role", role)
    put("sacredSeat", sacredSeat)
    put("durationMinutes", durationMinutes)
    put("allowProbeMode", allowProbeMode)
    put("probeMinutes", probeMinutes)
    put("bookingEnabled", bookingEnabled)
    put("bookingSignal", bookingSignal)
    put("bookingDelayMinutes", bookingDelayMinutes)
    put("nodeCount", nodeCount)
    put("auxNodeCount", auxNodeCount)
    put("bestNodeCount", bestNodeCount)
    put(
        "focusGuard",
        JSONObject()
            .put("mode", focusGuard.mode)
            .put("categories", JSONArray(focusGuard.categories))
            .put("appKeywords", JSONArray(focusGuard.appKeywords))
            .put("graceSeconds", focusGuard.graceSeconds),
    )
    put(
        "precedents",
        JSONArray().apply {
            precedents.forEach { p ->
                put(
                    JSONObject()
                        .put("id", p.id)
                        .put("ruleText", p.ruleText)
                        .put("allowedAppId", p.allowedAppId ?: JSONObject.NULL)
                        .put("createdAt", p.createdAt),
                )
            }
        },
    )
}

fun parseCtdpState(json: JSONObject): CtdpState {
    val chainsArr = json.optJSONArray("chains") ?: JSONArray()
    val chains = buildList {
        for (i in 0 until chainsArr.length()) {
            val obj = chainsArr.optJSONObject(i) ?: continue
            val guardObj = obj.optJSONObject("focusGuard") ?: JSONObject()
            val precArr = obj.optJSONArray("precedents") ?: JSONArray()
            val precs = buildList {
                for (j in 0 until precArr.length()) {
                    val p = precArr.optJSONObject(j) ?: continue
                    val appId = p.optString("allowedAppId", "").takeUnless { it.isBlank() || it == "null" }
                    add(
                        CtdpPrecedent(
                            id = p.optString("id").ifBlank { shortId() },
                            ruleText = p.optString("ruleText"),
                            allowedAppId = appId,
                            createdAt = p.optLong("createdAt", System.currentTimeMillis()),
                        ),
                    )
                }
            }
            add(
                CtdpChain(
                    id = obj.optString("id").ifBlank { shortId(10) },
                    name = obj.optString("name", "未命名任务链"),
                    icon = obj.optString("icon", "⛓️").ifBlank { "⛓️" },
                    unitType = obj.optString("unitType", "突击").ifBlank { "突击" },
                    role = obj.optString("role", "normal"),
                    sacredSeat = obj.optString("sacredSeat"),
                    durationMinutes = obj.optInt("durationMinutes", 45).coerceIn(1, 360),
                    allowProbeMode = obj.optBoolean("allowProbeMode", true),
                    probeMinutes = obj.optInt("probeMinutes", 5).coerceIn(1, 30),
                    bookingEnabled = obj.optBoolean("bookingEnabled", true),
                    bookingSignal = obj.optString("bookingSignal", "打一个响指"),
                    bookingDelayMinutes = obj.optInt("bookingDelayMinutes", 15).coerceIn(1, 60),
                    nodeCount = obj.optInt("nodeCount", 0).coerceAtLeast(0),
                    auxNodeCount = obj.optInt("auxNodeCount", 0).coerceAtLeast(0),
                    bestNodeCount = obj.optInt("bestNodeCount", 0).coerceAtLeast(0),
                    focusGuard = CtdpFocusGuard(
                        mode = guardObj.optString("mode", "blacklist"),
                        categories = guardObj.optJSONArray("categories").toStringList(),
                        appKeywords = guardObj.optJSONArray("appKeywords").toStringList(),
                        graceSeconds = guardObj.optInt("graceSeconds", 15).coerceIn(3, 300),
                    ),
                    precedents = precs,
                ),
            )
        }
    }

    val activeObj = json.optJSONObject("activeSession")
    val active = activeObj?.let {
        val cid = it.optString("chainId")
        if (cid.isBlank() || chains.none { c -> c.id == cid }) null
        else CtdpActiveSession(
            chainId = cid,
            phase = it.optString("phase", "focus"),
            startedAt = it.optLong("startedAt", System.currentTimeMillis()),
            durationMinutes = it.optInt("durationMinutes", 45).coerceIn(1, 360),
        )
    }

    val logsArr = json.optJSONArray("logs") ?: JSONArray()
    val logs = buildList {
        for (i in 0 until logsArr.length()) {
            val l = logsArr.optJSONObject(i) ?: continue
            add(
                CtdpLogEntry(
                    timestamp = l.optLong("timestamp", 0L),
                    chainId = l.optString("chainId"),
                    chainName = l.optString("chainName"),
                    eventType = l.optString("eventType"),
                    detail = l.optString("detail"),
                ),
            )
        }
    }

    return CtdpState(
        version = json.optInt("version", 1),
        syncRevision = json.optLong("syncRevision", 0L),
        updatedAt = json.optLong("updatedAt", 0L),
        syncToRoomStatus = json.optBoolean("syncToRoomStatus", true),
        statusTemplateFocus = json.optString("statusTemplateFocus", "⛓️ {chain} #{node} {remaining}")
            .ifBlank { "⛓️ {chain} #{node} {remaining}" },
        statusTemplateBooking = json.optString("statusTemplateBooking", "⏳ 预约 {chain} {remaining}")
            .ifBlank { "⏳ 预约 {chain} {remaining}" },
        chains = chains,
        activeSession = active,
        logs = logs,
    )
}

fun RsipState.toJson(): JSONObject = JSONObject().apply {
    put("version", version)
    put("syncRevision", syncRevision)
    put("updatedAt", updatedAt)
    put("syncToRoomStatus", syncToRoomStatus)
    put("statusTemplate", statusTemplate)
    put("strictDailyOneLimit", strictDailyOneLimit)
    put("lastAddedDate", lastAddedDate)
    put("stableDays", stableDays)
    put("lastSettledDate", lastSettledDate)
    put(
        "watertight",
        JSONObject()
            .put("active", watertight.active)
            .put("reason", watertight.reason)
            .put("startedAt", watertight.startedAt),
    )
    put("nodes", JSONArray().apply { nodes.forEach { put(it.toJson()) } })
    put(
        "internalization",
        JSONObject().apply {
            internalization.forEach { (k, v) -> put(k, v) }
        },
    )
    put(
        "pendingViolations",
        JSONArray().apply {
            pendingViolations.take(30).forEach { v ->
                put(
                    JSONObject()
                        .put("nodeId", v.nodeId)
                        .put("nodeTitle", v.nodeTitle)
                        .put("date", v.date)
                        .put("reason", v.reason)
                        .put("observedSeconds", v.observedSeconds)
                        .put("detectedAt", v.detectedAt)
                        .put("dismissed", v.dismissed),
                )
            }
        },
    )
    put(
        "collapseLogs",
        JSONArray().apply {
            collapseLogs.take(80).forEach { c ->
                put(
                    JSONObject()
                        .put("timestamp", c.timestamp)
                        .put("triggerNodeTitle", c.triggerNodeTitle)
                        .put("reason", c.reason)
                        .put("removedTitles", JSONArray(c.removedTitles))
                        .put("absorbedByFaultTolerance", c.absorbedByFaultTolerance),
                )
            }
        },
    )
}

private fun RsipNode.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("parentId", parentId ?: JSONObject.NULL)
    put("title", title)
    put("description", description)
    put("nodeType", nodeType)
    put("anchorTrigger", anchorTrigger)
    put("colorHex", colorHex)
    put("faultTolerance", faultTolerance)
    put("faultUsed", faultUsed)
    put("createdDate", createdDate)
    put("consecutiveDays", consecutiveDays)
    put(
        "rule",
        JSONObject()
            .put("kind", rule.kind)
            .put("enabled", rule.enabled)
            .put("startMinute", rule.startMinute)
            .put("endMinute", rule.endMinute)
            .put("postUnlockMinutes", rule.postUnlockMinutes)
            .put("wakeWindowStartMinute", rule.wakeWindowStartMinute)
            .put("minSleepGapMinutes", rule.minSleepGapMinutes)
            .put("dailyCapMinutes", rule.dailyCapMinutes)
            .put("categories", JSONArray(rule.categories))
            .put("appKeywords", JSONArray(rule.appKeywords))
            .put("graceSeconds", rule.graceSeconds),
    )
}

fun parseRsipState(json: JSONObject): RsipState {
    val wtObj = json.optJSONObject("watertight") ?: JSONObject()
    val nodesArr = json.optJSONArray("nodes") ?: JSONArray()
    val nodes = buildList {
        for (i in 0 until nodesArr.length()) {
            val obj = nodesArr.optJSONObject(i) ?: continue
            val ruleObj = obj.optJSONObject("rule") ?: JSONObject()
            val parentId = obj.optString("parentId", "").takeUnless { it.isBlank() || it == "null" }
            add(
                RsipNode(
                    id = obj.optString("id").ifBlank { shortId(10) },
                    parentId = parentId,
                    title = obj.optString("title", "未命名国策"),
                    description = obj.optString("description"),
                    nodeType = obj.optString("nodeType", "passive"),
                    anchorTrigger = obj.optString("anchorTrigger"),
                    colorHex = obj.optString("colorHex", "#4F8CFF").ifBlank { "#4F8CFF" },
                    faultTolerance = obj.optInt("faultTolerance", 0).coerceIn(0, 10),
                    faultUsed = obj.optInt("faultUsed", 0).coerceAtLeast(0),
                    createdDate = obj.optString("createdDate"),
                    consecutiveDays = obj.optInt("consecutiveDays", 0).coerceAtLeast(0),
                    rule = RsipAutomationRule(
                        kind = ruleObj.optString("kind", "none"),
                        enabled = ruleObj.optBoolean("enabled", false),
                        startMinute = ruleObj.optInt("startMinute", 23 * 60 + 30),
                        endMinute = ruleObj.optInt("endMinute", 7 * 60),
                        postUnlockMinutes = ruleObj.optInt("postUnlockMinutes", 30).coerceIn(1, 240),
                        wakeWindowStartMinute = ruleObj.optInt("wakeWindowStartMinute", 4 * 60).coerceIn(0, 12 * 60),
                        minSleepGapMinutes = ruleObj.optInt("minSleepGapMinutes", 180).coerceIn(30, 600),
                        dailyCapMinutes = ruleObj.optInt("dailyCapMinutes", 45).coerceIn(1, 720),
                        categories = ruleObj.optJSONArray("categories").toStringList(),
                        appKeywords = ruleObj.optJSONArray("appKeywords").toStringList(),
                        graceSeconds = ruleObj.optInt("graceSeconds", 30).coerceIn(0, 600),
                    ),
                ),
            )
        }
    }

    val internObj = json.optJSONObject("internalization") ?: JSONObject()
    val intern = buildMap {
        val keys = internObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            put(k, internObj.optInt(k, 0))
        }
    }

    val alertsArr = json.optJSONArray("pendingViolations") ?: JSONArray()
    val alerts = buildList {
        for (i in 0 until alertsArr.length()) {
            val v = alertsArr.optJSONObject(i) ?: continue
            add(
                RsipViolationAlert(
                    nodeId = v.optString("nodeId"),
                    nodeTitle = v.optString("nodeTitle"),
                    date = v.optString("date"),
                    reason = v.optString("reason"),
                    observedSeconds = v.optLong("observedSeconds", 0L),
                    detectedAt = v.optLong("detectedAt", 0L),
                    dismissed = v.optBoolean("dismissed", false),
                ),
            )
        }
    }

    val logsArr = json.optJSONArray("collapseLogs") ?: JSONArray()
    val logs = buildList {
        for (i in 0 until logsArr.length()) {
            val c = logsArr.optJSONObject(i) ?: continue
            add(
                RsipCollapseLog(
                    timestamp = c.optLong("timestamp", 0L),
                    triggerNodeTitle = c.optString("triggerNodeTitle"),
                    reason = c.optString("reason"),
                    removedTitles = c.optJSONArray("removedTitles").toStringList(),
                    absorbedByFaultTolerance = c.optBoolean("absorbedByFaultTolerance", false),
                ),
            )
        }
    }

    return RsipState(
        version = json.optInt("version", 1),
        syncRevision = json.optLong("syncRevision", 0L),
        updatedAt = json.optLong("updatedAt", 0L),
        syncToRoomStatus = json.optBoolean("syncToRoomStatus", true),
        statusTemplate = json.optString("statusTemplate", "🌳 国策 {nodes} 节点 · 稳态 {days} 天")
            .ifBlank { "🌳 国策 {nodes} 节点 · 稳态 {days} 天" },
        strictDailyOneLimit = json.optBoolean("strictDailyOneLimit", true),
        lastAddedDate = json.optString("lastAddedDate"),
        stableDays = json.optInt("stableDays", 0).coerceAtLeast(0),
        lastSettledDate = json.optString("lastSettledDate"),
        watertight = RsipWatertightState(
            active = wtObj.optBoolean("active", false),
            reason = wtObj.optString("reason"),
            startedAt = wtObj.optLong("startedAt", 0L),
        ),
        nodes = nodes,
        internalization = intern,
        pendingViolations = alerts,
        collapseLogs = logs,
    )
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (i in 0 until length()) {
            val v = optString(i).trim()
            if (v.isNotBlank()) add(v)
        }
    }
}
