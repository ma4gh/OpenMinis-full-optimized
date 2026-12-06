package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginKind
import com.openminis.app.plugin.PluginDefinition.PluginSource
import com.openminis.app.plugin.PluginDefinition.SemVer
import com.openminis.app.plugin.PluginPackage.InstallManifest

/**
 * 008 示例插件：三个插件，覆盖三种语言，证明同一套
 * 插件格式能跑所有语言。
 *
 * 每个示例都是一套完整插件包的内容（不是空壳）：
 * manifest（InstallManifest）+ manifest.json 文本 +
 * SKILL.md 文本 + tools.json 文本 + 入口脚本源码。
 * 包内文件清单见各自的 `entryNames`。
 *
 * 三个示例的语言分配（按任务要求，至少一个 Python、
 * 一个 JS、一个 Shell）：
 * - 文件整理（Python）：`scripts/organize.py`，python3
 * - 网页摘要（JavaScript）：`scripts/summarize.js`，node
 * - 定时提醒增强（Shell）：`scripts/remind.sh`，bash
 *
 * 执行说明（都只在沙箱里跑，见 ScriptRunner）：
 * - Python 示例只读沙箱内的目录列表，不碰宿主文件；
 *   “移动文件”是敏感操作，脚本只输出建议清单，真正
 *   移动由宿主按 005 的工具桥接、经用户逐次确认后做。
 * - JS 示例不联网：宿主先把网页正文取回来当参数传给
 *   脚本，脚本只做文本摘要；网络权限 needsNetwork=false。
 * - Shell 示例只输出一条提醒的 JSON，不直接写闹钟/
 *   日历；真正创建提醒由宿主按 005 的提醒工具做。
 * 这样三个示例都不需要宿主给它们开任何 Android 权限，
 *   证明“脚本在沙箱里跑、手机能力走已授权桥接”的模型。
 *
 * 未核实点：示例脚本没有在沙箱里真跑过（本机无沙箱），
 * 它们是“格式能跑通”的证明，不是“已在真机验证”的功能；
 * 接入后按 008 README 的验证方法在沙箱里逐个跑。
 */
object PluginExamples {

    /** 一个示例插件的全部内容。 */
    data class ExamplePlugin(
        val manifest: InstallManifest,
        /** 入口脚本源码（entryFile 对应的文件内容）。 */
        val entrySource: String,
        /** SKILL.md 的内容。 */
        val skillMarkdown: String,
        /** tools.json 的内容。 */
        val toolsJson: String,
    ) {
        /** 包内文件清单。 */
        val entryNames: List<String>
            get() = listOf("manifest.json", "SKILL.md", "tools.json", manifest.entryFile ?: "")
                .filter { it.isNotBlank() }

        fun manifestJson(): String = PluginPackage.toManifestJson(manifest)

        /** 校验：包结构 + 清单 + 入口与运行时匹配，三项都过才算合格。 */
        fun validate(availableRuntimes: Map<String, String> = mapOf("python3" to "3.12", "node" to "22", "bash" to "5.2")): List<String> {
            val errors = mutableListOf<String>()
            errors += PluginPackage.validatePackageEntries(entryNames)
            if (!manifest.isWellFormed()) errors += "清单不合法：${manifest.id}"
            errors += ScriptRunner.checkRuntime(manifest.runtime, manifest.entryFile, availableRuntimes)
            ScriptRunner.checkEntryMatchesRuntime(manifest.runtime, manifest.entryFile)?.let { errors += it }
            return errors
        }
    }

    /** 1. 文件整理（Python）：扫沙箱内一个目录，按扩展名分组并输出整理建议（只建议，不直接移动）。 */
    val fileOrganizer: ExamplePlugin = run {
        val manifest = InstallManifest(
            id = "minis.example.file-organizer",
            name = "文件整理（示例）",
            version = SemVer(1, 0, 0),
            author = "Minis 示例",
            description = "扫描沙箱内一个目录，按扩展名分组，输出整理建议清单；移动文件需用户逐次确认。",
            entry = "script",
            tools = listOf("files.scan", "files.suggest_moves"),
            provides = listOf("tools.files.scan"),
            permissions = emptyList(),
            risk = "READ_ONLY",
            kind = PluginKind.TOOL,
            source = PluginSource.USER,
            runtime = "python3",
            entryFile = "scripts/organize.py",
            timeoutMs = 30_000,
            needsNetwork = false,
            fileAccess = listOf("workspace/inbox"),
        )
        val script = """
            #!/usr/bin/env python3
            """ + "\"\"\"文件整理示例：只读目录列表，按扩展名分组输出 JSON 建议。\n" +
            "            不移动任何文件；移动由宿主按用户确认后执行。\n" +
            "            用法：python3 organize.py <目录>，目录缺省为 workspace/inbox。\n" +
            "            \"\"\"\n" +
            "            import json\n" +
            "            import os\n" +
            "            import sys\n" +
            "            from collections import defaultdict\n" +
            "            \n" +
            "            def main():\n" +
            "                root = sys.argv[1] if len(sys.argv) > 1 else \"workspace/inbox\"\n" +
            "                groups = defaultdict(list)\n" +
            "                try:\n" +
            "                    names = sorted(os.listdir(root))\n" +
            "                except FileNotFoundError:\n" +
            "                    print(json.dumps({\"status\": \"error\", \"reason\": \"目录不存在：\" + root}))\n" +
            "                    return 1\n" +
            "                for name in names:\n" +
            "                    ext = os.path.splitext(name)[1].lower() or \"no-ext\"\n" +
            "                    groups[ext].append(name)\n" +
            "                suggestions = [\n" +
            "                    {\"group\": ext, \"target\": \"workspace/organized/\" + ext.lstrip(\".\"), \"files\": files}\n" +
            "                    for ext, files in sorted(groups.items())\n" +
            "                ]\n" +
            "                print(json.dumps({\"status\": \"ok\", \"root\": root, \"suggestions\": suggestions}, ensure_ascii=False))\n" +
            "                return 0\n" +
            "            \n" +
            "            if __name__ == \"__main__\":\n" +
            "                raise SystemExit(main())\n"
        ExamplePlugin(
            manifest = manifest,
            entrySource = script,
            skillMarkdown = "# 文件整理\n\n当用户说“帮我整理一下文件”时，先调 `files.scan` 看目录里有什么，再调 `files.suggest_moves` 给出分组建议。**不要直接移动文件**：把建议清单念给用户，等用户点头了再一个一个确认移动。\n",
            toolsJson = """{"tools":[{"name":"files.scan","description":"扫描沙箱内一个目录，返回文件名列表","params":[{"name":"dir","type":"string","required":true}]},{"name":"files.suggest_moves","description":"按扩展名分组，给出整理建议清单","params":[{"name":"dir","type":"string","required":true}]}]}""",
        )
    }

