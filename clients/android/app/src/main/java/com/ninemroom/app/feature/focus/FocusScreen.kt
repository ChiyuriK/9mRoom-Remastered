package com.ninemroom.app.feature.focus

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninemroom.app.NineRoomApplication
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.data.FocusPhase
import com.ninemroom.app.ui.CleanSlider
import com.ninemroom.app.ui.GlassSegmentedControl
import com.ninemroom.app.ui.glassCardBorder
import com.ninemroom.app.ui.glassCardColors
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun FocusScreen(onTimerChanged: () -> Unit) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as NineRoomApplication }
    val focusTimer = app.focusTimer
    val settings = remember { AppSettings(context) }
    val state by focusTimer.state.collectAsStateWithLifecycle()
    val todayFocusSeconds by app.roomController.todayFocusSeconds.collectAsStateWithLifecycle()
    var showDurationDialog by remember { mutableStateOf(false) }
    var immersiveOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        app.roomController.refreshTodayFocusSeconds(forceRefreshStudy = true)
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            GlassSegmentedControl(
                options = listOf("专注", "休息"),
                selectedIndex = if (state.isBreak) 1 else 0,
                enabled = !state.running,
                onSelect = { idx ->
                    focusTimer.setPhase(if (idx == 0) FocusPhase.FOCUS else FocusPhase.BREAK)
                },
            )
        }

        item {
            TimerRing(
                remainingSeconds = state.remainingSeconds,
                totalSeconds = state.durationSeconds,
                running = state.running,
                phase = state.phase,
                onClick = { showDurationDialog = true },
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        when {
                            state.running -> focusTimer.pause()
                            state.remainingSeconds in 1 until state.durationSeconds -> focusTimer.resume()
                            else -> focusTimer.startCurrent()
                        }
                        onTimerChanged()
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier.weight(1.15f),
                ) {
                    Icon(
                        if (state.running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        when {
                            state.running -> "暂停"
                            state.remainingSeconds in 1 until state.durationSeconds -> "继续"
                            else -> "开始"
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                OutlinedButton(
                    onClick = {
                        focusTimer.reset()
                        onTimerChanged()
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier.weight(0.95f),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("重置", maxLines = 1, softWrap = false)
                }
                Surface(
                    shape = CircleShape,
                    color = com.ninemroom.app.ui.theme.LocalPresetAtmosphere.current.canvasGlass,
                    border = glassCardBorder(),
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .clickable { immersiveOpen = true },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Fullscreen,
                            contentDescription = "全屏沉浸",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCard("今日专注", formatFocus(todayFocusSeconds), Modifier.weight(1f))
                StatCard(
                    if (state.isBreak) "休息时长" else "本轮专注",
                    "${state.durationSeconds / 60} 分钟",
                    Modifier.weight(1f),
                )
            }
        }

        item {
            Text(
                "已完成 ${state.completedRounds} 轮",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showDurationDialog) {
        FocusDurationDialog(
            focusMinutes = (state.focusDurationSeconds / 60).coerceIn(1, 180),
            breakMinutes = (state.breakDurationSeconds / 60).coerceIn(1, 60),
            cycleEnabled = state.cycleEnabled,
            running = state.running,
            onDismiss = { showDurationDialog = false },
            onConfirm = { focus, rest, cycle ->
                focusTimer.applySettings(focus, rest, cycle)
                onTimerChanged()
                showDurationDialog = false
            },
        )
    }

    if (immersiveOpen) {
        ImmersiveFocusDialog(
            settings = settings,
            remainingSeconds = state.remainingSeconds,
            totalSeconds = state.durationSeconds,
            running = state.running,
            phase = state.phase,
            phaseName = state.phaseName,
            onToggle = {
                when {
                    state.running -> focusTimer.pause()
                    state.remainingSeconds in 1 until state.durationSeconds -> focusTimer.resume()
                    else -> focusTimer.startCurrent()
                }
                onTimerChanged()
            },
            onReset = {
                focusTimer.reset()
                onTimerChanged()
            },
            onDismiss = { immersiveOpen = false },
        )
    }
}

@Composable
private fun ImmersiveFocusDialog(
    settings: AppSettings,
    remainingSeconds: Int,
    totalSeconds: Int,
    running: Boolean,
    phase: FocusPhase,
    phaseName: String,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var bgMenuOpen by remember { mutableStateOf(false) }
    var bgMode by remember { mutableStateOf(settings.immersiveBgMode) }
    var bgPath by remember { mutableStateOf(settings.immersiveCustomImagePath) }
    var dimPct by remember { mutableIntStateOf(settings.immersiveDimPercent) }
    var blurPx by remember { mutableIntStateOf(settings.immersiveBlurPx) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
                val dest = File(dir, "immersive-${System.currentTimeMillis()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                settings.immersiveCustomImagePath = dest.absolutePath
                settings.immersiveBgMode = "uploaded"
                bgPath = dest.absolutePath
                bgMode = "uploaded"
            }
        }
    }

    val customBitmap = remember(bgMode, bgPath) {
        if (bgMode == "uploaded" && bgPath.isNotBlank()) {
            runCatching {
                val f = File(bgPath)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }.getOrNull()
        } else {
            null
        }
    }

    val progress = if (totalSeconds <= 0) 0f else remainingSeconds / totalSeconds.toFloat()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF111216))) {
            val bgMod = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0 && bgMode != "minimal") {
                        Modifier.blur(blurPx.dp)
                    } else {
                        Modifier
                    },
                )
            if (customBitmap != null) {
                Image(
                    bitmap = customBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = bgMod,
                )
            } else {
                val bgBrush = when (bgMode) {
                    "midnight" -> Brush.linearGradient(listOf(Color(0xFF050914), Color(0xFF0F1D3A), Color(0xFF1B3158)))
                    "minimal" -> Brush.linearGradient(listOf(Color(0xFF111216), Color(0xFF111216)))
                    else -> Brush.linearGradient(listOf(Color(0xFF1D112B), Color(0xFF4B2554), Color(0xFFB45B74), Color(0xFFF0A594)))
                }
                Box(modifier = bgMod.background(bgBrush))
            }

            if (bgMode != "minimal") {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimPct / 100f)),
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 42.dp, end = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x6614141A),
                    contentColor = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { bgMenuOpen = !bgMenuOpen },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("背景", fontSize = 13.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0x6614141A),
                    contentColor = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onDismiss),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "退出沉浸", modifier = Modifier.size(16.dp))
                        Text("退出", fontSize = 13.sp)
                    }
                }
            }

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (phase == FocusPhase.BREAK) "休息中" else "沉浸专注中",
                    color = Color.White.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 20.dp),
                )

                Box(modifier = Modifier.size(304.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val rOuter = size.minDimension / 2f - 4.dp.toPx()
                        for (i in 0 until 60) {
                            val angle = (i * 6.0 - 90.0) * PI / 180.0
                            val major = i % 5 == 0
                            val rInner = rOuter - (if (major) 10.dp.toPx() else 6.dp.toPx())
                            drawLine(
                                color = Color.White.copy(alpha = if (major) 0.58f else 0.26f),
                                start = Offset((cx + cos(angle) * rOuter).toFloat(), (cy + sin(angle) * rOuter).toFloat()),
                                end = Offset((cx + cos(angle) * rInner).toFloat(), (cy + sin(angle) * rInner).toFloat()),
                                strokeWidth = if (major) 2.dp.toPx() else 1.2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                        val stroke = 10.dp.toPx()
                        val ringInset = 22.dp.toPx()
                        val ringSize = size.minDimension - ringInset * 2
                        drawArc(
                            color = Color.White.copy(alpha = 0.24f),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(ringInset, ringInset),
                            size = Size(ringSize, ringSize),
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = Color.White,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            topLeft = Offset(ringInset, ringInset),
                            size = Size(ringSize, ringSize),
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    Text(
                        "%02d:%02d".format(remainingSeconds / 60, remainingSeconds % 60),
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        "%02d:00".format((totalSeconds / 60).coerceAtLeast(1)),
                        fontSize = 16.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp),
                    )
                }

                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onToggle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.92f),
                            contentColor = Color(0xFF18181D),
                        ),
                    ) {
                        Text(if (running) "暂停$phaseName" else "继续$phaseName")
                    }
                    OutlinedButton(
                        onClick = onReset,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) {
                        Text("重置")
                    }
                }
            }

            if (bgMenuOpen) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 92.dp, end = 20.dp)
                        .width(290.dp),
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
                            Text("自定义沉浸背景", style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = { imagePicker.launch("image/*") }) {
                                Text("选本地图")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("twilight" to "暮樱晚霞", "midnight" to "深夜星海", "minimal" to "极简暗幕").forEach { (id, lbl) ->
                                FilterChip(
                                    selected = bgMode == id,
                                    onClick = {
                                        bgMode = id
                                        settings.immersiveBgMode = id
                                    },
                                    label = { Text(lbl, fontSize = 12.sp) },
                                )
                            }
                        }
                        Text("遮罩暗度 $dimPct%", style = MaterialTheme.typography.labelMedium)
                        CleanSlider(
                            value = dimPct.toFloat(),
                            onValueChange = {
                                val snapped = ((it / 5f).roundToInt() * 5).coerceIn(0, 75)
                                dimPct = snapped
                                settings.immersiveDimPercent = snapped
                            },
                            valueRange = 0f..75f,
                        )
                        Text("背景模糊 ${blurPx}px", style = MaterialTheme.typography.labelMedium)
                        CleanSlider(
                            value = blurPx.toFloat(),
                            onValueChange = {
                                val snapped = ((it / 2f).roundToInt() * 2).coerceIn(0, 24)
                                blurPx = snapped
                                settings.immersiveBlurPx = snapped
                            },
                            valueRange = 0f..24f,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhaseSelector(
    focusSelected: Boolean,
    enabled: Boolean,
    onFocus: () -> Unit,
    onBreak: () -> Unit,
) {
    val focusColor = MaterialTheme.colorScheme.tertiary
    val breakColor = MaterialTheme.colorScheme.primary
    val indicatorColor by animateColorAsState(
        targetValue = if (focusSelected) focusColor else breakColor,
        animationSpec = tween(220),
        label = "phase-indicator-color",
    )
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        val segmentWidth = (maxWidth - 12.dp) / 2
        val indicatorOffset by animateDpAsState(
            targetValue = 4.dp + if (focusSelected) 0.dp else segmentWidth + 4.dp,
            animationSpec = tween(220),
            label = "phase-indicator-offset",
        )
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset, y = 4.dp)
                .width(segmentWidth)
                .height(maxHeight - 8.dp)
                .clip(CircleShape)
                .background(indicatorColor),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PhaseSegment(
                label = "专注",
                selected = focusSelected,
                enabled = enabled,
                selectedContentColor = MaterialTheme.colorScheme.onTertiary,
                onClick = onFocus,
                modifier = Modifier.weight(1f),
            )
            PhaseSegment(
                label = "休息",
                selected = !focusSelected,
                enabled = enabled,
                selectedContentColor = MaterialTheme.colorScheme.onPrimary,
                onClick = onBreak,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PhaseSegment(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    selectedContentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) selectedContentColor else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "phase-label-color",
    )
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
        )
    }
}

