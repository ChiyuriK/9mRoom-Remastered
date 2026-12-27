package com.ninemroom.app.feature.settings

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import com.ninemroom.app.ui.QrCodeEncoder
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ninemroom.app.R
import com.ninemroom.app.data.AppIconSwitcher
import com.ninemroom.app.data.AppIconVariant
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.data.ConnectionStatus
import com.ninemroom.app.data.ForegroundAppReader
import com.ninemroom.app.data.ThemeMode
import com.ninemroom.app.data.ThemePreset
import com.ninemroom.app.ui.WallpaperCropDialog
import com.ninemroom.app.data.UpdateChecker
import com.ninemroom.app.data.UpdateInfo
import com.ninemroom.app.ui.CleanSlider
import com.ninemroom.app.ui.GlassSegmentedControl
import com.ninemroom.app.ui.InAppUpdateDialog
import com.ninemroom.app.ui.glassCardBorder
import com.ninemroom.app.ui.glassCardColors
import com.ninemroom.app.ui.theme.LocalPresetAtmosphere
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    dynamicColor: Boolean,
    themeMode: ThemeMode,
    themePreset: ThemePreset,
    onThemeModeChange: (ThemeMode) -> Unit,
    onThemePresetChange: (ThemePreset) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAppIconChanged: (AppIconVariant) -> Unit = {},
    backgroundImagePath: String = "",
    backgroundOpacity: Float = 0.24f,
    backgroundBlur: Int = 8,
    onBackgroundImageChanged: (String) -> Unit = {},
    onBackgroundOpacityChanged: (Float) -> Unit = {},
    onBackgroundBlurChanged: (Int) -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onOpenAppRules: () -> Unit,
    onOpenUsageStats: () -> Unit,
    serverUrl: String,
    roomName: String,
    displayName: String,
    connection: ConnectionStatus,
    keepOnline: Boolean,
    keepAliveOnSwipe: Boolean,
    overlayEnabled: Boolean,
    notifyRoomEvents: Boolean,
    notifyFocusDone: Boolean,
    shareApp: Boolean,
    shareMusic: Boolean,
    mediaWhitelistEnabled: Boolean,
    mediaWhitelistPackages: Set<String>,
    autoStart: Boolean,
    autoConnect: Boolean,
    homeRoomCode: String,
    homeRoomName: String,
    isServerRoom: Boolean,
    overlayOpacity: Float,
    overlaySize: Int,
    overlayMargin: Int,
    onKeepOnlineChange: (Boolean) -> Unit,
    onKeepAliveOnSwipeChange: (Boolean) -> Unit,
    onOverlayChange: (Boolean) -> Unit,
    onNotifyRoomEventsChange: (Boolean) -> Unit,
    onNotifyFocusDoneChange: (Boolean) -> Unit,
    onShareAppChange: (Boolean) -> Unit,
    onShareMusicChange: (Boolean) -> Unit,
    onMediaWhitelistEnabledChange: (Boolean) -> Unit,
    onMediaWhitelistPackagesChange: (Set<String>) -> Unit,
    onAutoStartChange: (Boolean) -> Unit,
    onAutoConnectChange: (Boolean) -> Unit,
    onSetHomeRoom: () -> Unit,
    onClearHomeRoom: () -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onOverlaySizeChange: (Int) -> Unit,
    onOverlayMarginChange: (Int) -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenBackgroundSettings: () -> Unit,
    onDisconnect: () -> Unit,
    onSwitchRoom: (String) -> Unit = {},
    onParseInvite: (String) -> Pair<String?, String?> = { null to null },
    hasFriendRooms: Boolean = false,
    studyAppReminderEnabled: Boolean = true,
    onStudyAppReminderChange: (Boolean) -> Unit = {},
    onCreateFriendRoom: suspend (String) -> Result<String> = { Result.failure(IllegalStateException("不支持")) },
    onBuildInviteText: () -> String = { "" },
    onGeneratePairingCode: () -> String = { "" },
    onImportPairingCode: (String) -> Result<String> = { Result.failure(IllegalStateException("不支持")) },
) {
    var checkingUpdate by remember { mutableStateOf(false) }
    var showMediaPicker by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var showSwitchRoomDialog by remember { mutableStateOf(false) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var switchRoomInput by rememberSaveable { mutableStateOf("") }
    var friendRoomName by rememberSaveable { mutableStateOf("") }
    var creatingFriendRoom by remember { mutableStateOf(false) }
    var pairingInput by rememberSaveable { mutableStateOf("") }
    var quickStatusMessage by remember { mutableStateOf("") }
    var pairingQrCode by remember { mutableStateOf<String?>(null) }
    var pairingQrSecondsLeft by remember { mutableIntStateOf(60) }
    LaunchedEffect(pairingQrCode) {
        if (pairingQrCode != null) {
            pairingQrSecondsLeft = 60
            while (pairingQrSecondsLeft > 0) {
                delay(1_000L)
                pairingQrSecondsLeft--
            }
        }
    }
    var updateStatus by remember { mutableStateOf("") }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val appSettings = remember { AppSettings(context) }
    var currentIcon by remember { mutableStateOf(AppIconSwitcher.current(context)) }
    var rsipTheme by remember { mutableStateOf(appSettings.rsipTheme) }
    var immersiveBgMode by remember { mutableStateOf(appSettings.immersiveBgMode) }
    val currentVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.0.0" }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("设置", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "连接、通知和隐私都由你控制。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        item {
            SettingsCard("当前连接", Icons.Outlined.Wifi) {
                SettingAction(title = "服务器", description = serverUrl.ifBlank { "未设置" })
                SettingAction(
                    title = "房间",
                    description = if (roomName.isBlank()) "未进入房间" else "$roomName（$displayName）",
                )
                if (connection != ConnectionStatus.Idle) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                switchRoomInput = ""
                                friendRoomName = ""
                                showSwitchRoomDialog = true
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text("切换房间", maxLines = 1)
                        }
                        val inviteText = onBuildInviteText()
                        if (inviteText.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(ClipData.newPlainText("room_invite", inviteText)),
                                        )
                                        quickStatusMessage = "邀请文案已复制，可直接发给好友"
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text("复制邀请", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text("断开", maxLines = 1)
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                SettingAction(
                    title = "跨端配对与导入",
                    description = "生成 60 秒配对二维码，或粘贴配对码 / 邀请文案",
                    onClick = { showPairingDialog = true },
                )
                if (quickStatusMessage.isNotBlank()) {
                    Text(
                        quickStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        if (isServerRoom) {
            item {
                SettingsCard("家房间", Icons.Outlined.Home) {
                    Text(
                        if (homeRoomCode.isBlank()) "未设置" else "$homeRoomName（$homeRoomCode）",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "打开应用时自动登录服务器并进入这个房间。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    SettingSwitch(
                        title = "打开应用自动连接",
                        description = "启动后自动登录并进入家房间",
                        checked = autoConnect,
                        onCheckedChange = onAutoConnectChange,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onSetHomeRoom,
                            enabled = roomName.isNotBlank(),
                        ) {
                            Text("设为当前房间")
                        }
                        if (homeRoomCode.isNotBlank()) {
                            TextButton(onClick = onClearHomeRoom) {
                                Text("清除")
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsCard("外观", Icons.Outlined.ColorLens) {
                Text("明暗模式", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                GlassSegmentedControl(
                    options = listOf("跟随系统", "日间", "夜间"),
                    selectedIndex = ThemeMode.entries.indexOf(themeMode).coerceAtLeast(0),
                    onSelect = { idx ->
                        ThemeMode.entries.getOrNull(idx)?.let(onThemeModeChange)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                SettingAction(
                    title = "主题与个性化",
                    description = when {
                        dynamicColor && backgroundImagePath.isNotBlank() -> "主背景动态取色"
                        dynamicColor -> "系统动态取色"
                        else -> themePreset.label
                    },
                    onClick = onOpenAppearance,
                )
            }
        }

        item {
            val notifGranted = remember(permissionRefreshTick) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                } else {
                    NotificationManagerCompat.from(context).areNotificationsEnabled()
                }
            }
            val overlayGranted = remember(permissionRefreshTick) {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
            }
            val usageGranted = remember(permissionRefreshTick) { ForegroundAppReader(context).hasPermission() }
            val mediaGranted = remember(permissionRefreshTick) {
                val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
                flat.contains(context.packageName)
            }
            val batteryGranted = remember(permissionRefreshTick) {
                val pm = context.getSystemService(PowerManager::class.java)
                Build.VERSION.SDK_INT < Build.VERSION_CODES.M || pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }
            val grantedCount = listOf(notifGranted, overlayGranted, usageGranted, mediaGranted, batteryGranted).count { it }
            SettingsCard("系统权限（$grantedCount/5）", Icons.Outlined.Security) {
                PermissionRow("通知权限", notifGranted, onRequestNotifications)
                PermissionRow("悬浮窗权限", overlayGranted, onRequestOverlay)
                PermissionRow("使用情况访问", usageGranted, onRequestUsageAccess)
                PermissionRow("媒体通知使用权", mediaGranted, onRequestNotificationAccess)
                PermissionRow("忽略电池优化", batteryGranted, onRequestBatteryOptimization)
                SettingAction(
                    title = "后台运行设置",
                    description = "按手机厂商允许应用在后台运行",
                    onClick = onOpenBackgroundSettings,
                )
            }
        }

        item {
            SettingsCard("应用与分类", Icons.Outlined.Apps) {
                SettingAction(
                    title = "管理应用分类",
                    description = "设置应用分类或隐藏特定应用",
                    onClick = onOpenAppRules,
                )
            }
        }

        item {
            SettingsCard("连接与常驻", Icons.Outlined.Settings) {
                SettingSwitch(
                    title = "保持在线",
                    description = "切到其他应用时通过常驻通知保持连接",
                    checked = keepOnline,
                    onCheckedChange = onKeepOnlineChange,
                )
                SettingSwitch(
                    title = "划掉卡片仍保持在线",
                    description = "默认关闭；专注计时期间不受此项影响",
                    checked = keepAliveOnSwipe,
                    onCheckedChange = onKeepAliveOnSwipeChange,
                )
                SettingSwitch(
                    title = "开机自启",
                    description = "开机后自动恢复上次房间连接",
                    checked = autoStart,
                    onCheckedChange = onAutoStartChange,
                )
                SettingSwitch(
                    title = "悬浮窗",
                    description = "在其他应用上方显示迷你状态条",
                    checked = overlayEnabled,
                    onCheckedChange = onOverlayChange,
                )
            }
        }

        item {
            SettingsCard("悬浮窗外观", Icons.Outlined.ColorLens) {
                SettingSlider(
                    title = "不透明度",
                    valueText = "${(overlayOpacity * 100).roundToInt()}%",
                    value = overlayOpacity,
                    valueRange = 0.3f..1f,
                    steps = 13,
                    onValueChange = { onOverlayOpacityChange(((it * 20f).roundToInt() / 20f).coerceIn(0.3f, 1f)) },
                )
                SettingSlider(
                    title = "大小（宽度）",
                    valueText = "$overlaySize dp",
                    value = overlaySize.toFloat(),
                    valueRange = 80f..180f,
                    steps = 19,
                    onValueChange = { onOverlaySizeChange(((it / 5f).roundToInt() * 5).coerceIn(80, 180)) },
                )
                SettingSlider(
                    title = "左右内边距",
                    valueText = "$overlayMargin dp",
                    value = overlayMargin.toFloat(),
                    valueRange = 4f..24f,
                    steps = 9,
                    onValueChange = { onOverlayMarginChange(((it / 2f).roundToInt() * 2).coerceIn(4, 24)) },
                )
            }
        }

        item {
            SettingsCard("通知", Icons.Outlined.Notifications) {
                SettingSwitch(
                    title = "学习应用专注提醒",
                    description = "已建任务链且未计时时触发，2 小时内不重复提醒",
                    checked = studyAppReminderEnabled,
                    onCheckedChange = onStudyAppReminderChange,
                )
                SettingSwitch(
                    title = "成员进出通知",
                    description = "有人进入或离开房间时提醒",
                    checked = notifyRoomEvents,
                    onCheckedChange = onNotifyRoomEventsChange,
                )
                SettingSwitch(
                    title = "常驻通知",
                    description = "保持在线时显示当前房间和状态",
                    checked = keepOnline,
                    onCheckedChange = onKeepOnlineChange,
                )
                SettingSwitch(
                    title = "专注/休息结束提醒",
                    description = "每轮专注或休息结束时通过通知提醒",
                    checked = notifyFocusDone,
                    onCheckedChange = onNotifyFocusDoneChange,
                )
                SettingAction(
                    title = "通知权限",
                    description = "Android 13+ 需要允许通知，否则系统不会显示提醒",
                    onClick = onRequestNotifications,
                )
            }
        }

        item {
            SettingsCard("隐私", Icons.Outlined.Security) {
                SettingSwitch(
                    title = "共享当前应用",
                    description = "仅上传应用名称与分类，不上传本机应用列表",
                    checked = shareApp,
                    onCheckedChange = onShareAppChange,
                )
                SettingSwitch(
                    title = "共享音乐",
                    description = "读取当前媒体会话的标题与歌手",
                    checked = shareMusic,
                    onCheckedChange = onShareMusicChange,
                )
                SettingSwitch(
                    title = "仅显示指定应用的媒体",
                    description = "开启后只上报白名单应用的媒体状态",
                    checked = mediaWhitelistEnabled,
                    onCheckedChange = onMediaWhitelistEnabledChange,
                )
                if (mediaWhitelistEnabled) {
                    OutlinedButton(
                        onClick = { showMediaPicker = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("选择应用（${mediaWhitelistPackages.size}）")
                    }
                    if (mediaWhitelistPackages.isEmpty()) {
                        Text(
                            "还没有选择应用，当前不会上报媒体状态。",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SettingAction(
                    title = "使用情况访问权限",
                    description = "允许 9mRoom 识别当前前台应用",
                    onClick = onRequestUsageAccess,
                )
                SettingAction(
                    title = "通知使用权",
                    description = "允许 9mRoom 读取当前媒体会话",
                    onClick = onRequestNotificationAccess,
                )
                SettingAction(
                    title = "后台运行权限",
                    description = "允许应用在后台持续保持连接，按厂商设置自启动和后台运行",
                    onClick = onOpenBackgroundSettings,
                )
                SettingAction(
                    title = "后台耗电无限制",
                    description = "关闭电池优化，避免系统在后台断开连接",
                    onClick = onRequestBatteryOptimization,
                )
            }
        }

        item {
            SettingsCard("关于", Icons.Outlined.Info) {
                SettingAction(
                    title = "版本",
                    description = currentVersion,
                )
                SettingAction(
                    title = "检查更新",
                    description = if (checkingUpdate) "正在检查…" else "从 GitHub Releases 获取最新 APK",
                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                    onClick = {
                        if (checkingUpdate) return@SettingAction
                        checkingUpdate = true
                        updateStatus = "正在检查更新…"
                        scope.launch {
                            try {
                                val info = UpdateChecker.check(currentVersion)
                                if (info == null) {
                                    updateStatus = "已是最新版本（$currentVersion）"
                                } else {
                                    updateInfo = info
                                    updateStatus = "发现新版本 ${info.latestVersion}"
                                }
                            } catch (error: Exception) {
                                updateStatus = "检查失败：${error.message ?: "网络错误"}"
                            } finally {
                                checkingUpdate = false
                            }
                        }
                    },
                )
                if (updateStatus.isNotBlank()) {
                    Text(
                        updateStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    )
                }
                SettingAction(
                    title = "开源许可",
                    description = "查看使用的开源组件",
                    onClick = { showLicenses = true },
                )
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    updateInfo?.let { info ->
        InAppUpdateDialog(
            currentVersion = currentVersion,
            info = info,
            onDismiss = { updateInfo = null },
        )
    }

    if (showMediaPicker) {
        MediaWhitelistDialog(
            selected = mediaWhitelistPackages,
            onDismiss = { showMediaPicker = false },
            onConfirm = {
                onMediaWhitelistPackagesChange(it)
                showMediaPicker = false
            },
        )
    }

    if (showThemeDialog) {
        ThemeModeDialog(
            current = themeMode,
            onSelect = {
                onThemeModeChange(it)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    if (showSwitchRoomDialog) {
        AlertDialog(
            onDismissRequest = { if (!creatingFriendRoom) showSwitchRoomDialog = false },
            title = { Text("切换或新建房间") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = switchRoomInput,
                        onValueChange = { switchRoomInput = it.lowercase() },
                        label = { Text("房间码") },
                        placeholder = { Text("输入目标房间码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val clip = clipboard.getClipEntry()?.clipData
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)?.text?.toString().orEmpty().trim()
                                    val (_, parsedRoom) = onParseInvite(clip)
                                    switchRoomInput = (parsedRoom ?: clip.takeIf { it.length <= 32 }.orEmpty()).lowercase()
                                }
                            },
                        ) { Text("粘贴邀请") }
                        Button(
                            enabled = switchRoomInput.isNotBlank() && !creatingFriendRoom,
                            onClick = {
                                val target = switchRoomInput.trim().lowercase()
                                showSwitchRoomDialog = false
                                onSwitchRoom(target)
                                quickStatusMessage = "正在切换到房间 $target"
                            },
                        ) { Text("进入房间") }
                    }
                    if (hasFriendRooms) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("新建好友自习室", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = friendRoomName,
                            onValueChange = { if (it.length <= 40) friendRoomName = it },
                            label = { Text("房间名（选填）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FilledTonalButton(
                            enabled = !creatingFriendRoom,
                            onClick = {
                                scope.launch {
                                    creatingFriendRoom = true
                                    val res = onCreateFriendRoom(friendRoomName)
                                    creatingFriendRoom = false
                                    res.onSuccess { code ->
                                        friendRoomName = ""
                                        showSwitchRoomDialog = false
                                        val invite = onBuildInviteText().ifBlank { code }
                                        clipboard.setClipEntry(
                                            ClipEntry(ClipData.newPlainText("room_invite", invite)),
                                        )
                                        quickStatusMessage = "已创建好友房间 $code，邀请文案已复制"
                                    }.onFailure { err ->
                                        quickStatusMessage = err.message ?: "创建失败"
                                    }
                                }
                            },
                        ) { Text(if (creatingFriendRoom) "创建中…" else "新建并加入") }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !creatingFriendRoom,
                    onClick = { showSwitchRoomDialog = false },
                ) { Text("关闭") }
            },
        )
    }

    if (showPairingDialog) {
        AlertDialog(
            onDismissRequest = { showPairingDialog = false },
            title = { Text("跨端配对与导入") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "生成 60 秒配对二维码同步服务器、同步码与当前房间，或粘贴邀请 / 配对码直接导入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = pairingInput,
                        onValueChange = { pairingInput = it },
                        label = { Text("配对码或邀请文案") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val code = onGeneratePairingCode()
                                if (code.isNotBlank()) {
                                    pairingInput = code
                                    showPairingDialog = false
                                    pairingQrCode = code
                                    scope.launch {
                                        clipboard.setClipEntry(
                                            ClipEntry(ClipData.newPlainText("pairing_code", code)),
                                        )
                                        quickStatusMessage = "60 秒配对码已复制"
                                    }
                                }
                            },
                        ) { Text("生成二维码") }
                        Button(
                            enabled = pairingInput.isNotBlank(),
                            onClick = {
                                onImportPairingCode(pairingInput).onSuccess { msg ->
                                    pairingInput = ""
                                    showPairingDialog = false
                                    quickStatusMessage = msg
                                }.onFailure { err ->
                                    quickStatusMessage = err.message ?: "导入失败"
                                }
                            },
                        ) { Text("导入") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPairingDialog = false }) { Text("关闭") }
            },
        )
    }

    pairingQrCode?.let { qrPayload ->
        val qrBitmap = remember(qrPayload) {
            runCatching { QrCodeEncoder.renderBitmap(qrPayload, 520) }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { pairingQrCode = null },
            title = { Text("扫码跨端配对") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (qrBitmap != null) {
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "配对二维码",
                                modifier = Modifier
                                    .size(220.dp)
                                    .padding(10.dp),
                            )
                        }
                    }
                    Text(
                        if (pairingQrSecondsLeft > 0) "剩余 $pairingQrSecondsLeft 秒有效" else "二维码已过期，请刷新",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (pairingQrSecondsLeft > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                    Text(
                        "使用另一台手机系统相机扫码，或复制配对码粘贴到电脑端导入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val fresh = onGeneratePairingCode()
                        if (fresh.isNotBlank()) {
                            pairingInput = fresh
                            pairingQrCode = fresh
                            scope.launch {
                                clipboard.setClipEntry(
                                    ClipEntry(ClipData.newPlainText("pairing_code", fresh)),
                                )
                            }
                        }
                    },
                ) { Text("刷新") }
            },
            dismissButton = {
                TextButton(onClick = { pairingQrCode = null }) { Text("关闭") }
            },
        )
    }

    if (showLicenses) {
        LicensesDialog(onDismiss = { showLicenses = false })
    }
}

@Composable
private fun ThemeModeDialog(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("主题模式") },
        text = {
            Column {
                ThemeMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(mode) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = current == mode,
                            onClick = { onSelect(mode) },
                        )
                        Text(
                            mode.label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun MediaWhitelistDialog(
    selected: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    var options by remember { mutableStateOf<List<MediaAppOption>>(emptyList()) }
    var draft by remember(selected) { mutableStateOf(selected) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        options = withContext(Dispatchers.IO) {
            val manager = context.packageManager
            manager.getInstalledApplications(PackageManager.MATCH_ALL)
                .asSequence()
                .filter { it.enabled }
                .map {
                    MediaAppOption(
                        label = it.loadLabel(manager).toString().ifBlank { it.packageName },
                        packageName = it.packageName,
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
                .toList()
        }
    }

    val filtered = options.filter {
        query.isBlank() ||
            it.label.contains(query, ignoreCase = true) ||
            it.packageName.contains(query, ignoreCase = true)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择媒体应用") },
        text = {
            Column {
                Text(
                    "只显示这些应用的媒体播放状态；不选择时不会上报媒体。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索应用或包名") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .padding(top = 6.dp),
                ) {
                    items(filtered, key = { it.packageName }) { option ->
                        val checked = option.packageName in draft
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    draft = if (checked) draft - option.packageName
                                    else draft + option.packageName
                                }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    draft = if (checked) draft - option.packageName
                                    else draft + option.packageName
                                },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(option.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    option.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(draft) }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun saveWallpaperFromUri(
    context: android.content.Context,
    uri: Uri,
    previousPath: String,
): String? = runCatching {
    val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        ?: return null
    val maxSide = 1600
    val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
    val finalBmp = if (scale < 0.99f) {
        Bitmap.createScaledBitmap(
            raw,
            (raw.width * scale).toInt().coerceAtLeast(1),
            (raw.height * scale).toInt().coerceAtLeast(1),
            true,
        ).also { raw.recycle() }
    } else {
        raw
    }

    val dir = java.io.File(context.filesDir, "wallpapers").apply { mkdirs() }
    val outFile = java.io.File(dir, "bg_${System.currentTimeMillis()}.jpg")
    outFile.outputStream().use { finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    finalBmp.recycle()

    if (previousPath.isNotBlank() && previousPath != outFile.absolutePath) {
        runCatching { java.io.File(previousPath).delete() }
    }
    outFile.absolutePath
}.getOrNull()

private fun saveWallpaperBitmap(
    context: android.content.Context,
    bitmap: Bitmap,
    previousPath: String,
): String? = runCatching {
    val dir = java.io.File(context.filesDir, "wallpapers").apply { mkdirs() }
    val outFile = java.io.File(dir, "bg_${System.currentTimeMillis()}.jpg")
    outFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    if (!bitmap.isRecycled) bitmap.recycle()
    if (previousPath.isNotBlank() && previousPath != outFile.absolutePath) {
        runCatching { java.io.File(previousPath).delete() }
    }
    outFile.absolutePath
}.getOrNull()

private data class MediaAppOption(
    val label: String,
    val packageName: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
    dynamicColor: Boolean,
    themePreset: ThemePreset,
    onThemePresetChange: (ThemePreset) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAppIconChanged: (AppIconVariant) -> Unit = {},
    backgroundImagePath: String = "",
    backgroundOpacity: Float = 0.24f,
    backgroundBlur: Int = 8,
    onBackgroundImageChanged: (String) -> Unit = {},
    onBackgroundOpacityChanged: (Float) -> Unit = {},
    onBackgroundBlurChanged: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appSettings = remember { AppSettings(context) }
    var currentIcon by remember { mutableStateOf(AppIconSwitcher.current(context)) }
    var rsipTheme by remember { mutableStateOf(appSettings.rsipTheme) }
    var immersiveBgMode by remember { mutableStateOf(appSettings.immersiveBgMode) }
    var pendingWallpaperCropUri by remember { mutableStateOf<Uri?>(null) }

    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            pendingWallpaperCropUri = uri
        }
    }

    pendingWallpaperCropUri?.let { cropUri ->
        WallpaperCropDialog(
            uri = cropUri,
            title = "裁剪背景图片",
            preferLandscape = false,
            onDismiss = { pendingWallpaperCropUri = null },
            onConfirm = { cropped ->
                pendingWallpaperCropUri = null
                scope.launch {
                    val savedPath = withContext(Dispatchers.IO) {
                        saveWallpaperBitmap(context, cropped, backgroundImagePath)
                    }
                    if (!savedPath.isNullOrBlank()) {
                        onBackgroundImageChanged(savedPath)
                    }
                }
            },
            onUseOriginal = {
                pendingWallpaperCropUri = null
                scope.launch {
                    val savedPath = withContext(Dispatchers.IO) {
                        saveWallpaperFromUri(context, cropUri, backgroundImagePath)
                    }
                    if (!savedPath.isNullOrBlank()) {
                        onBackgroundImageChanged(savedPath)
                    }
                }
            },
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SettingsCard("主题配色", Icons.Outlined.ColorLens) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreset.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { preset ->
                                val selected = !dynamicColor && themePreset == preset
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        LocalPresetAtmosphere.current.canvasGlass
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(14.dp),
                                        )
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onThemePresetChange(preset) },
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(preset.lightBg)).border(0.8.dp, Color(0x33000000), CircleShape))
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(preset.lightAccent)))
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(preset.darkAccent)))
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(preset.darkBg)).border(0.8.dp, Color(0x44FFFFFF), CircleShape))
                                        }
                                        Text(preset.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(preset.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                SettingSwitch(
                    title = "动态取色",
                    description = if (backgroundImagePath.isNotBlank()) {
                        "已开启从自定义主背景图自动提取主题配色"
                    } else {
                        "有自定义主背景时从主背景取色，否则跟随系统壁纸"
                    },
                    checked = dynamicColor,
                    onCheckedChange = onDynamicColorChange,
                )
            }
        }
        item {
            SettingsCard("国策树与沉浸背景", Icons.Outlined.ColorLens) {
                Text("RSIP 国策树独立主题", style = MaterialTheme.typography.bodyLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                ) {
                    listOf(
                        "parchment" to "维多利亚羊皮",
                        "tactical" to "战术黑金",
                        "blueprint" to "工程蓝图",
                        "emerald" to "战术翠绿",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = rsipTheme == key,
                            onClick = {
                                rsipTheme = key
                                appSettings.rsipTheme = key
                            },
                            label = { Text(label) },
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Text("全屏专注背景预设", style = MaterialTheme.typography.bodyLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    listOf(
                        "twilight" to "暮樱晚霞",
                        "starlight" to "深夜星海",
                        "wallpaper" to "跟随主壁纸",
                        "minimal" to "极简暗幕",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = immersiveBgMode == key,
                            onClick = {
                                immersiveBgMode = key
                                appSettings.immersiveBgMode = key
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
        item {
            SettingsCard("图标与壁纸", Icons.Outlined.ColorLens) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AppIconVariant.entries.forEach { variant ->
                        val selected = currentIcon == variant
                        val drawableRes = if (variant == AppIconVariant.MIYU) R.drawable.icon_preview_miyu else R.drawable.icon_preview_standard
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                LocalPresetAtmosphere.current.canvasGlass
                            },
                            modifier = Modifier
                                .weight(1f)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (currentIcon != variant) {
                                        currentIcon = variant
                                        appSettings.appIcon = variant
                                        AppIconSwitcher.apply(context, variant)
                                        onAppIconChanged(variant)
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Image(
                                    painter = painterResource(drawableRes),
                                    contentDescription = variant.label,
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)),
                                )
                                Column {
                                    Text(variant.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(variant.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { wallpaperPicker.launch("image/*") }) {
                        Text(if (backgroundImagePath.isBlank()) "选择背景图" else "更换背景图")
                    }
                    if (backgroundImagePath.isNotBlank()) {
                        TextButton(
                            onClick = {
                                val old = backgroundImagePath
                                onBackgroundImageChanged("")
                                scope.launch(Dispatchers.IO) { runCatching { java.io.File(old).delete() } }
                            },
                        ) { Text("清除") }
                    }
                }
                if (backgroundImagePath.isNotBlank()) {
                    SettingSlider(
                        title = "背景显示浓度",
                        valueText = "${(backgroundOpacity * 100).roundToInt()}%",
                        value = backgroundOpacity,
                        valueRange = 0.05f..0.75f,
                        onValueChange = { onBackgroundOpacityChanged(((it * 20f).roundToInt() / 20f).coerceIn(0.05f, 0.75f)) },
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SettingSlider(
                            title = "背景模糊度",
                            valueText = "$backgroundBlur dp",
                            value = backgroundBlur.toFloat(),
                            valueRange = 0f..24f,
                            onValueChange = { onBackgroundBlurChanged(((it / 2f).roundToInt() * 2).coerceIn(0, 24)) },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    Card(
        colors = glassCardColors(),
        shape = RoundedCornerShape(20.dp),
        border = glassCardBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(17.dp),
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(Modifier.padding(start = 8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Surface(
            color = if (granted) Color(0x222E9E6E) else MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(
                if (granted) "已开启" else "去开启",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) Color(0xFF2E9E6E) else MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun SettingSlider(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CleanSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
        )
    }
}

@Composable
private fun SettingAction(
    title: String,
    description: String,
    icon: ImageVector = Icons.Outlined.ChevronRight,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

