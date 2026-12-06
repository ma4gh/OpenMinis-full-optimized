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
import com.openminis.app.plugin.ConfirmationTicketCenter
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

// iOS ChatColors equivalent
internal val ToolCheckColor = Color(0xFF34C759) // iOS .green
internal val ToolErrorColor = Color(0xFFFF3B30) // iOS .red
internal val ToolCancelColor = Color(0xFFFFCC00) // iOS .yellow
// Memory tool accent — matches iOS `.pink` on SF Symbols.
internal val ToolMemoryAccent = Color(0xFFFF2D55)
// Sparkle gradient colors (iOS uses linear gradient)
internal val SparkleColor1 = Color(0xFFB8B096) // rgb(0.72, 0.69, 0.59)
internal val SparkleColor2 = Color(0xFF99998C) // rgb(0.6, 0.6, 0.55)

// T129: cap photo/video and file pickers at 50 items per launch. Above this
// count Android's PickMultipleVisualMedia silently truncates anyway, but our
// document picker has no native cap — so we apply the same limit on both
// sides and toast the user when their selection is trimmed. Mirrors iOS
// PHPickerConfiguration.selectionLimit = 50.
internal const val ATTACHMENT_PICK_LIMIT = 50

/**
 * [T-android-send-no-autoscroll-behind-preview] Follow-grace window after a
 * user message append: within it the reserve-change pin bypasses the
 * isNearBottom gate (send intent is unambiguous; the freshly-inserted rows
 * make the live anchor transiently read "not at bottom").
 */
internal const val SEND_FOLLOW_GRACE_MS = 2_000L

// [T-android-stream-end-arm-race] How long after streaming→idle the
// position-driven userScrolledAway net stays suppressed, so the final
// markdown reflow (which lands ~100-150 ms after _isStreaming clears and
// changes row heights just like streaming growth did) cannot arm the flag
// and neuter the stream-end re-pin. Comfortably covers the settle LE's own
// 220 ms delay plus its 900 ms verification pass.
private const val STREAM_END_ARM_GRACE_MS = 1_500L


/**
 * [T-slash-picker-fixed-height port from iOS 73f1b94a] Locked popup
 * height for the slash and mention pickers: up to 4 rows are visible,
 * any overflow scrolls. Computed as `rowHeight * visibleRows + 8dp`.
 * [T-android-slash-menu-density] Rows were tightened (vertical padding
 * 10→7dp) so rowHeight ≈ 42dp covers a 14sp title + 11sp subtitle + 7dp
 * vertical padding; 42*4 + 8 ≈ 176dp. Keeps 4 rows visible with no extra
 * blank space at the bottom.
 *
 * This is the height at the DEFAULT font scale only — see
 * [slashPickerHeight], which is what the pickers actually use.
 */
private val SLASH_PICKER_FIXED_HEIGHT: Dp = 176.dp

/**
 * Upper bound for [slashPickerHeight]. At the largest accessibility font
 * sizes an honestly-scaled 4-row band would grow past 300dp and the popup
 * would cover most of a small screen, pushing the composer out of reach.
 * Past this point the band stops growing and the rows scroll instead —
 * which is the same fallback overflow already uses.
 */
private val SLASH_PICKER_MAX_HEIGHT: Dp = 280.dp

/**
 * [T-android-slash-picker-fontscale] The picker band's height, scaled with
 * the system font size.
 *
 * Why this is not a constant any more: the row's text is sized in `sp`, so
 * at fontScale > 1 a 14sp title and 11sp subtitle render TALLER than the
 * 14dp+11dp the fixed 176dp band was budgeted against, while the band
 * itself — being `dp` — does not move, so the last visible row gets
 * clipped mid-glyph. Reported on a Xiaomi 23127PN0CC (Android 16) whose
 * display defaults to a font scale above 1.0.
 *
 * Measured on a Pixel 4a (density 2.75) while fixing this, and worth
 * recording because it contradicts the constant's own arithmetic: the
 * real row pitch is ~61.7dp, not the ~42dp the 176dp figure assumes. So
 * the band only ever showed ~2.8 rows, and the third row's subtitle was
 * already clipped at fontScale 1.0 — font scaling makes an existing bug
 * worse rather than causing it. The 4-row budget is therefore aspirational
 * at every scale; this function keeps the same intent (and the same
 * default-scale pixels) while letting the band grow with the text, and
 * deliberately does NOT re-lock the default-scale height to ~256dp, which
 * would fit 4 real rows but is a visual change nobody asked for.
 *
 * The scaling is applied to the TEXT portion only, because that is the
 * only part that scales: the 7dp vertical padding and the 18dp leading
 * icon are `dp` and stay put. Modelling the row as
 * `max(textHeight, iconHeight) + padding` mirrors the `Row`'s own
 * `CenterVertically` measurement, so the band tracks what is actually
 * drawn instead of a second, independent guess at it.
 *
 * At fontScale 1.0 this returns [SLASH_PICKER_FIXED_HEIGHT] verbatim, so
 * the default-font layout is byte-identical to before — the computed path
 * is only consulted when the user has actually scaled their font up.
 */
/**
 * [T-android-chat-max-content-width] Reading-measure cap for the conversation
 * and the composer on a wide window.
 *
 * 900dp verbatim from iOS `AIChatView.maxContentWidth`, which returns 900 in the
 * regular horizontal size class and nil in compact. The unit maps directly: an
 * iOS point and an Android dp are both 1/160 inch at baseline density, so the
 * two platforms cap at the same physical measure.
 *
 * No explicit compact branch is needed to match "nil when compact": `widthIn`
 * is an upper bound, so on any window narrower than this — every phone, and a
 * tablet's list pane — it is inert and the content still fills the width.
 */
internal val CHAT_MAX_CONTENT_WIDTH = 900.dp

@Composable
internal fun slashPickerHeight(
    titleSp: TextUnit = 14.sp,
    subtitleSp: TextUnit = 11.sp,
    verticalPadding: Dp = 7.dp,
    iconSize: Dp = 18.dp,
): Dp {
    val fontScale = LocalDensity.current.fontScale
    if (fontScale <= 1f) return SLASH_PICKER_FIXED_HEIGHT

    val density = LocalDensity.current
    return with(density) {
        // Compose applies a ~1.2x line-height multiplier to a bare
        // fontSize; the two Text rows are maxLines=1 so each contributes
        // exactly one line.
        val textHeight = (titleSp.toDp() + subtitleSp.toDp()) * 1.2f
        val rowHeight = maxOf(textHeight, iconSize) + verticalPadding * 2
        (rowHeight * SLASH_PICKER_VISIBLE_ROWS + 8.dp)
            .coerceIn(SLASH_PICKER_FIXED_HEIGHT, SLASH_PICKER_MAX_HEIGHT)
    }
}

/** Rows visible in the picker band before it starts scrolling. */
/**
 * [T-android-fab-up-anr] How many viewport-sized probes the scroll-to-previous-
 * turn fallback may spend hunting an off-screen row.
 *
 * Each probe is a synchronous `scrollToItem`, i.e. a full Compose measure and
 * layout on the main thread. The old value was 200, which on a long sub-agent
 * conversation exceeded the 5s input-dispatch deadline and ANR'd on the tap.
 * The primary resolution path is now a key->index map lookup, so this only
 * covers the brief window before a flatten has published one.
 */
private const val MAX_FAB_UP_SEEK_PROBES = 12

private const val SLASH_PICKER_VISIBLE_ROWS = 4

/**
 * Draw a thin scroll thumb on the right edge of a [LazyColumn] (or any
 * scrollable) so the user can see at a glance that the list overflows
 * and is scrollable — mirrors iOS `.scrollIndicators(.visible)` which
 * Compose does not provide out of the box for LazyColumn.
 *
 * The thumb fades in while scrolling / shortly after, similar to the
 * platform scrollbar.
 */
internal fun Modifier.verticalScrollbar(
    listState: androidx.compose.foundation.lazy.LazyListState,
    width: Dp = 3.dp,
    color: Color = Color(0x55888888),
): Modifier = this.then(Modifier.drawWithContent {
    drawContent()
    val layoutInfo = listState.layoutInfo
    val totalItems = layoutInfo.totalItemsCount
    val visibleItems = layoutInfo.visibleItemsInfo
    if (totalItems == 0 || visibleItems.isEmpty()) return@drawWithContent
    if (visibleItems.size >= totalItems &&
        visibleItems.first().index == 0 &&
        visibleItems.last().index == totalItems - 1 &&
        visibleItems.first().offset >= 0
    ) {
        // Fully visible, no scroll possible — no thumb.
        return@drawWithContent
    }
    val firstIndex = visibleItems.first().index
    val firstOffsetPx = visibleItems.first().offset.toFloat()
    val avgItemSize = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val totalContentPx = avgItemSize * totalItems
    val viewportHeight = this.size.height
    if (totalContentPx <= viewportHeight || avgItemSize <= 0f) return@drawWithContent
    val scrollOffsetPx = firstIndex * avgItemSize - firstOffsetPx
    val thumbHeight = (viewportHeight * (viewportHeight / totalContentPx)).coerceAtLeast(24f)
    val maxScroll = (totalContentPx - viewportHeight).coerceAtLeast(1f)
    val maxTop = (viewportHeight - thumbHeight).coerceAtLeast(0f)
    val thumbTop = (scrollOffsetPx / maxScroll * maxTop).coerceIn(0f, maxTop)
    val widthPx = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = androidx.compose.ui.geometry.Offset(this.size.width - widthPx - 1f, thumbTop),
        size = androidx.compose.ui.geometry.Size(widthPx, thumbHeight),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(widthPx / 2, widthPx / 2),
    )
})

// [T-android-tool-autoscroll] Combined signal for the streaming auto-follow
// LaunchedEffect. data class so distinctUntilChanged uses structural equality
// — any field flip propagates a tick. Per-block (id, kind, status, length)
// folded into [blockSig] (FNV-1a 64-bit hash) so a RUNNING→SUCCESS flip on a
// tool block, a new block appearing (id flips), or a kind change all wake the
// collector even when growth/size/awaiting alone would have stayed equal.
private data class ScrollFollowKey(
    val lastIndex: Int,
    val growth: Long,
    val toolBlockCount: Int,
    val awaiting: Boolean,
    val blockSig: Long,
)

