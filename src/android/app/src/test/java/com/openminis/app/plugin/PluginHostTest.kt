package com.openminis.app.plugin

import com.openminis.app.tools.ToolExecutors005
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 新路注册表测试（纯 JVM，不碰 Android 框架）：
 * 005 的 5 个工具定义能转成 AgentToolDefinition，008 的 tools.json
 * 能解析成 PluginTool，且两者拼进同一条注册表时名字不撞。
 */
class PluginHostTest {

    @Test
    fun `005 definitions produce all five tools`() {
        val defs = ToolExecutors005.definitions()
        assertEquals(
            listOf("app_manager", "read_notifications", "clipboard", "query_media", "system_settings"),
            defs.map { it.name },
        )
    }

    @Test
    fun `005 definitions carry tool_title and confirm for write tools`() {
        val byName = ToolExecutors005.definitions().associateBy { it.name }
        for (def in byName.values) {
            assertTrue("${def.name} 缺 tool_title", "tool_title" in def.parameters)
            assertTrue("${def.name} 没把 tool_title 放进 required", "tool_title" in def.required)
        }
        // 写工具（app_manager / clipboard / system_settings）必须有 confirm 门；
        // 只读工具（read_notifications / query_media）不设此门。
        assertTrue("app_manager 缺 confirm", "confirm" in byName.getValue("app_manager").parameters)
        assertTrue("clipboard 缺 confirm", "confirm" in byName.getValue("clipboard").parameters)
        assertTrue("system_settings 缺 confirm", "confirm" in byName.getValue("system_settings").parameters)
        assertTrue("read_notifications 不应有 confirm", "confirm" !in byName.getValue("read_notifications").parameters)
        assertTrue("query_media 不应有 confirm", "confirm" !in byName.getValue("query_media").parameters)
    }

    @Test
    fun `tools json parses to plugin tools with params`() {
        val tools = PluginHost.parseToolsJson(
            pluginId = "minis.example.file-organizer",
            toolsJson = PluginExamples.fileOrganizer.toolsJson,
            risk = "READ_ONLY",
        )
        assertEquals(listOf("files.scan", "files.suggest_moves"), tools.map { it.toolName })
        assertEquals(
            listOf(
                "minis.example.file-organizer.files.scan",
                "minis.example.file-organizer.files.suggest_moves",
            ),
            tools.map { it.fullName() },
        )
        val scan = tools.first { it.toolName == "files.scan" }
        assertTrue("files.scan 应有 path 参数", scan.params.any { it.name == "path" })
    }

    @Test
    fun `tools json with bad shape returns empty, never throws`() {
        assertTrue(PluginHost.parseToolsJson("x", "not json", "READ_ONLY").isEmpty())
        assertTrue(PluginHost.parseToolsJson("x", """{"tools": "nope"}""", "READ_ONLY").isEmpty())
        assertTrue(PluginHost.parseToolsJson("x", """{"tools": [{"name": ""}]}""", "READ_ONLY").isEmpty())
    }

    @Test
    fun `005 and plugin tool names do not collide`() {
        val deviceNames = ToolExecutors005.definitions().map { it.name }.toSet()
        val pluginNames = PluginExamples.allExamples()
            .flatMap { PluginHost.parseToolsJson(it.manifest.id, it.toolsJson, it.manifest.risk) }
            .map { it.fullName() }
            .toSet()
        assertTrue(deviceNames.intersect(pluginNames).isEmpty())
        // 插件工具名含点（<插件 id>.<工具名>），设备工具名不含点——
        // 分发时就靠这一点区分插件调用与未知工具。
        assertTrue(pluginNames.all { it.contains('.') })
        assertTrue(deviceNames.none { it.contains('.') })
    }
}
