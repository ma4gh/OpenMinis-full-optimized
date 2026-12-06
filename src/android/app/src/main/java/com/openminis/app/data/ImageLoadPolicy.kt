package com.openminis.app.data

/**
 * 图片加载策略（007，包体积 / 流畅度 P1-1）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Android 框架、
 * 不直接调用 Coil API，可在 JVM 单元测试里直接跑。
 *
 * 背景（已核实结论，不要推翻）：
 * - Coil 缓存上限已由 004 加，本文件不重复做缓存。
 * - 本文件补的是“加载时按需取图”：列表里的小图不要按原图
 *   解码、滚动时不要抢解码线程、单张超大图不要一次吃掉
 *   几十 MB 内存。
 *
 * 规则：
 * - 缩略图按显示宽度分档（[ThumbnailSize]）：显示宽度
 *   ≤ 256 px 取小图（目标边长 256），≤ 720 px 取中图
 *   （目标边长 512），更大才取原图。分档点是经验值，
 *   不是实测最优值，见“未核实点”。
 * - 列表滚动时暂停解码：由调用方把滚动状态传进来
 *   （[shouldPauseDecoding]），本文件只做判断，不监听
 *   RecyclerView / LazyList；暂停 / 恢复的动作走
 *   [ImageLoadController] 接口注入，调用方再去调 Coil。
 * - 单图内存上限：默认单张解码后位图不超过 16 MiB
 *   （[DEFAULT_MAX_IMAGE_BYTES]），超了先算
 *   [downsampleFactorToFit] 再加载，不要先解码再判断。
 *
 * 风险：
 * - 目标边长只是“建议取图尺寸”，最终以 Coil 的 size()
 *   参数为准；如果图片源本身只有原图可取，分档不会
 *   减少网络流量，只减少解码内存。
 * - 滚动暂停若恢复不及时，停下后图片会晚一拍出现；
 *   调用方必须在滚动停止时调 [ImageLoadController.resumeDecoding]。
 *
 * 未核实点：
 * - 分档阈值（256 / 720）和单图上限（16 MiB）未在
 *   OpenMinis 真机上实测，未验证对列表帧率的实际收益，
 *   不要写死百分比收益。
 * - 未核实上游图片源是否支持按尺寸取图（服务端裁剪 /
 *   查询参数）；若不支持，本策略只省解码内存，不省流量。
 */
object ImageLoadPolicy {

    /** 小图目标边长（px）。 */
    const val SMALL_TARGET_PX = 256

    /** 中图目标边长（px）。 */
    const val MEDIUM_TARGET_PX = 512

    /** 小档上限：显示宽度 ≤ 该值取小图。 */
    const val SMALL_MAX_DISPLAY_PX = 256

    /** 中档上限：显示宽度 ≤ 该值取中图，超过取原图。 */
    const val MEDIUM_MAX_DISPLAY_PX = 720

    /** 单张解码位图默认上限 16 MiB。 */
    const val DEFAULT_MAX_IMAGE_BYTES = 16L * 1024L * 1024L

    /** 默认每像素 4 字节（ARGB_8888）。 */
    const val DEFAULT_BYTES_PER_PIXEL = 4

    /** 判定滚动速度超过该值（px/s）即暂停解码。 */
    const val FAST_SCROLL_VELOCITY_PX_PER_SEC = 2_000f

    enum class ThumbnailSize {
        /** 取小图，目标边长 [SMALL_TARGET_PX]。 */
        SMALL,

        /** 取中图，目标边长 [MEDIUM_TARGET_PX]。 */
        MEDIUM,

        /** 取原图，不指定尺寸。 */
        FULL,
    }

    /**
     * 按显示宽度分档。
     *
     * @param displayWidthPx 图片在界面上的显示宽度（px，含 density
     *   换算后的像素值，不是 dp）。≤ 0 时按 [ThumbnailSize.SMALL]
     *   处理，避免无意义地取原图。
     */
    fun decideThumbnailSize(displayWidthPx: Int): ThumbnailSize = when {
        displayWidthPx <= SMALL_MAX_DISPLAY_PX -> ThumbnailSize.SMALL
        displayWidthPx <= MEDIUM_MAX_DISPLAY_PX -> ThumbnailSize.MEDIUM
        else -> ThumbnailSize.FULL
    }

    /** 该档对应的目标边长；原图返回 null（不指定尺寸）。 */
    fun targetPx(size: ThumbnailSize): Int? = when (size) {
        ThumbnailSize.SMALL -> SMALL_TARGET_PX
        ThumbnailSize.MEDIUM -> MEDIUM_TARGET_PX
        ThumbnailSize.FULL -> null
    }

    /**
     * 列表是否在滚动且应暂停解码。
     *
     * @param isScrolling 列表当前是否在滚动中。
     * @param velocityPxPerSec 滚动速度绝对值（px/s），不知道就传 0。
     *   慢速滚动不暂停，只在快速滚动时暂停，避免轻微滑动
     *   也反复暂停 / 恢复。
     */
    fun shouldPauseDecoding(isScrolling: Boolean, velocityPxPerSec: Float = 0f): Boolean =
        isScrolling && velocityPxPerSec >= FAST_SCROLL_VELOCITY_PX_PER_SEC

    /**
     * 暂停 / 恢复解码的动作接口，由调用方实现后注入。
     * 实现里再调 Coil（例如 ImageLoader 的暂停 / 恢复），
     * 不要在这里直接引用 Coil。
     */
    interface ImageLoadController {
        fun pauseDecoding()
        fun resumeDecoding()
    }

    /** 按滚动状态调用一次控制器：该停就停，该恢复就恢复。 */
    fun applyScrollState(
        controller: ImageLoadController,
        isScrolling: Boolean,
        velocityPxPerSec: Float = 0f,
    ) {
        if (shouldPauseDecoding(isScrolling, velocityPxPerSec)) {
            controller.pauseDecoding()
        } else {
            controller.resumeDecoding()
        }
    }

    /** 一张宽高为 width × height 的位图约占多少字节。 */
    fun memoryBytes(
        width: Int,
        height: Int,
        bytesPerPixel: Int = DEFAULT_BYTES_PER_PIXEL,
    ): Long {
        if (width <= 0 || height <= 0 || bytesPerPixel <= 0) return 0L
        return width.toLong() * height.toLong() * bytesPerPixel.toLong()
    }

    /** 该尺寸是否超过单图内存上限。 */
    fun exceedsCap(
        width: Int,
        height: Int,
        maxBytes: Long = DEFAULT_MAX_IMAGE_BYTES,
        bytesPerPixel: Int = DEFAULT_BYTES_PER_PIXEL,
    ): Boolean = memoryBytes(width, height, bytesPerPixel) > maxBytes

    /**
     * 为把图片压进内存上限，需要的下采样倍数（2 的幂：1 / 2 / 4 / 8 …）。
     * 1 表示不用下采样。只算倍数，不做实际解码。
     */
    fun downsampleFactorToFit(
        width: Int,
        height: Int,
        maxBytes: Long = DEFAULT_MAX_IMAGE_BYTES,
        bytesPerPixel: Int = DEFAULT_BYTES_PER_PIXEL,
    ): Int {
        val bytes = memoryBytes(width, height, bytesPerPixel)
        if (bytes <= maxBytes || bytes <= 0L || maxBytes <= 0L) return 1
        // 面积按倍数的平方缩小，倍数取 2 的幂并向上取整。
        var factor = 1
        while (bytes / (factor.toLong() * factor.toLong()) > maxBytes) {
            factor *= 2
        }
        return factor
    }
}
