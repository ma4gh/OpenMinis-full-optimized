package com.openminis.app.tools

/**
 * 005 新 AI 工具：系统设置（SystemSettingsTool）。
 *
 * 背景：agent 要能回答“现在亮度多少”“帮我把亮度调低一点”，
 * 以及读勿扰、音量、Wi-Fi/蓝牙开关等状态。读状态是只读的，
 * 写设置是危险操作：改错键会把系统搞乱，且写系统设置需要
 * 用户在系统设置里手动授予 WRITE_SETTINGS 权限。
 *
 * 规则（只读先行）：
 * - 读状态（SystemState）永远允许，不经过 WriteGate。
 * - 写操作只放行白名单键：亮度（brightness，0–255）、
 *   音量（volume，0–100）、勿扰（dnd，true/false）。
 *   白名单之外的键一律拒绝（DeniedNotWhitelisted），不静默失败。
 * - 写之前先查权限：WRITE_SETTINGS 未授予时返回
 *   DeniedNoPermission，不尝试写、不抛异常。
 * - 亮度/音量越界时返回 DeniedOutOfRange，不自动钳制（避免
 *   “用户说调到 300，实际调到 100”这种悄悄打折）。
 * - 本文件是纯逻辑，不直接调 Settings / AudioManager，
 *   不依赖 Android 框架，可 JVM 单元测试。真正的读写由
 *   调用方实现 SystemSettingsWriter / SettingsPermissionGate。
 *
 * 风险：
 * - WRITE_SETTINGS 是特殊权限，只能引导用户去系统设置页手动开，
 *   不能用常规运行时权限弹窗申请；拒绝时要给用户明确的去向，
 *   见 settingsAction 常量。
 * - 勿扰（dnd）还受 NotificationManager 政策访问权限管辖，
 *   光有 WRITE_SETTINGS 不一定够；实现方要在 README 伪代码的
 *   位置处理，失败时返回 Failed，不要谎报成功。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - 亮度取值范围 0–255、音量 0–100 是本项目自定约定，未对照
 *   1.15 源码与官方文档逐项核实；接入时以 Settings.System 与
 *   AudioManager 的实际取值范围为准。
 * - 勿扰的实际写入路径未在本文件写，见 README 伪代码，接入时
 *   以官方文档为准。
 */
object SystemSettingsTool {

    /** 引导用户去系统设置页授予“修改系统设置”权限的 action。 */
    const val WRITE_SETTINGS_ACTION = "android.settings.action.MANAGE_WRITE_SETTINGS"

    /** 亮度取值范围（自定约定，见文件头“未核实点”）。 */
    const val BRIGHTNESS_MIN = 0
    const val BRIGHTNESS_MAX = 255

    /** 音量取值范围（自定约定，见文件头“未核实点”）。 */
    const val VOLUME_MIN = 0
    const val VOLUME_MAX = 100

    /** 可写键的白名单。白名单之外一律拒绝。 */
    val WRITABLE_KEYS: Set<String> = setOf("brightness", "volume", "dnd")

    /** 系统状态快照（只读，调用方从各系统服务拼出来）。 */
    data class SystemState(
        /** 屏幕亮度，0–255；未知为 null。 */
        val brightness: Int? = null,
        /** 媒体音量，0–100；未知为 null。 */
        val volume: Int? = null,
        /** Wi-Fi 是否开启；未知为 null。 */
        val wifi: Boolean? = null,
        /** 蓝牙是否开启；未知为 null。 */
        val bluetooth: Boolean? = null,
        /** 勿扰是否开启；未知为 null。 */
        val dnd: Boolean? = null,
        /** 省电模式是否开启；未知为 null。 */
        val batterySaver: Boolean? = null,
    )

    /** 调用方实现的写操作（用 Settings / AudioManager 实现）。 */
    interface SystemSettingsWriter {
        fun writeBrightness(value: Int): Boolean
        fun writeVolume(value: Int): Boolean
        fun setDnd(enabled: Boolean): Boolean
    }

    /** 调用方实现的权限检查：WRITE_SETTINGS 是否已授予。 */
    interface SettingsPermissionGate {
        fun isWriteSettingsGranted(): Boolean
    }

    /** 写操作的结果。 */
    sealed class WriteOutcome {
        /** 写入成功。 */
        object Ok : WriteOutcome()

        /** WRITE_SETTINGS 未授予。 */
        object DeniedNoPermission : WriteOutcome()

        /** 键不在白名单内。 */
        data class DeniedNotWhitelisted(val key: String) : WriteOutcome()

        /** 数值越界（亮度/音量）。 */
        data class DeniedOutOfRange(val key: String, val value: Int) : WriteOutcome()

        /** 底层写入失败。 */
        object Failed : WriteOutcome()
    }

    /** 白名单检查：该键是否允许写。 */
    fun isWritableKey(key: String): Boolean = key in WRITABLE_KEYS

    /**
     * 执行一次写设置。
     *
     * 顺序：查权限 → 查白名单 → 查取值范围 → 调 writer。
     * 任何一步拒绝都直接返回对应结果，不继续往下走。
     *
     * @param key 写哪个键（"brightness" / "volume" / "dnd"）。
     * @param intValue brightness / volume 的数值；dnd 时忽略。
     * @param boolValue dnd 的开关；brightness / volume 时忽略。
     */
    fun applyWrite(
        gate: SettingsPermissionGate,
        writer: SystemSettingsWriter,
        key: String,
        intValue: Int = 0,
        boolValue: Boolean = false,
    ): WriteOutcome {
        if (!gate.isWriteSettingsGranted()) return WriteOutcome.DeniedNoPermission
        if (!isWritableKey(key)) return WriteOutcome.DeniedNotWhitelisted(key)
        val ok = when (key) {
            "brightness" -> {
                if (intValue !in BRIGHTNESS_MIN..BRIGHTNESS_MAX) {
                    return WriteOutcome.DeniedOutOfRange(key, intValue)
                }
                writer.writeBrightness(intValue)
            }
            "volume" -> {
                if (intValue !in VOLUME_MIN..VOLUME_MAX) {
                    return WriteOutcome.DeniedOutOfRange(key, intValue)
                }
                writer.writeVolume(intValue)
            }
            "dnd" -> writer.setDnd(boolValue)
            else -> return WriteOutcome.DeniedNotWhitelisted(key)
        }
        return if (ok) WriteOutcome.Ok else WriteOutcome.Failed
    }
}
