package com.openminis.app.ui.chat

import com.openminis.app.data.CompactionBudget
import com.openminis.app.data.ContextSizeMeter
import com.openminis.app.data.IncrementalCompactionStore
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import kotlinx.coroutines.CancellationException

/**
 * 快压缩编排（001 P0-1 + P0-2 + P0-3）。
 *
 * 新增文件，不改任何已有文件。把三件事按固定顺序做，缺一不可：
 *
 *  1. **先裁剪，不调模型（P0-1）。** 用已有的
 *     [ContextTrimPlanner.plan]（L1 清 reasoning、L2/L3 落盘、
 *     SK 骨架）把出站历史压到 watermark target。达标就直接返回，
 *     全程本地操作，目标 < 5 秒，**一次模型调用都不发**。
 *  2. **只压最旧一段（P0-2）。** 裁剪不够时，用
 *     [IncrementalCompactionStore] 选最旧的、没压过的一段
 *     （默认 25 条消息），只把这一段发给模型做摘要，追加到
 *     滚动摘要，不再重算全量历史。调用方可用 [compact] 的
 *     `segmentRange` 把选择限制在“上一 marker 之后到本次 anchor”
 *     的区间里。
 *  3. **小模型 + 硬超时 + 总预算 + 可取消（P0-3）。**
 *     摘要调用走 [CompactionBudget]：单次 25 秒、整个压缩
 *     最多 1 次调用、总预算 60 秒封顶。超时 / 失败 / 取消都
 *     降级到第 1 步的裁剪版继续，**永不抛异常、永不重试
 *     同一份大请求**（CancellationException 除外，见下）。
 *
 * 关于取消：
 * [compact] 不吞 [CancellationException]——吞掉会破坏协程的
 * 取消约定。正在拼出站请求的调用方应在 `catch (CancellationException)`
 * 里调同步的 [trimOnly]，立刻拿到裁剪版继续，效果一样，
 * 结构才是对的。README 里有这段调用方的示例。
 * 例外：ChatViewModel.compactAll 不拼出站请求（它只写 marker），取消
 * 时没有可接的请求；下次发送前的 replanTrim 会从同一份历史/窗口
 * 重新算出同一份确定性裁剪，所以取消路径不调 [trimOnly]。
 *
 * 关于“调模型”：
 * 本文件不知道怎么调模型（现有的调用点、提示词、模型选择在
 * ChatViewModel.kt 里，那个文件 20,341 行，本次没逐行读）。
 * 调用方把现有的摘要调用包成 `summarizer: suspend (String) -> String?`
 * 传进来：参数是本文件拼好的短提示词，返回值是摘要文本，
 * null / 空白表示失败。**不要在这里再写一个 provider 调用。**
 * 建议调用方传“当前模型的低 thinking”或“小/快模型”，
 * 不要传最强大模型 + 最高 thinking——那是 10 分钟的来源之一。
 */
object FastCompaction {

    enum class Outcome {
        /** 只裁剪就达标，没调模型。80% 的情况应该是这个。 */
        TRIM_ONLY,
        /** 裁剪 + 一段增量摘要。 */
        INCREMENTAL_SUMMARY,
        /** 裁剪够了，但调用方没传 summarizer，所以没摘要。 */
        TRIM_ONLY_NO_SUMMARIZER,
        /** 摘要超时 / 失败 / 空白，已降级到裁剪版。 */
        TRIM_ONLY_SUMMARY_FAILED,
    }

    internal data class Result(
        /** 发给模型的最终历史（已裁剪；摘要本身不在里面，见下）。 */
        val messages: List<LLMMessage>,
        val outcome: Outcome,
        /** 更新后的滚动摘要。调用方用现有的 summaryWrappedText
         * 格式把它作为一条 USER 消息插到 [messages] 前面；
         * 本文件不猜那个包装格式。 */
        val rollingSummary: IncrementalCompactionStore.RollingSummary,
        val compressedSegments: List<IncrementalCompactionStore.Segment>,
        val tokensBefore: Int,
        val tokensAfter: Int,
        val elapsedMs: Long,
        val segmentId: String?,
        /** 本次裁剪计划的冻结状态：调用方把它存下来，下次发送直接复用，
         * 不用重新规划；trim-only 回落时同样有效（null = 没算出水位线）。 */
        val trimState: ContextTrimPlanner.State?,
        /** 已摘要段在 messages 里的全局下标（没摘要时 -1）。 */
        val segmentStartIndex: Int = -1,
        val segmentEndIndexExclusive: Int = -1,
        /** 给日志 / UI 看的一行说明（压了多少、为什么没摘要等）。 */
        val note: String,
    )

