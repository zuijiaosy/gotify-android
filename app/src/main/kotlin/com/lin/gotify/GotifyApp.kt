package com.lin.gotify

import android.app.Application
import android.content.Context
import com.lin.gotify.data.AppSettings
import com.lin.gotify.data.GotifyRepository
import com.lin.gotify.notify.NotificationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 持有 Application 级单例。Activity 会随转屏/退后台销毁重建，
 * 消息仓库与连接状态必须活在这一层，否则每次重建都会丢失。
 */
class GotifyApp : Application() {

    lateinit var settings: AppSettings
        private set
    lateinit var notifier: NotificationService
        private set
    lateinit var repository: GotifyRepository
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        notifier = NotificationService(this)
        notifier.createChannels()
        repository = GotifyRepository(settings, notifier)
    }
}

val Context.gotifyApp: GotifyApp
    get() = applicationContext as GotifyApp
