package com.openminis.app.plugin

/**
 * 008 脚本执行层：统一的 ScriptRunner——插件的脚本只在
 * OpenMinis 已有的 Linux 沙箱里跑。
 *
 * 背景：Minis 的插件可以带 Python、JS/TS、Shell、Go、Rust
 * 等各种语言的脚本和程序（见 PluginPackage）。宿主不能把
 * 这些脚本直接放进 Android 进程里跑，也不能让每种语言
 * 各写一套超时、截断、错误处理。本文件只定义“怎么跑”的
 * 纯逻辑契约，真正的进程派生由宿主的沙箱层做（1.15 已有
 * 的 proot 沙箱 + shell 执行，见审计报告）。
 *
 * 分发规则（写死在 buildCommand 里）：
 * - python3：`python3 <入口> <参数…>`；入口必须是 `.py`
 * - node：`node <入口> <参数…>`；入口是 `.js` / `.mjs`；
 *   `.ts` 不直接跑：宿主先在沙箱内转译（例如 tsc / tsx），
 *   转译失败就报 TRANSPILE_FAILED，不静默改跑别的。
 * - bash：`bash <入口> <参数…>`；入口是 `.sh`
 * - go：宿主先在沙箱内 `go build -o bin/<id> <入口>`，
 *   再跑编译产物；编译失败报 BUILD_FAILED。
 * - rust：同理，`cargo build --release` 或 `rustc`，失败报 BUILD_FAILED。
 * - sandbox：入口本身就是一条沙箱内命令（例如 `ls -la`），
 *   直接按命令分词跑，不加任何运行时前缀。
 * - none：没有脚本入口，调 buildCommand 返回 null（调用方走声明式工具）。
 *
 * 输出处理（和 001 的裁剪思路一致）：
 * - stdout / stderr 各自先截断：默认只留前 8,192 字符进
 *   模型上下文，超出的部分写进沙箱内的 offload 文件，
 *   只留 `[已存盘：路径]` 标记（见 ScriptResult.offloaded）。
 * - 超时：超时值来自 manifest 的 timeoutMs（默认 30 秒，
 *   上限 300 秒）；宿主用协程 withTimeout 执行，超时后
 *   杀掉沙箱进程，返回 timedOut=true，不等它跑完。
 * - 错误码：exitCode 非 0 就是失败，错误信息取 stderr
 *   的截断版；exitCode 124 / -1 保留给“被宿主超时杀掉”
 *   的情况，调用方不要把它当成脚本自己的退出码。
 *
 * 运行时校验（安装时用）：
 * - checkRuntime：拿沙箱里 `which <运行时>` 的结果
 *   （调用方传入 availableRuntimes：运行时名 → 版本字符串，
 *   找不到就是没装），清单声明的运行时不在表里就返回
 *   明确的错误（“沙箱里没有 python3，请先装 python3”），
 *   不静默失败、不改跑别的运行时。
 * - `.ts` 还要校验转译器在不在（`tsx` 或 `tsc`），
 *   没有就报“沙箱里没有 TypeScript 转译器”。
 *
 * 安全：
 * - 脚本只在沙箱里跑，不能直接碰宿主 Android 系统 API。
 *   要调手机能力（通知、剪贴板、文件、设置）必须走 005
 *   那套已授权的工具桥接：脚本把“想调什么”以 JSON 写到
 *   stdout，宿主解析后按工具的权限门与用户确认再执行，
 *   脚本自己调不到 Android API。
 * - 脚本可访问的文件只限 manifest 的 fileAccess（沙箱内
 *   相对路径）；needsNetwork=false 时沙箱网络策略要断网，
 *   由宿主在派生时做，本文件只做声明检查。
 * - 敏感操作（删文件、发短信等）仍要用户逐次确认
 *   （见 PluginIsolation.ConsentToken），脚本里写了也白写。
 *
 * 未核实点：
 * - 沙箱内各运行时是否已装、版本多少、转译器在不在，
 *   都以宿主在安装时实测 `which` 的结果为准，本文件不猜。
 * - 沙箱派生、超时杀进程、offload 落盘都在宿主层做，
 *   本文件只给“算什么命令、截多少、怎么判失败”的纯逻辑。
 */
object ScriptRunner {

    /** 单条输出的截断上限（字符数），和 001 的裁剪思路一致。 */
    const val MAX_OUTPUT_CHARS: Int = 8_192

    /** 运行时名 → 校验用的命令名（沙箱里 `which` 它）。 */
    val RUNTIME_COMMAND: Map<String, String> = mapOf(
        "python3" to "python3",
        "node" to "node",
        "bash" to "bash",
        "sandbox" to "sh",
        "go" to "go",
        "rust" to "cargo",
    )

