package com.openminis.app.plugin

import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginDefinition.SemVer
import com.openminis.app.plugin.PluginPackage.InstallManifest

/**
 * 008 插件安装流程：从本地文件 / URL 装插件，装坏了能回滚。
 *
 * 对应 DSH 的安装概念（只借架构，不复用格式）：
 * dsh 里插件通过 `dsh plugin` 命令安装，profile 里列出
 * bundles，`--patch` 叠加层可以替换任意一行配置。
 * Minis 的安装是手机端流程：用户选一个 zip / 文件夹（或
 * 粘一个 https 链接）→ 校验 → 看权限清单点确认 → 注册。
 *
 * 安装分阶段（InstallStage），每一步失败都停在该步，
 * 不继续往下走；已经落盘或已注册的部分按日记回滚：
 *
 * ```
 * FETCH → VERIFY_HASH → VALIDATE_PACKAGE → PARSE_MANIFEST
 *   → CHECK_DEPENDENCIES → PERMISSION_REVIEW → INSTALL → REGISTER
 * ```
 * - FETCH：调用方（Android 层）把本地文件读出来，或从
 *   https URL 下载。**本类不做网络与文件 IO**，只做纯逻辑：
 *   调用方把包内文件清单和 manifest.json 文本传进来。
 *   URL 只接受 `https://`，http 一律拒绝（见 checkSource）。
 * - VERIFY_HASH：manifest 里有 `sha256` 或安装请求里给了
 *   期望哈希，就必须比对；比对不上直接拒绝。没声明哈希
 *   时允许安装，但结果里标 `hashVerified=false`，调用方
 *   要在界面上提示“未校验哈希”。
 * - VALIDATE_PACKAGE / PARSE_MANIFEST：调 PluginPackage
 *   的入口校验与解析；解析失败或清单不合法直接拒绝。
 * - CHECK_DEPENDENCIES：`requires` 里的 `plugin:<id>` 必须
 *   已在注册表里（或随本包一起装）；服务名依赖必须已有
 *   插件提供。缺依赖直接拒绝，不装一半。
 * - PERMISSION_REVIEW：先过 PluginSafety 的禁区一票否决
 *   （触碰 AI 提供商敏感部分——API Key / 账号 / 计费 /
 *   鉴权头 / 密钥存储——直接拒绝，用户确认也不能放行；
 *   权限不在白名单也在这里拦下）。通过后，插件声明了权限，
 *   或风险不是 READ_ONLY，用户必须先看过权限清单并确认
 *   （`userConfirmedPermissions=true`），否则返回
 *   NeedsPermissionReview，**不安装**，等用户确认后再
 *   拿同样的请求重调一次。
 * - INSTALL / REGISTER：把清单写进注册表。注册被拒
 *   （如 id 重复、依赖在注册时又没了）就回滚：已经
 *   注册的撤销，已经落盘的由调用方按 returned 的
 *   `installedId` 删掉（本类不碰文件系统）。
 * - 更新：已装同 id 的旧版时，先记下旧版清单当备份，
 *   再卸载旧版、装新版；新版任何一步失败就把旧版
 *   重新注册回去（rollbackTo 字段），不留“新版一半、
 *   旧版没了”的状态。
 *
 * 启用 / 禁用 / 卸载（不经过安装流程，直接调注册表）：
 * - 启用：`registry.setEnabled(id, true)`；禁用：`false`。
 *   禁用的插件不进模型可见工具表，但文件还在，卸载才删。
 * - 卸载：先 `registry.unregister(id)`，再由调用方删文件。
 *   卸载失败（注册表里没有）返回 false，不报错。
 *
 * 未核实点：
 * - zip 解压、URL 下载、文件落盘、SHA-256 计算都在 Android
 *   调用方做，本类只做“拿到内容后”的纯逻辑判断。
 * - 1.15 的插件存放目录、已有工具注册表的文件名未核实，
 *   调用方按实际代码接（见 008 README）。
 */
