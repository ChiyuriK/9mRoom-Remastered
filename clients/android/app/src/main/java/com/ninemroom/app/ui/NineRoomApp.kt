package com.ninemroom.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ninemroom.app.NineRoomApplication
import com.ninemroom.app.R
import com.ninemroom.app.RoomViewModel
import com.ninemroom.app.data.AppIconSwitcher
import com.ninemroom.app.data.AppIconVariant
import com.ninemroom.app.data.AppSettings
import com.ninemroom.app.data.ConnectionStatus
import com.ninemroom.app.data.ThemeMode
import com.ninemroom.app.data.ThemePreset
import com.ninemroom.app.data.UpdateChecker
import com.ninemroom.app.ui.theme.LocalPresetAtmosphere
import com.ninemroom.app.data.UpdateInfo
import com.ninemroom.app.feature.apps.AppRulesScreen
import com.ninemroom.app.feature.apps.CategoryManagerScreen
import com.ninemroom.app.feature.connect.ConnectScreen
import com.ninemroom.app.feature.discipline.DisciplineScreen
import com.ninemroom.app.feature.focus.FocusScreen
import com.ninemroom.app.feature.home.HomeScreen
import com.ninemroom.app.feature.room.RoomScreen
import com.ninemroom.app.feature.settings.AppearanceSettingsScreen
import com.ninemroom.app.feature.settings.SettingsScreen
import com.ninemroom.app.feature.sync.SyncListScreen
import com.ninemroom.app.feature.todo.TodoScreen
import com.ninemroom.app.feature.usage.UsageScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    Home("home", "自习室", Icons.Outlined.Home),
    Focus("focus", "专注", Icons.Outlined.Timer),
    Usage("usage", "统计", Icons.Outlined.BarChart),
    Todo("todo", "待办", Icons.Outlined.Checklist),
    Room("room", "房间", Icons.Outlined.People),
    Settings("settings", "设置", Icons.Outlined.Settings),
    Appearance("appearance", "外观、主题与壁纸", Icons.Outlined.Settings),
    Apps("apps", "应用与分类", Icons.Outlined.Apps),
    Categories("categories", "分类管理", Icons.Outlined.Apps),
    SyncList("sync-list", "同步列表", Icons.Outlined.Tune),
}

private val navDestinations = Destination.entries.filter {
    it != Destination.Room &&
        it != Destination.Appearance &&
        it != Destination.Apps &&
        it != Destination.Categories &&
        it != Destination.SyncList
}

private fun navDirection(fromRoute: String?, toRoute: String?): Int {
    val fromIndex = Destination.entries.indexOfFirst { it.route == fromRoute }
    val toIndex = Destination.entries.indexOfFirst { it.route == toRoute }
    return if (fromIndex >= 0 && toIndex >= 0 && toIndex < fromIndex) -1 else 1
}

