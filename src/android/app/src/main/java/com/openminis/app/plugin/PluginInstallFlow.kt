package com.openminis.app.plugin

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.openminis.app.plugin.PluginDefinition.PluginId
import com.openminis.app.plugin.PluginInstaller.InstallResult
import com.openminis.app.plugin.PluginInstaller.InstallRequest
import com.openminis.app.plugin.PluginInstaller.InstallSource
import com.openminis.app.plugin.PluginInstaller.InstallStage
import com.openminis.app.plugin.PluginPackage.InstallManifest
import com.openminis.app.sandbox.RootfsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * 插件安装 UI 的流程层：把用户选的 zip / 文件夹 / https 链接接到已有的
 * [PluginInstaller] 上，不另写一套安装逻辑。
 *
 * 三种来源走同一条安装路径（禁区检查 → 权限审查 → confirm →
 * 落盘 → 注册，默认禁用，失败回滚）：
 * - zip：[prepareInstall]，读 zip / 验 magic / 归一化单层根目录 → 算 SHA-256。
 * - 文件夹：[prepareInstallFromFolder]，SAF（ACTION_OPEN_DOCUMENT_TREE）
 *   读文件夹内容，拼成与 zip 相同的 [ZipPackage] 再走同一条路。
 *   Android 没有通用“选文件夹”入口，SAF 是唯一办法；`androidx.documentfile`
 *   不是本模块依赖（见 LocalFolderDelivery 的注释），所以直接用原生
 *   [DocumentsContract] 列子文档、逐文件读。
 *   安装成功落盘后把 tree URI 持久化（[PluginFolderAuthStore]，只存 URI
 *   字符串）：详情页“从文件夹更新”经 [prepareUpdateFromSavedFolder]
 *   直接复用已授权的 URI，不用重新选；授权失效时明确提示重选，不静默失败。
 * - URL：[prepareInstallFromUrl]，https 下载（带进度、20 MB 上限、超时、
 *   https-only，手动跟重定向且每次都验 https）→ 按 zip 解析 → 同一条路。
 *
 * 流程（prepare → 审查 → confirm）：
 * ```
 * 选 zip（GetContent）→ 读 zip / 验 magic / 归一化单层根目录
 *   → 算 SHA-256 → PluginInstaller.install（confirmed=false）
 *   → Failed：直接报原因，什么都没装，不静默失败
 *   → NeedsPermissionReview：弹权限审查对话框，用户确认后
 *      confirmInstall() 用同样的请求重调一次（confirmed=true）
 *   → Success：文件落盘（staging → 换位）→ PluginHost.registerInstalled
 *      补入口与工具 → 出现在“我们的技能”下半区，默认禁用
 * ```
 * 安全审查（PluginSafety.checkManifest 的禁区一票否决：API Key /
 * 提供商账号 / 计费 / 鉴权头 / 密钥存储）由 PluginInstaller.install()
 * 内部在权限审查之前做，用户确认也不能放行——本层不绕过它，
 * 只把它的结果（失败原因 / 待审查清单）原样展示给用户。
 *
 * 回滚：
 * - install() 失败在 REGISTER 之前：纯逻辑阶段，注册表没动过，
 *   无需回滚（更新时旧版由 install() 自己恢复，见其注释）。
 * - install() 成功后文件落盘失败：删 staging、删已换位的新目录、
 *   恢复旧版目录备份、注销新注册的插件；是更新时把旧版清单
 *   重新注册回去并恢复启用状态。不留“注册了、文件没了”或
 *   “新版一半、旧版没了”的状态，失败原因照实返回给 UI。
 *
 * 运行时探测（probeSandboxRuntimes）：install() 要求调用方传入
 * 沙箱里实测可用的运行时表。本层不在安装时拉起沙箱会话去跑
 * `which`（那会动 ExecutionCoordinator 的会话/持久 shell，超出
 * 本项范围），而是 best-effort 读 rootfs 磁盘：
 * `alpine-rootfs/{usr/bin,bin,usr/local/bin,...}/<命令>` 存在即算
 * 可用。rootfs 还没装好时探测为空，脚本插件会被 checkRuntime
 * 以明确原因拒绝（“沙箱里没有 python3…”），不是静默失败；
 * 纯 skill/tool 插件（runtime=none）不受影响。
 *
 * 上限（防 zip 炸弹 / OOM）：整个 zip ≤ 20 MB，单个文件 ≤ 5 MB，
 * 读入时条目超过 250 个就停；目录条目、`__MACOSX/`、`.DS_Store`
 * 不进清单（validatePackageEntries 本来就会拒掉目录条目的
 * “不允许的文件类型”，调用方先过滤掉才是正确的清单）。
 * 落盘时仍做防御性检查：含 `..` 或以 `/` 开头的条目不写盘。
 */
object PluginInstallFlow {

    /** 整个 zip 的字节上限。 */
    const val MAX_ZIP_BYTES: Int = 20 * 1024 * 1024

    /** 单个包内文件的字节上限。 */
    const val MAX_ENTRY_BYTES: Int = 5 * 1024 * 1024

    /** 读入时允许的最多条目数（validatePackageEntries 的上限是 200，留余量）。 */
    const val MAX_ENTRIES_READ: Int = 250

    /** 用户自装插件在 filesDir 下的存放根目录（与 PluginHost.init 的内置示例一致）。 */
    const val PLUGIN_DIR_NAME: String = "minis-global/plugins"

