package com.ninemroom.app.feature.discipline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninemroom.app.NineRoomApplication
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.ui.glassCardBorder
import com.ninemroom.app.ui.glassCardColors
import com.ninemroom.app.data.CtdpChain
import com.ninemroom.app.data.CtdpFocusGuard
import com.ninemroom.app.data.CtdpState
import com.ninemroom.app.data.DisciplineCatalog
import com.ninemroom.app.data.DisciplineStore
import com.ninemroom.app.data.RsipAutomationRule
import com.ninemroom.app.data.RsipNode
import com.ninemroom.app.data.RsipRuleEvaluation
import com.ninemroom.app.data.RsipState
import com.ninemroom.app.data.SyncApi
import com.ninemroom.app.data.renderStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisciplineScreen(
    serverUrl: String,
    onStatusChanged: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as NineRoomApplication
    val store = app.disciplineStore
    val settings = remember { AppSettings(context) }
    val syncApi = remember { SyncApi() }
    val scope = rememberCoroutineScope()

    val ctdp by store.ctdp.collectAsStateWithLifecycle()
    val rsip by store.rsip.collectAsStateWithLifecycle()
    val evaluations by store.evaluations.collectAsStateWithLifecycle()
    val autoVerdict by store.pendingVerdict.collectAsStateWithLifecycle()

    var section by rememberSaveable { mutableStateOf("ctdp") } // ctdp | rsip | sync
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var syncing by remember { mutableStateOf(false) }

    // 弹窗状态
    var editingChain by remember { mutableStateOf<CtdpChain?>(null) }
    var manualVerdictChain by remember { mutableStateOf<CtdpChain?>(null) }
    var editingNode by remember { mutableStateOf<Pair<RsipNode, Boolean>?>(null) } // node, isNew
    var pruneTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // nodeId, defaultReason
    var showGuide by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showFirstRunGuide by rememberSaveable { mutableStateOf(!settings.disciplineGuideDismissed) }
    var firstRunPage by rememberSaveable { mutableStateOf(0) }
    var firstRunDontShowAgain by rememberSaveable { mutableStateOf(true) }
    var rsipTheme by remember { mutableStateOf(settings.rsipTheme) }

    val pendingPruneIds = remember(pruneTarget, rsip.nodes) {
        val targetId = pruneTarget?.first ?: return@remember emptySet<String>()
        store.previewCascadeDelete(targetId).map { it.id }.toSet()
    }

    LaunchedEffect(ctdp.activeSession) {
        while (ctdp.activeSession != null) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    LaunchedEffect(Unit) {
        app.roomController.evaluateDisciplineNow()
    }

    fun triggerSync() {
        val key = settings.syncKey.trim()
        if (key.isBlank() || serverUrl.isBlank()) {
            onMessage("请先在「统计」页绑定同步码并连接服务器")
            return
        }
        val syncCtdp = settings.syncCtdpEnabled
        val syncRsip = settings.syncRsipEnabled
        if (!syncCtdp && !syncRsip) {
            onMessage("已在「统计」页关闭任务链与国策树同步")
            return
        }
        scope.launch {
            syncing = true
            runCatching {
                store.syncWithServer(
                    syncApi,
                    serverUrl,
                    key,
                    settings.clientId,
                    syncCtdp = syncCtdp,
                    syncRsip = syncRsip,
                )
            }.onSuccess {
                onStatusChanged()
                val msg = when {
                    syncCtdp && syncRsip -> "CTDP 与 RSIP 已完成双向同步"
                    syncCtdp -> "CTDP 任务链已完成双向同步"
                    else -> "RSIP 国策树已完成双向同步"
                }
                onMessage(msg)
            }.onFailure { err ->
                onMessage("同步失败：${err.message}")
            }
            syncing = false
        }
    }

    val hasSyncKey = remember(settings.syncKey) { settings.syncKey.isNotBlank() }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = section == "ctdp",
                    onClick = { section = "ctdp" },
                    leadingIcon = {
                        Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("任务链") },
                )
                FilterChip(
                    selected = section == "rsip",
                    onClick = { section = "rsip" },
                    leadingIcon = {
                        Icon(Icons.Outlined.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("国策树") },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (hasSyncKey) Color(0xFF2E9E6E) else MaterialTheme.colorScheme.outline),
                )
                TextButton(
                    onClick = { showHistory = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("复盘", fontSize = 12.sp)
                }
                TextButton(
                    onClick = { showGuide = true },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("图解", fontSize = 12.sp)
                }
            }
        }

        when (section) {
            "ctdp" -> CtdpTab(
                store = store,
                state = ctdp,
                nowMs = nowMs,
                autoVerdict = autoVerdict,
                onStatusChanged = onStatusChanged,
                onMessage = onMessage,
                onEditChain = { editingChain = it },
                onOpenVerdict = { manualVerdictChain = it },
            )

            else -> RsipTab(
                store = store,
                state = rsip,
                evaluations = evaluations,
                rsipTheme = rsipTheme,
                pendingPruneIds = pendingPruneIds,
                onStatusChanged = onStatusChanged,
                onMessage = onMessage,
                onCreateOrEditNode = { node, isNew -> editingNode = node to isNew },
                onRequestPrune = { id, reason -> pruneTarget = id to reason },
            )
        }
    }

    // ==================== 首次进入自律页 2 页简洁教程 ====================
    if (showFirstRunGuide) {
        AlertDialog(
            onDismissRequest = {
                showFirstRunGuide = false
                if (firstRunDontShowAgain) settings.disciplineGuideDismissed = true
            },
            title = {
                Text(
                    if (firstRunPage == 0) "自律引擎：CTDP 任务链" else "自律引擎：RSIP 国策树",
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (firstRunPage == 0) {
                        Text(
                            "CTDP 通过「预约启动 + 连续链条」降低开始门槛。",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "1. 先设定一个简单的启动仪式（如戴上耳机）与单节时长。\n" +
                                "2. 每次完成专注节次，链编号递增；若中途遇例外情况，需裁决「写为判例」或「清零断链」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            "RSIP 将长期作息与约束组织为树状节点，逐日稳态成长。",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "1. 每次只新增少量核心规则作为根节点，稳定后再向下扩展子国策。\n" +
                                "2. 违约时执行连坐剪枝，受影响子树将同步标红移除，已累计的内化等级永久保留。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { firstRunDontShowAgain = !firstRunDontShowAgain },
                    ) {
                        Checkbox(
                            checked = firstRunDontShowAgain,
                            onCheckedChange = { firstRunDontShowAgain = it },
                        )
                        Text("不再提示（之后可点右上角「图解」查看）", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                if (firstRunPage == 0) {
                    Button(onClick = { firstRunPage = 1 }) { Text("下一页 (1/2)") }
                } else {
                    Button(
                        onClick = {
                            showFirstRunGuide = false
                            if (firstRunDontShowAgain) settings.disciplineGuideDismissed = true
                        },
                    ) { Text("开始使用") }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showFirstRunGuide = false
                        if (firstRunDontShowAgain) settings.disciplineGuideDismissed = true
                    },
                ) { Text("跳过") }
            },
        )
    }

    // ==================== CTDP & RSIP 历史复盘面板 ====================
    if (showHistory) {
        DisciplineHistoryDialog(
            ctdp = ctdp,
            rsip = rsip,
            onDismiss = { showHistory = false },
        )
    }

    // ==================== CTDP & RSIP 交互原理图解 ====================
    if (showGuide) {
        DisciplineGuideDialog(onDismiss = { showGuide = false })
    }

    // ==================== CTDP 编辑器弹窗 ====================
    editingChain?.let { target ->
        ChainEditorDialog(
            initial = target,
            onDismiss = { editingChain = null },
            onSave = { saved ->
                store.saveChain(saved)
                editingChain = null
                onStatusChanged()
                onMessage("已保存任务链「${saved.name}」")
            },
        )
    }

    // ==================== CTDP「下必为例」裁决弹窗 ====================
    val verdictChain = manualVerdictChain ?: autoVerdict?.let { ev ->
        ctdp.chains.firstOrNull { it.id == ev.chainId }
    }
    if (verdictChain != null) {
        val defaultDetail = autoVerdict?.let {
            "专注期间切入「${it.appName}」（${DisciplineCatalog.categoryLabel(it.category)}）已达 ${it.exceededSeconds} 秒"
        } ?: "手动发起「下必为例」二元裁决"
        val defaultRule = autoVerdict?.let { "专注期间允许临时使用 ${it.appName}" } ?: ""
        val defaultAppId = autoVerdict?.appId ?: ""
        VerdictDialog(
            chain = verdictChain,
            allChains = ctdp.chains,
            detail = defaultDetail,
            defaultRule = defaultRule,
            defaultAppId = defaultAppId,
            onDismiss = {
                manualVerdictChain = null
                store.dismissPendingVerdict()
            },
            onAllowPrecedent = { ruleText, appId ->
                val (_, msg) = store.verdictAllowPrecedent(verdictChain.id, ruleText, appId)
                manualVerdictChain = null
                onMessage(msg)
            },
            onBreakChain = { heirId ->
                val (_, msg) = store.verdictBreakChain(verdictChain.id, heirId, defaultDetail)
                manualVerdictChain = null
                onStatusChanged()
                onMessage(msg)
            },
        )
    }

    // ==================== RSIP 国策编辑器弹窗 ====================
    editingNode?.let { (node, isNew) ->
        var dialogError by remember(node, isNew) { mutableStateOf("") }
        RsipNodeEditorDialog(
            initial = node,
            isNew = isNew,
            existingNodes = rsip.nodes,
            errorText = dialogError,
            onDismiss = { editingNode = null },
            onSave = { saved ->
                val (ok, msg) = if (isNew) store.addNode(saved) else store.updateNode(saved)
                if (ok) {
                    editingNode = null
                    app.roomController.evaluateDisciplineNow()
                    onStatusChanged()
                    onMessage(msg)
                } else {
                    dialogError = msg
                }
            },
        )
    }

    // ==================== RSIP 栈式连坐剪枝确认弹窗 ====================
    pruneTarget?.let { (nodeId, defaultReason) ->
        val affected = remember(nodeId, rsip.nodes) { store.previewCascadeDelete(nodeId) }
        var reason by remember(nodeId) { mutableStateOf(defaultReason.ifBlank { "未能遵守该国策约定" }) }
        AlertDialog(
            onDismissRequest = { pruneTarget = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.ContentCut, contentDescription = null, tint = Color(0xFFD64550))
                    Text("连坐剪枝确认")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (affected.size > 1) {
                            "将移除「${affected.first().title}」及其下属 ${affected.size - 1} 个子节点（内化进度永久保留）："
                        } else {
                            "将移除国策「${affected.firstOrNull()?.title.orEmpty()}」（内化进度永久保留）："
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    affected.forEach { n ->
                        Text("• ${n.title}（已坚持 ${n.consecutiveDays} 天）", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("违约复盘备注") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val (_, msg) = store.reportViolation(nodeId, reason)
                        pruneTarget = null
                        app.roomController.evaluateDisciplineNow()
                        onStatusChanged()
                        onMessage(msg)
                    },
                ) { Text("确认剪枝") }
            },
            dismissButton = {
                TextButton(onClick = { pruneTarget = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CtdpTab(
    store: DisciplineStore,
    state: CtdpState,
    nowMs: Long,
    autoVerdict: com.ninemroom.app.data.CtdpViolationEvent?,
    onStatusChanged: () -> Unit,
    onMessage: (String) -> Unit,
    onEditChain: (CtdpChain) -> Unit,
    onOpenVerdict: (CtdpChain) -> Unit,
) {
    val active = state.activeSession
    val activeChain = active?.let { s -> state.chains.firstOrNull { it.id == s.chainId } }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (active != null && activeChain != null) {
            item {
                val totalSec = (active.durationMinutes * 60).coerceAtLeast(1)
                val elapsedSec = ((nowMs - active.startedAt) / 1000L).coerceAtLeast(0L).toInt()
                val remSec = (totalSec - elapsedSec).coerceAtLeast(0)
                val progress = (elapsedSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f)
                val phaseLabel = when (active.phase) {
                    "booking" -> "预约缓冲中 · ${activeChain.bookingSignal}"
                    "probe" -> "侦查试探中（可转正为主链，也可直接结束试探）"
                    else -> "${activeChain.unitType} · 神圣座位专注中"
                }
                val phaseIcon = when (active.phase) {
                    "booking" -> Icons.Outlined.HourglassEmpty
                    "probe" -> Icons.Outlined.Explore
                    else -> Icons.Outlined.Bolt
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(phaseIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(phaseLabel, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                activeChain.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "%02d:%02d".format(remSec / 60, remSec % 60),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (activeChain.sacredSeat.isNotBlank()) {
                            Text("神圣座位：${activeChain.sacredSeat}", style = MaterialTheme.typography.bodySmall)
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            when (active.phase) {
                                "booking" -> Button(
                                    onClick = {
                                        val (_, m) = store.completeActiveUnit()
                                        onStatusChanged()
                                        onMessage(m)
                                    },
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("立即落座开始")
                                }

                                "probe" -> {
                                    Button(
                                        onClick = {
                                            val (_, m) = store.promoteProbe()
                                            onStatusChanged()
                                            onMessage(m)
                                        },
                                    ) { Text("转正为主链") }
                                    FilledTonalButton(
                                        onClick = {
                                            val (_, m) = store.exitProbeGuiltFree()
                                            onStatusChanged()
                                            onMessage(m)
                                        },
                                    ) { Text("结束试探（不计断链）") }
                                }

                                else -> {
                                    Button(
                                        onClick = {
                                            val (_, m) = store.completeActiveUnit()
                                            onStatusChanged()
                                            onMessage(m)
                                        },
                                    ) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("完成本节")
                                    }
                                    OutlinedButton(onClick = { onOpenVerdict(activeChain) }) {
                                        Icon(Icons.Outlined.Balance, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("申请判例")
                                    }
                                }
                            }
                            TextButton(
                                onClick = {
                                    val m = store.cancelActiveSession()
                                    onStatusChanged()
                                    onMessage(m)
                                },
                            ) { Text("停止") }
                        }
                    }
                }
            }
        }

        if (autoVerdict != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.Balance, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("专注监考触发 · 下必为例", fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "切入「${autoVerdict.appName}」已达 ${autoVerdict.exceededSeconds}s",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Button(
                            onClick = {
                                state.chains.firstOrNull { it.id == autoVerdict.chainId }?.let(onOpenVerdict)
                            },
                        ) { Text("去裁决") }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("任务链", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Button(onClick = { onEditChain(CtdpChain(name = "")) }) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("新建任务链")
                }
            }
        }

        if (state.chains.isEmpty()) {
            item {
                var wizardRitual by rememberSaveable { mutableStateOf("戴上降噪耳机") }
                var customRitualMode by rememberSaveable { mutableStateOf(false) }
                var wizardDuration by rememberSaveable { mutableStateOf("45") }
                var customDurationMode by rememberSaveable { mutableStateOf(false) }
                val ritualPresets = listOf("戴上降噪耳机", "桌面放好水杯", "打开笔记软件")
                val durationPresets = listOf("25", "45", "60")

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("建立第一条任务链", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "暂无预设任务链。先选一个启动仪式与专注时长，两步即可开始。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("1. 神圣座位启动仪式", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ritualPresets.forEach { preset ->
                                FilterChip(
                                    selected = !customRitualMode && wizardRitual == preset,
                                    onClick = {
                                        customRitualMode = false
                                        wizardRitual = preset
                                    },
                                    label = { Text(preset, fontSize = 12.sp) },
                                )
                            }
                            FilterChip(
                                selected = customRitualMode,
                                onClick = { customRitualMode = true },
                                label = { Text("自定义", fontSize = 12.sp) },
                            )
                        }
                        if (customRitualMode) {
                            OutlinedTextField(
                                value = wizardRitual,
                                onValueChange = { wizardRitual = it },
                                label = { Text("自定义启动仪式") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text("2. 单节专注时长（分钟）", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            durationPresets.forEach { mins ->
                                FilterChip(
                                    selected = !customDurationMode && wizardDuration == mins,
                                    onClick = {
                                        customDurationMode = false
                                        wizardDuration = mins
                                    },
                                    label = { Text("${mins} 分钟", fontSize = 12.sp) },
                                )
                            }
                            FilterChip(
                                selected = customDurationMode,
                                onClick = { customDurationMode = true },
                                label = { Text("自定义", fontSize = 12.sp) },
                            )
                        }
                        if (customDurationMode) {
                            OutlinedTextField(
                                value = wizardDuration,
                                onValueChange = { wizardDuration = it.filter(Char::isDigit) },
                                label = { Text("自定义专注分钟数 (5-180)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val mins = wizardDuration.toIntOrNull()?.coerceIn(5, 180) ?: 45
                                    val ritual = wizardRitual.trim().ifBlank { "戴上降噪耳机" }
                                    val chain = CtdpChain(
                                        name = "核心专注主链",
                                        unitType = "专注",
                                        role = "elite",
                                        sacredSeat = ritual,
                                        durationMinutes = mins,
                                        allowProbeMode = true,
                                        probeMinutes = 5,
                                        bookingEnabled = true,
                                        bookingSignal = "设定 15 分钟预约",
                                        bookingDelayMinutes = 15,
                                        focusGuard = CtdpFocusGuard(
                                            mode = "blacklist",
                                            categories = listOf("game", "media", "social"),
                                            graceSeconds = 15,
                                        ),
                                    )
                                    store.saveChain(chain)
                                    onStatusChanged()
                                    onMessage("已建立「${chain.name}」($mins 分钟)")
                                },
                            ) { Text("创建并启用") }
                            OutlinedButton(onClick = { onEditChain(CtdpChain(name = "")) }) {
                                Text("高级配置")
                            }
                        }
                    }
                }
            }
        }

        items(state.chains, key = { it.id }) { chain ->
            val accent = when (chain.role) {
                "elite" -> Color(0xFF4F8CFF)
                "heir" -> Color(0xFFE68A00)
                else -> Color(0xFF2E9E6E)
            }
            val roleLabel = when (chain.role) {
                "elite" -> "精英主链"
                "heir" -> "储君链"
                else -> "普通链"
            }
            val roleIcon = when (chain.role) {
                "elite" -> Icons.Outlined.Bolt
                "heir" -> Icons.Outlined.WorkspacePremium
                else -> Icons.Outlined.TrackChanges
            }
            val guardDesc = when (chain.focusGuard.mode) {
                "blacklist" -> "黑名单：${chain.focusGuard.categories.joinToString("/") { DisciplineCatalog.categoryLabel(it) }}（宽限 ${chain.focusGuard.graceSeconds}s）"
                "whitelist" -> "白名单：仅允许 ${chain.focusGuard.categories.joinToString("/") { DisciplineCatalog.categoryLabel(it) }}"
                else -> "未开启自动监考"
            }

            Card(
                colors = glassCardColors(),
                border = glassCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.padding(14.dp)) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(110.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(roleIcon, contentDescription = null, modifier = Modifier.size(16.dp), tint = accent)
                                }
                                Text(
                                    chain.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                DisciplineCatalog.formatHierarchy(chain.nodeCount),
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            "${chain.unitType} · $roleLabel · 专注 ${chain.durationMinutes} 分 · 最高 #${chain.bestNodeCount} · 判例 ${chain.precedents.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (chain.sacredSeat.isNotBlank()) {
                            Text(
                                "神圣座位：${chain.sacredSeat}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            guardDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = {
                                    val (_, m) = store.startFocus(chain.id, isProbe = false)
                                    onStatusChanged()
                                    onMessage(m)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("开始专注", fontSize = 12.sp)
                            }
                            if (chain.bookingEnabled) {
                                FilledTonalButton(
                                    onClick = {
                                        val (_, m) = store.startBooking(chain.id)
                                        onStatusChanged()
                                        onMessage(m)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.HourglassEmpty, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("预约 ${chain.bookingDelayMinutes}m", fontSize = 12.sp)
                                }
                            }
                            if (chain.allowProbeMode) {
                                OutlinedButton(
                                    onClick = {
                                        val (_, m) = store.startFocus(chain.id, isProbe = true)
                                        onStatusChanged()
                                        onMessage(m)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.Explore, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("试探 ${chain.probeMinutes}m", fontSize = 12.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenVerdict(chain) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Outlined.Balance, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("裁决", fontSize = 12.sp)
                            }
                            TextButton(onClick = { onEditChain(chain) }) { Text("编辑", fontSize = 12.sp) }
                            TextButton(
                                onClick = {
                                    store.deleteChain(chain.id)
                                    onStatusChanged()
                                    onMessage("已删除「${chain.name}」")
                                },
                            ) { Text("删除", fontSize = 12.sp) }
                        }
                    }
                }
            }
        }

        val allPrecedents = state.chains.flatMap { c -> c.precedents.map { c to it } }
        if (allPrecedents.isNotEmpty()) {
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Balance, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("下必为例 · 判例法典", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
            }
            items(allPrecedents, key = { it.second.id }) { (chain, prec) ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prec.ruleText, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${chain.name} · ${prec.allowedAppId?.let { "放行 $it" } ?: "人工判例"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { store.removePrecedent(chain.id, prec.id) }) { Text("撤销") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RsipTab(
    store: DisciplineStore,
    state: RsipState,
    evaluations: Map<String, RsipRuleEvaluation>,
    rsipTheme: String,
    pendingPruneIds: Set<String>,
    onStatusChanged: () -> Unit,
    onMessage: (String) -> Unit,
    onCreateOrEditNode: (RsipNode, Boolean) -> Unit,
    onRequestPrune: (String, String) -> Unit,
) {
    val ordered = remember(state.nodes, state.internalization) { store.orderedTree(state) }
    val canAddNodeToday = remember(state.strictDailyOneLimit, state.lastAddedDate, state.nodes.size) {
        store.canAddNodeToday()
    }
    val maxDepth = ordered.maxOfOrNull { it.depth + 1 } ?: 0
    val activeAlerts = state.pendingViolations.filterNot { it.dismissed }
    var wtReason by remember(state.watertight.reason) { mutableStateOf(state.watertight.reason) }
    var viewMode by rememberSaveable { mutableStateOf("tree") } // tree | list
    var zoom by rememberSaveable { mutableStateOf(1.0f) }
    var selectedNodeId by rememberSaveable { mutableStateOf("") }

    val effectiveSelectedId = remember(selectedNodeId, ordered) {
        if (ordered.any { it.node.id == selectedNodeId }) selectedNodeId
        else ordered.firstOrNull()?.node?.id.orEmpty()
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = glassCardColors(),
                border = glassCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "国策 ${state.nodes.size}  深度 $maxDepth  稳态 ${state.stableDays} 天",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    val (_, msg) = store.settleToday()
                                    onStatusChanged()
                                    onMessage(msg)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            ) {
                                Icon(Icons.Outlined.EventAvailable, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("结算", fontSize = 12.sp)
                            }
                            Button(
                                enabled = canAddNodeToday,
                                onClick = { onCreateOrEditNode(RsipNode(), true) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(if (canAddNodeToday) "新增" else "今日已增", fontSize = 12.sp)
                            }
                        }
                    }

                    if (!canAddNodeToday) {
                        Text(
                            "今日已新增 1 条国策（已开启每日限增 1 项，明日可继续新增）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("每日限增 1 项", style = MaterialTheme.typography.labelMedium)
                            Switch(
                                checked = state.strictDailyOneLimit,
                                onCheckedChange = {
                                    store.updateRsipPreferences(state.syncToRoomStatus, state.statusTemplate, it)
                                },
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text("水密隔舱", style = MaterialTheme.typography.labelMedium)
                            Switch(
                                checked = state.watertight.active,
                                onCheckedChange = { active ->
                                    store.setWatertight(active, wtReason)
                                    onMessage(if (active) "水密隔舱已开启" else "水密隔舱已关闭")
                                },
                            )
                        }
                    }

                    if (state.watertight.active) {
                        OutlinedTextField(
                            value = wtReason,
                            onValueChange = {
                                wtReason = it
                                store.setWatertight(true, it)
                            },
                            placeholder = { Text("水密隔舱事由（生病/出差/DDL）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        items(activeAlerts, key = { "${it.nodeId}:${it.date}" }) { alert ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("自动规则触线：${alert.nodeTitle}", fontWeight = FontWeight.Bold)
                    }
                    Text(alert.reason, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onRequestPrune(alert.nodeId, alert.reason) }) { Text("处理违约") }
                        TextButton(onClick = { store.dismissAlert(alert.nodeId, alert.date) }) { Text("忽略今日") }
                    }
                }
            }
        }

        if (ordered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "国策树尚未建立，点上方「+ 新增」种下第一条根国策。",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = viewMode == "tree",
                            onClick = { viewMode = "tree" },
                            leadingIcon = {
                                Icon(Icons.Outlined.AccountTree, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("国策树图", fontSize = 12.sp) },
                        )
                        FilterChip(
                            selected = viewMode == "list",
                            onClick = { viewMode = "list" },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = { Text("列表", fontSize = 12.sp) },
                        )
                    }
                    if (viewMode == "tree") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OutlinedButton(
                                onClick = { zoom = (zoom - 0.15f).coerceIn(0.65f, 1.35f) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Icon(Icons.Outlined.Remove, contentDescription = "缩小", modifier = Modifier.size(14.dp)) }
                            Text("${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(
                                onClick = { zoom = (zoom + 0.15f).coerceIn(0.65f, 1.35f) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Icon(Icons.Outlined.Add, contentDescription = "放大", modifier = Modifier.size(14.dp)) }
                        }
                    }
                }
            }

            if (viewMode == "tree") {
                item {
                    RsipFocusTreeCanvas(
                        nodes = state.nodes,
                        ordered = ordered,
                        evaluations = evaluations,
                        selectedId = effectiveSelectedId,
                        rsipTheme = rsipTheme,
                        pendingPruneIds = pendingPruneIds,
                        zoom = zoom,
                        onSelect = { selectedNodeId = it },
                        onAddChild = { parent ->
                            if (canAddNodeToday) {
                                onCreateOrEditNode(RsipNode(parentId = parent.id, colorHex = parent.colorHex), true)
                            } else {
                                onMessage("今日已新增 1 条国策，明日可再建或先关闭每日限增")
                            }
                        },
                    )
                }

                val selectedRow = ordered.firstOrNull { it.node.id == effectiveSelectedId }
                if (selectedRow != null) {
                    item {
                        RsipSelectedInspectorCard(
                            row = selectedRow,
                            eval = evaluations[selectedRow.node.id],
                            canAddChild = canAddNodeToday,
                            onAddChild = {
                                onCreateOrEditNode(
                                    RsipNode(parentId = selectedRow.node.id, colorHex = selectedRow.node.colorHex),
                                    true,
                                )
                            },
                            onEdit = { onCreateOrEditNode(selectedRow.node, false) },
                            onPrune = { onRequestPrune(selectedRow.node.id, "") },
                        )
                    }
                }
            } else {
                items(ordered, key = { it.node.id }) { row ->
                    val n = row.node
                    val eval = evaluations[n.id]
                    val accent = parseHexColor(n.colorHex)
                    val statusColor = when (eval?.status) {
                        "violated" -> Color(0xFFD64550)
                        "warning" -> Color(0xFFE68A00)
                        "safe" -> Color(0xFF2E9E6E)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val typeLabel = DisciplineCatalog.nodeTypes.firstOrNull { it.first == n.nodeType }?.second ?: n.nodeType

                    Card(
                        colors = glassCardColors(),
                        border = glassCardBorder(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (row.depth * 16).coerceAtMost(80).dp),
                    ) {
                        Row(modifier = Modifier.padding(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(104.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "稳态 ${n.consecutiveDays} 天  内化 Lv.${row.internalizationLevel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent,
                                    )
                                }
                                Text(
                                    "$typeLabel${if (n.faultTolerance > 0) "  容错 ${(n.faultTolerance - n.faultUsed).coerceAtLeast(0)}/${n.faultTolerance}" else ""}${if (row.descendantCount > 0) "  连坐 ${row.descendantCount} 子节点" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (n.description.isNotBlank()) {
                                    Text(n.description, style = MaterialTheme.typography.bodySmall)
                                }
                                if (n.anchorTrigger.isNotBlank()) {
                                    Text("锚定：${n.anchorTrigger}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (eval != null && n.rule.enabled && n.rule.kind != "none") {
                                    Surface(
                                        color = statusColor.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            eval.summary,
                                            color = statusColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilledTonalButton(
                                        enabled = canAddNodeToday,
                                        onClick = { onCreateOrEditNode(RsipNode(parentId = n.id, colorHex = n.colorHex), true) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    ) { Text("+ 子国策", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = { onCreateOrEditNode(n, false) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    ) { Text("编辑", fontSize = 12.sp) }
                                    TextButton(onClick = { onRequestPrune(n.id, "") }) {
                                        Icon(Icons.Outlined.ContentCut, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("记录违约", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncTemplatesTab(
    store: DisciplineStore,
    ctdp: CtdpState,
    rsip: RsipState,
    hasSyncKey: Boolean,
    syncing: Boolean,
    onSyncNow: () -> Unit,
    onStatusChanged: () -> Unit,
    onMessage: (String) -> Unit,
) {
    var ctdpSync by remember(ctdp.syncToRoomStatus) { mutableStateOf(ctdp.syncToRoomStatus) }
    var ctdpFocusTpl by remember(ctdp.statusTemplateFocus) { mutableStateOf(ctdp.statusTemplateFocus) }
    var ctdpBookTpl by remember(ctdp.statusTemplateBooking) { mutableStateOf(ctdp.statusTemplateBooking) }
    var rsipSync by remember(rsip.syncToRoomStatus) { mutableStateOf(rsip.syncToRoomStatus) }
    var rsipTpl by remember(rsip.statusTemplate) { mutableStateOf(rsip.statusTemplate) }

    val ctdpPreview = remember(ctdpFocusTpl) {
        val sample = JSONObject().put(
            "blocks",
            JSONArray().put(
                JSONObject()
                    .put("type", "ctdp")
                    .put("template", ctdpFocusTpl.ifBlank { "⛓️ {chain} #{node} {remaining}" })
                    .put(
                        "data",
                        JSONObject()
                            .put("chainName", "深度专注主链")
                            .put("unitType", "突击")
                            .put("nodeCount", 12)
                            .put("phase", "focus")
                            .put("startedAt", System.currentTimeMillis() - 18 * 60_000L)
                            .put("durationMinutes", 45),
                    ),
            ),
        )
        renderStatus(sample)
    }

    val rsipPreview = remember(rsipTpl, rsip.nodes.size, rsip.stableDays) {
        val sample = JSONObject().put(
            "blocks",
            JSONArray().put(
                JSONObject()
                    .put("type", "rsip")
                    .put("template", rsipTpl.ifBlank { "🌳 国策 {nodes} 节点 · 稳态 {days} 天" })
                    .put(
                        "data",
                        JSONObject()
                            .put("activeNodes", maxOf(3, rsip.nodes.size))
                            .put("maxDepth", 2)
                            .put("stableDays", maxOf(7, rsip.stableDays))
                            .put("topNode", rsip.nodes.firstOrNull()?.title ?: "电子宵禁"),
                    ),
            ),
        )
        renderStatus(sample)
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                colors = glassCardColors(),
                border = glassCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("自习室状态块定制", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "占位符：{chain} {unit} {node} {remaining} {elapsed} | {nodes} {depth} {days} {top}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("同步 CTDP 任务链到自习室")
                        Switch(checked = ctdpSync, onCheckedChange = { ctdpSync = it })
                    }
                    OutlinedTextField(
                        value = ctdpFocusTpl,
                        onValueChange = { ctdpFocusTpl = it },
                        label = { Text("专注状态模板") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ctdpBookTpl,
                        onValueChange = { ctdpBookTpl = it },
                        label = { Text("预约状态模板") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("预览：$ctdpPreview", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("同步 RSIP 国策稳态到自习室")
                        Switch(checked = rsipSync, onCheckedChange = { rsipSync = it })
                    }
                    OutlinedTextField(
                        value = rsipTpl,
                        onValueChange = { rsipTpl = it },
                        label = { Text("国策状态模板") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("预览：$rsipPreview", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

                    Button(
                        onClick = {
                            store.updateCtdpSyncSettings(ctdpSync, ctdpFocusTpl, ctdpBookTpl)
                            store.updateRsipPreferences(rsipSync, rsipTpl, rsip.strictDailyOneLimit)
                            onStatusChanged()
                            onMessage("状态块模板已保存并生效")
                        },
                    ) { Text("保存模板配置") }
                }
            }
        }

        item {
            Card(
                colors = glassCardColors(),
                border = glassCardBorder(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("跨端 Sync Key 同步", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (hasSyncKey) "已绑定同步码，点击即可与 Windows 端同步全部 CTDP 任务链、判例法典与 RSIP 国策树。"
                        else "未绑定同步码，当前纯本机离线运行。可在「统计」页生成或粘贴同步码。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        enabled = hasSyncKey && !syncing,
                        onClick = onSyncNow,
                    ) { Text(if (syncing) "同步中…" else "立即双向同步") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChainEditorDialog(
    initial: CtdpChain,
    onDismiss: () -> Unit,
    onSave: (CtdpChain) -> Unit,
) {
    var icon by remember { mutableStateOf(initial.icon) }
    var name by remember { mutableStateOf(initial.name) }
    var unitType by remember { mutableStateOf(initial.unitType) }
    var role by remember { mutableStateOf(initial.role) }
    var sacredSeat by remember { mutableStateOf(initial.sacredSeat) }
    var duration by remember { mutableStateOf(initial.durationMinutes.toString()) }
    var allowProbe by remember { mutableStateOf(initial.allowProbeMode) }
    var probeMin by remember { mutableStateOf(initial.probeMinutes.toString()) }
    var bookingEnabled by remember { mutableStateOf(initial.bookingEnabled) }
    var bookingSignal by remember { mutableStateOf(initial.bookingSignal) }
    var bookingDelay by remember { mutableStateOf(initial.bookingDelayMinutes.toString()) }
    var guardMode by remember { mutableStateOf(initial.focusGuard.mode) }
    var guardCategories by remember { mutableStateOf(initial.focusGuard.categories.toSet()) }
    var guardKeywords by remember { mutableStateOf(initial.focusGuard.appKeywords.joinToString(", ")) }
    var guardGrace by remember { mutableStateOf(initial.focusGuard.graceSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isBlank()) "新建任务链" else "编辑任务链") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (initial.name.isBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DisciplineCatalog.ctdpPresets().forEach { p ->
                            OutlinedButton(
                                onClick = {
                                    icon = p.chain.icon
                                    name = p.chain.name
                                    unitType = p.chain.unitType
                                    role = p.chain.role
                                    sacredSeat = p.chain.sacredSeat
                                    duration = p.chain.durationMinutes.toString()
                                    bookingSignal = p.chain.bookingSignal
                                    bookingDelay = p.chain.bookingDelayMinutes.toString()
                                    guardMode = p.chain.focusGuard.mode
                                    guardCategories = p.chain.focusGuard.categories.toSet()
                                    guardGrace = p.chain.focusGuard.graceSeconds.toString()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("套用：${p.label}", fontSize = 11.sp) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = icon,
                        onValueChange = { icon = it },
                        label = { Text("图标") },
                        singleLine = true,
                        modifier = Modifier.width(72.dp),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("任务链名称") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = unitType,
                    onValueChange = { unitType = it },
                    label = { Text("兵种（可自由输入）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisciplineCatalog.unitTypes.forEach { u ->
                        FilterChip(selected = unitType == u, onClick = { unitType = u }, label = { Text(u, fontSize = 11.sp) })
                    }
                }
                Text("链角色", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisciplineCatalog.chainRoles.forEach { (k, l) ->
                        FilterChip(selected = role == k, onClick = { role = k }, label = { Text(l, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(
                    value = sacredSeat,
                    onValueChange = { sacredSeat = it },
                    label = { Text("神圣座位仪式") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = duration,
                        onValueChange = { duration = it.filter(Char::isDigit) },
                        label = { Text("专注时长（分）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = probeMin,
                        onValueChange = { probeMin = it.filter(Char::isDigit) },
                        label = { Text("试探时长（分）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("启用预约缓冲")
                    Switch(checked = bookingEnabled, onCheckedChange = { bookingEnabled = it })
                }
                if (bookingEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = bookingSignal,
                            onValueChange = { bookingSignal = it },
                            label = { Text("预约信号") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f),
                        )
                        OutlinedTextField(
                            value = bookingDelay,
                            onValueChange = { bookingDelay = it.filter(Char::isDigit) },
                            label = { Text("缓冲（分）") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("支持侦查试探模式")
                    Switch(checked = allowProbe, onCheckedChange = { allowProbe = it })
                }
                HorizontalDivider()
                Text("自动专注监考", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisciplineCatalog.guardModes.forEach { (k, l) ->
                        FilterChip(selected = guardMode == k, onClick = { guardMode = k }, label = { Text(l, fontSize = 11.sp) })
                    }
                }
                if (guardMode != "off") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DisciplineCatalog.categories.forEach { (k, l) ->
                            val selected = k in guardCategories
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    guardCategories = if (selected) guardCategories - k else guardCategories + k
                                },
                                label = { Text(l, fontSize = 11.sp) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = guardKeywords,
                        onValueChange = { guardKeywords = it },
                        label = { Text("附加应用关键词（逗号分隔）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = guardGrace,
                        onValueChange = { guardGrace = it.filter(Char::isDigit) },
                        label = { Text("误触宽限（秒）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            icon = icon.ifBlank { "⛓️" },
                            name = name.trim(),
                            unitType = unitType.ifBlank { "突击" },
                            role = role,
                            sacredSeat = sacredSeat.trim(),
                            durationMinutes = duration.toIntOrNull()?.coerceIn(1, 360) ?: 45,
                            allowProbeMode = allowProbe,
                            probeMinutes = probeMin.toIntOrNull()?.coerceIn(1, 30) ?: 5,
                            bookingEnabled = bookingEnabled,
                            bookingSignal = bookingSignal.ifBlank { "打一个响指" },
                            bookingDelayMinutes = bookingDelay.toIntOrNull()?.coerceIn(1, 60) ?: 15,
                            focusGuard = CtdpFocusGuard(
                                mode = guardMode,
                                categories = guardCategories.toList(),
                                appKeywords = guardKeywords.split(",", "，", ";", "；")
                                    .map { it.trim() }
                                    .filter { it.isNotBlank() },
                                graceSeconds = guardGrace.toIntOrNull()?.coerceIn(3, 300) ?: 15,
                            ),
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VerdictDialog(
    chain: CtdpChain,
    allChains: List<CtdpChain>,
    detail: String,
    defaultRule: String,
    defaultAppId: String,
    onDismiss: () -> Unit,
    onAllowPrecedent: (String, String?) -> Unit,
    onBreakChain: (String?) -> Unit,
) {
    var ruleText by remember(chain.id, defaultRule) { mutableStateOf(defaultRule) }
    var appId by remember(chain.id, defaultAppId) { mutableStateOf(defaultAppId) }
    val heirs = remember(allChains, chain.id) { allChains.filter { it.id != chain.id && it.nodeCount > 0 } }
    var selectedHeirId by remember(heirs) {
        mutableStateOf(heirs.firstOrNull { it.role == "heir" }?.id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Balance, contentDescription = null)
                Text("下必为例 · 裁决")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("任务链：${chain.name}（当前 #${chain.nodeCount}）", fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = ruleText,
                    onValueChange = { ruleText = it },
                    label = { Text("若允许：例外判例描述") },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it },
                    label = { Text("自动放行 AppId（选填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (heirs.isNotEmpty()) {
                    Text("若判定断链，可选储君继承：", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = selectedHeirId == null,
                            onClick = { selectedHeirId = null },
                            label = { Text("直接归零 #0", fontSize = 11.sp) },
                        )
                        heirs.forEach { h ->
                            FilterChip(
                                selected = selectedHeirId == h.id,
                                onClick = { selectedHeirId = h.id },
                                leadingIcon = {
                                    Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                label = { Text("${h.name} (#${h.nodeCount})", fontSize = 11.sp) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End) {
                Button(onClick = { onAllowPrecedent(ruleText, appId.takeIf { it.isNotBlank() }) }) {
                    Text("写为例外判例（本链周期放行）")
                }
                FilledTonalButton(onClick = { onBreakChain(selectedHeirId) }) {
                    Text("判定断链${if (selectedHeirId != null) "（储君继位）" else "（归零）"}")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("暂缓") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RsipNodeEditorDialog(
    initial: RsipNode,
    isNew: Boolean,
    existingNodes: List<RsipNode>,
    errorText: String = "",
    onDismiss: () -> Unit,
    onSave: (RsipNode) -> Unit,
) {
    var parentId by remember { mutableStateOf(initial.parentId) }
    var title by remember { mutableStateOf(initial.title) }
    var desc by remember { mutableStateOf(initial.description) }
    var nodeType by remember { mutableStateOf(initial.nodeType) }
    var anchor by remember { mutableStateOf(initial.anchorTrigger) }
    var colorHex by remember { mutableStateOf(initial.colorHex) }
    var faultTol by remember { mutableStateOf(initial.faultTolerance.toString()) }

    var ruleKind by remember { mutableStateOf(initial.rule.kind) }
    var ruleEnabled by remember { mutableStateOf(initial.rule.enabled || initial.rule.kind != "none") }
    var startText by remember { mutableStateOf(DisciplineCatalog.formatMinuteOfDay(initial.rule.startMinute)) }
    var endText by remember { mutableStateOf(DisciplineCatalog.formatMinuteOfDay(initial.rule.endMinute)) }
    var postUnlockMin by remember { mutableStateOf(initial.rule.postUnlockMinutes.toString()) }
    var wakeStartText by remember { mutableStateOf(DisciplineCatalog.formatMinuteOfDay(initial.rule.wakeWindowStartMinute)) }
    var dailyCapMin by remember { mutableStateOf(initial.rule.dailyCapMinutes.toString()) }
    var ruleCategories by remember { mutableStateOf(initial.rule.categories.toSet()) }
    var ruleKeywords by remember { mutableStateOf(initial.rule.appKeywords.joinToString(", ")) }
    var ruleGrace by remember { mutableStateOf(initial.rule.graceSeconds.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "新增国策节点" else "编辑国策节点") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (errorText.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                if (isNew) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DisciplineCatalog.rsipPresets().forEach { p ->
                            OutlinedButton(
                                onClick = {
                                    title = p.node.title
                                    desc = p.node.description
                                    nodeType = p.node.nodeType
                                    anchor = p.node.anchorTrigger
                                    colorHex = p.node.colorHex
                                    ruleKind = p.node.rule.kind
                                    ruleEnabled = p.node.rule.enabled
                                    startText = DisciplineCatalog.formatMinuteOfDay(p.node.rule.startMinute)
                                    endText = DisciplineCatalog.formatMinuteOfDay(p.node.rule.endMinute)
                                    postUnlockMin = p.node.rule.postUnlockMinutes.toString()
                                    dailyCapMin = p.node.rule.dailyCapMinutes.toString()
                                    ruleCategories = p.node.rule.categories.toSet()
                                    ruleGrace = p.node.rule.graceSeconds.toString()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("套用：${p.label}", fontSize = 11.sp) }
                        }
                    }
                }
                Text("挂接父节点", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = parentId == null,
                        onClick = { parentId = null },
                        label = { Text("根国策", fontSize = 11.sp) },
                    )
                    existingNodes.filter { it.id != initial.id }.forEach { candidate ->
                        FilterChip(
                            selected = parentId == candidate.id,
                            onClick = { parentId = candidate.id },
                            label = { Text(candidate.title, fontSize = 11.sp) },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("国策名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("具体细则") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("国策类型", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisciplineCatalog.nodeTypes.forEach { (k, l) ->
                        FilterChip(selected = nodeType == k, onClick = { nodeType = k }, label = { Text(l, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(
                    value = anchor,
                    onValueChange = { anchor = it },
                    label = { Text("半被动锚定事件（选填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DisciplineCatalog.nodeColors.forEach { hex ->
                        val c = parseHexColor(hex)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(
                                    width = if (colorHex.equals(hex, ignoreCase = true)) 2.5.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape,
                                )
                                .clickable { colorHex = hex },
                        )
                    }
                }
                OutlinedTextField(
                    value = faultTol,
                    onValueChange = { faultTol = it.filter(Char::isDigit) },
                    label = { Text("容错次数（国策组，默认 0）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider()
                Text("自动屏幕监控判责规则", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DisciplineCatalog.ruleKinds.forEach { (k, l) ->
                        FilterChip(
                            selected = ruleKind == k,
                            onClick = {
                                ruleKind = k
                                if (k != "none") ruleEnabled = true
                            },
                            label = { Text(l, fontSize = 11.sp) },
                        )
                    }
                }

                if (ruleKind != "none") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("启用自动检测")
                        Switch(checked = ruleEnabled, onCheckedChange = { ruleEnabled = it })
                    }
                    when (ruleKind) {
                        "time_window_ban" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = startText,
                                onValueChange = { startText = it },
                                label = { Text("开始 HH:mm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = endText,
                                onValueChange = { endText = it },
                                label = { Text("结束 HH:mm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        "post_unlock_ban" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = postUnlockMin,
                                onValueChange = { postUnlockMin = it.filter(Char::isDigit) },
                                label = { Text("醒后禁令(分)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = wakeStartText,
                                onValueChange = { wakeStartText = it },
                                label = { Text("起算点 HH:mm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        "daily_category_cap" -> OutlinedTextField(
                            value = dailyCapMin,
                            onValueChange = { dailyCapMin = it.filter(Char::isDigit) },
                            label = { Text("每日累计上限（分）") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DisciplineCatalog.categories.forEach { (k, l) ->
                            val selected = k in ruleCategories
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    ruleCategories = if (selected) ruleCategories - k else ruleCategories + k
                                },
                                label = { Text(l, fontSize = 11.sp) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = ruleKeywords,
                        onValueChange = { ruleKeywords = it },
                        label = { Text("附加应用关键词（逗号分隔）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ruleGrace,
                        onValueChange = { ruleGrace = it.filter(Char::isDigit) },
                        label = { Text("误触宽限（秒）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank(),
                onClick = {
                    val startMin = DisciplineCatalog.parseMinuteOfDay(startText) ?: initial.rule.startMinute
                    val endMin = DisciplineCatalog.parseMinuteOfDay(endText) ?: initial.rule.endMinute
                    onSave(
                        initial.copy(
                            parentId = parentId,
                            title = title.trim(),
                            description = desc.trim(),
                            nodeType = nodeType,
                            anchorTrigger = anchor.trim(),
                            colorHex = colorHex,
                            faultTolerance = faultTol.toIntOrNull()?.coerceIn(0, 10) ?: 0,
                            rule = RsipAutomationRule(
                                kind = ruleKind,
                                enabled = ruleKind != "none" && ruleEnabled,
                                startMinute = startMin,
                                endMinute = endMin,
                                postUnlockMinutes = postUnlockMin.toIntOrNull()?.coerceIn(1, 240) ?: 30,
                                wakeWindowStartMinute = DisciplineCatalog.parseMinuteOfDay(wakeStartText)?.coerceIn(0, 12 * 60)
                                    ?: initial.rule.wakeWindowStartMinute,
                                minSleepGapMinutes = initial.rule.minSleepGapMinutes,
                                dailyCapMinutes = dailyCapMin.toIntOrNull()?.coerceIn(1, 720) ?: 45,
                                categories = ruleCategories.toList(),
                                appKeywords = ruleKeywords.split(",", "，", ";", "；")
                                    .map { it.trim() }
                                    .filter { it.isNotBlank() },
                                graceSeconds = ruleGrace.toIntOrNull()?.coerceIn(0, 600) ?: 30,
                            ),
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun parseHexColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrElse { Color(0xFF4F8CFF) }

private data class RsipTreePalette(
    val canvasBg: Color,
    val frameBorder: Color,
    val grid: Color,
    val nodeBg: Color,
    val nodeBgActive: Color,
    val nodeBorder: Color,
    val nodeBorderActive: Color,
    val accent: Color,
    val line: Color,
    val lineMuted: Color,
    val text: Color,
    val muted: Color,
    val pruneBg: Color,
)

private fun resolveRsipTreePalette(themeKey: String): RsipTreePalette = when (themeKey.trim().lowercase()) {
    "tactical" -> RsipTreePalette(
        canvasBg = Color(0xFF0D1016),
        frameBorder = Color(0xFF3C362B),
        grid = Color(0x28F3C766),
        nodeBg = Color(0xFF151A23),
        nodeBgActive = Color(0xFF211D15),
        nodeBorder = Color(0xFF5E533E),
        nodeBorderActive = Color(0xFFF3C766),
        accent = Color(0xFFF3C766),
        line = Color(0xFFE5B85B),
        lineMuted = Color(0xFF7B6943),
        text = Color(0xFFF5F0E4),
        muted = Color(0xFFA39A88),
        pruneBg = Color(0xFF2C1216),
    )
    "blueprint" -> RsipTreePalette(
        canvasBg = Color(0xFF071324),
        frameBorder = Color(0xFF1E4266),
        grid = Color(0x2638BDF8),
        nodeBg = Color(0xFF0C1D35),
        nodeBgActive = Color(0xFF112B4E),
        nodeBorder = Color(0xFF2C638F),
        nodeBorderActive = Color(0xFF38BDF8),
        accent = Color(0xFF38BDF8),
        line = Color(0xFF38BDF8),
        lineMuted = Color(0xFF2E6285),
        text = Color(0xFFEAF6FF),
        muted = Color(0xFF8EB3CE),
        pruneBg = Color(0xFF2C1216),
    )
    "emerald" -> RsipTreePalette(
        canvasBg = Color(0xFF081410),
        frameBorder = Color(0xFF1C4A3A),
        grid = Color(0x2434D399),
        nodeBg = Color(0xFF0E201A),
        nodeBgActive = Color(0xFF133026),
        nodeBorder = Color(0xFF296E55),
        nodeBorderActive = Color(0xFF34D399),
        accent = Color(0xFF34D399),
        line = Color(0xFF34D399),
        lineMuted = Color(0xFF2B6952),
        text = Color(0xFFE6FAF2),
        muted = Color(0xFF8AB8A6),
        pruneBg = Color(0xFF2C1216),
    )
    else -> RsipTreePalette(
        canvasBg = Color(0xFFF4ECD8),
        frameBorder = Color(0xFFB79C73),
        grid = Color(0x228E6F46),
        nodeBg = Color(0xFFFCF8EE),
        nodeBgActive = Color(0xFFFFF4E0),
        nodeBorder = Color(0xFF8E6F46),
        nodeBorderActive = Color(0xFFA43714),
        accent = Color(0xFFA43714),
        line = Color(0xFFA43714),
        lineMuted = Color(0xFF8D6F47),
        text = Color(0xFF231A10),
        muted = Color(0xFF6D583F),
        pruneBg = Color(0xFFFDE8E8),
    )
}

@Composable
private fun RsipFocusTreeCanvas(
    nodes: List<RsipNode>,
    ordered: List<com.ninemroom.app.data.RsipTreeRow>,
    evaluations: Map<String, RsipRuleEvaluation>,
    selectedId: String,
    rsipTheme: String,
    pendingPruneIds: Set<String>,
    zoom: Float,
    onSelect: (String) -> Unit,
    onAddChild: (RsipNode) -> Unit,
) {
    val palette = remember(rsipTheme) { resolveRsipTreePalette(rsipTheme) }
    val pruneRed = Color(0xFFDC2626)
    val cardW = 190f * zoom
    val cardH = 106f * zoom
    val hGap = 24f * zoom
    val vGap = 46f * zoom
    val pad = 20f * zoom

    val byId = remember(nodes) { nodes.associateBy { it.id } }
    val childrenMap = remember(nodes) {
        val map = mutableMapOf<String, MutableList<RsipNode>>()
        nodes.forEach { n ->
            val pid = n.parentId
            if (!pid.isNullOrBlank() && byId.containsKey(pid)) {
                map.getOrPut(pid) { mutableListOf() }.add(n)
            }
        }
        map
    }

    val selectedSubtree = remember(selectedId, childrenMap, byId) {
        val set = mutableSetOf<String>()
        if (selectedId.isNotBlank() && byId.containsKey(selectedId)) {
            val q = ArrayDeque<String>()
            q.add(selectedId)
            set.add(selectedId)
            while (q.isNotEmpty()) {
                val cur = q.removeFirst()
                childrenMap[cur].orEmpty().forEach { kid ->
                    if (set.add(kid.id)) q.add(kid.id)
                }
            }
        }
        set
    }

    val layout = remember(nodes, zoom) {
        val widths = mutableMapOf<String, Float>()
        val measuring = mutableSetOf<String>()
        fun measure(n: RsipNode): Float {
            widths[n.id]?.let { return it }
            if (!measuring.add(n.id)) return cardW
            val kids = childrenMap[n.id].orEmpty()
            val w = if (kids.isEmpty()) {
                cardW
            } else {
                maxOf(cardW, kids.sumOf { measure(it).toDouble() }.toFloat() + hGap * (kids.size - 1))
            }
            widths[n.id] = w
            return w
        }

        val pos = mutableMapOf<String, Pair<Float, Float>>()
        val placed = mutableSetOf<String>()
        var maxD = 0
        fun place(n: RsipNode, leftX: Float, depth: Int) {
            if (!placed.add(n.id)) return
            maxD = maxOf(maxD, depth)
            val myW = measure(n)
            val x = leftX + (myW - cardW) / 2f
            val y = pad + depth * (cardH + vGap)
            pos[n.id] = x to y
            val kids = childrenMap[n.id].orEmpty()
            if (kids.isNotEmpty()) {
                val kidsTotal = kids.sumOf { measure(it).toDouble() }.toFloat() + hGap * (kids.size - 1)
                var cursor = leftX + maxOf(0f, (myW - kidsTotal) / 2f)
                kids.forEach { kid ->
                    val kw = measure(kid)
                    place(kid, cursor, depth + 1)
                    cursor += kw + hGap
                }
            }
        }

        val roots = nodes.filter { it.parentId.isNullOrBlank() || !byId.containsKey(it.parentId) }
        var forestX = pad
        roots.forEach { r ->
            val rw = measure(r)
            place(r, forestX, 0)
            forestX += rw + hGap * 1.4f
        }
        nodes.filter { it.id !in placed }.forEach { orphan ->
            place(orphan, forestX, 0)
            forestX += cardW + hGap
        }

        val canvasW = maxOf(360f, (pos.values.maxOfOrNull { it.first } ?: 0f) + cardW + pad)
        val canvasH = maxOf(280f, (maxD + 1) * (cardH + vGap) - vGap + pad * 2)
        Triple(pos, canvasW, canvasH)
    }

    val (positions, canvasW, canvasH) = layout
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val cardShape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 300.dp, max = 440.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.canvasBg)
            .border(1.5.dp, palette.frameBorder, RoundedCornerShape(10.dp))
            .horizontalScroll(hScroll)
            .verticalScroll(vScroll),
    ) {
        Box(
            modifier = Modifier
                .width(canvasW.dp)
                .height(canvasH.dp),
        ) {
            // 层 1：HoI4 / Vic3 战术网格底纹 + 直角折线与箭头连线（连坐剪枝同步标红）
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = (24f * zoom).dp.toPx().coerceAtLeast(16f)
                var gx = 0f
                while (gx <= size.width) {
                    drawLine(palette.grid, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                    gx += step
                }
                var gy = 0f
                while (gy <= size.height) {
                    drawLine(palette.grid, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                    gy += step
                }

                childrenMap.forEach { (pid, kids) ->
                    val pPos = positions[pid] ?: return@forEach
                    val px = (pPos.first + cardW / 2f).dp.toPx()
                    val py = (pPos.second + cardH).dp.toPx()
                    val midY = (pPos.second + cardH + vGap / 2f).dp.toPx()

                    kids.forEach { kid ->
                        val cPos = positions[kid.id] ?: return@forEach
                        val cx = (cPos.first + cardW / 2f).dp.toPx()
                        val cy = cPos.second.dp.toPx()
                        val inBranch = pid in selectedSubtree && kid.id in selectedSubtree
                        val willPruneEdge = kid.id in pendingPruneIds
                        val kidViolated = evaluations[kid.id]?.status == "violated"
                        val lineColor = when {
                            willPruneEdge || kidViolated -> pruneRed
                            inBranch -> palette.line
                            else -> palette.lineMuted
                        }
                        val strokePx = (if (willPruneEdge || inBranch || kidViolated) 2.5f else 1.8f).dp.toPx()
                        val arrowH = (6f * zoom).dp.toPx()
                        val arrowW = (4.5f * zoom).dp.toPx()

                        val path = Path().apply {
                            moveTo(px, py)
                            lineTo(px, midY)
                            lineTo(cx, midY)
                            lineTo(cx, cy - arrowH)
                        }
                        drawPath(
                            path = path,
                            color = lineColor,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )

                        drawCircle(color = lineColor, radius = (3f * zoom).dp.toPx(), center = Offset(px, py))

                        val arrow = Path().apply {
                            moveTo(cx, cy)
                            lineTo(cx - arrowW, cy - arrowH)
                            lineTo(cx + arrowW, cy - arrowH)
                            close()
                        }
                        drawPath(path = arrow, color = lineColor)
                    }
                }
            }

            // 层 2：独立主题高对比切角国策卡片
            ordered.forEach { row ->
                val n = row.node
                val (nx, ny) = positions[n.id] ?: return@forEach
                val isSelected = n.id == selectedId
                val willPrune = n.id in pendingPruneIds
                val inBranch = !isSelected && n.id in selectedSubtree
                val eval = evaluations[n.id]
                val dotColor = when (eval?.status) {
                    "violated" -> pruneRed
                    "warning" -> Color(0xFFD97706)
                    "safe" -> Color(0xFF1E7A4C)
                    else -> palette.muted
                }
                val borderColor = when {
                    willPrune || eval?.status == "violated" -> pruneRed
                    isSelected -> palette.nodeBorderActive
                    inBranch -> palette.accent
                    else -> palette.nodeBorder
                }
                val cardBg = when {
                    willPrune -> palette.pruneBg
                    isSelected -> palette.nodeBgActive
                    else -> palette.nodeBg
                }
                val typeIcon = when (n.nodeType) {
                    "semi_passive" -> Icons.Outlined.Anchor
                    "active" -> Icons.Outlined.Bolt
                    "group" -> Icons.Outlined.Layers
                    "watertight" -> Icons.Outlined.Lock
                    else -> Icons.Outlined.Shield
                }
                val internProgress = internalizationProgress(row.internalizationDays)

                Surface(
                    shape = cardShape,
                    color = cardBg,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .offset(x = nx.dp, y = ny.dp)
                        .width(cardW.dp)
                        .height(cardH.dp)
                        .border(
                            width = if (isSelected || willPrune) 2.2.dp else 1.5.dp,
                            color = borderColor,
                            shape = cardShape,
                        )
                        .clip(cardShape)
                        .clickable { onSelect(n.id) },
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    (if (willPrune) pruneRed else palette.accent)
                                        .copy(alpha = if (isSelected || willPrune) 0.22f else 0.12f),
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Icon(
                                    typeIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size((12f * zoom).coerceIn(10f, 15f).dp),
                                    tint = if (willPrune) pruneRed else palette.accent,
                                )
                                Text(
                                    "稳态 ${n.consecutiveDays}d",
                                    fontSize = (10f * zoom).coerceIn(9f, 12f).sp,
                                    color = palette.text,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size((18f * zoom).dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.canvasBg.copy(alpha = 0.65f))
                                    .clickable { onAddChild(n) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = "添加子国策",
                                    modifier = Modifier.size((12f * zoom).coerceIn(10f, 15f).dp),
                                    tint = palette.text,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                n.title,
                                fontSize = (12.5f * zoom).coerceIn(10.5f, 15f).sp,
                                fontWeight = FontWeight.Bold,
                                color = if (willPrune) pruneRed else palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                n.description.ifBlank { n.anchorTrigger.ifBlank { "点击查看详情" } },
                                fontSize = (10f * zoom).coerceIn(8.5f, 12f).sp,
                                color = palette.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "Lv.${row.internalizationLevel} · ${row.internalizationDays}天",
                                        fontSize = (9.5f * zoom).coerceIn(8.5f, 11.5f).sp,
                                        color = palette.muted,
                                    )
                                    if (row.descendantCount > 0) {
                                        Text(
                                            "连坐 ${row.descendantCount}",
                                            fontSize = (9.5f * zoom).coerceIn(8.5f, 11.5f).sp,
                                            color = pruneRed,
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { internProgress },
                                    color = if (willPrune) pruneRed else palette.accent,
                                    trackColor = palette.frameBorder.copy(alpha = 0.35f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.5.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RsipSelectedInspectorCard(
    row: com.ninemroom.app.data.RsipTreeRow,
    eval: RsipRuleEvaluation?,
    canAddChild: Boolean = true,
    onAddChild: () -> Unit,
    onEdit: () -> Unit,
    onPrune: () -> Unit,
) {
    val n = row.node
    val accent = parseHexColor(n.colorHex)
    val statusColor = when (eval?.status) {
        "violated" -> Color(0xFFD64550)
        "warning" -> Color(0xFFE68A00)
        "safe" -> Color(0xFF2E9E6E)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val typeLabel = DisciplineCatalog.nodeTypes.firstOrNull { it.first == n.nodeType }?.second ?: n.nodeType

    Card(
        colors = glassCardColors(),
        border = glassCardBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(112.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(n.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "稳态 ${n.consecutiveDays} 天  内化 Lv.${row.internalizationLevel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                }
                Text(
                    "$typeLabel${if (n.faultTolerance > 0) "  容错 ${(n.faultTolerance - n.faultUsed).coerceAtLeast(0)}/${n.faultTolerance}" else ""}${if (row.descendantCount > 0) "  连坐影响 ${row.descendantCount} 个子节点" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (n.description.isNotBlank()) {
                    Text(n.description, style = MaterialTheme.typography.bodySmall)
                }
                if (n.anchorTrigger.isNotBlank()) {
                    Text("锚定：${n.anchorTrigger}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (eval != null && n.rule.enabled && n.rule.kind != "none") {
                    Surface(color = statusColor.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            eval.summary,
                            color = statusColor,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        enabled = canAddChild,
                        onClick = onAddChild,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("扩展子国策", fontSize = 12.sp)
                    }
                    FilledTonalButton(
                        onClick = onEdit,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) { Text("编辑与规则", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = onPrune,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Outlined.ContentCut, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("记录违约", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun internalizationProgress(days: Int): Float {
    val thresholds = intArrayOf(0, 3, 10, 21, 35, 60)
    for (i in 0 until thresholds.lastIndex) {
        if (days < thresholds[i + 1]) {
            return ((days - thresholds[i]).toFloat() / (thresholds[i + 1] - thresholds[i]).toFloat()).coerceIn(0.05f, 1f)
        }
    }
    return 1f
}