object PluginInstaller {

    /** 安装来源。 */
    enum class InstallSource {
        /** 本地文件 / 文件夹（用户从文件管理器选的 zip）。 */
        LOCAL_FILE,

        /** https URL 下载的 zip。http 一律拒绝。 */
        URL,
    }

    /** 安装进行到的阶段（失败时告诉用户卡在哪一步）。 */
    enum class InstallStage {
        FETCH, VERIFY_HASH, VALIDATE_PACKAGE, PARSE_MANIFEST,
        CHECK_DEPENDENCIES, PERMISSION_REVIEW, INSTALL, REGISTER,
    }

    /** 一次安装请求：内容由调用方准备好后传进来。 */
    data class InstallRequest(
        val source: InstallSource,
        /** 来源标识：本地路径或 URL（只用于展示与日志，不用于 IO）。 */
        val location: String,
        /** 包内文件清单（相对路径，如 manifest.json、SKILL.md）。 */
        val entryNames: List<String>,
        /** manifest.json 的文本内容。 */
        val manifestJson: String,
        /** 期望的 SHA-256（hex 小写）；为 null 表示不校验。 */
        val expectedSha256: String?,
        /** 调用方算出的实际 SHA-256（hex 小写）；为 null 表示没算。 */
        val actualSha256: String?,
        /** 用户是否已看过权限清单并确认。 */
        val userConfirmedPermissions: Boolean,
        /** 沙箱里实测可用的运行时表（运行时名 → 版本字符串）；安装时校验清单声明的运行时在不在里面。 */
        val availableRuntimes: Map<String, String> = emptyMap(),
    )

    /** 安装结果。 */
    sealed class InstallResult {
        /** 成功：已注册，默认禁用（等用户手动启用，见 README）。 */
        data class Success(
            val manifest: InstallManifest,
            /** 是否校验过哈希。 */
            val hashVerified: Boolean,
            /** 是否是更新（true 表示替换了旧版）。 */
            val isUpdate: Boolean,
            /** 更新时被替换的旧版本号（全新安装为 null）。 */
            val replacedVersion: SemVer?,
        ) : InstallResult()

        /** 需要用户先确认权限：什么都没装，等用户确认后重调。 */
        data class NeedsPermissionReview(
            val manifest: InstallManifest,
            /** 要展示给用户的权限与风险清单。 */
            val permissionsToReview: List<String>,
        ) : InstallResult()

        /** 失败：卡在 stage，原因在 reason；rolledBack 表示已回滚到安装前。 */
        data class Failed(
            val stage: InstallStage,
            val reason: String,
            val rolledBack: Boolean,
        ) : InstallResult()
    }

    /** 来源检查：URL 只接受 https；本地文件只接受 .zip 后缀或文件夹路径。 */
    fun checkSource(source: InstallSource, location: String): String? {
        if (location.isBlank()) return "安装来源为空"
        return when (source) {
            InstallSource.URL -> {
                if (!location.startsWith("https://")) "只支持 https 链接安装，不支持 http：$location" else null
            }
            InstallSource.LOCAL_FILE -> {
                if (location.contains("..")) "本地路径不能含 ..：$location" else null
            }
        }
    }

    /**
     * 入口文件校验（纯逻辑，供 [install] 与落盘层共用）：
     * 相对路径、不含 `..`、不以 `/` 开头，且必须在包内文件清单里。
     * 返回 null 表示通过，否则返回给用户看的原因。
     */
    fun validateEntryFile(entryFile: String, entryNames: List<String>): String? = when {
        entryFile.isBlank() -> "入口文件为空"
        entryFile.startsWith("/") -> "入口文件必须是包内相对路径，不能是绝对路径：$entryFile"
        entryFile.contains("..") -> "入口文件不能含 ..（目录穿越）：$entryFile"
        entryFile !in entryNames -> "入口文件不在插件包里：$entryFile"
        else -> null
    }

