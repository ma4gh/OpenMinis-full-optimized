package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [RoomPaging] 的纯逻辑测试。
 * 只测页大小收敛、offset 计算、游标和索引 DDL 生成，
 * 不连真实数据库，不猜 Room 实体表名。
 */
class RoomPagingTest {

    @Test
    fun `default page size is 50 and clamps to 200`() {
        assertEquals(50, RoomPaging.DEFAULT_PAGE_SIZE)
        assertEquals(50, RoomPaging.normalizePageSize(0))
        assertEquals(50, RoomPaging.normalizePageSize(-5))
        assertEquals(50, RoomPaging.normalizePageSize(50))
        assertEquals(200, RoomPaging.normalizePageSize(201))
        assertEquals(200, RoomPaging.normalizePageSize(10_000))
    }

    @Test
    fun `offset is page times page size`() {
        assertEquals(0L, RoomPaging.offset(0, 50))
        assertEquals(50L, RoomPaging.offset(1, 50))
        assertEquals(100L, RoomPaging.offset(2, 50))
        assertEquals(0L, RoomPaging.offset(-1, 50))
    }

    @Test
    fun `hasMore only when a full page was loaded`() {
        assertTrue(RoomPaging.hasMore(50, 50))
        assertFalse(RoomPaging.hasMore(49, 50))
        assertFalse(RoomPaging.hasMore(0, 50))
    }

    @Test
    fun `next cursor is null when the previous page was empty`() {
        assertNull(RoomPaging.nextCursor(null))
        val cursor = RoomPaging.nextCursor(1_700_000_000_000L, "msg-1")
        assertEquals(1_700_000_000_000L, cursor?.lastSeenTimestampMs)
        assertEquals("msg-1", cursor?.lastSeenId)
    }

    @Test
    fun `createIndexSql builds a plain create index statement`() {
        val sql = RoomPaging.createIndexSql("messages", listOf("created_at"))
        assertEquals(
            "CREATE INDEX IF NOT EXISTS idx_messages_created_at ON messages (created_at);",
            sql,
        )
    }

    @Test
    fun `timestamp desc index includes the id tiebreaker column`() {
        val sql = RoomPaging.timestampDescIndexSql("messages", "created_at", "id")
        assertEquals(
            "CREATE INDEX IF NOT EXISTS idx_messages_created_at_id ON messages (created_at, id);",
            sql,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid table name is rejected instead of being spliced into SQL`() {
        RoomPaging.createIndexSql("messages; DROP TABLE messages;--", listOf("created_at"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty column list is rejected`() {
        RoomPaging.createIndexSql("messages", emptyList())
    }

    @Test
    fun `dropIndexSql builds a drop statement`() {
        assertEquals(
            "DROP INDEX IF EXISTS idx_messages_created_at;",
            RoomPaging.dropIndexSql("idx_messages_created_at"),
        )
    }
}