private fun openBackgroundSettings(context: Context) {    val candidates = listOf(
        ComponentName(
            "com.coloros.safecenter",
            "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        ),
        ComponentName(
            "com.oplus.safecenter",
            "com.oplus.safecenter.permission.startup.StartupAppListActivity",
        ),
        ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
        ),
        ComponentName(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        ),
        ComponentName(
            "com.vivo.permissionmanager",
            "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        ),
        ComponentName(
            "com.samsung.android.lool",
            "com.samsung.android.sm.ui.battery.BatteryActivity",
        ),
    )
    for (component in candidates) {
        val intent = Intent().setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context.packageManager.resolveActivity(intent, 0) == null) continue
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NineRoomApp(
    dynamicColor: Boolean,
    themeMode: ThemeMode,
    themePreset: ThemePreset,
    onThemeModeChange: (ThemeMode) -> Unit,
    onThemePresetChange: (ThemePreset) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    roomViewModel: RoomViewModel = viewModel(),
) {
    val state by roomViewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val appSettings = remember { AppSettings(context) }
    val currentVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "0" }
    }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    LaunchedEffect(Unit) {
        if (appSettings.ignoredUpdateForAppVersion.isNotBlank() &&
            appSettings.ignoredUpdateForAppVersion != currentVersion
        ) {
            appSettings.clearIgnoredUpdate()
        }
        val update = withContext(Dispatchers.IO) {
            runCatching { UpdateChecker.check(currentVersion) }.getOrNull()
        }
        if (update != null && appSettings.ignoredUpdateVersion != update.latestVersion) {
            availableUpdate = update
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { roomViewModel.refreshOverlay() }
    var avatarCropUri by remember { mutableStateOf<Uri?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? -> uri?.let { avatarCropUri = it } }
    val usageAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { roomViewModel.refreshPresence() }
    val mediaAccessLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { roomViewModel.refreshPresence() }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.showMain) {
        if (state.showMain &&
            !askedNotifications &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotifications = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (!state.showMain) {
        ConnectScreen(
            state = state,
            onConnect = roomViewModel::connect,
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val current = Destination.entries.firstOrNull { it.route == currentRoute } ?: Destination.Home
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val app = remember { context.applicationContext as NineRoomApplication }
    val focusTimerState by app.focusTimer.state.collectAsStateWithLifecycle()
    val ctdpState by app.disciplineStore.ctdp.collectAsStateWithLifecycle()
    var activeAppIcon by remember { mutableStateOf(AppIconSwitcher.current(context)) }
    var bgPath by remember { mutableStateOf(appSettings.backgroundImagePath) }
    var bgOpacity by remember { mutableStateOf(appSettings.backgroundOpacity) }
    var bgBlur by remember { mutableStateOf(appSettings.backgroundBlur) }
    val bgBitmap = remember(bgPath) {
        if (bgPath.isBlank()) null
        else runCatching {
            val file = java.io.File(bgPath)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        }.getOrNull()
    }

    fun navigate(destination: Destination) {
        navController.navigate(destination.route) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val atmosphere = LocalPresetAtmosphere.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(atmosphere.gradStart, atmosphere.gradMid, atmosphere.gradEnd),
                ),
            ),
    ) {
        val useRail = maxWidth >= 600.dp

        // v2_redesign_refined 多径向柔光氛围底图
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(atmosphere.glowA, Color.Transparent),
                    center = Offset(size.width * 0.18f, size.height * 0.18f),
                    radius = size.maxDimension * 0.52f,
                ),
                radius = size.maxDimension * 0.52f,
                center = Offset(size.width * 0.18f, size.height * 0.18f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(atmosphere.glowB, Color.Transparent),
                    center = Offset(size.width * 0.84f, size.height * 0.78f),
                    radius = size.maxDimension * 0.55f,
                ),
                radius = size.maxDimension * 0.55f,
                center = Offset(size.width * 0.84f, size.height * 0.78f),
            )
        }

        if (bgBitmap != null) {
            Image(
                bitmap = bgBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && bgBlur > 0) {
                            Modifier.blur(bgBlur.dp)
                        } else {
                            Modifier
                        },
                    )
                    .alpha(bgOpacity),
            )
        }

        val isSubPage = current == Destination.Appearance ||
            current == Destination.Apps ||
            current == Destination.Categories ||
            current == Destination.SyncList

        Scaffold(
            topBar = {
                Column {
                    CenterAlignedTopAppBar(
                        navigationIcon = {
                            if (isSubPage) {
                                IconButton(onClick = { navController.popBackStack() }) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "返回",
                                    )
                                }
                            }
                        },
                        title = {
                            if (isSubPage) {
                                Text(
                                    current.label,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 17.sp,
                                    maxLines = 1,
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        painter = painterResource(
                                            if (activeAppIcon == AppIconVariant.MIYU) {
                                                R.drawable.icon_preview_miyu
                                            } else {
                                                R.drawable.icon_preview_standard
                                            },
                                        ),
                                        contentDescription = "9mRoom",
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(RoundedCornerShape(7.dp)),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(
                                            "9mRoom",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 16.sp,
                                            lineHeight = 18.sp,
                                        )
                                        Text(
                                            current.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        },
                        actions = {
                            if (current == Destination.Apps) {
                                TextButton(onClick = { navController.navigate(Destination.Categories.route) }) {
                                    Text("管理分类")
                                }
                            } else if (!isSubPage) {
                                val activeCtdp = ctdpState.activeSession
                                val showMiniTimer = focusTimerState.running || activeCtdp != null
                                if (showMiniTimer) {
                                    val isBreak = if (focusTimerState.running) {
                                        focusTimerState.isBreak
                                    } else {
                                        activeCtdp?.phase == "booking"
                                    }
                                    val timerLabel = if (focusTimerState.running) {
                                        if (focusTimerState.isBreak) "休息中" else "专注中"
                                    } else {
                                        if (activeCtdp?.phase == "booking") "预约中" else "专注中"
                                    }
                                    val remSec = if (focusTimerState.running) {
                                        focusTimerState.remainingSeconds.coerceAtLeast(0)
                                    } else {
                                        val nowMs = System.currentTimeMillis()
                                        val targetMs = (activeCtdp?.startedAt ?: nowMs) +
                                            ((activeCtdp?.durationMinutes ?: 25) * 60_000L)
                                        (((targetMs - nowMs) / 1000L).coerceAtLeast(0L)).toInt()
                                    }
                                    val timeText = "%02d:%02d".format(remSec / 60, remSec % 60)
                                    MiniTimerPill(
                                        stateLabel = timerLabel,
                                        timeText = timeText,
                                        isBreak = isBreak,
                                        onClick = { navigate(Destination.Focus) },
                                    )
                                }
                                ConnectionPill(state.status, state.onlineCount)
                            }
                        },
                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                            containerColor = atmosphere.railGlass,
                        ),
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            },
            bottomBar = {
                if (!useRail && !isSubPage) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = atmosphere.railGlass,
                            tonalElevation = 0.dp,
                        ) {
                            navDestinations.forEach { destination ->
                                NavigationBarItem(
                                    selected = current == destination,
                                    onClick = { navigate(destination) },
                                    icon = { Icon(destination.icon, contentDescription = destination.label) },
                                    label = { Text(destination.label, maxLines = 1, softWrap = false) },
                                    colors = NavigationBarItemDefaults.colors(
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { padding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = atmosphere.railGlass,
                    ) {
                        navDestinations.forEach { destination ->
                            NavigationRailItem(
                                selected = current == destination,
                                onClick = { navigate(destination) },
                                icon = { Icon(destination.icon, contentDescription = destination.label) },
                                label = { Text(destination.label) },
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = Destination.Home.route,
                    modifier = Modifier.weight(1f),
                    enterTransition = {
                        val direction = navDirection(
                            initialState.destination.route,
                            targetState.destination.route,
                        )
                        slideInHorizontally(tween(300)) { direction * it }
                    },
                    exitTransition = {
                        val direction = navDirection(
                            initialState.destination.route,
                            targetState.destination.route,
                        )
                        slideOutHorizontally(tween(260)) { -direction * it }
                    },
                    popEnterTransition = {
                        val direction = navDirection(
                            initialState.destination.route,
                            targetState.destination.route,
                        )
                        slideInHorizontally(tween(300)) { direction * it }
                    },
                    popExitTransition = {
                        val direction = navDirection(
                            initialState.destination.route,
                            targetState.destination.route,
                        )
                        slideOutHorizontally(tween(260)) { -direction * it }
                    },
                ) {
                    composable(Destination.Home.route) {
                        var roomSubTab by rememberSaveable { mutableStateOf("seats") }
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = roomSubTab == "seats",
                                    onClick = { roomSubTab = "seats" },
                                    label = { Text("席位与状态") },
                                )
                                FilterChip(
                                    selected = roomSubTab == "chat",
                                    onClick = { roomSubTab = "chat" },
                                    label = {
                                        Text(
                                            if (state.chat.isEmpty()) "聊天与动态"
                                            else "聊天与动态 (${state.chat.size})",
                                        )
                                    },
                                )
                            }
                            if (roomSubTab == "seats") {
                                HomeScreen(
                                    roomName = state.roomName,
                                    roomCode = state.roomCode,
                                    members = state.members,
                                    selfId = state.selfId,
                                    selfMode = state.selfMode,
                                    currentTodo = state.currentTodo,
                                    onCopyRoomCode = {
                                        if (state.roomCode.isNotBlank()) {
                                            scope.launch {
                                                clipboard.setClipEntry(
                                                    ClipEntry(ClipData.newPlainText("room_code", state.roomCode)),
                                                )
                                                snackbar.showSnackbar("房间码已复制：${state.roomCode}")
                                            }
                                        }
                                    },
                                    onModeChange = roomViewModel::setMode,
                                    onEditStatus = {
                                        navController.navigate(Destination.SyncList.route)
                                    },
                                    onPoke = roomViewModel::sendPoke,
                                    onChangeAvatar = { avatarPicker.launch("image/*") },
                                    onTimerChanged = roomViewModel::refreshPresence,
                                )
                            } else {
                                RoomScreen(
                                    roomName = state.roomName,
                                    members = state.members,
                                    selfId = state.selfId,
                                    chat = state.chat,
                                    logs = state.logs,
                                    onSendChat = roomViewModel::sendChat,
                                    onPoke = roomViewModel::sendPoke,
                                    onChangeAvatar = { avatarPicker.launch("image/*") },
                                )
                            }
                        }
                    }
                    composable(Destination.Focus.route) {
                        var focusSubTab by rememberSaveable { mutableStateOf("pomodoro") }
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = focusSubTab == "pomodoro",
                                    onClick = { focusSubTab = "pomodoro" },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("番茄计时") },
                                )
                                FilterChip(
                                    selected = focusSubTab == "discipline",
                                    onClick = { focusSubTab = "discipline" },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("自律引擎") },
                                )
                            }
                            if (focusSubTab == "pomodoro") {
                                FocusScreen(onTimerChanged = roomViewModel::refreshPresence)
                            } else {
                                DisciplineScreen(
                                    serverUrl = state.serverUrl,
                                    onStatusChanged = roomViewModel::refreshPresence,
                                    onMessage = { msg ->
                                        scope.launch { snackbar.showSnackbar(msg) }
                                    },
                                )
                            }
                        }
                    }
                    composable(Destination.Todo.route) { TodoScreen() }
                    composable(Destination.Room.route) {
                        RoomScreen(
                            roomName = state.roomName,
                            members = state.members,
                            selfId = state.selfId,
                            chat = state.chat,
                            logs = state.logs,
                            onSendChat = roomViewModel::sendChat,
                            onPoke = roomViewModel::sendPoke,
                            onChangeAvatar = { avatarPicker.launch("image/*") },
                        )
                    }
                    composable(Destination.Settings.route) {
                        SettingsScreen(
                            dynamicColor = dynamicColor,
                            themeMode = themeMode,
                            themePreset = themePreset,
                            onThemeModeChange = onThemeModeChange,
                            onThemePresetChange = onThemePresetChange,
                            onDynamicColorChange = onDynamicColorChange,
                            onAppIconChanged = { activeAppIcon = it },
                            backgroundImagePath = bgPath,
                            backgroundOpacity = bgOpacity,
                            backgroundBlur = bgBlur,
                            onBackgroundImageChanged = { path ->
                                appSettings.backgroundImagePath = path
                                bgPath = path
                            },
                            onBackgroundOpacityChanged = { op ->
                                appSettings.backgroundOpacity = op
                                bgOpacity = op
                            },
                            onBackgroundBlurChanged = { blur ->
                                appSettings.backgroundBlur = blur
                                bgBlur = blur
                            },
                            onOpenAppearance = { navController.navigate(Destination.Appearance.route) },
                            onOpenAppRules = { navController.navigate(Destination.Apps.route) },
                            onOpenUsageStats = { navController.navigate(Destination.Usage.route) },
                            serverUrl = state.serverUrl,
                            roomName = state.roomName,
                            displayName = state.displayName,
                            connection = state.status,
                            keepOnline = state.keepOnline,
                            keepAliveOnSwipe = state.keepAliveOnSwipe,
                            overlayEnabled = state.overlayEnabled,
                            notifyRoomEvents = state.notifyRoomEvents,
                            notifyFocusDone = state.notifyFocusDone,
                            shareApp = state.shareApp,
                            shareMusic = state.shareMusic,
                            mediaWhitelistEnabled = state.mediaWhitelistEnabled,
                            mediaWhitelistPackages = state.mediaWhitelistPackages,
                            autoStart = state.autoStart,
                            autoConnect = state.autoConnect,
                            homeRoomCode = state.homeRoomCode,
                            homeRoomName = state.homeRoomName,
                            isServerRoom = state.isServerRoom,
                            overlayOpacity = state.overlayOpacity,
                            overlaySize = state.overlaySize,
                            overlayMargin = state.overlayMargin,
                            onKeepOnlineChange = roomViewModel::setKeepOnline,
                            onKeepAliveOnSwipeChange = roomViewModel::setKeepAliveOnSwipe,
                            onOverlayChange = { enabled ->
                                roomViewModel.setOverlayEnabled(enabled)
                                if (enabled &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                                    !Settings.canDrawOverlays(context)
                                ) {
                                    overlayLauncher.launch(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                }
                            },
                            onNotifyRoomEventsChange = roomViewModel::setNotifyRoomEvents,
                            onNotifyFocusDoneChange = roomViewModel::setNotifyFocusDone,
                            onShareAppChange = roomViewModel::setShareApp,
                            onShareMusicChange = roomViewModel::setShareMusic,
                            onMediaWhitelistEnabledChange = roomViewModel::setMediaWhitelistEnabled,
                            onMediaWhitelistPackagesChange = roomViewModel::setMediaWhitelistPackages,
                            onAutoStartChange = roomViewModel::setAutoStart,
                            onAutoConnectChange = roomViewModel::setAutoConnect,
                            onSetHomeRoom = roomViewModel::setHomeToCurrentRoom,
                            onClearHomeRoom = roomViewModel::clearHomeRoom,
                            onOverlayOpacityChange = roomViewModel::setOverlayOpacity,
                            onOverlaySizeChange = roomViewModel::setOverlaySize,
                            onOverlayMarginChange = roomViewModel::setOverlayMargin,
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onRequestOverlay = {
                                overlayLauncher.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ),
                                )
                            },
                            onRequestUsageAccess = {
                                usageAccessLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            },
                            onRequestNotificationAccess = {
                                mediaAccessLauncher.launch(
                                    Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
                                )
                            },
                            onRequestBatteryOptimization = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                                        )
                                    }
                                }
                            },
                            onOpenBackgroundSettings = {
                                openBackgroundSettings(context)
                            },
                            onDisconnect = roomViewModel::disconnect,
                            hasFriendRooms = state.hasFriendRooms,
                            studyAppReminderEnabled = state.studyAppReminderEnabled,
                            onStudyAppReminderChange = roomViewModel::setStudyAppReminderEnabled,
                            onCreateFriendRoom = { roomName ->
                                roomViewModel.createAndJoinFriendRoom(roomName).map { it.code }
                            },
                            onGeneratePairingCode = roomViewModel::generatePairingCode,
                            onImportPairingCode = roomViewModel::importPairingCode,
                        )
                    }
                    composable(Destination.Appearance.route) {
                        AppearanceSettingsScreen(
                            dynamicColor = dynamicColor,
                            themePreset = themePreset,
                            onThemePresetChange = onThemePresetChange,
                            onDynamicColorChange = onDynamicColorChange,
                            onAppIconChanged = { activeAppIcon = it },
                            backgroundImagePath = bgPath,
                            backgroundOpacity = bgOpacity,
                            backgroundBlur = bgBlur,
                            onBackgroundImageChanged = { path ->
                                appSettings.backgroundImagePath = path
                                bgPath = path
                            },
                            onBackgroundOpacityChanged = { op ->
                                appSettings.backgroundOpacity = op
                                bgOpacity = op
                            },
                            onBackgroundBlurChanged = { blur ->
                                appSettings.backgroundBlur = blur
                                bgBlur = blur
                            },
                        )
                    }
                    composable(Destination.Usage.route) {
                        UsageScreen(
                            serverUrl = state.serverUrl,
                            onRequestUsageAccess = {
                                usageAccessLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            },
                            onOpenAppRules = { navController.navigate(Destination.Apps.route) },
                        )
                    }
                    composable(Destination.Apps.route) {
                        AppRulesScreen(
                            onBack = { navController.popBackStack() },
                            onManageCategories = {
                                navController.navigate(Destination.Categories.route)
                            },
                        )
                    }
                    composable(Destination.Categories.route) {
                        CategoryManagerScreen(onBack = { navController.popBackStack() })
                    }
                    composable(Destination.SyncList.route) {
                        SyncListScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }

    avatarCropUri?.let { uri ->
        AvatarCropDialog(
            uri = uri,
            onDismiss = { avatarCropUri = null },
            onConfirm = { bitmap ->
                avatarCropUri = null
                roomViewModel.setAvatar(bitmap)
            },
        )
    }

    availableUpdate?.let { update ->
        InAppUpdateDialog(
            currentVersion = currentVersion,
            info = update,
            onDismiss = { availableUpdate = null },
            onNever = {
                appSettings.ignoredUpdateVersion = update.latestVersion
                appSettings.ignoredUpdateForAppVersion = currentVersion
                availableUpdate = null
            },
        )
    }
}