@OptIn(ExperimentalMaterial3Api::class, kotlinx.coroutines.FlowPreview::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    sessionId: String,
    chatRepository: ChatRepository,
    providerRepository: ProviderRepository,
    memoryRepository: MemoryRepository? = null,
    skillRepository: com.openminis.app.data.repository.SkillRepository? = null,
    mcpRepository: com.openminis.app.data.repository.MCPRepository? = null,
    onBack: () -> Unit,
    /**
     * [T-android-tablet-split] True when this chat is rendered as the DETAIL
     * pane beside the session list. The back arrow is suppressed then: it means
     * "return to the list", and the list is already on screen, so the arrow has
     * nowhere meaningful to go. SwiftUI's NavigationSplitView omits the
     * detail-column back button for the same reason; ListDetailPaneScaffold
     * does not, so it has to be done by hand.
     */
    isTwoPane: Boolean = false,
    /**
     * [T-android-tablet-sidebar-collapse] Show/hide the session list, or null
     * when there is nothing to toggle.
     *
     * Two-pane frees up the navigation slot (the back arrow means "return to
     * the list", which is pointless while the list is visible), and that slot
     * is exactly where a user looks for the list. So the collapse control
     * takes it over rather than being added somewhere new.
     */
    onToggleSidebar: (() -> Unit)? = null,
    /** Whether the list is currently hidden — decides which way the icon points. */
    sidebarCollapsed: Boolean = false,
    /** [T-new-chat-menu-entry] "New Chat" from the chat "..." menu: caller
     *  navigates to a fresh draft chat (same funnel as the session list's
     *  new-chat button), replacing this chat on the back stack. */
    onNewChat: () -> Unit = {},
    onOpenTerminal: () -> Unit = {},
    /** Open the in-app terminal with [command] pre-filled at the prompt
     *  (no trailing newline — the user reviews and presses Enter manually).
     *  Wired to the top-right Terminal button on a shell_execute ToolDetailSheet. */
    onOpenTerminalWithCommand: (command: String) -> Unit = {},
    /** [T-p2-agent-series] Open the full-screen read-only transcript of an
     *  agent's child session (from the tool sheet's chat-bubble button). */
    onOpenAgentTranscript: (childSessionId: String) -> Unit = {},
    /** "Move to…" capsule (T51): called when the user picks a target session
     *  from MoveToSessionSheet after a share-injected turn. The caller is
     *  responsible for navigating; this screen has already stashed the
     *  pending transfer in [ChatViewModelStore.stashPendingTransfer]. */
    onMoveToSession: (sessionId: String) -> Unit = {},
    onBrowseChatFiles: () -> Unit = {},
    /** [T-minis-folder-link] Open the chat file browser at a Linux folder path. */
    onBrowseChatFolder: (String) -> Unit = {},
    /** T150: open FilePreviewScreen for a non-image attachment in a user bubble. */
    onPreviewAttachment: (com.openminis.app.ui.sandbox.FileItem) -> Unit = {},
    /** [T-android-modelpicker-group-edit] Navigate to the Model Groups
     *  management screen — wired to the "Edit" button on the model picker's
     *  Model Groups section header. */
    onModelGroupsClick: () -> Unit = {},
    /** [T-android-picker-provider-edit] Open one provider instance's settings —
     *  wired to the edit button on each provider section of the model picker. */
    onEditProviderClick: (instanceId: String) -> Unit = {},
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // Scoped to a process-level per-session ViewModelStore (ChatViewModelStore)
    // so the ViewModel and its viewModelScope survive:
    //   - configuration changes (rotation — NavBackStackEntry still alive)
    //   - leaving the chat screen via popBackStack (NavBackStackEntry destroyed)
    // The VM is released only when the session is deleted (see SessionListViewModel).
    val viewModel: ChatViewModel = viewModel(
        viewModelStoreOwner = ChatViewModelStore.ownerFor(sessionId),
        factory = ChatViewModel.factory(
            sessionId = sessionId,
            chatRepository = chatRepository,
            providerRepository = providerRepository,
            appContext = context.applicationContext,
            memoryRepository = memoryRepository,
            skillRepository = skillRepository,
            mcpRepository = mcpRepository,
        ),
    )
    // [UI-261023-07] While this chat is in the foreground it is being read:
    // clear its unread dot, and keep a turn that ends now from raising one.
    val unreadLifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(viewModel, unreadLifecycleOwner) {
        val token = Any()
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME ->
                    com.openminis.app.service.SessionUnreadStore.startViewing(token) { viewModel.currentSessionId }
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE ->
                    com.openminis.app.service.SessionUnreadStore.stopViewing(token)
                else -> Unit
            }
        }
        unreadLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            unreadLifecycleOwner.lifecycle.removeObserver(observer)
            com.openminis.app.service.SessionUnreadStore.stopViewing(token)
        }
    }
    // [T-android-larky-longsession-followup] Consume the tail-windowed
    // view instead of the canonical full list. For sessions with ≤300
    // messages this is the SAME reference (zero overhead); for longer
    // sessions (Larky's 600+) it caps at INITIAL_VISIBLE_MESSAGE_CAP and
    // grows in steps when the user reaches the top via [viewModel.loadOlderMessages].
    // Callers needing the full history (compact / fork / regenerate / send)
    // continue to read viewModel.messages directly inside the VM.
    val messages by viewModel.uiMessages.collectAsState()
    val isStreaming by viewModel.isStreaming.collectAsState()
    // [T-android-jankdiag] Tag frame summaries with "a reply is streaming".
    LaunchedEffect(isStreaming) { com.openminis.app.diagnostics.JankDiag.setStreaming(isStreaming) }
    // [T-android-jankdiag] A chat opens inside the sessions route on a phone: name it.
    DisposableEffect(sessionId) {
        com.openminis.app.diagnostics.JankDiag.enterScreen("chat")
        onDispose { com.openminis.app.diagnostics.JankDiag.leaveScreen("chat") }
    }
    val availableGroups by viewModel.availableGroups.collectAsState()
    val selectedGroupId by viewModel.selectedGroupId.collectAsState()
    // [P0-1] showBrowserSheet / showMemorySheet / memoryToolRecords 已移到
    // ChatSheetHost（本文件末尾）里收集，不再触发整屏重组。
    val snackbarHostState = remember { SnackbarHostState() }

    // [T-android-voice-panel] Shared 3-stage RECORD_AUDIO permission flow
    // (system dialog → post-DENY poll → in-app settings gate). Extracted from
    // the mic button's triggerVoiceInput so the inline voice panel can request
    // the same way. Returns true when granted.
    // Hoisted to ChatViewModel so it survives ChatScreen disposal/recomposition
    // across forward navigation (file preview, env vars, etc.); see
    // ChatViewModel.listState for the why.
    val listState = viewModel.listState
    // [T-user-ask-resolved-expand] Lets a card or a folded tool row the user
    // opens or shuts keep its top in place in this reverseLayout list (iOS
    // e563158e2). Created here so the bottom drift snap below can stand down
    // while it works ([T-toggle-anchor-snap-yield]).
    val toggleAnchorScope = rememberCoroutineScope()
    val toggleAnchor = remember(listState) { ChatToggleAnchor(listState) }
    toggleAnchor.scope = toggleAnchorScope
    // [T-android-voice-viewport-context] The rows the chat list is rendering,
    // for voice correction's on-screen context. Filled next to `flatItems`.
    val voiceScreenItems = remember(sessionId) { VoiceScreenItemsHolder() }
    // T325: draft persists on the VM so navigation (e.g. push EnvVars and
    // pop back) doesn't wipe what the user has typed. Mirrors iOS
    // `AIChatView` which binds the composer against `vm.inputText`.
    val inputText by viewModel.inputText.collectAsState()

    // ─── T51: Share Injection + Move-to capsule ───────────────────────
    // Drain any pending share buffered by ShareCoordinator (cold start =
    // bufferVersion already non-zero on first composition; warm start =
    // version increments while the user is mid-session). Runs on every
    // bufferVersion bump.
    ShareInjectionEffect(viewModel = viewModel, sessionId = sessionId)

    // T311: publish "this is the active chat" while ChatScreen is composed,
    // so `minis-config session.*` reads/writes target it. Mirrors iOS
    // `AIChatViewModel.activeSessionId` which is updated on appear / disappear.
    // [T-HANG-DIAG] capture the application context so we can read the
    // current hang count from non-composable scopes below. LocalContext is
    // already used elsewhere in this file via `context`, but DisposableEffect
    // is a non-composable scope so we lift the read up here.
    val tHangDiagAppContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    androidx.compose.runtime.DisposableEffect(sessionId) {
        ChatViewModelStore.setActiveSession(sessionId)
        // [OpenMinis#433] On screen again (back from a pushed page, or reopened
        // by New Chat): no other New Chat may take this draft now.
        ChatViewModelStore.unparkDraft(sessionId)
        // [T-android-stop-late-write] A reopened chat reuses its cached view
        // model, overlay and all: a pill stuck on RUNNING by a turn that is
        // over heals here instead of waiting for a cold start.
        viewModel.healStaleInFlightTools("screen-open")
        // [T-HANG-DIAG] enter / dispose markers around the ChatScreen lifetime
        // so we can correlate "user tapped session X" → loadSession timings
        // and any subsequent hang record. Removable by grepping out
        // `[T-HANG-DIAG]` from this file.
        println(
            "[T-HANG-DIAG] ChatScreen MOUNT session=$sessionId hangCount=" +
                com.openminis.app.diagnostics.HangDetector.currentHangCount(tHangDiagAppContext),
        )
        com.openminis.app.diagnostics.PerfLongCtx.step(sessionId, "chatScreen.mount")
        onDispose {
            println("[T-HANG-DIAG] ChatScreen UNMOUNT session=$sessionId")
            // [T-android-active-session-cas] Compare-and-clear, not a blind null:
            // on a CHAT -> CHAT navigation the NavHost keeps the outgoing screen
            // composed through its exit transition, so the incoming screen's
            // setActiveSession(X) runs FIRST and this dispose lands after it.
            // Nulling unconditionally left the chat on screen unprotected from
            // eviction and made `minis-config session.*` report no session.
            ChatViewModelStore.clearActiveSession(sessionId)
            // [OpenMinis#433] A new chat left with unsent text or attachments
            // keeps them, like an existing session does: the next New Chat for
            // the same model group and folder reopens this draft. Leaving it
            // empty clears its slot. No-op for anything but a New Chat draft.
            // Both layouts land here: the phone's back stack and the two-pane
            // detail swap both dispose this screen.
            ChatViewModelStore.parkDraftIfUnsent(sessionId, viewModel.hasUnsentDraft)
            // T-android-new-chat-empty-residue: drop sessions materialised by
            // a settings toggle (ensureSession via /memory, /thinking, etc.)
            // but never sent a real message. VM guards on streaming + DB count
            // so an in-flight agent or non-empty session is left alone.
            // Skip cleanup on configuration changes (e.g. rotation) — the
            // composable is about to re-mount with the same session and its
            // pending attachments would be lost if we released the ViewModel.
            val activity = context as? android.app.Activity
            if (activity?.isChangingConfigurations != true) {
                viewModel.cleanupIfEmptyOnExit()
            }
        }
    }

    // Hang-detector quiet-period reset: if the user lands on a chat session
    // and stays for 10s without the watchdog firing again, the previous
    // hang count was a transient blip and the breaker can release. The call
    // itself is cheap — early-returns when the count is already zero.
    androidx.compose.runtime.LaunchedEffect(sessionId) {
        kotlinx.coroutines.delay(10_000)
        com.openminis.app.diagnostics.HangDetector.markHealthyTick()
    }

    // Drain any pending Move-to transfer when entering this session — the
    // source ChatScreen stashed (inputText + attachments) into the global
    // ChatViewModelStore.pendingTransfer slot before navigating here.
    androidx.compose.runtime.LaunchedEffect(sessionId) {
        // [T-android-moveto-stash-binding] Pass this screen's session so the
        // store only hands over a stash addressed to it (and drops stale ones).
        val transfer = ChatViewModelStore.consumePendingTransfer(sessionId) ?: return@LaunchedEffect
        com.openminis.app.logging.AppLogger.info(
            "ChatScreen",
            "[MoveTo] draining transfer into session=$sessionId text=${transfer.inputText.length}ch attachments=${transfer.attachments.size}",
        )
        // Clear any stale unsent attachments on the target session before
        // injecting (mirrors iOS injectPendingTransferIfNeeded).
        viewModel.clearAttachments()
        if (transfer.inputText.isNotEmpty()) {
            val sep = if (inputText.isNotEmpty()) "\n" else ""
            viewModel.setInputText(inputText + sep + transfer.inputText)
        }
        for (a in transfer.attachments) viewModel.addAttachment(a)
        // [T-android-moveto-empty-content] The move is done: the content now
        // belongs to this chat like anything typed here, so no "Move to…"
        // capsule follows it in (iOS injectPendingTransferIfNeeded does not
        // set hasInjectedShareContent either). It used to re-arm the capsule
        // here, so the button jumped along with every move.
    }

    // Mirrors `inputText` for the BasicTextField but tracks selection so we
    // can position the cursor (e.g. AFTER the leading "/" when the slash
    // button inserts it) — a plain String overload would reset cursor to 0
    // on every external write.
    // T217-2: suppress IME commits arriving briefly after send. clearFocus
    // triggers finishComposingText, which makes voice/Pinyin IMEs commit
    // their pending candidate back through onValueChange even after we
    // cleared inputText. Drop those late commits during a short window.
    val lastSendTimeMsState = remember { mutableStateOf(0L) }
    var lastSendTimeMs by lastSendTimeMsState
    // [T-voice-mode-memory-refine-android] True when a voice recording started
    // since the composer was last cleared. The SEND is what commits the mode:
    // mic-start no longer writes "voice" (an accidental mic tap with no send
    // must not flip the default) — instead this flag is consulted on send.
    val voiceUsedSinceClearState = remember { mutableStateOf(false) }
    var voiceUsedSinceClear by voiceUsedSinceClearState
    // Shared by both send paths (send button / Enter): commit the composer
    // mode at send time — "voice" if this composition used voice, otherwise
    // "text" — then reset the tracker for the now-cleared composer.
    val noteSendForInputModePref: () -> Unit = {
        ComposerInputModePrefs.save(context, voice = voiceUsedSinceClear)
        voiceUsedSinceClear = false
        // [T-android-voice-correction] A send is the natural moment to mine
        // typed vocabulary: the message is committed, and the builder's own
        // hourly throttle makes the common case a no-op. Consent-gated and
        // fire-and-forget inside.
        com.openminis.app.speech.correction.VoiceCorrection.mineVocabularyIfNeeded(context)
    }
    // [T-android-send-no-autoscroll-behind-preview] Timestamp of the most
    // recent USER message append, stamped in LE(messages.size) so it covers
    // every origin (send button, Enter, RPC, enqueue-while-streaming). Used
    // as the follow-grace window for the reserve-change pin. Deliberately
    // separate from lastSendTimeMs above — that one also drives the 300ms
    // IME-residue suppression in the composer and must stay UI-send-only.
    val lastUserAppendMsState = remember { mutableStateOf(0L) }
    var lastUserAppendMs by lastUserAppendMsState
    // [T-android-stream-end-arm-race] Timestamp of the last streaming→idle
    // edge. Guards the position-driven userScrolledAway net against the final
    // markdown reflow that lands just after _isStreaming clears.
    var lastStreamEndMs by remember { mutableStateOf(0L) }
    // [T-android-stream-follow-deadband] Last distance-from-bottom the streaming
    // follow loop acted on, and when that distance last GREW. A shrinking
    // distance means the content got shorter mid-stream — almost always inline
    // markdown re-measuring (an inline-code chip closing changes the line's
    // height), not the user's content actually moving. See StreamFollowDeadband.
    var followLastDistPx by remember { mutableStateOf(0f) }
    var followLastGrowMs by remember { mutableStateOf(0L) }
    val inputFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }

    val coroutineScope = rememberCoroutineScope()

    var showModelPicker by remember { mutableStateOf(false) }
    // [T-android-picker-provider-edit] Reopen the picker after a hand-off to
    // a provider's settings or Model Groups (iOS shows those over the picker).
    val reopenModelPickerOnResume = com.openminis.app.ui.components.rememberReopenOnResume {
        showModelPicker = true
    }
    // [T-android-modelpicker-stuck-ripple] Interaction source for the navbar
    // model-picker row, owned here so the press can be drained when the picker
    // closes. See the clickable's comment for why the release never arrives on
    // its own.
    // [T-android-modelpicker-stuck-ripple] The row owns an InteractionSource
    // that is REPLACED whenever the picker closes, rather than one whose
    // presses we try to cancel individually.
    //
    // Why replacement: opening the picker puts a modal sheet over this row, so
    // the pointer's UP never reaches the clickable — Compose emits
    // PressInteraction.Press with no matching Release and the ripple stays
    // lit, still visible after the sheet closes as a permanent grey highlight.
    //
    // The obvious fix (collect the interactions, remember the open presses,
    // emit Cancel for each on close) does NOT work reliably, and shipping it
    // was the first attempt: MutableInteractionSource's flow has replay=0 and
    // the collector is started by a LaunchedEffect coroutine, so a Press that
    // lands before that coroutine is dispatched is never observed. The
    // bookkeeping list is then empty, no Cancel is emitted, and the ripple
    // stays exactly as stuck as before — while the ripple's own internal
    // subscriber, registered during composition, did see it.
    //
    // Handing the clickable a brand-new source drops every interaction the old
    // one was holding, with no dependence on collector timing.
    var modelPickerInteractionGeneration by remember { mutableIntStateOf(0) }
    val modelPickerInteraction = remember(modelPickerInteractionGeneration) {
        MutableInteractionSource()
    }
    LaunchedEffect(showModelPicker) {
        if (!showModelPicker) modelPickerInteractionGeneration++
    }
    // [T-android-thinking-badge-navbar] Whether the thinking-level sheet
    // (opened by tapping the navbar thinking badge) is presented. Mirrors iOS
    // AIChatView.showThinkingLevelSheet.
    var showThinkingLevelSheet by remember { mutableStateOf(false) }
    var showSkillsSheet by remember { mutableStateOf(false) }
    // [T-mcp-integration-android] MCPs-in-Session sheet visibility.
    var showMcpsSheet by remember { mutableStateOf(false) }
    var showTokenUsageSheet by remember { mutableStateOf(false) }
    // T185: Move-to-session sheet visibility. Hoisted to the top of
    // ChatScreen so the trigger (capsule inside the composer) and the
    // sheet body (rendered later in the layout tree) share the same
    // backing state without needing fragile scope wiring.
    var showMoveSheet by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    // [T-android-delete-from-here] Id of the message a pending "Delete From
    // Here" would cut at, or null when no confirmation is open. Holding the
    // id (rather than a boolean plus a separate field) keeps the dialog and
    // its target impossible to desynchronize.
    var deleteFromHereTargetId by remember { mutableStateOf<String?>(null) }
    // [T-android-compact-above] Id of the message a pending "Compact Above"
    // would summarize up to, or null when no confirmation is open. Same
    // id-as-state shape as deleteFromHereTargetId above.
    var compactAboveTargetId by remember { mutableStateOf<String?>(null) }
    // [T-new-chat-menu-entry] Confirmation gate for "New Chat" while the
    // current session is still streaming — stopping the running task needs
    // an explicit confirm; idle sessions skip the dialog entirely.
    var showNewChatStopDialog by remember { mutableStateOf(false) }
    // [T-multi-select-share] The open share picker's request, or null.
    var shareRequest by remember { mutableStateOf<com.openminis.app.ui.chat.share.ChatShareRequest?>(null) }
    val newChatTitle = stringResource(R.string.new_chat)
    // Long-press "Share Chat…" (a message's round preselected) and the "…" menu
    // (nothing preselected) open the same picker.
    val openSharePicker: (String?) -> Unit = { messageId ->
        shareRequest = com.openminis.app.ui.chat.share.buildChatShareRequest(viewModel, messageId, newChatTitle, context)
    }
    // [T-android-enhanced-cache] First-enable confirmation dialog visibility.
    var showEnhancedCacheDialog by remember { mutableStateOf(false) }

    // Bridge VM's slash-command "/clear" request into local Compose state so
    // the menu and slash-command entry points share a single confirmation
    // dialog instance. ack the VM flag immediately to avoid re-firing on
    // recomposition.
    ClearChatConfirmEffect(viewModel = viewModel, onClearRequested = { showClearChatDialog = true })

    OffloadPermissionEffect()

    val tagScroll = "ChatScrollFollow"
    // Scroll wrappers used by every code path that mutates the LazyColumn
    // position. Kept as named lambdas so re-enabling per-call telemetry
    // (during a scroll-positioning regression) is a one-line edit here
    // instead of changing 20+ call sites. Currently silent.
    val tracedScrollToItem: suspend (source: String, idx: Int, off: Int) -> Unit = { source, idx, off ->
        // [T-android-top-drag-jump] Diagnostic for "which programmatic scroll
        // fights the user near the top". Muted via AppLogger's
        // `mutedDebugCategories` rather than deleted, so it can be switched
        // back on in one line — see [T-android-fab-up-anr], which found this
        // firing on a path that could run it hundreds of times in a single
        // frame while eagerly formatting six fields of layout state.
        AppLogger.debug("ScrollSrc") {
            "scrollToItem src=$source idx=$idx off=$off canBwd=${listState.canScrollBackward} firstIdx=${listState.firstVisibleItemIndex} firstOff=${listState.firstVisibleItemScrollOffset} inProgress=${listState.isScrollInProgress}"
        }
        com.openminis.app.diagnostics.StreamJitterProbe.scroll(source, idx)
        runCatching { listState.scrollToItem(idx, off) }
        Unit
    }
    val tracedScrollBy: suspend (source: String, delta: Float) -> Unit = { source, delta ->
        AppLogger.debug(
            "ScrollSrc",
            "scrollBy src=$source delta=$delta canBwd=${listState.canScrollBackward} firstIdx=${listState.firstVisibleItemIndex} firstOff=${listState.firstVisibleItemScrollOffset}",
        )
        runCatching { listState.scrollBy(delta) }
        Unit
    }
    // T-android-jank-profile: gate verbose scroll telemetry behind a constant
    // so every snapshotFlow / derivedStateOf body in this file can cheaply
    // skip the AppLogger.debug call (which builds a long format string and
    // writes a daily log file). Flip locally when debugging scroll behavior.
    val verboseScrollLogs = false

    // ─── T120: scroll-follow rewrite (supersedes T66 / T92 / T99 / T100 / T101 / T112) ───
    //
    // Five iterations of "fight the LazyColumn" (anchor lock, fling-settle
    // gate, isStreaming/lastToolCount/lastAwaiting force-follow LEs) never
    // truly stopped the streaming jitter. The pattern that works
    // for a Compose chat list:
    //
    //   1. Trust reverseLayout's native bottom anchor — do not call
    //      scrollToItem(0) on every streaming token.
    //   2. Auto-scroll only on TERMINAL events (user sends, IME opens,
    //      stream finishes) — never per-token.
    //   3. Treat "user scrolled away" as a derived value of the current
    //      list position, not a stateful flag mutated by a gesture flow.
    //   4. Provide a JumpToBottom FAB as the universal escape hatch
    //      (already present in this file).
    //
    // What was removed
    //   - Anchor-lock LaunchedEffect (T92 / T99 / T112) — Compose's
    //     reverseLayout already keeps a fixed item anchored, the lock
    //     was fighting that.
    //   - userScrolledAway state mutation in two snapshotFlow collectors —
    //     replaced by a single derivedStateOf<Boolean>.
    //   - LE(isStreaming) edge force-follow.
    //   - LE(lastToolCount) force-follow.
    //   - LE(lastAwaiting) force-follow.
    //   - LE(bottomReserve) inside the toolbar block.
    //   - LE(messages.size) for assistant/tool/system rows — only the
    //     user-send branch survives, because sending is the one event
    //     where "follow the new turn" is unambiguously the user's intent.
    //
    // What stayed
    //   - User-action scroll calls at the send button, retry buttons,
    //     and the JumpToBottom FAB — those are direct user intent.
    //   - reverseLayout=true on the LazyColumn — handles "stick to
    //     bottom while user is at bottom" natively.

    // T128: tightened from 90 dp to 32 dp.
    // 90 dp made the JumpToBottom FAB appear well before the user had
    // really left the bottom — users reported the "Quick to bottom" button
    // appearing too often. 32 dp is roughly half the floating tool-bar height, so the
    // visual definition of "at bottom" lines up with what the user sees.
    val nearBottomThresholdPx = with(LocalDensity.current) { 32.dp.toPx() }
    // T138 phase 2 v3: ground-truth bottom test via layoutInfo. If
    // LazyList currently renders the visual-bottom item (data-index 0
    // under reverseLayout) and its bottom edge sits within `threshold`
    // px of the viewport bottom, the user is visually at the bottom.
    // `firstVisibleItemIndex` is unreliable here: when a single message
    // emission expands into N tool / text flat items, firstVisible
    // drifts by N in one frame (logcat showed jumps of 5+ on a
    // multi-tool turn). Anchor on the rendered set instead.
    val isNearBottom = remember(listState, nearBottomThresholdPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val bottomItem = info.visibleItemsInfo.firstOrNull { it.index == 0 }
            val viewportEnd = info.viewportEndOffset
            val itemBottom = bottomItem?.let { it.offset + it.size } ?: Int.MIN_VALUE
            val gap = viewportEnd - itemBottom
            // T173: when the bottom row is taller than the viewport (e.g. one
            // big assistant message with code blocks), `gap` is permanently
            // hugely negative even when the user is anchored at the bottom —
            // because reverseLayout pins index 0's *bottom* to the viewport
            // bottom, but the item's geometric bottom is below the viewport
            // (it extends downward off-screen in layoutInfo terms). The
            // earlier `gap < threshold` test happened to be true in that
            // case, but it ALSO stayed true as the user scrolled up by
            // thousands of px — settle-after-interaction then snapped them
            // right back. Use the LazyListState anchor instead: under
            // reverseLayout, "at bottom" ⇔ index 0 is the first item AND
            // its scroll offset is within `threshold` px. Any drag upward
            // grows firstVisibleItemScrollOffset past threshold instantly,
            // so the user's intent flips into userScrolledAway.
            val firstIdx = listState.firstVisibleItemIndex
            val firstOff = listState.firstVisibleItemScrollOffset
            // [T-android-scroll-isnearbottom-bug] Anchor authority lives on
            // listState.firstVisibleItem(Index|ScrollOffset). Previous form
            // required `bottomItem != null` too, but during a fresh measure
            // pass visibleItemsInfo can transiently be empty even when the
            // user IS at the bottom (firstIdx=0 / firstOff=0). The empty
            // window read as "not at bottom" and propagated to:
            //   - reserve-change SKIP at the bottom (recovery yank lost)
            //   - scroll-to-bottom FAB shown on a session that's actually
            //     bottom-anchored
            //   - trailing-row pin gated on isNearBottom failing
            // Anchor on firstIdx/firstOff
            // alone — they survive the measure window.
            val result = firstIdx == 0 && firstOff <= nearBottomThresholdPx.toInt()
            // T-android-jank-profile: was logging on every scroll frame (this
            // is a derivedStateOf body — it re-runs when any of
            // listState.layoutInfo / firstVisibleItemIndex /
            // firstVisibleItemScrollOffset / canScrollForward / etc. change,
            // i.e. ~60 times/second during a scroll fling). String-building
            // + file write per frame measurably contributed to scroll jank.
            // Gate behind a debug toggle so the log path stays available for
            // future scroll-debugging sessions but doesn't ship by default.
            if (false) {
                AppLogger.debug(
                    tagScroll,
                    "isNearBottom: bottomVisible=${bottomItem != null} itemBottom=$itemBottom viewportEnd=$viewportEnd gap=$gap threshold=${nearBottomThresholdPx.toInt()} firstVisible=$firstIdx firstOffset=$firstOff canScrollForward=${listState.canScrollForward} canScrollBackward=${listState.canScrollBackward} totalItems=${info.totalItemsCount} visibleItems=${info.visibleItemsInfo.size} isScrollInProgress=${listState.isScrollInProgress} → $result",
                )
            }
            result
        }
    }
    // T170: derived "does content actually overflow the viewport?". Mirrors
    // iOS where `maxOffset > 0` naturally hides the FAB on short sessions.
    // Without this, an IME-driven synthetic drag-stop on a short chat could
    // pin the FAB on screen until the keyboard closed.
    val contentOverflows = remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val viewportSize = info.viewportEndOffset - info.viewportStartOffset
            val canScroll = listState.canScrollForward || listState.canScrollBackward
            val moreItemsThanVisible = info.totalItemsCount > info.visibleItemsInfo.size
            val visibleSum = info.visibleItemsInfo.sumOf { it.size }
            val sumExceedsViewport = visibleSum > viewportSize
            val result = canScroll || moreItemsThanVisible || sumExceedsViewport
            // T-android-jank-profile: gate per-frame derivedStateOf logs.
            if (false) {
                AppLogger.debug(
                    tagScroll,
                    "contentOverflows: canScroll=$canScroll moreItems=$moreItemsThanVisible sumExceeds=$sumExceedsViewport visibleSum=$visibleSum viewport=$viewportSize total=${info.totalItemsCount} visible=${info.visibleItemsInfo.size} → $result",
                )
            }
            result
        }
    }

    // [T-android-scrollbtn-turn-walk] Per-index observed item sizes. These once
    // backed the up-button's isFarFromTop/isFarFromBottom gate (now removed in
    // favour of the shared !isNearBottom condition); they are retained because
    // the streaming-content glide still uses the running average to size its
    // per-frame scroll steps.
    //
    // The list is reverseLayout=true: index 0 is the NEWEST message (visual
    // bottom), the highest index is the OLDEST (visual top).
    // [T-android-scroll-to-first-message] Compose's LazyListLayoutInfo exposes
    // sizes of CURRENTLY visible items only — no contentSize / contentOffset
    // equivalent to iOS's UIScrollView. Earlier estimations (off-screen item
    // count × avg/min visible-item size) misfired badly because one assistant
    // message expands into many FlatChatItems (header, several markdown
    // blocks, tool blocks, typing indicator); the index count balloons out
    // of proportion to actual pixel distance, so the up-button kept popping
    // up right above the input bar when only a tool-block + header lay
    // off-screen.
    //
    // Instead we OBSERVE: every time an item enters the viewport, cache its
    // (index → size). As the user scrolls we accumulate ground truth for
    // every index we've ever seen. Distance to either end then = sum of
    // cached sizes for the off-screen indices we know about, plus the
    // visible items' real partial overhang. Indices we've never seen still
    // contribute zero — that's a strict lower bound, so we can only
    // under-show the button, never flash it near an end.
    val itemSizeByIndex = remember(listState) { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo }
            .collect { vis ->
                for (it in vis) {
                    val cached = itemSizeByIndex[it.index]
                    if (cached == null || cached != it.size) itemSizeByIndex[it.index] = it.size
                }
            }
    }
    // [T-android-scroll-fab-first-entry] Average observed item size, used to
    // estimate the height of indices we've never had on-screen. The pure
    // cache-only approach (b58e9515) was one-sided: belowSum (already-scrolled-
    // past items, cached) worked, but aboveSum summed indices we hadn't reached
    // yet, which are NEVER cached at the moment they're off-screen ABOVE — so
    // aboveSum stayed 0 forever and the up-button never appeared (logged:
    // aboveSum=0 across an entire top-scroll, even with all 68 items eventually
    // cached). Estimating unknown indices by the running average makes BOTH
    // ends symmetric and direction-independent. The average is a real measured
    // mean (not a wild min/avg-of-visible extrapolation that the commit comment
    // warned against), so it tracks actual pixel distance closely enough for a
    // one-viewport threshold.
    val avgItemSize = remember(listState, itemSizeByIndex) {
        derivedStateOf {
            val sizes = itemSizeByIndex.values
            if (sizes.isEmpty()) 0 else sizes.sum() / sizes.size
        }
    }
    // [T-android-scrollbtn-turn-walk] The isFarFromTop / isFarFromBottom pair
    // that used to live here is gone, mirroring iOS dcdec3c5: the up-button's
    // visibility is now the shared `!isNearBottom` condition, so the separate
    // one-viewport-from-both-ends estimation has no remaining consumer.
    // `itemSizeByIndex` / `avgItemSize` above are deliberately KEPT — the
    // streaming glide (LE(streaming-content)) still uses the running average to
    // size its per-frame steps.

    // T138 phase 2 v3: separate "user scrolled away" intent from listState
    // position. isNearBottom flips false during the transient window where
    // new items are inserted at index 0 but listState still anchors on the
    // previous item — that is NOT user intent. Drive auto-follow off
    // `userScrolledAway` which only toggles on real user drags.
    val userScrolledAwayState = remember { mutableStateOf(false) }
    var userScrolledAway by userScrolledAwayState
    // [FIX-261022-07 #443 #472] Keeps what a scrolled-away reader sees in place
    // when the anchor row grows or the keyboard resizes the list (ReadingAnchor.kt).
    val readingAnchor = remember(listState) { ReadingAnchor(listState, toggleAnchor) }
    readingAnchor.readerAway = { userScrolledAway }
    readingAnchor.scope = toggleAnchorScope

    // [T-android-scrollbtn-turn-walk] Up-button turn-walk state, mirroring iOS
    // `lastJumpedUserId` (dcdec3c5). Holds the id of the user message the
    // up-button last jumped to, so a REPEATED tap walks one turn further back
    // instead of re-landing on the same turn. Reset to null whenever the
    // anchoring context changes — manual drag, jump-to-bottom, message-list
    // change, or session switch — so the next tap re-anchors to whatever the
    // user is currently looking at rather than continuing a stale sequence.
    val lastJumpedUserIdState = remember(sessionId) { mutableStateOf<String?>(null) }
    var lastJumpedUserId by lastJumpedUserIdState

    // [T-android-scrollbtn-turn-walk] Content changed (new/removed messages) —
    // the turn-walk anchor may no longer line up, so restart it on the next tap.
    // iOS does this in its snapshot-apply path; on Android the equivalent
    // trigger is the message list itself changing identity/size.
    LaunchedEffect(messages.size) { lastJumpedUserId = null }

    // [T-android-scrollbtn-turn-walk] Up-button action: walk backwards through
    // the conversation one USER turn at a time (iOS `scrollToPreviousUserTurn`).
    // Replaces the old "jump to the very first message":
    //   - First tap: scroll to the user message of the turn the viewport is
    //     currently in (nearest user message at or above the visual top).
    //   - Repeated taps (no intervening drag / new message): each goes one
    //     turn further back.
    //   - Already at the first turn: stay put, no overscroll.
    // A browse action — it must NOT clear `userScrolledAway`, so streaming
    // doesn't yank the user back down after they jump up (same rationale as
    // iOS leaving scrollMode untouched).
    //
    // Index resolution goes through the LazyColumn's stable item KEYS
    // ("user:<id>", set in FlatChatItem.UserBubble) rather than arithmetic on
    // message indices. Two things make raw arithmetic wrong here: one message
    // flattens into MANY rows (header / markdown blocks / tool blocks), and a
    // conditional resume-banner item sits at index 0 ahead of items(), shifting
    // every subsequent index by one. Keys are immune to both.
    // [T-android-fab-up-anr] Position of every flattened row, by item key.
    //
    // Published by the flatten effect that builds `flatItems` (declared far
    // below, inside the LazyColumn's scope) so this function can resolve an
    // OFF-SCREEN target with a map lookup. Without it the only way to find a
    // row was to scroll the viewport onto it and re-read layoutInfo — see the
    // seek loop below for what that cost.
    //
    // A plain snapshot state, not derivedStateOf: it is written once per
    // flatten, and reading it here must not subscribe this lambda to
    // recomposition.
    val flatRowIndexByKey = remember(sessionId) { mutableStateOf<Map<String, Int>>(emptyMap()) }

    val scrollToPreviousUserTurn: suspend () -> Unit = scrollToPreviousUserTurn@{
        val info = listState.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) return@scrollToPreviousUserTurn
        // Ordered oldest → newest list of user-message ids, matching the order
        // the user reads the conversation in.
        //
        // [T-android-fab-up-target] `rendersAsUserBubble()`, not `role ==
        // "user"`. Scheduled-task prompts and sub agent callbacks are written
        // with the user role but render as their own cards, so counting them
        // here aimed the walk at turns that have no `user:` row to land on —
        // the tap then either sat on the wrong content or fell through to
        // RESTORE and looked dead. Reported after sub agent cards shipped,
        // which is when these rows started appearing in quantity.
        val userIds = messages.filter { it.rendersAsUserBubble() }.map { it.id }
        if (userIds.isEmpty()) {
            // No user turns (rare) — fall back to the oldest item (the HIGHEST
            // index; see the orientation note below) so the button is never a
            // dead no-op.
            tracedScrollToItem("FAB-UP/no-user-turns", (info.totalItemsCount - 1).coerceAtLeast(0), 0)
            return@scrollToPreviousUserTurn
        }
        // Row-index orientation — measured on device, not inferred. Earlier
        // rounds of this feature flip-flopped because "reverseLayout=true" was
        // reasoned about instead of observed; the authoritative signal is each
        // visible item's `offset` (its pixel position in the viewport).
        //
        // A real dump (7-turn session, viewport spanning rows 8..23):
        //     idx  offset  kind      msg
        //      11     122  user      c4061ef7  (TURN5)
        //      15     461  user      4e2a5ad2  (TURN4)
        //      19     800  user      bfa090b0  (TURN3)
        //      23    1403  user      345b4a6c  (TURN2)
        //
        // Offset ASCENDS with index, so a HIGHER index sits LOWER on screen; and
        // the turn numbers DESCEND, so a HIGHER index is also OLDER. Both facts
        // hold at once because this list renders newest-at-top.
        //
        // Therefore:
        //   • visual top      = LOWEST visible index   (used here)
        //   • older / "back"  = HIGHER index           (used by the seek below)
        // Conflating those two — assuming the visual top must also be the
        // "back" direction — is what produced the wrong anchor in the previous
        // implementation.
        val topKey = visible.minByOrNull { it.index }?.key as? String
        // Map the top row back to its position in `messages`. Row keys are
        // "<kind>:<messageId>[:extra]", and some kinds append their own suffix
        // after the id (e.g. "mdblock:<id>:text_<id>_0:1"), so the id is the
        // segment between the FIRST and SECOND colon — not everything after the
        // first one.
        val topMessageId = topKey
            ?.split(':')
            ?.getOrNull(1)
            ?.takeIf { it.isNotEmpty() }
        // `messages` is a TAIL WINDOW (ChatViewModel.uiMessages + loadOlderMessages),
        // so the visible top row can belong to a message that is not loaded yet.
        // The top of the viewport is the OLDEST content on screen, so when it
        // resolves to nothing the user is at/above the start of the window —
        // anchor on the oldest loaded message (index 0) and let the walk proceed
        // from there.
        val topMsgIdx = topMessageId
            ?.let { id -> messages.indexOfFirst { it.id == id } }
            ?.takeIf { it >= 0 }
            ?: 0
        // The current turn's anchor = nearest user message AT OR ABOVE the top
        // row (searching backwards through the conversation).
        // [T-android-fab-up-target] Same predicate as `userIds` above — an
        // anchor that is not in that list makes `userIds.indexOf(walkFrom)`
        // return -1, and the walk then starts from the wrong end entirely.
        val currentAnchor = messages.take(topMsgIdx + 1).lastOrNull { it.rendersAsUserBubble() }?.id
            ?: userIds.first()
        // Decide the target — the rule from iOS `scrollToPreviousUserTurn`: if
        // the viewport is already at the anchor we last jumped to (the user has
        // seen this turn's start), step to the previous turn; otherwise land on
        // the current turn's anchor first.
        //
        // Android cannot re-derive the walk position from the viewport the way
        // iOS does, for two independent reasons — so once a walk has started we
        // always continue from `lastJumpedUserId`:
        //
        //  1. A LazyColumn CLAMPS at the end of its content. Near the oldest rows
        //     the target can't reach the top, `currentAnchor` recomputes to the
        //     same turn every tap, and the walk oscillates (device: taps 6/7
        //     flipping bfa090b0 <-> 345b4a6c).
        //  2. Top-aligning the landing (below) deliberately anchors the viewport
        //     on a NEWER row than the target, so the recomputed `currentAnchor`
        //     reads a turn NEWER than the one we just jumped to — the walk then
        //     bounced 9 -> 22 -> 9 -> 22 forever.
        //
        // `lastJumpedUserId` is cleared on drag / jump-to-bottom / new messages /
        // session switch, so this only ever chains genuine repeated taps; the
        // first tap after any of those still anchors off the viewport.
        val walkFrom = lastJumpedUserId?.takeIf { it in userIds } ?: currentAnchor
        val pos = userIds.indexOf(walkFrom)
        val steppedTarget = if (lastJumpedUserId == walkFrom && pos > 0) {
            userIds[pos - 1]
        } else {
            walkFrom
        }
        // [T-android-fab-up-skip-visible] Never "scroll" to a turn the user is
        // already looking at.
        //
        // `currentAnchor` is the nearest user message AT OR ABOVE the viewport
        // top, so when a user bubble is already on screen it IS the anchor —
        // and on the first tap (lastJumpedUserId == null) the target is the
        // anchor itself. The button then scrolls to a bubble that is already
        // visible, which reads as a dead tap: the transcript barely moves and
        // the user has to tap twice to go back one turn.
        //
        // Fix: treat every user turn currently rendered in the viewport as
        // "already seen" and walk further back until we find one that is not.
        // Only fully-visible bubbles count — a turn scrolled half off the top
        // edge is one the user has NOT finished reading, and jumping to it to
        // align its top edge is a genuine, useful move.
        //
        // Visibility is read from the pre-seek layout on purpose: the seek
        // below mutates the viewport, so anything derived afterwards would
        // describe where the search happened to stop, not where the user was.
        val viewportTop = info.viewportStartOffset
        val viewportBottom = info.viewportEndOffset
        val fullyVisibleUserIds: Set<String> = visible
            .asSequence()
            .filter { item ->
                val k = item.key as? String ?: return@filter false
                k.startsWith("user:") &&
                    item.offset >= viewportTop &&
                    item.offset + item.size <= viewportBottom
            }
            .mapNotNull { (it.key as? String)?.removePrefix("user:")?.takeIf { id -> id.isNotEmpty() } }
            .toSet()

        val target = if (steppedTarget in fullyVisibleUserIds) {
            // Walk back (toward older turns = LOWER index in `userIds`, which is
            // ordered oldest → newest) past every turn already on screen. If all
            // of them are visible we stop at the oldest — `scrollToItem` clamps,
            // so this stays a harmless no-op at the start of the conversation
            // rather than an overscroll.
            var i = userIds.indexOf(steppedTarget)
            while (i > 0 && userIds[i] in fullyVisibleUserIds) i--
            userIds[i]
        } else {
            steppedTarget
        }
        // Resolve the target user bubble's row index by its stable key.
        //
        // The flat-item list is built inside the LazyColumn's own scope and is
        // not reachable from here, so an off-screen target has to be found by
        // walking the viewport toward it. Two things make that delicate, and
        // both were observed failing on device before this shape:
        //
        //  1. The seek MUTATES the viewport. The anchor must therefore be
        //     computed BEFORE any seeking (it is — `currentAnchor` above is
        //     derived from the pre-seek layout), or every tap re-anchors to
        //     wherever the previous tap's seek happened to stop and the walk
        //     never advances.
        //  2. A seek that overshoots to the oldest row leaves the list unable
        //     to scroll further; if the target still isn't found we must
        //     RESTORE the original position rather than strand the user at the
        //     top of the transcript.
        val targetKey = "user:$target"
        fun indexOfTargetKey(): Int? =
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == targetKey }?.index

        val restoreIndex = listState.firstVisibleItemIndex
        val restoreOffset = listState.firstVisibleItemScrollOffset
        // [T-android-fab-up-anr] Ask the flattened list where the row IS,
        // before considering any seek. This is a hash lookup against the same
        // keys the LazyColumn renders, so it resolves an off-screen target for
        // free and the common case becomes exactly one scrollToItem.
        //
        // The map holds positions within `flatItems`; the LazyColumn puts up to
        // two conditional items (compact progress, resume banner) ahead of
        // items(), so those positions are offset from real row indices. Rather
        // than re-derive that condition here — where it would silently rot the
        // day someone adds a third leading item — measure it from what is
        // actually on screen: any visible row whose key the map knows gives the
        // delta directly.
        // The list is rendered `flatItems.asReversed()`, so a row index counts
        // from the NEWEST row while the map counts from the oldest. Measuring
        // `item.index - flatPos` therefore captured the wrong relationship
        // entirely: on device it produced offset=-17 and a target row of -17,
        // which scrollToItem clamps to the very top — the button jumped to the
        // start of the conversation instead of the previous turn.
        //
        // The real relationship is `row = (lastFlat - flatPos) + leading`,
        // where `leading` is however many conditional items (compact progress,
        // resume banner) sit ahead of items(). Only `leading` has to be
        // measured, and it is still measured rather than re-derived, for the
        // reason below.
        val lastFlat = (flatRowIndexByKey.value.size - 1).coerceAtLeast(0)
        val leadingItemCount: Int? = visible.firstNotNullOfOrNull { item ->
            (item.key as? String)
                ?.let { flatRowIndexByKey.value[it] }
                ?.let { flat -> item.index - (lastFlat - flat) }
        }
        var targetIndex = indexOfTargetKey()
            ?: flatRowIndexByKey.value[targetKey]?.let { flat ->
                leadingItemCount?.let { lead -> (lastFlat - flat) + lead }
            }?.takeIf { it >= 0 }
        // [T-android-fab-up-target] Decision trace. Every input to the choice
        // in one line, so a tap that lands wrong can be diagnosed from a log
        // instead of guessed at: which turn was picked and why, whether the
        // map resolved it, and what the viewport looked like beforehand.
        AppLogger.debug("ScrollSrc") {
            "FAB-UP decide anchor=${currentAnchor?.take(8)} walkFrom=${walkFrom.take(8)} " +
                "stepped=${steppedTarget.take(8)} target=${target.take(8)} " +
                "pos=$pos/${userIds.size} lastJumped=${lastJumpedUserId?.take(8)} " +
                "visibleUserIds=${fullyVisibleUserIds.size} " +
                "targetIndex=$targetIndex viaMap=${flatRowIndexByKey.value[targetKey]} " +
                "lead=$leadingItemCount lastFlat=$lastFlat mapSize=${flatRowIndexByKey.value.size} " +
                "firstVisible=${listState.firstVisibleItemIndex} total=${info.totalItemsCount}"
        }
        var guard = 0
        // Scan every row until the target's key shows up.
        //
        // The previous seek walked only toward HIGHER indices in viewport-sized
        // strides, and that produced the user's dead tap: opening a long test
        // session and dragging slightly left the viewport on rows 0..8 with the
        // target user bubble at row 9 — just BELOW it. The stride seek jumped
        // 17 -> 41, straight past the target, found nothing, and fell into
        // RESTORE (a visible no-op).
        //
        // Direction genuinely cannot be assumed: `currentAnchor` is the nearest
        // user message at or above the viewport TOP, and how far its row sits
        // from the current window depends entirely on how tall the intervening
        // tool / thinking / shell-output blocks are — which in real
        // conversations is wildly variable (one assistant message in this
        // session spans rows 23..46). Sweeping the whole list from the top is
        // direction-free and cannot step over the target.
        //
        // [T-android-fab-up-anr] But "each step is just a layout pass" was the
        // mistake: every `scrollToItem` forces a full Compose measure+layout,
        // and this ran up to 200 of them synchronously in one frame on the main
        // thread. On a Pixel 4a it blew the 5s input-dispatch deadline and
        // ANR'd on the tap itself (22:28 trace: 80% CPU in-app, zero memory
        // pressure — real compute, not swapping). Sub-agent conversations made
        // it reachable: their cards add rows AND each row is a nested layout,
        // so both factors of `probes x cost-per-probe` grew at once.
        //
        // The map lookup above resolves the target directly, so this is now a
        // fallback for the window where a flatten has not published yet. The
        // budget is small deliberately: a handful of probes still finds a
        // nearby target, and giving up early is far better than freezing the
        // UI — an unfound target already has a defined outcome (RESTORE, a
        // no-op tap) rather than a wrong jump.
        if (targetIndex == null) {
            val maxIdx = (info.totalItemsCount - 1).coerceAtLeast(0)
            var probe = 0
            while (targetIndex == null && probe <= maxIdx && guard++ < MAX_FAB_UP_SEEK_PROBES) {
                tracedScrollToItem("FAB-UP/seek", probe, 0)
                targetIndex = indexOfTargetKey()
                // Advance past whatever is now on screen rather than one row at
                // a time, but never skip ahead of the rows we have inspected.
                val hi = listState.layoutInfo.visibleItemsInfo.maxByOrNull { it.index }?.index
                probe = (hi ?: probe) + 1
            }
        }
        if (targetIndex == null) {
            // Target never materialised — undo the seek so the button is a
            // no-op rather than a jump to the very top.
            AppLogger.debug("ScrollSrc") {
                "FAB-UP RESTORE — target=${target.take(8)} never resolved after $guard probe(s)"
            }
            tracedScrollToItem("FAB-UP/restore", restoreIndex, restoreOffset)
            return@scrollToPreviousUserTurn
        }
        AppLogger.debug("ScrollSrc") {
            "FAB-UP LAND target=${target.take(8)} row=$targetIndex probes=$guard"
        }
        lastJumpedUserId = target
        val landIndex: Int = targetIndex
        // Land the user bubble's TOP edge just under the header — iOS's
        // `scrollToItem(at: .top)`.
        //
        // Uses the scrollOffset overload directly: it is defined against the
        // layout direction, so no sign has to be inferred and no stepping /
        // scrollBy feedback loop is needed (both were tried and failed — anchor
        // granularity is ~130px, far coarser than the residual gap).
        //
        // Calibrated on device (Pixel 4a, a long test session, 148px row, 1646px
        // viewport) by sweeping the parameter and reading the bubble's physical
        // top-y from uiautomator:
        //     scrollOffset  -400  ->  y=1254
        //     scrollOffset  -800  ->  y= 854
        //     scrollOffset -1200  ->  y= 454
        // A clean line, slope +1: screen_y = scrollOffset + 1654. Solving for a
        // top edge just under the header (header bottom y=304) gives -1324,
        // which measured EXACTLY y=330 height=65 (unclipped), and -1300 measured
        // y=354 — both matching the model.
        //
        // Rewritten against runtime quantities so nothing is device-specific:
        // scrollOffset = rowSize - viewportHeight + beforeContentPadding, where
        // beforeContentPadding is the space the list already reserves for the
        // floating header.
        val vpH = listState.layoutInfo.viewportSize.height
        // Row height must come from the item itself: it varies per bubble, and
        // the offset has to account for it. Position once to materialise the row,
        // read its size, then place it precisely.
        tracedScrollToItem("FAB-UP/turn-walk", landIndex, 0)
        val rowSize = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == targetKey }?.size ?: 0
        // The inset is the LazyColumn's own top content padding, which is exactly
        // the space reserved for the floating header — so the bubble comes to
        // rest just below it rather than behind it. Taken from layoutInfo rather
        // than hardcoded, so it follows the header/status-bar height on any
        // device.
        val headerInset = listState.layoutInfo.beforeContentPadding
        val topOffset = rowSize - vpH + headerInset
        tracedScrollToItem("FAB-UP/turn-walk-top", landIndex, topOffset)
    }

    // [T-android-scroll-fab-reversed] TEMP diagnostic — capture BOTH FABs'
    // gates so we can verify the matrix (bottom=none, middle=both, top=down
    // only) and why the down-FAB is missing at the top. Remove after fix.
    LaunchedEffect(listState) {
        snapshotFlow {
            val up = !isNearBottom.value && messages.isNotEmpty()
            val down = userScrolledAway && contentOverflows.value && messages.isNotEmpty()
            "FABs up=$up down=$down | nearBottom=${isNearBottom.value} lastJumped=${lastJumpedUserId?.take(8)} scrolledAway=$userScrolledAway overflow=${contentOverflows.value} canFwd=${listState.canScrollForward} canBwd=${listState.canScrollBackward}"
        }.collect { AppLogger.debug("ScrollFAB2", it) }
    }

    // T-drag-send-queue: shared send-or-enqueue handler used by BOTH the
    // send-button tap and the swipe-up-to-send drag. Routes through
    // `viewModel.sendMessage(...)` which internally dispatches to
    // `enqueuePrompt()` when `_isStreaming.value` is true, so the message is
    // queued rather than dropped when the agent loop is mid-flight. Slash-
    // command input short-circuits to the command runner (mirrors the tap
    // path). Caller decides whether to invoke this — gating (canActivate,
    // armFraction, swipedUp) stays at the call site.
    // [T-android-hwkeyboard-keep-focus] With a physical keyboard attached,
    // dropping focus after a send is wrong: there is no on-screen keyboard
    // occupying half the display to reclaim, and the user's hands are already
    // on the keys — they expect to type the next message immediately, the way
    // every desktop chat client behaves. Without this a hardware-keyboard user
    // has to reach up and tap the composer again after every single send.
    //
    // Read from Configuration rather than an input-device scan: `qwerty` +
    // `keysexposed` is exactly the state Android already tracks for this, it
    // updates live when a Bluetooth keyboard connects or a cover folds shut,
    // and it recomposes the caller for free. Verified on a Mate Pad, which
    // reports `keysexposed-qwerty` with its keyboard attached.
    // [T-android-hwkeyboard-virtual-false-positive] Decided from the actual
    // input devices, not Configuration.keyboard: that flag is also raised by
    // VIRTUAL alphabetic devices — a `scrcpy --keyboard=uhid` session was
    // enough to make a touch-only Pixel 4a stop dismissing the IME after
    // every send. See HardwareKeyboard for the rule.
    val hasHardwareKeyboard = com.openminis.app.ui.components.rememberHasHardwareKeyboard()

    /**
     * [T-android-hwkeyboard-keep-focus] Release the composer after a send —
     * except on a hardware keyboard, where focus is kept so the user can keep
     * typing. Centralised so every send path makes the same choice; there are
     * four of them (button, Enter, slash-command via either) and they had
     * drifted into repeating the same two lines.
     */
    val releaseComposerAfterSend: () -> Unit = {
        if (!hasHardwareKeyboard) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    val performSendOrEnqueueNow: (String) -> Unit = handler@{ rawText ->
        if (viewModel.tryExecuteInputAsSlashCommand(rawText)) {
            viewModel.setInputText("")
            releaseComposerAfterSend()
            return@handler
        }
        lastSendTimeMs = System.currentTimeMillis()
        // [T-android-slash-send-keeps-text] A send always ends the slash session.
        //
        // Tapping the "/" button over existing text puts the composer into
        // "over-content" mode: it prepends "/ " (so "hello" becomes "/ hello")
        // and stashes the original in savedInputBeforeSlash so every exit path
        // can restore it. But SEND was not one of those exit paths — it cleared
        // the text while leaving the stash and the open menu behind, so the
        // just-sent body was restored into the composer and the user saw their
        // message both sent AND still sitting in the input.
        //
        // Clearing the session here, before the text is cleared, makes send a
        // proper terminal exit: nothing is left to restore. The dismiss and
        // command-row paths keep their own restore behaviour untouched.
        viewModel.endSlashSessionForSend()
        viewModel.setInputText("")
        releaseComposerAfterSend()
        viewModel.sendMessage(rawText)
        noteSendForInputModePref()
        userScrolledAway = false
        coroutineScope.launch {
            tracedScrollToItem("SEND-PATH/initial", 0, 0)
            kotlinx.coroutines.delay(100)
            tracedScrollToItem("SEND-PATH/settle", 0, 0)
        }
    }
    // [T-voice-send-waits-for-asr] Second half of a send deferred until voice
    // input finished. The transcript reaches the composer through the panel's
    // callbacks, so copy the final transcript over explicitly before deciding,
    // then send (or enqueue, while a reply runs — sendMessage routes that)
    // exactly as the tap would have.
    val submitAfterVoice: () -> Unit = {
        val transcript = com.openminis.app.ui.chat.voice.VoiceSendGate.transcript
        if (com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive &&
            transcript.isNotEmpty() && viewModel.inputText.value != transcript
        ) {
            viewModel.setInputText(transcript)
            viewModel.updateSlashMenuState(transcript)
        }
        val text = viewModel.inputText.value
        if (text.isNotBlank() || viewModel.attachments.value.isNotEmpty()) {
            performSendOrEnqueueNow(text)
        } else {
            AppLogger.info("VoiceSend", "[voice-send] nothing to send after recognition finished")
        }
    }
    // [T-voice-send-waits-for-asr] Every send entry goes through this gate:
    // while voice mode still owes text (mic capturing, audio held below the
    // segment minimum, a transcription in flight) the send waits for it
    // instead of clearing the composer — which cancelled the capture and lost
    // the last sentence spoken before the tap.
    val deferSendUntilVoiceFinished: () -> Boolean = {
        com.openminis.app.ui.chat.voice.VoiceSendGate.deferSendIfOwed(coroutineScope, context) {
            submitAfterVoice()
        }
    }
    val performSendOrEnqueue: (String) -> Unit = handler@{ rawText ->
        if (deferSendUntilVoiceFinished()) return@handler
        performSendOrEnqueueNow(rawText)
    }

    // [P0-1 续拆] 发送共享 holder：composer 的发送入口 + 发送时读写的
    // 两个状态集中在这里。同样每重组新建，不 remember，避免 lambda stale。
    val sendActions = ChatSendActions(
        performSendOrEnqueue = performSendOrEnqueue,
        deferSendUntilVoiceFinished = deferSendUntilVoiceFinished,
        releaseComposerAfterSend = releaseComposerAfterSend,
        noteSendForInputModePref = noteSendForInputModePref,
        lastSendTimeMs = lastSendTimeMsState,
        voiceUsedSinceClear = voiceUsedSinceClearState,
    )

    // T196: timestamp of the last drag-stop. The streaming auto-follow LE
    // below has three stages (initial scroll → re-pin after frame → settle
    // after 220 ms) any of which can fire on the *next* token after a drag
    // ends. When the user drags down while already near the bottom,
    // userScrolledAway never flips true, so without this grace window the
    // three stages all run on the next chunk and the user sees the chat
    // "jump back" three times. 1 s covers a typical fling settle (~500-
    // 800 ms) plus a small buffer; the user can re-engage follow at any
    // time by scrolling all the way to the bottom (LE(isNearBottom) above
    // resets userScrolledAway).
    val lastInterruptMsState = remember { mutableStateOf(0L) }
    var lastInterruptMs by lastInterruptMsState
    // [T-android-composer-input-blocked-while-streaming] True only while the
    // user's FINGER is actively dragging the message list. Programmatic scrolls
    // (the streaming auto-follow glide, settle, pin-to-bottom) go through
    // `listState.scroll { }` / `scrollToItem`, which set
    // `listState.isScrollInProgress = true` but emit NO DragInteraction. So a
    // gesture-only signal lets us distinguish "user scrolled the transcript"
    // (should dismiss the keyboard) from "streaming auto-followed" (must NOT
    // touch focus). Without this the keyboard closed itself mid-stream and
    // dropped the in-flight keystroke (the reported "can't type while
    // streaming" bug).
    var isUserDragging by remember { mutableStateOf(false) }
    readingAnchor.keepOnResize = { userScrolledAway || isUserDragging }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            // T-android-jank-profile: drag interactions fire on every drag
            // event during a scroll (Press / Cancel / Stop). String-building
            // logs here added measurable load. Gate behind a constant.
            when (interaction) {
                is androidx.compose.foundation.interaction.DragInteraction.Start -> {
                    isUserDragging = true
                    // [T-android-scrollbtn-turn-walk] A manual drag breaks the
                    // up-button's turn-walk chain: the next tap should re-anchor
                    // to wherever the user landed, not continue the old sequence.
                    lastJumpedUserId = null
                }
                is androidx.compose.foundation.interaction.DragInteraction.Stop -> {
                    isUserDragging = false
                    lastInterruptMs = System.currentTimeMillis()
                    val nowAtBottom = isNearBottom.value
                    val newScrolledAway = !nowAtBottom
                    if (newScrolledAway != userScrolledAway) {
                        userScrolledAway = newScrolledAway
                    }
                }
                is androidx.compose.foundation.interaction.DragInteraction.Cancel ->
                    isUserDragging = false
                else -> Unit
            }
        }
    }
    // [T-android-userask-edge-bounce] A scroller nested in the list (the
    // pending user_ask card's body) hands its leftover drag to the list at
    // its edge. That arrives as a raw delta: isScrollInProgress stays false
    // and there is no DragInteraction, so the follow-bottom code did not see
    // a user scroll and snapped the list back each frame. This connection
    // sits above the list's own scrollable, so it sees every nested delta on
    // its way up; it records the child-driven ones and, when that gesture
    // ends, applies the rule a finger lifted from the list itself gets.
    var childScrollGestureOpen by remember { mutableStateOf(false) }
    var lastChildScrollMs by remember { mutableStateOf(0L) }
    val childScrollWatch = remember(listState) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): Offset {
                if (ChatNestedScrollFollow.isChildUserScroll(
                        source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput,
                        available.y,
                        isUserDragging,
                    )
                ) {
                    childScrollGestureOpen = true
                    lastChildScrollMs = System.currentTimeMillis()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: androidx.compose.ui.unit.Velocity,
                available: androidx.compose.ui.unit.Velocity,
            ): androidx.compose.ui.unit.Velocity {
                if (childScrollGestureOpen) {
                    childScrollGestureOpen = false
                    lastInterruptMs = System.currentTimeMillis()
                    val away = ChatNestedScrollFollow.scrolledAwayAfterGesture(isNearBottom.value)
                    if (away != userScrolledAway) userScrolledAway = away
                    AppLogger.debug("ScrollFollow", "child scroll gesture ended scrolledAway=$away")
                }
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    // [P0-1 续拆] 滚动共享状态 holder：列表 + composer 共用的滚动/跟随
    // 状态集中在这里，两个子 composable 各取一个参数即可，不用各传十几个。
    // holder 本身每重组新建（不 remember）：它只持有稳定的 State 对象与
    // 当前重组的 lambda，状态本体仍由上面的 remember 拥有，不存在 stale 捕获。
    val scrollState = ChatScrollState(
        listState = listState,
        isNearBottom = isNearBottom,
        contentOverflows = contentOverflows,
        userScrolledAway = userScrolledAwayState,
        lastJumpedUserId = lastJumpedUserIdState,
        flatRowIndexByKey = flatRowIndexByKey,
        lastInterruptMs = lastInterruptMsState,
        lastUserAppendMs = lastUserAppendMsState,
        itemSizeByIndex = itemSizeByIndex,
        avgItemSize = avgItemSize,
        readingAnchor = readingAnchor,
        toggleAnchor = toggleAnchor,
        childScrollWatch = childScrollWatch,
        tracedScrollToItem = tracedScrollToItem,
    )


    // Re-engage follow whenever the user (manually or via FAB) returns
    // the viewport to the bottom.
    //
    // [T-android-stream-end-anchor-jump] Gate the clear on RECENT USER
    // INTERACTION. Without this, the final markdown re-render at the
    // streaming→idle edge briefly collapses the last assistant row's height
    // (large code blocks / tables / images finalizing their layout), which
    // clamps firstVisibleItemScrollOffset within the nearBottomThreshold for
    // one frame. isNearBottom flips true, this LE clears userScrolledAway,
    // and the stream-end settle LE — whose live-anchor check sees the same
    // bogus near-bottom offset — then scrollToItem()s the user back to
    // wherever the layout collapse parked them (often the start of the
    // current user message, because that's the "first content row" the
    // settle LE pins on). Only accept the clear when the user actually
    // dragged into this position recently — a real return-to-bottom gesture
    // always trails a DragInteraction.Stop, which lastInterruptMs records.
    // FAB taps also work because the FAB onClick path resets userScrolledAway
    // directly (line 1124) and never relies on this LE.
    LaunchedEffect(isNearBottom.value) {
        if (isNearBottom.value && userScrolledAway) {
            val sinceDragMs = System.currentTimeMillis() - lastInterruptMs
            // KEEP userScrolledAway when no recent drag — the at-bottom
            // reading came from a stream-end layout reflow, not a real
            // return-to-bottom gesture.
            if (sinceDragMs > 1500L) return@LaunchedEffect
            userScrolledAway = false
        }
    }
    // T169 / T170: an IME show/hide animates the LazyColumn's content area,
    // which can briefly register as a synthetic drag-stop and flip
    // userScrolledAway=true even though the user never actually scrolled.
    //
    // T170: only force-reset when we're actually back at the bottom. Earlier
    // behaviour of unconditionally clearing userScrolledAway hid the FAB on
    // users who had scrolled up to read history and then opened the keyboard
    // to send a follow-up — auto-follow then yanked them away from where
    // they were reading.
    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(imeBottomPx) {
        if (userScrolledAway && isNearBottom.value) userScrolledAway = false
    }
    // [T-android-tool-autoscroll] Start-of-turn edge from ViewModel: resume() /
    // retryLast() / retryFromMessage() / rerunFromToolBlock() emit Unit on
    // forceScrollToBottom because they don't append a new user-message row, so
    // LE(messages.size) below skips them. Without this collector the "Minis is
    // thinking…" placeholder stays parked behind the input bar until the first
    // streamed token finally bumps the auto-follow tuple.
    LaunchedEffect(listState, viewModel) {
        viewModel.forceScrollToBottom.collect {
            // Match the user-send path: clear any prior "scrolled away" flag
            // so the streaming auto-follow stays active for the new turn.
            userScrolledAway = false
            tracedScrollToItem("FORCE-SCROLL-TO-BOTTOM(resume/retry/rerun)", 0, 0)
        }
    }
    // Auto-scroll on user-send: explicit "show me the next response"
    // gesture, fires regardless of current scroll position.
    LaunchedEffect(messages.size) {
        val lastMsg = messages.lastOrNull() ?: return@LaunchedEffect
        // [T-android-snap-real-sends-only] Only something the user sent
        // (a user bubble - including a prompt queued while a turn runs) may
        // pull the list to the bottom. Sub agent callbacks and scheduled-task
        // fires are also written with role "user" but render as cards; one
        // of them starting a turn used to yank a user who was reading
        // history down to the bottom.
        if (!lastMsg.rendersAsUserBubble()) return@LaunchedEffect
        // T255: catch-all reset so any user-message append path
        // (send button / Enter / enqueue-while-streaming / future
        // entry points) restores auto-follow even if a call-site reset
        // was missed.
        lastUserAppendMs = System.currentTimeMillis()
        userScrolledAway = false
        tracedScrollToItem("LE(messages.size)USER-SEND-SNAP", 0, 0)
    }
    // T128: streaming auto-follow when the user is at the bottom.
    //
    // T120 removed all per-token scroll calls assuming reverseLayout
    // would keep the bottom pinned natively. That's true for *new
    // LazyList items*, but a streaming text block grows by appending
    // characters into the same index-0 message item — its height
    // increases while LazyListState keeps firstVisibleItemIndex=0
    // and offset=0, so the new tokens push out below the viewport
    // (and behind the floating tool thumbnail). Result: users at the
    // bottom watched the FAB pop up, tapped it, and immediately had
    // to tap again as the next chunk landed.
    //
    // T170: align with iOS three-stage pin (initial scroll → wait for
    // layoutIfNeeded → re-pin to catch async self-sizing). After
    // scrollToItem(0) we await one frame then re-pin, which catches the
    // common case of a tool-pill + typing indicator inserted in the same
    // recomposition: the first scroll pins to the pre-grow position, the
    // second pin captures the post-self-sizing height. Suppressed when
    // the user is currently dragging — never compete with active touch.
    // T256: streaming auto-follow via snapshotFlow + conflate + sample.
    // Replaces the per-token `LaunchedEffect(lastAssistantStreamingKey)`
    // that pegged the Pixel 4a UI thread (95p frame 77ms / 29% janky) by
    // restarting the entire 3-stage scroll dance on every token. The new
    // pipeline:
    //   1. snapshotFlow emits a tuple per recomposition rather than the
    //      raw content string — content-length comparison is cheap.
    //   2. conflate() drops intermediate ticks the collector never saw.
    //   3. sample(150L) caps follow rate to ~6.5 Hz, matching iOS's
    //      80ms scroll-coalesce + 100ms layout-flush combined gate.
    // Stage 2 (frame settle) and stage 3 (220ms offset clip) move into a
    // separate edge-triggered LE that fires once per stream END, not per
    // token — async self-sizing / image height settling needs the safety
    // net but not at 50ms cadence.
    LaunchedEffect(listState, userScrolledAway) {
        // T-streaming-side-channel: combine the canonical messages flow
        // with streamingById so growth signals (content length, toolBlocks
        // count, awaiting flag) reflect the live stream — otherwise the
        // auto-follow scroll-to-bottom stops firing during a turn because
        // messages no longer ticks per token.
        kotlinx.coroutines.flow.combine(
            snapshotFlow { messages },
            viewModel.streamingById,
        ) { msgs, stream ->
            // [T-android-stream-overlay-subset] Only the streaming messages are
            // needed to find the live assistant turn; the untouched prefix never
            // holds a newer assistant than the one currently streaming. Falling
            // back to the full list when nothing streams keeps the pre-turn and
            // just-finalized frames correct.
            val effective = if (stream.isEmpty()) msgs else streamingOverlaySubset(msgs, stream)
            val m = effective.lastOrNull { it.role == "assistant" }
                ?: msgs.lastOrNull { it.role == "assistant" }
                ?: return@combine null
            // [T-android-tool-autoscroll] Trigger tuple includes a per-block
            // signature (FNV-1a hash over id/kind/status/length) so the
            // collector wakes on RUNNING→SUCCESS transitions, new-block
            // appearances, kind flips, and per-token content growth alike.
            // Without blockSig the previous (lastIdx, growth, size, awaiting)
            // tuple missed several mid-loop transitions and the auto-follow
            // skipped scroll ticks during tool swaps.
            var growth: Long = m.content.length.toLong()
            var blockSig: Long = 1469598103934665603L // FNV-1a 64-bit offset basis
            for (b in m.toolBlocks) {
                growth += b.content.length.toLong()
                blockSig = blockSig xor b.id.hashCode().toLong()
                blockSig *= 1099511628211L
                blockSig = blockSig xor b.kind.hashCode().toLong()
                blockSig *= 1099511628211L
                blockSig = blockSig xor (b.toolStatus?.ordinal?.toLong() ?: -1L)
                blockSig *= 1099511628211L
                blockSig = blockSig xor b.content.length.toLong()
                blockSig *= 1099511628211L
            }
            ScrollFollowKey(
                lastIndex = effective.lastIndex,
                growth = growth,
                toolBlockCount = m.toolBlocks.size,
                awaiting = m.isAwaitingModelResponse,
                blockSig = blockSig,
            )
        }
            .filterNotNull()
            .distinctUntilChanged()
            .conflate()
            // [T-android-stream-grow-anim] Follow the bottom often enough that
            // the viewport never falls more than a fraction of one item behind.
            // Diagnostics with a 350ms sample showed GLIDE starting from
            // fIdx=1..5 — the viewport was whole items behind, and
            // animateScrollToItem across multiple items snaps most of the
            // distance instantly then animates only the last sliver, so it
            // read as "no animation". With the VM-side dual-path flush already
            // pacing content updates to 200–500ms, a 120ms scroll sample keeps
            // the viewport within the SAME item (fIdx=0, small fOff), where
            // animateScrollToItem is a genuine smooth glide. (The "accumulate
            // then glide" the user asked for now lives in the VM flush; here we
            // just keep up smoothly.)
            .sample(120L)
            .collect {
                if (!viewModel.isStreaming.value) return@collect
                if (userScrolledAway) return@collect
                if (listState.isScrollInProgress) return@collect
                val sinceInterrupt = System.currentTimeMillis() - lastInterruptMs
                if (sinceInterrupt < 1000L) return@collect
                // [T-android-stream-grow-anim] Frame-driven glide to the bottom.
                // animateScrollToItem(0) was the problem: when the viewport had
                // fallen >= 1 item behind (diagnostics showed fIdx=1..5 during
                // fast streams), it snaps most of the distance instantly and
                // animates only the final sliver — reading as "no animation".
                // Instead, scroll toward the bottom a bounded amount per frame
                // inside one scroll session until index 0 is fully pinned
                // (fIdx==0 && fOff==0). Every frame moves, so the whole catch-up
                // is visibly animated regardless of how many items behind we
                // are. We never measure item heights (the source of earlier
                // stutter) — we just step toward the bottom and stop when the
                // pin condition is met. In reverseLayout, the bottom (newest,
                // index 0) is the NEGATIVE scroll direction.
                if (listState.firstVisibleItemIndex != 0 ||
                    listState.firstVisibleItemScrollOffset != 0
                ) {
                    // [T-android-stream-grow-anim review] Cold start: item sizes
                    // not measured yet → avgItemSize==0 → the distance estimate
                    // is bogus and the glide would under-scroll. Snap instead;
                    // by the next sample the cache is warm and glides resume.
                    if (avgItemSize.value <= 0) {
                        tracedScrollToItem("LE(streaming-content)cold", 0, 0)
                        return@collect
                    }
                    // [T-android-stream-follow-deadband] Sit out a SMALL reversal
                    // that lands while the stream is still growing. The distance
                    // below shrinks when a line re-measures — an inline-code chip
                    // closing mid-stream changes its own height — and chasing that
                    // makes the viewport walk backwards for a frame. Measured on a
                    // user report: -18px then +8px across three frames, with a
                    // whole line of new text arriving in between, which append-only
                    // growth cannot explain. Large reversals (an image finishing
                    // decode, a table settling) are an order of magnitude bigger and
                    // still pass, so no widget type needs special-casing here.
                    val distNow = listState.firstVisibleItemIndex * avgItemSize.value.toFloat() +
                        listState.firstVisibleItemScrollOffset
                    val nowMs = System.currentTimeMillis()
                    if (StreamFollowDeadband.shouldSuppress(
                            current = distNow,
                            previous = followLastDistPx,
                            msSinceGrowth = nowMs - followLastGrowMs,
                        )
                    ) {
                        return@collect
                    }
                    if (distNow > followLastDistPx) followLastGrowMs = nowMs
                    followLastDistPx = distNow
                    // [T-android-stream-grow-anim] Ease-out frame-driven glide
                    // to the bottom. Each frame moves a fraction of the
                    // estimated remaining distance so the motion decelerates as
                    // it lands (curveEaseOut, the shape iOS uses for its 0.2s
                    // contentOffset animate). Two caps keep it smooth on the
                    // matched matters:
                    //   • per-frame step is capped well BELOW a typical
                    //     streaming fragment (~tens of px) so a single frame
                    //     can never leap a whole item — that leap was the
                    //     residual "frames=1 jump" in earlier diagnostics
                    //     (avg-estimated remaining over-shot, step hit the cap,
                    //     one frame crossed an item).
                    //   • a gentler 0.22 fraction + 14px floor stretches even a
                    //     short catch-up across several frames, so it always
                    //     reads as a glide rather than a hop.
                    // Distance uses the running average visible-item height (an
                    // aggregate, not a per-item delta, so no re-block noise).
                    // Debug-only A/B hook for the jitter harness: `adb shell
                    // setprop debug.minis.glide snap` replaces the frame-driven
                    // glide with a single snap so the glide's own per-frame
                    // cost can be bounded on-device. No-op in release.
                    if (com.openminis.app.diagnostics.StreamJitterProbe.experiment("glide") == "snap") {
                        tracedScrollToItem("LE(streaming-content)exp-snap", 0, 0)
                        return@collect
                    }
                    val avg = avgItemSize.value.toFloat().coerceAtLeast(1f)
                    // Step ceiling: ~40% of the average item, so >= ~3 frames
                    // cross any one item. Bounded to a sane absolute window.
                    val stepCeil = (avg * 0.40f).coerceIn(28f, 80f)
                    runCatching {
                        listState.scroll {
                            var guard = 0
                            while (
                                (listState.firstVisibleItemIndex != 0 ||
                                    listState.firstVisibleItemScrollOffset != 0) &&
                                guard < 120
                            ) {
                                guard++
                                val remaining = listState.firstVisibleItemIndex * avg +
                                    listState.firstVisibleItemScrollOffset
                                // [T-android-stream-follow-deadband] Floor lowered
                                // 14f -> 5f. The floor is what keeps a long
                                // catch-up moving, but it also applied to the LAST
                                // frame: any 1-13px residual was crossed in one
                                // 14px step, overshooting to a hard stop. That is
                                // the micro-hop at the end of every glide. 5px
                                // still guarantees termination (the guard below
                                // caps iterations anyway) while letting the tail
                                // of the ease-out actually land softly.
                                val step = (remaining * 0.22f).coerceIn(5f, stepCeil)
                                // Negative = toward newest/bottom in reverseLayout.
                                val consumed = withFrameNanos { scrollBy(-step) }
                                if (consumed == 0f) break
                            }
                        }
                    }
                }
            }
    }
    // T256: stage-2/3 settle moved out of the per-token LE — runs once on
    // the stream-end edge (isAwaitingModelResponse stays false but the
    // assistant message growth rate drops to zero). Catches async
    // self-sizing of code blocks / tables / images that finish layout
    // beyond the last sample tick.
    // T-streaming-side-channel: derive streamingNowFlag from isStreaming
    // VM flow directly (turn-level signal) rather than reading per-token
    // assistant content, so this state doesn't tick during a stream.
    val streamingNowFlag = isStreaming
    LaunchedEffect(streamingNowFlag) {
        if (streamingNowFlag) return@LaunchedEffect  // edge fires only on streaming→idle
        // [T-android-stream-end-arm-race] Stamp the edge BEFORE the 220 ms
        // delay below: the final reflow that would otherwise arm
        // userScrolledAway (and turn this very LE into a no-op) fires inside
        // that window, so the grace has to already be open when it lands.
        lastStreamEndMs = System.currentTimeMillis()
        // [T-android-stream-end-reflow-flicker-v18] The user-was-reading
        // branch is a HARD NO-OP. After the v18 ChatFlatItems fix (keep
        // rawFragments on the last assistant turn regardless of
        // isStreaming), the mdblock key set no longer changes across
        // stream-end, so LazyColumn's key reconciliation preserves the
        // user's visual position natively. Versions v6..v17 of this LE
        // tried every cross-key restore strategy (exact, fuzzy, neighbor,
        // numeric, totalItems-delta) and every one made the symptom
        // worse — see commits cd08a334 and 9873a3ed for the analysis.
        kotlinx.coroutines.delay(220)
        if (userScrolledAway || listState.isScrollInProgress) return@LaunchedEffect
        val sinceInterrupt = System.currentTimeMillis() - lastInterruptMs
        if (sinceInterrupt < 1000L) return@LaunchedEffect
        // At-bottom settle: user was following the stream; re-pin to
        // index 0 so async self-sizing (code blocks / tables / images)
        // finishing after our last per-token scrollToItem still leaves
        // the bottom item flush with the viewport bottom.
        tracedScrollToItem("stream-end/AT-BOTTOM-RE-PIN", 0, 0)
        withFrameNanos { }
        kotlinx.coroutines.delay(900)
        if (userScrolledAway || listState.isScrollInProgress) return@LaunchedEffect
        if (listState.firstVisibleItemIndex != 0) {
            val sinceDrag = System.currentTimeMillis() - lastInterruptMs
            if (sinceDrag > 1500L) tracedScrollToItem("stream-end/LATE-REPIN", 0, 0)
        }
    }
    // T170: layoutInfo-driven safety net. iOS pins via contentSize KVO on
    // every height change; on Compose the equivalent is a snapshotFlow over
    // layoutInfo. This catches:
    //   - Async self-sizing that completes >1 frame after the streaming LE
    //   - StreamingMarkdownText reflow when its width changes (orientation,
    //     IME pad)
    //   - Tool-block height changes (e.g. terminal preview expanding)
    // Triggers ONLY when the bottom item is visible AND the user hasn't
    // scrolled away — otherwise we'd fight the user's manual scroll.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val bottomItem = info.visibleItemsInfo.firstOrNull { it.index == 0 }
            // Track (bottom-item-size, total-content-size, viewport-end) so
            // any height change re-fires.
            Triple(
                bottomItem?.size ?: -1,
                info.visibleItemsInfo.sumOf { it.size },
                info.viewportEndOffset,
            )
        }.distinctUntilChanged().collectLatest { _ ->
            // [T-android-userask-edge-bounce] Not while the user moves the list,
            // by dragging it or through a nested scroller at its edge.
            val childScrolling = ChatNestedScrollFollow.childScrollActive(
                childScrollGestureOpen, System.currentTimeMillis() - lastChildScrollMs,
            )
            if (!ChatNestedScrollFollow.followMaySnap(userScrolledAway, listState.isScrollInProgress, childScrolling)) {
                return@collectLatest
            }
            // [T-toggle-anchor-snap-yield] A card or fold row the user is
            // opening / shutting moves the list on purpose, one frame at a
            // time; snapping back to the bottom would undo each step a frame
            // later (the card would grow upward with a wobble).
            if (toggleAnchor.isBusy) return@collectLatest
            if (!isNearBottom.value) return@collectLatest
            // Pin only if the current offset has actually drifted from
            // the bottom (avoid no-op scroll spam).
            val info = listState.layoutInfo
            val bottomItemNow = info.visibleItemsInfo.firstOrNull { it.index == 0 }
            // T180/T181: in reverseLayout=true, the bottom item (index 0,
            // newest) anchors to viewport bottom when its offset == 0.
            // When NEW items are inserted at index 0 and the LazyList does
            // NOT auto-shift older items, the bottom item ends up below
            // the viewport (negative offset). That's the only drift we
            // need to fix. Don't react to gap<0 — for a tall bottom item
            // that's the correct anchored-at-bottom state.
            val bottomOffsetNow = bottomItemNow?.offset ?: 0
            if (bottomOffsetNow >= 0) return@collectLatest
            tracedScrollToItem("LAYOUT-DRIFT-SNAP", 0, 0)
            val infoAfter = listState.layoutInfo
            val bottomNow = infoAfter.visibleItemsInfo.firstOrNull { it.index == 0 }
            if (bottomNow != null && bottomNow.offset < 0) {
                tracedScrollBy("LAYOUT-DRIFT-CLIP", bottomNow.offset.toFloat())
            }
        }
    }
    // T170: when a user-initiated drag ends near the bottom, give the
    // streaming follow path one extra pin in case content grew during the
    // drag (we suppressed the streaming LE while isScrollInProgress). This
    // mirrors iOS settleAfterInteraction.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { inProgress ->
                // [T-android-small-drag-snaps-back] Re-pin to bottom after a
                // drag-end ONLY while actively STREAMING. T170's purpose is to
                // catch content that grew during a drag we suppressed the
                // streaming-follow LE for — that only matters mid-stream. When
                // NOT streaming, a finger lift near the bottom must NOT yank the
                // viewport back: that was the "small upward drag snaps back to
                // bottom" bug (logged: settle-after-interaction firing with
                // firstOff=27/34 right after a sub-threshold peek). The earlier
                // bottom-item-offset<0 guard could not distinguish a user's
                // upward peek from content drift — in reverseLayout BOTH push the
                // bottom item's offset negative — so it never actually gated.
                // isStreaming is the real discriminator. The streaming-content LE
                // (gated by lastInterruptMs + isScrollInProgress) handles the
                // follow itself; this is just the post-drag settle for it.
                // [T-android-settle-programmatic-scroll] Key on a RECENT USER
                // DRAG, not on the isScrollInProgress edge alone. The streaming
                // auto-follow glide is itself a `listState.scroll { }` block, so
                // every glide that finished also produced this edge and the
                // settle snapped `scrollToItem(0, 0)` on top of it — measured
                // 103 times in one 300-paragraph turn on a Pixel 4a, seen as an
                // eased glide followed by an instant jump, over and over.
                // Programmatic scrolls emit no DragInteraction; only a real
                // finger lift stamps lastInterruptMs (DragInteraction.Stop
                // handler above), so that timestamp is the discriminator.
                if (SettleAfterInteractionGate.shouldSettle(
                        scrollInProgress = inProgress,
                        userScrolledAway = userScrolledAway,
                        nearBottom = isNearBottom.value,
                        streaming = viewModel.isStreaming.value,
                        msSinceDrag = System.currentTimeMillis() - lastInterruptMs,
                    )
                ) {
                    tracedScrollToItem("settle-after-interaction", 0, 0)
                }
                // [T-android-scroll-fling-stale-userscrolledaway #49] Catch
                // the stale-userScrolledAway window left by a fling-from-
                // bottom: DragInteraction.Stop fires at finger lift while
                // isNearBottom is still true, so the DragStop handler sets
                // userScrolledAway=false; the fling then carries the
                // viewport off-bottom. Use the isScrollInProgress→false
                // edge (past drag AND fling settle) as the authoritative
                // checkpoint and re-arm userScrolledAway.
                if (!inProgress && !isNearBottom.value && !userScrolledAway) {
                    userScrolledAway = true
                }
            }
    }

    // [T-android-updown-fab-asymmetry] Position-driven safety net for the
    // down-button's gate.
    //
    // The re-arm above keys on the `isScrollInProgress` FALLING EDGE, so it only
    // covers viewport movement that Compose reports as a scroll — drags and
    // flings. `listState.scrollToItem` (used by every programmatic jump here,
    // including the up-button's turn-walk) moves the viewport WITHOUT ever
    // setting that flag, so no edge arrives and `userScrolledAway` stays false
    // while the user is nowhere near the bottom. The down-button is then hidden
    // and the only way back is a manual drag — the reported bug.
    //
    // Keying on the position itself closes that hole for ALL movers, present and
    // future, instead of patching each call site. Deliberately one-directional:
    // this only ARMS the flag. Clearing stays with the existing handlers (drag
    // stop, jump-to-bottom, send, session switch), because "we drifted near the
    // bottom" must not be mistaken for "the user chose to follow again" — that
    // conflation is what T138/T170 were fixed for.
    //
    // [T-android-stream-follow-dies-after-first-paragraph] The arm must NOT
    // fire on content growth. `isNearBottom` goes false for two very different
    // reasons: (a) the user moved the viewport away, and (b) the streaming
    // message grew taller than the viewport while the viewport stood still.
    // Case (b) happens on essentially every multi-paragraph reply — the row at
    // index 0 gets taller under reverseLayout, so the bottom edge slides out
    // from under us before the next follow-scroll runs. Arming on (b) was
    // self-defeating: the flag killed the streaming auto-follow that would
    // have restored the bottom, so the reply scrolled through its first
    // paragraph and then froze with the rest hidden behind the tool bar and
    // composer, with no drag anywhere in the trace (observed 20:35:56.145 —
    // `scrolledAway=true` 1.4s after send, zero DragInteraction).
    //
    // Suppress the arm outright while a turn is streaming. A first attempt
    // tried to keep the net alive during streaming by demanding a "viewport
    // moved" signal (isScrollInProgress, or firstVisibleItemIndex changing).
    // That is not a valid discriminator and the on-device trace disproved it:
    //
    //   [20:40:45.050] ScrollFollow userScrolledAway ARMED
    //                  inProgress=false firstIdx=1 streaming=true
    //
    // A growing row at index 0 pushes the previous row across the viewport
    // boundary, so firstVisibleItemIndex advances 0→1 with the user's finger
    // nowhere near the screen — indistinguishable, by position alone, from a
    // real scroll. There is no purely positional test that separates the two.
    //
    // So gate on the turn instead: while isStreaming is true, the streaming
    // auto-follow owns the viewport and an off-bottom reading is expected
    // drift, not intent. Real user gestures during a stream are still honoured
    // — the DragInteraction.Stop handler above sets userScrolledAway directly
    // and does not route through this net. Outside a stream the net keeps its
    // original T-android-updown-fab-asymmetry behaviour untouched, which is
    // the case it was actually built for (programmatic turn-walk jumps).
    //
    // [T-android-stream-end-arm-race] The window must extend PAST the
    // streaming→idle edge. The final markdown re-render (code blocks, tables
    // and lists finishing their real layout) lands AFTER _isStreaming flips
    // false, and it changes row heights exactly like streaming growth did:
    //
    //   21:20:52.959  _isStreaming=false
    //   21:20:53.066  coldPrewarm.done + firstItem re-compose  (final reflow)
    //   21:20:53.076  ARMED  inProgress=false firstIdx=1 streaming=false
    //
    // 117 ms after the flag cleared, so the isStreaming gate no longer
    // covered it and the reflow armed userScrolledAway with the user's finger
    // nowhere near the screen. That in turn made the stream-end settle LE
    // (which sleeps 220 ms then bails on `if (userScrolledAway)`) a no-op, so
    // the transcript was left parked mid-reply with the down-FAB showing —
    // reported as "output stopped but the view isn't at the bottom".
    //
    // STREAM_END_ARM_GRACE_MS keeps the suppression alive across that reflow.
    // It is deliberately longer than the settle LE's own 220 ms delay so the
    // re-pin gets to run first and legitimately restore the bottom; a real
    // drag inside the window still arms the flag directly via the
    // DragInteraction.Stop handler, which never routes through this net.
    LaunchedEffect(listState) {
        snapshotFlow { isNearBottom.value }
            .distinctUntilChanged()
            .collect { nearBottom ->
                val firstIdx = listState.firstVisibleItemIndex
                // Content-growth drift during a live turn is not a user intent.
                val sinceStreamEnd = System.currentTimeMillis() - lastStreamEndMs
                val streamingDrift = viewModel.isStreaming.value ||
                    (lastStreamEndMs > 0L && sinceStreamEnd <= STREAM_END_ARM_GRACE_MS)
                if (!nearBottom && !userScrolledAway && !streamingDrift) {
                    userScrolledAway = true
                    // [T-android-stream-follow-dies-after-first-paragraph]
                    // Arming kills streaming auto-follow, so record WHY. If a
                    // "reply stopped scrolling" report ever recurs, this line
                    // is the first thing to grep: streaming=true here means
                    // the drift heuristic let a non-gesture through.
                    AppLogger.debug(
                        "ScrollFollow",
                        "userScrolledAway ARMED inProgress=${listState.isScrollInProgress} " +
                            "firstIdx=$firstIdx streaming=${viewModel.isStreaming.value}",
                    )
                } else if (!nearBottom && streamingDrift) {
                    val why = if (viewModel.isStreaming.value) "streaming content growth"
                              else "stream-end reflow (+${sinceStreamEnd}ms)"
                    AppLogger.debug(
                        "ScrollFollow",
                        "arm SUPPRESSED ($why) firstIdx=$firstIdx",
                    )
                }
            }
    }

    // Auto-focus input on new sessions so keyboard pops up immediately.
    //
    // T176: theme switch (Activity recreate) re-enters this LE before the
    // composer's `Modifier.focusRequester(inputFocusRequester)` has been
    // attached for the new composition. requestFocus() then throws
    // `FocusRequester is not initialized` and the process crashes. Guard
    // with try/catch — we lose nothing if the focus call is a no-op on
    // the recreated activity (the user wasn't typing anyway), and the
    // common new-session path still works because the 300 ms delay lets
    // the Modifier attach.
    // [T-android-draft-placeholder-row] Keyed on sessionId, not Unit. In the
    // two-pane layout the detail pane is NOT recreated when the user starts
    // another new chat — only the pane's content key changes — so a
    // `LaunchedEffect(Unit)` would fire for the first draft of the screen's
    // life and never again, leaving every subsequent New Chat unfocused.
    // [T-android-no-keyboard-on-open] An existing chat opens without focus
    // (see ChatSplitScaffold's focusable detail pane) - except with a
    // hardware keyboard, where focusing the composer raises no soft keyboard
    // and lets the user type straight away, as it did before.
    LaunchedEffect(sessionId) {
        if (sessionId.startsWith("__new__") || hasHardwareKeyboard) {
            // Small delay to let the layout settle before requesting focus
            kotlinx.coroutines.delay(300)
            try {
                inputFocusRequester.requestFocus()
            } catch (e: IllegalStateException) {
                AppLogger.debug(
                    tagScroll,
                    "auto-focus skipped: FocusRequester not attached (likely activity recreate / theme switch): ${e.message}",
                )
            }
        }
    }

    // Show error in snackbar (only for errors without an assistant message)
    // 收集在 ErrorSnackbarEffect 里，不再触发整屏重组。
    ErrorSnackbarEffect(viewModel = viewModel, snackbarHostState = snackbarHostState)

    // T-imgsize: surface composer-side image-budget DROPS via Snackbar - the
    // user's attachment did not go out, which they need to know.
    // [T-silence-auto-notices] Compression is not surfaced any more (only the
    // ViewModel's "[ImageBudget] compose" log): it changes nothing the user
    // has to act on, and iOS never showed it.
    LaunchedEffect(Unit) {
        viewModel.imageBudgetEvent.collect { ev ->
            if (ev.droppedCount > 0) {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.image_budget_total_exceeded),
                )
            }
        }
    }

    // [T-silence-auto-notices] Request-level image elisions (older history
    // images replaced by placeholders to fit the 25MB request cap) are no
    // longer shown. Once a chat crossed the cap the Snackbar came back on
    // every request - each tool round, retry and model switch - with nothing
    // for the user to decide; the model already gets the placeholder text.
    // applyRequestImageBudget still logs each elision.

    val appearancePrefs = remember { com.openminis.app.ui.settings.getAppearancePrefs(context) }
    var messageFontLevel by remember { mutableStateOf(appearancePrefs.getInt(com.openminis.app.ui.settings.KEY_FONT_MESSAGE, 0)) }
    var chatInputLevel by remember { mutableStateOf(appearancePrefs.getInt(com.openminis.app.ui.settings.KEY_FONT_CHAT_INPUT, 0)) }
    var toolPreviewEnabled by remember { mutableStateOf(appearancePrefs.getBoolean(com.openminis.app.ui.settings.KEY_TOOL_PREVIEW, true)) }
    // T-chat-title-pill: live-toggled by Settings → Appearance and by
    // `minis-config set appearance.show_chat_title …`. Default ON.
    var showChatTitlePill by remember { mutableStateOf(appearancePrefs.getBoolean(com.openminis.app.ui.settings.KEY_SHOW_CHAT_TITLE, true)) }
    // T-chat-title-pill-edit: state for the in-chat edit-title sheet (the
    // exact same SessionEditSheet hosted by the session list home screen,
    // reused via `internal` visibility — no duplicate UI). Populated by an
    // async repo lookup once the user taps the title pill.
    var editingSession by remember { mutableStateOf<com.openminis.app.data.db.ChatSessionEntity?>(null) }
    DisposableEffect(appearancePrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            when (key) {
                com.openminis.app.ui.settings.KEY_FONT_MESSAGE -> messageFontLevel = sp.getInt(key, 0)
                com.openminis.app.ui.settings.KEY_FONT_CHAT_INPUT -> chatInputLevel = sp.getInt(key, 0)
                com.openminis.app.ui.settings.KEY_TOOL_PREVIEW -> toolPreviewEnabled = sp.getBoolean(key, true)
                com.openminis.app.ui.settings.KEY_SHOW_CHAT_TITLE -> showChatTitlePill = sp.getBoolean(key, true)
            }
        }
        appearancePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { appearancePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    // [T-port-fold-tools] Folding of consecutive tool calls (ToolFoldRows.kt):
    // the setting, the opened runs, and whether the user is scrolled up. Its
    // `changes` re-runs the list pipeline below.
    val toolFold = remember(sessionId) {
        ToolFoldController().apply {
            enabled = appearancePrefs.getBoolean(
                com.openminis.app.ui.settings.KEY_FOLD_TOOLS, com.openminis.app.ui.settings.FOLD_TOOLS_DEFAULT,
            )
        }
    }
    DisposableEffect(appearancePrefs, toolFold) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == com.openminis.app.ui.settings.KEY_FOLD_TOOLS) {
                toolFold.enabled = sp.getBoolean(key, com.openminis.app.ui.settings.FOLD_TOOLS_DEFAULT)
            }
        }
        appearancePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { appearancePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(toolFold) {
        snapshotFlow { userScrolledAway }.collect { toolFold.browsing = it }
    }
    // [T-in-chat-search] Search in Chat for this conversation (ui/chat/search).
    // Screen-held, not in ChatViewModel: typing or stepping must redraw the
    // bar and a few highlighted texts, not the page. A new session starts
    // closed. The list pipeline feeds it rows (chatSearch.onRows) below.
    val chatSearch = remember(sessionId) {
        com.openminis.app.ui.chat.search.ChatSearchController(
            coroutineScope,
            com.openminis.app.ui.chat.search.ResourceChatSearchTextSource(context.resources),
        )
    }
    androidx.activity.compose.BackHandler(enabled = chatSearch.isActive) { chatSearch.deactivate() }
    // [T-android-retry-badge] The retry log sheet, opened from the typing row's
    // badge. Shows the live log, or the log as it was when opened once the
    // generation has ended and the live one was emptied.
    var retrySheetSnapshot by remember(sessionId) { mutableStateOf<List<RetryRecord>?>(null) }
    retrySheetSnapshot?.let { snapshot ->
        val liveRetries by viewModel.retryLog.collectAsState()
        RetryLogSheet(records = liveRetries.ifEmpty { snapshot }, onDismiss = { retrySheetSnapshot = null })
    }
    val markdownFontScale = com.openminis.app.ui.settings.fontScaleForLevel(messageFontLevel)
    val chatInputFontScale = com.openminis.app.ui.settings.fontScaleForLevel(chatInputLevel)

    var previewUrl by remember { mutableStateOf<String?>(null) }
    // T146: dedicated state for the immersive HTML preview path. Holding
    // both a `holder` and `fullscreen` flag (rather than two separate
    // states) ensures the same WebView survives the sheet→fullscreen
    // toggle without reloading the page (iOS parity, WebPreviewSheet.swift).
    var htmlPreviewHolder by remember {
        mutableStateOf<com.openminis.app.ui.preview.WebViewHolder?>(null)
    }
    var htmlPreviewFallbackTitle by remember { mutableStateOf("") }
    var htmlPreviewFullscreen by remember { mutableStateOf(false) }
    val appCtx = context.applicationContext
    val openHtmlPreview = remember<(java.io.File, String) -> Unit>(appCtx) {
        { file, title ->
            // Reuse the same WebViewHolder as long as the file path doesn't
            // change. Tapping the same html link twice should pick up wherever
            // the user left off rather than reloading from scratch.
            val url = "file://${file.absolutePath}"
            val existing = htmlPreviewHolder
            // [T-android-webview-render-process-gone] (GH#341) `isDead` joins
            // the URL check: a holder whose renderer died has already been
            // destroyed and cannot be revived, so reusing it would show a
            // permanently blank preview.
            if (existing == null || existing.currentUrl != url || existing.isDead) {
                existing?.destroy()
                htmlPreviewHolder = com.openminis.app.ui.preview.WebViewHolder(appCtx, url)
            }
            htmlPreviewFallbackTitle = title
            htmlPreviewFullscreen = false
        }
    }
    // Pinned-shortcut deep link: minis://session/<id>/<resource-path>
    // consumes here on first composition iff this screen is showing the
    // matching session; opens fullscreen HTML preview backed by a fresh
    // holder. Pending state is left untouched when a different chat is on
    // screen so the right ChatScreen instance still consumes it later.
    LaunchedEffect(sessionId) {
        val pending = com.openminis.app.deeplink.DeepLinkCoordinator
            .pendingHtmlPreview.value ?: return@LaunchedEffect
        if (pending.sessionId != sessionId) return@LaunchedEffect
        com.openminis.app.deeplink.DeepLinkCoordinator.consumePendingHtmlPreview()
        val absPath = "/var/minis" + pending.resourcePath
        val file = java.io.File(absPath)
        if (!file.exists()) {
            com.openminis.app.logging.AppLogger.warning(
                "ChatScreen",
                "pinned HTML preview path missing: $absPath",
            )
            return@LaunchedEffect
        }
        val url = "file://${file.absolutePath}"
        htmlPreviewHolder?.destroy()
        htmlPreviewHolder = com.openminis.app.ui.preview.WebViewHolder(appCtx, url)
        htmlPreviewFallbackTitle = pending.title
        htmlPreviewFullscreen = true
    }
    // T-imgswipe-4f446d83: replace previous single-image preview state with a
    // gallery (list + start index) so callers can pass sibling images (input
    // chip row, message attachments, file-browser dir contents). Single-image
    // taps still work — they pass a 1-item list.
    var previewImageGallery by remember {
        mutableStateOf<Pair<List<com.openminis.app.ui.components.ImageGalleryItem>, Int>?>(null)
    }
    // Video links from chat go through MinisFullscreenVideoPlayer rather than
    // FilePreviewScreen → InlineVideoPlayer. The inline player wraps a bare
    // VideoView with an anchored MediaController and never starts playback,
    // so a tap on an mp4 link rendered as a black surface until the user
    // happened to tap again to surface the controller. The fullscreen player
    // auto-starts on prepared, has a built-in scrubber + play/pause, and an
    // onError listener so failures actually log instead of silently blanking.
    var previewVideoFile by remember { mutableStateOf<java.io.File?>(null) }
    // T-pwa-2: long-press on an HTML attachment chip opens the
    // "Add to Home Screen" sheet for that attachment.
    var webAppSheetTarget by remember { mutableStateOf<InputAttachment?>(null) }
    val urlClickHandler = remember<(String) -> Unit>(viewModel) {
        { url ->
            // Pass the current session id so `minis://attachments/...` resolves
            // against this chat's session directory rather than whichever
            // session booted its PRoot shell most recently (which is what
            // the global bindMounts map would answer).
            when (val action = ChatLinkResolver.resolve(url, viewModel.currentSessionId, context)) {
                is ChatLinkAction.DeepLink -> ChatLinkResolver.dispatchDeepLink(context, url)
                is ChatLinkAction.SandboxFile -> {
                    when {
                        action.item.isImageFile -> {
                            // Single image — caption = filename. Sibling
                            // collection from markdown context is not
                            // plumbed here (iOS does cross-session
                            // assistant images via fingerprint).
                            previewImageGallery = listOf(
                                com.openminis.app.ui.components.ImageGalleryItem(
                                    model = action.item.file,
                                    caption = action.item.name,
                                ),
                            ) to 0
                        }
                        action.item.isVideoFile -> previewVideoFile = action.item.file
                        // T146: HTML files take the immersive web-preview path
                        // (iOS-style 90% bottom sheet + fullscreen toggle)
                        // instead of FilePreviewScreen's plain fullscreen
                        // Scaffold. snake_game.html and similar generated
                        // pages need browser controls to feel right.
                        action.item.isHtmlFile -> openHtmlPreview(action.item.file, action.item.name)
                        // T279: route through the NavHost FILE_PREVIEW destination
                        // (same path as user-bubble attachments and "Browse Chat Files")
                        // so FilePreviewScreen inherits the Activity's edge-to-edge
                        // window setup. The previous in-place Dialog wrapper had
                        // its own Window without enableEdgeToEdge, painting the
                        // platform default scrim on the status / nav bars.
                        else -> onPreviewAttachment(action.item)
                    }
                }
                is ChatLinkAction.SandboxFolder -> onBrowseChatFolder(action.linuxPath)
                is ChatLinkAction.ExternalApp ->
                    // [T-android-user-initiated-scheme-dispatch] The user
                    // tapped this link in a chat message — dispatch whatever
                    // scheme it carries.
                    com.openminis.app.ui.browser.BrowserExternalSchemeHandler
                        .handle(
                            context,
                            action.url,
                            com.openminis.app.ui.browser.BrowserExternalSchemeHandler
                                .Origin.USER_INITIATED,
                        )
                is ChatLinkAction.Web -> previewUrl = action.url
            }
        }
    }

    // Auto-present the in-app preview when a shell tool's stdout emits an
    // OSC MinisOpenURL marker (via /usr/local/bin/minis-open). The broker is
    // populated by ChatViewModel's shell lineCallback; forwarding the URL
    // into `urlClickHandler` routes it exactly like a chat-link tap —
    // http(s)/about → UrlPreviewSheet, minis:// deep links → DeepLinkHandler,
    // minis://<host>/<path> → in-app file preview by extension.
    val pendingMinisOpenUrl by com.openminis.app.terminal.MinisOpenUrlBroker.pendingUrl
        .collectAsState()
    val minisOpenTerminalVisible by com.openminis.app.terminal.MinisOpenUrlBroker.terminalVisible
        .collectAsState()
    LaunchedEffect(pendingMinisOpenUrl, minisOpenTerminalVisible) {
        val url = pendingMinisOpenUrl ?: return@LaunchedEffect
        // The fullscreen TerminalScreen owns the broker while it's up —
        // let it present its own web preview (mirrors iOS ISHTerminalView)
        // so we don't try to open a sheet on a covered ChatScreen.
        if (minisOpenTerminalVisible) return@LaunchedEffect
        urlClickHandler(url.toString())
        com.openminis.app.terminal.MinisOpenUrlBroker.consume()
    }

    // [T-android-markdown-image-gallery-cross-message] Collect every
    // `![alt](src)` markdown image emitted by any assistant message in the
    // current windowed view, in chronological order, then open the paged
    // ImageGalleryViewer positioned at the tapped image. Mirrors iOS
    // AIChatView.handleMarkdownImageTap (AIChatView.swift:2082). The regex
    // matches the standard inline image form; tool-block content stays
    // untouched (toolBlocks live in a separate AssistantBlock list, not
    // in `content`). Video/audio extensions are filtered out so the gallery
    // only contains still images. Resolution of `minis://` → host File is
    // deferred to the gallery's Coil model — Coil's MinisImageFetcher walks
    // the same session-aware resolver we use for inline rendering.
    val markdownImageTapHandler = remember<(String, String) -> Unit>(messages, sessionId) {
        handler@{ tappedMessageId, tappedUrl ->
            val imageRegex = Regex("!\\[([^\\]]*)\\]\\(([^)\\s]+)\\)")
            data class Ref(val messageId: String, val source: String, val title: String)
            val refs = mutableListOf<Ref>()
            for (msg in messages) {
                if (msg.role != "assistant") continue
                val content = msg.content
                if (content.isEmpty()) continue
                for (m in imageRegex.findAll(content)) {
                    val alt = m.groupValues.getOrNull(1).orEmpty()
                    val src = m.groupValues.getOrNull(2).orEmpty()
                    if (src.isEmpty()) continue
                    val pathPart = src.substringBefore('?').substringBefore('#')
                    val ext = pathPart.substringAfterLast('.', "").lowercase()
                    // Skip non-image media so the gallery stays still-image only,
                    // matching iOS minisVideoExtensions / minisAudioExtensions.
                    if (ext in setOf("mp4", "mov", "avi", "mkv", "webm",
                                     "mp3", "wav", "aac", "flac", "ogg", "m4a")) continue
                    val title = alt.ifEmpty { pathPart.substringAfterLast('/').ifEmpty { src } }
                    refs.add(Ref(msg.id, src, title))
                }
            }
            if (refs.isEmpty()) {
                // Defensive: tap arrived for a URL that isn't in the visible
                // window (compacted away, just deleted, etc.). Fall back to
                // the single-item URL handler so the user still sees the
                // tapped image rather than swallowing the tap silently.
                urlClickHandler(tappedUrl)
                return@handler
            }
            val startIndex = refs.indexOfFirst { it.messageId == tappedMessageId && it.source == tappedUrl }
                .takeIf { it >= 0 }
                ?: refs.indexOfFirst { it.source == tappedUrl }.takeIf { it >= 0 }
                ?: 0
            val items = refs.map { ref ->
                // Resolve minis://... / file:// / /abs → host File so Coil
                // doesn't have to re-walk PRootKernel for every page swipe.
                // Falls back to the raw URL string when resolution misses —
                // AsyncImage will route it through MinisImageFetcher anyway.
                val resolved = resolveMdMediaFile(context, ref.source, sessionId)
                com.openminis.app.ui.components.ImageGalleryItem(
                    model = resolved ?: ref.source,
                    caption = ref.title,
                )
            }
            previewImageGallery = items to startIndex
        }
    }

    CompositionLocalProvider(
        LocalBrowserTabPool provides viewModel.browserTabPool,
        LocalMarkdownFontScale provides markdownFontScale,
        LocalToolPreviewEnabled provides toolPreviewEnabled,
        LocalMarkdownUrlClickHandler provides urlClickHandler,
        LocalMarkdownImageTapHandler provides markdownImageTapHandler,
        // [T-android-usage-capsule-blank-tap] Tapping blank space in any
        // assistant text block toggles that message's usage capsule, the way
        // iOS does. Provided here so every text shard in the list picks it up.
        LocalMarkdownBlankTapHandler provides remember(viewModel) {
            { msgId: String -> viewModel.toggleUsageCapsule(msgId.substringBefore('#')) }
        },
        // [T-414-usage-tap-band] #414: only a blank tap within five lines of
        // text above the capsule reveals it (UsageTapBand). The registry holds
        // where each reply's final text ends.
        LocalUsageTapBandRegistry provides remember(viewModel) { UsageTapBandRegistry() },
        // Route markdown media resolution through this chat's session so
        // minis://attachments/* lookups don't rely on the global bindMounts
        // map (which is last-writer-wins across sessions).
        LocalMarkdownSessionId provides sessionId,
    ) {
    Scaffold(
        containerColor = ChatColors.background,
        contentWindowInsets = WindowInsets(0),
        // [T-port-sched-pill] The top bar slot is the app bar plus, below it,
        // the scheduled-task pill, so the list (padded by the Scaffold) starts
        // under the pill instead of scrolling beneath it. The app bar keeps
        // its old indentation to keep this diff small.
        topBar = {
            ChatTopBar(
                viewModel = viewModel,
                providerRepository = providerRepository,
                memoryRepository = memoryRepository,
                skillRepository = skillRepository,
                mcpRepository = mcpRepository,
                messages = messages,
                isStreaming = isStreaming,
                availableGroups = availableGroups,
                selectedGroupId = selectedGroupId,
                showChatTitlePill = showChatTitlePill,
                modelPickerInteraction = modelPickerInteraction,
                chatSearch = chatSearch,
                openSharePicker = openSharePicker,
                showModelPicker = showModelPicker,
                onShowModelPickerChange = { showModelPicker = it },
                showThinkingLevelSheet = showThinkingLevelSheet,
                onShowThinkingLevelSheetChange = { showThinkingLevelSheet = it },
                showSkillsSheet = showSkillsSheet,
                onShowSkillsSheetChange = { showSkillsSheet = it },
                showMcpsSheet = showMcpsSheet,
                onShowMcpsSheetChange = { showMcpsSheet = it },
                showTokenUsageSheet = showTokenUsageSheet,
                onShowTokenUsageSheetChange = { showTokenUsageSheet = it },
                showClearChatDialog = showClearChatDialog,
                onShowClearChatDialogChange = { showClearChatDialog = it },
                showNewChatStopDialog = showNewChatStopDialog,
                onShowNewChatStopDialogChange = { showNewChatStopDialog = it },
                showEnhancedCacheDialog = showEnhancedCacheDialog,
                onShowEnhancedCacheDialogChange = { showEnhancedCacheDialog = it },
                onEditingSessionChange = { editingSession = it },
                isTwoPane = isTwoPane,
                onToggleSidebar = onToggleSidebar,
                sidebarCollapsed = sidebarCollapsed,
                onBack = onBack,
                onNewChat = onNewChat,
                onOpenTerminal = onOpenTerminal,
                onBrowseChatFiles = onBrowseChatFiles,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        // [T-android-scroll-fab-content-inset] The chat pane's own width, used
        // below to inset the scroll buttons to the capped content column.
        var chatPaneWidthPx by remember { mutableStateOf(0) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .onGloballyPositioned { chatPaneWidthPx = it.size.width },
        ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // Dismiss keyboard when the USER scrolls the messages. Gated on
            // `isUserDragging` (a real finger drag) rather than
            // `listState.isScrollInProgress` — the latter is also true during
            // the streaming auto-follow's programmatic glide, so the old code
            // hid the keyboard + cleared focus on every streaming tick, which
            // closed the IME mid-stream and dropped the user's in-flight
            // keystroke. [T-android-composer-input-blocked-while-streaming]
            LaunchedEffect(isUserDragging) {
                if (isUserDragging) {
                    // [FIX-261022-07 #472] Not while the IME is dictating:
                    // hiding it ends the voice session (Gboard logs
                    // stopVoiceInput reason SHUTDOWN right after our hide), and
                    // a dictating user scrolls up to look at what they are
                    // answering. See ImeDictation.
                    if (ImeDictation.recordingActive(context)) {
                        AppLogger.debug("ScrollFollow", "drag keeps the keyboard: audio recording active (IME voice typing)")
                        return@LaunchedEffect
                    }
                    // Not releaseComposerAfterSend(): this is scroll-to-dismiss,
                    // a direct request to get the keyboard out of the way, and
                    // it must obey even with a hardware keyboard attached (the
                    // user may be scrolling back to read something).
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }
            }

            // Messages + scroll-to-bottom button
            ChatMessageList(
                modifier = Modifier.weight(1f),
                scroll = scrollState,
                viewModel = viewModel,
                sessionId = sessionId,
                messages = messages,
                isStreaming = isStreaming,
                inputText = inputText,
                chatSearch = chatSearch,
                toolFold = toolFold,
                inputFocusRequester = inputFocusRequester,
                toolPreviewEnabled = toolPreviewEnabled,
                voiceScreenItems = voiceScreenItems,
                chatPaneWidthPx = chatPaneWidthPx,
                onOpenTerminalWithCommand = onOpenTerminalWithCommand,
                onOpenAgentTranscript = onOpenAgentTranscript,
                onPreviewAttachment = onPreviewAttachment,
                onEditProviderClick = onEditProviderClick,
                openSharePicker = openSharePicker,
                onDeleteFromHere = { deleteFromHereTargetId = it },
                onCompactAbove = { compactAboveTargetId = it },
                onOpenRetrySheet = { retrySheetSnapshot = viewModel.retryLog.value },
                scrollToPreviousUserTurn = scrollToPreviousUserTurn,
            )

            // T-chat-title-pill-edit: reuse SessionEditSheet from the session
            // list (same composable, exposed `internal`) so title + category
            // edits from the in-chat pill are visually + behaviourally
            // identical to the home-screen long-press flow.
            editingSession?.let { session ->
                com.openminis.app.ui.sessions.SessionEditSheet(
                    session = session,
                    onDismiss = { editingSession = null },
                    onSave = { newTitle, newCategory ->
                        viewModel.updateTitleAndCategory(newTitle, newCategory)
                        editingSession = null
                    },
                )
            }

            ChatComposer(
                scroll = scrollState,
                send = sendActions,
                viewModel = viewModel,
                sessionId = sessionId,
                inputText = inputText,
                messages = messages,
                isStreaming = isStreaming,
                chatSearch = chatSearch,
                inputFocusRequester = inputFocusRequester,
                chatInputFontScale = chatInputFontScale,
                providerRepository = providerRepository,
                onPreviewAttachment = onPreviewAttachment,
                onEditProviderClick = onEditProviderClick,
                voiceScreenItems = voiceScreenItems,
                onShowMoveSheetChange = { showMoveSheet = it },
                onWebAppSheetTargetChange = { webAppSheetTarget = it },
                onPreviewImageGalleryChange = { previewImageGallery = it },
            )

            if (showMoveSheet) {
                MoveToSessionSheet(
                    currentSessionId = sessionId,
                    chatRepository = chatRepository,
                    onDismiss = { showMoveSheet = false },
                    onSelect = { targetId ->
                        ChatViewModelStore.stashPendingTransfer(
                            ChatViewModelStore.PendingTransfer(
                                inputText = inputText,
                                attachments = viewModel.attachments.value,
                                // [T-android-moveto-stash-binding] Bind the stash to
                                // the chosen target so no other session can drain it.
                                targetId = targetId,
                            ),
                        )
                        viewModel.setInputText("")
                        viewModel.clearAttachments()
                        viewModel.clearShareInjectedFlag()
                        showMoveSheet = false
                        onMoveToSession(targetId)
                    },
                )
            }

            // Pre-send context gate (iOS "Context Near Capacity" alert).
            // Raised when the compact threshold is crossed and auto-compact is
            // OFF; with it on the ViewModel compacts silently and never gets
            // here. Three actions, matching iOS:
            //   Send Anyway                  — skip compaction entirely
            //   Compact & Send               — compact this once, pref untouched
            //   Compact & Enable Auto-Compact— compact AND opt in, so the
            //                                  threshold stops prompting from
            //                                  now on (iOS T-chat-auto-compact-opt-in)
            val showCompactBeforeSend by viewModel.showCompactBeforeSendPrompt.collectAsState()
            if (showCompactBeforeSend) {
                MinisAlertDialog(
                    // Back-gesture / scrim dismissal must NOT silently drop the
                    // user's text — cancelCompactBeforeSend puts it back in the
                    // composer.
                    onDismissRequest = { viewModel.cancelCompactBeforeSend() },
                    title = stringResource(R.string.context_near_capacity_title),
                    text = stringResource(R.string.context_near_capacity_message),
                    confirmText = stringResource(R.string.context_compact_and_send),
                    onConfirm = { viewModel.compactAndSendPending() },
                    dismissText = stringResource(R.string.context_send_anyway),
                    onDismiss = { viewModel.sendPendingWithoutCompacting() },
                    neutralText = stringResource(R.string.context_compact_and_enable_auto),
                    onNeutral = {
                        viewModel.compactAndSendPending(alsoEnableAutoCompact = true)
                    },
                )
            }

            // T137: Clear Chat confirmation. Wipes messages + agent history +
            // compact markers; the session row, workspace files, attachments,
            // and offload payloads are intentionally preserved (iOS parity).
            if (showClearChatDialog) {
                MinisAlertDialog(
                    onDismissRequest = { showClearChatDialog = false },
                    title = stringResource(R.string.chat_menu_clear_chat),
                    text = stringResource(R.string.chat_clear_dialog_body),
                    confirmText = stringResource(R.string.chat_clear_dialog_confirm),
                    isDestructive = true,
                    onConfirm = {
                        viewModel.clearChat()
                        viewModel.setInputText("")
                        showClearChatDialog = false
                    },
                )
            }
            // [H4/H5 宿主确认票据] 插件 / 005 写操作要执行时，执行器先发
            // 一张票据（操作名、目标、风险），分发侧挂起等用户决定。
            // 这张对话框就是那次确认：只有用户点了“确认执行”，票据才
            // 变成可用、宿主重调那一次操作；模型自己填 confirm=true、
            // 抄票据 id 重调、换目标、过期重放都执行不了。拒绝 / 关掉 /
            // 手势返回都按拒绝算（deny），分发侧把“用户拒绝了”还给模型。
            // 一次只弹一张（票据很少同时出现多张；先来的先确认）。
            val pendingTickets by ConfirmationTicketCenter.pendingTickets.collectAsState()
            val pendingTicket = pendingTickets.values.firstOrNull()
            if (pendingTicket != null) {
                MinisAlertDialog(
                    onDismissRequest = { ConfirmationTicketCenter.deny(pendingTicket.id) },
                    title = stringResource(R.string.confirm_ticket_title),
                    text = stringResource(
                        R.string.confirm_ticket_body,
                        pendingTicket.toolName,
                        pendingTicket.action,
                        pendingTicket.target,
                        pendingTicket.risk,
                    ),
                    confirmText = stringResource(R.string.confirm_ticket_confirm),
                    onConfirm = { ConfirmationTicketCenter.approve(pendingTicket.id) },
                    dismissText = stringResource(R.string.cancel),
                    onDismiss = { ConfirmationTicketCenter.deny(pendingTicket.id) },
                )
            }
            // [T-android-delete-from-here] Confirm before truncating. The cut
            // removes the tapped message AND everything after it with no undo,
            // so the body states how many messages that actually is — "delete
            // from here" alone doesn't convey whether it's one message or
            // forty. Counting from the live list keeps it accurate even if the
            // conversation grew while the menu was open.
            deleteFromHereTargetId?.let { targetId ->
                val affected = remember(targetId, messages) {
                    val idx = messages.indexOfFirst { it.id == targetId }
                    if (idx < 0) 0 else messages.size - idx
                }
                MinisAlertDialog(
                    onDismissRequest = { deleteFromHereTargetId = null },
                    title = stringResource(R.string.chat_longpress_delete_from_here),
                    text = pluralStringResource(
                        R.plurals.chat_delete_from_here_dialog_body,
                        affected,
                        affected,
                    ),
                    confirmText = stringResource(R.string.chat_delete_from_here_confirm),
                    isDestructive = true,
                    onConfirm = {
                        viewModel.deleteFromMessage(targetId)
                        deleteFromHereTargetId = null
                    },
                )
            }
            // [T-android-compact-above] Compaction replaces the history above
            // this point with a generated summary; the original turns stop
            // being sent to the model and there is no undo, so it confirms
            // first the way Delete From Here does.
            compactAboveTargetId?.let { targetId ->
                MinisAlertDialog(
                    onDismissRequest = { compactAboveTargetId = null },
                    title = stringResource(R.string.chat_longpress_compact_above),
                    text = stringResource(R.string.chat_compact_above_dialog_body),
                    confirmText = stringResource(R.string.chat_compact_above_confirm),
                    isDestructive = true,
                    onConfirm = {
                        viewModel.compactBefore(targetId)
                        compactAboveTargetId = null
                    },
                )
            }
            // [T-multi-select-share] The share picker (and, from it, the preview).
            com.openminis.app.ui.chat.share.ChatShareDebugHost(sessionId, viewModel, openSharePicker)
            shareRequest?.let { request ->
                com.openminis.app.ui.chat.share.ChatShareSelectionDialog(
                    request = request,
                    onDismiss = { shareRequest = null },
                )
            }
            // [T-new-chat-menu-entry] Streaming guard for the menu's New Chat:
            // confirm → stop the running task, then navigate to a fresh draft;
            // dismiss → stay in the current chat.
            // [T-stop-choice] With sub agents or scheduled tasks running, leaving
            // asks the same question as Stop: end only the current turn (they
            // keep running and report back to this chat) or everything.
            val newChatStopChoice = remember(showNewChatStopDialog) {
                if (showNewChatStopDialog) viewModel.stopSummary().takeIf { it.hasBackground } else null
            }
            if (newChatStopChoice != null) {
                StopChoiceDialog(
                    summary = newChatStopChoice,
                    canStopToolOnly = true,
                    onDismiss = { showNewChatStopDialog = false },
                    onToolOnly = {
                        showNewChatStopDialog = false
                        viewModel.stopCurrentToolOnly()
                        onNewChat()
                    },
                    onStopAll = {
                        showNewChatStopDialog = false
                        viewModel.stopByUser()
                        onNewChat()
                    },
                    title = stringResource(R.string.chat_menu_new_chat),
                    toolOnlyText = stringResource(R.string.chat_new_chat_stop_turn_only),
                    stopAllText = stringResource(R.string.chat_new_chat_stop_all),
                    body = stringResource(R.string.chat_new_chat_stop_dialog_body),
                )
            } else if (showNewChatStopDialog) {
                MinisAlertDialog(
                    onDismissRequest = { showNewChatStopDialog = false },
                    title = stringResource(R.string.chat_menu_new_chat),
                    text = stringResource(R.string.chat_new_chat_stop_dialog_body),
                    confirmText = stringResource(R.string.chat_new_chat_stop_dialog_confirm),
                    isDestructive = true,
                    onConfirm = {
                        showNewChatStopDialog = false
                        viewModel.cancelStream()
                        onNewChat()
                    },
                )
            }
            // [T-android-enhanced-cache] One-time extra-billing confirmation
            // before the first enable. Accepting records the durable ack and
            // turns the toggle on; subsequent enables skip the dialog.
            if (showEnhancedCacheDialog) {
                MinisAlertDialog(
                    onDismissRequest = { showEnhancedCacheDialog = false },
                    title = stringResource(R.string.chat_menu_enhanced_cache),
                    text = stringResource(R.string.enhanced_cache_dialog_body),
                    confirmText = stringResource(R.string.enhanced_cache_dialog_confirm),
                    onConfirm = {
                        viewModel.confirmAndEnableEnhancedCache()
                        showEnhancedCacheDialog = false
                    },
                )
            }
        }
        // Top gradient fade: messages fade into the Scaffold background.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(6.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(
                            ChatColors.background,
                            ChatColors.background.copy(alpha = 0f),
                        ),
                    )
                )
        )
        }
    }

    // [P0-1] Sheet 区已拆到 ChatSheetHost（见本文件末尾）：浏览器 /
    // Token 用量 / 记忆 / 技能 / MCP / 思考等级 / 模型选择 7 个 sheet
    // 在那里收集自己的开关状态，不再触发整屏重组。
    ChatSheetHost(
        viewModel = viewModel,
        sessionId = sessionId,
        memoryRepository = memoryRepository,
        skillRepository = skillRepository,
        mcpRepository = mcpRepository,
        providerRepository = providerRepository,
        availableGroups = availableGroups,
        selectedGroupId = selectedGroupId,
        showTokenUsageSheet = showTokenUsageSheet,
        onDismissTokenUsageSheet = { showTokenUsageSheet = false },
        showSkillsSheet = showSkillsSheet,
        onDismissSkillsSheet = { showSkillsSheet = false },
        showMcpsSheet = showMcpsSheet,
        onDismissMcpsSheet = { showMcpsSheet = false },
        showThinkingLevelSheet = showThinkingLevelSheet,
        onDismissThinkingLevelSheet = { showThinkingLevelSheet = false },
        showModelPicker = showModelPicker,
        onDismissModelPicker = { showModelPicker = false },
        onModelGroupsClick = onModelGroupsClick,
        onEditProviderClick = onEditProviderClick,
        reopenModelPickerOnResume = reopenModelPickerOnResume,
    )

    // Offload permission dialog
    OffloadPermissionDialog()

    // URL preview sheet — shown when a markdown link is tapped
    previewUrl?.let { url ->
        com.openminis.app.ui.components.UrlPreviewSheet(
            url = url,
            onDismiss = { previewUrl = null },
        )
    }

    // T146: immersive HTML preview — bottom sheet (90% height) by default,
    // with a Fullscreen button that swaps to a Dialog-based fullscreen
    // surface using the SAME WebViewHolder so the page never reloads.
    htmlPreviewHolder?.let { holder ->
        val onFullDismiss = {
            holder.destroy()
            htmlPreviewHolder = null
            htmlPreviewFallbackTitle = ""
            htmlPreviewFullscreen = false
        }
        if (htmlPreviewFullscreen) {
            com.openminis.app.ui.preview.WebPreviewFullscreenScreen(
                holder = holder,
                fallbackTitle = htmlPreviewFallbackTitle,
                onCollapseToSheet = {
                    holder.detach()
                    htmlPreviewFullscreen = false
                },
                onDismiss = onFullDismiss,
            )
        } else {
            com.openminis.app.ui.preview.WebPreviewBottomSheet(
                holder = holder,
                fallbackTitle = htmlPreviewFallbackTitle,
                pinSessionId = sessionId,
                onExpandFullscreen = {
                    holder.detach()
                    htmlPreviewFullscreen = true
                },
                onDismiss = onFullDismiss,
            )
        }
    }

    // T279: sandbox file preview is now routed through the NavHost
    // FILE_PREVIEW destination via onPreviewAttachment (see line ~1103),
    // matching how user-bubble attachments and "Browse Chat Files" already work.
    // The old in-place Dialog wrapper here was the source of the gray
    // status/nav bars — a Compose Dialog creates its own Window that
    // doesn't inherit MainActivity's enableEdgeToEdge, so the platform
    // default scrim painted over the bars regardless of what
    // FilePreviewScreen itself did.

    // Fullscreen image gallery — tapped image link from chat markdown or
    // composer chip. Pager-backed so multi-image messages support iOS-
    // style swipe between images. Single-image case is a 1-item list.
    previewImageGallery?.let { (items, startIdx) ->
        com.openminis.app.ui.components.ImageGalleryViewer(
            items = items,
            startIndex = startIdx,
            onDismiss = { previewImageGallery = null },
        )
    }

    // Fullscreen video player — tapped video link (mp4/mov/m4v/…) from chat
    // markdown. Reuses the same dialog player as the markdown-rendered
    // ![](minis://...) syntax so behaviour is consistent regardless of how
    // the LLM emitted the reference.
    previewVideoFile?.let { file ->
        com.openminis.app.ui.media.MinisFullscreenVideoPlayer(
            file = file,
            onDismiss = { previewVideoFile = null },
        )
    }

    // T-pwa-2: Add-to-Home-Screen sheet, hosted at screen level so it can
    // outlive the chip that triggered it (the chip Box may scroll out of
    // composition while the sheet is up).
    webAppSheetTarget?.let { target ->
        com.openminis.app.webapp.AddToHomeSheet(
            source = com.openminis.app.webapp.WebAppSource.ChatAttachment(
                uri = target.uri,
                fileName = target.fileName,
                sessionId = sessionId,
                sessionTitle = null,
            ),
            onDismiss = { webAppSheetTarget = null },
        )
    }
    } // CompositionLocalProvider
}

