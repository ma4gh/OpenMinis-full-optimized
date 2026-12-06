package com.openminis.app.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AppManagerTool 的 JVM 单元测试。
 * 纯逻辑，无 Android 框架。跑法见 005 README：
 * `./gradlew :app:testGithubDebugUnitTest --tests 'com.openminis.app.tools.*'`
 */
class AppManagerToolTest {

    private val apps = listOf(
        AppManagerTool.InstalledApp("com.example.zebra", "Zebra", "1.0", isSystem = false),
        AppManagerTool.InstalledApp("com.android.settings", "设置", "2.0", isSystem = true),
        AppManagerTool.InstalledApp("com.example.mail", "Mail", "3.0", isSystem = false),
        AppManagerTool.InstalledApp("com.example.maps", "Maps", "1.2", isSystem = false),
    )

    @Test
    fun `empty query returns all sorted user apps first then system`() {
        val out = AppManagerTool.filterApps(apps, "")
        assertEquals(
            listOf("Mail", "Maps", "Zebra", "设置"),
            out.map { it.label },
        )
    }

    @Test
    fun `query matches label case-insensitively`() {
        val out = AppManagerTool.filterApps(apps, "mail")
        assertEquals(listOf("com.example.mail"), out.map { it.packageName })
    }

    @Test
    fun `query matches package name`() {
        val out = AppManagerTool.filterApps(apps, "com.android")
        assertEquals(listOf("com.android.settings"), out.map { it.packageName })
    }

    @Test
    fun `query with no match returns empty`() {
        assertTrue(AppManagerTool.filterApps(apps, "不存在").isEmpty())
    }

    @Test
    fun `blank query is treated as empty`() {
        assertEquals(4, AppManagerTool.filterApps(apps, "   ").size)
    }

    @Test
    fun `findByPackage returns exact match or null`() {
        assertEquals("Mail", AppManagerTool.findByPackage(apps, "com.example.mail")?.label)
        assertNull(AppManagerTool.findByPackage(apps, "com.example.nope"))
    }
}
