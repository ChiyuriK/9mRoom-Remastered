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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

    // 交互演示状态：下必为例
    var verdictState by remember { mutableStateOf("pending") } // pending | precedent | broken | heir
    // 交互演示状态：RSIP 栈式连坐
    var rsipViolated by remember { mutableStateOf(false) }
    var rsipWatertight by remember { mutableStateOf(false) }
    var showOfflineArticle by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("CTDP & RSIP 原理图解", fontWeight = FontWeight.Bold)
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
                        Text("1. CTDP 链式时延：预约 → 落座 → 跃迁", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GuideStageChip("⏳ 预约 15m", active = stage == 0, Color(0xFF4F8CFF), Modifier.weight(1f))
                            GuideStageChip("🪑 神圣座位", active = stage == 1, Color(0xFF4F8CFF), Modifier.weight(1f))
                            GuideStageChip(
                                if (animProgress > 0.85f) "🏅 跃迁 ##" else "⛓️ #1→#3",
                                active = stage == 2,
                                Color(0xFF2E9E6E),
                                Modifier.weight(1f),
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
                                0 -> "先打响指发出预约信号，允许 15 分钟缓冲，降低启动阻力。"
                                1 -> "落座神圣座位，屏幕监考自动护航，积累工作量节点。"
                                else -> "每完成 3 节跃迁为高阶勋章 ##，越长越舍不得中断。"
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = verdictTint.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, verdictTint.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("2. 下必为例 & 👑 储君继承（点按钮试玩）", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            when (verdictState) {
                                "precedent" -> "📜 已立判例：主链保留 #12，但该软件在本链周期内永久合法（消灭「就这一次」借口）。"
                                "broken" -> "💥 判链断裂：主链 #12 → #0，判例法典随本链周期清空。"
                                "heir" -> "👑 储君继位：轻量储君链 #5 顶替主链，避免归零挫败。"
                                else -> "⚠️ 专注中切入视频软件 15 秒（主链 #12 · 👑 储君 #5），请裁决："
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(
                                onClick = { verdictState = "precedent" },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("① 写入判例", fontSize = 11.sp) }
                            FilledTonalButton(
                                onClick = { verdictState = "broken" },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("② 断链归零", fontSize = 11.sp) }
                            OutlinedButton(
                                onClick = { verdictState = "heir" },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("👑 储君继位", fontSize = 11.sp) }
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
                        Text("3. RSIP 国策树：栈式连坐 & 水密隔舱", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DemoTreePill("🌳 电子宵禁", Color(0xFF4F8CFF), 1f, Modifier.weight(1f))
                            Text("→", fontSize = 12.sp)
                            DemoTreePill(
                                "🏃 早起运动",
                                if (rsipViolated && !rsipWatertight) Color(0xFFD64550) else Color(0xFF2E9E6E),
                                if (rsipViolated && !rsipWatertight) 0.45f else 1f,
                                Modifier.weight(1f),
                            )
                            Text("→", fontSize = 12.sp)
                            DemoTreePill(
                                "📚 晨间阅读",
                                if (rsipViolated && !rsipWatertight) Color(0xFFD64550) else Color(0xFF2E9E6E),
                                if (rsipViolated && !rsipWatertight) 0.35f else 1f,
                                Modifier.weight(1f),
                            )
                        }
                        Text(
                            when {
                                rsipViolated && rsipWatertight -> "🛡️ 水密隔舱挡住了剪枝！遇到生病/出差时冻结结算，保护树体。"
                                rsipViolated -> "✂️ 连坐剪枝：「早起运动」及下游「晨间阅读」一起移除，但 Roguelike 内化 Lv.2 永久保留！"
                                else -> "每日最多加 1 条国策稳态扩张；试试点击下方模拟违约："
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
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) { Text("✂️ 模拟违约", fontSize = 11.sp) }
                                TextButton(
                                    onClick = { rsipViolated = false },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                ) { Text("复原", fontSize = 11.sp) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("🛡️ 隔舱", fontSize = 11.sp)
                                Switch(checked = rsipWatertight, onCheckedChange = { rsipWatertight = it })
                            }
                        }
                    }
                }

                // 4. 名词速查 + 原文精读
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("4. 专有名词与原文出处", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "• 神圣座位：进入专注的仪式锚点\n" +
                                "• 侦查试探：状态差时只试 5 分钟，可转正或无罪退出\n" +
                                "• 容错国策组：允许豁免 1–N 次失误而不立刻连坐\n" +
                                "• 先发制人：凌晨 04:00 后动态识别醒来，醒后 30m 禁娱乐",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ORIGINAL_ARTICLE_URL)))
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) { Text("打开知乎原文 ↗", fontSize = 12.sp) }
                            TextButton(onClick = { showOfflineArticle = !showOfflineArticle }) {
                                Text(if (showOfflineArticle) "收起精读" else "📖 离线精读", fontSize = 12.sp)
                            }
                        }
                        if (showOfflineArticle) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "【方法论精要（原作者 edmond，MIT 协议）】\n" +
                                    "传统自律失败是因为大脑对即时快感的折现率极高。\n" +
                                    "1) CTDP 解决「单次启动与过程专注」：用预约缓冲跨过启动门槛，用节点计数沉淀沉没成本，用「下必为例」消除所有模糊借口。\n" +
                                    "2) RSIP 解决「长期节律稳态」：每日最多长出 1 个新国策，通过栈式连坐建立敬畏感、通过水密隔舱隔离不可抗力，并借助屏幕使用时间自动核验电子宵禁、先发制人与每日限额。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("明白了") }
        },
    )
}

@Composable
private fun GuideStageChip(
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surfaceContainer,
        label = "chip_bg",
    )
    val border by animateColorAsState(
        targetValue = if (active) accent else Color.Transparent,
        label = "chip_border",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.2.dp, border, RoundedCornerShape(8.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun DemoTreePill(
    label: String,
    accent: Color,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .alpha(alpha)
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.20f))
            .border(1.dp, accent, RoundedCornerShape(8.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