    /**
     * 同步裁剪，不调模型，不抛异常（除非调用方自己的 offloader 抛）。
     * 供正常路径的第 1 步和取消后的降级路径共用。
     */
    internal fun trimOnly(
        messages: List<LLMMessage>,
        window: Int,
        fixedTokens: Int,
        maxOutputTokens: Int,
        policyCompactLine: Int?,
        offloader: ContextTrimPlanner.Offloader,
    ): ContextTrimPlanner.Result? {
        val watermarks = ContextTrimPlanner.watermarks(window, fixedTokens, maxOutputTokens)
            ?: return null
        val target = ContextTrimPlanner.trigger(policyCompactLine, watermarks)
            .coerceAtMost(watermarks.target)
        // L4 折叠（collapse）不要在这里开：它把整段折成索引行，
        // 只有“摘要已经试过”之后才该用（ContextTrimPlanner 注释原话）。
        val options = ContextTrimPlanner.Options(
            stripReasoning = true,
            reasoningFloor = 1,
            keepRecentIterations = 3,
            allowCollapse = false,
        )
        return ContextTrimPlanner.plan(
            messages = messages,
            target = target,
            options = options,
            measure = { ContextSizeMeter.estimateTokens(it, includeReasoning = true) },
            offloader = offloader,
        )
    }

    internal suspend fun compact(
        messages: List<LLMMessage>,
        window: Int,
        fixedTokens: Int,
        maxOutputTokens: Int,
        policyCompactLine: Int?,
        rollingSummary: IncrementalCompactionStore.RollingSummary,
        compressedSegments: List<IncrementalCompactionStore.Segment>,
        offloader: ContextTrimPlanner.Offloader,
        summarizer: (suspend (String) -> String?)? = null,
        budget: CompactionBudget.Budget = CompactionBudget.start(),
        /**
         * 只从这个区间里选摘要段（下标相对 [messages]，含两端；
         * 典型值是“上一 marker 之后到本次 anchor”）。null = 整份历史。
         * 裁剪始终看整份 [messages]，不受它影响。
         */
        segmentRange: IntRange? = null,
    ): Result {
        val startedAtMs = System.currentTimeMillis()
        val before = ContextSizeMeter.estimateTokens(messages, includeReasoning = true)
        var resolvedTrimState: ContextTrimPlanner.State? = null
        var resolvedSegment: IncrementalCompactionStore.Segment? = null

        fun finish(
            outcome: Outcome,
            msgs: List<LLMMessage>,
            rolling: IncrementalCompactionStore.RollingSummary,
            segments: List<IncrementalCompactionStore.Segment>,
            segmentId: String?,
            note: String,
        ): Result {
            val after = ContextSizeMeter.estimateTokens(msgs, includeReasoning = true)
            return Result(
                messages = msgs,
                outcome = outcome,
                rollingSummary = rolling,
                compressedSegments = segments,
                tokensBefore = before,
                tokensAfter = after,
                elapsedMs = System.currentTimeMillis() - startedAtMs,
                segmentId = segmentId,
                trimState = resolvedTrimState,
                segmentStartIndex = resolvedSegment?.startIndex ?: -1,
                segmentEndIndexExclusive = resolvedSegment?.endIndexExclusive ?: -1,
                note = note,
            )
        }

        // ── 第 1 步：先裁剪 ──
        val trim = trimOnly(messages, window, fixedTokens, maxOutputTokens, policyCompactLine, offloader)
            ?: return finish(
                Outcome.TRIM_ONLY_SUMMARY_FAILED, messages, rollingSummary, compressedSegments,
                null, "no watermarks (window<=0), nothing trimmed",
            )
        resolvedTrimState = trim.state
        if (trim.reachedTarget) {
            return finish(
                Outcome.TRIM_ONLY, trim.messages, rollingSummary, compressedSegments,
                null, "trim-only reached target: ${trim.before} -> ${trim.after} tokens, steps=${trim.steps}",
            )
        }
        if (summarizer == null) {
            return finish(
                Outcome.TRIM_ONLY_NO_SUMMARIZER, trim.messages, rollingSummary, compressedSegments,
                null, "trim-only: ${trim.before} -> ${trim.after} tokens, no summarizer wired",
            )
        }
        if (budget.isExpired(System.currentTimeMillis())) {
            return finish(
                Outcome.TRIM_ONLY_SUMMARY_FAILED, trim.messages, rollingSummary, compressedSegments,
                null, "total budget expired before summary, trim-only kept",
            )
        }

        // ── 第 2 步：只选最旧一段 ──
        // 段只从 segmentRange 里选（默认整份历史）；下标换算成相对
        // messages 的全局下标。段 id 仍是相对下标 + 内容 hash：它只做
        // “这段压过没有”的去重键，内容相同即视为同一段，与全局下标
        // 是否对得上无关（见文件头注释）。
        val segStart = (segmentRange?.first ?: 0).coerceIn(0, messages.size)
        val segEnd = (segmentRange?.let { it.last + 1 } ?: messages.size).coerceIn(segStart, messages.size)
        val segment = IncrementalCompactionStore.selectNextSegment(
            totalMessages = segEnd - segStart,
            keepRecentMessages = 12,
            alreadyCompressed = compressedSegments,
            hashForRange = { s, e ->
                IncrementalCompactionStore.contentHash(segmentText(messages.subList(segStart + s, segStart + e)))
            },
        )?.let { it.copy(startIndex = it.startIndex + segStart, endIndexExclusive = it.endIndexExclusive + segStart) }
            ?: return finish(
                Outcome.TRIM_ONLY, trim.messages, rollingSummary, compressedSegments,
                null, "trim-only: ${trim.before} -> ${trim.after} tokens, no uncompressed segment left",
            )
        resolvedSegment = segment
        if (!budget.canAttemptLlm(System.currentTimeMillis())) {
            return finish(
                Outcome.TRIM_ONLY_SUMMARY_FAILED, trim.messages, rollingSummary, compressedSegments,
                segment.id, "total budget / attempts exhausted before summary, trim-only kept",
            )
        }

        // ── 第 3 步：一次摘要调用，单次超时，总预算封顶 ──
        val prompt = buildSummaryPrompt(
            segmentText = segmentText(messages.subList(segment.startIndex, segment.endIndexExclusive)),
            rollingSummary = rollingSummary,
        )
        val attemptBudget = CompactionBudget.markAttempt(budget)
        // 摘要器抛异常（非取消）也算失败：回落 trimOnly，不把异常抛给调用方。
        // CancellationException 照常抛出——取消约定不能吞。
        val summary = try {
            CompactionBudget.withSingleCallTimeout(attemptBudget) { summarizer(prompt) }
                ?.trim()
                .orEmpty()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            ""
        }
        if (summary.isBlank()) {
            return finish(
                Outcome.TRIM_ONLY_SUMMARY_FAILED, trim.messages, rollingSummary, compressedSegments,
                segment.id, "summary call timed out / failed / empty after ${attemptBudget.singleCallTimeoutMs}ms, trim-only kept",
            )
        }

        // ── 回写：只追加这一段，滚动摘要封顶 ──
        val (facts, text) = splitFacts(summary)
        val newRolling = IncrementalCompactionStore.appendSummary(
            rolling = rollingSummary,
            segment = segment,
            summaryText = text,
            facts = facts,
            estimateTokens = { ContextSizeMeter.estimateTokens(it) },
        )
        val doneSegment = segment.copy(
            summary = text,
            facts = facts,
            compressedAtMs = System.currentTimeMillis(),
        )
        return finish(
            Outcome.INCREMENTAL_SUMMARY, trim.messages, newRolling,
            compressedSegments + doneSegment, segment.id,
            "incremental summary: segment ${segment.id}, trim ${trim.before} -> ${trim.after} tokens",
        )
    }

