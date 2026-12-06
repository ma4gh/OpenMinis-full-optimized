package com.openminis.app.data

/**
* 系统提示词分层组装：硬规则置顶、关键指令首尾锚定、记忆放最后且受预算（006，智能度第 7 项）。
*
* 背景（未核实 1.15 源码细节，来自 001 审计的推断）：
* 系统提示词现在大概率是一大段平铺文本：硬规则（比如
* “不许删用户文件”）埋在中间，长对话里模型容易“忘”；
* 记忆全塞也没有预算。分层组装解决两个问题：重要的放
* 在模型最不容易忽略的位置，记忆按预算截断。
*
* 规则（写死在 buildSystemPrompt() 里）：
* 1. 硬规则放最前，单独一段，加标题，逐条编号。
* 2. 关键指令在首尾各锚定一次：任务指令（taskInstruction）
* 出现在硬规则之后的第一段，并在全文末尾再出现一次
* （段）。模型对首尾最敏感，中间最容易丢。
* 3. soul（人设 / 语气）其次，单独一段。
* 4. 记忆最后，单独一段，受 memoryBudgetChars 预算：
* 按传入顺序（调用方已按 003 LayeredMemory 的思路排好
* 优先级）依次收纳，超预算的条目整条丢弃，不截半条。
* 5. 任何一段为空就不留空段、不留空标题：硬规则为空时
* 没有段；soul 为空时没有人设段；记忆为空
* 或全被预算拦下时没有记忆段。
*
* 风险：
* - 首尾锚定是“提醒”，不是“保证”：模型仍可能违反指令，
* 关键约束（删文件、联网、付费）必须在工具层再拦一次，
* 不能只靠提示词。
* - memoryBudgetChars 是字符预算，不是 token 预算；调用方
* 传入前可按约 1 token ≈ 2 个汉字换算，见 006 README。
*
* 未核实点：
* - 1.15 系统提示词的实际组装位置、是否已有 soul / 记忆
* 注入点均未核实。本文件只做纯字符串组装，不依赖
* 003 的 LayeredMemory（避免 API 未核实就耦合），调用
* 方把选好的记忆文本以 List<String> 传进来即可。
*/
object SystemPromptLayers {

/** 记忆段的默认字符预算：约 1000 token（按 1 token ≈ 2 汉字估算）。 */
const val DEFAULT_MEMORY_BUDGET_CHARS = 2000

/**
* @param hardRules 硬规则，每条一句话，如“未经用户确认不删除文件”。
* 为空时不留段。
* @param soul 人设 / 语气，可空。
* @param memoryItems 调用方已选好、按优先级排好的记忆文本（每条一段）。
* @param taskInstruction 本次任务的关键指令，首尾各出现一次。
* @param memoryBudgetChars 记忆段总字符预算，默认 2000。
*/
fun buildSystemPrompt(
hardRules: List<String>,
soul: String?,
memoryItems: List<String>,
taskInstruction: String,
memoryBudgetChars: Int = DEFAULT_MEMORY_BUDGET_CHARS,
): String {
val sections = ArrayList<String>()

val rules = hardRules.filter { it.isNotBlank()}
if (rules.isNotEmpty()) {
val numbered = rules.mapIndexed { index, rule -> "${index + 1}. ${rule.trim()}"}
sections.add("以下规则优先级最高，任何情况下不得违反：\n" + numbered.joinToString("\n"))
}

val instruction = taskInstruction.trim()
if (instruction.isNotEmpty()) {
sections.add("$instruction")
}

val soulText = soul?.trim().orEmpty()
if (soulText.isNotEmpty()) {
sections.add("$soulText")
}

val memory = selectMemory(memoryItems, memoryBudgetChars)
if (memory.isNotEmpty()) {
sections.add("以下是与用户相关的背景信息，仅作参考：\n" + memory.joinToString("\n"))
}

// 尾部锚定：关键指令再出现一次。锚定对象与首部一致：
// 有硬规则时锚定第 1 条硬规则，否则锚定任务指令。
val anchor = when {
rules.isNotEmpty() -> rules.first().trim()
instruction.isNotEmpty() -> instruction
else -> ""
}
if (anchor.isNotEmpty()) {
sections.add("$anchor")
}

return sections.joinToString("\n\n")
}

/**
* 按预算选记忆：按传入顺序依次收纳，超预算的整条丢弃
* （不截半条，半条记忆比没有更误导）。返回被收纳的条目。
*/
fun selectMemory(memoryItems: List<String>, memoryBudgetChars: Int): List<String> {
val selected = ArrayList<String>()
var used = 0
for (item in memoryItems) {
val text = item.trim()
if (text.isEmpty()) continue
if (used + text.length > memoryBudgetChars) continue // 整条丢弃，不截半条。
selected.add(text)
used += text.length
}
return selected
}
}