@Composable
private fun TimerRing(
    remainingSeconds: Int,
    totalSeconds: Int,
    running: Boolean,
    phase: FocusPhase,
    onClick: () -> Unit,
) {
    val progress = if (totalSeconds <= 0) 0f else remainingSeconds / totalSeconds.toFloat()
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = if (phase == FocusPhase.BREAK) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(276.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val rOuter = size.minDimension / 2f - 4.dp.toPx()
            for (i in 0 until 60) {
                val angle = (i * 6.0 - 90.0) * PI / 180.0
                val major = i % 5 == 0
                val rInner = rOuter - (if (major) 9.dp.toPx() else 5.dp.toPx())
                drawLine(
                    color = tickColor.copy(alpha = if (major) 0.52f else 0.24f),
                    start = Offset((cx + cos(angle) * rOuter).toFloat(), (cy + sin(angle) * rOuter).toFloat()),
                    end = Offset((cx + cos(angle) * rInner).toFloat(), (cy + sin(angle) * rInner).toFloat()),
                    strokeWidth = if (major) 1.8.dp.toPx() else 1.1.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            val stroke = 10.dp.toPx()
            val ringInset = 20.dp.toPx()
            val ringSize = size.minDimension - ringInset * 2
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(ringInset, ringInset),
                size = Size(ringSize, ringSize),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(ringInset, ringInset),
                size = Size(ringSize, ringSize),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }

        // 主数字严格居中于圆心，状态副标题与提示独立置于下方，避免把数字顶偏
        Text(
            "%02d:%02d".format(remainingSeconds / 60, remainingSeconds % 60),
            fontSize = 56.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                when {
                    running && phase == FocusPhase.BREAK -> "休息中"
                    running -> "专注中"
                    remainingSeconds == 0 -> "已完成"
                    remainingSeconds < totalSeconds && phase == FocusPhase.BREAK -> "休息暂停"
                    remainingSeconds < totalSeconds -> "已暂停"
                    phase == FocusPhase.BREAK -> "休息准备"
                    else -> "准备开始"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!running) {
                Text(
                    "点击表盘调整时长",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun FocusDurationDialog(
    focusMinutes: Int,
    breakMinutes: Int,
    cycleEnabled: Boolean,
    running: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (focus: Int, rest: Int, cycle: Boolean) -> Unit,
) {
    var focusText by remember(focusMinutes) { mutableStateOf(focusMinutes.toString()) }
    var breakText by remember(breakMinutes) { mutableStateOf(breakMinutes.toString()) }
    var cycle by remember(cycleEnabled) { mutableStateOf(cycleEnabled) }
    val focus = focusText.toIntOrNull()
    val rest = breakText.toIntOrNull()
    val focusValid = focus != null && focus in 1..180
    val breakValid = rest != null && rest in 1..60
    val valid = focusValid && (!cycle || breakValid)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("专注设置") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (running) {
                    Text(
                        "应用后会停止当前计时。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text("自定义专注时长", style = MaterialTheme.typography.titleSmall)
                listOf(15, 25, 45, 60, 90, 120).chunked(3).forEach { presets ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = focusText == preset.toString(),
                                onClick = { focusText = preset.toString() },
                                label = { Text("$preset 分") },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = focusText,
                    onValueChange = { value ->
                        focusText = value.filter(Char::isDigit).take(3)
                    },
                    label = { Text("专注分钟") },
                    singleLine = true,
                    isError = focusText.isNotBlank() && !focusValid,
                    supportingText = {
                        if (focusText.isBlank() || !focusValid) {
                            Text("请输入 1–180 分钟")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "专注休息时钟循环模式",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            "专注结束后自动开始休息，休息结束后自动开始下一轮专注。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = cycle,
                        onCheckedChange = { cycle = it },
                    )
                }

                if (cycle) {
                    Text("自定义休息时长", style = MaterialTheme.typography.titleSmall)
                    listOf(5, 10, 15, 20, 30, 45).chunked(3).forEach { presets ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            presets.forEach { preset ->
                                FilterChip(
                                    selected = breakText == preset.toString(),
                                    onClick = { breakText = preset.toString() },
                                    label = { Text("$preset 分") },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = breakText,
                        onValueChange = { value ->
                            breakText = value.filter(Char::isDigit).take(3)
                        },
                        label = { Text("休息分钟") },
                        singleLine = true,
                        isError = breakText.isNotBlank() && !breakValid,
                        supportingText = {
                            if (breakText.isBlank() || !breakValid) {
                                Text("请输入 1–60 分钟")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onConfirm(
                        focus ?: focusMinutes,
                        rest ?: breakMinutes,
                        cycle,
                    )
                },
            ) {
                Text("应用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

private fun formatFocus(seconds: Long): String {
    if (seconds <= 0) return "0 分钟"
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes 分钟" else "${minutes / 60} 小时 ${minutes % 60} 分"
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        colors = glassCardColors(),
        border = glassCardBorder(),
        shape = MaterialTheme.shapes.large,
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
