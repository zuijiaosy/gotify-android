package com.lin.gotify.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lin.gotify.data.ConnectionState
import com.lin.gotify.data.UiState
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.model.PriorityTier
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageListScreen(
    state: UiState,
    onSelect: (GotifyMessage) -> Unit,
    onOpenSettings: () -> Unit,
    onMarkAllRead: () -> Unit,
    onRefresh: () -> Unit
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val unreadCount = remember(state.messages, state.config.lastReadMessageID) {
        state.messages.count { state.isUnread(it) }
    }
    val showBanner = state.messages.isNotEmpty() && when (state.connection) {
        is ConnectionState.Reconnecting,
        is ConnectionState.Failed,
        is ConnectionState.Unconfigured -> true
        is ConnectionState.Checking,
        is ConnectionState.Connected -> false
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        floatingActionButton = {
            if (state.messages.isNotEmpty() && listState.canScrollBackward) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.scrollToItem(0) } }
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "回到顶部")
                }
            }
        },
        topBar = {
            Column {
                TopAppBar(
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "最近消息",
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1
                                )
                                if (unreadCount > 0) {
                                    UnreadBadge(unreadCount)
                                }
                            }
                            ConnectionStatusIndicator(state.connection)
                        }
                    },
                    actions = {
                        IconButton(onClick = onMarkAllRead, enabled = state.hasUnread) {
                            Icon(Icons.Default.Check, contentDescription = "全部标为已读")
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "重新检查连接")
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Default.Settings, contentDescription = "设置")
                        }
                    }
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            AnimatedVisibility(
                visible = showBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                ConnectionBanner(
                    connection = state.connection,
                    onRefresh = onRefresh,
                    onOpenSettings = onOpenSettings
                )
            }

            if (state.messages.isEmpty()) {
                EmptyHint(
                    state = state,
                    onOpenSettings = onOpenSettings,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageRow(
                            message = message,
                            appName = state.appName(message.appid),
                            isUnread = state.isUnread(message),
                            onClick = { onSelect(message) }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 31.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
        )
    }
}

/** 顶栏精简连接状态：用语义圆点/进度指示器 + 短状态标签，避免长提示在顶栏被截断 */
@Composable
private fun ConnectionStatusIndicator(connection: ConnectionState) {
    val gotifyColors = GotifyThemeTokens.colors
    val (label, dotColor, isChecking) = when (connection) {
        is ConnectionState.Connected -> Triple("已连接", gotifyColors.statusConnected, false)
        is ConnectionState.Checking -> Triple("检查中…", MaterialTheme.colorScheme.primary, true)
        is ConnectionState.Reconnecting -> Triple("重连中", gotifyColors.statusReconnecting, false)
        is ConnectionState.Failed -> Triple("连接异常", MaterialTheme.colorScheme.error, false)
        is ConnectionState.Unconfigured -> Triple("未配置", MaterialTheme.colorScheme.outline, false)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isChecking) {
            CircularProgressIndicator(
                modifier = Modifier.size(10.dp),
                strokeWidth = 1.5.dp,
                color = dotColor
            )
        } else {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(dotColor, CircleShape)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (connection is ConnectionState.Unconfigured) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                dotColor
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** 列表已有消息时的异常/重连内联提示条，完整展示原因并提供就地恢复操作 */
@Composable
private fun ConnectionBanner(
    connection: ConnectionState,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val gotifyColors = GotifyThemeTokens.colors
    val (message, containerColor, contentColor, actionLabel, onAction) = when (connection) {
        is ConnectionState.Reconnecting -> BannerSpec(
            message = connection.hint,
            containerColor = gotifyColors.statusReconnectingContainer,
            contentColor = gotifyColors.statusOnReconnectingContainer,
            actionLabel = "重试",
            onAction = onRefresh
        )
        is ConnectionState.Failed -> {
            val isAuthError = connection.hint.contains("401") || connection.hint.contains("Token")
            BannerSpec(
                message = connection.hint,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                actionLabel = if (isAuthError) "设置" else "重试",
                onAction = if (isAuthError) onOpenSettings else onRefresh
            )
        }
        is ConnectionState.Unconfigured -> BannerSpec(
            message = connection.hint,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            actionLabel = "去设置",
            onAction = onOpenSettings
        )
        else -> return
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (connection is ConnectionState.Unconfigured) {
                    Icons.Outlined.Settings
                } else {
                    Icons.Default.Warning
                },
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor
                )
            }
        }
    }
}

private data class BannerSpec(
    val message: String,
    val containerColor: Color,
    val contentColor: Color,
    val actionLabel: String,
    val onAction: () -> Unit
)

@Composable
private fun EmptyHint(
    state: UiState,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gotifyColors = GotifyThemeTokens.colors
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (val c = state.connection) {
                is ConnectionState.Checking -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "正在连接服务器…",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "正在验证连接并拉取最新消息",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                is ConnectionState.Connected -> {
                    EmptyStateIcon(
                        icon = Icons.Outlined.Notifications,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "暂无消息",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "实时推送通道已就绪，收到新消息后会立即显示在这里",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = onRefresh) {
                        Text("刷新")
                    }
                }

                is ConnectionState.Unconfigured -> {
                    EmptyStateIcon(
                        icon = Icons.Outlined.Settings,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "欢迎使用 Gotify",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        c.hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("前往设置")
                    }
                }

                is ConnectionState.Reconnecting -> {
                    EmptyStateIcon(
                        icon = Icons.Outlined.Warning,
                        containerColor = gotifyColors.statusReconnectingContainer,
                        contentColor = gotifyColors.statusOnReconnectingContainer
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "正在尝试重连",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        c.hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    OutlinedButton(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("立即重试")
                    }
                }

                is ConnectionState.Failed -> {
                    EmptyStateIcon(
                        icon = Icons.Outlined.Warning,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "连接失败",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        c.hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("重试")
                        }
                        OutlinedButton(
                            onClick = onOpenSettings,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("检查设置")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateIcon(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = CircleShape,
        modifier = Modifier.size(56.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun MessageRow(
    message: GotifyMessage,
    appName: String,
    isUnread: Boolean,
    onClick: () -> Unit
) {
    val gotifyColors = GotifyThemeTokens.colors
    val tier = PriorityTier.of(message.displayPriority)
    val tierColor = tier.accentColor(gotifyColors)
    val preview = remember(message.id, message.message) {
        message.previewText.compactPreview()
    }
    val rowBackground = if (isUnread) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.055f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .height(IntrinsicSize.Min)
    ) {
        // 优先级色条：随消息内容高度自适应，未读全饱和、已读略降饱和以突出新消息
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .background(
                    color = tierColor.copy(alpha = if (isUnread) 1f else 0.55f),
                    shape = RoundedCornerShape(2.dp)
                )
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isUnread) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tier == PriorityTier.CRITICAL) {
                        Surface(
                            color = tier.containerColor(gotifyColors),
                            contentColor = tier.textColor(gotifyColors),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = tier.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp
                                ),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isUnread) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                    }
                    Text(
                        text = message.relativeTime,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isUnread) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = message.displayTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isUnread) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (preview.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
