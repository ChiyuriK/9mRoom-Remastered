package com.ninemroom.app.feature.focus

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ScreenRotation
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import android.graphics.Bitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.ninemroom.app.ui.WallpaperCropDialog
import com.ninemroom.app.ui.glassCardBorder
import com.ninemroom.app.ui.glassCardColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
            if (!state.countUp) {
                GlassSegmentedControl(
                    options = listOf("专注", "休息"),
                    selectedIndex = if (state.isBreak) 1 else 0,
                    enabled = !state.running,
                    onSelect = { idx ->
                        focusTimer.setPhase(if (idx == 0) FocusPhase.FOCUS else FocusPhase.BREAK)
                    },
                )
            } else {
                Surface(
                    shape = CircleShape,
                    color = com.ninemroom.app.ui.theme.LocalPresetAtmosphere.current.canvasGlass,
                    border = glassCardBorder(),
                    modifier = Modifier.clickable(enabled = !state.running) { showDurationDialog = true },
                ) {
                    Text(
                        "正计时专注模式",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        item {
            TimerRing(
                displayText = state.display,
                progress = state.progress,
                remainingSeconds = state.remainingSeconds,
                totalSeconds = state.durationSeconds,
                elapsedSeconds = state.elapsedSeconds,
                countUp = state.countUp,
                running = state.running,
                phase = state.phase,
                onClick = { showDurationDialog = true },
            )
        }

        item {
            val isPausedMidway = if (state.countUp) {
                !state.running && state.elapsedSeconds > 0
            } else {
                !state.running && state.remainingSeconds in 1 until state.durationSeconds
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        when {
                            state.running -> focusTimer.pause()
                            isPausedMidway -> focusTimer.resume()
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
                            isPausedMidway -> "继续"
                            else -> "开始"
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                if (state.countUp && (state.running || state.elapsedSeconds > 0)) {
                    OutlinedButton(
                        onClick = {
                            focusTimer.finishCountUp()
                            app.roomController.refreshTodayFocusSeconds(forceRefreshStudy = false)
                            onTimerChanged()
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier.weight(0.95f),
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("完成", maxLines = 1, softWrap = false)
                    }
                } else {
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
                    when {
                        state.countUp -> "计时模式"
                        state.isBreak -> "休息时长"
                        else -> "本轮专注"
                    },
                    if (state.countUp) "正计时" else "${state.durationSeconds / 60} 分钟",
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
            countUpEnabled = state.countUp,
            running = state.running,
            onDismiss = { showDurationDialog = false },
            onConfirm = { focus, rest, cycle, countUp ->
                focusTimer.applySettings(focus, rest, cycle, countUp)
                onTimerChanged()
                showDurationDialog = false
            },
        )
    }

    if (immersiveOpen) {
        val isPausedMidway = if (state.countUp) {
            !state.running && state.elapsedSeconds > 0
        } else {
            !state.running && state.remainingSeconds in 1 until state.durationSeconds
        }
        ImmersiveFocusDialog(
            settings = settings,
            displayText = state.display,
            progress = state.progress,
            totalSeconds = state.durationSeconds,
            elapsedSeconds = state.elapsedSeconds,
            countUp = state.countUp,
            running = state.running,
            phase = state.phase,
            phaseName = state.phaseName,
            onToggle = {
                when {
                    state.running -> focusTimer.pause()
                    isPausedMidway -> focusTimer.resume()
                    else -> focusTimer.startCurrent()
                }
                onTimerChanged()
            },
            onReset = {
                if (state.countUp && (state.running || state.elapsedSeconds > 0)) {
                    focusTimer.finishCountUp()
                    app.roomController.refreshTodayFocusSeconds(forceRefreshStudy = false)
                } else {
                    focusTimer.reset()
                }
                onTimerChanged()
            },
            onDismiss = { immersiveOpen = false },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ImmersiveFocusDialog(
    settings: AppSettings,
    displayText: String,
    progress: Float,
    totalSeconds: Int,
    elapsedSeconds: Int,
    countUp: Boolean,
    running: Boolean,
    phase: FocusPhase,
    phaseName: String,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var bgMenuOpen by remember { mutableStateOf(false) }
    var landscape by remember { mutableStateOf(false) }
    var bgMode by remember { mutableStateOf(settings.immersiveBgMode.ifBlank { "follow" }) }
    var bgPath by remember { mutableStateOf(settings.immersiveCustomImagePath) }
    var dimPct by remember { mutableIntStateOf(settings.immersiveDimPercent) }
    var blurPx by remember { mutableIntStateOf(settings.immersiveBlurPx) }
    val atmosphere = com.ninemroom.app.ui.theme.LocalPresetAtmosphere.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val ringAccent = if (phase == FocusPhase.BREAK && !countUp) {
        MaterialTheme.colorScheme.tertiary
    } else {
        primaryColor
    }

    DisposableEffect(landscape, activity) {
        if (landscape) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { }
    }

    DisposableEffect(Unit) {
        val controller = (context.applicationContext as? NineRoomApplication)?.roomController
        controller?.setImmersiveOverlayHidden(true)
        onDispose {
            controller?.setImmersiveOverlayHidden(false)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val scope = rememberCoroutineScope()
    var pendingImmersiveCropUri by remember { mutableStateOf<Uri?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            pendingImmersiveCropUri = uri
        }
    }

    pendingImmersiveCropUri?.let { cropUri ->
        WallpaperCropDialog(
            uri = cropUri,
            title = "裁剪沉浸背景",
            preferLandscape = landscape,
            onDismiss = { pendingImmersiveCropUri = null },
            onConfirm = { cropped ->
                pendingImmersiveCropUri = null
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
                            val dest = File(dir, "immersive-${System.currentTimeMillis()}.jpg")
                            dest.outputStream().use { out ->
                                cropped.compress(Bitmap.CompressFormat.JPEG, 92, out)
                            }
                            if (!cropped.isRecycled) cropped.recycle()
                            dest.absolutePath
                        }.getOrNull()
                    }
                    if (!saved.isNullOrBlank()) {
                        settings.immersiveCustomImagePath = saved
                        settings.immersiveBgMode = "uploaded"
                        bgPath = saved
                        bgMode = "uploaded"
                    }
                }
            },
            onUseOriginal = {
                pendingImmersiveCropUri = null
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
                            val dest = File(dir, "immersive-${System.currentTimeMillis()}.jpg")
                            context.contentResolver.openInputStream(cropUri)?.use { input ->
                                dest.outputStream().use { output -> input.copyTo(output) }
                            }
                            dest.absolutePath
                        }.getOrNull()
                    }
                    if (!saved.isNullOrBlank()) {
                        settings.immersiveCustomImagePath = saved
                        settings.immersiveBgMode = "uploaded"
                        bgPath = saved
                        bgMode = "uploaded"
                    }
                }
            },
        )
    }

    val mainBgPath = remember(bgMode) { settings.backgroundImagePath }
    val resolvedBitmap = remember(bgMode, bgPath, mainBgPath) {
        val targetPath = when (bgMode) {
            "uploaded" -> bgPath
            "follow" -> mainBgPath
            else -> ""
        }
        if (targetPath.isNotBlank()) {
            runCatching {
                val f = File(targetPath)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }.getOrNull()
        } else {
            null
        }
    }

    val isSecondaryFinish = countUp && (running || elapsedSeconds > 0)
    val subLabel = when {
        countUp -> "正计时"
        else -> "%02d:00".format((totalSeconds / 60).coerceAtLeast(1))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF111216)),
        ) {
            val isWideLandscape = maxWidth > maxHeight
            val bgMod = Modifier
                .fillMaxSize()
                .then(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0 && bgMode != "minimal") {
                        Modifier.blur(blurPx.dp)
                    } else {
                        Modifier
                    },
                )
            if (resolvedBitmap != null) {
                Image(
                    bitmap = resolvedBitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = bgMod,
                )
            } else {
                val bgBrush = when (bgMode) {
                    "follow" -> Brush.linearGradient(
                        listOf(atmosphere.gradStart, atmosphere.gradMid, atmosphere.gradEnd),
                    )
                    "midnight" -> Brush.linearGradient(listOf(Color(0xFF050914), Color(0xFF0F1D3A), Color(0xFF1B3158)))
                    "minimal" -> Brush.linearGradient(listOf(Color(0xFF111216), Color(0xFF111216)))
                    else -> Brush.linearGradient(listOf(Color(0xFF1D112B), Color(0xFF4B2554), Color(0xFFB45B74), Color(0xFFF0A594)))
                }
                Box(modifier = bgMod.background(bgBrush))
            }

            // 跟随主背景且使用浅色渐变时确保深色遮罩足够可读
            val effectiveDim = if (bgMode == "minimal") {
                0f
            } else if (bgMode == "follow" && resolvedBitmap == null) {
                maxOf(dimPct / 100f, 0.36f)
            } else {
                dimPct / 100f
            }
            if (effectiveDim > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = effectiveDim)),
                )
            }

            // 顶栏控制条：横屏切换 / 背景 / 退出，避让状态栏与刘海
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 12.dp, end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x8A14141C),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    contentColor = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { landscape = !landscape },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Outlined.ScreenRotation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(if (landscape) "竖屏" else "横屏", fontSize = 13.sp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x8A14141C),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    contentColor = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { bgMenuOpen = !bgMenuOpen },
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
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x8A14141C),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                    contentColor = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onDismiss),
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

            val dialSize = if (isWideLandscape) 256.dp else 304.dp
            val dialBlock: @Composable () -> Unit = {
                Box(modifier = Modifier.size(dialSize), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val rOuter = size.minDimension / 2f - 4.dp.toPx()
                        for (i in 0 until 60) {
                            val angle = (i * 6.0 - 90.0) * PI / 180.0
                            val major = i % 5 == 0
                            val rInner = rOuter - (if (major) 10.dp.toPx() else 6.dp.toPx())
                            drawLine(
                                color = Color.White.copy(alpha = if (major) 0.62f else 0.28f),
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
                            color = ringAccent,
                            startAngle = -90f,
                            sweepAngle = 360f * progress.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(ringInset, ringInset),
                            size = Size(ringSize, ringSize),
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                    Text(
                        displayText,
                        fontSize = if (displayText.length > 5) 48.sp else if (isWideLandscape) 56.sp else 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        subLabel,
                        fontSize = 15.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (isWideLandscape) 48.dp else 64.dp),
                    )
                }
            }

            val controlsBlock: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onToggle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryColor,
                            contentColor = onPrimaryColor,
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    ) {
                        Text(
                            if (running) "暂停$phaseName" else "开始$phaseName",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    OutlinedButton(
                        onClick = onReset,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0x9414141E),
                            contentColor = Color.White,
                        ),
                        border = BorderStroke(1.2.dp, Color.White.copy(alpha = 0.58f)),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                    ) {
                        Text(
                            if (isSecondaryFinish) "完成" else "重置",
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            if (isWideLandscape) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .displayCutoutPadding()
                        .padding(horizontal = 32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(44.dp),
                ) {
                    dialBlock()
                    Column(
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Text(
                            when {
                                countUp && running -> "正计时专注中"
                                countUp -> "正计时准备"
                                phase == FocusPhase.BREAK -> "休息中"
                                else -> "沉浸专注中"
                            },
                            color = Color.White.copy(alpha = 0.88f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        controlsBlock()
                    }
                }
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        when {
                            countUp && running -> "正计时专注中"
                            countUp -> "正计时准备"
                            phase == FocusPhase.BREAK -> "休息中"
                            else -> "沉浸专注中"
                        },
                        color = Color.White.copy(alpha = 0.86f),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(bottom = 20.dp),
                    )
                    dialBlock()
                    Spacer(Modifier.height(28.dp))
                    controlsBlock()
                }
            }

            if (bgMenuOpen) {
                val bgPresets = listOf(
                    "follow" to "跟随主背景",
                    "twilight" to "暮樱晚霞",
                    "midnight" to "深夜星海",
                    "minimal" to "极简暗幕",
                )
                val panelMaxHeight = (maxHeight - 84.dp).coerceAtLeast(180.dp)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 12.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .displayCutoutPadding()
                        .padding(top = 60.dp, end = 16.dp, bottom = 12.dp)
                        .width(if (isWideLandscape) 432.dp else 312.dp)
                        .heightIn(max = panelMaxHeight),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "自定义沉浸背景",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            TextButton(
                                onClick = { imagePicker.launch("image/*") },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            ) {
                                Text("选本地图", fontWeight = FontWeight.Medium)
                            }
                        }

                        val presetChunkSize = if (isWideLandscape) 4 else 2
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            bgPresets.chunked(presetChunkSize).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    row.forEach { (id, lbl) ->
                                        val selected = bgMode == id
                                        Surface(
                                            onClick = {
                                                bgMode = id
                                                settings.immersiveBgMode = id
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            },
                                            border = BorderStroke(
                                                width = if (selected) 1.4.dp else 1.dp,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                },
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    lbl,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val dimControl: @Composable (Modifier) -> Unit = { mod ->
                            Column(mod, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("遮罩暗度", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        "$dimPct%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                CleanSlider(
                                    value = dimPct.toFloat(),
                                    onValueChange = {
                                        val snapped = ((it / 5f).roundToInt() * 5).coerceIn(0, 75)
                                        dimPct = snapped
                                        settings.immersiveDimPercent = snapped
                                    },
                                    valueRange = 0f..75f,
                                )
                            }
                        }
                        val blurControl: @Composable (Modifier) -> Unit = { mod ->
                            Column(mod, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("背景模糊", style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        "${blurPx}px",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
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

                        if (isWideLandscape) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                dimControl(Modifier.weight(1f))
                                blurControl(Modifier.weight(1f))
                            }
                        } else {
                            dimControl(Modifier.fillMaxWidth())
                            blurControl(Modifier.fillMaxWidth())
                        }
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
    displayText: String,
    progress: Float,
    remainingSeconds: Int,
    totalSeconds: Int,
    elapsedSeconds: Int,
    countUp: Boolean,
    running: Boolean,
    phase: FocusPhase,
    onClick: () -> Unit,
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val tickColor = MaterialTheme.colorScheme.onSurfaceVariant
    val accentColor = if (phase == FocusPhase.BREAK && !countUp) {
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
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(ringInset, ringInset),
                size = Size(ringSize, ringSize),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }

        // 主数字严格居中于圆心，状态副标题与提示独立置于下方，避免把数字顶偏
        Text(
            displayText,
            fontSize = if (displayText.length > 5) 44.sp else 56.sp,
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
                    countUp && running -> "正计时专注中"
                    countUp && elapsedSeconds > 0 -> "正计时已暂停"
                    countUp -> "准备正计时"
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
                    "点击表盘切换模式与时长",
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
    countUpEnabled: Boolean,
    running: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (focus: Int, rest: Int, cycle: Boolean, countUp: Boolean) -> Unit,
) {
    var countUp by remember(countUpEnabled) { mutableStateOf(countUpEnabled) }
    var focusText by remember(focusMinutes) { mutableStateOf(focusMinutes.toString()) }
    var breakText by remember(breakMinutes) { mutableStateOf(breakMinutes.toString()) }
    var cycle by remember(cycleEnabled) { mutableStateOf(cycleEnabled) }
    val focus = focusText.toIntOrNull()
    val rest = breakText.toIntOrNull()
    val focusValid = focus != null && focus in 1..180
    val breakValid = rest != null && rest in 1..60
    val valid = countUp || (focusValid && (!cycle || breakValid))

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

                GlassSegmentedControl(
                    options = listOf("倒计时", "正计时"),
                    selectedIndex = if (countUp) 1 else 0,
                    onSelect = { idx -> countUp = idx == 1 },
                )

                if (countUp) {
                    Text(
                        "从 00:00 向上累计专注时长，不设上限，随时点击「完成」计入今日专注。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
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
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onConfirm(
                        focus ?: focusMinutes,
                        rest ?: breakMinutes,
                        if (countUp) false else cycle,
                        countUp,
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
