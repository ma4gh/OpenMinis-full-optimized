package com.openminis.app.ui.chat

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.automirrored.filled.Article
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AppShortcut
import androidx.compose.material.icons.filled.ArrowCircleUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ripple
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Switch
import com.openminis.app.ui.settings.SettingsSwitch
import com.openminis.app.BuildConfig
import com.openminis.app.R
import com.openminis.app.data.FileMentionIndex
import com.openminis.app.logging.AppLogger
import com.openminis.app.ui.components.MinisAlertDialog
import com.openminis.app.ui.components.MinisMenu
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Delete
import com.openminis.app.ui.components.MinisIcons
import com.openminis.app.ui.components.MenuItemIcon
import com.openminis.app.ui.components.MinisMenuDivider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.openminis.app.offload.OffloadPermissionManager
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import com.openminis.app.data.model.LLMModel
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.model.ModelGroup
import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.data.model.ProviderType
import com.openminis.app.data.model.RoutingStrategy
import com.openminis.app.data.model.ThinkingLevel
import com.openminis.app.agent.jobs.AgentJobRegistry
import com.openminis.app.data.repository.ChatRepository
import com.openminis.app.data.repository.MemoryRepository
import com.openminis.app.data.repository.ProviderRepository
import com.openminis.app.ui.browser.BrowserSheet
import com.openminis.app.ui.theme.ChatColors
import com.openminis.app.ui.components.MinisTextButton
import com.openminis.app.ui.components.safeLaunchPicker

/**
 * [P0-1 续拆] 消息列表本体：从 ChatScreen() 的 Scaffold 内容区整块搬出。
 *
 * 原来 1943 行（Box(weight 1f) + LazyColumn + 悬浮工具条 + 两个 FAB +
 * 工具详情 sheet）都在 ChatScreen() 顶层作用域重组；现在它们在
 * ChatMessageList 里自收状态（revealedUsageIds / streamingById /
 * selectedToolDetailId 等本来就在列表 Box 内收集，搬后仍在函数内收集），
 * 列表的重组不再经过 ChatScreen() 本体。
 *
 * 参数说明：scroll 是滚动共享 holder（14 项）；viewModel / sessionId /
 * messages / isStreaming / inputText 是顶层已收集的值；chatSearch /
 * toolFold / voiceScreenItems 是顶层持有的控制器；inputFocusRequester /
 * toolPreviewEnabled / chatPaneWidthPx 是顶层状态；其余 8 个是回调
 * （onDeleteFromHere / onCompactAbove / onOpenRetrySheet 只传 setter，
 * 不传 MutableState 本体）。
 *
 * 对照：JankDiag 的 newestRecompose/s（流式时最新行每秒重组数）在同一
 * 会话、同一模型上对比 logcat；列表只应在消息 / 流式状态变化时重组。
 */
