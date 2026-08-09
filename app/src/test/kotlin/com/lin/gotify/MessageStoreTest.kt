package com.lin.gotify

import com.lin.gotify.data.MessageStore
import com.lin.gotify.model.GotifyMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 移植自 gotify-mac 的 MessageStoreTests.swift */
class MessageStoreTest {

    private fun msg(id: Long) = GotifyMessage(id = id, appid = 1, title = "t$id", message = "m$id")

    @Test
    fun `乱序合并后按id降序`() {
        val store = MessageStore()
        store.merge(listOf(msg(3), msg(1), msg(5), msg(2)))
        assertEquals(listOf(5L, 3L, 2L, 1L), store.messages.map { it.id })
    }

    @Test
    fun `合并去重且只返回新增`() {
        val store = MessageStore()
        store.merge(listOf(msg(1), msg(2)))
        val added = store.merge(listOf(msg(2), msg(3), msg(3)))
        assertEquals(listOf(3L), added.map { it.id })
        assertEquals(listOf(3L, 2L, 1L), store.messages.map { it.id })
    }

    @Test
    fun `插入保持降序且重复返回false`() {
        val store = MessageStore()
        store.merge(listOf(msg(10), msg(5)))
        assertTrue(store.insert(msg(7)))
        assertEquals(listOf(10L, 7L, 5L), store.messages.map { it.id })
        assertFalse(store.insert(msg(7)))
        assertEquals(3, store.messages.size)
        assertTrue(store.insert(msg(20)))
        assertEquals(20L, store.messages.first().id)
    }

    @Test
    fun `超出上限裁剪最旧`() {
        val store = MessageStore(maxCount = 5)
        store.merge((1L..7L).map { msg(it) })
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L), store.messages.map { it.id })
        // 被裁掉的旧 id 可以重新插入（不在 knownIDs 中），但会立即被再次裁剪
        assertTrue(store.insert(msg(1)))
        assertEquals(listOf(7L, 6L, 5L, 4L, 3L), store.messages.map { it.id })
    }

    @Test
    fun `maxKnownID取最新`() {
        val store = MessageStore()
        assertEquals(0L, store.maxKnownID)
        store.merge(listOf(msg(4), msg(9)))
        assertEquals(9L, store.maxKnownID)
    }

    @Test
    fun `清空后可重新接收同一批消息`() {
        val store = MessageStore()
        store.merge(listOf(msg(1), msg(2)))
        store.clear()
        assertEquals(0L, store.maxKnownID)
        assertEquals(listOf(2L, 1L), store.merge(listOf(msg(1), msg(2))).map { it.id }.sortedDescending())
    }
}
