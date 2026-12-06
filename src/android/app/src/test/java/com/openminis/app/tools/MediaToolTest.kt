package com.openminis.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MediaTool 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 005 README。
 */
class MediaToolTest {

    @Test
    fun `default limit is 100`() {
        val check = MediaTool.normalize(MediaTool.MediaQuery())
        assertTrue(check is MediaTool.QueryCheck.Ok)
        assertEquals(100, (check as MediaTool.QueryCheck.Ok).query.limit)
    }

    @Test
    fun `limit above 500 is clamped to 500`() {
        val check = MediaTool.normalize(MediaTool.MediaQuery(limit = 9999))
        assertEquals(500, (check as MediaTool.QueryCheck.Ok).query.limit)
    }

    @Test
    fun `limit below 1 is clamped to 1`() {
        val check = MediaTool.normalize(MediaTool.MediaQuery(limit = 0))
        assertEquals(1, (check as MediaTool.QueryCheck.Ok).query.limit)
    }

    @Test
    fun `start after end is invalid`() {
        val check = MediaTool.normalize(MediaTool.MediaQuery(startMs = 2000L, endMs = 1000L))
        assertTrue(check is MediaTool.QueryCheck.Invalid)
    }

    @Test
    fun `buildSelectionArgs uses placeholders only`() {
        val query = MediaTool.MediaQuery(
            mimeTypes = setOf("image/", "video/"),
            startMs = 1000L,
            endMs = 2000L,
        )
        val (selection, args) = MediaTool.buildSelectionArgs(query)
        assertEquals("mime_type IN (?, ?) AND date_added >= ? AND date_added <= ?", selection)
        assertEquals(listOf("image/", "video/", "1000", "2000"), args.toList())
    }

    @Test
    fun `empty query builds empty selection`() {
        val (selection, args) = MediaTool.buildSelectionArgs(MediaTool.MediaQuery())
        assertEquals("", selection)
        assertEquals(0, args.size)
    }

    @Test
    fun `sortOrder desc by default and carries LIMIT`() {
        assertEquals("date_added DESC LIMIT 100", MediaTool.sortOrder(MediaTool.MediaQuery()))
        assertEquals("date_added ASC LIMIT 100", MediaTool.sortOrder(MediaTool.MediaQuery(sortDesc = false)))
    }

    @Test
    fun `sortOrder LIMIT follows the clamped limit`() {
        assertEquals("date_added DESC LIMIT 500", MediaTool.sortOrder(MediaTool.MediaQuery(limit = 9999)))
        assertEquals("date_added DESC LIMIT 1", MediaTool.sortOrder(MediaTool.MediaQuery(limit = 0)))
        assertEquals("date_added DESC LIMIT 7", MediaTool.sortOrder(MediaTool.MediaQuery(limit = 7)))
    }

    @Test
    fun `sortItems orders newest first by default`() {
        val items = listOf(
            MediaTool.MediaItem("u1", "image/jpeg", "a.jpg", 10L, 100L),
            MediaTool.MediaItem("u2", "image/jpeg", "b.jpg", 10L, 300L),
            MediaTool.MediaItem("u3", "image/jpeg", "c.jpg", 10L, 200L),
        )
        assertEquals(
            listOf("u2", "u3", "u1"),
            MediaTool.sortItems(items).map { it.uri },
        )
    }

    @Test
    fun `takeLimit caps result size`() {
        val items = (1..10).map {
            MediaTool.MediaItem("u$it", "image/jpeg", "$it.jpg", 1L, it.toLong())
        }
        assertEquals(3, MediaTool.takeLimit(items, 3).size)
    }
}
