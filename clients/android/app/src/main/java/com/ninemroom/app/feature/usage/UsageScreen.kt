package com.ninemroom.app.feature.usage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ninemroom.app.NineRoomApplication
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.data.ForegroundAppReader
import com.ninemroom.app.data.HeatmapDayEntry
import com.ninemroom.app.data.LocalUsageDayTotal
import com.ninemroom.app.data.LocalUsageSummary
import com.ninemroom.app.data.RemoteUsageDailyEntry
import com.ninemroom.app.data.SyncApi
import com.ninemroom.app.data.UsageTimelineReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private data class DisplayCategoryRow(
    val categoryId: String,
    val label: String,
    val seconds: Long,
    val ratio: Float,
    val color: Color,
)

private data class DisplayAppRow(
    val appId: String,
    val name: String,
    val categoryId: String,
    val categoryLabel: String,
    val seconds: Long,
    val ratio: Float,
    val color: Color,
)

private data class DisplayDeviceRow(
    val name: String,
    val typeLabel: String,
    val seconds: Long,
    val hint: String,
)

private fun categoryColor(categoryId: String): Color = when (categoryId.lowercase(Locale.US)) {
    "coding" -> Color(0xFF4F8CFF)
    "writing" -> Color(0xFF34C77B)
    "reading" -> Color(0xFF26B8B8)
    "meeting" -> Color(0xFF9A6BFF)
    "media" -> Color(0xFFFF6B6B)
    "game" -> Color(0xFFE85285)
    "browsing" -> Color(0xFFF5B82E)
    "social" -> Color(0xFF38BDF8)
    "life" -> Color(0xFFFB923C)
    else -> Color(0xFF8B95A5)
}

private val IntensityScaleColors = listOf(
    Color(0xFF60A5FA), // 轻度
    Color(0xFF4F8CFF), // 中度
    Color(0xFF8B5CF6), // 高度
    Color(0xFFFF785A), // 满载
)

private fun hourIntensityColor(seconds: Long, emptyColor: Color): Color = when {
    seconds <= 0L -> emptyColor
    seconds < 15 * 60L -> IntensityScaleColors[0]
    seconds < 35 * 60L -> IntensityScaleColors[1]
    seconds < 50 * 60L -> IntensityScaleColors[2]
    else -> IntensityScaleColors[3]
}

