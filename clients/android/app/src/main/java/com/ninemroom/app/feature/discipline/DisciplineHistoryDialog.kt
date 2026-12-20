package com.ninemroom.app.feature.discipline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ninemroom.app.data.CtdpState
import com.ninemroom.app.data.DisciplineCatalog
import com.ninemroom.app.data.RsipState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DisciplineHistoryDialog(
    ctdp: CtdpState,
    rsip: RsipState,
    onDismiss: () -> Unit,
) {
    var tab by remember { mutableStateOf("overview") } // overview | ctdp | rsip

    val completedFromLogs = remember(ctdp.logs) {
        ctdp.logs.count { it.eventType == "complete" || it.eventType == "booking_convert" || it.eventType == "probe_promote" }
    }
    val completedFloor = remember(ctdp.chains) {
        ctdp.chains.sumOf { maxOf(it.bestNodeCount, it.nodeCount) }
    }
    val totalUnits = maxOf(completedFromLogs, completedFloor)
    val bestChain = remember(ctdp.chains) {
        ctdp.chains.maxOfOrNull { maxOf(it.bestNodeCount, it.nodeCount) } ?: 0
    }
    val totalInternDays = remember(rsip.internalization) {
        rsip.internalization.values.sum()
    }
    val activeNodeTitles = remember(rsip.nodes) {
        rsip.nodes.map { it.title }.toSet()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("自律历史复盘", fontWeight = FontWeight.Bold)
                    Text(
                        "任务链战绩 · 国策永久内化 · 剪枝日志",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 2x2 KPI 战绩卡
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMiniCard("累计完成", "${totalUnits} 节", Modifier.weight(1f))
                    KpiMiniCard("最长主链", "#$bestChain", Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMiniCard("国策稳态", "${rsip.stableDays} 天", Modifier.weight(1f))
                    KpiMiniCard("累计内化", "${totalInternDays} 天", Modifier.weight(1f))
                }

                // 3 标签切换
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = tab == "overview",
                        onClick = { tab = "overview" },
                        label = { Text("战绩内化", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = tab == "ctdp",
                        onClick = { tab = "ctdp" },
                        label = { Text("任务链 (${ctdp.logs.size})", fontSize = 11.sp) },
                    )
                    FilterChip(
                        selected = tab == "rsip",
                        onClick = { tab = "rsip" },
                        label = { Text("剪枝 (${rsip.collapseLogs.size})", fontSize = 11.sp) },
                    )
                }

                when (tab) {
                    "overview" -> {
                        Text("任务链最高纪录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        val sortedChains = remember(ctdp.chains) {
                            ctdp.chains.sortedByDescending { maxOf(it.bestNodeCount, it.nodeCount) }
                        }
                        if (sortedChains.isEmpty()) {
                            Text(
                                "暂无任务链记录。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            sortedChains.forEach { c ->
                                val best = maxOf(c.bestNodeCount, c.nodeCount)
                                val ratio = if (best > 0) (c.nodeCount.toFloat() / best.toFloat()).coerceIn(0f, 1f) else 0f
                                HistoryRowCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(c.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            "当前 #${c.nodeCount} · 最高 #$best",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { ratio },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                    )
                                    Text(
                                        "单节 ${c.durationMinutes} 分钟 · 生效判例 ${c.precedents.size} 条",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(2.dp))
                        Text("国策永久内化成长", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        val internEntries = remember(rsip.internalization) {
                            rsip.internalization.entries.filter { it.value > 0 }.sortedByDescending { it.value }
                        }
                        if (internEntries.isEmpty()) {
                            Text(
                                "完成每日结算后，这里会记录每条国策永久沉淀的内化天数。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            internEntries.forEach { (title, days) ->
                                val lv = DisciplineCatalog.internalizationLevel(days)
                                val pct = internProgress(days)
                                val inTree = title in activeNodeTitles
                                HistoryRowCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Text(
                                                    "Lv.$lv",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            "累计 ${days} 天",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { pct },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                    )
                                    Text(
                                        if (inTree) "在树中" else "曾剪枝 · 内化等级永久保留",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    "ctdp" -> {
                        val logs = remember(ctdp.logs) { ctdp.logs.sortedByDescending { it.timestamp }.take(50) }
                        if (logs.isEmpty()) {
                            Text(
                                "暂无任务链活动记录。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            logs.forEach { entry ->
                                val (tagLabel, tagColor) = mapCtdpEvent(entry.eventType)
                                HistoryRowCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = tagColor.copy(alpha = 0.16f),
                                            ) {
                                                Text(
                                                    tagLabel,
                                                    color = tagColor,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                            Text(entry.chainName.ifBlank { "任务链" }, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        }
                                        Text(
                                            formatHistoryTime(entry.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        entry.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val logs = remember(rsip.collapseLogs) { rsip.collapseLogs.sortedByDescending { it.timestamp }.take(50) }
                        if (logs.isEmpty()) {
                            Text(
                                "还没有国策违约或剪枝记录，继续保持稳态！",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            logs.forEach { entry ->
                                val badgeColor = if (entry.absorbedByFaultTolerance) Color(0xFFE68A00) else Color(0xFFD64550)
                                val badgeText = if (entry.absorbedByFaultTolerance) {
                                    "容错豁免"
                                } else {
                                    "连坐移除 ${maxOf(1, entry.removedTitles.size)} 项"
                                }
                                HistoryRowCard {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(entry.triggerNodeTitle.ifBlank { "国策节点" }, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = badgeColor.copy(alpha = 0.16f),
                                            ) {
                                                Text(
                                                    badgeText,
                                                    color = badgeColor,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            formatHistoryTime(entry.timestamp),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        "复盘备注：${entry.reason.ifBlank { "无" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (entry.removedTitles.size > 1) {
                                        Text(
                                            "影响分支：${entry.removedTitles.joinToString(" → ")}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun KpiMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun HistoryRowCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            content()
        }
    }
}

private fun mapCtdpEvent(eventType: String): Pair<String, Color> = when (eventType) {
    "complete" -> "完成" to Color(0xFF2E9E6E)
    "booking_convert" -> "预约落座" to Color(0xFF4F8CFF)
    "probe_promote" -> "试探转正" to Color(0xFF2E9E6E)
    "probe_exit" -> "结束试探" to Color(0xFF8E9099)
    "break" -> "断链归零" to Color(0xFFD64550)
    "heir_inherit" -> "储君继位" to Color(0xFFE68A00)
    "precedent" -> "写入判例" to Color(0xFF4F8CFF)
    "cancel" -> "手动中止" to Color(0xFF8E9099)
    else -> "记录" to Color(0xFF4F8CFF)
}

private fun internProgress(days: Int): Float {
    val thresholds = intArrayOf(0, 3, 10, 21, 35, 60)
    for (i in 0 until thresholds.lastIndex) {
        if (days < thresholds[i + 1]) {
            return ((days - thresholds[i]).toFloat() / (thresholds[i + 1] - thresholds[i]).toFloat()).coerceIn(0.05f, 1f)
        }
    }
    return 1f
}

private fun formatHistoryTime(ms: Long): String {
    if (ms <= 0L) return "—"
    return runCatching {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
    }.getOrDefault("—")
}