/**
 * [P0-1 续拆] 顶栏本体：从 ChatScreen() 的 Scaffold topBar 槽整块搬出。
 *
 * 原来 topBar 槽里 795 行（TopAppBar + 标题/模型行 + "…"菜单 + 速度子菜单 +
 * ScheduledTaskPill）都以 ChatScreen() 顶层作用域重组；现在它们在
 * ChatTopBar 里自收状态（model/provider/session/title/fallbackTrigger 等
 * 本来就在 topBar lambda 内收集，搬后仍在函数内收集），顶栏的重组不再
 * 经过 8000 行的 ChatScreen() 本体。
 *
 * 参数说明：viewModel / 各 Repository 直接传对象；messages / isStreaming /
 * availableGroups / selectedGroupId / showChatTitlePill 是顶层已收集的值；
 * showModelPicker 等 8 个开关在 ChatScreen 顶层与 ChatSheetHost / TAIL
 * 对话框共享（值 + onXxxChange，沿用 ChatSheetHost 的先例）；showChatMenu /
 * showSpeedMenu 只在顶栏内用，声明随本体搬进来；context / coroutineScope
 * 顶栏是唯一使用者，改为函数内 LocalContext / rememberCoroutineScope。
 *
 * 对照：JankDiag 的 newestRecompose/s（流式时最新行每秒重组数）在同一
 * 会话、同一模型上对比 logcat；顶栏只应在模型/分组/标题变化时重组。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    viewModel: ChatViewModel,
    providerRepository: ProviderRepository,
    memoryRepository: MemoryRepository?,
    skillRepository: com.openminis.app.data.repository.SkillRepository?,
    mcpRepository: com.openminis.app.data.repository.MCPRepository?,
    messages: List<ChatMessage>,
    isStreaming: Boolean,
    availableGroups: List<ModelGroup>,
    selectedGroupId: String?,
    showChatTitlePill: Boolean,
    modelPickerInteraction: MutableInteractionSource,
    chatSearch: com.openminis.app.ui.chat.search.ChatSearchController,
    openSharePicker: (String?) -> Unit,
    showModelPicker: Boolean,
    onShowModelPickerChange: (Boolean) -> Unit,
    showThinkingLevelSheet: Boolean,
    onShowThinkingLevelSheetChange: (Boolean) -> Unit,
    showSkillsSheet: Boolean,
    onShowSkillsSheetChange: (Boolean) -> Unit,
    showMcpsSheet: Boolean,
    onShowMcpsSheetChange: (Boolean) -> Unit,
    showTokenUsageSheet: Boolean,
    onShowTokenUsageSheetChange: (Boolean) -> Unit,
    showClearChatDialog: Boolean,
    onShowClearChatDialogChange: (Boolean) -> Unit,
    showNewChatStopDialog: Boolean,
    onShowNewChatStopDialogChange: (Boolean) -> Unit,
    showEnhancedCacheDialog: Boolean,
    onShowEnhancedCacheDialogChange: (Boolean) -> Unit,
    onEditingSessionChange: (com.openminis.app.data.db.ChatSessionEntity?) -> Unit,
    isTwoPane: Boolean,
    onToggleSidebar: (() -> Unit)?,
    sidebarCollapsed: Boolean,
    onBack: () -> Unit,
    onNewChat: () -> Unit,
    onOpenTerminal: () -> Unit,
    onBrowseChatFiles: () -> Unit,
) {
    // 顶栏内自有：原来在 ChatScreen 顶层取的 context / coroutineScope，
    // 顶栏是唯一使用者，改为函数内取，调用点不再传。
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    // 顶栏内自有：只在顶栏里用的两个菜单开关，从 ChatScreen 顶层搬进来。
    var showChatMenu by remember { mutableStateOf(false) }
    // [T-speed-tier] The "Speed ›" submenu, opened from the chat menu.
    var showSpeedMenu by remember { mutableStateOf(false) }
    Column {
            // [P0-1 拆分] 顶栏自收：只触发顶栏重组。
            val modelName by viewModel.modelName.collectAsState()
            val providerName by viewModel.providerName.collectAsState()
            val sessionTitle by viewModel.sessionTitle.collectAsState()
            val selectedGroupName by viewModel.selectedGroupName.collectAsState()
            TopAppBar(
                title = {
                    // iOS-style centered layout: "Minis" + group row + provider·model row
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val noFontPad = androidx.compose.ui.text.TextStyle(
                            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                        )
                        // Fallback pulse animation (iOS: 3× red pulse on model switch)
                        val fallbackTrigger by viewModel.fallbackTrigger.collectAsState()
                        // [T-navbar-failed-tint-residue] Keyed on the view model:
                        // in the two-pane layout this screen is re-bound to
                        // another chat in place, and an unkeyed alpha carried a
                        // half-finished flash into it. See runFallbackPulse.
                        val fallbackPulseAlpha = remember(viewModel) { androidx.compose.animation.core.Animatable(0f) }
                        // [T-android-fallback-pulse-replay] Only pulse for a
                        // fallback that happens while this screen is on show.
                        //
                        // `fallbackTrigger` is a monotonic counter that is never
                        // reset, and ChatViewModel is reused across visits to a
                        // session (ChatViewModelStore caches up to 4 normal /
                        // 6 child VMs), so a session that fell back during an
                        // EARLIER turn hands us a non-zero value the moment the
                        // screen is composed. `LaunchedEffect(key)` runs on
                        // first composition as well as on change, so the old
                        // `== 0` guard only suppressed sessions that had never
                        // fallen back at all: re-entering a session that had
                        // recovered onto a working model replayed the red pulse
                        // every time, reading as "it is switching models again"
                        // when nothing was happening. (The model itself was
                        // restored correctly from the persisted binding's
                        // `lastEntryId` — this was purely the animation.)
                        //
                        // iOS does not have the bug because `.onChange(of:)`
                        // ignores the initial value; baselining the counter at
                        // first composition reproduces that semantic. Keyed on
                        // `viewModel` so re-binding this composable to another
                        // session's VM re-takes the baseline.
                        val fallbackPulseBaseline = remember(viewModel) {
                            viewModel.fallbackTrigger.value
                        }
                        LaunchedEffect(viewModel, fallbackTrigger) {
                            // [audit-ux] Reduced motion: a 3x350 ms red flash
                            // is exactly what "Remove animations" (animator
                            // scale 0) should suppress. Alpha stays 0, so the
                            // title bar simply shows no pulse.
                            if (!animationsDisabled(context)) {
                                runFallbackPulse(fallbackTrigger, fallbackPulseBaseline, fallbackPulseAlpha.asPulseAlpha())
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Red.copy(alpha = 0.35f * fallbackPulseAlpha.value))
                                // [T-android-topbar-shrink] vertical 4dp→2dp.
                                // Combined with the expandedHeight drop below,
                                // closes the dead-space gap between the model
                                // name row and the TopAppBar bottom edge that
                                // T-topbar-model-row-clip's 76dp overshoot left
                                // behind. Horizontal 32dp keeps the fallback
                                // pulse highlight comfortably padded around
                                // the longest title.
                                .padding(horizontal = 32.dp, vertical = 2.dp),
                        ) {
                            // Nav title: current session title when one
                            // exists and the toggle is on, else fall back to
                            // the Soul name (matches the input placeholder
                            // "Message <SoulName>"), then to app_name
                            // ("Minis") as the terminal fallback.
                            // Tap opens the same SessionEditSheet used from
                            // the session list — drafts return null from
                            // loadSessionEntity so the sheet stays closed.
                            // SoulStore.cachedMetadata is the same source the
                            // input placeholder uses (see ~line 3581), so
                            // soul renames in Soul Settings reflect here live.
                            val topBarSoul by com.openminis.app.agent.SoulStore
                                .cachedMetadata.collectAsState()
                            val displayTitle = when {
                                showChatTitlePill
                                    && sessionTitle.isNotBlank()
                                    && sessionTitle != "New Chat" -> sessionTitle
                                topBarSoul.name.isNotBlank() -> topBarSoul.name
                                else -> stringResource(R.string.app_name)
                            }
                            Text(
                                text = displayTitle,
                                fontSize = 16.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ChatColors.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = noFontPad,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        coroutineScope.launch {
                                            onEditingSessionChange(viewModel.loadSessionEntity())
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                            // Model picker subtitle: green dot + group +
                            // provider/model. Tap opens the model picker —
                            // separated from the title above so tapping the
                            // title rows opens the rename sheet instead.
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    // [T-android-modelpicker-stuck-ripple] Own the
                                    // interaction source so the press can be
                                    // released explicitly. Opening the picker
                                    // sheet puts a modal window over this row, so
                                    // the pointer's UP never reaches the clickable:
                                    // Compose emits PressInteraction.Press with no
                                    // matching Release and the ripple stays lit
                                    // behind the sheet — still there after the
                                    // sheet closes, reading as a permanent grey
                                    // highlight on the title bar.
                                    .clickable(
                                        interactionSource = modelPickerInteraction,
                                        indication = ripple(),
                                    ) { onShowModelPickerChange(true) }
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                // Line 1: green dot + the active group OR
                                // model name + dropdown arrow
                                // (iOS: "● Default ⌄" / "● GPT-6 Astra ⌄")
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    // [T-quota-low-dot] green / yellow (the current
                                    // model's quota or balance is low) / orange
                                    // (signed out).
                                    com.openminis.app.ui.quota.ModelQuotaStatusDot(
                                        isAuthed = modelName.isNotEmpty(),
                                        activeEntryId = viewModel.activeEntryId,
                                        providerRepository = providerRepository,
                                    )
                                    // T-android-topbar-group-name-fallback:
                                    // _selectedGroupName is empty during the
                                    // brief window before loadSession's group
                                    // resolve runs, or whenever a binding
                                    // resolve fails. Falling straight to the
                                    // "Default" badge string masks the
                                    // active group's real name (e.g. the
                                    // onboarding-created "Default Models" or
                                    // any user-renamed group). Insert a real
                                    // fallback chain: collected VM value →
                                    // active/default group name from the live
                                    // config → terminal badge string. Mirrors
                                    // the #476 TopBar title fallback pattern
                                    // (commit b4c88775).
                                    //
                                    // [T-android-group-resolve-skip-uncredentialed]
                                    // ...but only while a group is ACTUALLY
                                    // bound. This chain used to run
                                    // unconditionally, so a session that failed
                                    // to resolve its group — and was therefore
                                    // running on a model from the new-chat
                                    // default chain, unrelated to any group —
                                    // still displayed the default group's name.
                                    // The header then contradicted the model
                                    // line right below it and made a real
                                    // routing failure read as normal operation,
                                    // which is what made that bug hard to spot.
                                    // Mirrors iOS, which keys the group glyph
                                    // off the binding (`isGroupBound`) rather
                                    // than off a name lookup.
                                    //
                                    // [T-android-topbar-manual-entry-name] What
                                    // this row shows when NO group is bound.
                                    // Returning "" there dropped the label and
                                    // the chevron both, so picking a model by
                                    // hand (which is exactly what unbinds the
                                    // group) left a bare green dot with no text
                                    // beside it — the row went blank precisely
                                    // when the user had just made an explicit
                                    // choice, and the only way back to the
                                    // picker was tapping an unlabelled dot.
                                    //
                                    // iOS renders one always-populated label
                                    // here: the group's name when bound, the
                                    // MODEL's name on a direct-entry pick, and
                                    // "No model selected" when nothing resolves
                                    // (SessionModelPicker.displayName(for:)),
                                    // marking the group case with an extra
                                    // stack glyph rather than by swapping the
                                    // text out. Match that chain so the row
                                    // always names something.
                                    val groupNameDisplay = selectedGroupName.ifEmpty {
                                        if (selectedGroupId == null) {
                                            // Direct-entry pick: name the model
                                            // that is actually in effect.
                                            modelName
                                        } else {
                                            val defaultGroupId = providerRepository.defaultPrimaryGroupId
                                            // The full word, not the picker's
                                            // model_picker_default_badge: that
                                            // one is abbreviated in some locales
                                            // to fit its capsule ("Predet.").
                                            availableGroups.firstOrNull { it.id == defaultGroupId }?.name
                                                ?: stringResource(R.string.common_default)
                                        }
                                    }.ifEmpty {
                                        // Nothing bound and no model resolved
                                        // yet. Still name the state instead of
                                        // collapsing to a dot, so the picker
                                        // keeps a visible, tappable label.
                                        stringResource(R.string.model_picker_no_model_selected)
                                    }
                                    if (groupNameDisplay.isNotEmpty()) {
                                        // [T-android-topbar-manual-entry-name]
                                        // Row 1 now names a model as readily as
                                        // a group, so the two cases would read
                                        // identically without this. iOS marks
                                        // the group case with a stack glyph
                                        // ahead of the label; Layers is the
                                        // same stand-in the model pickers here
                                        // already use for `square.stack.3d.up`.
                                        if (selectedGroupId != null) {
                                            Icon(
                                                Icons.Default.Layers,
                                                contentDescription = null,
                                                tint = ChatColors.tertiaryText,
                                                modifier = Modifier.size(10.dp),
                                            )
                                        }
                                        Text(
                                            text = groupNameDisplay,
                                            fontSize = 12.sp,
                                            lineHeight = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = ChatColors.secondaryText,
                                            maxLines = 1,
                                            style = noFontPad,
                                        )
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = ChatColors.tertiaryText,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                // Line 2: "provider · model" (iOS: "MiniMax ·
                                // MiniMax-M2.7") + the thinking-level badge laid
                                // out as a Row of two SEPARATE tappable siblings
                                // (mirrors iOS AIChatView row-2 HStack).
                                //
                                // [T-android-thinking-badge-navbar] Gesture
                                // separation: the whole subtitle Column above owns
                                // `clickable { showModelPicker = true }`, so a tap
                                // on the model text still opens the model picker.
                                // The badge declares its OWN `clickable` (see
                                // ThinkingLevelBadge), and in Compose the innermost
                                // clickable consumes the down/up events — so a tap
                                // that lands on the badge opens the thinking sheet
                                // and never bubbles up to the Column's model-picker
                                // handler. Two hit targets, zero gesture conflict,
                                // no pointerInput plumbing needed.
                                //
                                // Sizing: the model text takes `weight(1f, fill =
                                // false)` so it truncates first (Ellipsis) when the
                                // navbar is narrow; the badge has no weight, so it
                                // keeps its intrinsic width and always renders in
                                // full — the level label never gets clipped.
                                if (providerName.isNotEmpty() || modelName.isNotEmpty()) {
                                    val thinkingLevelBadgeState by viewModel.thinkingLevel.collectAsState()
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        // [T-codex-fast-mode] Speed badge ahead of the
                                        // resolved model name, shown only while a
                                        // faster tier is on AND the active model is
                                        // eligible (iOS 9e3c76ef row-3 placement).
                                        // [T-speed-tier-icons] Outline bolt for
                                        // Fast, solid bolt for Ultrafast.
                                        // displayedSpeedTier is already STANDARD for
                                        // an ineligible model, and FAST where
                                        // Ultrafast falls back.
                                        val navSpeedTier by viewModel.displayedSpeedTier.collectAsState()
                                        SpeedTierNavBadge(navSpeedTier)
                                        Text(
                                            text = if (providerName.isNotEmpty() && modelName.isNotEmpty()) {
                                                "$providerName · $modelName"
                                            } else {
                                                modelName.ifEmpty { providerName }
                                            },
                                            fontSize = 11.sp,
                                            lineHeight = 13.sp,
                                            color = ChatColors.tertiaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = noFontPad,
                                            // Yield first when space is tight; the
                                            // badge to the right stays intrinsic.
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        // Show the badge whenever thinking is on,
                                        // and ALSO when it's Off but the active
                                        // model supports deep thinking (iOS
                                        // parity, e6bd75efc): the icon + "Off"
                                        // pill is then a discoverable tap target
                                        // for enabling thinking via the level
                                        // sheet. The Off pill is gated on
                                        // currentModelSupportsReasoning so
                                        // non-reasoning models don't grow a dead
                                        // toggle; an enabled level still shows
                                        // unconditionally (user may have opted in
                                        // on an unknown-capability model).
                                        if (viewModel.availableThinkingLevels.isNotEmpty() &&
                                            (
                                                thinkingLevelBadgeState.isEnabled ||
                                                    viewModel.currentModelSupportsReasoning
                                            )
                                        ) {
                                            ThinkingLevelBadge(
                                                level = thinkingLevelBadgeState,
                                                onClick = { onShowThinkingLevelSheetChange(true) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                navigationIcon = {
                    // [T-android-tablet-split] See `isTwoPane`.
                    if (!isTwoPane) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    } else if (onToggleSidebar != null) {
                        // [T-android-tablet-sidebar-collapse] The slot the back
                        // arrow vacates in two-pane becomes the sidebar toggle.
                        //
                        // ONE glyph for both states — the list icon, meaning
                        // "the session list", with the action stated in the
                        // content description instead.
                        //
                        // A directional chevron was tried for the expanded
                        // state and is wrong here: this is the slot that used
                        // to hold the back arrow, so a leading chevron reads as
                        // "go back" — precisely the meaning two-pane removed.
                        // Swapping the glyph on toggle also makes the control
                        // look like two different buttons rather than one
                        // switch. A stable icon whose accessible label changes
                        // is both clearer and honest about what it targets.
                        //
                        // `Menu` rather than `List`, which this first used.
                        // List draws a bulleted list — dots plus rules — whose
                        // ink sat high and left in the 24dp box (measured 41x23
                        // px with its mass above centre), so it read as a small
                        // mark floating above the ⋮ at the other end of this
                        // same bar. Menu's three full-width bars fill the box
                        // symmetrically and optically centre against it; both
                        // glyphs now share a baseline to the pixel. Menu is
                        // also the conventional sidebar-toggle icon.
                        //
                        // [T-android-split-toggle-align] Two corrections, both
                        // measured on a Mate Pad against the SESSION LIST's
                        // toolbar rather than this bar's own ⋮ — the toggle sits
                        // hard against the pane seam, so the icons it is read
                        // beside are the list's Schedule/Terminal, not the
                        // kebab at the far end of this bar. Aligned only to the
                        // kebab, it measured 8px shorter and 3.5px lower than
                        // its actual neighbours.
                        //
                        // 1. `offset(y = -2.dp)`: this bar is 68dp (see
                        //    expandedHeight below — sized for the 3-row title
                        //    and NOT reducible without re-triggering
                        //    T-topbar-model-row-clip), while the list's bar is
                        //    M3's default 64dp. A TopAppBar centres its
                        //    navigation icon in its OWN height, so the 4dp
                        //    difference put this glyph 2dp below the list's row.
                        //    Offsetting by half the delta lands it on the list's
                        //    baseline while leaving the taller bar intact.
                        //
                        // 2. `size(28.dp)`: Menu's three bars ink only ~12 of
                        //    their 24dp viewport (bars at y=6/11/16), where the
                        //    circular Schedule and boxy Terminal fill ~20 of
                        //    theirs. At a matched box size Menu therefore reads
                        //    markedly lighter and smaller. Scaling the box to
                        //    28dp brings its ink to ~14dp, closing most of the
                        //    optical gap. The IconButton's 48dp touch target is
                        //    unchanged, so this is purely visual weight.
                        IconButton(
                            onClick = onToggleSidebar,
                            modifier = Modifier.offset(y = (-2).dp),
                        ) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = stringResource(
                                    if (sidebarCollapsed) {
                                        R.string.chat_show_sidebar
                                    } else {
                                        R.string.chat_hide_sidebar
                                    },
                                ),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                },
                actions = {
                    // iOS: "..." circle button → dropdown menu
                    Box {
                        IconButton(onClick = { showChatMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More")
                        }
                        MinisMenu(
                            expanded = showChatMenu,
                            onDismissRequest = { showChatMenu = false },
                        ) {
                            // [T-android-memory-enabled-minisconfig] Gate the
                            // "Memories in Session" item below on the session's
                            // live memoryEnabled — when memory is off the entry
                            // disappears, consistent with the per-session gating
                            // of the memory_get / memory_write tools and the
                            // system-prompt injection.
                            val menuMemoryEnabled by viewModel.memoryEnabled.collectAsState()
                            // [T-android-menu-icons-ios] Every row's icon goes
                            // through MenuItemIcon (one size, Outlined only) and
                            // follows the iOS SF Symbol for the same item, so the
                            // column reads as one set instead of a mix of filled
                            // and outlined glyphs of different weights.
                            // [T-new-chat-menu-entry] New Chat — first item
                            // (iOS parity: square.and.pencil at the top of the
                            // "..." menu). Streaming sessions confirm first.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_menu_new_chat)) },
                                onClick = {
                                    showChatMenu = false
                                    if (isStreaming) {
                                        onShowNewChatStopDialogChange(true)
                                    } else {
                                        onNewChat()
                                    }
                                },
                                leadingIcon = {
                                    MenuItemIcon(MinisIcons.SquareAndPencil)
                                },
                            )
                            // [T-multi-select-share] Share Chat… beside New Chat (iOS
                            // groups them), disabled while the chat has nothing to share.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_share_share_chat)) },
                                enabled = messages.isNotEmpty(),
                                onClick = {
                                    showChatMenu = false
                                    openSharePicker(null)
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.IosShare)
                                },
                            )
                            // [T-in-chat-search] Search in Chat, after Share Chat…
                            // as in the iOS "…" menu.
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_search_in_chat)) },
                                enabled = messages.isNotEmpty(),
                                onClick = {
                                    showChatMenu = false
                                    chatSearch.activate()
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Default.Search)
                                },
                            )
                            MinisMenuDivider()
                            // Clear Chat (iOS parity, red)
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_menu_clear_chat), color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    showChatMenu = false
                                    onShowClearChatDialogChange(true)
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.Delete, tint = MaterialTheme.colorScheme.error)
                                },
                            )
                            MinisMenuDivider()
                            // Open Terminal (iOS parity) — session-bound, starts in /var/minis
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_menu_open_terminal)) },
                                onClick = {
                                    showChatMenu = false
                                    onOpenTerminal()
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.Terminal)
                                },
                            )
                            // Open Browser (iOS parity)
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_menu_open_browser)) },
                                onClick = {
                                    showChatMenu = false
                                    viewModel.toggleBrowserSheet()
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.Language)
                                },
                            )
                            // Browse Chat Files (iOS parity) — opens file browser at /var/minis
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_menu_browse_chat_files)) },
                                onClick = {
                                    showChatMenu = false
                                    onBrowseChatFiles()
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.Folder)
                                },
                            )
                            MinisMenuDivider()
                            // Session Skills (iOS parity)
                            if (skillRepository != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.session_skills_title)) },
                                    onClick = {
                                        showChatMenu = false
                                        onShowSkillsSheetChange(true)
                                    },
                                    leadingIcon = {
                                        MenuItemIcon(Icons.Outlined.Extension)
                                    },
                                )
                            }
                            // [T-mcp-integration-android] MCPs in Session, next to Skills.
                            if (mcpRepository != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.session_mcps_title)) },
                                    onClick = {
                                        showChatMenu = false
                                        onShowMcpsSheetChange(true)
                                    },
                                    leadingIcon = {
                                        MenuItemIcon(Icons.Outlined.Handyman)
                                    },
                                )
                            }
                            // Session Memory (iOS parity)
                            if (memoryRepository != null && menuMemoryEnabled) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.session_memory_title)) },
                                    onClick = {
                                        showChatMenu = false
                                        viewModel.toggleMemorySheet()
                                    },
                                    leadingIcon = {
                                        MenuItemIcon(Icons.Outlined.Psychology)
                                    },
                                )
                            }
                            MinisMenuDivider()
                            // Token Usage (iOS parity)
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_token_usage)) },
                                onClick = {
                                    showChatMenu = false
                                    onShowTokenUsageSheetChange(true)
                                },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.Tag)
                                },
                            )
                            // Enhanced Cache (iOS parity, commit 57aaf122):
                            // 1-hour Anthropic cache TTL. Only shown for the
                            // official Anthropic API (not relays / other
                            // providers) — showEnhancedCacheToggle recomputes on
                            // model/provider switch. First enable prompts a
                            // one-time extra-billing confirmation.
                            val showEnhancedCache by viewModel.showEnhancedCacheToggle.collectAsState()
                            val enhancedCacheOn by viewModel.enhancedCacheEnabled.collectAsState()
                            if (showEnhancedCache) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_menu_enhanced_cache)) },
                                    onClick = {
                                        if (enhancedCacheOn) {
                                            viewModel.setEnhancedCacheEnabled(false)
                                        } else if (viewModel.isEnhancedCacheConfirmed()) {
                                            viewModel.setEnhancedCacheEnabled(true)
                                        } else {
                                            showChatMenu = false
                                            onShowEnhancedCacheDialogChange(true)
                                        }
                                    },
                                    leadingIcon = {
                                        MenuItemIcon(Icons.Outlined.History)
                                    },
                                    trailingIcon = {
                                        SettingsSwitch(
                                            checked = enhancedCacheOn,
                                            onCheckedChange = {
                                                if (enhancedCacheOn) {
                                                    viewModel.setEnhancedCacheEnabled(false)
                                                } else if (viewModel.isEnhancedCacheConfirmed()) {
                                                    viewModel.setEnhancedCacheEnabled(true)
                                                } else {
                                                    showChatMenu = false
                                                    onShowEnhancedCacheDialogChange(true)
                                                }
                                            },
                                        )
                                    },
                                )
                            }
                            // [T-codex-fast-mode] Fast Mode (iOS parity,
                            // fb671083 + 838ba929): shown when the active model
                            // is a gpt-family model served through the
                            // Responses path (useResponsesAPI instance or Codex
                            // OAuth). App-level persisted toggle; while on, the
                            // Responses body carries service_tier="priority"
                            // (≈1.5x faster at 2x credit burn on the ChatGPT
                            // subscription) and the nav model row shows a bolt
                            // badge. Sits next to Enhanced Cache — both are
                            // model-invocation controls (iOS 09944220 grouping).
                            //
                            // [T-speed-tier] On a model that also offers
                            // Ultrafast the switch becomes a "Speed ›" row that
                            // opens a Standard / Fast / Ultrafast submenu and
                            // shows the current tier. Everywhere else the row
                            // stays exactly the old single switch.
                            val showFastMode by viewModel.showFastModeToggle.collectAsState()
                            val showUltrafast by viewModel.showUltrafastOption.collectAsState()
                            val shownSpeedTier by viewModel.displayedSpeedTier.collectAsState()
                            val fastModeOn = shownSpeedTier != com.openminis.app.data.SpeedTier.STANDARD
                            if (showFastMode && showUltrafast) {
                                DropdownMenuItem(
                                    // [T-android-ultrafast-align] Named after the
                                    // feature ("Fast Mode"), as on iOS 43b3f006f;
                                    // the tiers inside keep their names.
                                    text = { Text(stringResource(R.string.chat_menu_fast_mode_tier)) },
                                    onClick = {
                                        showChatMenu = false
                                        showSpeedMenu = true
                                    },
                                    // [T-speed-tier-icons] The entry is a
                                    // speedometer (iOS `speedometer`); the
                                    // trailing text names the tier, no icon.
                                    leadingIcon = {
                                        MenuItemIcon(com.openminis.app.ui.components.SpeedTierIcons.Speedometer)
                                    },
                                    trailingIcon = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                speedTierLabel(shownSpeedTier),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Icon(
                                                Icons.Default.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                )
                            } else if (showFastMode) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_menu_fast_mode)) },
                                    onClick = { viewModel.setFastModeEnabled(!fastModeOn) },
                                    // [T-speed-tier-icons] Fast = outline bolt,
                                    // the same glyph as its submenu row.
                                    leadingIcon = {
                                        MenuItemIcon(com.openminis.app.ui.components.SpeedTierIcons.BoltOutline)
                                    },
                                    trailingIcon = {
                                        SettingsSwitch(
                                            checked = fastModeOn,
                                            onCheckedChange = { viewModel.setFastModeEnabled(it) },
                                        )
                                    },
                                )
                            }
                            // Auto Compact: app-level persisted toggle mirroring
                            // iOS `autoCompactEnabled`. On → crossing the
                            // compact threshold before a send compacts silently
                            // and sends; off → the user is asked first. Lives
                            // beside Fast Mode because both are model-invocation
                            // controls the user flips mid-conversation.
                            val autoCompactOn by viewModel.autoCompactEnabled.collectAsState()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.chat_menu_auto_compact)) },
                                onClick = { viewModel.setAutoCompactEnabled(!autoCompactOn) },
                                leadingIcon = {
                                    MenuItemIcon(Icons.Outlined.CloseFullscreen)
                                },
                                trailingIcon = {
                                    SettingsSwitch(
                                        checked = autoCompactOn,
                                        onCheckedChange = { viewModel.setAutoCompactEnabled(it) },
                                    )
                                },
                            )
                            // T287: debug-only crash trigger so the user can verify
                            // ACRA/native crash log generation (T283). Throws a
                            // RuntimeException from the click handler — the
                            // uncaught-exception handler catches it and writes
                            // a crash-<stamp>.log under filesDir/logs/.
                            if (BuildConfig.DEBUG) {
                                MinisMenuDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(R.string.debug_trigger_crash_menu),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        showChatMenu = false
                                        throw RuntimeException(
                                            "Debug crash triggered by user (T287)",
                                        )
                                    },
                                    leadingIcon = {
                                        MenuItemIcon(
                                            Icons.Outlined.BugReport,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                )
                            }
                        }
                        // [T-speed-tier] Speed submenu: three mutually exclusive
                        // tiers, the current one checked. Anchored like the chat
                        // menu it came from.
                        MinisMenu(
                            expanded = showSpeedMenu,
                            onDismissRequest = { showSpeedMenu = false },
                        ) {
                            val currentTier by viewModel.displayedSpeedTier.collectAsState()
                            for (tier in com.openminis.app.data.SpeedTier.entries) {
                                DropdownMenuItem(
                                    text = { Text(speedTierLabel(tier)) },
                                    onClick = {
                                        viewModel.setSpeedTier(tier)
                                        showSpeedMenu = false
                                    },
                                    leadingIcon = { SpeedTierMenuGlyph(tier) },
                                    trailingIcon = {
                                        if (tier == currentTier) {
                                            Icon(
                                                Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                },
                windowInsets = WindowInsets.statusBars,
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
                    containerColor = ChatColors.background.copy(alpha = 0.92f),
                    scrolledContainerColor = ChatColors.background.copy(alpha = 0.92f),
                ),
                // [T-android-topbar-shrink] 76dp → 68dp. The earlier
                // T-topbar-model-row-clip fix bumped 60dp → 76dp to give the
                // 3-row title (14sp/lh17 + 12sp/lh14 + 11sp/lh13 ≈ 44sp text
                // + 4dp+2dp+1dp vertical padding ≈ 51dp on mdpi, mid-60s on
                // xxhdpi) room to breathe — but overshot, leaving visible
                // dead-space below the model row. This trim pairs with the
                // outer Column's vertical-padding drop (4dp→2dp above):
                // budget is now ~44sp text + 2dp+2dp+1dp ≈ 49dp typical,
                // ~58-62dp at xxhdpi 2.625× rounding. 68dp keeps a 6-10dp
                // safety margin so the model name still fits at any
                // user-configured font scale on xhdpi/xxhdpi without
                // re-clipping (T-topbar-model-row-clip regression check).
                // Font sizes + lineHeights stay untouched per spec.
                expandedHeight = 68.dp,
            )
            // [T-port-sched-pill-visible] The REAL session id, read when the
            // pill composes. A new chat opens as a "__new__…" draft and gets
            // its id on the first message, while `sessionId` here stays the
            // draft id - so the pill matched no task in a chat started fresh.
            ScheduledTaskPill(currentSessionId = { viewModel.currentSessionId })
    }
}


/**
 * [P0-1 ChatScreen 全屏重组拆分] Sheet 区宿主：7 个 bottom sheet
 * 从 ChatScreen() 顶层搬出来，单独成一个 @Composable。
 *
 * 为什么拆这一区：ChatScreen() 原来在顶层 collectAsState 了 75 个
 * 状态，任何一个变都让整个 8000 行的屏重组。Sheet 的开关状态
 * （浏览器 / Token 用量 / 记忆 / 技能 / MCP / 思考等级 / 模型选择）
 * 只在 sheet 打开时才需要，搬进这个宿主后：
 * - `showBrowserSheet` / `showMemorySheet` / `memoryToolRecords`
 *   三个 flow 收集从 ChatScreen 顶层移走，只在宿主里收集，
 *   它们的排放不再触发整屏重组；
 * - 7 个 sheet 的 `if` 块不再随 ChatScreen 的每一次重组而重组。
 * [P0-1 续拆] 顶栏 / 列表 / composer 的收集已按同一模式下移，不再
 * 经过 ChatScreen 顶层：model/provider/session/title 在 topBar 里收；
 * revealedUsageIds / hasOlderMessages / canResume / compactProgress /
 * error 在列表 Box 里收；contextUsage / contextUsageHint / pastedTexts
 * 在 composer Column 里收；share / clear-chat / 权限 / snackbar 四个
 * 纯 effect 抽成文件末尾的小宿主。顶层只剩 6 个跨区共享的收集。
 * [P0-1 续拆-2] 顶栏本体已整块搬进 ChatTopBar（本文件，Scaffold 的
 * topBar 槽只剩一次调用，795 行）；列表与 composer 两块本体仍没整块
 * 搬：它们共享顶层定义的滚动/发送 lambda 与几十个 remember 状态，
 * 且列表独用的状态（isNearBottom / readingAnchor / flatRowIndexByKey /
 * scrollToPreviousUserTurn 等）又被顶层的滚动跟随 LaunchedEffect
 * （约 1879–2530 行）引用，下移会先断掉那些 effect——要拆这两块，
 * 需先把跟随 effect 一并下移或重组，单次搬移在无本地编译验证的
 * 情况下风险过高，留给后续。
 *
 * 对照：JankDiag 的 newestRecompose/s（流式时最新行每秒重组数）
 * 是衡量指标；拆分前后在同一会话、同一模型上对比 logcat。
 */