    /** URL 下载：连接超时（毫秒）。 */
    const val DOWNLOAD_CONNECT_TIMEOUT_MS: Int = 15_000

    /** URL 下载：读超时（毫秒，弱网下单次读停滞超这个值就断开报错，不无限等）。 */
    const val DOWNLOAD_READ_TIMEOUT_MS: Int = 30_000

    /** URL 下载：最多跟几次重定向（每次都必须仍是 https，见 downloadZip）。 */
    const val MAX_DOWNLOAD_REDIRECTS: Int = 5

    /** 文件夹安装：递归读子目录的最深层数（防符号链接/循环目录把读取拖死）。 */
    const val MAX_FOLDER_DEPTH: Int = 8

    /** 下载进度回调两次报告之间至少要多读的字节数（避免每 8 KB 就刷一次 UI 状态）。 */
    const val DOWNLOAD_PROGRESS_STEP_BYTES: Long = 256 * 1024

    /** 安装结果（给 UI 的）：需审查 / 成功 / 失败。 */
    sealed class InstallOutcome {
        /** 需用户先确认权限：什么都没装，等确认后拿 pending 重调 confirmInstall。 */
        data class NeedsPermissionReview(
            val manifest: InstallManifest,
            val permissionsToReview: List<String>,
            val warnings: List<String>,
            /** 清单声明了 sha256 且比对通过；未声明则为 false（UI 要提示“未校验哈希”）。 */
            val hashVerified: Boolean,
            val pending: PendingInstall,
        ) : InstallOutcome()

        /** 成功：已注册，默认禁用（等用户在列表里手动启用）。 */
        data class Success(
            val manifest: InstallManifest,
            val isUpdate: Boolean,
            val hashVerified: Boolean,
        ) : InstallOutcome()

        /** 失败：原因照实给 UI；rolledBack 表示已回滚到安装前。 */
        data class Failed(
            val stage: InstallStage,
            val reason: String,
            val rolledBack: Boolean,
        ) : InstallOutcome()
    }

    /** 待确认的安装：zip 内容留在内存里，确认时不再重读 Uri（一次性的 Uri 也能用）。
     * source / expectedSha256 / useManifestHash 是 [runInstall] 解析出的同一份
     * 请求参数（expectedSha256 已是“用户给的优先，否则清单声明的，文件夹为 null”
     * 的最终值），确认时原样重放，不重新推导——文件夹安装不验清单哈希、
     * URL 安装用用户给的哈希，确认那次不能变卦。 */
    data class PendingInstall(
        val zip: ZipPackage,
        /** 来源展示名（文件名或 Uri 字符串，只用于展示与日志）。 */
        val location: String,
        val source: InstallSource = InstallSource.LOCAL_FILE,
        val expectedSha256: String? = null,
        val useManifestHash: Boolean = true,
        /**
         * 文件夹安装的 SAF tree URI（仅文件夹来源有值）：确认安装成功落盘后
         * 由 [runInstall] 交给 [PluginFolderAuthStore.remember] 持久化，
         * 供以后“从文件夹更新”复用；拿不到持久授权也不拦安装，只是下次
         * 更新时仍需重新选文件夹。zip / URL 安装为 null。
         */
        val folderTreeUri: Uri? = null,
    )

    /** 读出来的 zip 包：条目名（已归一化）→ 字节；manifestJson 单独拎出来。 */
    data class ZipPackage(
        val entryNames: List<String>,
        val bytesByName: Map<String, ByteArray>,
        val manifestJson: String,
        /** 整个 zip 字节的 SHA-256（hex 小写）。 */
        val sha256Hex: String,
    )

    private sealed class ZipRead {
        data class Ok(val zip: ZipPackage) : ZipRead()
        data class Failed(val reason: String) : ZipRead()
    }

    /**
     * 第一步：读 zip → 调 PluginInstaller.install（未确认权限）。
     * 返回 NeedsPermissionReview 时 UI 弹对话框，确认后调 [confirmInstall]。
     */
    suspend fun prepareInstall(context: Context, uri: Uri): InstallOutcome =
        withContext(Dispatchers.IO) {
            when (val read = readZip(context, uri)) {
                is ZipRead.Failed -> InstallOutcome.Failed(
                    InstallStage.FETCH, read.reason, rolledBack = true,
                )
                is ZipRead.Ok -> runInstall(context, read.zip, location = uri.toString(), confirmed = false)
            }
        }

    /**
     * 文件夹安装第一步：SAF 树 Uri → 读文件夹拼成 [ZipPackage] →
     * 同一条 [runInstall]（禁区检查 → 权限审查 → confirm → 落盘）。
     *
     * 与 zip 的区别只有两点，都是内容本身决定的，不是另一套逻辑：
     * - 文件夹没有“整个 zip 的字节”，manifest 里声明的 sha256 是对 zip
     *   包算的，对文件夹内容验不上，所以不拿清单哈希做期望值
     *   （useManifestHash=false，hashVerified=false，UI 会提示“未校验哈希”）。
     *   文件夹的 sha256Hex 只是按“文件名 + 内容”排好序算出的确定性摘要，
     *   仅供展示与日志，不参与校验。
     * - 文件夹里只有一个 .zip 且没有 manifest.json 时，直接按 zip 装
     *   （用户常把“含 zip 的文件夹”整个选进来）；多个 .zip 则报错让用户直选。
     */
    suspend fun prepareInstallFromFolder(context: Context, treeUri: Uri): InstallOutcome =
        withContext(Dispatchers.IO) {
            when (val read = readFolder(context, treeUri)) {
                is ZipRead.Failed -> InstallOutcome.Failed(
                    InstallStage.FETCH, read.reason, rolledBack = true,
                )
                is ZipRead.Ok -> runInstall(
                    context, read.zip, location = treeUri.toString(), confirmed = false,
                    source = InstallSource.LOCAL_FILE, useManifestHash = false,
                    // 持久化授权只在安装成功落盘后做（runInstall Success 分支），
                    // 审查被拒 / 安装失败不留存根；拿不到持久授权也不拦安装。
                    folderTreeUri = treeUri,
                )
            }
        }