private fun dayIntensityColor(ratio: Float, seconds: Long, emptyColor: Color): Color = when {
    seconds <= 0L -> emptyColor
    ratio < 0.30f -> IntensityScaleColors[0]
    ratio < 0.60f -> IntensityScaleColors[1]
    ratio < 0.85f -> IntensityScaleColors[2]
    else -> IntensityScaleColors[3]
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsageScreen(
    serverUrl: String,
    onRequestUsageAccess: () -> Unit,
    onOpenAppRules: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as NineRoomApplication
    val settings = remember { AppSettings(context) }
    val foregroundReader = remember { ForegroundAppReader(context) }
    val reader = remember { UsageTimelineReader(context, foregroundReader, app.appRuleStore) }
    val syncApi = remember { SyncApi() }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember { mutableStateOf(reader.hasPermission()) }
    var selectedRange by remember { mutableStateOf("today") }
    var selectedHour by remember { mutableStateOf<Int?>(null) }
    var localToday by remember { mutableStateOf<LocalUsageSummary?>(null) }
    var localWeek by remember { mutableStateOf<LocalUsageSummary?>(null) }
    var localDayTotals by remember { mutableStateOf<List<LocalUsageDayTotal>>(emptyList()) }
    var remoteEntries by remember { mutableStateOf<List<RemoteUsageDailyEntry>>(emptyList()) }
    var remoteHeatmap by remember { mutableStateOf<List<HeatmapDayEntry>>(emptyList()) }
    var pickingAppCategory by remember { mutableStateOf<DisplayAppRow?>(null) }

    var syncServerInput by remember { mutableStateOf(settings.syncServerUrl) }
    var syncKeyInput by remember { mutableStateOf(settings.syncKey) }
    var boundSyncKey by remember { mutableStateOf(settings.syncKey) }
    val effectiveSyncServer = syncServerInput.trim().ifBlank { serverUrl.trim() }
    var syncUsageEnabled by remember { mutableStateOf(settings.syncUsageEnabled) }
    var showMerged by remember { mutableStateOf(settings.usageShowMerged) }
    var isSyncing by remember { mutableStateOf(false) }
    var syncStatus by remember {
        mutableStateOf(
            if (settings.syncKey.isNotBlank()) "已配置同步码，等待同步…" else "未绑定同步码（纯本地模式）",
        )
    }

    fun categoryLabel(id: String): String {
        app.appCategoryStore.find(id)?.name?.takeIf { it.isNotBlank() }?.let { return it }
        return when (id.lowercase(Locale.US)) {
            "coding" -> "编程"
            "writing" -> "写作"
            "reading" -> "阅读"
            "meeting" -> "会议"
            "media" -> "影音"
            "game" -> "游戏"
            "browsing" -> "浏览"
            "social" -> "社交"
            "life" -> "生活"
            else -> "其他"
        }
    }

    suspend fun reloadLocal() {
        val permitted = reader.hasPermission()
        hasPermission = permitted
        if (!permitted) return
        val (todaySum, weekPair) = withContext(Dispatchers.IO) {
            val today = reader.readDay(0)
            val week = reader.readRecentRange(7)
            today to week
        }
        localToday = todaySum
        localWeek = weekPair.first
        localDayTotals = weekPair.second
    }

    suspend fun syncWithServer(silent: Boolean = false) {
        val key = boundSyncKey.trim()
        val targetServer = syncServerInput.trim().ifBlank { serverUrl.trim() }
        if (key.isBlank() || targetServer.isBlank() || isSyncing) return
        isSyncing = true
        if (!silent) syncStatus = "正在同步多端屏幕时间…"
        try {
            reloadLocal()
            val today = localToday
            val todayKey = reader.todayKey()
            if (syncUsageEnabled && today != null) {
                syncApi.putUsageDaily(
                    serverUrl = targetServer,
                    syncKey = key,
                    date = todayKey,
                    deviceId = settings.clientId,
                    summary = today,
                )
            }
            val entries = syncApi.getUsageDaily(targetServer, key, days = 7)
            val overview = syncApi.getOverview(targetServer, key)
            val heatmap = runCatching { syncApi.getHeatmap(targetServer, key, days = 90) }.getOrDefault(emptyList())
            remoteEntries = entries
            remoteHeatmap = heatmap
            val count = overview?.devices?.size ?: 1
            val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Calendar.getInstance().time)
            syncStatus = "已同步 · $count 台设备 · $timeText"
        } catch (e: Exception) {
            syncStatus = "同步失败：${e.message ?: "网络异常"}"
        } finally {
            isSyncing = false
        }
    }

    LaunchedEffect(Unit) {
        reloadLocal()
        if (boundSyncKey.isNotBlank() && syncUsageEnabled && serverUrl.isNotBlank()) {
            syncWithServer(silent = true)
        }
    }

    val todayKey = remember { reader.todayKey() }
    val weekStartKey = remember(localDayTotals) { localDayTotals.firstOrNull()?.date ?: todayKey }
    val activeLocal = if (selectedRange == "today") localToday else localWeek
    val useMerged = boundSyncKey.isNotBlank() && showMerged && remoteEntries.isNotEmpty()
    val otherEntries = remember(remoteEntries, selectedRange, useMerged, todayKey, weekStartKey) {
        if (!useMerged) {
            emptyList()
        } else {
            remoteEntries.filter { entry ->
                entry.deviceId != settings.clientId &&
                    if (selectedRange == "today") {
                        entry.date == todayKey
                    } else {
                        entry.date >= weekStartKey && entry.date <= todayKey
                    }
            }
        }
    }

    val localSeconds = activeLocal?.totalSeconds ?: 0L
    val totalSeconds = localSeconds + otherEntries.sumOf { it.totalSeconds }

    val mergedCategories = remember(activeLocal, otherEntries, totalSeconds) {
        val map = mutableMapOf<String, Long>()
        activeLocal?.categories?.forEach { map[it.category] = (map[it.category] ?: 0L) + it.seconds }
        otherEntries.forEach { entry ->
            entry.categories.forEach { (k, v) -> map[k] = (map[k] ?: 0L) + v }
        }
        val denom = totalSeconds.coerceAtLeast(1L).toFloat()
        map.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .map { (k, v) ->
                DisplayCategoryRow(
                    categoryId = k,
                    label = categoryLabel(k),
                    seconds = v,
                    ratio = (v / denom).coerceIn(0f, 1f),
                    color = categoryColor(k),
                )
            }
    }

    val mergedApps = remember(activeLocal, otherEntries) {
        val map = mutableMapOf<String, Triple<String, String, Long>>()
        activeLocal?.topApps?.forEach { appItem ->
            val prev = map[appItem.appId]
            map[appItem.appId] = Triple(appItem.name, appItem.category, (prev?.third ?: 0L) + appItem.seconds)
        }
        otherEntries.forEach { entry ->
            entry.topApps.forEach { appItem ->
                val resolvedCat = if (appItem.category.equals("other", ignoreCase = true)) {
                    foregroundReader.inferCategoryByName(appItem.appId, appItem.name)
                } else {
                    appItem.category
                }
                val prev = map[appItem.appId]
                val effectiveCat = when {
                    prev != null && prev.second != "other" -> prev.second
                    resolvedCat != "other" -> resolvedCat
                    else -> prev?.second ?: resolvedCat
                }
                map[appItem.appId] = Triple(
                    prev?.first ?: appItem.name,
                    effectiveCat,
                    (prev?.third ?: 0L) + appItem.seconds,
                )
            }
        }
        val sorted = map.entries
            .filter { it.value.third > 0L }
            .sortedByDescending { it.value.third }
            .take(15)
        val maxSec = (sorted.firstOrNull()?.value?.third ?: 1L).coerceAtLeast(1L).toFloat()
        sorted.map { (appId, info) ->
            DisplayAppRow(
                appId = appId,
                name = info.first,
                categoryId = info.second,
                categoryLabel = categoryLabel(info.second),
                seconds = info.third,
                ratio = (info.third / maxSec).coerceIn(0f, 1f),
                color = categoryColor(info.second),
            )
        }
    }

    val mergedWeekDays = remember(localDayTotals, remoteEntries, useMerged) {
        val remoteByDate = if (useMerged) {
            remoteEntries
                .filter { it.deviceId != settings.clientId }
                .groupBy { it.date }
                .mapValues { (_, list) -> list.sumOf { it.totalSeconds } }
        } else {
            emptyMap()
        }
        localDayTotals.map { day ->
            LocalUsageDayTotal(day.date, day.totalSeconds + (remoteByDate[day.date] ?: 0L))
        }.reversed()
    }

    val deviceRows = remember(boundSyncKey, activeLocal, otherEntries) {
        if (boundSyncKey.isBlank()) {
            emptyList()
        } else {
            buildList {
                add(
                    DisplayDeviceRow(
                        name = "${SyncApi.defaultDeviceName()}（本机）",
                        typeLabel = "Android",
                        seconds = localSeconds,
                        hint = "系统级精确统计",
                    ),
                )
                otherEntries.groupBy { it.deviceId }.forEach { (_, list) ->
                    val latest = list.maxByOrNull { it.updatedAt } ?: return@forEach
                    add(
                        DisplayDeviceRow(
                            name = latest.deviceName.ifBlank { latest.deviceId },
                            typeLabel = if (latest.deviceType.equals("windows", true)) "Windows" else "Android",
                            seconds = list.sumOf { it.totalSeconds },
                            hint = "云端摘要",
                        ),
                    )
                }
            }
        }
    }

    val emptyBarColor = MaterialTheme.colorScheme.surfaceVariant

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("屏幕统计", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "自动识别应用分类，支持 PC 与手机多端合并",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row {
                    IconButton(onClick = { scope.launch { reloadLocal() } }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                    if (boundSyncKey.isNotBlank()) {
                        IconButton(
                            enabled = !isSyncing,
                            onClick = { scope.launch { syncWithServer(silent = false) } },
                        ) {
                            Icon(Icons.Outlined.Sync, contentDescription = "同步")
                        }
                    }
                }
            }
        }

        if (!hasPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "需要「使用情况访问权限」",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            "开启后可读取系统精确应用使用时间，并为后续 RSIP 手机国策自动化提供数据基础。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Button(onClick = onRequestUsageAccess) {
                            Text("前往授权")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedRange == "today",
                        onClick = { selectedRange = "today" },
                        label = { Text("今天") },
                    )
                    FilterChip(
                        selected = selectedRange == "week",
                        onClick = { selectedRange = "week" },
                        label = { Text("近 7 天") },
                    )
                }
                if (boundSyncKey.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "合并多设备",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = showMerged,
                            onCheckedChange = {
                                showMerged = it
                                settings.usageShowMerged = it
                            },
                        )
                    }
                }
            }
        }

        // 总览卡 + 多色分类堆叠色带
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (selectedRange == "today") "今日屏幕使用时长" else "近 7 天屏幕使用时长",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        formatDuration(totalSeconds),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val topCat = mergedCategories.firstOrNull()
                    val subtitle = buildString {
                        if (otherEntries.isNotEmpty()) {
                            append("本机 ${formatDuration(localSeconds)} · 已合并多设备")
                        } else {
                            append("仅本机统计")
                        }
                        if (topCat != null) {
                            append(" · 主要分类：${topCat.label}")
                        }
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (mergedCategories.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        // 多色分类堆叠条
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(emptyBarColor),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            mergedCategories
                                .filter { it.ratio >= 0.02f }
                                .forEach { cat ->
                                    Box(
                                        modifier = Modifier
                                            .weight(cat.ratio.coerceAtLeast(0.02f))
                                            .fillMaxHeight()
                                            .background(cat.color),
                                    )
                                }
                        }
                        // 紧凑色块图例
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            mergedCategories.take(5).forEach { cat ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(cat.color),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        "${cat.label} ${"%.0f%%".format(cat.ratio * 100f)}",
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

        // 24 小时四档热力色阶柱图（可点选查看任意小时明细）
        if (selectedRange == "today" && localToday != null) {
            item {
                val hourly = localToday!!.hourlySeconds
                val maxHour = hourly.maxOrNull()?.coerceAtLeast(60L) ?: 60L
                val peakHour = hourly.indices.maxByOrNull { hourly[it] } ?: 0
                val inspectedHour = selectedHour ?: peakHour
                val inspectedSec = hourly.getOrElse(inspectedHour) { 0L }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("24 小时活跃色阶", style = MaterialTheme.typography.titleMedium)
                            IntensityLegend()
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "%02d:00 – %02d:59".format(inspectedHour, inspectedHour),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    if (selectedHour == null && inspectedSec > 0L) {
                                        "今日峰值 · ${formatDuration(inspectedSec)}"
                                    } else {
                                        formatDuration(inspectedSec)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = hourIntensityColor(inspectedSec, MaterialTheme.colorScheme.onSurfaceVariant),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        // 柱体区与 X 轴刻度彻底分离，确保所有柱子底部严格齐平在基准线上
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(84.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                for (hour in 0 until 24) {
                                    val sec = hourly[hour]
                                    val barDp = if (sec <= 0L) 3.dp else (8f + (sec.toFloat() / maxHour) * 72f).dp
                                    val isSelected = hour == inspectedHour
                                    val barColor = hourIntensityColor(sec, emptyBarColor)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clickable { selectedHour = hour },
                                        contentAlignment = Alignment.BottomCenter,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(barDp)
                                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                                .background(
                                                    if (isSelected) barColor else barColor.copy(alpha = 0.78f),
                                                ),
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                listOf("00", "04", "08", "12", "16", "20", "23").forEach { tick ->
                                    Text(
                                        text = tick,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 分类占比（专属色系）
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("分类占比", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = onOpenAppRules) {
                            Text("调整分类")
                        }
                    }
                    if (mergedCategories.isEmpty()) {
                        Text(
                            "暂无统计数据",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        mergedCategories.forEach { cat ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(cat.color),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(cat.label, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Text(
                                        "${formatDuration(cat.seconds)} · ${"%.0f%%".format(cat.ratio * 100f)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { cat.ratio },
                                    color = cat.color,
                                    trackColor = emptyBarColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top 应用
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("应用排行（Top 15）", style = MaterialTheme.typography.titleMedium)
                    if (mergedApps.isEmpty()) {
                        Text(
                            "暂无应用记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        mergedApps.forEach { appItem ->
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(appItem.color),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            appItem.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            color = appItem.color.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { pickingAppCategory = appItem },
                                        ) {
                                            Text(
                                                "${appItem.categoryLabel} ▾",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = appItem.color,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        formatDuration(appItem.seconds),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { appItem.ratio },
                                    color = appItem.color,
                                    trackColor = emptyBarColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 近 90 天专注热力图
        item {
            val heatDays = remember(remoteHeatmap, localDayTotals) {
                if (remoteHeatmap.isNotEmpty()) {
                    remoteHeatmap.takeLast(91)
                } else {
                    val cal = Calendar.getInstance()
                    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val localMap = localDayTotals.associateBy { it.date }
                    (90 downTo 0).map { offset ->
                        val c = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -offset) }
                        val d = fmt.format(c.time)
                        val sec = localMap[d]?.totalSeconds ?: 0L
                        val lvl = when {
                            sec <= 0L -> 0
                            sec < 1800L -> 1
                            sec < 5400L -> 2
                            sec < 10800L -> 3
                            else -> 4
                        }
                        HeatmapDayEntry(d, sec, sec, lvl)
                    }
                }
            }
            val primaryColor = MaterialTheme.colorScheme.primary
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("专注热力（近 90 天）", style = MaterialTheme.typography.titleMedium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text("低", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            listOf(0.14f, 0.32f, 0.55f, 0.78f, 1.0f).forEach { a ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (a < 0.2f) emptyBarColor else primaryColor.copy(alpha = a)),
                                )
                            }
                            Text("高", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    val weeks = remember(heatDays) { heatDays.chunked(7) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        weeks.forEach { week ->
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                week.forEach { day ->
                                    val cellColor = when (day.level) {
                                        1 -> primaryColor.copy(alpha = 0.30f)
                                        2 -> primaryColor.copy(alpha = 0.55f)
                                        3 -> primaryColor.copy(alpha = 0.80f)
                                        4 -> primaryColor
                                        else -> emptyBarColor
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(12.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(cellColor),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 近 7 天趋势（色阶进度条）
        if (mergedWeekDays.isNotEmpty()) {
            item {
                val maxDay = mergedWeekDays.maxOfOrNull { it.totalSeconds }?.coerceAtLeast(60L) ?: 60L
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("近 7 天活跃趋势", style = MaterialTheme.typography.titleMedium)
                            IntensityLegend()
                        }
                        mergedWeekDays.forEach { day ->
                            val ratio = (day.totalSeconds.toFloat() / maxDay).coerceIn(0f, 1f)
                            val barColor = dayIntensityColor(ratio, day.totalSeconds, emptyBarColor)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (day.date == todayKey) "今天" else day.date.takeLast(5),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (day.date == todayKey) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.width(52.dp),
                                )
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    color = barColor,
                                    trackColor = emptyBarColor,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = formatDuration(day.totalSeconds),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    modifier = Modifier.width(78.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 多设备明细
        if (deviceRows.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("多设备明细", style = MaterialTheme.typography.titleMedium)
                        deviceRows.forEachIndexed { idx, row ->
                            if (idx > 0) HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(row.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${row.typeLabel} · ${row.hint}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(formatDuration(row.seconds), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }

        // 个人同步码（Sync Key）设置卡片
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("个人同步码（Sync Key）", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "在 Windows 和 Android 端填入同一个同步码，即可跨设备合并每日屏幕时间（服务端仅存哈希，不上传详细时间轴）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("同步每日摘要到服务端", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = syncUsageEnabled,
                            onCheckedChange = {
                                syncUsageEnabled = it
                                settings.syncUsageEnabled = it
                            },
                        )
                    }
                    OutlinedTextField(
                        value = syncServerInput,
                        onValueChange = {
                            syncServerInput = it
                            settings.syncServerUrl = it
                        },
                        label = { Text("独立同步服务器（选填）") },
                        placeholder = { Text("留空复用自习室，如 http://192.168.1.10:8080") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = syncKeyInput,
                        onValueChange = { syncKeyInput = it },
                        label = { Text("同步码（9mr_...）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !isSyncing && effectiveSyncServer.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    isSyncing = true
                                    syncStatus = "正在生成同步码…"
                                    try {
                                        val key = syncApi.createSpace(effectiveSyncServer, settings.clientId)
                                        settings.syncKey = key
                                        syncKeyInput = key
                                        boundSyncKey = key
                                        clipboard.setText(AnnotatedString(key))
                                        syncStatus = "已生成并复制同步码"
                                        isSyncing = false
                                        syncWithServer(silent = false)
                                    } catch (e: Exception) {
                                        syncStatus = "生成失败：${e.message ?: "网络异常"}"
                                        isSyncing = false
                                    }
                                }
                            },
                        ) {
                            Text("生成同步码")
                        }
                        FilledTonalButton(
                            enabled = !isSyncing && syncKeyInput.isNotBlank() && effectiveSyncServer.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    isSyncing = true
                                    syncStatus = "正在校验同步码…"
                                    try {
                                        val candidate = syncKeyInput.trim()
                                        val overview = syncApi.getOverview(effectiveSyncServer, candidate)
                                        if (overview == null || !overview.valid) {
                                            syncStatus = "同步码无效或不属于当前服务器"
                                            isSyncing = false
                                        } else {
                                            settings.syncKey = candidate
                                            boundSyncKey = candidate
                                            isSyncing = false
                                            syncWithServer(silent = false)
                                        }
                                    } catch (e: Exception) {
                                        syncStatus = "绑定失败：${e.message ?: "网络异常"}"
                                        isSyncing = false
                                    }
                                }
                            },
                        ) {
                            Text("校验并绑定")
                        }
                    }
                    if (boundSyncKey.isNotBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(boundSyncKey))
                                    syncStatus = "已复制同步码到剪贴板"
                                },
                            ) {
                                Text("复制同步码")
                            }
                            TextButton(
                                onClick = {
                                    settings.syncKey = ""
                                    syncKeyInput = ""
                                    boundSyncKey = ""
                                    remoteEntries = emptyList()
                                    syncStatus = "已解绑同步码（纯本地模式）"
                                },
                            ) {
                                Text("解绑")
                            }
                        }
                    }
                    Text(
                        syncStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    pickingAppCategory?.let { target ->
        val categoryChoices = listOf(
            "coding" to "编程",
            "writing" to "写作",
            "reading" to "阅读",
            "meeting" to "会议",
            "browsing" to "浏览",
            "social" to "社交",
            "media" to "影音",
            "game" to "游戏",
            "life" to "生活",
            "other" to "其他",
        )
        AlertDialog(
            onDismissRequest = { pickingAppCategory = null },
            title = { Text("修改分类：${target.name}") },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categoryChoices.forEach { (id, label) ->
                        FilterChip(
                            selected = target.categoryId.equals(id, ignoreCase = true),
                            onClick = {
                                app.appRuleStore.setCategory(target.appId, id)
                                pickingAppCategory = null
                                scope.launch { reloadLocal() }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingAppCategory = null }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun IntensityLegend() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            "低",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 2.dp),
        )
        IntensityScaleColors.forEach { color ->
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color),
            )
        }
        Text(
            "高",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

private fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return "0 分钟"
    if (seconds < 60L) return "${seconds} 秒"
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    return when {
        hours > 0L && minutes > 0L -> "${hours} 小时 ${minutes} 分"
        hours > 0L -> "${hours} 小时"
        else -> "${minutes} 分钟"
    }
}
