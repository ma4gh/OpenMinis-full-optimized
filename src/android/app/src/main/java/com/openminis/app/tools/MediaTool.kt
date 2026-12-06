package com.openminis.app.tools

/**
 * 005 新 AI 工具：媒体查询（MediaTool）。
 *
 * 背景：agent 要能回答“最近拍了哪些照片”“找一下上周的视频”，
 * 需要查 MediaStore。Android 13+ 按媒体类型分权限
 * （READ_MEDIA_IMAGES / VIDEO / AUDIO），Android 10+ 还有分区存储，
 * 所以查询参数必须收敛、可审计，不能让模型拼任意 SQL。
 *
 * 规则：
 * - 本文件是纯逻辑：查询参数的归一化、limit 钳制、selection 与
 *   selectionArgs 的构造。不直接调 ContentResolver / MediaStore，
 *   不依赖 Android 框架，可 JVM 单元测试。
 * - limit 默认 100，上限 500：小于 1 按 1 算，大于 500 按 500 算。
 * - mime 类型白名单式过滤：只接受调用方传入的 mime 前缀
 *   （如 "image/"、"video/"、"audio/"）；空集表示不过滤类型。
 * - 时间范围：startMs / endMs 任一 <= 0 表示不设该端；两端都
 *   给且 startMs > endMs 时返回 Invalid，不自动调换（避免模型
 *   传错时间还悄悄查出结果）。
 * - 排序：默认按拍摄/添加时间倒序（最新在前）。
 * - buildSelectionArgs 只产出 "selection + 参数数组"，
 *   selection 里只放 "?" 占位符，值一律走参数，禁止字符串拼接。
 *
 * 风险：
 * - 返回给模型的只有 MediaItem 的元数据（uri、mime、文件名、
 *   大小、时间），不要把图片/视频二进制内容塞进上下文。
 * - 查询结果条数受 limit 钳制，但调用方仍要对返回做二次截断，
 *   防止一次工具调用带回几百条记录撑爆上下文。
 *
 * 未核实点（未编译、未对照 1.15 源码实测）：
 * - selection 里用的列名（mime_type、date_added）是 MediaStore
 *   的公开列名，但具体用 date_added 还是 DATE_TAKEN、单位是秒
 *   还是毫秒，未在真机验证；接入时以官方文档与目标 API 级别为准，
 *   必要时在适配层换算。
 * - 本文件未编译验证，见 005 README 的“验证方法”。
 */
object MediaTool {

    /** limit 默认值。 */
    const val DEFAULT_LIMIT = 100

    /** limit 上限。 */
    const val MAX_LIMIT = 500

    /** 一条媒体的元数据（ContentResolver 查出来后转成它）。 */
    data class MediaItem(
        val uri: String,
        val mimeType: String,
        val displayName: String,
        val sizeBytes: Long,
        val dateAddedMs: Long,
    )

    /** 媒体查询参数。limit 由 normalize 钳制，不在这里校验。 */
    data class MediaQuery(
        /** mime 前缀集合，如 setOf("image/", "video/")；空集不过滤。 */
        val mimeTypes: Set<String> = emptySet(),
        /** 起始时间（毫秒，<= 0 表示不设下限）。 */
        val startMs: Long = 0L,
        /** 结束时间（毫秒，<= 0 表示不设上限）。 */
        val endMs: Long = 0L,
        /** 返回条数，默认 100，上限 500。 */
        val limit: Int = DEFAULT_LIMIT,
        /** true 按时间倒序（最新在前），false 按时间正序。 */
        val sortDesc: Boolean = true,
    )

    /** 查询校验结果。 */
    sealed class QueryCheck {
        /** 校验通过，query 为归一化后的查询（limit 已钳制）。 */
        data class Ok(val query: MediaQuery) : QueryCheck()

        /** 校验失败，reason 说明原因。 */
        data class Invalid(val reason: String) : QueryCheck()
    }

    /**
     * 归一化并校验查询：limit 钳到 [1, MAX_LIMIT]；
     * 两端时间都给且 startMs > endMs 时判 Invalid。
     */
    fun normalize(query: MediaQuery): QueryCheck {
        if (query.startMs > 0 && query.endMs > 0 && query.startMs > query.endMs) {
            return QueryCheck.Invalid("startMs 大于 endMs，时间范围无效")
        }
        val limit = query.limit.coerceIn(1, MAX_LIMIT)
        return QueryCheck.Ok(query.copy(limit = limit))
    }

    /**
     * 构造 MediaStore 查询的 selection 与 selectionArgs。
     *
     * 只接受 normalize 通过的查询；调用方应先调 normalize。
     * 返回 Pair(selection, args)：selection 里只有 "?" 占位符，
     * 全部值都在 args 里，不做字符串拼接。
     */
    fun buildSelectionArgs(query: MediaQuery): Pair<String, Array<String>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.mimeTypes.isNotEmpty()) {
            val placeholders = query.mimeTypes.joinToString(", ") { "?" }
            clauses += "mime_type IN ($placeholders)"
            args += query.mimeTypes
        }
        if (query.startMs > 0) {
            clauses += "date_added >= ?"
            args += query.startMs.toString()
        }
        if (query.endMs > 0) {
            clauses += "date_added <= ?"
            args += query.endMs.toString()
        }
        val selection = if (clauses.isEmpty()) "" else clauses.joinToString(" AND ")
        return selection to args.toTypedArray()
    }

    /**
     * 排序子句：按 date_added 倒序或正序，LIMIT 写进子句里，让 MediaStore
     * 在游标层就截断——之前是全表扫出来再由调用方 takeLimit，库一大就
     * 一次扫几万行。[takeLimit] 仍保留作二次截断（防御层）。
     */
    fun sortOrder(query: MediaQuery): String {
        val dir = if (query.sortDesc) "date_added DESC" else "date_added ASC"
        return "$dir LIMIT ${query.limit.coerceIn(1, MAX_LIMIT)}"
    }

    /** 按时间倒序排结果（调用方拿到 Cursor 转成的列表后用）。 */
    fun sortItems(items: List<MediaItem>, sortDesc: Boolean = true): List<MediaItem> =
        if (sortDesc) items.sortedByDescending { it.dateAddedMs }
        else items.sortedBy { it.dateAddedMs }

    /** 截断结果到 limit 条（防御性二次截断）。 */
    fun takeLimit(items: List<MediaItem>, limit: Int): List<MediaItem> =
        items.take(limit.coerceIn(1, MAX_LIMIT))
}