    /**
     * 从文件夹更新已装插件：复用安装时持久化的 SAF tree URI 重读文件夹，
     * 不用重新选；其余与 [prepareInstallFromFolder] 完全同一条路
     * （禁区检查 → 权限审查 → confirm → 落盘，更新失败回滚到旧版）。
     *
     * 授权失效时不静默失败：存根没了或系统侧已收回持久授权 → 清掉残留存根，
     * 返回明确原因“已保存的文件夹授权已失效，请重新选择文件夹更新”，UI 侧
     * 再点更新时存根已空，会自动改走选文件夹入口。读文件夹中途报权限类
     * 错误（provider 侧收回）同样清存根并在原因里提示重选。
     * 文件夹里现在是另一个插件（manifest id 对不上）也直接拒绝，不会把
     * A 的更新入口装成 B。
     */
    suspend fun prepareUpdateFromSavedFolder(context: Context, pluginId: String): InstallOutcome =
        withContext(Dispatchers.IO) {
            if (PluginHost.registry.find(PluginId(pluginId)) == null) {
                return@withContext InstallOutcome.Failed(
                    InstallStage.FETCH, "插件未安装：$pluginId", rolledBack = true,
                )
            }
            val treeUri = PluginFolderAuthStore.savedUri(context, pluginId)
            if (treeUri == null) {
                PluginFolderAuthStore.forget(context, pluginId)
                return@withContext InstallOutcome.Failed(
                    InstallStage.FETCH,
                    "已保存的文件夹授权已失效，请重新选择文件夹更新",
                    rolledBack = true,
                )
            }
            when (val read = readFolder(context, treeUri)) {
                is ZipRead.Failed -> {
                    if (looksLikeAuthFailure(read.reason)) {
                        PluginFolderAuthStore.forget(context, pluginId)
                        InstallOutcome.Failed(
                            InstallStage.FETCH,
                            "${read.reason}（已清除失效的文件夹授权，请重新选择文件夹更新）",
                            rolledBack = true,
                        )
                    } else {
                        InstallOutcome.Failed(
                            InstallStage.FETCH, read.reason, rolledBack = true,
                        )
                    }
                }
                is ZipRead.Ok -> {
                    val folderPluginId = PluginPackage.parseManifestJson(read.zip.manifestJson)?.id
                    if (folderPluginId != null && folderPluginId != pluginId) {
                        InstallOutcome.Failed(
                            InstallStage.FETCH,
                            "文件夹里的插件不是 $pluginId（是 $folderPluginId），请重新选择该插件的文件夹更新",
                            rolledBack = true,
                        )
                    } else {
                        runInstall(
                            context, read.zip, location = treeUri.toString(), confirmed = false,
                            source = InstallSource.LOCAL_FILE, useManifestHash = false,
                            folderTreeUri = treeUri,
                        )
                    }
                }
            }
        }

    /** 读文件夹失败的原因里带权限味（授权被收回）时返回 true。 */
    private fun looksLikeAuthFailure(reason: String): Boolean =
        reason.contains("permission", ignoreCase = true) ||
            reason.contains("SecurityException") ||
            reason.contains("权限") ||
            reason.contains("没有权限") ||
            reason.contains("已被撤销")

