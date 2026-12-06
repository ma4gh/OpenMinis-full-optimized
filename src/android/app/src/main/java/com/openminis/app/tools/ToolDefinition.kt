package com.openminis.app.tools

/**
 * 005 新 AI 工具：工具定义的纯逻辑描述（ToolDefinition）。
 *
 * 背景：OpenMinis 1.15 自带 AI 工具太少，agent 只能聊天、调模型，
 * 摸不到手机本机能力（应用、通知、剪贴板、媒体、系统设置）。
 * 本文件只定义“一个工具长什么样”，不执行任何动作、不碰 Android
 * 框架，可在 JVM 单元测试里直接跑。
 *
 * 规则：
 * - 每个工具必须声明：名字、描述、参数表、所需权限、风险等级、
 *   是否需要用户逐次确认（requiresUserConsent）。
 * - 风险分三档：READ_ONLY（只读，如列应用、读通知、查媒体）、
 *   WRITE_USER_CONFIRMED（写操作，必须用户确认，如写剪贴板、
 *   改亮度）、SENSITIVE（敏感数据，如通知内容、剪贴板内容，
 *   读之前也要满足前台/授权条件，见各工具文件）。
 * - 参数校验只做“缺参 / 类型错 / 越界”三类检查，不做业务校验。
 * - ToolDef 本身不决定“能不能调”：权限与授权状态由各工具的
 *   Gate / 接口在调用时再查，拒绝时返回明确的 Denied，不静默失败。
 *
 * 风险：
 * - 描述（description）会进模型 prompt，别在里面写敏感信息或
 *   内部路径；参数名要稳定，改名等于改 agent 的调用契约。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - 1.15 原有工具注册表的文件名、注册方式未核实；ToolRegistry005
 *   只提供一份清单，接线方式见 005 README，接入时以仓库实际
 *   代码为准，不要假设存在某个 ToolRegistry 类。
 * - 本文件未编译验证，见 005 README 的“验证方法”。
 */
object ToolDefinition {

    /** 工具的风险等级，决定默认要不要用户确认。 */
    enum class RiskLevel {
        /** 只读，不改系统状态。 */
        READ_ONLY,

        /** 写操作，必须用户逐次确认。 */
        WRITE_USER_CONFIRMED,

        /** 涉及敏感数据（通知正文、剪贴板内容），读也要满足额外条件。 */
        SENSITIVE,
    }

    /** 参数类型。只列工具真正用到的四种，不追求完备。 */
    enum class ParamType {
        STRING, INT, LONG, BOOLEAN
    }

    /** 单个参数的定义。 */
    data class ParamDef(
        val name: String,
        val type: ParamType,
        val description: String,
        val required: Boolean = false,
        /** 数值型参数的取值下限（非数值参数忽略）。 */
        val minValue: Long? = null,
        /** 数值型参数的取值上限（非数值参数忽略）。 */
        val maxValue: Long? = null,
    )

    /** 一个 AI 工具的静态定义。 */
    data class ToolDef(
        val name: String,
        val description: String,
        val params: List<ParamDef> = emptyList(),
        /** 所需 Android 权限（常量字符串，如 "android.permission.QUERY_ALL_PACKAGES"）。 */
        val permission: String? = null,
        val risk: RiskLevel = RiskLevel.READ_ONLY,
        /** 写 / 敏感操作是否需要用户每次确认。SENSITIVE 与 WRITE_USER_CONFIRMED 应为 true。 */
        val requiresUserConsent: Boolean = false,
    ) {
        /** 定义自检：名字非空；写/敏感工具必须要求用户确认。 */
        fun isWellFormed(): Boolean {
            if (name.isBlank() || description.isBlank()) return false
            if (risk != RiskLevel.READ_ONLY && !requiresUserConsent) return false
            if (params.any { it.name.isBlank() }) return false
            return true
        }
    }

    /** 参数校验结果。 */
    sealed class ParamCheck {
        /** 全部通过。 */
        object Ok : ParamCheck()

        /** 缺少必填参数 / 类型不对 / 数值越界，errors 里是每条原因。 */
        data class Invalid(val errors: List<String>) : ParamCheck()
    }

    /**
     * 校验一次工具调用的参数。
     *
     * @param def 工具定义。
     * @param args 调用方传来的参数（值只接受 String / Number / Boolean，
     *   其它类型一律判为类型错误）。
     */
    fun validateParams(def: ToolDef, args: Map<String, Any?>): ParamCheck {
        val errors = mutableListOf<String>()
        for (param in def.params) {
            val value = args[param.name]
            if (value == null) {
                if (param.required) errors += "缺少必填参数：${param.name}"
                continue
            }
            when (param.type) {
                ParamType.STRING -> if (value !is String) {
                    errors += "参数 ${param.name} 应为字符串"
                }
                ParamType.INT -> {
                    val n = (value as? Number)?.toLong()
                    if (n == null) {
                        errors += "参数 ${param.name} 应为整数"
                    } else {
                        checkRange(param, n, errors)
                    }
                }
                ParamType.LONG -> {
                    val n = (value as? Number)?.toLong()
                    if (n == null) {
                        errors += "参数 ${param.name} 应为整数"
                    } else {
                        checkRange(param, n, errors)
                    }
                }
                ParamType.BOOLEAN -> if (value !is Boolean) {
                    errors += "参数 ${param.name} 应为布尔值"
                }
            }
        }
        return if (errors.isEmpty()) ParamCheck.Ok else ParamCheck.Invalid(errors)
    }

    private fun checkRange(param: ParamDef, n: Long, errors: MutableList<String>) {
        param.minValue?.let { if (n < it) errors += "参数 ${param.name} 小于下限 $it" }
        param.maxValue?.let { if (n > it) errors += "参数 ${param.name} 大于上限 $it" }
    }
}