@Composable
private fun ChatSheetHost(
    viewModel: ChatViewModel,
    sessionId: String,
    memoryRepository: MemoryRepository?,
    skillRepository: com.openminis.app.data.repository.SkillRepository?,
    mcpRepository: com.openminis.app.data.repository.MCPRepository?,
    providerRepository: ProviderRepository,
    availableGroups: List<com.openminis.app.data.model.ModelGroup>,
    selectedGroupId: String?,
    showTokenUsageSheet: Boolean,
    onDismissTokenUsageSheet: () -> Unit,
    showSkillsSheet: Boolean,
    onDismissSkillsSheet: () -> Unit,
    showMcpsSheet: Boolean,
    onDismissMcpsSheet: () -> Unit,
    showThinkingLevelSheet: Boolean,
    onDismissThinkingLevelSheet: () -> Unit,
    showModelPicker: Boolean,
    onDismissModelPicker: () -> Unit,
    onModelGroupsClick: () -> Unit,
    onEditProviderClick: (instanceId: String) -> Unit,
    reopenModelPickerOnResume: () -> Unit,
) {
    // 原来在 ChatScreen 顶层收集的三个 flow，改到这里收集。
    val showBrowserSheet by viewModel.showBrowserSheet.collectAsState()
    val showMemorySheet by viewModel.showMemorySheet.collectAsState()
    val memoryToolRecords by viewModel.memoryToolRecords.collectAsState()
    // Browser bottom sheet
    if (showBrowserSheet) {
        BrowserSheet(
            tabPool = viewModel.browserTabPool,
            onDismiss = { viewModel.dismissBrowserSheet() },
        )
    }

    // Session Token Usage bottom sheet
    if (showTokenUsageSheet) {
        TokenUsageSheet(
            viewModel = viewModel,
            onDismiss = { onDismissTokenUsageSheet() },
        )
    }

    // Memory bottom sheet
    if (showMemorySheet && memoryRepository != null) {
        SessionMemorySheet(
            memoryRepository = memoryRepository,
            toolRecords = memoryToolRecords,
            onDismiss = { viewModel.dismissMemorySheet() },
            onRevokeRecord = { record -> viewModel.revokeMemoryRecord(record) },
            onSaveRecord = { record, newContent -> viewModel.replaceMemoryRecord(record, newContent) },
        )
    }

    // Session Skills bottom sheet
    if (showSkillsSheet && skillRepository != null) {
        SessionSkillsSheet(
            skillRepository = skillRepository,
            sessionId = sessionId,
            onDismiss = { onDismissSkillsSheet() },
        )
    }

    // [T-mcp-integration-android] MCPs-in-Session sheet.
    if (showMcpsSheet && mcpRepository != null) {
        SessionMcpsSheet(
            mcpRepository = mcpRepository,
            sessionId = sessionId,
            onDismiss = { onDismissMcpsSheet() },
        )
    }

    // [T-android-thinking-badge-navbar] Thinking-level sheet opened by tapping
    // the navbar thinking badge. Mirrors iOS ThinkingLevelSheetView: an Off row
    // plus every level the current model supports, each selectable.
    if (showThinkingLevelSheet) {
        val currentThinkingLevel by viewModel.thinkingLevel.collectAsState()
        ThinkingLevelSheet(
            currentLevel = currentThinkingLevel,
            availableLevels = viewModel.availableThinkingLevels,
            onSelect = { level ->
                viewModel.setThinkingLevel(level)
                onDismissThinkingLevelSheet()
            },
            onDismiss = { onDismissThinkingLevelSheet() },
        )
    }

    // Model Picker bottom sheet
    if (showModelPicker) {
        val config by providerRepository.config.collectAsState()
        val activeEntryId by viewModel.activeEntryId.collectAsState()

        // When the user picks a model whose output is image/audio/video, defer
        // the actual binding behind a confirmation dialog — those models can't
        // drive an Agent loop, so we steer the user toward a text-output model
        // (or, if they really want it, hint at adding it as a tool inside an
        // Agent loop instead).
        var pendingNonTextSelection by remember {
            mutableStateOf<PendingNonTextSelection?>(null)
        }
        val resolveImageLabel = stringResource(R.string.model_picker_modality_image)
        val resolveAudioLabel = stringResource(R.string.model_picker_modality_audio)
        val resolveVideoLabel = stringResource(R.string.model_picker_modality_video)
        fun nonTextLabelFor(model: LLMModel): String? {
            val mods = model.outputModalities?.map { it.lowercase() } ?: emptyList()
            return when {
                "image" in mods -> resolveImageLabel
                "audio" in mods -> resolveAudioLabel
                "video" in mods -> resolveVideoLabel
                else -> null
            }
        }
        fun entryById(entryId: String): ModelEntry? =
            config.modelEntries.firstOrNull { it.id == entryId }

        ModelPickerSheet(
            groups = availableGroups,
            selectedGroupId = selectedGroupId,
            activeEntryId = activeEntryId,
            defaultPrimaryGroupId = config.defaultPrimaryGroupId,
            config = config,
            providerRepository = providerRepository,
            onSelectGroup = { groupId ->
                val group = availableGroups.firstOrNull { it.id == groupId }
                val firstEntry = group?.memberEntryIds?.firstNotNullOfOrNull(::entryById)
                val label = firstEntry?.model?.let(::nonTextLabelFor)
                if (label != null) {
                    pendingNonTextSelection = PendingNonTextSelection.Group(
                        groupId = groupId,
                        modelDisplayName = firstEntry.model.displayName,
                        modalityLabel = label,
                    )
                } else {
                    viewModel.selectGroup(groupId)
                    onDismissModelPicker()
                }
            },
            onSelectGroupEntry = { groupId, entryId ->
                val entry = entryById(entryId)
                val label = entry?.model?.let(::nonTextLabelFor)
                if (entry != null && label != null) {
                    pendingNonTextSelection = PendingNonTextSelection.GroupEntry(
                        groupId = groupId,
                        entryId = entryId,
                        modelDisplayName = entry.model.displayName,
                        modalityLabel = label,
                    )
                } else {
                    viewModel.selectGroupEntry(groupId, entryId)
                    onDismissModelPicker()
                }
            },
            onSelectEntry = { entryId ->
                val entry = entryById(entryId)
                val label = entry?.model?.let(::nonTextLabelFor)
                if (entry != null && label != null) {
                    pendingNonTextSelection = PendingNonTextSelection.Entry(
                        entryId = entryId,
                        modelDisplayName = entry.model.displayName,
                        modalityLabel = label,
                    )
                } else {
                    viewModel.selectEntry(entryId)
                    onDismissModelPicker()
                }
            },
            onDismiss = { onDismissModelPicker() },
            // [T-android-modelpicker-group-edit] Close the picker first, then
            // navigate — pushing the management screen on top of an open bottom
            // sheet leaves the sheet lingering behind it on back.
            onEditGroups = {
                onDismissModelPicker()
                reopenModelPickerOnResume()
                onModelGroupsClick()
            },
            onEditProvider = { instanceId ->
                onDismissModelPicker()
                reopenModelPickerOnResume()
                onEditProviderClick(instanceId)
            },
        )

        pendingNonTextSelection?.let { pending ->
            MinisAlertDialog(
                onDismissRequest = { pendingNonTextSelection = null },
                title = stringResource(R.string.model_picker_non_text_warning_title),
                text = stringResource(
                    R.string.model_picker_non_text_warning_body,
                    pending.modelDisplayName,
                    pending.modalityLabel,
                    pending.modalityLabel,
                ),
                confirmText = stringResource(R.string.model_picker_non_text_warning_use_anyway),
                dismissText = stringResource(R.string.model_picker_non_text_warning_choose_other),
                onConfirm = {
                    when (val sel = pending) {
                        is PendingNonTextSelection.Group -> viewModel.selectGroup(sel.groupId)
                        is PendingNonTextSelection.GroupEntry ->
                            viewModel.selectGroupEntry(sel.groupId, sel.entryId)
                        is PendingNonTextSelection.Entry -> viewModel.selectEntry(sel.entryId)
                    }
                    pendingNonTextSelection = null
                    onDismissModelPicker()
                },
            )
        }
    }
}


