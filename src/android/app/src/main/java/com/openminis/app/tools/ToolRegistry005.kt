package com.openminis.app.tools

import com.openminis.app.tools.ToolDefinition.ParamDef
import com.openminis.app.tools.ToolDefinition.ParamType
import com.openminis.app.tools.ToolDefinition.RiskLevel
import com.openminis.app.tools.ToolDefinition.ToolDef

/**
 * 005 新 AI 工具：五工具注册清单（ToolRegistry005）。
 *
 * 背景：005 新增的五个工具（应用管理、通知、剪贴板、媒体、
 * 系统设置）需要一份统一清单，供 agent 的工具注册表一次性
 * 接入，避免五个地方各写一份、权限与风险等级写岔。
 *
 * 规则：
 * - 本文件只提供静态清单（ToolDef + 权限映射），不执行动作、
 *   不碰 Android 框架，可在 JVM 单元测试里直接跑。
 * - 清单里的每一项都必须 isWellFormed()（见 ToolDefinition）；
 *   写/敏感工具的 requiresUserConsent 必须为 true。
 * - permission 字段写的是 Android 权限常量字符串；同一工具
 *   需要多个权限时，PERMISSIONS 映射里列全，主权限放 ToolDef。
 * - 接入方式见 005 README：把 TOOLS 里的每一项注册进仓库
 *   已有的工具注册表，不要假设注册表叫什么名字。
 *
 * 风险：
 * - 清单与 manifest-snippet.txt 里的权限声明必须同步改；
 *   只改一处会导致“工具以为有权限、系统实际没声明”或反过来。
 * - 工具名（name）是 agent 的调用契约，发布后不要改名；
 *   改名要同步改 prompt 与测试。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - 1.15 原有工具注册表的文件名、注册方式未核实；本文件不
 *   假设它存在，接入时以仓库实际代码为准。
 * - 权限常量字符串（如 QUERY_ALL_PACKAGES）未在真机验证，
 *   以 manifest-snippet.txt 与官方文档为准。
 */
object ToolRegistry005 {

    /** 应用管理：列应用、找应用、启动、清缓存。 */
    val APP_MANAGER: ToolDef = ToolDef(
        name = "app_manager",
        description = "管理已安装应用：列出/搜索应用，打开应用，清除应用缓存。" +
            "打开应用与清缓存前需用户确认。",
        params = listOf(
            ParamDef("query", ParamType.STRING, "搜索词，匹配应用名或包名；空表示列出全部", required = false),
            ParamDef("packageName", ParamType.STRING, "目标应用包名（打开/清缓存时必填）", required = false),
            ParamDef("action", ParamType.STRING, "动作：list / launch / clearCache", required = true),
        ),
        permission = "android.permission.QUERY_ALL_PACKAGES",
        risk = RiskLevel.WRITE_USER_CONFIRMED,
        requiresUserConsent = true,
    )

    /** 通知读取：只读，不自动回复、不自动清除。 */
    val NOTIFICATIONS: ToolDef = ToolDef(
        name = "read_notifications",
        description = "读取最近通知：按应用或关键词过滤，只返回脱敏截断后的" +
            "标题与正文。需要用户在系统设置里开启通知使用权；" +
            "不自动回复、不自动清除通知。",
        params = listOf(
            ParamDef("packageFilter", ParamType.STRING, "只保留该包名的通知；空表示不过滤", required = false),
            ParamDef("keyword", ParamType.STRING, "只保留标题或正文含该关键词的通知", required = false),
            ParamDef("maxAgeMs", ParamType.LONG, "只保留最近这么多毫秒内的通知；<= 0 不过滤时间", required = false),
        ),
        permission = "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        risk = RiskLevel.SENSITIVE,
        requiresUserConsent = true,
    )

    /** 剪贴板：读只限前台，写需用户确认。 */
    val CLIPBOARD: ToolDef = ToolDef(
        name = "clipboard",
        description = "读写剪贴板：读只限应用在前台时；写需用户确认；" +
            "单条内容上限 8192 字符，超长截断。",
        params = listOf(
            ParamDef("action", ParamType.STRING, "动作：read / write", required = true),
            ParamDef("text", ParamType.STRING, "写入的文本（action=write 时必填）", required = false),
        ),
        permission = null,
        risk = RiskLevel.SENSITIVE,
        requiresUserConsent = true,
    )

    /** 媒体查询：按类型与时间查照片/视频/音频的元数据。 */
    val MEDIA: ToolDef = ToolDef(
        name = "query_media",
        description = "查询本机媒体的元数据（uri、类型、文件名、大小、时间）：" +
            "按媒体类型与时间范围过滤，默认返回 100 条、上限 500 条。" +
            "只返回元数据，不返回图片/视频内容。",
        params = listOf(
            ParamDef("mimeTypes", ParamType.STRING, "mime 前缀，多个用逗号分隔，如 image/,video/；空表示不过滤", required = false),
            ParamDef("startMs", ParamType.LONG, "起始时间（毫秒）；<= 0 不设下限", required = false),
            ParamDef("endMs", ParamType.LONG, "结束时间（毫秒）；<= 0 不设上限", required = false),
            ParamDef("limit", ParamType.INT, "返回条数，默认 100，上限 500", required = false, minValue = 1, maxValue = 500),
        ),
        permission = "android.permission.READ_MEDIA_IMAGES",
        risk = RiskLevel.READ_ONLY,
        requiresUserConsent = false,
    )

    /** 系统设置：读状态只读先行，写只放行白名单键。 */
    val SYSTEM_SETTINGS: ToolDef = ToolDef(
        name = "system_settings",
        description = "读写系统设置：读亮度、音量、Wi-Fi、蓝牙、勿扰、省电模式状态；" +
            "写只放行亮度、音量、勿扰三个键，且需用户确认与 WRITE_SETTINGS 权限。",
        params = listOf(
            ParamDef("key", ParamType.STRING, "键：brightness / volume / dnd（写）或状态字段名（读）", required = true),
            ParamDef("intValue", ParamType.INT, "亮度 0-255 / 音量 0-100", required = false, minValue = 0, maxValue = 255),
            ParamDef("boolValue", ParamType.BOOLEAN, "勿扰开关", required = false),
        ),
        permission = "android.permission.WRITE_SETTINGS",
        risk = RiskLevel.WRITE_USER_CONFIRMED,
        requiresUserConsent = true,
    )

    /** 五个工具的全部定义。 */
    val TOOLS: List<ToolDef> = listOf(
        APP_MANAGER,
        NOTIFICATIONS,
        CLIPBOARD,
        MEDIA,
        SYSTEM_SETTINGS,
    )

    /**
     * 工具名 → 所需权限（完整版，一个工具可能对应多个权限）。
     * 与 manifest-snippet.txt 同步维护。
     */
    val PERMISSIONS: Map<String, List<String>> = mapOf(
        APP_MANAGER.name to listOf("android.permission.QUERY_ALL_PACKAGES"),
        NOTIFICATIONS.name to listOf("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"),
        CLIPBOARD.name to emptyList(),
        MEDIA.name to listOf(
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_MEDIA_AUDIO",
        ),
        SYSTEM_SETTINGS.name to listOf("android.permission.WRITE_SETTINGS"),
    )

    /** 按名取定义，未找到返回 null。 */
    fun find(name: String): ToolDef? = TOOLS.firstOrNull { it.name == name }
}