    /**
     * URL 安装第一步：https 下载（带进度、20 MB 上限、超时、https-only）→
     * 按 zip 解析 → 同一条 [runInstall]。
     *
     * @param expectedSha256 用户在对话框里填的 SHA-256（可空）：填了就必须
     *   与下载到的 zip 字节比对上（install() 的 VERIFY_HASH 步），不对直接
     *   拒绝，不留半装状态；没填就用清单自身的 sha256 声明，没声明则不校验。
     * @param onProgress 下载进度回调（已下载字节，总字节；总字节未知时为 -1），
     *   在 IO 线程回调，UI 侧只更新状态，不在这里做 IO。
     * 下载失败 / 不是 zip / 校验失败都返回 [InstallOutcome.Failed]，原因照实给 UI。
     */
    suspend fun prepareInstallFromUrl(
        context: Context,
        url: String,
        expectedSha256: String?,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): InstallOutcome = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("https://")) {
            return@withContext InstallOutcome.Failed(
                InstallStage.FETCH, "只支持 https 链接安装，不支持 http", rolledBack = true,
            )
        }
        val cleanSha = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (cleanSha != null && !cleanSha.matches(Regex("[0-9a-f]{64}"))) {
            return@withContext InstallOutcome.Failed(
                InstallStage.VERIFY_HASH, "SHA-256 格式不对（应为 64 位十六进制）", rolledBack = true,
            )
        }
        when (val downloaded = downloadZip(cleanUrl, onProgress)) {
            is DownloadRead.Failed -> InstallOutcome.Failed(
                InstallStage.FETCH, downloaded.reason, rolledBack = true,
            )
            is DownloadRead.Ok -> when (val read = readZipBytes(downloaded.bytes)) {
                is ZipRead.Failed -> InstallOutcome.Failed(
                    InstallStage.FETCH, read.reason, rolledBack = true,
                )
                is ZipRead.Ok -> runInstall(
                    context, read.zip, location = cleanUrl, confirmed = false,
                    source = InstallSource.URL, expectedSha256 = cleanSha, useManifestHash = true,
                )
            }
        }
    }

    /** 第二步：用户在权限审查对话框点了确认，用同样的请求重调一次。 */
    suspend fun confirmInstall(context: Context, pending: PendingInstall): InstallOutcome =
        withContext(Dispatchers.IO) {
            runInstall(
                context, pending.zip, location = pending.location, confirmed = true,
                source = pending.source, expectedSha256 = pending.expectedSha256,
                useManifestHash = pending.useManifestHash,
                folderTreeUri = pending.folderTreeUri,
            )
        }

    /**
     * 沙箱运行时 best-effort 探测：读 rootfs 磁盘，不拉起沙箱会话。
     * 返回运行时名 → 版本字符串（checkRuntime 只查 key 在不在，值填发现路径）。
     */
    fun probeSandboxRuntimes(context: Context): Map<String, String> {
        val rootfs = runCatching { RootfsManager.getInstance(context).rootfsDir }.getOrNull()
            ?: return emptyMap()
        if (!rootfs.isDirectory) return emptyMap()
        val binDirs = listOf("usr/bin", "bin", "usr/local/bin", "usr/local/sbin", "sbin", "usr/sbin")
        fun findCommand(command: String): File? =
            binDirs.firstNotNullOfOrNull { dir ->
                File(rootfs, "$dir/$command").takeIf { it.isFile }
            }
        val out = LinkedHashMap<String, String>()
        for ((runtime, command) in ScriptRunner.RUNTIME_COMMAND) {
            findCommand(command)?.let { out[runtime] = it.path }
        }
        // .ts 入口还要转译器（tsx 或 tsc），checkRuntime 按 key 查。
        for (tool in listOf("tsx", "tsc")) {
            findCommand(tool)?.let { out[tool] = it.path }
        }
        return out
    }

    private fun runInstall(
        context: Context,
        zip: ZipPackage,
        location: String,
        confirmed: Boolean,
        source: InstallSource = InstallSource.LOCAL_FILE,
        /**
         * 调用方给定的期望哈希（URL 安装时用户填的 SHA-256）：非空时优先用它。
         * 为空时按 [useManifestHash] 决定——true 用清单自身的 sha256 声明
         * （zip / URL），false 不校验（文件夹：清单哈希是对 zip 包算的）。
         */
        expectedSha256: String? = null,
        useManifestHash: Boolean = true,
        /**
         * 文件夹安装的 SAF tree URI（见 [PendingInstall.folderTreeUri]）：
         * 只在安装成功落盘后持久化，审查中途 / 安装失败不存。
         */
        folderTreeUri: Uri? = null,
    ): InstallOutcome {
        // 哈希期望值：调用方给的优先；否则取清单自身的 sha256 声明
        // （文件夹安装传 useManifestHash=false，不取）；
        // 清单解析失败时传 null，install() 会在 PARSE_MANIFEST 阶段以明确原因拒绝。
        val manifestForHash = PluginPackage.parseManifestJson(zip.manifestJson)
        val effectiveExpectedSha256 =
            expectedSha256 ?: if (useManifestHash) manifestForHash?.sha256 else null
        val existingManifest = manifestForHash?.let {
            PluginHost.registry.find(PluginId(it.id))
        }
        val existingEnabled = existingManifest?.let {
            PluginHost.registry.isUsable(it.id)
        } ?: false
        val request = InstallRequest(
            source = source,
            location = location,
            entryNames = zip.entryNames,
            manifestJson = zip.manifestJson,
            expectedSha256 = effectiveExpectedSha256,
            actualSha256 = zip.sha256Hex,
            userConfirmedPermissions = confirmed,
            availableRuntimes = probeSandboxRuntimes(context),
        )
        return when (val result = PluginInstaller.install(request, PluginHost.registry)) {
            is InstallResult.Failed -> InstallOutcome.Failed(
                stage = result.stage,
                reason = result.reason,
                rolledBack = result.rolledBack,
            )
            is InstallResult.NeedsPermissionReview -> {
                val safety = PluginSafety.checkManifest(
                    result.manifest.permissions,
                    result.manifest.risk,
                    result.manifest.tools + result.manifest.provides +
                        result.manifest.requires + result.manifest.fileAccess +
                        listOfNotNull(result.manifest.entryFile),
                )
                InstallOutcome.NeedsPermissionReview(
                    manifest = result.manifest,
                    permissionsToReview = result.permissionsToReview,
                    warnings = safety.warnings,
                    // 只有期望哈希非空（且已在 install() 里比对通过）才算校验过：
                    // 文件夹安装不验清单哈希，这里是 false，UI 会提示“未校验包哈希”。
                    hashVerified = effectiveExpectedSha256 != null,
                    // 确认时重放同一份请求：期望哈希已解析成最终值，
                    // 不再重新推导（文件夹不验、URL 用用户给的，都不能变卦）。
                    // 文件夹的 tree URI 也原样带过去，确认成功落盘后才持久化。
                    pending = PendingInstall(
                        zip, location,
                        source = source,
                        expectedSha256 = effectiveExpectedSha256,
                        useManifestHash = false,
                        folderTreeUri = folderTreeUri,
                    ),
                )
            }
            is InstallResult.Success -> {
                // 注册已完成（默认禁用）；现在落盘 + 补入口与工具。
                // 落盘失败必须回滚注册，否则留下“注册了、文件没了”的插件。
                val landError = landFiles(context, zip, result.manifest)
                if (landError == null) {
                    // 落盘成功才持久化文件夹授权：拿不到持久授权（个别 provider
                    // 不支持）也不影响这次安装，只是下次更新仍需重新选文件夹。
                    // 只存 URI 字符串，不存文件内容。
                    if (folderTreeUri != null) {
                        runCatching {
                            PluginFolderAuthStore.remember(
                                context, result.manifest.id, folderTreeUri,
                            )
                        }
                    }
                    InstallOutcome.Success(
                        manifest = result.manifest,
                        isUpdate = result.isUpdate,
                        hashVerified = result.hashVerified,
                    )
                } else {
                    val rolledBack = rollbackAfterLandFailure(
                        context, result.manifest, existingManifest, existingEnabled,
                    )
                    InstallOutcome.Failed(
                        stage = InstallStage.INSTALL,
                        reason = "文件落盘失败：$landError（已回滚：${
                            if (rolledBack) "已恢复到安装前" else "回滚未完全成功，请检查插件列表"
                        }）",
                        rolledBack = rolledBack,
                    )
                }
            }
        }
    }

    /**
     * 落盘：先写 staging 目录，再把旧目录（更新时）挪到备份、把 staging
     * 换位成正式目录，最后删备份、注册入口与工具。任一步失败返回原因，
     * 调用方按 [rollbackAfterLandFailure] 回滚。
     */
    private fun landFiles(
        context: Context,
        zip: ZipPackage,
        manifest: InstallManifest,
    ): String? {
        // 防御性检查：install() 已拦过，这里再拦一次——landFiles 直接拿
        // id 拼目录名、拿 entryFile 拼沙箱路径，绝不能让非法值走到文件系统。
        if (!PluginDefinition.isValidPluginId(manifest.id)) return "插件 id 不合法：${manifest.id}"
        manifest.entryFile?.let { entryFile ->
            PluginInstaller.validateEntryFile(entryFile, zip.entryNames)?.let { return it }
        }
        val pluginsRoot = File(context.filesDir, PLUGIN_DIR_NAME)
        val pluginDir = File(pluginsRoot, manifest.id)
        val stagingDir = File(pluginsRoot, ".staging-${manifest.id}-${UUID.randomUUID()}")
        val backupDir = File(pluginsRoot, ".backup-${manifest.id}-${UUID.randomUUID()}")
        var movedIntoPlace = false
        var backedUp = false
        try {
            pluginsRoot.mkdirs()
            stagingDir.mkdirs()
            for ((name, bytes) in zip.bytesByName) {
                // 防御性检查：install() 的 validatePackageEntries 已拦过，
                // 落盘这里再拦一次，绝不写盘外路径。
                if (name.startsWith("/") || name.contains("..")) continue
                val target = File(stagingDir, name)
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
            if (pluginDir.exists()) {
                if (!pluginDir.renameTo(backupDir)) {
                    return "无法备份旧版插件目录"
                }
                backedUp = true
            }
            if (!stagingDir.renameTo(pluginDir)) {
                return "无法把插件文件换位到安装目录"
            }
            movedIntoPlace = true
            // tools.json → 插件工具（没有 tools.json 就是纯技能插件，tools 为空）。
            val toolsJson = zip.bytesByName["tools.json"]?.toString(Charsets.UTF_8)
            val tools = if (toolsJson != null) {
                PluginHost.parseToolsJson(manifest.id, toolsJson, manifest.risk)
            } else {
                emptyList()
            }
            val sandboxEntryPath =
                if (manifest.runtime != "none" && manifest.entryFile != null) {
                    "/var/minis/plugins/${manifest.id}/${manifest.entryFile}"
                } else {
                    ""
                }
            PluginHost.registerInstalled(
                manifest = manifest.toPluginManifest(),
                runtime = manifest.runtime,
                sandboxEntryPath = sandboxEntryPath,
                tools = tools,
            )
            runCatching { backupDir.deleteRecursively() }
            return null
        } catch (e: Exception) {
            // 换位失败或写盘异常：尽量把现场收拾干净，剩下的由回滚接手。
            runCatching { stagingDir.deleteRecursively() }
            if (movedIntoPlace) runCatching { pluginDir.deleteRecursively() }
            if (backedUp) runCatching { backupDir.renameTo(pluginDir) }
            return e.message ?: "未知落盘错误"
        }
    }

    /**
     * 落盘失败后的回滚：删新目录、恢复旧版目录备份、注销新注册的
     * 插件；是更新时把旧版清单重新注册回去并恢复启用状态。
     */
    private fun rollbackAfterLandFailure(
        context: Context,
        manifest: InstallManifest,
        existingManifest: PluginDefinition.PluginManifest?,
        existingEnabled: Boolean,
    ): Boolean {
        var ok = true
        val pluginsRoot = File(context.filesDir, PLUGIN_DIR_NAME)
        val pluginDir = File(pluginsRoot, manifest.id)
        // 恢复旧版目录：找本次留下的 .backup-<id>-*（landFiles 失败时
        // 可能已自己恢复过，找不到就是已恢复或本来就没旧版）。
        val backup = pluginsRoot.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith(".backup-${manifest.id}-") }
            ?.maxByOrNull { it.lastModified() }
        if (backup != null) {
            runCatching { pluginDir.deleteRecursively() }
            if (!backup.renameTo(pluginDir)) ok = false
        } else {
            // 全新安装失败：删掉可能已换位的新目录，不留空壳。
            if (pluginDir.exists()) runCatching { pluginDir.deleteRecursively() }
        }
        // 残留 staging 一律清掉。
        pluginsRoot.listFiles()
            ?.filter { it.name.startsWith(".staging-${manifest.id}-") }
            ?.forEach { runCatching { it.deleteRecursively() } }
        // 注销新注册的插件（含入口与工具），再把旧版（更新时）注册回去。
        PluginHost.uninstall(manifest.id)
        if (existingManifest != null) {
            val back = PluginHost.registry.register(existingManifest)
            if (back is PluginRegistry.RegisterResult.Ok) {
                PluginHost.registry.setEnabled(existingManifest.id, existingEnabled)
                PluginHost.refresh()
            } else {
                ok = false
            }
        }
        return ok
    }

    /** 读 zip：从 Uri 读出字节后走 [readZipBytes]（URL 下载、文件夹里的 zip 共用）。 */
    private fun readZip(context: Context, uri: Uri): ZipRead {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return ZipRead.Failed("打不开选择的文件")
        } catch (e: Exception) {
            return ZipRead.Failed("读取文件失败：${e.message ?: "未知错误"}")
        }
        return readZipBytes(bytes)
    }

    /** 读 zip 字节：验 magic、去目录条目与系统文件、归一化单层根目录、算 SHA-256。 */
    private fun readZipBytes(bytes: ByteArray): ZipRead {
        if (bytes.size > MAX_ZIP_BYTES) {
            return ZipRead.Failed("插件包超过上限 ${MAX_ZIP_BYTES / 1024 / 1024} MB：${bytes.size / 1024 / 1024} MB")
        }
        // PK\x03\x04 / PK\x05\x06 / PK\x07\x08，和 SkillImportSheet 的嗅探一致。
        val isZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte() || bytes[2] == 0x07.toByte())
        if (!isZip) return ZipRead.Failed("不是 .zip 插件包（文件头不是 ZIP）")
        val sha256Hex = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val entries = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(bytes.inputStream()).use { zip ->
                var count = 0
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!name.endsWith("/") &&
                        !name.startsWith("__MACOSX/") && !name.endsWith(".DS_Store")
                    ) {
                        if (++count > MAX_ENTRIES_READ) {
                            return ZipRead.Failed("插件包文件数超过上限 $MAX_ENTRIES_READ")
                        }
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_ENTRY_BYTES) {
                                return ZipRead.Failed("包内文件超过上限 ${MAX_ENTRY_BYTES / 1024 / 1024} MB：$name")
                            }
                            out.write(buf, 0, n)
                        }
                        entries[name] = out.toByteArray()
                    }
                    // 先读完当前条目的数据，再进下一个条目。
                    entry = zip.nextEntry
                }
            }
        } catch (e: Exception) {
            return ZipRead.Failed("解压失败：${e.message ?: "zip 已损坏"}")
        }
        if (entries.isEmpty()) return ZipRead.Failed("插件包是空的")
        // 单层根目录归一化：GitHub 下载的 zip 常是 <id>/manifest.json 这种
        // 结构；所有条目共享同一个顶层目录时去掉它，否则 manifest.json
        // 不在根目录会被 validatePackageEntries 以“缺少 manifest.json”拒绝。
        var names = entries.keys.toList()
        if (PluginPackage.MANIFEST_PATH !in names) {
            val firstSegments = names.mapNotNull { it.substringBefore("/", "").takeIf { s -> s.isNotEmpty() } }
            val common = firstSegments.firstOrNull()
            if (common != null && names.all { it.startsWith("$common/") }) {
                val stripped = LinkedHashMap<String, ByteArray>()
                for ((name, data) in entries) {
                    stripped[name.removePrefix("$common/")] = data
                }
                entries.clear()
                entries.putAll(stripped)
                names = entries.keys.toList()
            }
        }
        val manifestBytes = entries[PluginPackage.MANIFEST_PATH]
            ?: return ZipRead.Failed("插件包缺少 ${PluginPackage.MANIFEST_PATH}")
        val manifestJson = try {
            manifestBytes.toString(Charsets.UTF_8)
        } catch (e: Exception) {
            return ZipRead.Failed("manifest.json 不是合法的 UTF-8 文本")
        }
        return ZipRead.Ok(
            ZipPackage(
                entryNames = names,
                bytesByName = entries,
                manifestJson = manifestJson,
                sha256Hex = sha256Hex,
            ),
        )
    }

    /**
     * 读文件夹（SAF 树 Uri）：递归列子文档拼成 [ZipPackage]，与 zip 同一条安装路。
     *
     * 不用 `androidx.documentfile`：它不是本模块依赖（LocalFolderDelivery
     * 的注释同理），直接用原生 [DocumentsContract]：buildChildDocumentsUriUsingTree
     * 列子文档，mime 为 `vnd.android.document/directory` 的递归进，别的逐文件读。
     * 云盘 provider（Drive / OneDrive 等）同样走这套 API——能列出、能读流就能装，
     * 读不到时给明确原因，不静默失败。授权是 OpenDocumentTree 选文件夹时拿到的
     * 树授权：安装成功落盘后由 [runInstall] 经 [PluginFolderAuthStore] 拿
     * 持久授权并只存 URI 字符串（[PendingInstall.folderTreeUri]），以后
     * [prepareUpdateFromSavedFolder] 直接复用，不用重新选；个别 provider
     * 不支持持久授权时安装照常成功，只是下次更新仍需重新选文件夹。
     *
     * 上限与 zip 一致：总字节 ≤ 20 MB、单文件 ≤ 5 MB、条目 ≤ 250 个、层级 ≤ 8 层。
     * 跳过 `__MACOSX/`、`.DS_Store`、`.git`（与 zip 的过滤一致）。
     * 单层根目录归一化与 zip 相同：选了“包着插件文件夹的文件夹”也能装。
     */
    private fun readFolder(context: Context, treeUri: Uri): ZipRead {
        val entries = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L

        fun listChildren(parentDoc: Uri, prefix: String, depth: Int): String? {
            if (depth > MAX_FOLDER_DEPTH) return "文件夹层级太深（超过 $MAX_FOLDER_DEPTH 层）"
            val childrenUri = try {
                DocumentsContract.buildChildDocumentsUriUsingTree(
                    parentDoc,
                    DocumentsContract.getDocumentId(parentDoc),
                )
            } catch (e: Exception) {
                return "打不开选择的文件夹：${e.message ?: "未知错误"}"
            }
            val cursor = try {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                    ),
                    null, null, null,
                )
            } catch (e: Exception) {
                return "读取文件夹失败：${e.message ?: "未知错误"}"
            } ?: return "打不开选择的文件夹（无法列出内容）"
            cursor.use { c ->
                val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (c.moveToNext()) {
                    val docId = c.getString(idIdx) ?: continue
                    val name = c.getString(nameIdx) ?: continue
                    if (name == "__MACOSX" || name == ".DS_Store" || name == ".git") continue
                    val mime = c.getString(mimeIdx)
                    val relative = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val childDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        listChildren(childDoc, relative, depth + 1)?.let { return it }
                    } else {
                        if (entries.size >= MAX_ENTRIES_READ) {
                            return "插件文件夹文件数超过上限 $MAX_ENTRIES_READ"
                        }
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val bytes = try {
                            context.contentResolver.openInputStream(docUri)?.use { stream ->
                                readCappedBytes(stream, MAX_ENTRY_BYTES)
                            } ?: return "打不开文件夹里的文件：$relative"
                        } catch (e: Exception) {
                            return "读取文件夹里的文件失败：$relative（${e.message ?: "未知错误"}）"
                        }
                        if (bytes == null) {
                            return "文件夹里的文件超过上限 ${MAX_ENTRY_BYTES / 1024 / 1024} MB：$relative"
                        }
                        totalBytes += bytes.size
                        if (totalBytes > MAX_ZIP_BYTES) {
                            return "插件文件夹总大小超过上限 ${MAX_ZIP_BYTES / 1024 / 1024} MB"
                        }
                        entries[relative] = bytes
                    }
                }
            }
            return null
        }

        val rootDoc = try {
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
        } catch (e: Exception) {
            return ZipRead.Failed("打不开选择的文件夹：${e.message ?: "未知错误"}")
        }
        listChildren(rootDoc, "", 0)?.let { return ZipRead.Failed(it) }
        if (entries.isEmpty()) return ZipRead.Failed("选择的文件夹是空的")
        // 单层根目录归一化（与 readZipBytes 相同）：manifest.json 不在根目录、
        // 且所有条目共享同一个顶层目录时去掉它。
        var names = entries.keys.toList()
        if (PluginPackage.MANIFEST_PATH !in names) {
            val firstSegments = names.mapNotNull { it.substringBefore("/", "").takeIf { s -> s.isNotEmpty() } }
            val common = firstSegments.firstOrNull()
            if (common != null && names.all { it.startsWith("$common/") }) {
                val stripped = LinkedHashMap<String, ByteArray>()
                for ((name, data) in entries) {
                    stripped[name.removePrefix("$common/")] = data
                }
                entries.clear()
                entries.putAll(stripped)
                names = entries.keys.toList()
            }
        }
        if (PluginPackage.MANIFEST_PATH !in names) {
            // 文件夹里只有一个 zip 且没有 manifest.json：直接按 zip 装。
            val rootZips = names.filter { !it.contains("/") && it.lowercase().endsWith(".zip") }
            if (rootZips.size == 1) return readZipBytes(entries.getValue(rootZips[0]))
            if (rootZips.size > 1) {
                return ZipRead.Failed("文件夹里没有 manifest.json（找到多个 .zip，请直接选其中一个安装）")
            }
            return ZipRead.Failed("文件夹里没有 manifest.json（插件根目录必须有 manifest.json）")
        }
        val manifestJson = try {
            entries.getValue(PluginPackage.MANIFEST_PATH).toString(Charsets.UTF_8)
        } catch (e: Exception) {
            return ZipRead.Failed("manifest.json 不是合法的 UTF-8 文本")
        }
        // 文件夹没有“整个 zip 的字节”：按“文件名 + 内容”排好序算确定性摘要，
        // 仅供展示与日志，不参与校验（runInstall 里 useManifestHash=false）。
        val digest = MessageDigest.getInstance("SHA-256")
        for (name in names.sorted()) {
            digest.update(name.toByteArray(Charsets.UTF_8))
            digest.update(0)
            digest.update(entries.getValue(name))
        }
        return ZipRead.Ok(
            ZipPackage(
                entryNames = names,
                bytesByName = entries,
                manifestJson = manifestJson,
                sha256Hex = digest.digest().joinToString("") { "%02x".format(it) },
            ),
        )
    }

    /** 流式读字节并按上限截断：超过上限返回 null（不把超大文件整个读进内存）。 */
    private fun readCappedBytes(stream: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private sealed class DownloadRead {
        data class Ok(val bytes: ByteArray) : DownloadRead()
        data class Failed(val reason: String) : DownloadRead()
    }

    /**
     * 下载 zip：https-only、连接/读超时、20 MB 上限、带进度。
     * 重定向手动跟（最多 [MAX_DOWNLOAD_REDIRECTS] 次，每次都必须仍是 https，
     * 防止 https → http 被 HttpURLConnection 自动跟过去）；非 200 直接报错；
     * Content-Length 已超上限时不等读完就拒绝；读的过程中超上限也停。
     * 失败只返回原因，不留半下载的字节（调用方拿不到 Ok 就什么都不装）。
     *
     * 为什么不用 [com.openminis.app.network.NetworkUrlRequest]（Settings >
     * Network 路由，技能下载 / 图片查看在用它）：它能用于通用文件下载
     * （任意 URL、流式 body 可做进度、contentLength 可做上限预检、超时
     * 参数齐全、无 host 限制，无路由时回落到同样的 HttpURLConnection），
     * 但 [com.openminis.app.network.NetworkUrlRequest.Response] 不暴露
     * 响应头，拿不到 Location，也就写不了手动跟重定向的循环；而它底下两条
     * 路（OkHttp 路由 / HttpURLConnection 直连）都会自动跟同协议重定向，
     * 上限是各自默认的 20 次，调不到 5 次——“最多 5 次重定向”这条要求经它
     * 就保不住。所以这里继续手动 HttpURLConnection：https-only 与 5 次
     * 上限是写死可验的；代价是 URL 装插件不走 Settings > Network 的
     * per-tag 路由，只走系统代理。哪天 NetworkUrlRequest 暴露了响应头
     * 或可配的重定向策略，再把这段换过去。
     */
    private fun downloadZip(
        url: String,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)?,
    ): DownloadRead {
        var current = url
        var redirects = 0
        while (true) {
            val conn = try {
                URL(current).openConnection() as HttpURLConnection
            } catch (e: Exception) {
                return DownloadRead.Failed("下载失败：链接无效（${e.message ?: "未知错误"}）")
            }
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = DOWNLOAD_CONNECT_TIMEOUT_MS
                conn.readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                conn.setRequestProperty("Accept", "application/zip, application/octet-stream")
                conn.setRequestProperty("User-Agent", "OpenMinis-PluginInstaller")
                val code = try {
                    conn.responseCode
                } catch (e: Exception) {
                    return DownloadRead.Failed("下载失败：连接超时或网络不可用（${e.message ?: "未知错误"}）")
                }
                if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == HttpURLConnection.HTTP_SEE_OTHER ||
                    code == 307 || code == 308
                ) {
                    if (++redirects > MAX_DOWNLOAD_REDIRECTS) {
                        return DownloadRead.Failed("下载失败：重定向次数过多")
                    }
                    val location = conn.getHeaderField("Location")
                        ?: return DownloadRead.Failed("下载失败：重定向没有目标地址")
                    if (!location.startsWith("https://")) {
                        return DownloadRead.Failed("下载失败：重定向到了非 https 链接，已拒绝")
                    }
                    current = location
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    return DownloadRead.Failed("下载失败：服务器返回 HTTP $code")
                }
                val total = conn.contentLengthLong
                if (total > MAX_ZIP_BYTES) {
                    return DownloadRead.Failed(
                        "插件包超过上限 ${MAX_ZIP_BYTES / 1024 / 1024} MB",
                    )
                }
                val out = ByteArrayOutputStream()
                try {
                    conn.inputStream.use { input ->
                        val buf = ByteArray(8192)
                        var downloaded = 0L
                        var lastReported = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            downloaded += n
                            if (downloaded > MAX_ZIP_BYTES) {
                                return DownloadRead.Failed(
                                    "插件包超过上限 ${MAX_ZIP_BYTES / 1024 / 1024} MB（下载中途已超）",
                                )
                            }
                            out.write(buf, 0, n)
                            if (onProgress != null && downloaded - lastReported >= DOWNLOAD_PROGRESS_STEP_BYTES) {
                                lastReported = downloaded
                                onProgress(downloaded, total)
                            }
                        }
                        onProgress?.invoke(downloaded, total)
                    }
                } catch (e: Exception) {
                    return DownloadRead.Failed("下载失败：${e.message ?: "连接中断"}")
                }
                return DownloadRead.Ok(out.toByteArray())
            } finally {
                conn.disconnect()
            }
        }
    }
}

