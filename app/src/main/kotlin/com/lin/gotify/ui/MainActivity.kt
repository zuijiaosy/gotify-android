package com.lin.gotify.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.lin.gotify.data.AppConfig
import com.lin.gotify.gotifyApp
import com.lin.gotify.service.WebSocketService
import kotlinx.coroutines.launch

private sealed interface Screen {
    data object List : Screen
    data class Detail(val messageId: Long) : Screen
    data object Settings : Screen
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GotifyTheme {
                AppRoot()
            }
        }
    }

    @Composable
    private fun AppRoot() {
        val app = gotifyApp
        val state by app.repository.state.collectAsState()
        val scope = rememberCoroutineScope()
        var screen by remember { mutableStateOf<Screen>(Screen.List) }

        // Android 13+ 不给权限就收不到任何通知，进来先要
        val permissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }

        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            app.repository.reloadConfig()
            if (app.settings.current().isConfigured) {
                WebSocketService.start(this@MainActivity)
            } else {
                // 未配置时服务不会启动，没人把状态从初始的「检查中」推进到「未配置」，
                // 首页会一直显示正在连接。refresh() 在未配置时只发布状态、不发请求
                app.repository.refresh()
            }
        }

        when (val current = screen) {
            is Screen.List -> MessageListScreen(
                state = state,
                onSelect = { screen = Screen.Detail(it.id) },
                onOpenSettings = { screen = Screen.Settings },
                onMarkAllRead = { scope.launch { app.repository.markAllRead() } },
                onRefresh = { WebSocketService.reconnect(this@MainActivity) }
            )

            is Screen.Detail -> {
                val message = state.messages.firstOrNull { it.id == current.messageId }
                if (message == null) {
                    // 消息被 200 条上限淘汰掉了，自动退回列表
                    LaunchedEffect(current.messageId) { screen = Screen.List }
                } else {
                    MessageDetailScreen(
                        message = message,
                        appName = state.appName(message.appid),
                        onBack = { screen = Screen.List }
                    )
                }
                BackHandler { screen = Screen.List }
            }

            is Screen.Settings -> {
                SettingsScreen(
                    config = state.config,
                    onSave = { updated -> saveConfig(updated) { screen = Screen.List } },
                    onBack = { screen = Screen.List }
                )
                BackHandler { screen = Screen.List }
            }
        }
    }

    private fun saveConfig(updated: AppConfig, onDone: () -> Unit) {
        val app = gotifyApp
        app.appScope.launch {
            val previous = app.settings.current()
            app.settings.update { updated }
            app.repository.reloadConfig()
            runOnUiThread {
                onDone()
                // 地址或 Token 变了必须重建连接；仅开关变化不必打断现有的流
                val identityChanged = previous.serverURL != updated.serverURL ||
                    previous.clientToken != updated.clientToken
                if (updated.isConfigured && (identityChanged || !previous.isConfigured)) {
                    WebSocketService.reconnect(this@MainActivity)
                }
            }
        }
    }
}
