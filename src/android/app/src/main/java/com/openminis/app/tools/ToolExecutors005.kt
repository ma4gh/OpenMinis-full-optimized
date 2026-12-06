package com.openminis.app.tools

import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.AgentToolParam
import com.openminis.app.tools.ToolDefinition.ParamType
import com.openminis.app.tools.ToolDefinition.ToolDef
import org.json.JSONArray
import org.json.JSONObject

/**
 * 005 新 AI 工具：定义转换 + Android 执行器（删老路换新路的接线层）。
 *
 * 两件事：
 * 1. 把 [ToolRegistry005] 的 ToolDef 转成 [AgentToolDefinition]，
 *    供 [AgentTools.makeAgentTools] 一次性注册进统一注册表。
 *    转换时补两个通用参数：`tool_title`（显示用，各工具都有）
 *    与 `confirm`（写操作专用，见下）。
 * 2. 五个工具的真正执行（Android 框架实现）。005 的 Tool 类
 *    本身是纯逻辑（过滤/校验 + 接口），这里是实现那些接口的
 *    一层：PackageManager / ClipboardManager / MediaStore /
 *    Settings / NotificationListenerService。
 *
 * 用户确认门（005 README）：写操作（打开应用、清缓存、写剪贴板、
 * 写设置）必须用户确认。[H4/H5] 以前只认模型自己带的 `confirm=true`，
 * 模型自己说“用户同意了”就算数，等于没有确认。现在改走宿主确认票据
 * （见 ConfirmationTicketCenter）：执行器第一次收到写操作时不执行，
 * 只发一张票据（操作名、目标、风险）随 `needs_confirmation` 结果返回，
 * 分发侧（ChatViewModel.executeTool）等用户在对话框里点了确认，再由
 * 宿主把票据 id 补进参数重调一次；票据一次性、绑工具 + 动作 + 目标、
 * 5 分钟过期，模型抄票据 id 重调、换目标、过期重放都执行不了。
 * `confirm` 参数保留在 schema 里只为兼容旧调用（模型传 true 直接忽略，
 * 不再作为放行依据）。读操作不设此门。
 *
 * 已知修正（接线时发现，005 原文件的问题）：
 * - MediaTool.buildSelectionArgs 直接把毫秒当 date_added 传，
 *   但 MediaStore 的 DATE_ADDED 是秒。执行器在传参前把
 *   startMs/endMs 除以 1000；返回时再把秒乘回毫秒。
 * - AppManagerTool.clearCache 没有稳定的公开 API：执行器直接
 *   返回去系统应用详情页的操作指引，绝不谎称“已清除”。
 */
object ToolExecutors005 {

    // ─── 定义转换 ────────────────────────────────────────────────────

    private fun paramType(t: ParamType): String = when (t) {
        ParamType.STRING -> "string"
        ParamType.INT -> "integer"
        ParamType.LONG -> "integer"
        ParamType.BOOLEAN -> "boolean"
    }

    /**
     * ToolDef → AgentToolDefinition。写工具（requiresUserConsent）
     * 补一个 `confirm` 布尔参数；所有工具补 `tool_title`。
     */
    fun toAgentToolDefinition(def: ToolDef): AgentToolDefinition {
        val params = linkedMapOf<String, AgentToolParam>()
        params["tool_title"] = AgentToolParam(
            "string",
            "A concise 5-10 word summary of what this tool call does, shown to the user. Use the same language as the user.",
        )
        for (p in def.params) {
            params[p.name] = AgentToolParam(paramType(p.type), p.description)
        }
        val required = mutableListOf("tool_title")
        required += def.params.filter { it.required }.map { it.name }
        if (def.requiresUserConsent) {
            // [H4/H5] `confirm` 已废弃：写操作必须经宿主确认票据——执行器
            // 发票据、用户在对话框里点确认、宿主重调时带 confirmation_ticket。
            // 模型自己传 confirm=true 不会执行（见 requireTicket）。参数
            // 保留在 schema 里只为兼容旧调用，不删（删了旧 transcript 重放
            // 会报未知参数）。
            params["confirm"] = AgentToolParam(
                "boolean",
                "已废弃：写操作不再认这个参数。需要用户确认时，宿主会发一张确认票据并弹窗，" +
                    "用户点了确认后由宿主重调；你自己传 true 不会执行。先在对话里告诉用户你要做什么，等确认票据的结果。",
            )
            params[com.openminis.app.plugin.ConfirmationTicketCenter.PARAM_TICKET] = AgentToolParam(
                "string",
                "宿主确认票据 id：只由宿主在用户点了确认后重调时填，不要自己编、不要从别的调用里抄。" +
                    "第一次调用不要传——执行器会发一张票据并等用户确认。",
            )
        }
        return AgentToolDefinition(
            name = def.name,
            description = def.description,
            parameters = params,
            required = required,
            propertyOrdering = params.keys.toList(),
        )
    }

