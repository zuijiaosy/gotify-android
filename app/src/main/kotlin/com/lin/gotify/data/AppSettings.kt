package com.lin.gotify.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

/**
 * 应用配置。对标 gotify-mac 的 AppConfig.swift，但存储改用 DataStore（ADR-A004）：
 * Android 沙箱下用户无法手工编辑应用私有目录的文件，config.json 的意义不成立。
 *
 * lastReadMessageID 是已读水位线，沿用 mac 版 ADR-011：id 大于它的消息视为未读。
 */
data class AppConfig(
    val serverURL: String = DEFAULT_SERVER_URL,
    val clientToken: String = "",
    val notificationsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val lastReadMessageID: Long = 0L
) {
    val isConfigured: Boolean
        get() = clientToken.isNotBlank() && serverURL.isNotBlank()

    /** 身份标识：变化时旧服务器的消息与水位线全部作废 */
    val identity: String
        get() = "$serverURL|$clientToken"

    companion object {
        /** 模拟器访问宿主机固定用 10.0.2.2；真机需改成局域网地址 */
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:18080"
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "gotify_config")

class AppSettings(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val CLIENT_TOKEN = stringPreferencesKey("client_token")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val LAST_READ_MESSAGE_ID = longPreferencesKey("last_read_message_id")
    }

    val flow: Flow<AppConfig> = context.dataStore.data.map { it.toConfig() }

    suspend fun current(): AppConfig = flow.first()

    /** 供 Service 在非协程上下文启动时读取；调用点已在后台线程 */
    fun currentBlocking(): AppConfig = runBlocking { current() }

    suspend fun update(transform: (AppConfig) -> AppConfig) {
        context.dataStore.edit { prefs ->
            val updated = transform(prefs.toConfig())
            prefs[Keys.SERVER_URL] = updated.serverURL
            prefs[Keys.CLIENT_TOKEN] = updated.clientToken
            prefs[Keys.NOTIFICATIONS_ENABLED] = updated.notificationsEnabled
            prefs[Keys.SOUND_ENABLED] = updated.soundEnabled
            prefs[Keys.LAST_READ_MESSAGE_ID] = updated.lastReadMessageID
        }
    }

    /** 缺字段时逐个回默认值，绝不整体降级——否则用户已配置的地址/Token 看起来像"丢失" */
    private fun Preferences.toConfig() = AppConfig(
        serverURL = this[Keys.SERVER_URL] ?: AppConfig.DEFAULT_SERVER_URL,
        clientToken = this[Keys.CLIENT_TOKEN] ?: "",
        notificationsEnabled = this[Keys.NOTIFICATIONS_ENABLED] ?: true,
        soundEnabled = this[Keys.SOUND_ENABLED] ?: true,
        lastReadMessageID = this[Keys.LAST_READ_MESSAGE_ID] ?: 0L
    )
}
