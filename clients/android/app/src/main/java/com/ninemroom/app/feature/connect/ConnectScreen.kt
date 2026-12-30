package com.ninemroom.app.feature.connect

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.ninemroom.app.R
import com.ninemroom.app.RoomUiState
import com.ninemroom.app.data.AppIconSwitcher
import com.ninemroom.app.data.AppIconVariant
import com.ninemroom.app.data.ConnectionStatus
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ConnectScreen(
    state: RoomUiState,
    onConnect: (server: String, room: String, name: String) -> Unit,
    onCreateFriendRoom: suspend (server: String, roomName: String, displayName: String) -> Result<String> = { _, _, _ ->
        Result.failure(IllegalStateException("不支持"))
    },
    onParseInvite: (String) -> Pair<String?, String?> = { null to null },
    onImportPairingCode: (String) -> Result<String> = { Result.failure(IllegalStateException("不支持")) },
    onRemoveRecentRoom: (code: String, server: String) -> Unit = { _, _ -> },
    onRemoveRecentServer: (server: String) -> Unit = {},
) {
    var server by rememberSaveable(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var room by rememberSaveable(state.roomCode) { mutableStateOf(state.roomCode) }
    var name by rememberSaveable(state.displayName) { mutableStateOf(state.displayName) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newRoomName by remember { mutableStateOf("") }
    var creatingRoom by remember { mutableStateOf(false) }
    var quickTip by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val haptic = LocalHapticFeedback.current

    val connecting = state.status == ConnectionStatus.Connecting
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val context = LocalContext.current
            val iconVariant = remember { AppIconSwitcher.current(context) }
            Image(
                painter = painterResource(
                    if (iconVariant == AppIconVariant.MIYU) {
                        R.drawable.icon_preview_miyu
                    } else {
                        R.drawable.icon_preview_standard
                    },
                ),
                contentDescription = "9mRoom+",
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(18.dp)),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "9mRoom+",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "一起安静地做点事",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 26.dp),
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("连接到房间", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "已默认填入公共服务器，可直接新建或加入好友房间，也可随时改为自建地址。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
                    )

                    OutlinedTextField(
                        value = server,
                        onValueChange = { server = it },
                        label = { Text("服务器地址") },
                        placeholder = { Text("例如 9mroom.patchouli.work 或自建地址") },
                        singleLine = true,
                        enabled = !connecting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.recentServers.size > 1) {
                        Text(
                            "最近服务器（长按可删除）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            state.recentServers.forEach { item ->
                                val shortLabel = item.removePrefix("https://").removePrefix("http://")
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .combinedClickable(
                                            onClick = { server = item },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onRemoveRecentServer(item)
                                                quickTip = "已删除最近服务器：$shortLabel"
                                            },
                                        ),
                                ) {
                                    Text(
                                        shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it.lowercase() },
                        label = { Text("房间码") },
                        placeholder = { Text("例如 demo") },
                        singleLine = true,
                        enabled = !connecting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state.recentRooms.isNotEmpty()) {
                        Text(
                            "最近房间（长按可删除）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            state.recentRooms.forEach { item ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .combinedClickable(
                                            onClick = {
                                                room = item.code
                                                if (item.server.isNotBlank()) {
                                                    server = item.server
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onRemoveRecentRoom(item.code, item.server)
                                                quickTip = "已删除最近房间：${item.label}"
                                            },
                                        ),
                                ) {
                                    Text(
                                        item.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 24) name = it },
                        label = { Text("昵称") },
                        placeholder = { Text("房间内显示的名字") },
                        singleLine = true,
                        enabled = !connecting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!state.error.isNullOrBlank()) {
                        Text(
                            state.error.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }

                    if (!quickTip.isNullOrBlank()) {
                        Text(
                            quickTip.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }

                    Button(
                        onClick = { onConnect(server, room, name) },
                        enabled = !connecting && !creatingRoom && server.isNotBlank() && room.isNotBlank() && name.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                    ) {
                        if (connecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(end = 10.dp),
                                strokeWidth = 2.dp,
                            )
                            Text("正在连接…")
                        } else {
                            Text("进入房间")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                if (server.isBlank()) {
                                    quickTip = "请先填写服务器地址，再新建好友自习室"
                                } else {
                                    quickTip = null
                                    showCreateDialog = true
                                }
                            },
                            enabled = !connecting && !creatingRoom,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("新建好友房", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val clipText = clipboard.getClipEntry()?.clipData
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                        ?.text
                                        ?.toString()
                                        .orEmpty()
                                        .trim()
                                    if (clipText.isBlank()) {
                                        quickTip = "剪贴板为空"
                                        return@launch
                                    }
                                    if (clipText.contains("9mroom://pair?", ignoreCase = true) ||
                                        clipText.contains("/pair?", ignoreCase = true)
                                    ) {
                                        onImportPairingCode(clipText)
                                            .onSuccess { quickTip = it }
                                            .onFailure { quickTip = it.message ?: "配对码无效" }
                                    } else {
                                        val (s, r) = onParseInvite(clipText)
                                        if (!s.isNullOrBlank()) server = s
                                        if (!r.isNullOrBlank()) room = r.lowercase()
                                        quickTip = if (!s.isNullOrBlank() || !r.isNullOrBlank()) {
                                            "已从剪贴板填入邀请信息"
                                        } else {
                                            "剪贴板中未识别到邀请文案或配对码"
                                        }
                                    }
                                }
                            },
                            enabled = !connecting && !creatingRoom,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("粘贴邀请", maxLines = 1)
                        }
                    }
                }
            }

            if (showCreateDialog) {
                AlertDialog(
                    onDismissRequest = { if (!creatingRoom) showCreateDialog = false },
                    title = { Text("新建好友自习室") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "将在 $server 创建一个私密 6 位房间码自习室。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = newRoomName,
                                onValueChange = { if (it.length <= 40) newRoomName = it },
                                label = { Text("自习室名称（选填）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            enabled = !creatingRoom,
                            onClick = {
                                scope.launch {
                                    creatingRoom = true
                                    val res = onCreateFriendRoom(server, newRoomName, name)
                                    creatingRoom = false
                                    res.onSuccess { code ->
                                        showCreateDialog = false
                                        newRoomName = ""
                                        room = code
                                    }.onFailure { err ->
                                        showCreateDialog = false
                                        quickTip = err.message ?: "创建失败"
                                    }
                                }
                            },
                        ) {
                            Text(if (creatingRoom) "创建中…" else "创建并加入")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            enabled = !creatingRoom,
                            onClick = { showCreateDialog = false },
                        ) { Text("取消") }
                    },
                )
            }

            Column(
                modifier = Modifier.padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                )
                Text(
                    "只上传房间需要的状态；窗口标题、文件名和屏幕内容不会上传。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