@Composable
private fun MiniTimerPill(
    stateLabel: String,
    timeText: String,
    isBreak: Boolean,
    onClick: () -> Unit,
) {
    val container = if (isBreak) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (isBreak) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        contentColor = content,
        modifier = Modifier
            .padding(end = 6.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = if (isBreak) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 5.dp)
                    .size(6.dp),
            ) {}
            Text("$stateLabel $timeText", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ConnectionPill(status: ConnectionStatus, onlineCount: Int) {
    val dotColor = when (status) {
        ConnectionStatus.Connected -> Color(0xFF2E9E6E)
        ConnectionStatus.Error -> MaterialTheme.colorScheme.error
        ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.primary
        ConnectionStatus.Idle -> MaterialTheme.colorScheme.outline
    }
    val label = when (status) {
        ConnectionStatus.Connected -> if (onlineCount > 0) "已连接 $onlineCount 人" else "已连接"
        ConnectionStatus.Connecting -> "连接中"
        ConnectionStatus.Reconnecting -> "重连中"
        ConnectionStatus.Error -> "未连接"
        ConnectionStatus.Idle -> "未连接"
    }

    Row(
        modifier = Modifier.padding(end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = dotColor,
            modifier = Modifier
                .padding(end = 6.dp)
                .size(7.dp),
        ) {}
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
