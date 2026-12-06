package com.openminis.app.data

/**
 * Alpine rootfs 按需下载状态机（007，包体积 / 流畅度 P1-5）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架、
 * 不直接做下载 / 解压 / 安装，可在 JVM 单元测试里直接跑。
 *
 * 背景（已核实结论，不要推翻）：
 * - OpenMinis 内嵌终端 / 沙箱需要一份 Alpine rootfs；
 *   若把它打进 APK，包体积直接大几十 MB，且多数用户
 *   可能一次都不用终端。按需下载是把“人人都要下的体积”
 *   改成“只有要用的人才下”。
 *
 * 规则：
 * - 状态机（[State]）：NOT_PRESENT → DOWNLOADING →
 *   VERIFYING → READY；任何一步失败进 FAILED，校验失败
 *   绝不安装（[canInstall] 只有 READY 才返回 true）。
 * - 是否开始下载（[decide]）：本地已 present 直接用缓存，
 *   不下载；本地没有且用户没确认，不下载；计量网络 +
 *   仅 Wi-Fi 模式，不下载（等 Wi-Fi）；用户明确确认后
 *   在非仅 Wi-Fi 的计量网络上才可下载——“明确确认”
 *   是用户点过下载按钮，不是后台自动触发。
 * - 下载失败回退：FAILED 时若有之前缓存的离线版本
 *   （[decideAfterFailure] 的 hasCachedOfflineVersion），
 *   用离线已缓存版本继续，功能降级但不断线；没有缓存
 *   版本才提示用户稍后重试。
 * - 校验失败不装：VERIFYING 收到校验失败事件直接进
 *   FAILED，不进 READY，不把未校验的文件当 rootfs 用。
 *
 * 风险：
 * - 本文件不管下载实现（断点续传、校验算法、解压路径），
 *   调用方必须自己保证：校验（哈希 / 签名）跑完且通过
 *   之后才发 VERIFY_SUCCEEDED，否则状态机拦不住坏文件。
 * - 状态转移是纯函数，调用方要把返回的新状态持久化
 *   （例如存 DataStore / 文件），否则进程被杀后状态丢了，
 *   下次会从 NOT_PRESENT 重新判断。
 *
 * 未核实点：
 * - 未核实 OpenMinis 现有 rootfs 的实际大小、下载地址、
 *   校验方式和当前是否已打进 APK；本文件只给状态机，
 *   不含任何真实 URL / 哈希值，不要照抄示例值。
 * - 未核实终端功能在无 rootfs 时的降级表现；回退到
 *   离线已缓存版本的前提是“之前确实缓存过”，首次
 *   安装且无网络时终端不可用是预期行为。
 */
object RootfsOnDemand {

    /** rootfs 本地状态。 */
    enum class State {
        /** 本地没有 rootfs。 */
        NOT_PRESENT,

        /** 下载中。 */
        DOWNLOADING,

        /** 下载完成，校验中。 */
        VERIFYING,

        /** 已校验通过，可用。 */
        READY,

        /** 下载或校验失败。 */
        FAILED,
    }

    /** 状态机事件（调用方按实际进展传入）。 */
    enum class Event {
        /** 开始下载。 */
        DOWNLOAD_STARTED,

        /** 下载完成，进入校验。 */
        DOWNLOAD_SUCCEEDED,

        /** 下载失败。 */
        DOWNLOAD_FAILED,

        /** 校验通过，可以安装 / 使用。 */
        VERIFY_SUCCEEDED,

        /** 校验失败，绝不安装。 */
        VERIFY_FAILED,

        /** 本地已发现可用的 rootfs。 */
        LOCAL_FOUND,

        /** 重置回初始状态（用户手动清除 / 重试前）。 */
        RESET,
    }

    /** 是否开始下载的决定。 */
    enum class Decision {
        /** 开始下载。 */
        START_DOWNLOAD,

        /** 不下载：本地已有，直接用缓存。 */
        USE_CACHED,

        /** 不下载：等用户确认。 */
        WAIT_FOR_USER_CONFIRMATION,

        /** 不下载：计量网络 + 仅 Wi-Fi，等 Wi-Fi。 */
        WAIT_FOR_WIFI,

        /** 不下载：已有离线已缓存版本，用它继续。 */
        USE_CACHED_OFFLINE,
    }

    /**
     * 是否开始下载 rootfs。
     *
     * @param localPresent 本地是否已有可用的 rootfs。
     * @param networkMetered 当前网络是否计量（流量计费）。
     * @param wifiOnly 是否只允许在 Wi-Fi 下下载（用户设置）。
     * @param userConfirmed 用户是否明确确认过本次下载
     *   （点过下载按钮）；后台自动触发不算确认。
     */
    fun decide(
        localPresent: Boolean,
        networkMetered: Boolean,
        wifiOnly: Boolean,
        userConfirmed: Boolean,
    ): Decision {
        if (localPresent) return Decision.USE_CACHED
        if (!userConfirmed) return Decision.WAIT_FOR_USER_CONFIRMATION
        if (networkMetered && wifiOnly) return Decision.WAIT_FOR_WIFI
        return Decision.START_DOWNLOAD
    }

    /**
     * 下载或校验失败后的回退决定。
     *
     * @param hasCachedOfflineVersion 是否有之前缓存的离线版本
     *   （旧版 rootfs 文件还在本地）。有就用它继续，功能
     *   可能降级；没有就提示用户稍后重试，本次不下载。
     */
    fun decideAfterFailure(hasCachedOfflineVersion: Boolean): Decision =
        if (hasCachedOfflineVersion) {
            Decision.USE_CACHED_OFFLINE
        } else {
            Decision.WAIT_FOR_USER_CONFIRMATION
        }

    /**
     * 状态转移（纯函数：返回新状态，不改任何外部状态）。
     * 非法转移（例如 READY 时收到 DOWNLOAD_STARTED）返回
     * 原状态，不抛异常，调用方按原状态继续即可。
     */
    fun transition(state: State, event: Event): State = when (event) {
        Event.RESET -> State.NOT_PRESENT
        Event.LOCAL_FOUND -> State.READY
        Event.DOWNLOAD_STARTED -> when (state) {
            State.NOT_PRESENT, State.FAILED -> State.DOWNLOADING
            else -> state
        }
        Event.DOWNLOAD_SUCCEEDED -> when (state) {
            State.DOWNLOADING -> State.VERIFYING
            else -> state
        }
        Event.DOWNLOAD_FAILED -> when (state) {
            State.DOWNLOADING, State.VERIFYING -> State.FAILED
            else -> state
        }
        Event.VERIFY_SUCCEEDED -> when (state) {
            State.VERIFYING -> State.READY
            else -> state
        }
        Event.VERIFY_FAILED -> when (state) {
            State.VERIFYING -> State.FAILED
            else -> state
        }
    }

    /** 只有 READY 才能安装 / 使用 rootfs；校验失败绝不安装。 */
    fun canInstall(state: State): Boolean = state == State.READY

    /** 是否正处在下载或校验中（调用方可据此显示进度 / 禁止重复触发）。 */
    fun isBusy(state: State): Boolean =
        state == State.DOWNLOADING || state == State.VERIFYING
}
