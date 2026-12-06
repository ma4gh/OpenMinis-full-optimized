package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
* SystemPromptLayers 的 JVM 单元测试。纯逻辑，无 Android 框架。
*/
class SystemPromptLayersTest {

@Test
fun `hard rules come first`() {
val prompt = SystemPromptLayers.buildSystemPrompt(
hardRules = listOf("未经用户确认不删除文件", "不编造不存在的引用"),
soul = "你是一个简洁的助手",
memoryItems = listOf("用户喜欢用中文"),
taskInstruction = "把这段话翻译成英文",
)
val rulesPos = prompt.indexOf("")
val taskPos = prompt.indexOf("")
val soulPos = prompt.indexOf("")
val memoryPos = prompt.indexOf("")
assertTrue(rulesPos >= 0)
assertTrue(rulesPos < taskPos)
assertTrue(taskPos < soulPos)
assertTrue(soulPos < memoryPos)
assertTrue(prompt.contains("1. 未经用户确认不删除文件"))
assertTrue(prompt.contains("2. 不编造不存在的引用"))
}

@Test
fun `key instruction is anchored at head and tail`() {
val prompt = SystemPromptLayers.buildSystemPrompt(
hardRules = listOf("不删除文件"),
soul = null,
memoryItems = emptyList(),
taskInstruction = "把这段话翻译成英文",
)
assertTrue(prompt.contains("把这段话翻译成英文"))
assertTrue(prompt.contains("不删除文件"))
// 首尾各一次：任务指令在前，硬规则第 1 条在尾部锚定。
assertEquals(1, prompt.split("把这段话翻译成英文").size - 1)
assertEquals(2, prompt.split("不删除文件").size - 1)
}

@Test
fun `empty hard rules leave no empty section`() {
val prompt = SystemPromptLayers.buildSystemPrompt(
hardRules = emptyList(),
soul = "简洁助手",
memoryItems = emptyList(),
taskInstruction = "总结一下",
)
assertFalse(prompt.contains(""))
assertTrue(prompt.contains("总结一下"))
assertTrue(prompt.contains("总结一下"))
}

@Test
fun `memory respects budget and drops whole items`() {
val selected = SystemPromptLayers.selectMemory(
memoryItems = listOf("短记忆一", "很长很长的记忆二很长很长的记忆二", "短记忆三"),
memoryBudgetChars = 10,
)
// “短记忆一”(4 字) 收纳后剩 6 字，第二条太长整条丢弃，第三条收纳。
assertEquals(listOf("短记忆一", "短记忆三"), selected)
}

@Test
fun `memory over budget leaves no memory section`() {
val prompt = SystemPromptLayers.buildSystemPrompt(
hardRules = listOf("不删除文件"),
soul = null,
memoryItems = listOf("这条记忆太长太长太长太长"),
taskInstruction = "总结一下",
memoryBudgetChars = 5,
)
assertFalse(prompt.contains(""))
}
}