    /** 脚本执行结果（宿主按这个结构回填，纯逻辑层只做判定）。 */
    data class ScriptResult(
        /** 进程退出码；0 为成功。超时被杀时宿主填 124。 */
        val exitCode: Int,
        /** stdout 截断后的文本（≤ MAX_OUTPUT_CHARS）。 */
        val stdout: String,
        /** stderr 截断后的文本。 */
        val stderr: String,
        /** 是否超时被杀。 */
        val timedOut: Boolean,
        /** 超出的输出是否已落盘（落盘路径由宿主填进 offloadPath）。 */
        val offloaded: Boolean,
        /** 落盘路径（offloaded=true 时有值，形如 `offloads/<id>/stdout.txt`）。 */
        val offloadPath: String?,
        /** 实测耗时（毫秒，由宿主填）。 */
        val durationMs: Long,
    ) {
        /** 成功 = 没超时且退出码为 0。 */
        fun isSuccess(): Boolean = !timedOut && exitCode == 0

        /** 给模型的摘要：成功取 stdout，失败取 stderr，超了就标明已落盘。 */
        fun summaryForModel(): String {
            val body = if (isSuccess()) stdout else stderr.ifBlank { "脚本执行失败，退出码 $exitCode" }
            val note = if (offloaded) "\n[输出已存盘：$offloadPath]" else ""
            val timeoutNote = if (timedOut) "\n[执行超时，已终止]" else ""
            return body + note + timeoutNote
        }
    }

    /** 构建沙箱内要跑的命令（argv 列表）。runtime 为 none 返回 null；.ts 返回 null（需先转译）。 */
    fun buildCommand(runtime: String, entryFile: String, args: List<String> = emptyList()): List<String>? {
        if (entryFile.isBlank()) return null
        return when (runtime) {
            "python3" -> if (entryFile.endsWith(".py")) listOf("python3", entryFile) + args else null
            "node" -> if (entryFile.endsWith(".js") || entryFile.endsWith(".mjs")) {
                listOf("node", entryFile) + args
            } else {
                null // .ts 不直接跑，见 transpileCommand
            }
            "bash" -> if (entryFile.endsWith(".sh")) listOf("bash", entryFile) + args else null
            "go" -> if (entryFile.endsWith(".go")) listOf("go", "run", entryFile) + args else null
            "rust" -> if (entryFile.endsWith(".rs")) listOf("rustc", entryFile, "-o", "bin/${entryFile.substringAfterLast("/").removeSuffix(".rs")}") + args else null
            "sandbox" -> entryFile.split(" ").filter { it.isNotBlank() } + args
            else -> null
        }
    }

    /** `.ts` 入口的转译命令（宿主在沙箱内先跑它，转译失败不继续）。 */
    fun transpileCommand(entryFile: String): List<String>? =
        if (entryFile.endsWith(".ts")) listOf("npx", "tsx", entryFile) else null

    /** 截断输出：超长时只留前 MAX_OUTPUT_CHARS 字符，并标明已截断（落盘由宿主做）。 */
    fun truncateOutput(text: String): Pair<String, Boolean> {
        if (text.length <= MAX_OUTPUT_CHARS) return text to false
        return text.take(MAX_OUTPUT_CHARS) to true
    }

    /**
     * 校验运行时在沙箱里是否可用。
     * @param availableRuntimes 沙箱里实测的运行时表：运行时名 → 版本字符串（找不到就不在表里）。
     * @return 空表示可用；非空是给用户的明确提示（不要静默失败）。
     */
    fun checkRuntime(runtime: String, entryFile: String?, availableRuntimes: Map<String, String>): List<String> {
        if (runtime == "none") return emptyList()
        val errors = mutableListOf<String>()
        val command = RUNTIME_COMMAND[runtime]
            ?: return listOf("不支持的运行时：$runtime")
        if (command !in availableRuntimes) {
            errors += "沙箱里没有 $runtime（缺命令 $command），请先在沙箱里装好再安装该插件"
        }
        if (runtime == "node" && entryFile?.endsWith(".ts") == true) {
            if ("tsx" !in availableRuntimes && "tsc" !in availableRuntimes) {
                errors += "沙箱里没有 TypeScript 转译器（tsx 或 tsc），.ts 入口无法运行"
            }
        }
        if (runtime == "go" && entryFile?.endsWith(".go") == true && "go" !in availableRuntimes) {
            errors += "沙箱里没有 Go 工具链，.go 入口无法编译运行"
        }
        return errors
    }

    /** 校验入口文件与运行时的匹配：后缀与运行时对不上直接拒绝（不改跑别的运行时）。 */
    fun checkEntryMatchesRuntime(runtime: String, entryFile: String?): String? {
        if (runtime == "none") return null
        if (entryFile.isNullOrBlank()) return "声明了运行时 $runtime，但没有入口文件"
        val expected = PluginPackage.inferRuntime(entryFile)
        if (expected == null) return "入口文件后缀无法推断运行时：$entryFile"
        // sandbox 入口是命令，不校验后缀；go/rust 源码与编译产物都接受。
        if (runtime == "sandbox") return null
        if (runtime == "node" && expected == "node") return null
        if (expected != runtime) return "入口文件 $entryFile 应由 $expected 运行，但清单声明的是 $runtime"
        return null
    }
}