// [T-android-split-chat] UserMessageBubble / UserAttachmentList /
// FileAttachmentTile / fileIconFor / ImageGalleryDialog moved verbatim to
// ChatUserMessageUI.kt.
// [T-android-split-chat] FlatChatItem / mergeStreamingOverlay / buildFlatChatItems
// moved verbatim to ChatFlatItems.kt (now internal).

// [T-android-split-chat] AssistantHeader / AssistantMessageView /
// BoundsTrackedBlock / InlineErrorBanner / ToolStopButton /
// formatToolDetailsForClipboard / ToolCallPill / ThinkingBlock moved verbatim
// to ChatAssistantMessageUI.kt.

// ─── Tool Detail Bottom Sheet (iOS: ToolLiveSheet — nav bar + content + bottom bar) ──

// [T-android-split-chat] ToolDetailSheet + helpers (extractShellCommand,
// extractPartialJsonString, chunkToolOutput, initialRevealChunks,
// LazyRevealToolText, EditorCard) moved verbatim to ChatToolDetailUI.kt.
// [T-android-split-chat] AttachmentChip / InputCircleButton / MicButton /
// ToolPreviewThumbnail / FloatingToolStatusBar / ThinkingLevelPicker moved
// verbatim to ChatComposerWidgets.kt.