@Composable
internal fun ChatMessageList(
    modifier: Modifier,
    scroll: ChatScrollState,
    viewModel: ChatViewModel,
    sessionId: String,
    messages: List<ChatMessage>,
    isStreaming: Boolean,
    inputText: String,
    chatSearch: com.openminis.app.ui.chat.search.ChatSearchController,
    toolFold: ToolFoldController,
    inputFocusRequester: FocusRequester,
    toolPreviewEnabled: Boolean,
    voiceScreenItems: VoiceScreenItemsHolder,
    chatPaneWidthPx: Int,
    onOpenTerminalWithCommand: (String) -> Unit,
    onOpenAgentTranscript: (String) -> Unit,
    onPreviewAttachment: (com.openminis.app.ui.sandbox.FileItem) -> Unit,
    onEditProviderClick: (String) -> Unit,
    openSharePicker: (String?) -> Unit,
    onDeleteFromHere: (String) -> Unit,
    onCompactAbove: (String) -> Unit,
    onOpenRetrySheet: () -> Unit,
    scrollToPreviousUserTurn: suspend () -> Unit,
) {
    // [P0-1 续拆] 别名：与 ChatScreen 顶层同名，指向 holder/参数里的同一份
    // State 对象，所以下面搬入的本体一字不用改（读写语义与搬前完全等价）。
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val listState = scroll.listState
    val isNearBottom = scroll.isNearBottom
    val contentOverflows = scroll.contentOverflows
    var userScrolledAway by scroll.userScrolledAway
    var lastJumpedUserId by scroll.lastJumpedUserId
    val flatRowIndexByKey = scroll.flatRowIndexByKey
    var lastInterruptMs by scroll.lastInterruptMs
    val lastUserAppendMs by scroll.lastUserAppendMs
    val itemSizeByIndex = scroll.itemSizeByIndex
    val avgItemSize = scroll.avgItemSize
    val readingAnchor = scroll.readingAnchor
    val toggleAnchor = scroll.toggleAnchor
    val childScrollWatch = scroll.childScrollWatch
    val tracedScrollToItem = scroll.tracedScrollToItem
    Box(modifier = modifier) {
                // [P0-1 拆分] 列表自收：只触发 Scaffold 内容区重组，不触发顶栏。
                // [T-android-usage-capsule-style] Which replies currently show their usage
                // capsule. Empty by default — it is revealed by tapping the reply's tail.
                val revealedUsageIds by viewModel.revealedUsageIds.collectAsState()
                val hasOlderMessages by viewModel.hasOlderMessages.collectAsState()
                val canResume by viewModel.canResume.collectAsState()
                // [T-android-compact-progress] null when no compaction is running.
                val compactProgress by viewModel.compactProgress.collectAsState()
                val error by viewModel.error.collectAsState()
                var toolBarHeightPx by remember { mutableStateOf(0) }
                // [T-p2-agent-callback] Synthetic delegate block behind a tapped
                // callback card; hosted at this stable scope so the sheet survives
                // LazyColumn item disposal.
                var callbackDetailBlock by remember { mutableStateOf<AssistantBlock?>(null) }
                val density = LocalDensity.current
                val toolBarHeightDp = with(density) { toolBarHeightPx.toDp() }
                // T166 / T170 / T173: bottomReserve must clear the visible
                // top of the floating tool-status overlay. Layout primitives
                // come from FloatingToolStatusBar:
                //   - status bar height = 38 dp
                //   - thumbnail floats over the bar with overhang = 27 dp
                //   - thumbnail TOP = bar top - overhang = 65 dp above the
                //     input bar's upper edge (which is also the LazyColumn
                //     bottom edge under reverseLayout).
                //
                // `onGloballyPositioned` on the wrapper Box reports ~98 dp
                // because it includes wrapper padding(bottom=6) + horizontal
                // padding insets + shadow allowance — none of which are
                // *visually occluding* the LazyColumn. Using the measured
                // value + 8 dp left a ~25 dp gap above the thumbnail (red
                // box in the user's report).
                //
                // Pin to the visual constant: thumbnail height (65 dp) + a
                // visual buffer (18 dp) so the latest row's bottom has clear
                // breathing room above the thumbnail top.
                //
                // T174: an earlier version gated reserve on `toolBarHeightPx
                // > 0`, but `onGloballyPositioned` fires asynchronously after
                // the first floating-bar layout pass; for one frame after
                // toolBlocks appeared the reserve evaluated the small
                // default (28 dp) and the just-arrived user bubble landed
                // beneath the bar. Logcat showed the inverse glitch too:
                // `toolBarHeightPx=258 toolBarHeightDp=0 reserve=28` — the
                // px state and the dp/reserve values come from different
                // recomposition snapshots. Drive the reserve directly off
                // the same predicate used for *whether* the floating bar is
                // emitted (`hasFloatingTools` below) so reserve and bar
                // visibility flip on the same frame.
                // [T-android-chat-cannot-scroll-bottom-many-tools]
                // Bug (user report): with 7+ tools the user couldn't scroll the
                // last messages above the floating tool status bar.
                //
                // Asymmetry between the bar's render condition and its
                // bottomReserve gate: [lastToolBlocks] (drives whether to
                // mount FloatingToolStatusBar) merges `messages` with the
                // streaming-side-channel `streamingById`, so during a live
                // turn the in-flight tool's toolStatus shows up there →
                // bar renders. [hasFloatingTools] (drives bottomReserve)
                // only read `messages`, which the streaming architecture
                // intentionally leaves stable during a turn — so the
                // in-flight tool is invisible to this predicate → reserve
                // collapsed to 20dp while a 65dp+6dp floating bar covered
                // the bottom of the LazyColumn. The new arrivals (status
                // pill, "Minis is thinking" indicator, inline retry banner) landed
                // behind the bar with no way to scroll them into view.
                //
                // Fix: also subscribe to streamingById so the predicate
                // matches the bar's actual mount condition. The bar's
                // mount uses `lastToolBlocks.isNotEmpty()` over the merged
                // view; we mirror that semantically by checking the same
                // filter on both sources.
                // [T-android-session-entering-dots] Entering a session whose
                // rows are not loaded yet showed an empty chat area until the
                // whole history snapped in. Like iOS (AIChatView
                // SessionLoadingCard), a centred "…" stands in, fading out as
                // the list fades in. Only on entry: a reload with rows on
                // screen never shows it.
                val sessionLoadedForDots by viewModel.sessionLoadedState.collectAsState()
                val enteringSession = showSessionEnteringIndicator(
                    isDraft = viewModel.isDraftSession,
                    sessionLoaded = sessionLoadedForDots,
                    messagesEmpty = messages.isEmpty(),
                    safeMode = com.openminis.app.crash.CrashFrequencyDetector.isSafeMode(),
                )
                // Starts at its first target, so a session whose rows are
                // already in memory draws at full opacity with no fade.
                val listEntryAlpha by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (enteringSession) 0f else 1f,
                    // [P0-1 减动效] 系统关了动画就 0ms 直接到位，不淡入。
                    animationSpec = tween(if (animationsDisabled(context)) 0 else SessionEnteringDots.EXIT_MS),
                    label = "listEntryAlpha",
                )
                val streamingById by viewModel.streamingById.collectAsState()
                val hasFloatingTools = remember(messages, streamingById) {
                    val merged = if (streamingById.isEmpty()) messages
                                 else mergeStreamingOverlay(messages, streamingById)
                    // [T-android-toolbar-reserve-compaction] The bar's own
                    // predicate, compaction cut included.
                    hasFloatingToolBarBlocks(merged)
                }
                // Halve the breathing room above the input bar in both
                // states — felt too sparse before. The thumbnail's 65dp
                // physical height is preserved (it has to clear the
                // floating overlay).
                //
                // T245: buffer raised 9dp → 14dp so the gap between the
                // last LazyColumn tool row and the floating thumbnail's
                // top reads at least as loose as the inter-tool spacing
                // (each ToolCallPill carries padding(vertical = 3.dp) +
                // LazyColumn spacedBy(2.dp) = ~8dp inter-tool gap; the
                // 9dp buffer combined with the floating bar's internal
                // overhang was visually tighter than 8dp). 14dp also
                // matches the no-tool branch — single visual constant
                // for "row-bottom → bottom chrome" breathing room.
                // [T-bottom-occluded 0a6d3c92] No-tools branch bumped from
                // 14dp → 20dp to give the last message bubble a comfortable
                // gap above the composer's top edge. With 14dp the trailing
                // line sat too close to the composer shadow / rounded edge
                // (user reported "the bottom of the text is slightly clipped"). The floating-tools branch
                // already reserves visualOverlayHeight (65dp) + buffer and
                // was not part of the report; keep its +14 buffer.
                // [T-android-toolbar-gap] Measured from what is actually
                // drawn: the thumbnail's top with Tool preview ON, the bar's
                // own top with it OFF. Pinning to the 65dp thumbnail in both
                // states left a 27dp-larger gap above a preview-less bar.
                // The gap above the overlay's visible top is the same 8dp
                // either way (ON: 6 + 65 + 8 = 79dp, the reserve it always
                // had). It reads the same state the bar's LocalToolPreviewEnabled
                // is fed from, so the reserve and the bar change in the same
                // frame; a toggle
                // re-pins through LaunchedEffect(bottomReserve) below.
                val bottomReserve =
                    if (hasFloatingTools) {
                        FloatingToolBarMetrics.visibleTop(toolPreviewEnabled) + FloatingToolBarMetrics.ROW_GAP
                    } else 20.dp
                // [T-android-reserve-anchor] The reserve is the reversed list's
                // bottom contentPadding, which sits BEFORE every item: when it
                // grows (the floating tool bar appears with a turn's first
                // tool call) every visible row moves up by the difference.
                // Following users are re-pinned below; a user who scrolled up
                // to read history got shifted ~59dp with nothing to undo it.
                // Offset the change in the same pass (requestScrollToItem
                // applies at the next measure, so no frame shows the shift).
                // Read without observation: this composable must not
                // recompose on every scroll tick.
                val reservePx = with(LocalDensity.current) { bottomReserve.roundToPx() }
                val lastReservePx = remember(sessionId) { intArrayOf(-1) }
                if (lastReservePx[0] >= 0 && reservePx != lastReservePx[0]) {
                    val delta = reservePx - lastReservePx[0]
                    androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
                        if (userScrolledAway && !isNearBottom.value) {
                            listState.requestScrollToItem(
                                listState.firstVisibleItemIndex,
                                (listState.firstVisibleItemScrollOffset + delta).coerceAtLeast(0),
                            )
                        }
                    }
                }
                lastReservePx[0] = reservePx
                // T174: when bottomReserve changes (toolbar appearing /
                // disappearing or thumbnail height shift), re-pin to bottom
                // if we are currently following. Without this, the new
                // contentPadding is honoured for layout but reverseLayout
                // won't actively scroll the list — items can wind up below
                // the viewport's new bottom edge until the next streaming
                // delta triggers a follow. iOS does the same in V3:54-68
                // when contentInset.bottom changes.
                LaunchedEffect(bottomReserve) {
                    // [T-android-send-no-autoscroll-behind-preview] Send-grace
                    // bypass: within SEND_FOLLOW_GRACE_MS of a user message
                    // append the isNearBottom gate is waived — the user JUST
                    // sent (userScrolledAway was explicitly reset), but the
                    // freshly-inserted user/thinking rows leave the live
                    // anchor transiently "not at bottom", which used to skip
                    // this pin and strand the new rows behind the floating
                    // tool bar when the reserve grew. All gates stay in force
                    // outside the grace window, so the C2 stream-end
                    // protections are untouched (a stream end is never
                    // within 2s of the user's send).
                    val sinceSendMs = System.currentTimeMillis() - lastUserAppendMs
                    val sendGrace = lastUserAppendMs > 0L && sinceSendMs in 0..SEND_FOLLOW_GRACE_MS
                    if (!userScrolledAway && (isNearBottom.value || sendGrace)) {
                        val reason = if (!isNearBottom.value) "send-grace" else "near-bottom"
                        tracedScrollToItem("reserve-change/$reason", 0, 0)
                    }
                }
                // T120: removed three streaming-time LaunchedEffects that
                // each called scrollToItem(0) on every chunk:
                //   - LE(bottomReserve): toolbar resize re-snap
                //   - LE(lastToolCount): per-tool-pill follow
                //   - LE(lastAwaiting):  thinking-indicator follow
                // They fired several times per second during streaming and
                // turned every layout pass into a scroll command, fighting
                // reverseLayout's native bottom-anchor behavior. With
                // reverseLayout=true Compose already keeps the visual
                // bottom pinned when the list is at offset 0; if the user
                // scrolled away, the JumpToBottom FAB is the explicit
                // affordance to return.

                // Flatten each message into multiple LazyColumn items so that older blocks
                // (text / tool pills / thinking) are frozen LazyList items while only the
                // last streaming block changes height. This keeps scroll-hovering stable:
                // LazyListState anchors on a stable item key + pixel offset, and inserting
                // or growing the trailing item never disturbs earlier items.
                //
                // T94: long sessions (hundreds of messages, deep tool chains) made the
                // flatten step expensive enough to stall composition on the main thread —
                // every streaming token recomposed the parent and re-ran the O(N · blocks)
                // walk inside `remember`, producing visible jank and ANRs on slower
                // devices. Run the flatten on Dispatchers.Default and publish the result
                // through a snapshot-state field so the LazyColumn renders the previous
                // frame's list while the next one computes. Keyed on `sessionId` so a
                // chat-switch resets the cache; LaunchedEffect(messages) reruns the
                // computation on every new emission.
                var flatItems by remember(sessionId) {
                    mutableStateOf<List<FlatChatItem>>(emptyList())
                }
                // [T-android-stream-grow-reveal] Spots live-reply rows that
                // appear while following; see the flatten pass below.
                val growRevealTracker = remember(sessionId) { StreamGrowRevealTracker() }
                SideEffect { voiceScreenItems.items = flatItems }
                // [T-android-coldload-offmain-parse] Composition-snapshot
                // prewarmer (captures the markdown palette) used by the
                // flatten effect below to warm the parse caches for the
                // viewport-candidate fragments off-main.
                val prewarmMarkdown = rememberMarkdownPrewarmer()
                // [T-android-jank-diag-logging] Cold-open one-line summary
                // state: emitted ONCE per session open at the first
                // firstItem.placed; prewarmMs is filled by the parallel
                // prewarm when (if) it has finished by then, else -1.
                var lastColdPrewarmMs by remember(sessionId) { mutableStateOf(-1L) }
                var coldOpenSummaryEmitted by remember(sessionId) { mutableStateOf(false) }
                val screenMountAtMs = remember(sessionId) { System.currentTimeMillis() }
                // [T-android-row-keys-stable] Messages seen live on this
                // screen keep one row per paragraph for good, so a reply's
                // row keys never change under a reader (see
                // LiveMessageTracker). Outlives the messages-keyed effect.
                val liveMessageTracker = remember(sessionId) { LiveMessageTracker() }
                // T-streaming-side-channel: messages-level changes (new
                // message, retry, etc.) AND streamingById deltas both feed
                // buildFlatChatItems, but we subscribe to streamingById
                // INSIDE LaunchedEffect (not at top-level) so per-token
                // emissions don't recompose the surrounding ChatScreen
                // scope. The flatten still runs per token (cheap-ish; ran
                // before too), but the rebuild stays off the main UI
                // composable's invalidation list.
                LaunchedEffect(messages, sessionId) {
                    // [T-android-stream-pipeline-incremental] Frozen/live split.
                    //
                    // `messages` is CONSTANT within this effect (the effect is
                    // keyed on it and the streaming turn writes high-frequency
                    // fields into the streamingById side-channel, never the
                    // canonical list). So the rows for every message BEFORE the
                    // first streamed one (= the frozen prefix) can be computed
                    // ONCE per effect lifetime and reused by reference on every
                    // tick. Per tick we only rebuild the live suffix (usually a
                    // single message). Pre-split, every 80ms tick re-flattened
                    // ALL messages (1146 rows on the ANR-loop session), re-ran
                    // splitMarkdownIntoBlockTexts over every frozen message,
                    // and allocated the whole row set fresh — the 130–180MB/s
                    // GC storm and the 100s builds in minis-2026-06-10.log.
                    //
                    // Row-for-row equivalence with the old full build holds by
                    // construction: buildFlatChatItems' neighbor lookbacks
                    // (precededByUser / isResumeContinuation) only ever read
                    // EARLIER messages, the live suffix is built against the
                    // full merged list with fromIndex (lookbacks cross the
                    // boundary), and dedupe continuity is preserved via
                    // seedKeys. Frozen rows are the same instances every tick,
                    // so LazyColumn's key+equals skip path sees ZERO change.
                    //
                    // Throttle (unchanged): conflate() + sample(80) keeps UI
                    // publication at ~12fps regardless of token rate.
                    var frozenRows: List<FlatChatItem> = emptyList()
                    var frozenKeys: Set<String> = emptySet()
                    var frozenSplitIdx = -1
                    var streamWasActive = false
                    // [T-android-stream-pipeline-incremental] Flush the perf
                    // turn when this effect is CANCELLED mid-turn: the
                    // turn-end drain emits `_messages` FIRST (restarting this
                    // messages-keyed effect) and clears the side-channel
                    // after, so the cancelled collector never sees the
                    // empty-stream tick that would fire turnEnd — without the
                    // finally, same-session turns accumulate forever and no
                    // [StreamPerf] summary is ever emitted.
                    try {
                    kotlinx.coroutines.flow.combine(
                        kotlinx.coroutines.flow.flowOf(messages),
                        viewModel.streamingById,
                        // [T-port-fold-tools] Re-fold on a toggle, the setting,
                        // or the user coming back to the bottom.
                        toolFold.changes,
                    ) { msgs, stream, _ -> msgs to stream }
                        .conflate()
                        .sample(80L)
                        .collect { (msgs, stream) ->
                            val tickStartNs = System.nanoTime()
                            if (stream.isNotEmpty() && !streamWasActive) {
                                streamWasActive = true
                                com.openminis.app.diagnostics.StreamPerfMonitor.turnStart(sessionId)
                            }
                            // First message carrying a live overlay; everything
                            // before it is frozen. Empty stream → whole list is
                            // frozen (covers cold open and post-drain ticks).
                            // Both builds below must use the same snapshot.
                            val liveIds = liveMessageTracker.update(msgs, stream.keys)
                            val splitIdx = if (stream.isEmpty()) {
                                msgs.size
                            } else {
                                val i = msgs.indexOfFirst { stream.containsKey(it.id) }
                                if (i < 0) msgs.size else i
                            }
                            val frozenReused = splitIdx == frozenSplitIdx
                            if (!frozenReused) {
                                val tBuildStart = System.nanoTime()
                                val wasEmptyPre = flatItems.isEmpty()
                                // [T-android-perf-logging] Mark the start of a
                                // full (first / non-streaming) build so the
                                // gap to buildFlatChatItems.firstBuild bounds
                                // the construction cost in isolation.
                                if (wasEmptyPre && stream.isEmpty()) {
                                    com.openminis.app.diagnostics.PerfLongCtx.step(
                                        sessionId,
                                        "buildFlatChatItems.start",
                                        "msgCount=${msgs.size}",
                                    )
                                }
                                val rows = withContext(Dispatchers.Default) {
                                    // [T-android-flatitems-sublist-cme] Pass a
                                    // SNAPSHOT COPY, not msgs.subList(...). A
                                    // subList is a live VIEW backed by msgs and
                                    // shares its modCount; building off-main
                                    // (Dispatchers.Default) while msgs is
                                    // concurrently replaced — and the nested
                                    // messages.subList(idx+1, …).all{} inside
                                    // buildFlatChatItems iterating that view —
                                    // threw ConcurrentModificationException from
                                    // a later frame's SubList.equals. Copying
                                    // severs the view so it can't comodify.
                                    buildFlatChatItems(msgs.take(splitIdx), sessionId, liveMessageIds = liveIds)
                                }
                                val buildMs = (System.nanoTime() - tBuildStart) / 1_000_000
                                frozenRows = rows
                                frozenKeys = rows.mapTo(HashSet()) { it.key }
                                frozenSplitIdx = splitIdx
                                // [T-android-coldload-offmain-parse] Parallel
                                // viewport prewarm: block-parse + inline-warm
                                // the newest (viewport-candidate) markdown
                                // fragments off-main so the first frame's rows
                                // compose as cache HITs. Deliberately launched
                                // in PARALLEL with the flatItems publish, not
                                // before it — blocking the publish would add
                                // the parse latency to time-to-first-frame,
                                // the exact thing this task removes; rows the
                                // prewarm hasn't reached yet just take the
                                // placeholder-then-swap path in
                                // MarkdownBlockBody. Cold/full builds only
                                // (stream empty) — live ticks never get here.
                                if (stream.isEmpty() && rows.isNotEmpty()) {
                                    val prewarmRowLimit = 16
                                    val prewarmCharBudget = 96_000
                                    val raws = mutableListOf<String>()
                                    var charSum = 0
                                    for (item in rows.asReversed()) {
                                        if (raws.size >= prewarmRowLimit || charSum >= prewarmCharBudget) break
                                        val raw = (item as? FlatChatItem.AssistantMarkdownBlock)?.rawText ?: continue
                                        raws.add(raw)
                                        charSum += raw.length
                                    }
                                    if (raws.isNotEmpty()) {
                                        launch(Dispatchers.Default) {
                                            val tPrewarmNs = System.nanoTime()
                                            prewarmMarkdown(raws)
                                            val prewarmMs = (System.nanoTime() - tPrewarmNs) / 1_000_000
                                            lastColdPrewarmMs = prewarmMs
                                            com.openminis.app.diagnostics.PerfLongCtx.step(
                                                sessionId,
                                                "coldPrewarm.done",
                                                "rows=${raws.size} chars=$charSum prewarmMs=$prewarmMs",
                                            )
                                        }
                                    }
                                }
                                // Only emit on the first non-streaming build per
                                // session (cheap reentry-path marker) or whenever
                                // build takes >50 ms (i.e. real work).
                                if ((wasEmptyPre || buildMs >= 50) && stream.isEmpty()) {
                                    com.openminis.app.diagnostics.PerfLongCtx.step(
                                        sessionId,
                                        if (wasEmptyPre) "buildFlatChatItems.firstBuild"
                                        else "buildFlatChatItems.slow",
                                        "msgCount=${msgs.size} rowCount=${rows.size} buildMs=$buildMs",
                                    )
                                    // [T-android-perf-logging] Low-memory risk
                                    // flag: a very high row count is the single
                                    // biggest contributor to cold-open GC
                                    // pressure.
                                    if (rows.size > 3000) {
                                        com.openminis.app.diagnostics.PerfLongCtx.step(
                                            sessionId,
                                            "buildFlatChatItems.highRowCount",
                                            "rowCount=${rows.size} threshold=3000 msgCount=${msgs.size}",
                                        )
                                    }
                                }
                            }
                            // Live suffix: only the streamed message(s). Built
                            // against the merged FULL list so neighbor lookbacks
                            // across the frozen/live boundary stay correct.
                            // sessionId = null keeps the hot path log-free.
                            val liveRows = if (splitIdx >= msgs.size) {
                                emptyList()
                            } else {
                                withContext(Dispatchers.Default) {
                                    val merged = mergeStreamingOverlay(msgs, stream)
                                    buildFlatChatItems(merged, null, fromIndex = splitIdx, seedKeys = frozenKeys, liveMessageIds = liveIds)
                                }
                            }
                            val builtRows = if (liveRows.isEmpty()) frozenRows else frozenRows + liveRows
                            // [T-in-chat-search] The rows BEFORE folding, so a
                            // match inside a folded run is found too.
                            chatSearch.onRows(builtRows)
                            // [T-port-fold-tools] Fold runs of consecutive tool
                            // calls into "Ran N tools" rows. Off: the same list.
                            flatItems = toolFold.fold(
                                builtRows,
                                msgs,
                                if (stream.isEmpty()) emptyList() else streamingOverlaySubset(msgs, stream),
                            )
                            // [T-user-ask-resolved-expand] A fold row the user just
                            // tapped stays where it was: its position is requested
                            // for the same remeasure that applies the new rows.
                            toggleAnchor.restoreRow(flatItems)
                            // [T-android-stream-grow-reveal] Rows of the live reply
                            // that just appeared while following stay on screen: the
                            // list re-pins to the new bottom row instead of the key
                            // anchor leaving it below the viewport for the follow
                            // loop to chase. Requested here, in the pass that assigns
                            // flatItems, so it applies to the very measure that first
                            // places the new rows (LazyColumn reads them straight
                            // from state, possibly before this screen recomposes).
                            run {
                                val live = if (viewModel.isStreaming.value) {
                                    msgs.lastOrNull { it.role == "assistant" }?.id?.substringBefore('#')
                                } else {
                                    null
                                }
                                val pinned = !userScrolledAway &&
                                    listState.firstVisibleItemIndex == 0 &&
                                    listState.firstVisibleItemScrollOffset == 0
                                val pin = growRevealTracker.onRows(
                                    flatItems.map { StreamGrowRevealTracker.Row(it.key, it.growOwnerMessageId()) },
                                    live,
                                    pinned,
                                )
                                if (pin) listState.requestScrollToItem(0, 0)
                            }
                            // [T-android-fab-up-anr] Publish where each user
                            // bubble sits so scrollToPreviousUserTurn can find
                            // an off-screen target without scrolling onto it.
                            // Built here because this is the only place the
                            // flattened list exists; the walk is O(rows) over a
                            // list we just built, on the same background pass.
                            //
                            // EVERY row's key, not just user bubbles: the
                            // lookup below also needs a visible row to measure
                            // the leading-item offset from, and a viewport
                            // deep inside one long assistant turn may contain
                            // no user bubble at all.
                            flatRowIndexByKey.value = buildMap {
                                flatItems.forEachIndexed { idx, row -> put(row.key, idx) }
                            }
                            com.openminis.app.diagnostics.StreamJitterProbe.flatten(
                                ms = (System.nanoTime() - tickStartNs) / 1_000_000,
                                frozenReused = frozenReused,
                                frozen = frozenRows.size,
                                live = liveRows.size,
                                streamEmpty = stream.isEmpty(),
                            )
                            com.openminis.app.diagnostics.StreamPerfMonitor.tick(
                                flattenNanos = System.nanoTime() - tickStartNs,
                                frozenReused = frozenReused,
                                frozenRows = frozenRows.size,
                                liveRows = liveRows.size,
                            )
                            if (stream.isEmpty() && streamWasActive) {
                                streamWasActive = false
                                com.openminis.app.diagnostics.StreamPerfMonitor.turnEnd()
                            }
                        }
                    } finally {
                        // Effect cancelled (turn-end drain emit / session
                        // switch / screen dispose) — flush the open turn.
                        if (streamWasActive) {
                            com.openminis.app.diagnostics.StreamPerfMonitor.turnEnd()
                        }
                    }
                }
                // T304: when a new tool-use item appears at the trailing
                // edge (head of flatItems with reverseLayout=true), pin
                // back to the bottom so the just-arrived tool card is
                // visible above the floating Computer overlay + composer.
                //
                // The streaming-content snapshotFlow (LE around L798) does
                // detect `m.toolBlocks.size` growth, but it fires on the
                // raw `messages` model — and the LazyColumn renders the
                // async-flattened `flatItems`. The scroll can run BEFORE
                // flatItems repopulates with the new tool item, so item 0
                // is still the previous trailing item; the new tool block
                // ends up appended below the visible viewport. Pinning
                // again keyed on `flatItems` head fixes the race without
                // disturbing T281/T282 (those still own user-send and
                // resume scroll). userScrolledAway is honoured so users
                // reading history aren't yanked back.
                // [T-android-send-no-autoscroll-behind-preview] Key of the
                // trailing tool/typing row we last pinned for — dedupes the
                // pin to once per new row across flatten publishes.
                var lastTrailingPinKey by remember(sessionId) { mutableStateOf<String?>(null) }
                LaunchedEffect(flatItems) {
                    // Pin once per new trailing tool/typing row, key-deduped,
                    // not on every flatten publish, so streaming tool-arg
                    // ticks don't fight the user. flatItems is oldest-first
                    // (rendered via asReversed()), so the newest row is at
                    // the end.
                    val newest = flatItems.lastOrNull() ?: return@LaunchedEffect
                    // [T-android-queued-bubble-behind-toolbar] UserBubble is in
                    // the accept-list too, for the queued ("candidate") message
                    // the user sends WHILE a turn is streaming.
                    //
                    // enqueuePrompt() appends the bubble to `_messages` without
                    // going through the normal send path, so the only scrolls it
                    // gets are the two position-0 pins (SEND-PATH/* and
                    // LE(messages.size)USER-SEND-SNAP). Those fire — the logs
                    // show all three landing `idx=0 off=0` — but position 0
                    // under reverseLayout is the LazyColumn's own bottom edge,
                    // which the floating tool bar (65dp thumbnail + overhang)
                    // covers. contentPadding.bottom already reserves that space
                    // via bottomReserve, yet the reserve does NOT change here:
                    // a tool bar was already on screen before the enqueue, so
                    // hasFloatingTools stays true and LE(bottomReserve) never
                    // re-fires (verified: zero `reserve-change` events at the
                    // enqueue moment). The bubble is laid out inside the
                    // reserved band and stays half-occluded.
                    //
                    // This effect re-pins AFTER flatItems republishes with the
                    // new row measured, which is exactly the missing step: the
                    // earlier pins ran against a flatItems that did not yet
                    // contain the bubble. Restricting it to isQueued keeps
                    // ordinary user sends (already handled by the send path,
                    // and never appended mid-stream) off this path.
                    val isQueuedBubble =
                        newest is FlatChatItem.UserBubble && newest.message.isQueued
                    if (newest !is FlatChatItem.AssistantToolUse &&
                        newest !is FlatChatItem.AssistantTyping &&
                        !isQueuedBubble
                    ) return@LaunchedEffect
                    if (newest.key == lastTrailingPinKey) return@LaunchedEffect
                    if (userScrolledAway) return@LaunchedEffect
                    if (listState.isScrollInProgress) return@LaunchedEffect
                    val sinceInterrupt = System.currentTimeMillis() - lastInterruptMs
                    if (sinceInterrupt < 1000L) return@LaunchedEffect
                    // Pin fires when EITHER (a) we're inside the send-grace
                    // window (the original "freshly sent, snap the typing
                    // row up" case), OR (b) the agent loop is actively
                    // streaming AND the user hasn't manually scrolled away.
                    // History readers fail (b) on userScrolledAway.
                    val sinceSendForPin = System.currentTimeMillis() - lastUserAppendMs
                    val sendGrace = lastUserAppendMs > 0L && sinceSendForPin <= SEND_FOLLOW_GRACE_MS
                    val streamingActive = viewModel.isStreaming.value && !userScrolledAway
                    if (!sendGrace && !streamingActive) return@LaunchedEffect
                    lastTrailingPinKey = newest.key
                    tracedScrollToItem("trailing-row/${newest.contentType}", 0, 0)
                }
                // [T-in-chat-search] Scroll to the current result: a fresh query's
                // newest match, or a next / previous step (a refresh after new
                // content emits nothing, so streaming never moves the reader).
                // A match inside a folded tool run opens the run first (expand,
                // never toggle) and waits for its rows. The row lands about a
                // third from the top: reverseLayout puts a scrolled-to item at
                // the bottom edge, so the list then backs off by 60% of the
                // viewport toward newer rows.
                LaunchedEffect(chatSearch) {
                    chatSearch.navigations.collect { match ->
                        val key = match.key.rowKey
                        // [T-in-chat-search-jump-offset] Up to two conditional
                        // items (compact progress, resume banner) sit ahead of
                        // items(), so a row's lazy index is its distance from
                        // the newest flat row PLUS those leading items. They
                        // are measured from what is on screen, like
                        // scrollToPreviousUserTurn does: ignoring them landed
                        // every jump one row off whenever either was shown.
                        fun lazyIndex(): Int? {
                            val i = flatItems.indexOfFirst { it.key == key }
                            if (i < 0) return null
                            val visible = listState.layoutInfo.visibleItemsInfo
                            visible.firstOrNull { it.key == key }?.let { return it.index }
                            val lastFlat = flatItems.size - 1
                            val lead = visible.firstNotNullOfOrNull { info ->
                                val k = info.key as? String ?: return@firstNotNullOfOrNull null
                                val fi = flatItems.indexOfFirst { it.key == k }
                                if (fi < 0) null else info.index - (lastFlat - fi)
                            }?.coerceAtLeast(0) ?: 0
                            return (lastFlat - i) + lead
                        }
                        var idx = lazyIndex()
                        if (idx == null) {
                            val row = chatSearch.rowFor(key)
                            val mid = row?.foldMessageId()
                            val bid = row?.foldBlockId()
                            val run = if (mid != null && bid != null) toolFold.runKeyContaining(mid, bid) else null
                            if (run != null) {
                                toolFold.expand(run)
                                idx = kotlinx.coroutines.withTimeoutOrNull(1_500) {
                                    snapshotFlow { lazyIndex() }.filterNotNull().first()
                                }
                            }
                        }
                        val target = idx ?: run {
                            com.openminis.app.logging.AppLogger.info("ChatSearch", "[ChatSearch] navigate: row not shown key=${key.take(48)}")
                            return@collect
                        }
                        // [FIX-261025-08] A jump is the reader leaving the
                        // bottom, like the jump-to-previous-turn button: without
                        // this, while a reply streamed the follow loop saw a
                        // reader still "at the bottom" and glided the list back
                        // within ~0.1 s, undoing the jump (and the ReadingAnchor
                        // stayed off, since it keys on userScrolledAway).
                        userScrolledAway = true
                        lastInterruptMs = System.currentTimeMillis()
                        listState.scrollToItem(target)
                        val viewport = listState.layoutInfo.viewportSize.height
                        if (viewport > 0) listState.scrollBy(-(viewport * 0.6f))
                    }
                }
                // messageId → isCompactedHistory map. Used to fade entire
                // assistant-row clusters (header + text + tool pills) at
                // render time — mirrors iOS isCompactedHistory opacity(0.5).
                // The lookup uses the underlying message id stripped of any
                // dedupe suffix (`id#2`) added by buildFlatChatItems.
                val grayedMap = remember(messages) {
                    messages.associate { it.id to it.isCompactedHistory }
                }
                fun originalMessageId(id: String): String =
                    id.substringBefore('#')
                fun FlatChatItem.isCompacted(): Boolean = when (this) {
                    is FlatChatItem.UserBubble -> grayedMap[originalMessageId(message.id)] == true
                    is FlatChatItem.AgentCallbackCard -> grayedMap[originalMessageId(message.id)] == true
                    is FlatChatItem.ScheduledTaskCardItem -> grayedMap[originalMessageId(message.id)] == true
                    is FlatChatItem.AssistantHeader -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantText -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantMarkdownBlock -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantThinking -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantToolUse -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantToolGroup -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantInfo -> false  // system rows never grayed
                    is FlatChatItem.AssistantTyping -> false
                    is FlatChatItem.AssistantError -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantUsage -> grayedMap[originalMessageId(messageId)] == true
                    is FlatChatItem.AssistantLegacyContent -> grayedMap[originalMessageId(messageId)] == true
                }
                // [T-android-stream-grow-reveal] The reply whose rows glide
                // open over 0.2 s while it streams (see StreamGrowReveal.kt).
                val growLiveMessageId = if (isStreaming) {
                    messages.lastOrNull { it.role == "assistant" }?.id?.let(::originalMessageId)
                } else {
                    null
                }
                // SelectionContainer must wrap the WHOLE LazyColumn — placing
                // it per-item breaks long-press because items get disposed
                // when scrolled out and the selection registrar/detector goes
                // with them. One outer SelectionContainer registers each Text
                // child as it enters composition, and the long-press gesture
                // detector lives at this stable scope. Mirrors Compose's
                // recommended LazyColumn + selection pattern.
                //
                // The custom LocalTextToolbar replaces the system Copy bar
                // with a 3-button popup (Copy / Copy Markdown / Copy Rich
                // Text); the latter two read from the bounds registry which
                // each AssistantMessageView updates via onGloballyPositioned.
                val messageBounds = remember { MessageBoundsRegistry() }
                // [T-selection-add-to-input] Toolbar's "Add to Chat Input"
                // action funnels the selected substring back into the
                // composer via the same StateFlow that the TextField is
                // bound to. Capture `viewModel` by reference so the
                // toolbar instance survives recomposition without
                // re-creation.
                // [T-add-to-input-focus] After append, request focus on the
                // composer + pop the soft keyboard so the user can keep
                // typing without an extra tap. Keyboard `show()` is best-effort
                // (controller may be null pre-attach); focus is guarded against
                // FocusRequester-not-attached the same way the auto-focus path
                // elsewhere in this file is.
                // MinisTextKit selection controller — declared BEFORE the
                // markdown toolbar so the toolbar can read table actions off it
                // ([T-android-markdown-table-copy-actions]). Hoisted ABOVE the
                // LazyColumn so item dispose can't kill the selection: when a
                // shard scrolls out of viewport it deregisters its TextShard,
                // but the (messageId, shardId, charOffset) endpoints stay valid;
                // scrolling back in re-registers the shard and the highlight
                // redraws automatically.
                val selectionController = remember { SelectionController() }
                // [T-android-selection-offscreen-order] (GH#296) Give the
                // selection the chat's document order, so a selection whose
                // start scrolled off-screen (the handle's edge auto-scroll)
                // still orders, highlights and copies in full. Reuses the
                // row-index map the flatten pass already publishes; read at
                // call time, so it always reflects the current rows.
                DisposableEffect(selectionController, flatRowIndexByKey) {
                    selectionController.documentOrder = chatDocumentOrder { flatRowIndexByKey.value }
                    onDispose { selectionController.documentOrder = null }
                }
                // [T-android-selection-readaloud] Player backing the selection
                // toolbar's "Read Aloud". Screen-scoped and independent of the
                // voice panel's own player (that one only exists while voice
                // mode is active), so reading a selection works any time. Built
                // lazily on first use — an unused ChatScreen never binds a TTS
                // engine — and shut down with the screen.
                val selectionReader = remember { LazyReadAloudPlayer(context) }
                DisposableEffect(selectionReader) {
                    onDispose { selectionReader.shutdown() }
                }
                // [T-android-readaloud-stop-stale] A reply the user asked to be
                // read aloud keeps playing while the next turn is being
                // generated — desirable during thinking, but once the new reply
                // starts producing text the stale audio must yield or the two
                // overlap. The ViewModel signals on the first text delta; the
                // player is screen-scoped, so the stop happens here.
                LaunchedEffect(viewModel, selectionReader) {
                    viewModel.stopStaleReadAloud.collect { selectionReader.stop() }
                }
                val markdownToolbar = remember(context, messageBounds, viewModel, inputFocusRequester, keyboardController, selectionController, selectionReader, chatSearch) {
                    MinisMarkdownTextToolbar(
                        context = context,
                        registry = messageBounds,
                        onAddToInput = { snippet ->
                            viewModel.appendToInputText(snippet)
                            try {
                                inputFocusRequester.requestFocus()
                            } catch (_: IllegalStateException) {
                                // FocusRequester not yet attached — composer
                                // will gain focus on next user tap.
                            }
                            keyboardController?.show()
                        },
                        onReadAloud = { snippet -> selectionReader.speak(snippet) },
                        // [T-android-readaloud-selection-vs-reply] Whole-reply
                        // replay, hidden while streaming via isStreamingNow.
                        onReadFromStart = { fullText -> selectionReader.speak(fullText) },
                        isStreamingNow = { viewModel.isStreaming.value },
                        selectionController = selectionController,
                        onShareChat = { messageId -> openSharePicker(messageId) },
                        // [T-in-chat-search] The selection becomes the query.
                        onSearchInChat = { text -> chatSearch.activate(text) },
                    )
                }
                // Wrap any callback that truncates / replaces / removes rows from
                // the message list. Hiding the toolbar + clearing focus tears down
                // the SelectionManager's pending toolbar update before the
                // SelectionContainer subtree gets reshuffled — without this,
                // notifySelectionUpdateEnd → updateSelectionToolbar → getContentRect
                // → sort hits stale LayoutCoordinates and crashes with
                // "layouts are not part of the same hierarchy".
                val safeMutate: (() -> Unit) -> Unit = { block ->
                    markdownToolbar.hide()
                    focusManager.clearFocus()
                    block()
                }
                // Hoist slash-menu state up so the LazyColumn pointerInput
                // tap-spy below can react to it. The popup itself, declared
                // further down near the composer, reads viewModel.showSlashMenu
                // again — both subscriptions snap to the same StateFlow.
                val slashMenuOpen by viewModel.showSlashMenu.collectAsState()
                // T4: mirror state hoist for the mention picker so the chat-list
                // tap-spy can dismiss it the same way as the slash popup.
                val mentionMenuOpenForSpy by viewModel.showMentionMenu.collectAsState()
                // Intercept back press to dismiss slash/mention menus before
                // navigating away from the chat screen.
                androidx.activity.compose.BackHandler(
                    enabled = slashMenuOpen || mentionMenuOpenForSpy
                ) {
                    if (slashMenuOpen) {
                        viewModel.setInputText(viewModel.dismissSlashMenu(inputText))
                    }
                    if (mentionMenuOpenForSpy) {
                        viewModel.dismissMentionMenu()
                    }
                }
                // (selectionController declared above, before markdownToolbar.)
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalMessageBoundsRegistry provides messageBounds,
                    androidx.compose.ui.platform.LocalTextToolbar provides markdownToolbar,
                    LocalMinisSelectionController provides selectionController,
                ) {
                // Hoisted out of AlwaysStretchOverscrollBox lambda so
                // SelectionDragTracker (which lives outside the lambda) can
                // read the LazyColumn's window-space root coords for edge
                // auto-scroll calculations.
                var listRootCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
                toggleAnchor.listCoords = { listRootCoords }
                toggleAnchor.bottomInsetPx = with(LocalDensity.current) { (if (bottomReserve == 0.dp) 12.dp else bottomReserve).toPx() }
                // [Perf][LongCtx] T-android-long-ctx-reentry-perf:
                // fires once per session when the LazyColumn first reports
                // a layout. Combined with `buildFlatChatItems.firstBuild`
                // (above) and `lazyColumn.firstItem.placed` (below) this
                // tells us whether the bottleneck is row-list build,
                // initial list measure, or per-row composition.
                val perfFirstLayoutFired = remember(sessionId) { java.util.concurrent.atomic.AtomicBoolean(false) }
                // [T-android-scroll-jank-perf-log] The two newest-row
                // breadcrumbs below mean "first composition" / "first
                // placement" of that row, but fired on EVERY recomposition
                // (each streamed token) and EVERY layout pass (each scroll
                // frame): a /proc/self/status read plus a synchronized,
                // flushed log-file write on the main thread per frame. A 120 Hz
                // field log (HUAWEI MNA-AL00, file logging + Verbose on) held
                // 4750 such lines, up to 82 a second, with frames stretching to
                // 16-40 ms whenever the log was busy. Each row now logs each
                // breadcrumb once.
                val perfNewestLogged = remember(sessionId) { java.util.concurrent.ConcurrentHashMap.newKeySet<String>() }
                Box {
                AlwaysStretchOverscrollBox { sharedEffect ->
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    // T30: when no tool status bar is rendered, a small bottom
                    // padding keeps the latest message off the composer's
                    // top edge so the conversation breathes. Reuses the same
                    // bottomReserve when the toolbar is present.
                    // Tuned so the visible gap to the composer's outer edge is ~18dp.
                    //
                    // [T-android-chat-first-message-top-padding] top reduced
                    // 12dp → 4dp. Under reverseLayout this top padding sits at
                    // the VISUAL top, so the first message's gap below the model
                    // title bar was top(12) + the first bubble's own top(4) =
                    // 16dp (≈44px @ 440dpi) — looser than needed. 4dp here +
                    // the bubble's 4dp = 8dp (≈22px), tighter but still a clear
                    // breath under the title bar. Bottom padding and inter-
                    // message spacing are untouched.
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = if (bottomReserve == 0.dp) 12.dp else bottomReserve,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        // [T-android-session-entering-dots] Fades the first
                        // rows in under the leaving dots; 1f at all other times.
                        .graphicsLayer { alpha = listEntryAlpha }
                        // [T-android-userask-edge-bounce] See childScrollWatch.
                        .nestedScroll(childScrollWatch)
                        // [T-android-chat-max-content-width] Cap the reading
                        // measure on a wide window, mirroring iOS
                        // AIChatView.maxContentWidth (900pt when the horizontal
                        // size class is regular, uncapped when compact). Without
                        // it, a tablet stretches every bubble and code block the
                        // full pane width and lines get too long to track.
                        // Applied to the LazyColumn rather than to each row so
                        // messages, tool cards and dividers all share one
                        // measure and stay vertically aligned.
                        // `wrapContentWidth` centres the capped column inside
                        // the pane. `align` is unavailable here — the enclosing
                        // AlwaysStretchOverscrollBox passes a plain lambda, not
                        // a BoxScope.
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = CHAT_MAX_CONTENT_WIDTH)
                        .padding(horizontal = 16.dp)
                        // [#472] A shorter / taller list (keyboard, composer)
                        // leaves a scrolled-away reader's text where it was.
                        .then(readingAnchor.viewportModifier)
                        .onGloballyPositioned {
                            listRootCoords = it
                            if (perfFirstLayoutFired.compareAndSet(false, true)) {
                                val info = listState.layoutInfo
                                com.openminis.app.diagnostics.PerfLongCtx.step(
                                    sessionId,
                                    "lazyColumn.firstLayout",
                                    "totalItems=${info.totalItemsCount} visibleItems=${info.visibleItemsInfo.size} viewport=${info.viewportSize.width}x${info.viewportSize.height}",
                                )
                            }
                        }
                        .minisTextKitSelectionGesture(
                            controller = selectionController,
                            listState = listState,
                            rootCoordinates = { listRootCoords },
                            // Chat LazyColumn is reverseLayout=true; auto-
                            // scroll sign needs to flip so dragging toward
                            // the bottom edge reveals NEWER messages (lower
                            // index) rather than jumping backward.
                            reverseLayout = true,
                        )
                        // T29 dismiss-on-tap spy. Only active while the slash
                        // popup is showing. awaitFirstDown(requireUnconsumed=false,
                        // pass=Initial) lets us see the tap *before* any child
                        // gesture (LazyColumn scroll, message long-press) without
                        // consuming it — the gesture continues to its real
                        // handler. We close the menu on the very first finger
                        // down anywhere inside the chat list, exactly like
                        // tapping outside an iOS popover.
                        .pointerInput(slashMenuOpen, mentionMenuOpenForSpy) {
                            if (!slashMenuOpen && !mentionMenuOpenForSpy) return@pointerInput
                            awaitEachGesture {
                                awaitFirstDown(
                                    requireUnconsumed = false,
                                    pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                )
                                if (slashMenuOpen) {
                                    viewModel.setInputText(viewModel.dismissSlashMenu(inputText))
                                }
                                if (mentionMenuOpenForSpy) {
                                    viewModel.dismissMentionMenu()
                                }
                            }
                        },
                    // T303: anchor items to the visual bottom so a newly
                    // streamed tool card / typing indicator that arrives
                    // before older items have shifted up still lands inside
                    // the visible area. Without this, reverseLayout's
                    // default arrangement (anchored to viewportStart) leaves
                    // a gap at the bottom of the list when the bottom item
                    // is just-inserted with offset=0 — the new card renders
                    // behind the composer and `gap = vpEnd - itemBottom`
                    // hits ~1300 px while listState still reports
                    // firstVisible=0, firstOffset=0 (logged as the "tool on
                    // screen but not pushed into view" repro on Pixel 4a).
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
                    overscrollEffect = sharedEffect,
                ) {
                    // T13 Resume banner — placed BEFORE items() so reverseLayout
                    // renders it at the visual bottom of the list (just below
                    // the last assistant message). Mirrors iOS resumeBanner in
                    // CollectionViewMessageListV3.swift:360. Hidden while
                    // streaming or when an error banner is showing.
                    //
                    // T114: also hide when the last assistant message carries
                    // a message-level error — the inline Retry banner already
                    // covers that turn, and showing both at once is confusing
                    // (Resume on a turn that hit rate-limit would just retrace
                    // into the same failure).
                    val lastAssistantHasError = messages
                        .lastOrNull { it.role == "assistant" }
                        ?.error
                        ?.isNotBlank() == true
                    // [T-android-compact-progress] Live compaction status, so a
                    // long-running compact reads as "working" rather than
                    // "hung". Sits above the resume banner because the two are
                    // mutually exclusive in practice (compaction blocks sends).
                    compactProgress?.let { progress ->
                        item(key = "__compact_progress__", contentType = "compact_progress") {
                            CompactProgressIndicator(
                                progress = progress,
                                onCancel = { viewModel.cancelCompact() },
                            )
                        }
                    }
                    if (canResume && !isStreaming && error == null && !lastAssistantHasError) {
                        item(key = "__resume_banner__", contentType = "resume_banner") {
                            ResumeBanner(onResume = {
                                viewModel.resume()
                                // T282: same dual-scroll trick as the regular
                                // send paths (T281). Resume kicks off a fresh
                                // stream, so the "Minis is thinking" indicator
                                // mounts a frame or two later — pin once now,
                                // then again after 100ms so the indicator
                                // doesn't land below the fold.
                                userScrolledAway = false
                                coroutineScope.launch {
                                    tracedScrollToItem("RESUME-BANNER/initial", 0, 0)
                                    kotlinx.coroutines.delay(100)
                                    tracedScrollToItem("RESUME-BANNER/settle", 0, 0)
                                }
                            })
                        }
                    }
                    items(
                        items = flatItems.asReversed(),
                        key = { it.key },
                        contentType = { it.contentType },
                    ) { item ->
                        // [Perf][LongCtx] T-android-long-ctx-reentry-perf:
                        // the newest message (index 0 in reverseLayout) is
                        // the first row painted in the viewport — its
                        // onPlaced is the moment the user actually sees
                        // content. SideEffect fires on first composition
                        // (before measure); onPlaced fires after layout.
                        if (item == flatItems.lastOrNull()) {
                            androidx.compose.runtime.SideEffect {
                                // [T-android-jankdiag] Counted, not logged.
                                com.openminis.app.diagnostics.JankDiag.onNewestRowRecompose()
                                if (perfNewestLogged.add("compose:${item.key}")) {
                                    com.openminis.app.diagnostics.PerfLongCtx.step(
                                        sessionId,
                                        "lazyColumn.firstItem.compose",
                                    )
                                }
                            }
                        }
                        // [Perf][LongCtx] aggregate compose-count tracker.
                        // Each row that enters composition during the reentry
                        // burst increments the per-session counter. When the
                        // 10th and 50th rows hit, emit one line each carrying
                        // the wall-time since `lazyColumn.firstLayout` plus
                        // the row's class — gives a "per-N-rows compose
                        // budget" signal without per-row log spam.
                        com.openminis.app.diagnostics.PerfLongCtx.maybeReportRowComposed(
                            sessionId,
                            item::class.java.simpleName,
                        )
                        // 0.4f matches iOS .opacity(0.5) closely once Compose's
                        // sRGB compositing is factored in. Renders below normal
                        // intensity but the message stays selectable + readable.
                        val rowAlpha = if (item.isCompacted()) 0.4f else 1f
                        // [T-HANG-DIAG] log on first composition of any item
                        // whose content is large enough to be a likely hang
                        // suspect. SideEffect runs after the first successful
                        // composition; if rendering stalls on the way to that
                        // SideEffect, we'll see the LAUNCH-RENDER line for it
                        // immediately followed by the watchdog's HANG dump
                        // and the missing FINISH-RENDER tells us this is the
                        // item that locked up the layout pass. Gated on size
                        // so normal turns don't spam the log.
                        val tHangDiagLen = remember(item.key) {
                            when (item) {
                                is FlatChatItem.UserBubble -> item.message.content.length
                                is FlatChatItem.AssistantText -> item.messageMarkdown.length
                                else -> 0
                            }
                        }
                        if (tHangDiagLen >= 50_000) {
                            androidx.compose.runtime.SideEffect {
                                println(
                                    "[T-HANG-DIAG] LAUNCH-RENDER key=${item.key} " +
                                        "type=${item::class.java.simpleName} len=$tHangDiagLen",
                                )
                            }
                            androidx.compose.runtime.DisposableEffect(item.key) {
                                onDispose {
                                    println("[T-HANG-DIAG] FINISH-RENDER key=${item.key} (composed → disposed)")
                                }
                            }
                        }
                        val isNewestItem = item == flatItems.lastOrNull()
                        val growOwner = if (growLiveMessageId == null) null else item.growOwnerMessageId()
                        // [#443] Outermost, so it sees the height the list
                        // places (including the grow glide's).
                        val rowHold = remember(item.key) { readingAnchor.RowHold(item.key) }
                        Box(
                            modifier = Modifier
                                .then(rowHold.modifier)
                                .then(
                                    if (growOwner != null && growOwner == growLiveMessageId) {
                                        // [audit-ux] Reduced motion: skip the
                                        // 200 ms grow glide when the system
                                        // animator scale is 0.
                                        Modifier.streamGrowReveal(animate = !animationsDisabled(context))
                                    } else {
                                        Modifier
                                    },
                                )
                                .alpha(rowAlpha)
                                .then(
                                    if (isNewestItem) {
                                        Modifier.onPlaced {
                                            if (perfNewestLogged.add("placed:${item.key}")) {
                                                com.openminis.app.diagnostics.PerfLongCtx.step(
                                                    sessionId,
                                                    "lazyColumn.firstItem.placed",
                                                    "size=${it.size.width}x${it.size.height}",
                                                )
                                            }
                                            // [T-android-jank-diag-logging]
                                            // One quotable line per session
                                            // open, after the first frame's
                                            // newest row has laid out.
                                            if (!coldOpenSummaryEmitted) {
                                                coldOpenSummaryEmitted = true
                                                com.openminis.app.diagnostics.JankDiag.openStable(
                                                    sessionId, messages.size, flatItems.size, lastColdPrewarmMs,
                                                )
                                                val totalChars = messages.sumOf { m -> m.content.length }
                                                val maxChars = messages.maxOfOrNull { m -> m.content.length } ?: 0
                                                AppLogger.info(
                                                    "JankDiag",
                                                    "[JankDiag] coldOpen summary session=$sessionId msgs=${messages.size} rows=${flatItems.size} " +
                                                        "totalChars=$totalChars maxChars=$maxChars prewarmMs=$lastColdPrewarmMs " +
                                                        "sinceMountMs=${System.currentTimeMillis() - screenMountAtMs} " +
                                                        "hangCount=${com.openminis.app.diagnostics.HangDetector.currentHangCount(context)}",
                                                )
                                                // [T-android-content-perf-diag] Per-large-message structural
                                                // fingerprint so a future hang report maps straight to "which
                                                // message, what structure" without re-querying the DB. Gated at
                                                // 5000 chars — small messages never drive a render hang.
                                                messages.forEachIndexed { idx, m ->
                                                    if (m.content.length >= com.openminis.app.diagnostics.CONTENT_DIAG_MIN_CHARS) {
                                                        val s = com.openminis.app.diagnostics.ContentDiag.summarize(m.content)
                                                        AppLogger.info(
                                                            "Perf",
                                                            "[Perf][ContentDiag] session=$sessionId msgIdx=$idx role=${m.role} " +
                                                                "streaming=${m.isStreaming} ${s.asLogFields()}",
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                        // [T-in-chat-search] This row's key + the current highlight for its Texts.
                        com.openminis.app.ui.chat.search.ChatSearchRowScope(chatSearch, item.key) {
                        when (item) {
                            is FlatChatItem.UserBubble -> {
                                // User bubbles intentionally don't register
                                // MinisTextKit shards — long-press on a user
                                // bubble shows its own action menu (Copy /
                                // Retry / Edit) instead of starting text
                                // selection, matching iOS UX.
                                UserMessageBubble(
                                message = item.message,
                                // [T-android-candidate-bubble-gap] extra top
                                // gap when this bubble directly follows another
                                // user bubble (back-to-back candidate sends).
                                precededByUser = item.precededByUser,
                                // [T-in-chat-search]
                                onSearchInChat = { chatSearch.activate() },
                                onCopy = {
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("message", item.message.content))
                                },
                                // T119: pass null while a turn is in flight so
                                // the long-press menu hides Retry; once the
                                // stream stops (cancel or natural end) the
                                // option reappears. Gating execution alone
                                // wasn't enough — users still saw a tappable
                                // Retry that silently no-op'd.
                                onRetry = if (isStreaming) null else ({
                                    coroutineScope.launch {
                                        tracedScrollToItem("RETRY-FROM-MSG", 0, 0)
                                    }
                                    safeMutate { viewModel.retryFromMessage(item.message.id) }
                                }),
                                // [T-android-delete-from-here] Gated while
                                // streaming for the same reason as Retry:
                                // truncating rows under a live agent loop
                                // leaves agentHistory describing messages that
                                // no longer exist. Opens a confirmation rather
                                // than cutting straight away — there is no undo.
                                onDeleteFromHere = if (isStreaming) null else ({
                                    onDeleteFromHere(item.message.id)
                                }),
                                // [T-android-compact-above] iOS parity: long-press
                                // a user bubble to summarize everything above it.
                                // Gated on isStreaming like the actions above —
                                // compactAll() refuses mid-turn, so offering the
                                // entry there would only surface an error notice.
                                onCompactAbove = if (isStreaming) null else ({
                                    onCompactAbove(item.message.id)
                                }),
                                // T187: long-press → Edit pulls the user message
                                // text into the composer; the next send truncates
                                // from this turn (inclusive) before persisting
                                // the edited content. Gated on isStreaming the
                                // same way Retry is.
                                onEdit = if (isStreaming || item.message.isQueued) null else ({
                                    val prefill = viewModel.editMessage(item.message.id)
                                    if (prefill != null) {
                                        viewModel.setInputText(prefill)
                                        coroutineScope.launch {
                                            tracedScrollToItem("EDIT-MSG", 0, 0)
                                        }
                                        inputFocusRequester.requestFocus()
                                    }
                                }),
                                onWithdraw = if (item.message.isQueued) {
                                    { safeMutate { viewModel.withdrawQueuedMessage(item.message.id) } }
                                } else null,
                                // [T-multi-select-share] Share Chat… with this round preselected.
                                // Queued bubbles offer it too, as on iOS; a queued message is
                                // not selectable, so the picker opens with nothing selected.
                                onShareChat = { openSharePicker(originalMessageId(item.message.id)) },
                                onPreviewFile = { uri, name ->
                                    // T150: turn the persisted file:// URI back
                                    // into a FileItem and hand off to the host
                                    // navigator (FilePreviewScreen). Mirrors
                                    // FileBrowser's onPreviewFile contract so
                                    // both entry points share one screen.
                                    val file = uri.path?.let { java.io.File(it) }
                                    if (file != null && file.exists()) {
                                        onPreviewAttachment(
                                            com.openminis.app.ui.sandbox.FileItem(
                                                file = file,
                                                name = name,
                                                isDirectory = false,
                                                isSymlink = false,
                                                size = file.length(),
                                                modifiedMs = file.lastModified(),
                                            )
                                        )
                                    }
                                },
                            )
                            } // close UserBubble SideEffect + UserMessageBubble block
                            is FlatChatItem.AssistantHeader -> AssistantHeader()
                            is FlatChatItem.AssistantText -> BoundsTrackedBlock(
                                messageId = item.messageId,
                                slotKey = "text:${item.block.id}",
                                markdown = item.messageMarkdown,
                            ) {
                                // T-android-gc-storm-issue17: collapse oversized frozen
                                // assistant text before feeding the markdown parser, which
                                // is the GC-storm hotspot for legacy sessions.
                                LargeContentGuard(
                                    content = item.block.content,
                                    isStreaming = item.isStreaming,
                                    stableKey = "text:${item.messageId}:${item.block.id}",
                                ) {
                                    SideEffect {
                                        selectionController.rememberMessageMarkdown(item.messageId, item.messageMarkdown)
                                    }
                                    StreamingMarkdownText(
                                        content = item.block.content,
                                        isStreaming = item.isStreaming,
                                        shardId = TextShardId(
                                            messageId = item.messageId,
                                            shardId = "text:${item.block.id}",
                                        ),
                                    )
                                }
                            }
                            is FlatChatItem.AssistantMarkdownBlock -> BoundsTrackedBlock(
                                messageId = item.messageId,
                                slotKey = "mdblock:${item.parentBlockId}:${item.blockIndex}",
                                markdown = item.messageMarkdown,
                            ) {
                                // [T-414-usage-tap-band] Rows of the reply's final
                                // text block carry the capsule's tap band.
                                UsageTapBandRowScope(
                                    messageId = item.messageId,
                                    inFinalTextBlock = item.inFinalTextBlock,
                                    isLastRow = item.isLastBlockOfMessage,
                                ) {
                                LargeContentGuard(
                                    content = item.rawText,
                                    isStreaming = item.isStreaming,
                                    stableKey = "mdblock:${item.messageId}:${item.parentBlockId}:${item.blockIndex}",
                                ) {
                                    SideEffect {
                                        selectionController.rememberMessageMarkdown(item.messageId, item.messageMarkdown)
                                    }
                                    MarkdownBlock(
                                        rawText = item.rawText,
                                        isStreaming = item.isStreaming,
                                        shardId = TextShardId(
                                            messageId = item.messageId,
                                            shardId = "mdblock:${item.parentBlockId}:${item.blockIndex}",
                                        ),
                                    )
                                }
                                }
                            }
                            is FlatChatItem.AssistantThinking -> {
                                // T300: hide Deep Thinking block when the user
                                // currently has thinking turned off — even if
                                // a forced-reasoning model (e.g. xAI Grok 4.x
                                // via OpenRouter) still streams reasoning_-
                                // content. Snapshot on the message wins so
                                // toggling the level after a turn finishes
                                // doesn't retro-hide an already-visible block;
                                // legacy DB-restored messages (snapshot=null)
                                // follow the chat's current level.
                                val effectiveLevel = item.messageThinkingLevel
                                    ?: viewModel.thinkingLevel.value
                                if (effectiveLevel.isEnabled) {
                                    // [T-android-thinking-auto-collapse] Use
                                    // `isLastBlockOverall` (not `isLast` =
                                    // last-thinking-only) so the block flips
                                    // to !isStreaming the moment a sibling
                                    // text/tool_use arrives — that's the
                                    // edge ThinkingBlock's LaunchedEffect
                                    // hooks for auto-collapse, matching iOS
                                    // ThinkingBlockView semantics.
                                    ThinkingBlock(
                                        block = item.block,
                                        isStreaming = item.isLastBlockOverall && item.messageIsStreaming,
                                        isLast = item.isLast,
                                    )
                                }
                            }
                            // [T-android-scheduled-task-card] A fired scheduled
                            // task reads as a card, not as a user bubble.
                            is FlatChatItem.ScheduledTaskCardItem -> ScheduledTaskCard(
                                marker = item.marker,
                                hostSessionId = viewModel.currentSessionId, // [T-port-sched-pill-visible] real id, not the draft route id
                            )
                            // [T-p2-delegate-render] A helper block gets its
                            // own card; everything else keeps the pill.
                            is FlatChatItem.AgentCallbackCard -> AgentCallbackCard(
                                callback = item.callback,
                                onTap = { callbackDetailBlock = item.callback.syntheticBlock() },
                            )
                            // [T-android-subagent-control-capsule] A control call
                            // (status/steer/cancel/resume) is the model managing
                            // agents it already started, so it does NOT get a
                            // delegation card — that would duplicate the run it
                            // acted on. It gets the ordinary tool capsule
                            // instead: same metrics as every other tool, and
                            // tappable, so the arguments it sent (a steer's text
                            // above all) are readable in the detail sheet.
                            // Replaces the bespoke one-line row, which read as a
                            // section divider and could not be opened.
                            // [T-port-fold-tools] A folded run; tap opens / closes it.
                            is FlatChatItem.AssistantToolGroup -> ToolGroupRow(item) {
                                // [T-user-ask-resolved-expand] Remember where the row is, then open / shut it.
                                toggleAnchor.captureRow(item.key, flatItems)
                                toolFold.toggle(item.runKey)
                            }
                            is FlatChatItem.AssistantToolUse -> if (item.block.toolName == com.openminis.app.agent.userask.UserAskPromptText.TOOL_NAME) {
                                // [T-port-user-ask] A question card; a call that
                                // never became a question shows as a plain pill.
                                CompositionLocalProvider(LocalChatToggleAnchor provides toggleAnchor) {
                                    UserAskBlock(item.block) {
                                        ToolCallPill(item.block, allToolBlocks = item.allToolBlocks, onOpenDetail = { viewModel.openToolDetail(it) })
                                    }
                                }
                            } else if (
                                com.openminis.app.agent.jobs.HelperRunner.isSubAgentToolName(item.block.toolName) &&
                                helperControlSummary(item.block) != null
                            ) {
                                ToolCallPill(
                                    item.block,
                                    allToolBlocks = item.allToolBlocks,
                                    onOpenDetail = { viewModel.openToolDetail(it) },
                                )
                            } else if (com.openminis.app.agent.jobs.HelperRunner.isSubAgentToolName(item.block.toolName)) HelperToolBlock(
                                block = item.block,
                                onOpenDetail = { viewModel.openToolDetail(it) },
                                // Stop the AGENT (child), not the parent's stream:
                                // through the registry so the runner reads CANCELLED.
                                onStop = {
                                    // [T-android-stop-sibling-subagent] Stop the whole
                                    // fan-out, not just this card's job: the siblings are
                                    // the same piece of work and the user cannot see them.
                                    // [T-subagent-detail-rich] Shared with the detail
                                    // card's Stop (stopSubAgentByUser).
                                    com.openminis.app.agent.jobs.HelperRunner.childSessionIdFrom(item.block.content)
                                        ?.let { stopSubAgentByUser(context, it, "user-stop-block") }
                                },
                                // [T-android-neverstarted-not-running] A block
                                // whose delegation died on the queue can be run
                                // from the card. Shown only for that phase —
                                // HelperToolBlock decides, not this call site.
                                onStart = {
                                    val started = viewModel.startNeverStartedDelegation(item.block)
                                    if (!started) {
                                        android.widget.Toast.makeText(
                                            context,
                                            context.getString(R.string.helper_start_failed),
                                            android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                                // [T-android-subagent-card-resume] An interrupted
                                // run can be restarted from its card, as on iOS.
                                // Shown only for that status; HelperToolBlock
                                // decides. Queued and refused say so, since the
                                // card itself does not change for either.
                                onResume = {
                                    val outcome = viewModel.resumeInterruptedFromCard(item.block)
                                    val note = when (outcome) {
                                        ChatViewModel.CardResume.STARTED -> null
                                        ChatViewModel.CardResume.QUEUED -> R.string.helper_resume_queued
                                        ChatViewModel.CardResume.REFUSED -> R.string.helper_resume_failed
                                    }
                                    note?.let {
                                        android.widget.Toast.makeText(
                                            context, context.getString(it), android.widget.Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    outcome != ChatViewModel.CardResume.REFUSED
                                },
                            ) else ToolCallPill(
                                block = item.block,
                                allToolBlocks = item.allToolBlocks,
                                onRetry = if (item.isLastCancelled && !isStreaming && !canResume) ({ safeMutate { viewModel.retryLast() } }) else null,
                                // [T-android-stop-late-write] Per-tool stop:
                                // a block of the running turn stops that turn;
                                // a leftover from an earlier turn cancels only
                                // itself and never the reply that is live now.
                                // The button only renders while the block is
                                // RUNNING/STREAMING (ToolCallPill
                                // `isRunning && onStop != null`).
                                onStop = { viewModel.stopTool(item.block.id) },
                                onOpenTerminalWithCommand = onOpenTerminalWithCommand,
                                // T261: route detail open through ViewModel so
                                // the sheet is hoisted out of LazyColumn item
                                // scope (otherwise the sheet snaps shut when
                                // the pill scrolls off-screen and Compose
                                // disposes the item).
                                onOpenDetail = { viewModel.openToolDetail(it) },
                                // [T-android-rerun-from-tool-block-position]
                                // Re-run cuts at THIS tool_use block: keep the
                                // blocks before it in the same turn, drop it +
                                // everything after, then regenerate. The block
                                // id (== tool_use id for a tool_use block) is
                                // the stable anchor. Gated off while streaming
                                // (mutating an in-flight turn corrupts agent
                                // state, same rule as Retry on the user bubble).
                                // safeMutate tears down the selection toolbar
                                // before the truncation reshuffles the list.
                                onRerunFromHere = if (!isStreaming) ({
                                    coroutineScope.launch {
                                        tracedScrollToItem("RERUN-FROM-TOOL", 0, 0)
                                    }
                                    safeMutate { viewModel.rerunFromToolBlock(item.messageId, item.block.id) }
                                }) else null,
                                onCopyDetails = {
                                    val text = formatToolDetailsForClipboard(item.block)
                                    val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cb.setPrimaryClip(android.content.ClipData.newPlainText("tool", text))
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.tool_longpress_copied_toast),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                },
                                // [T-in-chat-search]
                                onSearchInChat = { chatSearch.activate() },
                            )
                            is FlatChatItem.AssistantInfo -> FallbackInfoBlock(
                                block = item.block,
                                // Only the compact-divider info block should
                                // surface a "Revert Compact" button on its
                                // detail sheet — other info rows (slash
                                // notices, fallback notices) have nothing
                                // to revert.
                                onRevert = if (item.block.toolName == "compact") {
                                    { viewModel.revertCompact() }
                                } else null,
                            )
                            is FlatChatItem.AssistantTyping -> {
                                // [T-android-retry-badge] "↻ n/3" before "… is thinking"
                                // while an automatic retry runs; tap lists the retries.
                                val retryAttempt by viewModel.autoRetryAttempt.collectAsState()
                                TypingIndicator(
                                    retryAttempt = retryAttempt,
                                    retryMax = viewModel.autoRetryMax,
                                    onRetryBadgeClick = { onOpenRetrySheet() },
                                )
                            }
                            // [T-android-usage-capsule-time] Same composable the
                            // classic renderer uses, so the two paths cannot drift.
                            // [T-android-usage-capsule-style] Hidden until the
                            // user taps the blank strip at the end of the reply,
                            // matching iOS. The item still occupies its slot so
                            // there is something to tap; only the capsule inside
                            // it fades in and out.
                            is FlatChatItem.AssistantUsage -> {
                                val msgId = originalMessageId(item.messageId)
                                val shown = msgId in revealedUsageIds
                                // [T-android-usage-capsule-blank-tap-margin]
                                // Dismiss-only, exact bounds (UsageCapsuleRow):
                                // hidden, the zero-height row used to catch taps
                                // ~24dp above it through the 48dp touch-target
                                // expansion and reveal the capsule beside the
                                // reply's last line, bypassing every rule.
                                UsageCapsuleRow(
                                    shown = shown,
                                    onToggle = { viewModel.toggleUsageCapsule(msgId) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = shown,
                                        // [P0-1 减动效] 系统关了动画就直接出现/消失，不淡入淡出。
                                        enter = if (animationsDisabled(context)) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(),
                                        exit = if (animationsDisabled(context)) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(),
                                    ) {
                                        UsageCapsule(usage = item.usage, completedAt = item.completedAt)
                                    }
                                }
                            }
                            is FlatChatItem.AssistantError -> InlineErrorBanner(
                                error = item.error,
                                onRetry = {
                                    coroutineScope.launch { tracedScrollToItem("INLINE-RETRY-LAST", 0, 0) }
                                    safeMutate { viewModel.retryLast() }
                                },
                            )
                            is FlatChatItem.AssistantLegacyContent -> BoundsTrackedBlock(
                                messageId = item.messageId,
                                slotKey = "legacy",
                                markdown = item.messageMarkdown,
                            ) {
                                // [T-414-usage-tap-band] A legacy reply's content is
                                // its only text and is drawn last: one row, the
                                // capsule's anchor.
                                UsageTapBandRowScope(messageId = item.messageId, inFinalTextBlock = true, isLastRow = true) {
                                LargeContentGuard(
                                    content = item.content,
                                    isStreaming = item.isStreaming,
                                    stableKey = "legacy:${item.messageId}",
                                ) {
                                    SideEffect {
                                        selectionController.rememberMessageMarkdown(item.messageId, item.messageMarkdown)
                                    }
                                    StreamingMarkdownText(
                                        content = item.content,
                                        isStreaming = item.isStreaming,
                                        shardId = TextShardId(
                                            messageId = item.messageId,
                                            shardId = "legacy",
                                        ),
                                    )
                                }
                                }
                            }
                        }
                        } // ChatSearchRowScope
                        } // Box (alpha wrapper)
                    }
                    // [T-android-larky-longsession-followup] "Load older
                    // messages" header — placed AFTER items() so under
                    // reverseLayout it sits at the VISUAL TOP of the list.
                    // Only emitted when the session has trimmed older messages
                    // behind the window; tapping bumps the cap by
                    // VISIBLE_MESSAGE_CAP_STEP and the FlatChat pipeline
                    // rebuilds with the wider slice. The item key is stable so
                    // LazyListState's anchor (firstVisibleItem) survives the
                    // re-emission and the user keeps their scroll position
                    // relative to the message they were reading.
                    if (hasOlderMessages) {
                        item(key = "__load_older_messages__", contentType = "load_older") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { viewModel.loadOlderMessages() }
                                    .padding(vertical = 8.dp, horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.chat_load_older_messages),
                                    color = ChatColors.secondaryText,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
                } // AlwaysStretchOverscrollBox
                // SelectionDragTracker bridges gesture-published dragIntent
                // with listState scroll observation — that's what keeps the
                // selection extending across newly-scrolled-in shards when
                // the user's finger is stationary in the edge auto-scroll
                // zone (the inline pointer loop can't see those because
                // it only fires on pointer events).
                SelectionDragTracker(
                    controller = selectionController,
                    listState = listState,
                    listRootCoordinates = { listRootCoords },
                    reverseLayout = true,
                )
                MinisMarkdownTextToolbarHost(markdownToolbar)
                // MinisTextKit floating toolbar — driven by selectionController.
                MinisSelectionToolbarHost(
                    controller = selectionController,
                    // Clamp the menu's vertical position inside the
                    // LazyColumn's viewport in window coords, so it can't
                    // float above the chat header or below the composer /
                    // navigation bar. Computed lazily so the menu picks up
                    // re-layout (rotation, IME show/hide, etc.) without us
                    // having to recompose this composable.
                    contentViewportBounds = {
                        val coords = listRootCoords
                        if (coords != null && coords.isAttached) {
                            val origin = coords.positionInWindow()
                            androidx.compose.ui.geometry.Rect(
                                left = origin.x,
                                top = origin.y,
                                right = origin.x + coords.size.width,
                                bottom = origin.y + coords.size.height,
                            )
                        } else null
                    },
                    actions = SelectionToolbarActions(
                        // Resolve the parent message's joined markdown via
                        // the bounds registry — only when the selection sits
                        // within a single message (cross-message selections
                        // return null and the markdown / rich-text buttons
                        // are hidden).
                        resolveSelectionMarkdown = {
                            // Use the controller's own cached
                            // message-markdown — survives both endpoint
                            // shards scrolling off-screen, unlike the rect-
                            // based MessageBoundsRegistry lookup whose
                            // entries are removed on shard dispose.
                            selectionController.selectionMessageMarkdown()
                        },
                        onAddToInput = { snippet ->
                            viewModel.appendToInputText(snippet)
                            try { inputFocusRequester.requestFocus() } catch (_: IllegalStateException) {}
                            keyboardController?.show()
                        },
                        // [T-android-selection-readaloud] Speak the selection
                        // through the same screen-scoped lazy player the
                        // Compose-SelectionContainer toolbar uses.
                        onReadAloud = { snippet -> selectionReader.speak(snippet) },
                        // [T-android-readaloud-selection-vs-reply] Replay the
                        // whole message the selection belongs to.
                        //
                        // Suppressed while a reply is streaming, matching iOS
                        // (CollectionViewMessageListV3.swift:328 — "whole-reply
                        // replay is suppressed while this reply is still
                        // streaming"). Reading a half-arrived answer from the
                        // start would narrate a text that is still growing, and
                        // the user would hear it stop mid-thought. "Read
                        // Selection" stays available throughout, because a
                        // range the user could select is a range that already
                        // exists.
                        onReadFromStart = if (isStreaming) null else {
                            { fullText -> selectionReader.speak(fullText) }
                        },
                        // [T-multi-select-share] Last item of the selection bar.
                        onShareChat = { messageId -> openSharePicker(messageId) },
                    ),
                )
                // iOS-style selection handle dots, one at each endpoint.
                MinisSelectionHandlesHost(
                    controller = selectionController,
                    listState = listState,
                    reverseLayout = true,
                )
                } // Box (selection scope)
                } // CompositionLocalProvider

                // [T-android-session-entering-dots] Entry "…". Fades in after a
                // short delay so a session that opens at once never flashes it.
                androidx.compose.animation.AnimatedVisibility(
                    visible = enteringSession,
                    modifier = Modifier.align(Alignment.Center),
                    // [P0-1 减动效] 系统关了动画就直接出现/消失，不带延迟淡入与缩放。
                    enter = if (animationsDisabled(context)) androidx.compose.animation.EnterTransition.None else fadeIn(tween(SessionEnteringDots.ENTER_MS, delayMillis = SessionEnteringDots.ENTER_DELAY_MS)),
                    exit = if (animationsDisabled(context)) androidx.compose.animation.ExitTransition.None else fadeOut(tween(SessionEnteringDots.EXIT_MS)) +
                        scaleOut(tween(SessionEnteringDots.EXIT_MS), targetScale = 0.92f),
                ) {
                    SessionEnteringDots()
                }

                // Floating tool status bar — shows only actual tool calls (not text/thinking/info).
                // Matches iOS: filter on toolStatus != nil (text blocks have toolStatus = null).
                //
                // T-streaming-side-channel-tool-blocks: derive lastToolBlocks
                // from a state that combines messages + streamingById INSIDE
                // a LaunchedEffect (not via a top-level collectAsState read),
                // so streaming-tick churn stays off the ChatScreen invalidation
                // list. Without including streamingById, a tool pill clicked
                // mid-turn is missing from lastToolBlocks → ToolDetailSheet
                // never opens (and its sentinel LaunchedEffect immediately
                // closes the detail state because the id "doesn't exist").
                var lastToolBlocks by remember { mutableStateOf<List<AssistantBlock>>(emptyList()) }
                LaunchedEffect(messages) {
                    kotlinx.coroutines.flow.combine(
                        kotlinx.coroutines.flow.flowOf(messages),
                        viewModel.streamingById,
                    ) { msgs, stream ->
                        val merged = if (stream.isEmpty()) msgs else mergeStreamingOverlay(msgs, stream)
                        floatingToolBarBlocks(merged)
                    }.collect { lastToolBlocks = it }
                }
                val allToolBlocks = lastToolBlocks
                // [T-p2-agent-series] The agent block is just another entry of
                // the floating tool bar (its background block stays RUNNING);
                // the standalone capsule is gone.
                if (lastToolBlocks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            // [T-android-chat-max-content-width] The tool status
                            // bar is part of the conversation column, so it
                            // takes the same cap as the message list and the
                            // composer. Without it the bar alone spanned the
                            // full pane while everything above and below it was
                            // capped, so on a tablet it visibly overhung both.
                            //
                            // ORDER MATTERS: widthIn must come BEFORE
                            // fillMaxWidth. fillMaxWidth pins the incoming
                            // MIN width to the full pane as well as the max, so
                            // a widthIn placed after it is raised back up by
                            // that min and does nothing — which is exactly how
                            // the first attempt at this failed. Declared first,
                            // widthIn narrows the constraint and fillMaxWidth
                            // then fills the already-narrowed one.
                            //
                            // BottomCenter on the parent centres the result, so
                            // no extra alignment is needed.
                            .widthIn(max = CHAT_MAX_CONTENT_WIDTH)
                            .fillMaxWidth()
                            .onGloballyPositioned { toolBarHeightPx = it.size.height }
                            .padding(horizontal = 12.dp)
                            .padding(bottom = FloatingToolBarMetrics.WRAPPER_BOTTOM_PADDING),
                    ) {
                        Column {
                        FloatingToolStatusBar(
                            toolBlocks = lastToolBlocks,
                            // [T-android-stop-late-write] Same per-tool stop
                            // as the message-list pill, for the shown block.
                            onStop = { blockId -> viewModel.stopTool(blockId) },
                            onOpenTerminalWithCommand = onOpenTerminalWithCommand,
                            // T261: route detail open through the same VM
                            // state as in-list pills so both surfaces share
                            // one always-mounted sheet instance.
                            onOpenDetail = { viewModel.openToolDetail(it) },
                        )
                        }
                    }
                } else {
                    SideEffect { toolBarHeightPx = 0 }
                }

                // [T-android-tts-capsule] Floating speech-player control for
                // "Read replies" TTS — expand/compact capsule with mute, model
                // switch and speed cycling. Mounted LAST in this Box so it
                // draws above the list, the FABs and the floating tool bar
                // (iOS mounts its SpeechPlayerControl at app root; chat-screen
                // scope is the Android first pass).
                // [T-android-tts-capsule-avoid] toolBarHeightPx is the same
                // measurement bottomReserve uses — the capsule lifts above the
                // floating tool bar instead of covering its trailing edge.
                // [T-android-tts-capsule-avoid-fabs] The scroll FABs share the
                // capsule's bottom-end corner and OVERLAPPED it (user report:
                // capsule stacked on the jump-to-user-message / scroll-to-
                // bottom buttons). Mirror their exact placement math — same
                // visibility predicates, same base offsets as the FAB blocks
                // below — so the capsule clears the TOP of whatever part of
                // the FAB stack is currently visible, and drops back when the
                // FABs hide. This is the Android stand-in for iOS's
                // protectedRects: derived from the same layout constants
                // instead of measured rects, which keeps it deterministic.
                val upFabVisible = messages.isNotEmpty() && !isNearBottom.value
                val downFabVisible =
                    userScrolledAway && contentOverflows.value && messages.isNotEmpty()
                val fabBaseDp = if (lastToolBlocks.isNotEmpty()) 80.dp else 8.dp
                val fabStackTopDp = when {
                    upFabVisible -> fabBaseDp + 46.dp + 36.dp
                    downFabVisible -> fabBaseDp + 36.dp
                    else -> 0.dp
                }
                com.openminis.app.ui.chat.voice.SpeechPlayerCapsule(
                    bottomObstructionPx = toolBarHeightPx,
                    additionalObstructionDp = fabStackTopDp,
                    onEditProvider = onEditProviderClick,
                )

                // T261: tool-detail sheet hoisted out of LazyColumn item
                // scope. Visibility driven by ViewModel state so streaming /
                // pill-disposal / new-tool emissions can't snap it shut.
                // existence guard auto-closes the sheet when the underlying
                // block disappears (T258 retry-preserve removes in-flight
                // tools, clearChat, etc.). Reuses lastToolBlocks (already
                // computed above) so we don't traverse messages twice.
                val selectedToolDetailId by viewModel.selectedToolDetailId.collectAsState()
                LaunchedEffect(selectedToolDetailId, lastToolBlocks) {
                    val id = selectedToolDetailId ?: return@LaunchedEffect
                    if (lastToolBlocks.none { it.id == id }) viewModel.closeToolDetail()
                }
                val selectedToolBlock = selectedToolDetailId?.let { id ->
                    lastToolBlocks.firstOrNull { it.id == id }
                }
                // [T-agent-tool-sheet-unified] The agent block is a tool like
                // any other: every entry point opens the same ToolDetailSheet
                // (HelperDetailContent inside); the child transcript is reached
                // from the sheet's chat-bubble button.
                if (selectedToolBlock != null) {
                    val initialIdx = lastToolBlocks
                        .indexOfFirst { it.id == selectedToolBlock.id }
                        .coerceAtLeast(0)
                    ToolDetailSheet(
                        toolBlocks = lastToolBlocks,
                        initialIndex = initialIdx,
                        onDismiss = { viewModel.closeToolDetail() },
                        onOpenTerminalWithCommand = onOpenTerminalWithCommand,
                        onOpenBrowserForUrl = { url ->
                            viewModel.closeToolDetail()
                            viewModel.openBrowserSheetForUrl(url)
                        },
                        onOpenAgentTranscript = { childId ->
                            viewModel.closeToolDetail()
                            onOpenAgentTranscript(childId)
                        },
                    )
                }
                // [T-p2-agent-callback] A tapped callback card opens the same
                // sheet over a synthetic delegate block carrying its payload.
                callbackDetailBlock?.let { block ->
                    ToolDetailSheet(
                        toolBlocks = listOf(block),
                        initialIndex = 0,
                        onDismiss = { callbackDetailBlock = null },
                        onOpenAgentTranscript = { childId ->
                            callbackDetailBlock = null
                            onOpenAgentTranscript(childId)
                        },
                    )
                }

                // [T-android-scroll-fab-content-inset] Keep the two scroll
                // buttons on the conversation's right edge, not the pane's.
                //
                // They are BottomEnd-aligned in the same Box as the message
                // list, so a fixed end padding pins them to whatever the pane
                // happens to be. Once the content gained a 900dp cap and
                // centred itself, that left them stranded far outside the text
                // on a tablet. Adding back half the leftover width puts them on
                // the column's edge instead, so they track it at any pane
                // width.
                //
                // Zero on a phone: the pane is narrower than the cap, leftover
                // is 0, and the padding stays the original 12dp.
                val fabEndInset = with(LocalDensity.current) {
                    val leftover = chatPaneWidthPx.toDp() - CHAT_MAX_CONTENT_WIDTH
                    if (leftover > 0.dp) leftover / 2 else 0.dp
                }

                // Scroll-to-bottom FAB (iOS: circle chevron.down, bottom-right)
                // T138 phase 2 v3: show on user-scroll intent, not transient
                // layout state. Otherwise the FAB flickers whenever multi-tool
                // emissions briefly bump the bottom item off-screen during
                // re-anchoring.
                //
                // T170: gate also on `contentOverflows` so short sessions
                // (one Q+A on a tall screen) never flash the FAB if an IME
                // animation produces a synthetic drag-stop. iOS gets this
                // for free via `maxOffset > 0`; Compose needs the explicit
                // check.
                // [T-android-scrollbtn-turn-walk] Floating up-button. Visibility
                // is now the SHARED `!isNearBottom` condition (iOS dcdec3c5),
                // replacing the separate isFarFromTop && isFarFromBottom
                // middle-region gate: both floating buttons now appear together
                // on the same signal, which is what the iOS refactor converged
                // on. Sits ABOVE the scroll-to-bottom button (same BottomEnd
                // anchor, extra bottom padding = down-button height 36dp + 10dp
                // spacing). Tapping walks BACK one user turn at a time rather
                // than jumping to the oldest message.
                if (messages.isNotEmpty() && !isNearBottom.value) {
                    val upBaseBottom = if (lastToolBlocks.isNotEmpty()) 80.dp else 8.dp
                    androidx.compose.material3.FilledIconButton(
                        onClick = {
                            // [T-android-updown-fab-asymmetry] Arm the same flag a
                            // finger-drag would. The down-button is gated on
                            // `userScrolledAway`, which ONLY the drag handlers set
                            // — and `scrollToPreviousUserTurn` moves the viewport
                            // with `listState.scrollToItem` (instant, not
                            // animated), so `isScrollInProgress` never toggles and
                            // the fling-settle re-arm below never runs either.
                            // Result: walking up with this button left the user
                            // far from the bottom with NO way back except a manual
                            // drag. Measured (ScrollFAB2 trace):
                            //   up=true down=false | nearBottom=false scrolledAway=false
                            // The down-button already does the symmetric reset
                            // (`userScrolledAway = false`); this is its mirror.
                            userScrolledAway = true
                            coroutineScope.launch { scrollToPreviousUserTurn() }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp + fabEndInset, bottom = upBaseBottom + 46.dp)
                            .shadow(4.dp, CircleShape)
                            .size(36.dp),
                        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                            containerColor = ChatColors.inputBg,
                            contentColor = ChatColors.primaryText,
                        ),
                    ) {
                        Icon(
                            // Matches iOS's `arrow.up.to.line` (AIChatView.swift:2501):
                            // an arrow pointing at a top line reads as "jump to a top
                            // anchor" for the turn-walk, and keeps this button visually
                            // distinct from the down button's plain chevron.
                            imageVector = Icons.Default.VerticalAlignTop,
                            contentDescription = "Scroll to previous message",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                if (userScrolledAway && contentOverflows.value && messages.isNotEmpty()) {
                    val fabBottomPadding = if (lastToolBlocks.isNotEmpty()) 80.dp else 8.dp
                    androidx.compose.material3.FilledIconButton(
                        onClick = {
                            // [T-android-scroll-fab-down-stuck] Clear the
                            // scrolled-away intent SYNCHRONOUSLY on tap — that
                            // alone hides the FAB (its gate is userScrolledAway).
                            // Don't rely on the at-bottom auto-reset LE
                            // (`isNearBottom && userScrolledAway → false`): on a
                            // long reverseLayout session scrollToItem(0,0) can
                            // settle on a non-zero firstVisibleItemIndex while
                            // unmeasured items resolve (logged: FAB-DOWN tap left
                            // firstIdx=41/60, canBwd=false), so isNearBottom stays
                            // false, the auto-reset never fires, and the FAB was
                            // stuck visible. The user tapped "go to bottom" — the
                            // intent is unambiguous, so reset directly.
                            userScrolledAway = false
                            // [T-android-scrollbtn-turn-walk] Jumping to the
                            // bottom resets the up-button's turn-walk (iOS does
                            // the same in its forceScrollToBottom handler).
                            lastJumpedUserId = null
                            coroutineScope.launch {
                                tracedScrollToItem("FAB-DOWN", 0, 0)
                                // Second pin after a frame: the first scroll may
                                // land short while late-measuring items shift the
                                // true bottom; re-issue once layout settles.
                                kotlinx.coroutines.delay(100)
                                tracedScrollToItem("FAB-DOWN/settle", 0, 0)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp + fabEndInset, bottom = fabBottomPadding)
                            .shadow(4.dp, CircleShape)
                            .size(36.dp),
                        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
                            containerColor = ChatColors.inputBg,
                            contentColor = ChatColors.primaryText,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Scroll to bottom",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // T51 / T185: the "Move to…" capsule was previously rendered
                // here, on top of the message list. After the user actually
                // sends the share-injected turn, the capsule was overlapping
                // the user-message bubble area and obscuring attachment chips.
                // Moved to the composer's top-right corner — see the Box
                // overlay around the input Column below, mirroring iOS
                // AIChatView.swift:1817 (.overlay(alignment: .topTrailing)).

                // T-chat-title-pill: sticky session title overlay. Sits
                // above the LazyColumn (top-center), animates in once the
    }
}
