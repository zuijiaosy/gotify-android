package com.lin.gotify.data

import com.lin.gotify.model.GotifyMessage

/**
 * 消息仓库：按 id 降序、去重、只保留最近 maxCount 条。纯逻辑，无网络无 UI。
 * 移植自 gotify-mac 的 MessageStore.swift。
 */
class MessageStore(private val maxCount: Int = 200) {

    private val _messages = mutableListOf<GotifyMessage>()
    private val knownIDs = mutableSetOf<Long>()

    val messages: List<GotifyMessage>
        get() = _messages.toList()

    /** 当前最大消息 id；空仓库为 0 */
    val maxKnownID: Long
        get() = _messages.firstOrNull()?.id ?: 0L

    /** 批量合并（初次加载/重连补拉），返回真正新增的消息（供通知判断） */
    fun merge(incoming: List<GotifyMessage>): List<GotifyMessage> {
        val fresh = incoming.filter { knownIDs.add(it.id) }
        if (fresh.isEmpty()) return emptyList()
        _messages.addAll(fresh)
        _messages.sortByDescending { it.id }
        trim()
        return fresh
    }

    /** WebSocket 单条插入；返回 false 表示 id 已存在（去重） */
    fun insert(message: GotifyMessage): Boolean {
        if (!knownIDs.add(message.id)) return false
        val index = _messages.indexOfFirst { it.id < message.id }
        if (index >= 0) _messages.add(index, message) else _messages.add(message)
        trim()
        return true
    }

    fun clear() {
        _messages.clear()
        knownIDs.clear()
    }

    private fun trim() {
        if (_messages.size > maxCount) {
            // 淘汰尾部（最旧）的消息，knownIDs 必须同步收缩，
            // 否则被淘汰的 id 永远无法再次进入仓库
            while (_messages.size > maxCount) {
                val removed = _messages.removeAt(_messages.size - 1)
                knownIDs.remove(removed.id)
            }
        }
    }
}