    /** 哈希比对：期望值为空表示不校验（返回 false 表示“未校验”）；实际值为空但期望值非空表示算不出来，判失败。 */
    fun hashMatches(expectedSha256: String?, actualSha256: String?): Boolean {
        if (expectedSha256 == null) return false
        if (actualSha256 == null) return false
        return expectedSha256.lowercase() == actualSha256.lowercase()
    }

    /**
     * 执行一次安装（纯逻辑，不做 IO）。
     *
     * @param request 调用方准备好的安装请求。
     * @param registry 要注册进去的注册表（全局注册表）。
     * @return 成功 / 需确认权限 / 失败（带回滚状态）。
     */
    fun install(request: InstallRequest, registry: PluginRegistry): InstallResult {
        checkSource(request.source, request.location)?.let { reason ->
            return InstallResult.Failed(InstallStage.FETCH, reason, rolledBack = true)
        }
        if (request.expectedSha256 != null) {
            if (!hashMatches(request.expectedSha256, request.actualSha256)) {
                return InstallResult.Failed(
                    InstallStage.VERIFY_HASH,
                    "SHA-256 校验失败：包内容与声明的哈希不一致",
                    rolledBack = true,
                )
            }
        }
        val entryErrors = PluginPackage.validatePackageEntries(request.entryNames)
        if (entryErrors.isNotEmpty()) {
            return InstallResult.Failed(
                InstallStage.VALIDATE_PACKAGE,
                entryErrors.joinToString("；"),
                rolledBack = true,
            )
        }
        val manifest = PluginPackage.parseManifestJson(request.manifestJson)
            ?: return InstallResult.Failed(
                InstallStage.PARSE_MANIFEST,
                "manifest.json 解析失败：字段缺失或格式不对",
                rolledBack = true,
            )
        if (!manifest.isWellFormed()) {
            return InstallResult.Failed(
                InstallStage.PARSE_MANIFEST,
                "插件清单不合法：名字/作者/描述为空，或入口不在 skill/tool/skill+tool 里",
                rolledBack = true,
            )
        }
        // 入口文件校验：必须是包内的相对路径（不以 `/` 开头、不含 `..`），
        // 且必须真实存在于包内清单里——否则落盘时 sandboxEntryPath 会
        // 指向包外文件，或指向一个不存在的入口。
        manifest.entryFile?.let { entryFile ->
            validateEntryFile(entryFile, request.entryNames)?.let { reason ->
                return InstallResult.Failed(
                    InstallStage.VALIDATE_PACKAGE,
                    reason,
                    rolledBack = true,
                )
            }
        }
        // 安全否决（PluginSafety 禁区，一票否决）：清单的工具 /
        // 服务 / 依赖 / 沙箱路径里出现 AI 提供商敏感部分
        // （API Key、账号、计费、鉴权头、密钥存储）就直接拒绝，
        // 在权限审查之前——用户确认也不能放行。权限不在白名单
        // 也在这里一并拦下（之前 install() 没调 checkManifest）。
        val safety = PluginSafety.checkManifest(
            manifest.permissions,
            manifest.risk,
            manifest.tools + manifest.provides + manifest.requires + manifest.fileAccess +
                listOfNotNull(manifest.entryFile),
        )
        if (!safety.canInstall()) {
            return InstallResult.Failed(
                InstallStage.PERMISSION_REVIEW,
                "插件安全审查未通过（一票否决）：${safety.errors.joinToString("；")}",
                rolledBack = true,
            )
        }
        // 运行时校验：清单声明的运行时必须在沙箱里可用；不可用就给明确提示，不静默失败。
        val runtimeErrors = ScriptRunner.checkRuntime(manifest.runtime, manifest.entryFile, request.availableRuntimes)
        if (runtimeErrors.isNotEmpty()) {
            return InstallResult.Failed(
                InstallStage.CHECK_DEPENDENCIES,
                runtimeErrors.joinToString("；"),
                rolledBack = true,
            )
        }
        ScriptRunner.checkEntryMatchesRuntime(manifest.runtime, manifest.entryFile)?.let { reason ->
            return InstallResult.Failed(InstallStage.CHECK_DEPENDENCIES, reason, rolledBack = true)
        }
        // 依赖检查：plugin:<id> 必须已注册；服务名依赖必须已有插件提供。
        val pluginDeps = manifest.requires.filter { it.startsWith("plugin:") }
            .map { it.removePrefix("plugin:") }
        // 依赖 id 来自清单原文：形状不对的 id 造不出 PluginId（会抛异常），
        // 直接按“未安装”处理，不让一次恶意清单把安装流程打崩。
        val missingPlugins = pluginDeps.filter { dep ->
            val id = runCatching { PluginId(dep) }.getOrNull() ?: return@filter true
            registry.find(id) == null
        }
        if (missingPlugins.isNotEmpty()) {
            return InstallResult.Failed(
                InstallStage.CHECK_DEPENDENCIES,
                "依赖的插件未安装：${missingPlugins.joinToString()}",
                rolledBack = true,
            )
        }
        val serviceDeps = manifest.requires.filter { !it.startsWith("plugin:") }
        val provided = registry.visibleServices().toSet() +
            registry.listAll().flatMap { it.provides }.toSet()
        val missingServices = serviceDeps.filter { it !in provided }
        if (missingServices.isNotEmpty()) {
            return InstallResult.Failed(
                InstallStage.CHECK_DEPENDENCIES,
                "依赖的服务无人提供：${missingServices.joinToString()}",
                rolledBack = true,
            )
        }
        // 权限确认：声明了权限，或风险不是只读，用户必须先确认。
        val needsReview = manifest.permissions.isNotEmpty() || manifest.risk != "READ_ONLY"
        if (needsReview && !request.userConfirmedPermissions) {
            return InstallResult.NeedsPermissionReview(
                manifest = manifest,
                permissionsToReview = manifest.permissions + listOf("风险等级：${manifest.risk}"),
            )
        }
        // 更新：已装同 id 时先记下旧版，失败时恢复。
        val existing = registry.find(PluginId(manifest.id))
        val isUpdate = existing != null
        val replacedVersion = existing?.version
        if (isUpdate) {
            registry.unregister(PluginId(manifest.id))
        }
        val pluginManifest = manifest.toPluginManifest()
        return when (val r = registry.register(pluginManifest)) {
            is PluginRegistry.RegisterResult.Ok -> {
                // 新装插件默认禁用，等用户在插件列表里手动启用（防装完就偷跑）。
                registry.setEnabled(PluginId(manifest.id), false)
                InstallResult.Success(
                    manifest = manifest,
                    hashVerified = request.expectedSha256 != null,
                    isUpdate = isUpdate,
                    replacedVersion = replacedVersion,
                )
            }
            is PluginRegistry.RegisterResult.Rejected -> {
                // 回滚：把旧版注册回去（如果是更新），否则保持未装。
                var rolledBack = true
                if (isUpdate && existing != null) {
                    val back = registry.register(existing)
                    rolledBack = back is PluginRegistry.RegisterResult.Ok
                    if (rolledBack) registry.setEnabled(PluginId(manifest.id), true)
                }
                InstallResult.Failed(InstallStage.REGISTER, r.reason, rolledBack = rolledBack)
            }
        }
    }

    /** 卸载：先从注册表注销。返回 true 表示注册表里确实有这个插件并已注销。 */
    fun uninstall(pluginId: String, registry: PluginRegistry): Boolean =
        registry.unregister(PluginId(pluginId))

    /** 检查有没有新版可用：候选版本大于已装版本才算更新。 */
    fun hasUpdate(installedVersion: SemVer, candidateVersion: SemVer): Boolean =
        candidateVersion > installedVersion
}
