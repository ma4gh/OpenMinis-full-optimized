package com.openminis.app.data

/**
 * Room 分页与索引 DDL（007，包体积 / 流畅度 P1-2）。
 *
 * 新增文件，不改任何已有文件。纯逻辑，不依赖 Room / Android
 * 框架，可在 JVM 单元测试里直接跑。
 *
 * 背景：
 * - 长列表（消息、会话、文件）若一次全量查出来再在内存里
 *   切片，首屏慢、内存峰值高。分页是把“一次查全表”改成
 *   “每次只查一页”。
 * - 时间倒序列表若没有按时间列的索引，每次翻页都要全表
 *   排序，数据量越大越慢。
 *
 * 规则：
 * - 默认每页 50 条（[DEFAULT_PAGE_SIZE]），上限 200 条
 *   （[MAX_PAGE_SIZE]）；调用方要的页大小超出范围时按
 *   边界收敛，不抛异常（[normalizePageSize]）。
 * - 页号从 0 开始，offset = page × pageSize，用 Long 算，
 *   避免大页号时 Int 溢出；页号为负按 0 处理。
 * - 按时间倒序用游标（[TimeCursor]）：下一页从
 *   “上一页最后一条的时间戳 + id”往后取，不要用
 *   offset 深翻页（offset 越大越慢）；offset 只留给
 *   不需要游标的简单场景。
 * - 索引 DDL 只生成 SQL 字符串（[createIndexSql]），
 *   表名 / 列名全部由调用方传入，本文件不猜任何 Room
 *   实体表名；生成的 SQL 要放在 Room 迁移（Migration）
 *   里执行，不要直接改数据库文件。
 *
 * 风险：
 * - 标识符（表名 / 列名 / 索引名）只允许字母、数字、下划线
 *   且首字符不能是数字，不合规直接抛 IllegalArgumentException，
 *   防止调用方把用户输入拼进 DDL。
 * - 索引不是越多越好：每个索引都会让写入变慢、数据库变大；
 *   只给真正用于排序 / 过滤的列建索引。
 *
 * 未核实点：
 * - 未核实 OpenMinis 现有 Room 实体表名、列名和已有索引，
 *   未核实哪张表最需要加索引；调用方必须先查实体定义
 *   再决定表名 / 列名，不要照抄示例。
 * - 默认页大小 50 未在真机长列表上实测，未验证首屏收益，
 *   不要写死百分比收益。
 */
object RoomPaging {

    /** 默认每页条数。 */
    const val DEFAULT_PAGE_SIZE = 50

    /** 每页条数上限，超过按 200 收敛。 */
    const val MAX_PAGE_SIZE = 200

    /** 每页条数下限，至少 1 条。 */
    const val MIN_PAGE_SIZE = 1

    /**
     * 把调用方要的页大小收敛到 [MIN_PAGE_SIZE]..[MAX_PAGE_SIZE]。
     * ≤ 0（未指定）按默认 50 处理。
     */
    fun normalizePageSize(requested: Int): Int = when {
        requested <= 0 -> DEFAULT_PAGE_SIZE
        requested > MAX_PAGE_SIZE -> MAX_PAGE_SIZE
        else -> requested
    }

    /**
     * 第 [page] 页（从 0 开始）的 offset。
     * 页号为负按 0 处理；用 Long 计算，避免大页号溢出。
     */
    fun offset(page: Int, pageSize: Int): Long {
        val safePage = if (page < 0) 0 else page
        return safePage.toLong() * normalizePageSize(pageSize).toLong()
    }

    /** 该页实际查了多少条之后还有下一页。 */
    fun hasMore(loadedCount: Int, pageSize: Int): Boolean =
        loadedCount >= normalizePageSize(pageSize)

    /**
     * 按时间倒序的游标：上一页最后一条的时间戳 + id。
     * id 用于时间戳相同（同一毫秒多条）时做决胜，避免
     * 翻页丢条或重复。id 可为空（表没有稳定 id 时），
     * 但时间戳相同时翻页可能重复，调用方要去重。
     */
    data class TimeCursor(
        val lastSeenTimestampMs: Long,
        val lastSeenId: String? = null,
    )

    /** 从上一页最后一条生成下一页游标；上一页为空返回 null（没有下一页）。 */
    fun nextCursor(lastTimestampMs: Long?, lastId: String? = null): TimeCursor? {
        if (lastTimestampMs == null) return null
        return TimeCursor(lastTimestampMs, lastId)
    }

    private val IDENTIFIER_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    /** 校验表名 / 列名 / 索引名，不合规抛 IllegalArgumentException。 */
    fun requireValidIdentifier(name: String, what: String = "identifier") {
        require(IDENTIFIER_REGEX.matches(name)) {
            "$what must match [A-Za-z_][A-Za-z0-9_]*, got: $name"
        }
    }

    /**
     * 生成一条 CREATE INDEX 语句（只返回 SQL，不执行）。
     *
     * @param tableName 调用方传入的真实表名（查 Room 实体定义）。
     * @param columns 索引列，顺序即索引内顺序；时间倒序场景
     *   第一列通常是时间戳列。
     * @param indexName 不传时按 `idx_<表>_<列1>[_<列2>…]` 生成。
     * @param unique 是否唯一索引（默认 false，不要乱用唯一索引）。
     * @param ifNotExists 默认带 IF NOT EXISTS，迁移重复跑也不报错。
     */
    fun createIndexSql(
        tableName: String,
        columns: List<String>,
        indexName: String? = null,
        unique: Boolean = false,
        ifNotExists: Boolean = true,
    ): String {
        requireValidIdentifier(tableName, "tableName")
        require(columns.isNotEmpty()) { "columns must not be empty" }
        columns.forEach { requireValidIdentifier(it, "column") }
        val name = indexName ?: ("idx_" + tableName + "_" + columns.joinToString("_"))
        requireValidIdentifier(name, "indexName")
        val uniquePart = if (unique) "UNIQUE " else ""
        val existsPart = if (ifNotExists) "IF NOT EXISTS " else ""
        return "CREATE ${uniquePart}INDEX $existsPart$name ON $tableName (${columns.joinToString(", ")});"
    }

    /**
     * 生成一条按时间戳倒序的索引 DDL：第一列时间戳列，
     * 可选第二列 id 列（时间戳相同时的决胜列）。
     * 列名全部由调用方传入，本文件不猜列名。
     */
    fun timestampDescIndexSql(
        tableName: String,
        timestampColumn: String,
        idColumn: String? = null,
        indexName: String? = null,
    ): String {
        val columns = if (idColumn != null) {
            listOf(timestampColumn, idColumn)
        } else {
            listOf(timestampColumn)
        }
        return createIndexSql(tableName, columns, indexName)
    }

    /** 生成一条 DROP INDEX 语句（只返回 SQL，不执行）。 */
    fun dropIndexSql(indexName: String): String {
        requireValidIdentifier(indexName, "indexName")
        return "DROP INDEX IF EXISTS $indexName;"
    }
}