    /**
     * 一段消息拼成给摘要模型看的文本：每条只留首行 / 工具名 /
     * 工具结果前 200 字。不要把全量工具输出再发一次——
     * 那正是裁剪要去掉的东西。
     */
    fun segmentText(messages: List<LLMMessage>): String {
        val sb = StringBuilder()
        for (m in messages) {
            val parts = m.contentParts
            if (parts.isNotEmpty()) {
                for (p in parts) {
                    when (p) {
                        is AgentContentPart.Text -> sb.append(p.text.lineSequence().firstOrNull().orEmpty().take(200)).append('\n')
                        is AgentContentPart.ToolUse -> sb.append("[tool ${p.name}]\n")
                        is AgentContentPart.ToolResult -> sb.append("[result ${p.name}: ${p.content.lineSequence().firstOrNull().orEmpty().take(200)}]\n")
                        is AgentContentPart.ImageData -> sb.append("[image]\n")
                    }
                }
            } else {
                sb.append(m.content.lineSequence().firstOrNull().orEmpty().take(200)).append('\n')
            }
        }
        return sb.toString()
    }

    /**
     * 短提示词：只要结构化摘要，不要自由发挥。输出限长写在
     * 提示词里（约 800 tokens），调用方传小模型时也够用。
     */
    fun buildSummaryPrompt(segmentText: String, rollingSummary: IncrementalCompactionStore.RollingSummary): String {
        return buildString {
            append("Summarize the following older chat segment in at most ~800 tokens. ")
            append("Keep only: decisions made, files created/edited (with paths), ")
            append("pending TODOs, and open questions. Drop tool output details, ")
            append("reasoning, and repeated text. ")
            append("Put key facts as lines starting with \"- \".\n\n")
            if (rollingSummary.text.isNotBlank()) {
                append("Previous rolling summary:\n")
                append(rollingSummary.text.take(2_000)).append("\n\n")
            }
            append("Segment to summarize:\n")
            append(segmentText.take(12_000))
        }
    }

    /** 把摘要拆成 facts（以 "- " 开头的行）+ 自由文本。 */
    fun splitFacts(summary: String): Pair<List<String>, String> {
        val facts = mutableListOf<String>()
        val textLines = mutableListOf<String>()
        for (line in summary.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("- ") && t.length > 2) facts += t.substring(2).trim() else textLines += line
        }
        return facts.take(10) to textLines.joinToString("\n").trim()
    }
}
