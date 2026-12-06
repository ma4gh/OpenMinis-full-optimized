package com.openminis.app.ui.chat

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection

/**
 * [P0-1 续拆] 滚动跟随共享状态 holder。
 *
 * ChatScreen 顶层原来散落着十几个滚动相关声明（listState / isNearBottom /
 * userScrolledAway / flatRowIndexByKey / tracedScrollToItem …），列表和
 * composer 都要读/写其中一部分。集中到这里后，两个子 composable 各取一个
 * [ChatScrollState] 参数即可，不用各传十几个。
 *
 * holder 本身在 ChatScreen 里每重组新建（不 remember）：它只持有稳定的
 * State 对象与当前重组的 lambda，状态本体仍由 ChatScreen 顶层的 remember
 * 拥有，所以不存在 stale 捕获；`var x by holderState` 的写法让子 composable
 * 内的读写与顶层完全等价。
 */
internal class ChatScrollState(
    /** ViewModel 持有、跨导航存活的 LazyListState。 */
    val listState: LazyListState,
    /** 是否视觉上在底部（derivedStateOf，读 .value）。 */
    val isNearBottom: State<Boolean>,
    /** 内容是否超出视口（derivedStateOf，读 .value）。 */
    val contentOverflows: State<Boolean>,
    /** 用户是否主动滚离底部；发送 / FAB / 手势都会改它。 */
    val userScrolledAway: MutableState<Boolean>,
    /** 上按钮 turn-walk 上次落点，拖动 / 跳底 / 新消息时清零。 */
    val lastJumpedUserId: MutableState<String?>,
    /** 扁平行 key → 行号，flatten 协程发布，turn-walk 查表用。 */
    val flatRowIndexByKey: MutableState<Map<String, Int>>,
    /** 最近一次拖动结束或搜索跳转的时间戳（跟随优雅窗口用）。 */
    val lastInterruptMs: MutableState<Long>,
    /** 最近一次用户消息追加的时间戳（发送优雅窗口用，只读）。 */
    val lastUserAppendMs: State<Long>,
    /** 逐 index 观测到的行高缓存（流式 glide 估算距离用）。 */
    val itemSizeByIndex: SnapshotStateMap<Int, Int>,
    /** 观测行高的均值（derivedStateOf，读 .value）。 */
    val avgItemSize: State<Int>,
    /** 读锚：锚行变高 / 键盘改尺寸时保持读者视口不动。 */
    val readingAnchor: ReadingAnchor,
    /** 折叠行展开/收起时的锚点保持器。 */
    val toggleAnchor: ChatToggleAnchor,
    /** 嵌套滚动连接：子滚动器边缘拖动也要算用户手势。 */
    val childScrollWatch: NestedScrollConnection,
    /** 带来源打点的 scrollToItem（静默，仅供排障时开启）。 */
    val tracedScrollToItem: suspend (source: String, idx: Int, off: Int) -> Unit,
)