// [T-android-split-chat] createCameraOutputUri / getFileName /
// PendingNonTextSelection moved verbatim to ChatScreenHelpers.kt (now internal).


// [T-android-split-chat] fuzzyMatch / ModelPickerSheet / providerDotColor moved
// verbatim to ChatModelPickerSheet.kt (ModelPickerSheet now internal).

// [T-android-split-chat] BorderedMarkdownTable / FallbackInfoBlock /
// CompactSummarySheet / parseInlineMarkdown / rememberBrowserLiveSnapshot /
// ResumeBanner / SwipeToSendHint moved verbatim to ChatMiscViews.kt.
// Sun May 24 11:01:25 CST 2026

/**
 * [T-android-thinking-badge-navbar] Compact thinking-level pill shown on the
 * navbar's "provider · model" line (iOS AIChatView.thinkingLevelBadge parity).
 *
 * Deliberately smaller than the 11sp model-name text next to it — a 9dp
 * lightbulb + 9sp level label — so it reads as secondary auxiliary info and
 * never crowds out the model name. Uses [Icons.Default.Lightbulb], the same
 * glyph the `/thinking` slash command uses.
 *
 * Colors mirror iOS AIChatView.thinkingLevelBadge exactly — a NEUTRAL look, not
 * an accent one. iOS uses `foregroundStyle(secondaryText)` on a
 * `Capsule().fill(Color.secondary.opacity(0.10))` background; the Compose
 * equivalents are `onSurfaceVariant` (secondary grey) for the icon+label and
 * `onSurface.copy(alpha = 0.08f)` (a faint translucent grey) for the capsule.
 * We deliberately do NOT use `primary` / `primaryContainer` / the app's blue
 * thinking accent here: the badge is passive status ("thinking is on, at this
 * level"), not a call-to-action, so a blue highlight would over-emphasize it
 * and clash with the grey "provider · model" text it sits beside. Both colors
 * are theme tokens, so the badge adapts to light/dark automatically.
 *
 * Also mounted when thinking is Off on a reasoning-capable model (iOS parity,
 * e6bd75efc): the pill then reads icon + "Off" as a tap target for enabling
 * deep thinking. The icon is dimmed to 0.4 alpha in that state, matching the
 * Off-row convention in [ThinkingLevelSheet].
 *
 * It carries its OWN clickable (which consumes the tap) so a tap on the badge
 * opens the thinking-level sheet instead of the model picker owned by the
 * enclosing subtitle Column — see the call site for the full gesture-separation
 * rationale.
 */
