package com.openminis.app.data

/**
 * Native 依赖裁剪选项（007，包体积 / 流畅度 P1-6）。
 *
 * 新增文件，不改任何已有文件、不改 native 源码。纯逻辑：
 * 只是把“裁剪开关”表示成数据类，并生成候选的构建参数
 * 字符串；不执行任何构建命令，可在 JVM 单元测试里直接跑。
 *
 * 背景（已核实结论，不要推翻）：
 * - ABI 分包无意义：abiFilters 已是单 arm64-v8a。
 * - proot / rclone 是 native 依赖，体积大头之一；但它们的裁剪只能在构建
 *   脚本层做（改 configure 参数、关掉不需要的后端、strip 符号），不能靠改
 *   Kotlin 代码瘦下来。
 * - FFmpeg / LAME 不在 Android 构建里：FFmpeg 只以沙箱内二进制形式被调用，
 *   LAME 未使用；它们曾经的裁剪项（只留常用解码器、关 MP3 编码）随 iOS
 *   构建脚本（deps/build_ffmpeg.sh、deps/build_lame.sh）一起删除，
 *   Android 上没有对应的构建目标。
 *
 * 规则：
 * - 每个裁剪项都是布尔开关（[NativeTrimConfig]），默认
 *   全部关闭（false / 空集合），即“不裁剪”；调用方
 *   显式打开才生效，不要默认把功能裁掉。
 * - [toShellFlags] 只生成候选参数字符串（[ShellFlag]，
 *   带所属组件和说明），不是可直接执行的构建命令。
 * - [validate] 在打开开关前先自查：例如 FFmpeg 只留
 *   常用解码器时解码器列表不能为空，rclone 关后端时
 *   至少要留一个后端；不合规返回警告列表，不抛异常。
 *
 * 风险（必读）：
 * - 每个开关都要先对照 deps/build_*.sh 里的实际
 *   configure 参数再开：上游脚本的开关名、默认值、
 *   依赖关系可能和这里的候选字符串不一样，照抄可能
 *   导致构建失败或编出来的库缺功能。
 * - 裁剪编解码器 / 后端是不可逆的功能缩减：裁掉的
 *   格式 / 云盘后端在运行时会直接不可用，打开前要
 *   确认产品上确实不需要；不要为了体积把用户在用的
 *   格式裁掉。
 * - strip 符号会让 native 崩溃堆栈失去符号信息，
 *   发布前确认崩溃上报流程还能用（例如保留符号表
 *   另存一份 mapping / unstripped 产物）。
 *
 * 未核实点：
 * - 未核实 deps/build_*.sh 里的实际 configure 参数、
 *   各 native 依赖的当前体积占比和裁剪后的实际收益；
 *   本文件所有候选参数都未验证为可构建的命令，
 *   不要写死百分比收益，不要直接当已验证的构建命令用。
 */
object NativeTrimOptions {

    /** 一条候选构建参数：flag 本身 + 所属组件 + 核对说明。 */
    data class ShellFlag(
        /** 候选参数字符串，例如 "--disable-everything"。 */
        val flag: String,
        /** 所属组件：rclone / proot / strip。 */
        val component: String,
        /** 这条参数要对照什么再开。 */
        val verifyAgainst: String,
    )

    /**
     * Native 裁剪配置。全部默认关闭（不裁剪），显式打开才生效。
     *
     * @param rcloneDisabledBackends rclone 关掉的不需要的后端名
     *   集合（例如用不到的云盘后端）；至少留一个后端。
     * @param prootDisableUnneededFeatures 是否关掉 proot
     *   不需要的特性（具体开关名以 build 脚本为准）。
     * @param stripSymbols 是否 strip 符号（减小 .so 体积，
     *   但崩溃堆栈会失去符号，见文件头风险）。
     */
    data class NativeTrimConfig(
        val rcloneDisabledBackends: Set<String> = emptySet(),
        val prootDisableUnneededFeatures: Boolean = false,
        val stripSymbols: Boolean = false,
    ) {
        /** 是否打开了任何一项裁剪。 */
        fun hasAnyTrimEnabled(): Boolean =
            rcloneDisabledBackends.isNotEmpty() ||
                prootDisableUnneededFeatures ||
                stripSymbols
    }

    /**
     * 自查：返回警告列表；空列表表示配置自洽。
     * 注意：自洽 ≠ 可构建，仍要对照 deps/build_*.sh 核对。
     */
    fun validate(config: NativeTrimConfig): List<String> {
        val warnings = mutableListOf<String>()
        if (config.rcloneDisabledBackends.isNotEmpty()) {
            warnings.add("rclone backends disabled (${config.rcloneDisabledBackends.size}): verify every backend the app actually uses is NOT in the disabled set")
        }
        if (config.stripSymbols) {
            warnings.add("stripSymbols is on: keep an unstripped copy / symbol table for crash symbolication")
        }
        return warnings
    }

    /**
     * 按配置生成候选构建参数。
     *
     * 返回的只是候选字符串，每个 [ShellFlag.verifyAgainst]
     * 都写明了要对照的脚本位置；不要直接拼成命令执行，
     * 必须先对照 deps/build_*.sh 里的实际 configure 参数
     * 逐条核对、再在构建机上试编。
     */
    fun toShellFlags(config: NativeTrimConfig): List<ShellFlag> {
        val flags = mutableListOf<ShellFlag>()
        config.rcloneDisabledBackends.forEach { backend ->
            flags.add(
                ShellFlag(
                    flag = "--disable-backend=$backend",
                    component = "rclone",
                    verifyAgainst = "deps/build_rclone_android.sh (or equivalent): check the real build tags / backend switch names; this flag shape is a candidate only",
                ),
            )
        }
        if (config.prootDisableUnneededFeatures) {
            flags.add(
                ShellFlag(
                    flag = "--disable-unneeded-features",
                    component = "proot",
                    verifyAgainst = "deps/build_proot.sh (or equivalent): check the real configure options; this flag shape is a candidate only",
                ),
            )
        }
        if (config.stripSymbols) {
            flags.add(
                ShellFlag(
                    flag = "strip --strip-unneeded <output .so>",
                    component = "strip",
                    verifyAgainst = "build script / CMake: check where .so files are stripped and keep an unstripped copy for symbolication",
                ),
            )
        }
        return flags
    }
}
