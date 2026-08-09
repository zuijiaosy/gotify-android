package com.lin.gotify.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lin.gotify.data.AppConfig
import com.lin.gotify.net.GotifyClient
import com.lin.gotify.net.GotifyError
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    config: AppConfig,
    onSave: (AppConfig) -> Unit,
    onBack: () -> Unit
) {
    var serverURL by remember(config.serverURL) { mutableStateOf(config.serverURL) }
    var token by remember(config.clientToken) { mutableStateOf(config.clientToken) }
    var notifications by remember(config.notificationsEnabled) {
        mutableStateOf(config.notificationsEnabled)
    }
    var sound by remember(config.soundEnabled) { mutableStateOf(config.soundEnabled) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            OutlinedTextField(
                value = serverURL,
                onValueChange = { serverURL = it; testResult = null },
                label = { Text("服务器地址") },
                supportingText = { Text("形如 http://192.168.1.10:18080；模拟器访问本机用 10.0.2.2") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it; testResult = null },
                label = { Text("Client Token") },
                supportingText = { Text("在 Gotify 网页端 CLIENTS 页创建") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    enabled = !testing && token.isNotBlank() && serverURL.isNotBlank(),
                    onClick = {
                        testing = true
                        testResult = null
                        scope.launch {
                            testResult = testConnection(serverURL, token)
                            testing = false
                        }
                    }
                ) {
                    Text(if (testing) "测试中…" else "测试连接")
                }
                testResult?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            SwitchRow("新消息通知", notifications) { notifications = it }
            SwitchRow("通知声音", sound, enabled = notifications) { sound = it }

            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    onSave(
                        config.copy(
                            serverURL = serverURL.trim(),
                            clientToken = token.trim(),
                            notificationsEnabled = notifications,
                            soundEnabled = sound
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("保存")
            }
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** 用表单里的草稿值试连，不影响当前生效的连接 */
private suspend fun testConnection(serverURL: String, token: String): String = try {
    val user = GotifyClient(serverURL.trim(), token.trim()).currentUser()
    "✓ 已连接：${user.name}"
} catch (_: GotifyError.Unauthorized) {
    "✗ Token 无效（401）"
} catch (e: GotifyError.Http) {
    "✗ HTTP ${e.code}"
} catch (_: Exception) {
    "✗ 无法连接服务器"
}