@Composable
private fun ThinkingLevelBadge(
    level: com.openminis.app.data.model.ThinkingLevel,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    // Secondary grey for icon + label (iOS secondaryText parity) — no accent.
    val badgeColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            // Faint translucent-grey capsule (iOS Color.secondary.opacity(0.10)).
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            // Own clickable → consumes the tap, opens the thinking sheet.
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Lightbulb,
            contentDescription = null,
            // Dimmed in the Off state (sheet Off-row convention) so "Off" reads
            // as "thinking disabled" at a glance.
            tint = if (level.isEnabled) badgeColor else badgeColor.copy(alpha = 0.4f),
            modifier = Modifier.size(9.dp),
        )
        Text(
            text = level.localizedName(context),
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Medium,
            color = badgeColor,
            maxLines = 1,
        )
    }
}

/**
 * [T-android-thinking-badge-navbar] Bottom-sheet thinking-level selector opened
 * from [ThinkingLevelBadge]. Mirrors iOS ThinkingLevelSheetView: an Off row
 * followed by every level the current model supports; the active level shows a
 * trailing check. Selecting any row calls [onSelect] (which also dismisses).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ThinkingLevelSheet(
    currentLevel: com.openminis.app.data.model.ThinkingLevel,
    availableLevels: List<com.openminis.app.data.model.ThinkingLevel>,
    onSelect: (com.openminis.app.data.model.ThinkingLevel) -> Unit,
    onDismiss: () -> Unit,
) {
    // Off is always offered (turns thinking off); availableLevels already
    // excludes Off, so prepend it. De-dup defensively in case a caller ever
    // includes it.
    val rows = remember(availableLevels) {
        listOf(com.openminis.app.data.model.ThinkingLevel.OFF) +
            availableLevels.filter { it != com.openminis.app.data.model.ThinkingLevel.OFF }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(
                text = stringResource(R.string.thinking_level_sheet_title),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = ChatColors.primaryText,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            HorizontalDivider(color = ChatColors.toolBorder, thickness = 0.5.dp)
            val context = LocalContext.current
            rows.forEach { level ->
                // "Off selected" = the current level is disabled; otherwise an
                // exact match.
                val isSelected = if (level == com.openminis.app.data.model.ThinkingLevel.OFF) {
                    !currentLevel.isEnabled
                } else {
                    currentLevel == level
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(level) }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Lightbulb,
                        contentDescription = null,
                        tint = ChatColors.thinking.copy(
                            alpha = if (level == com.openminis.app.data.model.ThinkingLevel.OFF) 0.4f else 1f,
                        ),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = level.localizedName(context),
                        fontSize = 15.sp,
                        color = ChatColors.primaryText,
                        modifier = Modifier.weight(1f),
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = ChatColors.thinking,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}



/** [T-speed-tier] UI name of a speed tier. */
@Composable
private fun speedTierLabel(tier: com.openminis.app.data.SpeedTier): String = stringResource(
    when (tier) {
        com.openminis.app.data.SpeedTier.STANDARD -> R.string.chat_speed_standard
        com.openminis.app.data.SpeedTier.FAST -> R.string.chat_speed_fast
        com.openminis.app.data.SpeedTier.ULTRAFAST -> R.string.chat_speed_ultrafast
    },
)

