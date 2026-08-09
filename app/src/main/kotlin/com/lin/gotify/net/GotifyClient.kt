package com.lin.gotify.net

import com.lin.gotify.model.CurrentUser
import com.lin.gotify.model.GotifyApplication
import com.lin.gotify.model.GotifyJson
import com.lin.gotify.model.GotifyMessage
import com.lin.gotify.model.PagedMessages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

sealed class GotifyError(message: String) : Exception(message) {
    object Unauthorized : GotifyError("Token 无效（401）")
    data class Http(val code: Int) : GotifyError("HTTP $code")
    object InvalidResponse : GotifyError("响应格式错误")
    object InvalidUrl : GotifyError("服务器地址无效")
}

/**
 * Gotify REST API 封装。移植自 gotify-mac 的 GotifyClient.swift。
 * 不引入 Retrofit / OpenAPI 生成代码——官方 Android 客户端为此背了 6217 行生成的 Java。
 */
class GotifyClient(
    private val baseUrl: String,
    private val token: String,
    private val http: OkHttpClient = defaultClient
) {
    companion object {
        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun currentUser(): CurrentUser = get("current/user")

    suspend fun applications(): List<GotifyApplication> = get("application")

    suspend fun messages(limit: Int = 100, since: Long? = null): PagedMessages =
        get("message") { builder ->
            builder.addQueryParameter("limit", limit.toString())
            since?.let { builder.addQueryParameter("since", it.toString()) }
        }

    /**
     * 重连补拉：Gotify 的 since 语义是「返回 id 小于 since 的消息」（往旧翻页），
     * 所以从最新页往回翻，直到覆盖已知的 afterID 或翻满 maxPages 页。
     * 逐行移植自 mac 版，语义容易搞反，不要"优化"。
     */
    suspend fun messagesNewer(afterID: Long, maxPages: Int = 3): List<GotifyMessage> {
        val collected = mutableListOf<GotifyMessage>()
        var since: Long? = null
        for (page in 0 until maxPages) {
            val result = messages(limit = 100, since = since)
            collected.addAll(result.messages)
            // 已经翻到已知消息，无需再往旧翻
            if (result.messages.any { it.id <= afterID }) break
            val nextSince = result.paging.since
            if (nextSince == null || result.messages.size < result.paging.limit) break
            since = nextSince
        }
        return collected.filter { it.id > afterID }
    }

    /** 应用图标地址（image 是相对路径，如 "static/defaultapp.png"） */
    fun imageUrl(app: GotifyApplication): String? {
        if (app.image.isBlank()) return null
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        return base.resolve(app.image)?.toString()
    }

    private suspend inline fun <reified T> get(
        path: String,
        noinline query: ((HttpUrl.Builder) -> Unit)? = null
    ): T {
        val base = baseUrl.toHttpUrlOrNull() ?: throw GotifyError.InvalidUrl
        val builder = base.newBuilder()
        path.split("/").filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        query?.invoke(builder)

        val request = Request.Builder()
            .url(builder.build())
            .header("X-Gotify-Key", token)
            .get()
            .build()

        val bodyText = withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 -> throw GotifyError.Unauthorized
                    !response.isSuccessful -> throw GotifyError.Http(response.code)
                    else -> response.body?.string() ?: throw GotifyError.InvalidResponse
                }
            }
        }
        return try {
            GotifyJson.decodeFromString<T>(bodyText)
        } catch (_: Exception) {
            throw GotifyError.InvalidResponse
        }
    }
}
