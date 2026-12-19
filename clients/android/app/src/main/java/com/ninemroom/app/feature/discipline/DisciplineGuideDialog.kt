package com.ninemroom.app.feature.discipline

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val ORIGINAL_ARTICLE_URL = "https://zhuanlan.zhihu.com/p/1930893902623245386"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisciplineGuideDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val infinite = rememberInfiniteTransition(label = "ctdp_loop")
    val animProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ctdp_progress",
    )
    val stage = when {
        animProgress < 0.34f -> 0
        animProgress < 0.68f -> 1
        else -> 2
    }

    var verdictState by remember { mutableStateOf("pending") } // pending | precedent | broken | heir
    var rsipViolated by remember { mutableStateOf(false) }
    var rsipWatertight by remember { mutableStateOf(false) }
    var showOfflineArticle by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("CTDP 与 RSIP 原理图解", fontWeight = FontWeight.Bold)
                Text(
                    "理论源自 edmond（MIT）· 点击下方交互卡片体验机制",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. CTDP 动画流程
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1. CTDP 链式时延：预约 · 专注 · 累加", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GuideStageChip(
                                icon = Icons.Outlined.HourglassEmpty,
                                label = "预约 15m",
                                active = stage == 0,
                                accent = Color(0xFF4F8CFF),
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            GuideStageChip(
                                icon = Icons.Outlined.Shield,
                                label = "神圣座位",
                                active = stage == 1,
                                accent = Color(0xFF4F8CFF),
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            GuideStageChip(
                                icon = Icons.Outlined.EmojiEvents,
                                label = if (animProgress > 0.85f) "#3 达成" else "#1 → #3",
                                active = stage == 2,
                                accent = Color(0xFF2E9E6E),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        LinearProgressIndicator(
                            progress = { animProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                        Text(
                            when (stage) {
                                0 -> "发出预约信号后有 15 分钟缓冲时间，先跨过启动门槛。"
                                1 -> "落座「神圣座位」，专注监考自动护航，完成一个专注节点。"
                                else -> "每完成一节专注，任务链编号持续递增（#1 → #2 → #3…），链条越长越舍不得中断。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // 2. 下必为例交互演示
                val verdictTint by animateColorAsState(
                    targetValue = when (verdictState) {
                        "precedent" -> Color(0xFF2E9E6E)
                        "broken" -> Color(0xFFD64550)
                        else -> Color(0xFFE68A00)
                    },
                    label = "verdict_tint",
                )
                val verdictIcon = when (verdictState) {
                    "precedent" -> Icons.Outlined.Balance
                    "broken" -> Icons.Outlined.WarningAmber
                    "heir" -> Icons.Outlined.WorkspacePremium
                    else -> Icons.Outlined.WarningAmber
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = verdictTint.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, verdictTint.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(verdictIcon, contentDescription = null, modifier = Modifier.size(16.dp), tint = verdictTint)
                            Text("2. 下必为例与储君继承（点击按钮体验）", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        Text(
                            when (verdictState) {
                                "precedent" -> "已写为例外判例：主链保留 #12，但该软件在本链周期内都将合法放行，从机制上消灭「仅此一次」的借口。"
                                "broken" -> "已判定断链：主链从 #12 归零为 #0，本周期内积累的判例同步清空，重新开始。"
                                "heir" -> "储君链已继位：轻量储君链 #5 顶替原主链继续推进，避免完全归零带来的挫败感。"
                                else -> "模拟情境：专注期间切入视频软件 15 秒（当前主链 #12 · 储君链 #5），请选择你的裁决："
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { verdictState = "precedent" },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) { Text("写为例外判例", fontSize = 11.sp) }
                            FilledTonalButton(
                                onClick = { verdictState = "broken" },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) { Text("断链归零", fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = { verdictState = "heir" },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Outlined.WorkspacePremium, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("储君继位", fontSize = 11.sp)
                            }
                        }
                    }
                }

                // 3. RSIP 国策树 & 栈式连坐交互演示
                val boardTint by animateColorAsState(
                    targetValue = when {
                        rsipWatertight -> Color(0xFF4F8CFF)
                        rsipViolated -> Color(0xFFD64550)
                        else -> Color(0xFF2E9E6E)
                    },
                    label = "rsip_tint",
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = boardTint.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, boardTint.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("3. RSIP 国策树：连坐剪枝与水密隔舱", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DemoTreePill(
                                icon = Icons.Outlined.Nightlight,
                                label = "电子宵禁",
                                accent = Color(0xFF4F8CFF),
                                alpha = 1f,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DemoTreePill(
                                icon = Icons.AutoMirrored.Outlined.DirectionsRun,
                                label = "早起运动",
                                accent = if (rsipViolated && !rsipWatertight) Color(0xFFD64550) else Color(0xFF2E9E6E),
                                alpha = if (rsipViolated && !rsipWatertight) 0.45f else 1f,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DemoTreePill(
                                icon = Icons.AutoMirrored.Outlined.MenuBook,
                                label = "晨间阅读",
                                accent = if (rsipViolated && !rsipWatertight) Color(0xFFD64550) else Color(0xFF2E9E6E),
                                alpha = if (rsipViolated && !rsipWatertight) 0.35f else 1f,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            when {
                                rsipViolated && rsipWatertight -> "水密隔舱已生效：遇到生病、出差等不可抗力时冻结结算，避免误伤整棵国策树。"
                                rsipViolated -> "连坐剪枝已触发：「早起运动」及下游「晨间阅读」一同移除；上游「电子宵禁」不受影响，且内化等级 Lv.2 永久保留。"
                                else -> "每日限增 1 项国策稳步扩张；点击下方按钮试试连坐剪枝或开启水密隔舱："
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(
                                    onClick = { rsipViolated = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Icon(Icons.Outlined.ContentCut, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("模拟违约", fontSize = 11.sp)
                                }
                                TextButton(
                                    onClick = { rsipViolated = false },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                ) { Text("复原", fontSize = 11.sp) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text("水密隔舱", fontSize = 11.sp)
                                Switch(checked = rsipWatertight, onCheckedChange = { rsipWatertight = it })
                            }
                        }
                    }
                }

                // 4. 名词速查 + 原文出处
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("4. 名词速查与原文出处", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "• 神圣座位：进入专注状态的固定仪式动作\n" +
                                "• 侦查试探：状态欠佳时先试 5 分钟，可转正为主链，也可直接结束试探（不计断链）\n" +
                                "• 容错国策组：允许豁免 1–N 次偶发失误，不立刻触发连坐\n" +
                                "• 先发制人：凌晨 04:00 后自动识别醒来时段，醒后 30 分钟禁止娱乐应用",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ORIGINAL_ARTICLE_URL)))
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text("阅读知乎原文", fontSize = 12.sp)
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                            TextButton(onClick = { showOfflineArticle = !showOfflineArticle }) {
                                Text(if (showOfflineArticle) "收起摘要" else "离线精读", fontSize = 12.sp)
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    if (showOfflineArticle) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (showOfflineArticle) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "方法论精要（原作者 edmond，MIT 协议）\n" +
                                    "传统自律常因大脑对即时快感的折现率过高而失效。\n" +
                                    "1) CTDP 解决「单次启动与过程专注」：用预约缓冲跨过启动门槛，用连续节点沉淀沉没成本，用「下必为例」杜绝一切模糊借口。\n" +
                                    "2) RSIP 解决「长期节律稳态」：每日最多长出 1 条新国策，通过连坐剪枝建立边界意识、通过水密隔舱隔离不可抗力，并结合屏幕使用统计自动核验电子宵禁、先发制人与每日限额。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("我知道了") }
        },
    )
}

@Composable
private fun GuideStageChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainer,
        label = "chip_bg",
    )
    val border by animateColorAsState(
        targetValue = if (active) accent else Color.Transparent,
        label = "chip_border",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.2.dp, border, RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = if (active) 0.25f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = accent)
        }
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun DemoTreePill(
    icon: ImageVector,
    label: String,
    accent: Color,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .alpha(alpha)
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.18f))
            .border(1.dp, accent, RoundedCornerShape(10.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = accent)
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
    }
}