    /** 2. 网页摘要（JavaScript）：对宿主取回来的正文做抽取式摘要，不联网。 */
    val webSummary: ExamplePlugin = run {
        val manifest = InstallManifest(
            id = "minis.example.web-summary",
            name = "网页摘要（示例）",
            version = SemVer(1, 0, 0),
            author = "Minis 示例",
            description = "对宿主取回来的网页正文做抽取式摘要，取前 3 句；本插件自己不联网。",
            entry = "script",
            tools = listOf("web.summarize_text"),
            provides = listOf("tools.web.summarize"),
            permissions = emptyList(),
            risk = "READ_ONLY",
            kind = PluginKind.TOOL,
            source = PluginSource.USER,
            runtime = "node",
            entryFile = "scripts/summarize.js",
            timeoutMs = 30_000,
            needsNetwork = false,
            fileAccess = emptyList(),
        )
        val script = """
            // 网页摘要示例：抽取式摘要，取前 3 句；不联网，正文由宿主当参数传进来。
            // 用法：node summarize.js "<正文>" [取几句]
            const text = process.argv[2] || "";
            const want = parseInt(process.argv[3] || "3", 10) || 3;
            const sentences = text.split(/(?<=[。！？.!?])\s+/).map((s) => s.trim()).filter(Boolean);
            const picked = sentences.slice(0, want);
            console.log(JSON.stringify({ status: "ok", sentences: picked, total: sentences.length }));
            """.trimIndent()
        ExamplePlugin(
            manifest = manifest,
            entrySource = script,
            skillMarkdown = "# 网页摘要\n\n当用户发来一篇文章或一个网页时，先让宿主把正文取回来，再调 `web.summarize_text` 取前 3 句当摘要。本插件自己不联网，不要让它直接去抓 URL。\n",
            toolsJson = """{"tools":[{"name":"web.summarize_text","description":"对一段正文做抽取式摘要","params":[{"name":"text","type":"string","required":true},{"name":"sentences","type":"int","required":false}]}]}""",
        )
    }

    /** 3. 定时提醒增强（Shell）：把一句话解析成一条提醒的 JSON，不直接写闹钟/日历。 */
    val reminderPlus: ExamplePlugin = run {
        val manifest = InstallManifest(
            id = "minis.example.reminder-plus",
            name = "定时提醒增强（示例）",
            version = SemVer(1, 0, 0),
            author = "Minis 示例",
            description = "把一句话转成一条提醒的 JSON（内容 + 分钟数）；真正创建提醒由宿主按已授权的提醒工具做。",
            entry = "script",
            tools = listOf("reminder.create", "reminder.list"),
            provides = listOf("tools.reminder.create"),
            permissions = emptyList(),
            risk = "READ_ONLY",
            kind = PluginKind.TOOL,
            source = PluginSource.USER,
            runtime = "bash",
            entryFile = "scripts/remind.sh",
            timeoutMs = 10_000,
            needsNetwork = false,
            fileAccess = emptyList(),
        )
        val script = """
            #!/bin/bash
            # 定时提醒增强示例：只输出一条提醒的 JSON，不直接写闹钟/日历。
            # 用法：bash remind.sh "<提醒内容>" [分钟数，默认 30]
            TEXT="${'$'}1"
            MINUTES="${'$'}2"
            if [ -z "${'$'}MINUTES" ]; then MINUTES=30; fi
            printf '{"status":"ok","action":"reminder_create","text":"%s","minutes":%s}\n' "${'$'}TEXT" "${'$'}MINUTES"
            """.trimIndent()
        ExamplePlugin(
            manifest = manifest,
            entrySource = script,
            skillMarkdown = "# 定时提醒增强\n\n当用户说“半小时后提醒我……”时，调 `reminder.create` 把话转成提醒 JSON，再由宿主创建提醒。不要直接写闹钟或日历，创建前要把内容和时间念给用户确认。\n",
            toolsJson = """{"tools":[{"name":"reminder.create","description":"把一句话转成提醒","params":[{"name":"text","type":"string","required":true},{"name":"minutes","type":"int","required":false}]},{"name":"reminder.list","description":"列出本次会话里已创建的提醒","params":[]}]}""",
        )
    }

    /** 三个示例的清单。 */
    fun allExamples(): List<ExamplePlugin> = listOf(fileOrganizer, webSummary, reminderPlus)

    /** 校验全部示例：返回每个示例的错误列表（空表示全部合格）。 */
    fun validateAll(): Map<String, List<String>> =
        allExamples().associate { it.manifest.id to it.validate() }
}