/**
 * [T-speed-tier-icons] Leading glyph of a Speed submenu row, at the menu's
 * standard icon size: speedometer / outline bolt / solid bolt (iOS
 * `speedometer` / `bolt` / `bolt.fill`). Monochrome in the menu's content color.
 */
@Composable
private fun SpeedTierMenuGlyph(tier: com.openminis.app.data.SpeedTier) {
    MenuItemIcon(com.openminis.app.ui.components.SpeedTierIcons.forTier(tier))
}

/**
 * [T-codex-fast-mode] Nav-bar speed badge ahead of the model name (iOS
 * 9e3c76ef row-3 placement). [T-speed-tier-icons] One monochrome bolt: outline
 * for Fast, solid for Ultrafast (iOS `bolt` / `bolt.fill`); the orange circle
 * and the Ultrafast double bolt are gone. Nothing for Standard. The tier name
 * is its content description, so TalkBack reads "Fast" / "Ultrafast".
 */
@Composable
private fun SpeedTierNavBadge(tier: com.openminis.app.data.SpeedTier, textSize: TextUnit = 11.sp) {
    if (tier == com.openminis.app.data.SpeedTier.STANDARD) return
    // [T-android-ultrafast-align] The bolt is no taller than the capital letters
    // of the model name beside it (iOS 43b3f006f: scaled to the font's cap
    // height). A fixed 12dp box drew a bolt taller than the 11sp text. The cap
    // height is measured from the text size, so it follows the font scale; the
    // Row keeps the bolt vertically centred on the text.
    val density = LocalDensity.current
    val boxDp = remember(density, textSize) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = with(density) { textSize.toPx() }
        }
        val bounds = android.graphics.Rect()
        paint.getTextBounds("H", 0, 1, bounds)
        val ink = kotlin.math.ceil(bounds.height().toFloat())
        with(density) { com.openminis.app.ui.components.SpeedTierIcons.boltBoxForInk(ink).toDp() }
    }
    Icon(
        com.openminis.app.ui.components.SpeedTierIcons.forTier(tier),
        contentDescription = speedTierLabel(tier),
        tint = Color(0xFFFF9500),
        modifier = Modifier.size(boxDp),
    )
}

/**
 * [T-android-moveto-empty-content] Whether the composer holds share content
 * worth moving: non-blank text or at least one attachment. Port of iOS
 * AIChatView.hasMovableShareContent.
 */
internal fun hasMovableShareContent(inputText: String, attachmentCount: Int): Boolean =
    inputText.isNotBlank() || attachmentCount > 0

/**
 * [P0-1 续拆] Share 注入 effect：只收集 ShareCoordinator.bufferVersion，
 * 不再触发整屏重组。`draft` 初值改读 `viewModel.inputText.value`（effect
 * 执行时刻的最新值，比原来 composition 捕获的 `inputText` 更新），
 * 其余逻辑与原来 LaunchedEffect 逐行一致。
 */
@Composable
private fun ShareInjectionEffect(
    viewModel: ChatViewModel,
    sessionId: String,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val shareBufferVersion by com.openminis.app.share.ShareCoordinator.bufferVersion.collectAsState()
    androidx.compose.runtime.LaunchedEffect(shareBufferVersion) {
        if (shareBufferVersion == 0) return@LaunchedEffect
        // [T-android-share-routing] Only the chat the share was addressed to
        // takes it (the router - ChatSplitScaffold / AppNavigation - picks the
        // visible chat or opens a new draft). Any other chat composing at the
        // same moment gets null here and leaves it alone.
        val pending = com.openminis.app.share.ShareCoordinator.consumeBuffer(context, sessionId)
            ?: return@LaunchedEffect
        com.openminis.app.logging.AppLogger.info(
            "ChatScreen",
            "[Share] injecting ${pending.items.size} item(s) into chat session=$sessionId",
        )
        val sharedDir = com.openminis.app.share.SharedShareStore.sharedFileDirectory(context)
        // [T-android-share-buffer-merge] Accumulate locally rather than
        // reading `viewModel.inputText.value` once here (fresher than the
        // composition-captured `inputText`, which does NOT observe the
        // setInputText calls made here), then accumulating locally in `draft`.
        // so every text item was appended to the same stale base and only the
        // last one survived — a two-text share landed as just the second one
        // even after the store-level merge delivered both.
        var draft = viewModel.inputText.value
        for (item in pending.items) {
            when (item.kind) {
                com.openminis.app.share.PendingShare.Item.Kind.INLINE_TEXT -> {
                    val sep = if (draft.isNotEmpty()) "\n" else ""
                    val needsTrailingSpace = item.value.startsWith("http://") ||
                        item.value.startsWith("https://")
                    draft = draft + sep + item.value +
                        if (needsTrailingSpace) " " else ""
                    viewModel.setInputText(draft)
                }
                com.openminis.app.share.PendingShare.Item.Kind.ATTACHMENT -> {
                    viewModel.addAttachmentFromStagedShare(java.io.File(sharedDir, item.value))
                }
            }
        }
        // [XSessionDiag] Hypothesis 2: the composer state AFTER injection. If the
        // reported corrupted input was assembled here, this line holds it verbatim
        // (head-truncated) together with the session that received it — which is
        // the direct check against a user's "I only typed 你好" report.
        com.openminis.app.logging.AppLogger.info(
            "XSessionDiag",
            "[XSessionDiag] share/injected: session=${sessionId.take(8)} " +
                "items=${pending.items.size} draftLen=${draft.length} " +
                "draftHead=\"${draft.take(200).replace("\n", "\\n")}\"",
        )
        viewModel.markShareInjected()
        com.openminis.app.share.SharedShareStore.cleanSharedFiles(context)
        // [T-android-share-routing] Say where it went. The composer chip alone
        // was easy to miss, and a share that seemed to vanish was retried.
        // "New chat" means an empty one: a chat opened with the New Chat
        // button keeps its `__new__…` key for the life of the screen even
        // after its first message, so the key cannot tell.
        val isEmptyChat = viewModel.messages.value.isEmpty()
        val title = viewModel.sessionTitle.value.takeIf {
            it.isNotBlank() && it != ChatViewModel.UNTITLED_SESSION_TITLE
        }
        android.widget.Toast.makeText(
            context,
            when {
                isEmptyChat -> context.getString(com.openminis.app.R.string.share_added_new_chat)
                title != null -> context.getString(com.openminis.app.R.string.share_added_to_chat, title)
                else -> context.getString(com.openminis.app.R.string.share_added_this_chat)
            },
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}

/**
 * [P0-1 续拆] "/clear" 确认桥接：收集 clearChatConfirmRequested，
 * 到达时回调开对话框并立即 ack，避免重组时重复触发。
 */
@Composable
private fun ClearChatConfirmEffect(
    viewModel: ChatViewModel,
    onClearRequested: () -> Unit,
) {
    val clearChatRequested by viewModel.clearChatConfirmRequested.collectAsState()
    LaunchedEffect(clearChatRequested) {
        if (clearChatRequested) {
            onClearRequested()
            viewModel.ackClearChatConfirmRequest()
        }
    }
}

/**
 * [P0-1 续拆] Offload Android 权限请求流程：launcher + 待处理请求引用 +
 * pendingAndroidPermission 收集全在这里。原来三段都在 ChatScreen 顶层，
 * 其中 launcher 与 ref 只被这个 effect 用。
 */
@Composable
private fun OffloadPermissionEffect() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentPermissionsRef = remember { mutableStateOf<Array<String>>(emptyArray()) }
    val androidPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val perms = currentPermissionsRef.value
        val grantedNow = perms.isNotEmpty() && perms.any { p ->
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        }
        OffloadPermissionManager.respondToAndroidPermission(grantedNow)
    }
    val pendingAndroidPermission by OffloadPermissionManager.pendingAndroidPermission.collectAsState()
    LaunchedEffect(pendingAndroidPermission) {
        val req = pendingAndroidPermission ?: return@LaunchedEffect
        val perms = req.permissions.toTypedArray()
        // Short-circuit when everything's already granted — some OEM builds
        // launch a no-op dialog that still flashes on screen otherwise.
        val alreadyGranted = perms.isNotEmpty() && perms.any { p ->
            ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        }
        if (alreadyGranted) {
            OffloadPermissionManager.respondToAndroidPermission(true)
            return@LaunchedEffect
        }
        currentPermissionsRef.value = perms
        androidPermissionLauncher.launch(perms)
    }
}

/**
 * [P0-1 续拆] 顶层 error 进 snackbar：收集移到这里；列表里对 error 的
 * 那一次读取（resume 横幅条件）改在列表 Box 作用域里单独收集。
 */
@Composable
private fun ErrorSnackbarEffect(
    viewModel: ChatViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val error by viewModel.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
}


