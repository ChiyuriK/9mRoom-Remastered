package com.ninemroom.app.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ninemroom.app.NineRoomApplication
import com.ninemroom.app.data.ChatLine
import com.ninemroom.app.data.LogLine
import com.ninemroom.app.data.RoomMember
import com.ninemroom.app.feature.room.ChatComposer
import com.ninemroom.app.feature.room.ChatList
import com.ninemroom.app.feature.room.LogList
import com.ninemroom.app.feature.room.MemberDetail
import com.ninemroom.app.ui.GlassSegmentedControl
import com.ninemroom.app.ui.MemberAvatar
import com.ninemroom.app.ui.adaptiveImePadding
import com.ninemroom.app.ui.glassCardBorder
import com.ninemroom.app.ui.glassCardColors
import com.ninemroom.app.ui.theme.LocalPresetAtmosphere

/**
 * V2 统一自习室主页（对标 Windows V2 扁平通透设计）：
 * - 顶部单行紧凑房间头（房间名 + 内联复制房间码 + 在线人数）
 * - 单层毛玻璃分段器（席位 / 聊天 / 动态），彻底消除旧版两层嵌套割裂感
 * - 席位页直接呈现紧凑「我的状态控制条」+ 全量在线席位卡片
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    roomName: String,
    roomCode: String,
    members: List<RoomMember>,
    selfId: String?,
    selfMode: String,
    currentTodo: String,
    chat: List<ChatLine>,
    logs: List<LogLine>,
    onCopyRoomCode: () -> Unit,
    onCopyInvite: () -> Unit = {},
    canRenameRoom: Boolean = false,
    onRenameRoom: suspend (String) -> Result<String> = { Result.failure(IllegalStateException("不支持")) },
    onModeChange: (String) -> Unit,
    onEditStatus: () -> Unit,
    onSendChat: (String) -> Unit,
    onPoke: (String) -> Unit,
    onChangeAvatar: () -> Unit,
    onTimerChanged: () -> Unit,
) {
    val self = members.firstOrNull { it.id == selfId }
    val onlineCount = members.count { it.online }
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var draft by rememberSaveable { mutableStateOf("") }
    var selectedMember by remember { mutableStateOf<RoomMember?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameDraft by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf(false) }
    val renameScope = rememberCoroutineScope()
    val memberSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val chatLabel = if (chat.isEmpty()) "聊天" else "聊天 (${chat.size})"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .adaptiveImePadding(),
    ) {
        // 1. 紧凑房间头（标题 + 复制房间码放同行）
        CompactRoomHeader(
            roomName = roomName.ifBlank { "未命名房间" },
            roomCode = roomCode,
            onlineCount = onlineCount,
            canRenameRoom = canRenameRoom,
            onRequestRename = {
                renameDraft = roomName
                renameError = null
                showRenameDialog = true
            },
            onCopyRoomCode = onCopyRoomCode,
            onCopyInvite = onCopyInvite,
        )

        // 2. 单层毛玻璃三段切换：席位 | 聊天 | 动态
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            GlassSegmentedControl(
                options = listOf("席位", chatLabel, "动态"),
                selectedIndex = activeTab,
                onSelect = { activeTab = it },
            )
        }

        // 3. 内容区
        when (activeTab) {
            0 -> SeatsTabContent(
                members = members,
                self = self,
                selfId = selfId,
                selfMode = selfMode,
                currentTodo = currentTodo,
                onModeChange = onModeChange,
                onEditStatus = onEditStatus,
                onMemberClick = { selectedMember = it },
                onTimerChanged = onTimerChanged,
                modifier = Modifier.weight(1f),
            )

            1 -> {
                Box(Modifier.weight(1f)) {
                    ChatList(chat, selfId, members) { selectedMember = it }
                }
                ChatComposer(
                    value = draft,
                    onValueChange = { draft = it },
                    onSend = {
                        val message = draft.trim()
                        if (message.isNotBlank()) {
                            onSendChat(message)
                            draft = ""
                        }
                    },
                )
            }

            else -> {
                Box(Modifier.weight(1f)) {
                    LogList(logs)
                }
            }
        }
    }

    selectedMember?.let { member ->
        ModalBottomSheet(
            onDismissRequest = { selectedMember = null },
            sheetState = memberSheetState,
        ) {
            MemberDetail(
                member = member,
                isSelf = member.id == selfId,
                onChangeAvatar = if (member.id == selfId) {
                    {
                        selectedMember = null
                        onChangeAvatar()
                    }
                } else {
                    null
                },
                onPoke = { onPoke(member.id) },
            )
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { if (!renaming) showRenameDialog = false },
            title = { Text("修改房间名") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { if (it.length <= 40) renameDraft = it },
                        label = { Text("新房间名（1–40 字）") },
                        singleLine = true,
                        enabled = !renaming,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!renameError.isNullOrBlank()) {
                        Text(
                            renameError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !renaming && renameDraft.trim().isNotEmpty(),
                    onClick = {
                        renameScope.launch {
                            renaming = true
                            renameError = null
                            onRenameRoom(renameDraft.trim())
                                .onSuccess { showRenameDialog = false }
                                .onFailure { err -> renameError = err.message ?: "修改失败" }
                            renaming = false
                        }
                    },
                ) { Text(if (renaming) "保存中…" else "保存") }
            },
            dismissButton = {
                TextButton(
                    enabled = !renaming,
                    onClick = { showRenameDialog = false },
                ) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CompactRoomHeader(
    roomName: String,
    roomCode: String,
    onlineCount: Int,
    canRenameRoom: Boolean = false,
    onRequestRename: () -> Unit = {},
    onCopyRoomCode: () -> Unit,
    onCopyInvite: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                roomName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (canRenameRoom) {
                IconButton(
                    onClick = onRequestRename,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = "修改房间名",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (roomCode.isNotBlank()) {
                Surface(
                    onClick = onCopyRoomCode,
                    shape = CircleShape,
                    color = LocalPresetAtmosphere.current.canvasGlass,
                    border = glassCardBorder(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = "复制房间码",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            roomCode,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Surface(
                    onClick = onCopyInvite,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                ) {
                    Text(
                        "邀请",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Text(
                "$onlineCount 人在线",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun SeatsTabContent(
    members: List<RoomMember>,
    self: RoomMember?,
    selfId: String?,
    selfMode: String,
    currentTodo: String,
    onModeChange: (String) -> Unit,
    onEditStatus: () -> Unit,
    onMemberClick: (RoomMember) -> Unit,
    onTimerChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as NineRoomApplication }
    val focusState by app.focusTimer.state.collectAsStateWithLifecycle()
    val localTodayFocus by app.roomController.todayFocusSeconds.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 仅在计时进行中显示一行轻巧计时条，平时不堆叠冗余大卡片
        if (focusState.running) {
            item(key = "active-timer-strip") {
                ActiveTimerStrip(
                    phaseName = if (focusState.countUp) "正计时专注中" else "${focusState.phaseName}中",
                    display = focusState.display,
                    running = focusState.running,
                    onToggle = {
                        app.focusTimer.pause()
                        onTimerChanged()
                    },
                )
            }
        }

        // 紧凑「我的状态」控制卡
        item(key = "self-status-card") {
            SelfStatusCompactCard(
                self = self,
                selfMode = selfMode,
                currentTodo = currentTodo,
                todayFocusSeconds = self?.focusSecondsToday ?: localTodayFocus,
                onModeChange = onModeChange,
                onEdit = onEditStatus,
            )
        }

        // 席位分区标题
        item(key = "seats-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "在线席位",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${members.size} 人",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (members.isEmpty()) {
            item(key = "empty-seats") {
                Card(
                    colors = glassCardColors(),
                    border = glassCardBorder(),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "正在等待房间成员同步…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            }
        } else {
            items(members, key = { it.id }) { member ->
                SeatMemberCard(
                    member = member,
                    isSelf = member.id == selfId,
                    onClick = { onMemberClick(member) },
                )
            }
        }
    }
}

@Composable
private fun ActiveTimerStrip(
    phaseName: String,
    display: String,
    running: Boolean,
    onToggle: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                phaseName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            Text(
                display,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(end = 10.dp),
            )
            Surface(
                onClick = onToggle,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        if (running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(if (running) "暂停" else "继续", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun SelfStatusCompactCard(
    self: RoomMember?,
    selfMode: String,
    currentTodo: String,
    todayFocusSeconds: Long,
    onModeChange: (String) -> Unit,
    onEdit: () -> Unit,
) {
    val modes = listOf("focusing" to "专注", "resting" to "休息", "away" to "离开", "invisible" to "隐身")
    val selectedIdx = modes.indexOfFirst { it.first == selfMode }.coerceAtLeast(0)

    Card(
        colors = glassCardColors(),
        border = glassCardBorder(),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "我的状态",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onEdit,
                    shape = CircleShape,
                    color = LocalPresetAtmosphere.current.canvasGlass,
                    border = glassCardBorder(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            "同步项",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            GlassSegmentedControl(
                options = modes.map { it.second },
                selectedIndex = selectedIdx,
                onSelect = { idx -> onModeChange(modes[idx].first) },
            )

            val statusLine = self?.statusText?.takeIf { it.isNotBlank() }
                ?: "已进入自习室，正在同步状态…"
            Text(
                statusLine,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 20.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(modifier = Modifier.fillMaxWidth()) {
                StatusMetric(
                    label = "今日专注",
                    value = formatFocus(todayFocusSeconds),
                    modifier = Modifier.weight(1f),
                )
                StatusMetric(
                    label = "当前待办",
                    value = currentTodo.ifBlank { "暂无待办" },
                    modifier = Modifier.weight(1.3f),
                )
            }
        }
    }
}

@Composable
private fun SeatMemberCard(
    member: RoomMember,
    isSelf: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        colors = glassCardColors(),
        border = glassCardBorder(),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box {
                MemberAvatar(
                    avatar = member.avatar,
                    initial = member.initial,
                    size = 44.dp,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(1.5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                member.isLocked || member.isReconnecting -> MaterialTheme.colorScheme.tertiary
                                member.online -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            if (isSelf) "${member.name}（我）" else member.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        ) {
                            Text(
                                member.deviceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (member.focusSecondsToday > 0) {
                        Text(
                            formatFocus(member.focusSecondsToday),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                Text(
                    when {
                        member.isLocked -> "🔒 锁定中  ${member.agoText}"
                        member.isReconnecting -> "重连中  ${member.modeLabel}"
                        !member.online -> "离线"
                        else -> "${member.modeLabel}  同步于 ${member.agoText}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (member.isLocked || member.isReconnecting) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )

                if (member.statusText.isNotBlank()) {
                    Text(
                        member.statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 20.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun formatFocus(seconds: Long): String {
    if (seconds <= 0) return "0 分钟"
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes 分钟" else "${minutes / 60} 小时 ${minutes % 60} 分"
}

@Composable
private fun StatusMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