    /** 五个工具的全部 AgentToolDefinition（按 ToolRegistry005.TOOLS 的顺序）。 */
    fun definitions(): List<AgentToolDefinition> =
        ToolRegistry005.TOOLS.map { toAgentToolDefinition(it) }

    // ─── 通用 ────────────────────────────────────────────────────────

    private fun argsOf(argsJson: String): JSONObject =
        runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }

    private fun toolTitle(args: JSONObject, fallback: String): String =
        args.optString("tool_title", "").ifBlank { fallback }

    private fun ok(args: JSONObject, title: String, payload: JSONObject): ToolExecutionResult =
        ToolExecutionResult(payload.toString(), true, toolTitle = toolTitle(args, title))

    private fun fail(args: JSONObject, title: String, message: String): ToolExecutionResult =
        ToolExecutionResult(
            JSONObject().put("ok", false).put("error", message).toString(),
            false, toolTitle = toolTitle(args, title),
        )

    /**
     * 写操作确认门（[H4/H5] 宿主确认票据）：只认票据，不认 `confirm`。
     *
     * - 参数里带了有效的 `confirmation_ticket`：校验绑定（工具 + 动作 +
     *   目标）并一次性消费，通过就返回 null（继续执行）；票据无效 / 已用 /
     *   已过期 / 换了目标就拒绝执行。
     * - 没带票据：发一张票据（操作名、目标、风险），随 needs_confirmation
     *   结果返回——不执行。分发侧等用户在对话框里确认后，由宿主重调。
     * - 模型自己带的 `confirm=true` 直接忽略：它证明不了用户确认过。
     *
     * @param bindingKey 覆盖默认绑定（工具 + 动作 + 目标）：目标本身区分
     *   不了内容时用，比如剪贴板写入——两次写不同内容的目标都是“剪贴板”，
     *   必须按内容摘要绑定，否则一张票据能被挪去写别的内容。
     */
    private fun requireTicket(
        args: JSONObject,
        title: String,
        toolName: String,
        action: String,
        target: String,
        risk: String,
        bindingKey: String? = null,
    ): ToolExecutionResult? {
        val ticketId = args.optString(
            com.openminis.app.plugin.ConfirmationTicketCenter.PARAM_TICKET, "",
        ).trim()
        if (ticketId.isNotEmpty()) {
            val binding = bindingKey ?: com.openminis.app.plugin.ConfirmationTicketCenter
                .bindingKey(toolName, action, target)
            return if (com.openminis.app.plugin.ConfirmationTicketCenter
                    .validateAndConsume(ticketId, binding)
            ) {
                null
            } else {
                fail(
                    args, title,
                    "确认票据无效、已用过或已过期，这次写操作没有执行。" +
                        "请重新发起，等用户在确认对话框里点了确认后再试。" +
                        "不要自己编票据，也不要把旧票据 id 抄到别的调用里。",
                )
            }
        }
        val ticket = com.openminis.app.plugin.ConfirmationTicketCenter.issue(
            toolName = toolName,
            action = action,
            target = target,
            risk = risk,
            bindingKey = bindingKey,
        )
        return ToolExecutionResult(
            com.openminis.app.plugin.ConfirmationTicketCenter.needsConfirmationJson(ticket),
            false,
            toolTitle = toolTitle(args, title),
        )
    }

    // ─── app_manager ─────────────────────────────────────────────────

    private class PackageManagerAppSource(private val context: Context) : AppManagerTool.AppSource {
        @Suppress("DEPRECATION")
        override fun listInstalled(): List<AppManagerTool.InstalledApp> = try {
            val pm = context.packageManager
            pm.getInstalledApplications(0).map { info ->
                AppManagerTool.InstalledApp(
                    packageName = info.packageName,
                    label = pm.getApplicationLabel(info).toString(),
                    versionName = runCatching {
                        pm.getPackageInfo(info.packageName, 0).versionName
                    }.getOrNull(),
                    isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
        } catch (_: Exception) {
            emptyList()
        }

        override fun launch(packageName: String): Boolean = try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }

        // 没有稳定的公开 API：永远返回 false，由执行器给用户指引。
        override fun clearCache(packageName: String): Boolean = false
    }

    fun executeAppManager(context: Context, argsJson: String): ToolExecutionResult {
        val args = argsOf(argsJson)
        val title = "App Manager"
        val action = args.optString("action", "list").trim().lowercase()
        val source = PackageManagerAppSource(context)
        return when (action) {
            "list" -> {
                val apps = AppManagerTool.filterApps(
                    source.listInstalled(),
                    args.optString("query", ""),
                )
                val arr = JSONArray()
                for (app in apps.take(200)) {
                    arr.put(
                        JSONObject()
                            .put("packageName", app.packageName)
                            .put("label", app.label)
                            .put("versionName", app.versionName)
                            .put("isSystem", app.isSystem),
                    )
                }
                ok(args, title, JSONObject().put("ok", true).put("apps", arr).put("count", apps.size))
            }
            "launch" -> {
                val pkg = args.optString("packageName", "").trim()
                if (pkg.isEmpty()) return fail(args, title, "launch 需要 packageName")
                val target = AppManagerTool.findByPackage(source.listInstalled(), pkg)
                    ?: return fail(args, title, "找不到应用：$pkg")
                requireTicket(
                    args, title, "app_manager", "app.launch", pkg,
                    "将打开应用「${target.label}」（$pkg），离开当前对话去到该应用。",
                )?.let { return it }
                if (!source.launch(pkg)) return fail(args, title, "启动失败：${target.label}（可能被禁用）")
                ok(args, title, JSONObject().put("ok", true).put("launched", pkg))
            }
            "clearCache" -> {
                val pkg = args.optString("packageName", "").trim()
                if (pkg.isEmpty()) return fail(args, title, "clearCache 需要 packageName")
                requireTicket(
                    args, title, "app_manager", "app.clearCache", pkg,
                    "将给出去系统设置里清应用 $pkg 的缓存（Android 没有公开接口，" +
                        "实际是打开系统设置页由用户自己清，不会直接删数据）。",
                )?.let { return it }
                // 005 README：没有稳定的清缓存 API，不谎称成功，给用户去系统页的指引。
                ok(
                    args, title,
                    JSONObject()
                        .put("ok", false)
                        .put("cleared", false)
                        .put(
                            "detail",
                            "Android 没有给第三方应用清其它应用缓存的公开接口，这次没有清除任何缓存。" +
                                "请用户自己打开系统设置 → 应用 → $pkg → 存储 → 清除缓存，" +
                                "或点这里：${Settings.ACTION_APPLICATION_DETAILS_SETTINGS}（包名 $pkg）。",
                        ),
                )
            }
            else -> fail(args, title, "未知的 action：$action（list / launch / clearCache）")
        }
    }

    // ─── read_notifications ──────────────────────────────────────────

    fun executeNotifications(context: Context, argsJson: String): ToolExecutionResult {
        val args = argsOf(argsJson)
        val title = "Read Notifications"
        val gate = OpenMinisNotificationListenerService.accessGate(context)
        when (val access = NotificationTool.checkAccess(gate)) {
            is NotificationTool.GateResult.NotEnabled -> return fail(
                args, title,
                "通知使用权还没开：请用户去系统设置 → 通知使用权里打开本应用（${access.settingsAction}），" +
                    "开完再重新调用。没有授权时读不到任何通知。",
            )
            is NotificationTool.GateResult.Enabled -> Unit
        }
        // 真实源：新写的监听服务；它没绑上/没数据时才用老服务后备。
        var items = OpenMinisNotificationListenerService.getActiveNotifications()
        if (items.isEmpty()) {
            val legacy = com.openminis.app.offload.MinisNotificationListenerService.getActiveNotifications()
            if (legacy != null) {
                items = legacy.map { OpenMinisNotificationListenerService.toItem(it) }
            }
        }
        val filtered = NotificationTool.filterNotifications(
            items,
            packageFilter = args.optString("packageFilter", "").ifBlank { null },
            keyword = args.optString("keyword", "").ifBlank { null },
            maxAgeMs = args.optLong("maxAgeMs", 0L),
        ).take(100).map { NotificationTool.redact(it) }
        val arr = JSONArray()
        for (item in filtered) {
            arr.put(
                JSONObject()
                    .put("packageName", item.packageName)
                    .put("title", item.title)
                    .put("text", item.text)
                    .put("postedMs", item.postedMs),
            )
        }
        return ok(args, title, JSONObject().put("ok", true).put("notifications", arr).put("count", filtered.size))
    }

    // ─── clipboard ───────────────────────────────────────────────────

    private class ClipboardManagerStore(private val context: Context) : ClipboardTool.ClipboardStore {
        private val clipboard =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        override fun readText(): String? = try {
            clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        } catch (_: Exception) {
            null
        }

        override fun writeText(text: String): Boolean = try {
            clipboard.setPrimaryClip(ClipData.newPlainText("Minis", text))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isAppForeground(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        return try {
            am.runningAppProcesses?.any {
                it.processName == context.packageName &&
                    it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
            } == true
        } catch (_: Exception) {
            false
        }
    }

    fun executeClipboard(context: Context, argsJson: String): ToolExecutionResult {
        val args = argsOf(argsJson)
        val title = "Clipboard"
        val store = ClipboardManagerStore(context)
        return when (args.optString("action", "read").trim().lowercase()) {
            "read" -> when (val r = ClipboardTool.read(store, isAppForeground(context))) {
                is ClipboardTool.ReadResult.DeniedNotForeground -> fail(
                    args, title,
                    "剪贴板读不到：应用不在前台时系统不给读。让用户回到应用里再试。",
                )
                is ClipboardTool.ReadResult.Empty -> ok(
                    args, title,
                    JSONObject().put("ok", true).put("text", ""),
                )
                is ClipboardTool.ReadResult.Ok -> ok(
                    args, title,
                    JSONObject().put("ok", true).put("text", r.text),
                )
            }
            "write" -> {
                val text = args.optString("text", "")
                if (text.isEmpty()) return fail(args, title, "write 需要 text")
                // 绑定按内容摘要：两次写不同内容不能共用一张票据。
                val contentBinding = com.openminis.app.plugin.ConfirmationTicketCenter
                    .pluginBindingKey("clipboard", "clipboard.write", text)
                requireTicket(
                    args, title, "clipboard", "clipboard.write", "剪贴板",
                    "将把以下内容写入剪贴板（只显示前 100 字）：${text.take(100)}",
                    bindingKey = contentBinding,
                )?.let { return it }
                when (ClipboardTool.write(store, text, userConfirmed = true)) {
                    is ClipboardTool.WriteResult.Ok -> ok(
                        args, title,
                        JSONObject().put("ok", true).put("written", true),
                    )
                    else -> fail(args, title, "写入剪贴板失败")
                }
            }
            else -> fail(args, title, "未知的 action（read / write）")
        }
    }

    // ─── query_media ─────────────────────────────────────────────────

    fun executeMedia(context: Context, argsJson: String): ToolExecutionResult {
        val args = argsOf(argsJson)
        val title = "Query Media"
        val hasPermission = listOf(
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_MEDIA_AUDIO",
            "android.permission.READ_EXTERNAL_STORAGE",
        ).any {
            ContextCompat.checkSelfPermission(context, it) ==
                PackageManager.PERMISSION_GRANTED
        }
        if (!hasPermission) {
            return fail(
                args, title,
                "没有媒体读取权限：请用户在系统设置里给本应用开媒体/存储权限，再重新调用。",
            )
        }
        val mimeTypes = args.optString("mimeTypes", "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val rawQuery = MediaTool.MediaQuery(
            mimeTypes = mimeTypes,
            startMs = args.optLong("startMs", 0L),
            endMs = args.optLong("endMs", 0L),
            limit = args.optInt("limit", MediaTool.DEFAULT_LIMIT),
        )
        val checked = MediaTool.normalize(rawQuery)
        if (checked is MediaTool.QueryCheck.Invalid) return fail(args, title, checked.reason)
        val query = (checked as MediaTool.QueryCheck.Ok).query
        // 005 修正：DATE_ADDED 是秒，工具的 startMs/endMs 是毫秒，先换算再查。
        val secondsQuery = query.copy(
            startMs = if (query.startMs > 0) query.startMs / 1000 else 0L,
            endMs = if (query.endMs > 0) query.endMs / 1000 else 0L,
        )
        val (selection, selectionArgs) = MediaTool.buildSelectionArgs(secondsQuery)
        val uri: Uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED,
        )
        val items = mutableListOf<MediaTool.MediaItem>()
        try {
            context.contentResolver.query(
                uri, projection, selection.ifBlank { null }, selectionArgs,
                MediaTool.sortOrder(query),
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                while (cursor.moveToNext()) {
                    items += MediaTool.MediaItem(
                        uri = ContentUris.withAppendedId(uri, cursor.getLong(idIdx)).toString(),
                        mimeType = cursor.getString(mimeIdx).orEmpty(),
                        displayName = cursor.getString(nameIdx).orEmpty(),
                        sizeBytes = cursor.getLong(sizeIdx),
                        dateAddedMs = cursor.getLong(dateIdx) * 1000L,
                    )
                }
            }
        } catch (e: Exception) {
            return fail(args, title, "查询媒体失败：${e.message}")
        }
        val result = MediaTool.takeLimit(MediaTool.sortItems(items), query.limit)
        val arr = JSONArray()
        for (item in result) {
            arr.put(
                JSONObject()
                    .put("uri", item.uri)
                    .put("mimeType", item.mimeType)
                    .put("displayName", item.displayName)
                    .put("sizeBytes", item.sizeBytes)
                    .put("dateAddedMs", item.dateAddedMs),
            )
        }
        return ok(args, title, JSONObject().put("ok", true).put("media", arr).put("count", result.size))
    }

    // ─── system_settings ─────────────────────────────────────────────

    private class AndroidSystemSettingsWriter(private val context: Context) :
        SystemSettingsTool.SystemSettingsWriter {
        override fun writeBrightness(value: Int): Boolean = try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS, value,
            )
        } catch (_: Exception) {
            false
        }

        override fun writeVolume(value: Int): Boolean = try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            am.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                (value * max / 100).coerceIn(0, max), 0,
            )
            true
        } catch (_: Exception) {
            false
        }

        override fun setDnd(enabled: Boolean): Boolean {
            return try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (!nm.isNotificationPolicyAccessGranted) return false
                nm.setInterruptionFilter(
                    if (enabled) NotificationManager.INTERRUPTION_FILTER_NONE
                    else NotificationManager.INTERRUPTION_FILTER_ALL,
                )
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun readSystemState(context: Context): SystemSettingsTool.SystemState {
        val resolver = context.contentResolver
        val brightness = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, -1)
                .takeIf { it >= 0 }
        }.getOrNull()
        val volume = runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max).coerceIn(0, 100)
        }.getOrNull()
        val wifi = runCatching {
            @Suppress("DEPRECATION")
            val wifiManager =
                context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiManager.isWifiEnabled
        }.getOrNull()
        val bluetooth = runCatching {
            BluetoothAdapter.getDefaultAdapter()?.isEnabled
        }.getOrNull()
        val dnd = runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrNull()
        val batterySaver = runCatching {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
        }.getOrNull()
        return SystemSettingsTool.SystemState(
            brightness = brightness,
            volume = volume,
            wifi = wifi,
            bluetooth = bluetooth,
            dnd = dnd,
            batterySaver = batterySaver,
        )
    }

    fun executeSystemSettings(context: Context, argsJson: String): ToolExecutionResult {
        val args = argsOf(argsJson)
        val title = "System Settings"
        val key = args.optString("key", "").trim()
        if (key.isEmpty()) return fail(args, title, "system_settings 需要 key")
        // 读：任何键都只读，先返回当前状态。
        if (!SystemSettingsTool.isWritableKey(key)) {
            val state = readSystemState(context)
            val value: Any? = when (key) {
                "brightness" -> state.brightness
                "volume" -> state.volume
                "wifi" -> state.wifi
                "bluetooth" -> state.bluetooth
                "dnd" -> state.dnd
                "batterySaver", "battery_saver" -> state.batterySaver
                else -> null
            }
            if (value == null) {
                return fail(
                    args, title,
                    "读不到 $key（可能没权限或设备不支持）。可读：brightness / volume / wifi / bluetooth / dnd / batterySaver；可写：brightness / volume / dnd。",
                )
            }
            return ok(args, title, JSONObject().put("ok", true).put("key", key).put("value", value))
        }
        // 写：确认门 → 权限门 → 白名单/范围（applyWrite 内做）。
        val valueDesc = if (key == "dnd") args.optBoolean("boolValue", false).toString()
            else args.optInt("intValue", 0).toString()
        requireTicket(
            args, title, "system_settings", "settings.write", "$key=$valueDesc",
            "将把系统设置 $key 改成 $valueDesc（亮度 / 音量 / 免打扰），改完可在系统设置里改回来。",
        )?.let { return it }
        val gate = object : SystemSettingsTool.SettingsPermissionGate {
            override fun isWriteSettingsGranted(): Boolean = Settings.System.canWrite(context)
        }
        val outcome = SystemSettingsTool.applyWrite(
            gate = gate,
            writer = AndroidSystemSettingsWriter(context),
            key = key,
            intValue = args.optInt("intValue", 0),
            boolValue = args.optBoolean("boolValue", false),
        )
        return when (outcome) {
            is SystemSettingsTool.WriteOutcome.Ok -> ok(
                args, title,
                JSONObject().put("ok", true).put("key", key).put("written", true),
            )
            is SystemSettingsTool.WriteOutcome.DeniedNoPermission -> fail(
                args, title,
                "没有 WRITE_SETTINGS 权限：请用户去系统设置里允许本应用修改系统设置，再重新调用。",
            )
            is SystemSettingsTool.WriteOutcome.DeniedNotWhitelisted -> fail(
                args, title, "不许写 $key：只放行 brightness / volume / dnd。",
            )
            is SystemSettingsTool.WriteOutcome.DeniedOutOfRange -> fail(
                args, title, "$key 的值 ${outcome.value} 超出范围。",
            )
            is SystemSettingsTool.WriteOutcome.Failed -> fail(args, title, "写入 $key 失败。")
        }
    }
}
