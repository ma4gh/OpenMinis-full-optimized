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
 * [P0-1 续拆] composer 本体：从 ChatScreen() 的 Scaffold 内容区整块搬出。
 *
 * 原来 2304 行（输入区 Column + 斜杠/提及 popup + BasicTextField +
 * 附件行 + 按钮行 + 语音面板 + SwipeToSendHint）都在 ChatScreen() 顶层
 * 作用域重组；现在它们在 ChatComposer 里自收状态（contextUsage /
 * pastedTexts / showSlashMenu 等本来就在输入区内收集，搬后仍在函数内
 * 收集），输入区的重组不再经过 ChatScreen() 本体。
 *
 * 参数说明：scroll / send 是共享 holder；viewModel / inputText / messages /
 * isStreaming 是顶层已收集的值；chatSearch / voiceScreenItems 是顶层持有
 * 的控制器；inputFocusRequester / chatInputFontScale / providerRepository
 * 是顶层状态/仓库；其余 6 个是回调（只传 setter，不传 MutableState 本体）。
 * 只在 composer 内用的东西（inputFieldValue + 同步 LE、attachments 收集、
 * showAttachMenu、swipe 状态、inputFocused、ensureMicPermissionFlow、
 * 4 个 launcher）声明随本体一起搬进来，不再占顶层作用域。
 *
 * 对照：JankDiag 的 newestRecompose/s（流式时最新行每秒重组数）在同一
 * 会话、同一模型上对比 logcat；输入区只应在输入 / 附件 / slash 菜单
 * 变化时重组，流式 token 不应再触发它。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ChatComposer(
    scroll: ChatScrollState,
    send: ChatSendActions,
    viewModel: ChatViewModel,
    sessionId: String,
    inputText: String,
    messages: List<ChatMessage>,
    isStreaming: Boolean,
    chatSearch: com.openminis.app.ui.chat.search.ChatSearchController,
    inputFocusRequester: FocusRequester,
    chatInputFontScale: Float,
    providerRepository: ProviderRepository,
    onPreviewAttachment: (com.openminis.app.ui.sandbox.FileItem) -> Unit,
    onEditProviderClick: (String) -> Unit,
    voiceScreenItems: VoiceScreenItemsHolder,
    onShowMoveSheetChange: (Boolean) -> Unit,
    onWebAppSheetTargetChange: (InputAttachment?) -> Unit,
    onPreviewImageGalleryChange: (Pair<List<com.openminis.app.ui.components.ImageGalleryItem>, Int>?) -> Unit,
) {
    // [P0-1 续拆] 别名：与 ChatScreen 顶层同名，指向 holder/参数/本地
    // Local 里的同一份东西，所以下面搬入的本体一字不用改。
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val listState = scroll.listState
    var userScrolledAway by scroll.userScrolledAway
    val tracedScrollToItem = scroll.tracedScrollToItem
    val performSendOrEnqueue = send.performSendOrEnqueue
    val deferSendUntilVoiceFinished = send.deferSendUntilVoiceFinished
    val releaseComposerAfterSend = send.releaseComposerAfterSend
    val noteSendForInputModePref = send.noteSendForInputModePref
    var lastSendTimeMs by send.lastSendTimeMs
    var voiceUsedSinceClear by send.voiceUsedSinceClear
    val attachments by viewModel.attachments.collectAsState()
    var inputFieldValue by remember {
        mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(""))
    }
    androidx.compose.runtime.LaunchedEffect(inputText) {
        if (inputFieldValue.text != inputText) {
            // [T-android-slash-menu-align-ios-prepend] Honor a one-shot caret
            // override from the slash flow (prepend "/ " → caret 1; insert
            // "/<skill> " → caret after the prefix). Read-and-clear so it
            // applies exactly once; otherwise default the caret to the end
            // (existing behavior). Coerce into bounds defensively.
            val caret = viewModel.consumePendingCaret()?.coerceIn(0, inputText.length)
                ?: inputText.length
            inputFieldValue = androidx.compose.ui.text.input.TextFieldValue(
                text = inputText,
                selection = androidx.compose.ui.text.TextRange(caret),
                // T217: explicitly drop any pending IME composing buffer so voice
                // recognition / Pinyin candidates don't get re-committed back into
                // the field after send (mirrors iOS unmarkText in AIChatView.swift
                // updateUIView L5638).
                composition = null,
            )
        }
    }
    // Mirror of iOS `inputFocused` — needed so the swipe-up-on-empty-input
    // gesture only pops the keyboard when it's actually collapsed.
    var inputFocused by remember { mutableStateOf(false) }

    // --- Swipe-up-to-send (parity with iOS AIChatView.swift) ---------------
    // Drag progress 0..1 as fraction of the trigger distance. Drives the
    // floating send-arrow hint + "Release to send" capsule overlay. Only
    // updated while the input has non-empty text.
    var sendSwipeProgress by remember { mutableStateOf(0f) }
    // Live fingertip position inside the input bar (px). Hint floats ~60dp
    // above this point so it isn't hidden under the user's thumb.
    var sendSwipeLocation by remember { mutableStateOf(Offset.Zero) }
    val swipeThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    // Match iOS: haptic + capsule full-opacity + release-fires-send all
    // engage at this fraction (below 1.0 so user gets earlier confirmation).
    val swipeArmFraction = 0.8f
    val swipeHapticOffsetPx = with(LocalDensity.current) { 60.dp.toPx() }
    val swipeArrowHalfPx = with(LocalDensity.current) { 17.dp.toPx() }
    val swipeHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var showAttachMenu by remember { mutableStateOf(false) }
    val ensureMicPermissionFlow: suspend () -> Boolean = ensure@{
        val perm = android.Manifest.permission.RECORD_AUDIO
        val hasPerm: () -> Boolean = {
            androidx.core.content.ContextCompat.checkSelfPermission(context, perm) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (hasPerm()) return@ensure true
        var result = com.openminis.app.offload.OffloadPermissionManager
            .requestAndroidPermission(listOf(perm))
        if (result == com.openminis.app.offload.OffloadPermissionManager
                .AndroidPermissionResult.DENIED &&
            com.openminis.app.offload.OffloadPermissionManager.pollForPermissionGrant(hasPerm)
        ) {
            result = com.openminis.app.offload.OffloadPermissionManager
                .AndroidPermissionResult.GRANTED
        }
        if (result == com.openminis.app.offload.OffloadPermissionManager
                .AndroidPermissionResult.DENIED
        ) {
            result = com.openminis.app.offload.OffloadPermissionManager.requestSettingsGate(
                com.openminis.app.offload.OffloadPermissionManager.SettingsGateRequest(
                    id = perm,
                    title = context.getString(R.string.mic_permission_title),
                    message = context.getString(R.string.mic_permission_message),
                    settingsAction = android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    requiresPackageUri = true,
                    positiveLabel = context.getString(R.string.mic_permission_open_settings),
                    negativeLabel = context.getString(R.string.mic_permission_cancel),
                ),
                check = hasPerm,
            )
        }
        result == com.openminis.app.offload.OffloadPermissionManager.AndroidPermissionResult.GRANTED
    }
    // "Choose Photos & Videos" — uses the Photo Picker on Android 13+ via the
    // PickMultipleVisualMedia contract; AndroidX falls back to
    // ACTION_OPEN_DOCUMENT on older versions. Mirrors iOS PHPicker
    // (.imagesAndVideos, selectionLimit=50). T129: switched from single to
    // multi-select with a 50-item cap — picks above 50 are truncated and we
    // toast the user so they aren't silently dropped.
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = ATTACHMENT_PICK_LIMIT,
        ),
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val limited = uris.take(ATTACHMENT_PICK_LIMIT)
        for (uri in limited) {
            val mimeType = context.contentResolver.getType(uri) ?: "image/jpeg"
            val isVideo = mimeType.startsWith("video/")
            val defaultName = if (isVideo) "video.mp4" else "image.jpg"
            val fileName = getFileName(context, uri) ?: defaultName
            viewModel.addAttachment(
                InputAttachment(
                    fileName = fileName,
                    uri = uri,
                    mimeType = mimeType,
                    // Videos are routed as DOCUMENT for now — vision pipeline only
                    // handles images today; videos still upload as raw files so
                    // tools that read them (e.g. ffmpeg) get the bytes.
                    kind = if (isVideo) InputAttachment.Kind.DOCUMENT else InputAttachment.Kind.IMAGE,
                ),
            )
        }
        if (uris.size > ATTACHMENT_PICK_LIMIT) {
            android.widget.Toast.makeText(
                context,
                "Only the first $ATTACHMENT_PICK_LIMIT items were attached.",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // "Take Photo" — Bug 1 in the MIUI feedback report had this silently
    // drop photos because the default TakePicture contract trusts
    // resultCode, and MIUI's camera occasionally returns CANCELED even
    // after writing the file (or OK with the file flushed late). We use
    // StartActivityForResult directly and trust the filesystem instead:
    // if the staging file has nonzero length, we got a photo.
    // [T-android-camera-rotate-lost-photo] MainActivity has no
    // configChanges="orientation", so capturing in one orientation and
    // returning in another RECREATES the Activity. These pending handles must
    // therefore survive the recreate — `remember` is reset on recomposition
    // after recreation, so the ActivityResult callback would see a null uri
    // and silently drop the just-taken photo (gallery picks are unaffected:
    // their result Uri arrives directly in-callback). `rememberSaveable`
    // persists through savedInstanceState: Uri is Parcelable; the staging
    // File is saved as its absolute path string and rebuilt on read.
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // [T-android-overlay-hide-camera] Release the overlay-suppress
        // gate as soon as we hear back from the camera Activity (success,
        // cancel, or system kill). Without this the floating overlay
        // would stay suppressed indefinitely after a single capture.
        com.openminis.app.service.SessionActivityTracker.setCameraSuppressActive(false)
        val uri = pendingCameraUri
        val file = pendingCameraFilePath?.let { java.io.File(it) }
        pendingCameraUri = null
        pendingCameraFilePath = null
        if (uri == null || file == null) return@rememberLauncherForActivityResult
        // Don't trust resultCode on MIUI — check the file.
        val ok = file.exists() && file.length() > 0
        if (ok) {
            val fileName = getFileName(context, uri) ?: file.name
            viewModel.addAttachment(
                InputAttachment(
                    fileName = fileName,
                    uri = uri,
                    mimeType = "image/jpeg",
                    kind = InputAttachment.Kind.IMAGE,
                ),
            )
        } else {
            AppLogger.warning(
                "Camera",
                "capture failed: rc=${result.resultCode}, file=${file.name} len=${file.length()}",
            )
            file.delete()
        }
    }
    val launchCamera: () -> Unit = {
        val (uri, file) = createCameraOutputUri(context)
        pendingCameraUri = uri
        pendingCameraFilePath = file.absolutePath
        val intent = android.content.Intent(
            android.provider.MediaStore.ACTION_IMAGE_CAPTURE,
        ).apply {
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
            addFlags(android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // [T-android-overlay-hide-camera] Suppress the floating bg-overlay
        // BEFORE handing off to the system camera. The camera Activity
        // takes foreground, which by #451's rule would otherwise satisfy
        // "Minis backgrounded → show overlay" and the capsule would draw
        // on top of the viewfinder. Cleared in the ActivityResult callback.
        com.openminis.app.service.SessionActivityTracker.setCameraSuppressActive(true)
        runCatching { cameraLauncher.launch(intent) }
            .onFailure {
                AppLogger.warning("Camera", "launch failed: ${it.message}")
                // Launch never reached the camera Activity — release the
                // suppress flag here since the result callback won't fire.
                com.openminis.app.service.SessionActivityTracker.setCameraSuppressActive(false)
                pendingCameraUri = null
                pendingCameraFilePath = null
                file.delete()
            }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
    }

    // App-icon quick action: when the user launched via
    // `minis://action/camera_chat`, auto-open the camera on first compose.
    // Consumed exactly once so re-entering the chat later does NOT re-trigger.
    // Voice variant lives next to the MicButton because it needs sttAvailable
    // — camera is always available so it can fire from the top-level scope.
    LaunchedEffect(sessionId) {
        val pending = com.openminis.app.deeplink.DeepLinkCoordinator
            .pendingChatAction.value
        if (pending == com.openminis.app.deeplink.DeepLinkCoordinator
                .ChatAction.OPEN_CAMERA
        ) {
            com.openminis.app.deeplink.DeepLinkCoordinator
                .consumePendingChatAction()
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CAMERA,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) launchCamera()
            else cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    // File picker launcher — T129: multi-select via OpenMultipleDocuments
    // (GetContent has no multi-select equivalent). The launch arg is now a
    // mime-type array; "*/*" stays as the wildcard. Selections above
    // ATTACHMENT_PICK_LIMIT are truncated with a toast so silent drops can't
    // happen. OpenMultipleDocuments returns persistable URIs by default
    // (good — survives process death better than the GetContent stream).
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val limited = uris.take(ATTACHMENT_PICK_LIMIT)
        for (uri in limited) {
            val fileName = getFileName(context, uri) ?: "file"
            val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val kind = if (mimeType.startsWith("image/")) InputAttachment.Kind.IMAGE else InputAttachment.Kind.DOCUMENT
            viewModel.addAttachment(
                InputAttachment(fileName = fileName, uri = uri, mimeType = mimeType, kind = kind)
            )
        }
        if (uris.size > ATTACHMENT_PICK_LIMIT) {
            android.widget.Toast.makeText(
                context,
                "Only the first $ATTACHMENT_PICK_LIMIT files were attached.",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // Android system permission launcher for agent tools (e.g. location).
    //
    // The launcher's `results` map can't be trusted alone: on several Android
    // versions `RequestMultiplePermissions` returns an empty map (or `false`
    // entries) for permissions that were already granted and thus didn't need
    // a dialog. Re-query the live permission state via checkSelfPermission to
    // decide success — this is what actually matters to the caller.
    // Offload 权限请求流程见本文件末尾 OffloadPermissionEffect（launcher + 待处理请求都在那里）。
            // [T-android-slash-popup-width] The composer's laid-out width, read
            // back by the slash / mention popups below so they line up with it.
            var composerWidthPx by remember { mutableStateOf(0) }

            // ─── Input area (iOS-style: rounded box with text + buttons below) ───
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // [T-android-chat-max-content-width] Same cap and centring
                    // as the message list, so the composer stays aligned with
                    // the conversation instead of spanning a wide pane on its
                    // own. iOS applies maxContentWidth to both for this reason
                    // (AIChatView: the ComposerSurface and the list share it).
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = CHAT_MAX_CONTENT_WIDTH)
                    // [T-android-slash-popup-width] Publish the composer's real
                    // laid-out width so the slash / mention popups can match it.
                    // A Popup is a separate window: `fillMaxWidth` inside one
                    // fills the WINDOW, not the anchor, so without this the menu
                    // spans the whole tablet — starting under the session list
                    // and running past the composer's right edge.
                    //
                    // MUST come AFTER widthIn/wrapContentWidth. A modifier
                    // measures the node as constrained by the modifiers BEFORE
                    // it, so placed above the cap this reported the full pane
                    // width and the popup faithfully matched the wrong number —
                    // which is exactly how the first attempt at this fix still
                    // looked broken.
                    .onGloballyPositioned { composerWidthPx = it.size.width }
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp)
                    .padding(top = 2.dp, bottom = 8.dp),
            ) {
                // [P0-1 拆分] composer 自收：只触发输入区重组。
                // [T-android-context-usage-hint] Context-window pressure. `contextUsage`
                // is live (drives the glow on every usage chunk); `contextUsageHint` is
                // the discrete, generation-keyed placeholder line.
                val contextUsage by viewModel.contextUsage.collectAsState()
                val contextUsageHint by viewModel.contextUsageHint.collectAsState()
                // [T-android-paste-placeholder] Folded pastes, rendered as chips above the
                // attachment row.
                val pastedTexts by viewModel.pastedTexts.collectAsState()
                // T13 banner moved INSIDE the LazyColumn so it renders at the
                // visual end of the message list (mirrors iOS — see the
                // banner item before items() in the LazyColumn block above).

                // Slash-command menu (mirrors iOS slashCommandMenu) — rendered as
                // a Popup so it overlays content (tool status bar, chat list)
                // instead of pushing them up. Anchored above the composer via
                // PopupProperties so its bottom edge sits just above this Column.
                // Tap-outside dismisses via dismissOnClickOutside.
                val showSlashMenu by viewModel.showSlashMenu.collectAsState()
                val filteredSlashCommands = remember(
                    showSlashMenu,
                    viewModel.slashFilter.collectAsState().value,
                    viewModel.memoryEnabled.collectAsState().value,
                    viewModel.thinkingLevel.collectAsState().value,
                ) { viewModel.filteredSlashCommands() }

                if (showSlashMenu && filteredSlashCommands.isNotEmpty()) {
                    val thinkingLevelState by viewModel.thinkingLevel.collectAsState()
                    val thinkingSupported = viewModel.currentModelSupportsReasoning
                    val memoryOnState by viewModel.memoryEnabled.collectAsState()
                    androidx.compose.ui.window.Popup(
                        popupPositionProvider = remember {
                            object : androidx.compose.ui.window.PopupPositionProvider {
                                override fun calculatePosition(
                                    anchorBounds: androidx.compose.ui.unit.IntRect,
                                    windowSize: androidx.compose.ui.unit.IntSize,
                                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                    popupContentSize: androidx.compose.ui.unit.IntSize,
                                ): androidx.compose.ui.unit.IntOffset {
                                    // Anchor: top-edge of the composer column. Place
                                    // the popup so its bottom sits 12dp above that edge.
                                    // T301: bumped from 6dp — at 6dp the panel was
                                    // visually glued to the composer; 12dp gives a
                                    // clear breathing gap matching the iOS spacing.
                                    val gap = 12
                                    val x = ((anchorBounds.left + anchorBounds.right - popupContentSize.width) / 2)
                                        .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                    val y = (anchorBounds.top - popupContentSize.height - gap)
                                        .coerceAtLeast(0)
                                    return androidx.compose.ui.unit.IntOffset(x, y)
                                }
                            }
                        },
                        onDismissRequest = {
                            viewModel.setInputText(viewModel.dismissSlashMenu(inputText))
                        },
                        properties = androidx.compose.ui.window.PopupProperties(
                            focusable = false,
                            dismissOnBackPress = true,
                            // dismissOnClickOutside=false: with focusable=false the popup
                            // never receives focus, so the system "click outside" detector
                            // can't tell a tap on the BasicTextField below from a tap on
                            // the chat list — flipping this off would dismiss the popup
                            // every time the IME caret was moved. Dismiss is driven from
                            // the chat list / topbar tap-spy below instead, which lets
                            // the input field keep focus while still closing the menu
                            // when the user clearly looks elsewhere.
                            dismissOnClickOutside = false,
                        ),
                    ) {
                        // [T-slash-picker-fixed-height port from iOS 73f1b94a]
                        // Locked popup height = 4 rows × 46dp + 8dp = 192dp.
                        // Short lists show empty space below the last row;
                        // long lists scroll inside the same frame with a
                        // visible scroll indicator. Prevents installed
                        // Skills + built-ins from pushing the menu past
                        // the input bar / off the top of the screen.
                        val slashListState = androidx.compose.foundation.lazy.rememberLazyListState()
                        Box(
                            modifier = Modifier
                                // [T-android-slash-popup-width] Match the
                                // composer, not the window. A Popup is its own
                                // window, so fillMaxWidth here filled the whole
                                // tablet; the menu began under the session list
                                // and overhung the composer's right edge. Fall
                                // back to fillMaxWidth only until the first
                                // measurement arrives (width 0 would collapse
                                // the panel on the very first frame).
                                .then(
                                    if (composerWidthPx > 0) {
                                        Modifier.width(
                                            with(LocalDensity.current) { composerWidthPx.toDp() },
                                        )
                                    } else {
                                        Modifier.fillMaxWidth()
                                    },
                                )
                                .padding(horizontal = 12.dp)
                                // T240: keep a thin visible border instead of the
                                // diffuse 8dp halo that bled out past the panel edge.
                                .shadow(elevation = 3.dp, shape = RoundedCornerShape(10.dp))
                                .background(ChatColors.inputBg, RoundedCornerShape(10.dp))
                                .border(0.5.dp, ChatColors.toolBorder, RoundedCornerShape(10.dp)),
                        ) {
                            androidx.compose.foundation.lazy.LazyColumn(
                                state = slashListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // [T-android-slash-picker-fontscale] Defaults
                                    // match this list's own row (14sp/11sp text,
                                    // 7dp padding, 18dp icon).
                                    .height(slashPickerHeight())
                                    .verticalScrollbar(slashListState),
                            ) {
                            itemsIndexed(filteredSlashCommands, key = { _, c -> c.id }) { index, cmd ->
                                // Section divider between builtins and
                                // installed Skills (mirrors iOS divider
                                // at the first skill row). Drawn as the
                                // top of the skill row, not between every
                                // row — keeps the menu visually grouped
                                // without splitting every command.
                                if (cmd.isSkill && index > 0 && !filteredSlashCommands[index - 1].isSkill) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = ChatColors.toolBorder,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                                val isThinking = cmd.id == "thinking"
                                val isThinkingActive = isThinking && thinkingLevelState.isEnabled && thinkingSupported
                                val titleColor = if (isThinkingActive) ChatColors.sendButton else ChatColors.primaryText
                                val subtitleColor = if (isThinking && !thinkingSupported) {
                                    ChatColors.secondaryText
                                } else if (isThinkingActive) {
                                    ChatColors.sendButton.copy(alpha = 0.7f)
                                } else ChatColors.secondaryText
                                val iconTint = if (isThinkingActive) ChatColors.sendButton else ChatColors.primaryText
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .let {
                                            if (!isThinking) {
                                                it.clickable {
                                                    // [T-android-slash-menu-clears-input] Pass the
                                                    // LIVE input so an action command keeps the
                                                    // user's body text instead of wiping it.
                                                    viewModel.setInputText(viewModel.executeSlashCommand(cmd, inputText))
                                                    // For Skill rows, "/<name> "
                                                    // is a typing aid — the user
                                                    // still needs to type
                                                    // arguments. Bring the IME
                                                    // back up + grab focus so
                                                    // they can keep typing
                                                    // without an extra tap on
                                                    // the composer.
                                                    // [T-android-mcp-slash-refocus] MCP rows fill
                                                    // "/<server> " the same way, so they need the
                                                    // same focus + IME restore (iOS treats both
                                                    // kinds alike); reading isSkill alone left the
                                                    // keyboard down after an MCP tap.
                                                    if (cmd.isSkill || cmd.isMcp) {
                                                        try {
                                                            inputFocusRequester.requestFocus()
                                                        } catch (_: IllegalStateException) {
                                                            // FocusRequester not attached yet.
                                                        }
                                                        keyboardController?.show()
                                                    }
                                                }
                                            } else if (thinkingSupported) {
                                                it.clickable {
                                                    val newLevel = if (thinkingLevelState.isEnabled) ThinkingLevel.OFF else ThinkingLevel.MEDIUM
                                                    viewModel.setThinkingLevel(newLevel)
                                                }
                                            } else it
                                        }
                                        // [T-android-slash-menu-density] Tighter
                                        // vertical padding (10→7) so slash rows
                                        // read as compact as iOS, not sparse.
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = cmd.icon,
                                        contentDescription = null,
                                        tint = iconTint,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "/${cmd.title.lowercase()}",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = titleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        // Cap to one line + ellipsis (mirrors
                                        // iOS T-slash-picker-product-rules
                                        // 051896e2). Long Skill descriptions
                                        // would otherwise stretch the row,
                                        // breaking the locked 4-row band and
                                        // crowding the menu visually.
                                        Text(
                                            text = cmd.subtitle,
                                            fontSize = 11.sp,
                                            color = subtitleColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (cmd.id == "memory") {
                                        Icon(
                                            imageVector = if (memoryOnState) Icons.Default.CheckCircle else Icons.Default.Block,
                                            contentDescription = null,
                                            tint = if (memoryOnState) ChatColors.sendButton else ChatColors.secondaryText,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    if (isThinking && thinkingSupported) {
                                        ThinkingLevelPicker(
                                            current = thinkingLevelState,
                                            // [T-android-thinking-level-arch] Only
                                            // offer tiers the bound model supports.
                                            availableLevels = viewModel.availableThinkingLevels,
                                            onSelect = { level -> viewModel.setThinkingLevel(level) },
                                        )
                                    }
                                }
                            }
                            }
                        }
                    }
                }

                // T4: @ file-mention picker — same anchoring + tap-spy
                // contract as the slash popup (mutually exclusive in the VM,
                // so they never both render). Reuses Popup so the bar over
                // the composer is consistent and respects IME inset.
                val showMentionMenu by viewModel.showMentionMenu.collectAsState()
                val mentionEntries by viewModel.mentionEntries.collectAsState()
                val isMentionScanning by viewModel.isMentionScanning.collectAsState()
                val mentionSelectedIndex by viewModel.mentionSelectedIndex.collectAsState()
                if (showMentionMenu) {
                    androidx.compose.ui.window.Popup(
                        popupPositionProvider = remember {
                            object : androidx.compose.ui.window.PopupPositionProvider {
                                override fun calculatePosition(
                                    anchorBounds: androidx.compose.ui.unit.IntRect,
                                    windowSize: androidx.compose.ui.unit.IntSize,
                                    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                    popupContentSize: androidx.compose.ui.unit.IntSize,
                                ): androidx.compose.ui.unit.IntOffset {
                                    val gap = 6
                                    val x = ((anchorBounds.left + anchorBounds.right - popupContentSize.width) / 2)
                                        .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                    val y = (anchorBounds.top - popupContentSize.height - gap)
                                        .coerceAtLeast(0)
                                    return androidx.compose.ui.unit.IntOffset(x, y)
                                }
                            }
                        },
                        onDismissRequest = { viewModel.dismissMentionMenu() },
                        properties = androidx.compose.ui.window.PopupProperties(
                            focusable = false,
                            dismissOnBackPress = true,
                            // Same rationale as the slash popup: dismissOnClickOutside=false
                            // because the input field below the popup sits in the
                            // "outside" region (focusable=false → caret moves still
                            // count as outside). The chat-list tap-spy that drives
                            // dismissSlashMenu also dismisses this menu via
                            // dismissMentionMenu(); see the LazyColumn pointerInput.
                            dismissOnClickOutside = false,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                // [T-android-slash-popup-width] Same as the
                                // slash menu — match the composer, not the
                                // popup's own window.
                                .then(
                                    if (composerWidthPx > 0) {
                                        Modifier.width(
                                            with(LocalDensity.current) { composerWidthPx.toDp() },
                                        )
                                    } else {
                                        Modifier.fillMaxWidth()
                                    },
                                )
                                .padding(horizontal = 12.dp)
                                .shadow(elevation = 8.dp, shape = RoundedCornerShape(10.dp))
                                .background(ChatColors.inputBg, RoundedCornerShape(10.dp))
                                .border(0.5.dp, ChatColors.toolBorder, RoundedCornerShape(10.dp)),
                        ) {
                            if (mentionEntries.isEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isMentionScanning) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 1.5.dp,
                                            color = ChatColors.secondaryText,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = stringResource(
                                            if (isMentionScanning) R.string.mention_scanning
                                            else R.string.mention_no_match
                                        ),
                                        fontSize = 13.sp,
                                        color = ChatColors.secondaryText,
                                    )
                                }
                            } else {
                                // [T-slash-picker-fixed-height port from iOS 73f1b94a]
                                // Mention picker shares the slash picker's
                                // locked 192dp height (4 rows × 46dp + 8dp)
                                // so both popups have the same band on screen.
                                val mentionListState = androidx.compose.foundation.lazy.rememberLazyListState()
                                // Keep the highlighted row visible when the user
                                // navigates with a hardware keyboard. iOS gets this
                                // for free from SwiftUI's List/scrollTo binding;
                                // mimic it explicitly here.
                                LaunchedEffect(mentionSelectedIndex, mentionEntries.size) {
                                    val idx = mentionSelectedIndex
                                    if (idx in mentionEntries.indices) {
                                        mentionListState.animateScrollToItem(idx)
                                    }
                                }
                                LazyColumn(
                                    state = mentionListState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // [T-android-slash-picker-fontscale] Same
                                        // clipping applies here — this list shares
                                        // the band height but has its OWN row
                                        // metrics (13sp/11sp, 8dp padding, 16dp
                                        // icon), so it passes them rather than
                                        // inheriting the slash row's.
                                        .height(
                                            slashPickerHeight(
                                                titleSp = 13.sp,
                                                subtitleSp = 11.sp,
                                                verticalPadding = 8.dp,
                                                iconSize = 16.dp,
                                            ),
                                        )
                                        .verticalScrollbar(mentionListState),
                                ) {
                                    itemsIndexed(mentionEntries, key = { _, e -> e.linuxPath }) { i, entry ->
                                        val isSelected = i == mentionSelectedIndex
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (isSelected) {
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                    } else {
                                                        Color.Transparent
                                                    },
                                                )
                                                .clickable {
                                                    val (newText, newCaret) = viewModel.selectMention(
                                                        entry,
                                                        currentText = inputFieldValue.text,
                                                        currentCaret = inputFieldValue.selection.end,
                                                    )
                                                    viewModel.setInputText(newText)
                                                    inputFieldValue = androidx.compose.ui.text.input.TextFieldValue(
                                                        text = newText,
                                                        selection = androidx.compose.ui.text.TextRange(newCaret),
                                                    )
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            // Single doc icon for every entry — the scope/mount
                                            // capsule on the right already labels what bucket
                                            // this is (workspace / skills / shared / memory /
                                            // <mountName>). iOS varies the icon per scope but
                                            // we keep it uniform here so the row stays
                                            // visually consistent at small sizes on Pixel 4a.
                                            Icon(
                                                imageVector = Icons.Default.Description,
                                                contentDescription = null,
                                                tint = ChatColors.secondaryText,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.basename,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = ChatColors.primaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = entry.displayPath,
                                                    fontSize = 11.sp,
                                                    color = ChatColors.secondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            // Scope / mount badge — matches iOS capsule.
                                            Text(
                                                text = entry.mountName ?: entry.scope.displayLabel,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = ChatColors.secondaryText,
                                                modifier = Modifier
                                                    .background(
                                                        ChatColors.toolCapsuleBg,
                                                        RoundedCornerShape(8.dp),
                                                    )
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Input box: iOS-style floating card — no visible border, separated
                // from the backdrop by a symmetric soft shadow painted by hand
                // (Android's Modifier.shadow only casts downward).
                val inputBgArgb = ChatColors.inputBg.toArgb()
                val shadowPaint = remember(inputBgArgb) {
                    android.graphics.Paint().apply {
                        color = inputBgArgb
                        isAntiAlias = true
                    }
                }
                // T185: Move-to-session capsule mirrors iOS
                // AIChatView.swift:1816 (.overlay(alignment: .topTrailing))
                // on the input card. We render it as the first child of the
                // composer Column, right-aligned, so it visually sits inside
                // the input card's top-right corner — Compose doesn't have a
                // free overlay primitive that doesn't need a Box wrapper,
                // and an in-flow Row at the top with Arrangement.End is the
                // cleanest equivalent.
                val shareInjected by viewModel.hasInjectedShareContent.collectAsState()
                // [T-android-moveto-empty-content] Only while there is something
                // to move: removing the shared attachments (or the text) left the
                // capsule over an empty composer, and "moving" that emptiness
                // carried it into the next chat. Same gate as iOS
                // hasMovableShareContent [T-ios-moveto-empty-content].
                val showMoveCapsule = shareInjected && hasMovableShareContent(inputText, attachments.size)
                // Mirrors iOS swipe-up-to-send: drag the input bar upward —
                // if it holds text, a floating send-arrow + "Release to send"
                // capsule track the finger; releasing past `swipeArmFraction`
                // sends. With empty text + collapsed keyboard, releasing
                // activates the keyboard instead. Box wraps the existing
                // composer Column so the gesture + overlay live in the same
                // coordinate space without disturbing the bar's own layout.
                Box(modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            // [T-in-chat-search] The search bar sits over the
                            // hidden composer: a swipe on it must not send the
                            // draft that is still in the (invisible) field.
                            if (chatSearch.isActive) return@awaitEachGesture
                            var totalDx = 0f
                            var totalDy = 0f
                            var claimed = false
                            var lastPos = down.position
                            verticalDrag(down.id) { change ->
                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y
                                lastPos = change.position
                                if (!claimed) {
                                    // Wait until a clearly vertical drag of
                                    // at least `slop` px before claiming.
                                    // Below that the TextField / list still
                                    // get the events (taps, text scroll, …).
                                    if (kotlin.math.abs(totalDy) < slop) return@verticalDrag
                                    if (kotlin.math.abs(totalDy) <= kotlin.math.abs(totalDx)) return@verticalDrag
                                    claimed = true
                                }
                                change.consume()
                                if (totalDy < 0) {
                                    // Swiping up. Show hint only when there
                                    // is text to send; otherwise keep the
                                    // overlay hidden and defer keyboard
                                    // activation to onEnd.
                                    // [T-voice-send-waits-for-asr] Owed voice
                                    // text counts: the swipe finishes it.
                                    val hasText = viewModel.inputText.value.isNotBlank() ||
                                        com.openminis.app.ui.chat.voice.VoiceSendGate.owesText()
                                    if (hasText) {
                                        val newProgress = (-totalDy / swipeThresholdPx).coerceIn(0f, 1f)
                                        if (newProgress >= swipeArmFraction && sendSwipeProgress < swipeArmFraction) {
                                            swipeHaptics.performHapticFeedback(
                                                androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress,
                                            )
                                        }
                                        sendSwipeProgress = newProgress
                                        sendSwipeLocation = lastPos
                                    } else if (sendSwipeProgress != 0f) {
                                        sendSwipeProgress = 0f
                                    }
                                } else if (sendSwipeProgress != 0f) {
                                    // Reversed direction; clear any hint.
                                    sendSwipeProgress = 0f
                                }
                            }
                            // Drag ended (finger up or pointer cancel).
                            val hasText = viewModel.inputText.value.isNotBlank() ||
                                com.openminis.app.ui.chat.voice.VoiceSendGate.owesText()
                            val swipedUp = claimed && totalDy < 0 &&
                                kotlin.math.abs(totalDy) > kotlin.math.abs(totalDx)
                            if (swipedUp && hasText) {
                                val attachmentsCount = viewModel.attachments.value.size
                                val canSendNow = hasText || attachmentsCount > 0
                                if (sendSwipeProgress >= swipeArmFraction && canSendNow) {
                                    // T-drag-send-queue: route through the
                                    // shared send-or-enqueue handler so a
                                    // drag-to-send during streaming enqueues
                                    // the prompt instead of being dropped —
                                    // matches the send-button tap path which
                                    // already enqueues mid-stream via
                                    // viewModel.sendMessage → enqueuePrompt.
                                    performSendOrEnqueue(viewModel.inputText.value)
                                }
                                sendSwipeProgress = 0f
                            } else if (swipedUp && !hasText && !inputFocused) {
                                // Empty input + collapsed keyboard -> bring
                                // up the keyboard. If the keyboard is
                                // already open, do nothing so a stray drag
                                // doesn't re-trigger anything.
                                inputFocusRequester.requestFocus()
                                keyboardController?.show()
                                sendSwipeProgress = 0f
                            } else {
                                sendSwipeProgress = 0f
                            }
                        }
                    },
                ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // [T-in-chat-search] Hidden while searching but kept in
                        // the layout (iOS ChatSearchComposerHider), so the list's
                        // bottom inset does not jump; no touches, no a11y.
                        .then(
                            if (chatSearch.isActive) {
                                Modifier
                                    .alpha(0f)
                                    .clearAndSetSemantics { }
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                                    .changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                            } else Modifier,
                        )
                        .drawBehind {
                            val radiusPx = 20.dp.toPx()
                            val canvas = drawContext.canvas.nativeCanvas
                            // Pass 1: symmetric ambient halo — small blur, low alpha.
                            shadowPaint.setShadowLayer(
                                6.dp.toPx(), 0f, 0f,
                                android.graphics.Color.argb(22, 0, 0, 0),
                            )
                            canvas.drawRoundRect(
                                0f, 0f, size.width, size.height,
                                radiusPx, radiusPx,
                                shadowPaint,
                            )
                            // Pass 2: soft downward shadow (spot light).
                            shadowPaint.setShadowLayer(
                                10.dp.toPx(), 0f, 3.dp.toPx(),
                                android.graphics.Color.argb(24, 0, 0, 0),
                            )
                            canvas.drawRoundRect(
                                0f, 0f, size.width, size.height,
                                radiusPx, radiusPx,
                                shadowPaint,
                            )
                        }
                        // [T-android-context-usage-hint] Ambient inner glow
                        // along the card's inside edge once the context window
                        // is under pressure. Applied to the composer CARD (not
                        // the text field) so it reads as the whole input
                        // glowing, and drawn as a paint pass only — no layout,
                        // no touch interception, so the caret, the +/mic/send
                        // buttons and every hit target are untouched. The
                        // radius matches the card's own 20.dp corner above.
                        //
                        // Reads `contextUsage`, which refreshes on every usage
                        // chunk, so the colour tracks pressure live rather
                        // than only at the end of a turn. Reduce-motion turns
                        // off the critical breathing, same as the placeholder
                        // crossfade honours it.
                        .contextUsageGlow(
                            tier = contextUsage?.tier ?: ContextUsage.Tier.NORMAL,
                            cornerRadius = 20.dp,
                            animate = !animationsDisabled(context),
                        )
                        .padding(top = if (attachments.isNotEmpty()) 8.dp else 4.dp),
                ) {
                    // T185: Move-to capsule lives INSIDE the composer card,
                    // pinned 8dp from the top-right corner, mirroring iOS
                    // AIChatView.swift:1816 (.overlay(alignment: .topTrailing)
                    // padding(.top, 6).padding(.trailing, 10)). A Popup
                    // keeps it out of the composer's layout flow so the
                    // attachment row + text field still own the full
                    // vertical rhythm.
                    if (showMoveCapsule) {
                        // T185: align Move-to right edge with the
                        // attachment row + button row (both 12dp). The
                        // anchorBounds rect is in px, so convert via
                        // LocalDensity rather than treating the constant
                        // as dp directly.
                        val popupDensity = androidx.compose.ui.platform.LocalDensity.current
                        val rightInsetPx = with(popupDensity) { 12.dp.roundToPx() }
                        val topInsetPx = with(popupDensity) { 6.dp.roundToPx() }
                        androidx.compose.ui.window.Popup(
                            popupPositionProvider = remember(rightInsetPx, topInsetPx) {
                                object : androidx.compose.ui.window.PopupPositionProvider {
                                    override fun calculatePosition(
                                        anchorBounds: androidx.compose.ui.unit.IntRect,
                                        windowSize: androidx.compose.ui.unit.IntSize,
                                        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                                        popupContentSize: androidx.compose.ui.unit.IntSize,
                                    ): androidx.compose.ui.unit.IntOffset {
                                        val x = (anchorBounds.right - popupContentSize.width - rightInsetPx)
                                            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                                        val y = (anchorBounds.top + topInsetPx).coerceAtLeast(0)
                                        return androidx.compose.ui.unit.IntOffset(x, y)
                                    }
                                }
                            },
                            onDismissRequest = {},
                            properties = androidx.compose.ui.window.PopupProperties(
                                focusable = false,
                                dismissOnBackPress = false,
                                dismissOnClickOutside = false,
                            ),
                        ) {
                            androidx.compose.material3.Surface(
                                shape = androidx.compose.foundation.shape.CircleShape,
                                // Mirrors iOS .ultraThinMaterial — solid-
                                // looking pill against the input bg.
                                // Without a hairline border the capsule
                                // washed out into the input card on the
                                // light theme, which is why it stopped
                                // reading as a pill.
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shadowElevation = 0.dp,
                                tonalElevation = 0.dp,
                                border = androidx.compose.foundation.BorderStroke(
                                    0.5.dp,
                                    ChatColors.thumbnailBorder,
                                ),
                                modifier = Modifier.clickable { onShowMoveSheetChange(true) },
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 8.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                                ) {
                                    // arrow.right.circle look-alike: an
                                    // outlined ring around a → glyph.
                                    Box(
                                        modifier = Modifier
                                            .size(15.dp)
                                            .border(
                                                1.dp,
                                                ChatColors.secondaryText,
                                                CircleShape,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowForward,
                                            contentDescription = null,
                                            modifier = Modifier.size(10.dp),
                                            tint = ChatColors.secondaryText,
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Move to…",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = ChatColors.secondaryText,
                                    )
                                }
                            }
                        }
                    }
                    // Attachment thumbnails inside the box (iOS: 64×64 squares)
                    // [T-android-paste-placeholder] One chip per folded paste,
                    // above the attachment row. Same 12dp gutter so the two
                    // rows share the composer's left edge.
                    if (pastedTexts.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(pastedTexts, key = { it.id }) { pasted ->
                                PastedTextChip(
                                    pasted = pasted,
                                    onRemove = {
                                        // Remove the marker from the composer
                                        // in the SAME edit that drops the
                                        // buffer entry, so the two can never
                                        // disagree. Anchored on the exact
                                        // literal, so neighbouring text and
                                        // other ids are untouched — deleting
                                        // #2 cannot disturb #20, because the
                                        // trailing ']' makes the match exact.
                                        val marker = pasted.placeholder
                                        val cur = inputFieldValue.text
                                        val at = cur.indexOf(marker)
                                        if (at >= 0) {
                                            val stripped =
                                                cur.substring(0, at) +
                                                    cur.substring(at + marker.length)
                                            inputFieldValue =
                                                androidx.compose.ui.text.input.TextFieldValue(
                                                    text = stripped,
                                                    selection =
                                                        androidx.compose.ui.text.TextRange(at),
                                                )
                                            viewModel.setInputText(stripped)
                                        }
                                        viewModel.removePastedText(pasted.id)
                                    },
                                )
                            }
                        }
                    }
                    if (attachments.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                // T185: 12dp horizontal so the row's left
                                // edge lines up with the +/slash button
                                // column and the typed text below.
                                .padding(horizontal = 12.dp),
                            // The chip itself now bakes in 8dp of trailing
                            // visual room for the remove badge that spills
                            // past the top-right; no extra spacedBy needed.
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            items(attachments, key = { it.id }) { attachment ->
                                // T-pwa-2: long-press menu only appears for
                                // .html / .htm attachments. The menu lives in
                                // a Box that anchors to the chip; the sheet
                                // itself is hosted at screen level (see
                                // onWebAppSheetTargetChange).
                                val isHtmlAttachment = attachment.fileName
                                    .substringAfterLast('.', "")
                                    .lowercase()
                                    .let { it == "html" || it == "htm" }
                                var webAppMenuExpanded by remember(attachment.id) { mutableStateOf(false) }
                                Box {
                                AttachmentChip(
                                    attachment = attachment,
                                    onRemove = { viewModel.removeAttachment(attachment.id) },
                                    // TODO(webapp-hidden): long-press opened
                                    // the WebApp "Add to Home Screen" menu —
                                    // disabled while entry point is hidden.
                                    // Re-enable by restoring `if (isHtmlAttachment)`.
                                    onLongClick = if (false && isHtmlAttachment) {
                                        { webAppMenuExpanded = true }
                                    } else null,
                                    onClick = {
                                        // Mirror iOS InputAttachmentTile
                                        // (AIChatView.swift:3699) which
                                        // .sheet's an AttachmentPreviewView
                                        // routed by file type. Images go
                                        // through the in-app fullscreen
                                        // viewer; non-image files take the
                                        // in-app FilePreviewScreen when we
                                        // hold a host file path, falling
                                        // back to the system viewer for
                                        // foreign content:// URIs.
                                        if (attachment.isImage) {
                                            // Collect every image chip in
                                            // the composer row so the user
                                            // can swipe through them.
                                            val imageChips = attachments.filter { it.isImage }
                                            val startIdx = imageChips.indexOfFirst { it.id == attachment.id }
                                                .coerceAtLeast(0)
                                            onPreviewImageGalleryChange(imageChips.map { ic ->
                                                com.openminis.app.ui.components.ImageGalleryItem(
                                                    model = ic.uri,
                                                    caption = ic.fileName,
                                                )
                                            } to startIdx)
                                        } else {
                                            // T162: shares funnel through
                                            // addAttachmentFromStagedShare,
                                            // which copies the bytes into
                                            // cacheDir/share_inbound/<uuid>-
                                            // <name> and returns a
                                            // Uri.fromFile() URI. Handing
                                            // that file:// URI directly to
                                            // Intent.ACTION_VIEW raises
                                            // FileUriExposedException on
                                            // API 24+ and crashed the app
                                            // on the user's first chip tap.
                                            // Route file:// chips into the
                                            // in-app FilePreviewScreen via
                                            // the host onPreviewAttachment
                                            // callback (same path the user-
                                            // bubble chip uses); leave
                                            // content:// chips on the
                                            // system viewer because we
                                            // don't have a host path for
                                            // those.
                                            val uri = attachment.uri
                                            val asFile = if (uri.scheme == "file") {
                                                uri.path?.let { java.io.File(it) }
                                            } else null
                                            if (asFile != null && asFile.exists()) {
                                                onPreviewAttachment(
                                                    com.openminis.app.ui.sandbox.FileItem(
                                                        file = asFile,
                                                        name = attachment.fileName,
                                                        isDirectory = false,
                                                        isSymlink = false,
                                                        size = asFile.length(),
                                                        modifiedMs = asFile.lastModified(),
                                                    )
                                                )
                                            } else {
                                                val intent = android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                ).apply {
                                                    setDataAndType(uri, attachment.mimeType)
                                                    addFlags(
                                                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                                    )
                                                }
                                                try {
                                                    context.startActivity(intent)
                                                } catch (_: android.content.ActivityNotFoundException) {
                                                    android.widget.Toast.makeText(
                                                        context,
                                                        "No app available to open this attachment.",
                                                        android.widget.Toast.LENGTH_SHORT,
                                                    ).show()
                                                }
                                            }
                                        }
                                    },
                                )
                                // TODO(webapp-hidden): WebApp / "Add to Home
                                // Screen" entry point temporarily hidden —
                                // feature not yet validated/complete. Re-enable
                                // by removing `false &&` from the guard below.
                                if (false && isHtmlAttachment) {
                                    com.openminis.app.ui.components.MinisMenu(
                                        expanded = webAppMenuExpanded,
                                        onDismissRequest = { webAppMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.webapp_add_to_home)) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.AppShortcut,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                webAppMenuExpanded = false
                                                onWebAppSheetTargetChange(attachment)
                                            },
                                        )
                                    }
                                }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // While a voice session is active, the TextField is
                    // replaced by a live waveform + partial-transcription
                    // preview (matches iOS `inputFieldOrWaveform`). Recognized
                    // text is already delta-appended into `inputText` by the
                    // mic button's callback, so when recording ends the field
                    // shows the full recognized string automatically.
                    val recSttState by com.openminis.app.speech.SpeechRecognitionManager
                        .state.collectAsState()
                    val recIsRecording = recSttState == com.openminis.app.speech.RecognitionState.RECORDING ||
                        recSttState == com.openminis.app.speech.RecognitionState.STARTING ||
                        recSttState == com.openminis.app.speech.RecognitionState.FINISHING
                    // [T-android-voice-panel] Inline voice mode replaces the text
                    // field with the panel (mirrors iOS inputFieldOrWaveform →
                    // InlineVoiceInputView). The legacy in-composer waveform
                    // branch below only serves captures started OUTSIDE the
                    // panel (none today, kept as a safety net).
                    if (com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive) {
                        // [T-readaloud-volume-bar] The read-aloud volume is no
                        // longer a standing row here: it opens above the TTS
                        // capsule from its speaker (SpeechPlayerCapsule).
                        com.openminis.app.ui.chat.voice.InlineVoiceInputPanel(
                            providerRepository = providerRepository,
                            inputText = inputText,
                            onInputTextChange = { text ->
                                viewModel.setInputText(text)
                                viewModel.updateSlashMenuState(text)
                            },
                            ensureMicPermission = { ensureMicPermissionFlow() },
                            // [T-android-correction-context-wiring] Feed AI
                            // correction the live conversation context. Reads the
                            // FULL message list (not the windowed uiMessages) so
                            // older turns still contribute rare-term grounding;
                            // evaluated lazily at correction time.
                            conversationContextProvider = { screen ->
                                com.openminis.app.speech.correction.VoiceCorrection
                                    .buildConversationContext(context, viewModel.messages.value, screen)
                            },
                            // [T-android-voice-viewport-context] What is on
                            // screen when correction starts (the list renders
                            // with reverseLayout = true).
                            captureScreen = {
                                captureVoiceScreenSnapshot(listState, voiceScreenItems.items, reverseLayout = true)
                            },
                            // [T-android-context-usage-hint] Same generation
                            // stream the composer uses; the panel gives it a
                            // timed slot rather than the composer's
                            // focus-driven lifecycle.
                            contextUsageHint = contextUsageHint,
                            onEditProvider = onEditProviderClick,
                        )
                    } else if (recIsRecording) {
                        val levels by com.openminis.app.speech.SpeechRecognitionManager
                            .audioLevels.collectAsState()
                        val partial by com.openminis.app.speech.SpeechRecognitionManager
                            .recognizedText.collectAsState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            AudioWaveformView(
                                levels = levels,
                                barColor = Color.Red.copy(alpha = 0.75f),
                                heightDp = 28,
                            )
                            if (partial.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = partial,
                                    fontSize = 14.sp,
                                    color = ChatColors.secondaryText,
                                    maxLines = 2,
                                )
                            }
                        }
                    } else
                    // Text field (iOS: placeholder "Message Minis", no border)
                    run {
                        val interactionSource = remember { MutableInteractionSource() }
                        // [T-android-composer-placeholder-rotation] Which entry
                        // of the placeholder pool is showing, and whether the
                        // composer has ever been focused in this session.
                        //
                        // rememberSaveable, not remember: a config change
                        // (rotation, dark-mode toggle, font-scale change)
                        // otherwise resets the index to the default AND clears
                        // the first-focus flag, so the next tap would re-run
                        // first-focus logic and the hint the user was reading
                        // would snap back.
                        var placeholderIndex by rememberSaveable {
                            mutableIntStateOf(ComposerPlaceholderRotation.DEFAULT_INDEX)
                        }
                        var composerHasFocusedBefore by rememberSaveable { mutableStateOf(false) }
                        // [T-android-context-usage-hint] Owns whether the
                        // usage line currently holds the placeholder, and the
                        // one protected focus gain. Plain `remember`, not
                        // rememberSaveable: the line is a transient nudge tied
                        // to a reply that just landed, and restoring it after
                        // process death would re-announce a figure from before
                        // the app was killed.
                        val usageLifecycle = remember { ContextUsageHintLifecycle() }
                        // Adopt each new generation. `present` is idempotent
                        // per generation, so recompositions cannot resurrect a
                        // line the user already retired by typing.
                        val activeUsageHint = contextUsageHint
                        LaunchedEffect(activeUsageHint?.generation) {
                            val candidate = activeUsageHint ?: return@LaunchedEffect
                            // Never steal the placeholder while the user has a
                            // draft — the line would be invisible behind their
                            // text and would then "appear" on clearing it.
                            if (inputFieldValue.text.isNotEmpty()) return@LaunchedEffect
                            usageLifecycle.present(candidate)
                        }
                        // Retire on typing. Reads the live field so an IME
                        // commit retires the line on the same frame it lands.
                        LaunchedEffect(inputFieldValue.text.isEmpty()) {
                            usageLifecycle.onTextChanged(inputFieldValue.text)
                        }
                        // TalkBack pins the placeholder — see the picker's
                        // accessibility note. Read live rather than cached so
                        // enabling the screen reader mid-session takes effect.
                        val screenReaderEnabled = rememberScreenReaderEnabled()
                        // [T-port-composer-hint-carousel] The usage line's
                        // context / quota pages take turns every 5 s for 3
                        // rounds, then settle on the context page.
                        val usagePage = rememberHintCarouselPage(
                            usageLifecycle.hint,
                            composerEmpty = inputFieldValue.text.isEmpty(),
                            screenReaderOn = screenReaderEnabled,
                        )
                        // [T-android-context-usage-second-focus] Shared tail of
                        // a "composer visit": rotate the placeholder when the
                        // usage line did not claim this visit for itself.
                        //
                        // Hoisted because there are now TWO triggers (the
                        // focus edge and IME visibility) and they must not
                        // drift apart.
                        val onComposerVisit: (Boolean) -> Unit = { shouldRotate ->
                            if (shouldRotate) {
                                placeholderIndex = ComposerPlaceholderRotation.nextIndex(
                                    current = placeholderIndex,
                                    hasFocusedBefore = composerHasFocusedBefore,
                                    sessionHasMessages = messages.isNotEmpty(),
                                    screenReaderOn = screenReaderEnabled,
                                    randomIndex = { bound -> kotlin.random.Random.nextInt(bound) },
                                    // [T-port-composer-hint-carousel] The usage
                                    // pages of the latest figures are entries too.
                                    poolSize = ComposerPlaceholderPool.size(contextUsageHint),
                                )
                                composerHasFocusedBefore = true
                            }
                        }
                        // [T-android-context-usage-second-focus] Drive the
                        // visit off IME VISIBILITY, not only the `isFocused`
                        // rising edge.
                        //
                        // The back key hides the keyboard without clearing
                        // Compose focus (verified on a Pixel 4a:
                        // `mInputShown=false` with the field still focused),
                        // so after the first visit no second rising edge is
                        // ever produced and the usage line stayed protected
                        // forever. Keyboard visibility is what actually tracks
                        // "the user came back", and it covers every dismissal
                        // route rather than the subset a focus edge sees.
                        //
                        // The focus-edge path above is KEPT, not replaced: with
                        // a hardware keyboard attached the IME never becomes
                        // visible at all, and that path is then the only signal
                        // a visit happened. Both funnel through the same
                        // lifecycle, whose `hasProtectedFirstFocus` flag makes
                        // a doubled trigger harmless — the first call consumes
                        // the protection, the second retires, and the ordering
                        // between them does not matter.
                        val imeVisible = WindowInsets.isImeVisible
                        LaunchedEffect(imeVisible) {
                            if (imeVisible) onComposerVisit(usageLifecycle.onImeShown())
                        }
                        val mergedTextStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 16.5.sp * chatInputFontScale,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        // [T-android-enter-to-send-broken] Live read of the
                        // "Return key sends" preference. Bound here (not
                        // captured at BasicTextField construction) so a
                        // toggle in Settings reflects on the next IME
                        // commit without recomposing the chat tree.
                        // [T-send-longpress-return-mode] Observable now: the
                        // Send button's long-press chooser flips this pref
                        // while the composer is open, and a plain read would
                        // not recompose — Enter handling and the IME action
                        // (ImeOptions change ⇒ CoreTextField restarts input)
                        // must switch the moment the user picks a row.
                        val sendOnEnter by rememberReturnKeySendsMessage(context)
                        // Shared "Enter pressed → send" body used by BOTH
                        // the hardware-keyboard onKeyEvent path AND the
                        // soft-keyboard KeyboardActions.onSend below.
                        // Pre-fix only the onKeyEvent path existed and
                        // most soft IMEs (Gboard, Sogou, MIUI) never
                        // route an Enter through onKeyEvent under
                        // ImeAction.Default — they just inserted a '\n'
                        // and the preference appeared not to work. We
                        // now flip imeAction to Send when the toggle is
                        // on, so the IME shows the send icon AND fires
                        // onSend; this lambda is the single source of
                        // truth for what "press Enter to send" means.
                        val performEnterSend: () -> Boolean = handler@{
                            // [T-voice-send-waits-for-asr] Same gate as the
                            // button: finish owed voice text first.
                            if (deferSendUntilVoiceFinished()) return@handler true
                            if (inputText.isBlank() && attachments.isEmpty()) return@handler false
                            // Intercept slash commands so "/compact" et al.
                            // run locally instead of being sent as a chat
                            // turn. Mirrors iOS performSend().
                            if (viewModel.tryExecuteInputAsSlashCommand(inputText)) {
                                viewModel.setInputText("")
                                releaseComposerAfterSend()
                                return@handler true
                            }
                            // T160: snapshot → clear state + IME →
                            // sendMessage. Same ordering as the send-
                            // button click; finishComposingText fires
                            // when focus drops so any IME composing
                            // buffer is committed/dropped before the
                            // empty inputText becomes visible.
                            val toSend = inputText
                            lastSendTimeMs = System.currentTimeMillis()
                            viewModel.setInputText("")
                            releaseComposerAfterSend()
                            viewModel.sendMessage(toSend)
                            noteSendForInputModePref()
                            userScrolledAway = false
                            coroutineScope.launch {
                                tracedScrollToItem("SEND-PATH(keyboard-imeAction)/initial", 0, 0)
                                kotlinx.coroutines.delay(100)
                                tracedScrollToItem("SEND-PATH(keyboard-imeAction)/settle", 0, 0)
                            }
                            true
                        }
                        BasicTextField(
                            value = inputFieldValue,
                            onValueChange = { tfv ->
                                // T217-2: drop IME residue commits in 300ms post-send window.
                                // finishComposingText (fired by clearFocus on send) makes
                                // voice/Pinyin IMEs replay their pending candidate through
                                // onValueChange after we cleared inputText.
                                val now = System.currentTimeMillis()
                                if (now - lastSendTimeMs < 300L && tfv.text.isNotEmpty()) {
                                    return@BasicTextField
                                }
                                // [T-android-voice-correction] Capability #3:
                                // learn from select-and-replace edits. When the
                                // PREVIOUS value had a non-empty selection and
                                // this change swapped that span for different
                                // text, the user deliberately replaced something
                                // they had already written — the same shape as
                                // fixing a transcript, so the recorder applies
                                // the identical phonetic admission test and
                                // discards anything that reads as a rewrite.
                                //
                                // Silent background capture: consent-gated,
                                // fire-and-forget, no UI. Deliberately NOT
                                // firing on ordinary typing, which is
                                // append-only and carries no correction signal.
                                captureSelectionReplacement(context, inputFieldValue, tfv)
                                // [T-android-enter-to-send-multiline] Root cause:
                                // the composer is a multi-line BasicTextField
                                // (maxLines=6 ⇒ EditorInfo carries
                                // TYPE_TEXT_FLAG_MULTI_LINE, confirmed inputType
                                // 0x28001 in dumpsys input_method). In multi-line
                                // mode soft IMEs (Gboard/LatinIME, Sogou, MIUI)
                                // render Enter as a newline and IGNORE
                                // IME_ACTION_SEND — so KeyboardActions.onSend
                                // never fires and the "Return key sends" pref
                                // looked inert. The IME commits the Enter as a
                                // plain '\n' through onValueChange (not through
                                // onKeyEvent / a KEYCODE_ENTER), so the only
                                // place to catch it for soft keyboards is here.
                                //
                                // Detect a single '\n' freshly inserted into the
                                // text (one Enter keypress) and convert it to a
                                // send. Guarded to a single added newline so a
                                // paste containing newlines is NOT swallowed —
                                // those increase the count by >1 and fall through
                                // to the normal multi-line edit. Hardware-keyboard
                                // Enter / Shift+Enter still go through onKeyEvent
                                // below (Shift+Enter inserts a newline there and
                                // never reaches the send path).
                                if (sendOnEnter && !showMentionMenu) {
                                    val oldText = inputFieldValue.text
                                    val newText = tfv.text
                                    val addedNewline = newText.length == oldText.length + 1 &&
                                        newText.count { it == '\n' } == oldText.count { it == '\n' } + 1
                                    if (addedNewline) {
                                        val caret = tfv.selection.end
                                        // The inserted char sits just before the
                                        // caret; confirm it is the newline so we
                                        // don't misfire on an unrelated 1-char edit
                                        // that happens to keep newline parity.
                                        if (caret in 1..newText.length &&
                                            newText[caret - 1] == '\n'
                                        ) {
                                            performEnterSend()
                                            return@BasicTextField
                                        }
                                    }
                                }
                                // [T-android-paste-placeholder] Fold a large
                                // single-shot insertion into a `[Pasted#N]`
                                // marker before anything else sees it.
                                //
                                // Detected by length jump rather than by
                                // intercepting paste: Compose's BasicTextField
                                // exposes no paste hook, and the alternative
                                // (swapping in an AndroidView/EditText to
                                // override onTextContextMenuItem) would put the
                                // @-mention and slash-command logic below onto a
                                // different text pipeline. A jump test costs
                                // nothing and covers every source — long-press
                                // Paste, hardware Ctrl+V, and IME bulk commit —
                                // because all three surface as one big value
                                // change.
                                //
                                // Placed BEFORE `inputFieldValue = tfv` and the
                                // mention/slash updates on purpose: those must
                                // see the SHORT text. Letting them run on the
                                // raw paste first would make the @-picker scan a
                                // 50 KB string and could pop the slash menu on a
                                // '/' buried in pasted content.
                                // [T-android-paste-oversize] The size split
                                // lives INSIDE the stash lambda rather than
                                // beside this call, because foldLongPasteIfNeeded
                                // is what locates the inserted run — branching
                                // outside would mean re-deriving that prefix/
                                // suffix diff and keeping two copies of it in
                                // step.
                                //
                                // Returning "" for the file case is what removes
                                // the pasted text from the field entirely: the
                                // fold substitutes the marker for the run, so an
                                // empty marker deletes it. That is the intent —
                                // the content is now a chip in the attachment
                                // row, and leaving a stray literal behind would
                                // send it twice.
                                //
                                // If the write fails the text is stashed as an
                                // ordinary placeholder instead, so an unwritable
                                // cache degrades to the old behaviour rather
                                // than losing what the user pasted.
                                val value = foldLongPasteIfNeeded(
                                    old = inputFieldValue,
                                    new = tfv,
                                    stash = { pasted ->
                                        if (pasted.length > PASTE_AS_FILE_THRESHOLD) {
                                            if (viewModel.stashPastedTextAsFile(pasted) != null) {
                                                ""
                                            } else {
                                                viewModel.stashPastedText(pasted)
                                            }
                                        } else {
                                            viewModel.stashPastedText(pasted)
                                        }
                                    },
                                )
                                inputFieldValue = value
                                if (inputText != value.text) {
                                    viewModel.setInputText(value.text)
                                    viewModel.updateSlashMenuState(value.text)
                                }
                                // Drive the @ mention picker on every keystroke
                                // and selection change — caret position alone
                                // can flip the active token's filter (e.g. user
                                // moves cursor without typing). VM filters out
                                // the slash-menu-priority case and any
                                // non-mention caret state.
                                viewModel.updateMentionMenuState(
                                    text = value.text,
                                    caret = value.selection.end,
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 25.dp)
                                .focusRequester(inputFocusRequester)
                                .onFocusChanged {
                                    // [T-android-composer-placeholder-rotation]
                                    // Advance the placeholder on the focus-GAIN
                                    // edge only. Guarding on the previous value
                                    // matters: onFocusChanged also fires on
                                    // focus loss and on recompositions that
                                    // re-report the same state, and rotating on
                                    // those would swap the hint while the user
                                    // is typing or dismissing the keyboard.
                                    if (it.isFocused && !inputFocused) {
                                        // [T-android-context-usage-hint] The
                                        // usage line gets the first focus.
                                        // After a reply the keyboard may
                                        // auto-raise (a Minis setting), and
                                        // that focus must not swap away a
                                        // figure the user has not read yet;
                                        // the user's own first tap is
                                        // indistinguishable from it and gets
                                        // the same grace. The SECOND focus
                                        // retires the line and hands the label
                                        // back to the rotation below.
                                        onComposerVisit(usageLifecycle.onFocusGained())
                                    }
                                    inputFocused = it.isFocused
                                }
                                .onKeyEvent { event ->
                                    // T-at-filepicker-keyboard: while the @-mention
                                    // menu is open, hardware Up/Down navigates the
                                    // list and Return commits the highlighted entry.
                                    // Falls through to the normal Return-send path
                                    // when there are no mention candidates so the
                                    // user isn't stuck if the menu is empty.
                                    // [T-android-slash-tab-complete] Tab fills in
                                    // the highlighted slash command — the shell
                                    // convention, and the reason a user types
                                    // "/andr" then reaches for Tab rather than
                                    // the mouse.
                                    //
                                    // The slash menu has no selection cursor
                                    // (unlike the mention menu, which tracks one
                                    // for its arrow keys), so "highlighted" is
                                    // the first row — the same one the list is
                                    // already scrolled to and the one the user
                                    // is looking at.
                                    //
                                    // Claimed BEFORE the mention block and the
                                    // Enter handling below so Tab never falls
                                    // through to focus traversal, which would
                                    // move focus out of the composer and leave
                                    // the menu open behind it.
                                    if (showSlashMenu &&
                                        event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Tab
                                    ) {
                                        val first = filteredSlashCommands.firstOrNull()
                                        if (first != null) {
                                            val newText = viewModel.executeSlashCommand(first, inputText)
                                            viewModel.setInputText(newText)
                                            // Caret to the end: executeSlashCommand
                                            // leaves "/<name> " for a Skill, and the
                                            // point of completing is to keep typing
                                            // arguments right after it.
                                            inputFieldValue = androidx.compose.ui.text.input.TextFieldValue(
                                                text = newText,
                                                selection = androidx.compose.ui.text.TextRange(newText.length),
                                            )
                                            return@onKeyEvent true
                                        }
                                    }
                                    if (showMentionMenu && event.type == KeyEventType.KeyDown) {
                                        when (event.key) {
                                            Key.DirectionUp -> {
                                                viewModel.mentionMenuUp()
                                                return@onKeyEvent true
                                            }
                                            Key.DirectionDown -> {
                                                viewModel.mentionMenuDown()
                                                return@onKeyEvent true
                                            }
                                            // [T-android-slash-tab-complete] Tab
                                            // completes here too, so the two
                                            // menus answer the same key the same
                                            // way. This one HAS a selection
                                            // cursor, so Tab takes the selected
                                            // row rather than the first.
                                            Key.Enter, Key.Tab -> {
                                                val result = viewModel.executeSelectedMention(
                                                    currentText = inputFieldValue.text,
                                                    currentCaret = inputFieldValue.selection.end,
                                                )
                                                if (result != null) {
                                                    val (newText, newCaret) = result
                                                    viewModel.setInputText(newText)
                                                    inputFieldValue = androidx.compose.ui.text.input.TextFieldValue(
                                                        text = newText,
                                                        selection = androidx.compose.ui.text.TextRange(newCaret),
                                                    )
                                                    return@onKeyEvent true
                                                }
                                                // Menu open but no candidates → fall
                                                // through to Return-send / newline.
                                                //
                                                // [T-android-slash-tab-complete]
                                                // ...but only for Enter. Tab must
                                                // still be swallowed: falling
                                                // through would hand it to the
                                                // Enter handling below and SEND
                                                // the message, which is not
                                                // remotely what Tab means.
                                                if (event.key == Key.Tab) return@onKeyEvent true
                                            }
                                            Key.Escape -> {
                                                viewModel.dismissMentionMenu()
                                                return@onKeyEvent true
                                            }
                                            else -> Unit
                                        }
                                    }
                                    // Return-key behavior is user-configurable
                                    // (Appearance → Return Key, default Newline =
                                    // iOS shipping default). Shift+Enter always
                                    // inserts a newline regardless of the setting,
                                    // mirroring iOS hardware-keyboard semantics.
                                    // [T-android-enter-to-send-broken] Hardware-
                                    // keyboard path. Soft IME route goes through
                                    // KeyboardActions.onSend below.
                                    if (event.type == KeyEventType.KeyDown &&
                                        event.key == Key.Enter &&
                                        !event.isShiftPressed &&
                                        sendOnEnter
                                    ) {
                                        performEnterSend()
                                    } else false
                                },
                            textStyle = mergedTextStyle,
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 6,
                            // [T-android-enter-to-send-broken] When the
                            // user has Return-Key=Send turned on, ask the
                            // IME for the Send action so it (a) shows the
                            // send glyph instead of "Enter" and (b)
                            // actually invokes KeyboardActions.onSend
                            // instead of silently inserting '\n'. With
                            // Default, Gboard / Sogou / MIUI etc. never
                            // routed Enter through onKeyEvent so the
                            // preference appeared inert.
                            keyboardOptions = KeyboardOptions(
                                imeAction = if (sendOnEnter) ImeAction.Send else ImeAction.Default,
                            ),
                            keyboardActions = KeyboardActions(
                                onSend = { performEnterSend() },
                            ),
                            interactionSource = interactionSource,
                            decorationBox = { innerTextField ->
                                OutlinedTextFieldDefaults.DecorationBox(
                                    value = inputText,
                                    innerTextField = innerTextField,
                                    enabled = true,
                                    singleLine = false,
                                    visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
                                    interactionSource = interactionSource,
                                    placeholder = {
                                        // [T-android-placeholder-single-line, port iOS 19e1d61f]
                                        // Single-line composer placeholder. The
                                        // parenthetical "(@ to mention files)"
                                        // is folded into the same line as
                                        // "Message <SoulName>" at the same font
                                        // size and color — iOS collapsed the
                                        // two-line variant (#421/#425/#426) into
                                        // a single hint because users read the
                                        // smaller hint row as a separate UI
                                        // element rather than placeholder text.
                                        // SoulStore.cachedMetadata stays the
                                        // source for the Soul-customized name
                                        // so renames in Soul Settings reflect
                                        // here live.
                                        val soulName by com.openminis.app.agent.SoulStore
                                            .cachedMetadata.collectAsState()
                                        // [T-android-composer-placeholder-rotation]
                                        // Crossfade between hints. Reduce-motion
                                        // (animator scale 0) skips the fade and
                                        // swaps instantly — matching the iOS
                                        // Reduce Motion branch.
                                        val fadeMs = if (animationsDisabled(context)) 0 else 220
                                        // [T-android-context-usage-hint] While
                                        // the usage line owns the label it
                                        // replaces the rotation entry. Keyed
                                        // on the generation (negated so it can
                                        // never collide with a pool index), so
                                        // the crossfade also animates the
                                        // hand-back when the line retires.
                                        val shownHint = usageLifecycle.hint
                                        // [T-port-composer-hint-carousel] One
                                        // key per (generation, page), so each
                                        // page turn cross-fades. Usage entries
                                        // of the focus rotation draw the same
                                        // way, from the latest figures.
                                        Crossfade(
                                            targetState = shownHint?.let { -1 - (it.generation * 2 + usagePage) }
                                                ?: placeholderIndex,
                                            animationSpec = tween(durationMillis = fadeMs),
                                            label = "composerPlaceholder",
                                        ) { key ->
                                            val poolPage = ComposerPlaceholderPool.usagePage(key, contextUsageHint)
                                            if (key < 0 && shownHint != null) {
                                                UsageHintPageText(
                                                    hint = shownHint,
                                                    page = shownHint.pages().getOrElse((-1 - key) % 2) { UsageHintPage.CONTEXT },
                                                    fontSize = 16.5.sp * chatInputFontScale,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                                )
                                            } else if (poolPage != null && contextUsageHint != null) {
                                                UsageHintPageText(
                                                    hint = contextUsageHint!!,
                                                    page = poolPage,
                                                    fontSize = 16.5.sp * chatInputFontScale,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                                )
                                            } else {
                                                Text(
                                                    composerPlaceholderText(
                                                        ComposerPlaceholderPool.textIndex(key),
                                                        soulName.name,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                        .copy(alpha = 0.25f),
                                                    fontSize = 16.5.sp * chatInputFontScale,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = Color.Transparent,
                                        unfocusedBorderColor = Color.Transparent,
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                    ),
                                    // T7: vertical 10dp → 7dp (≈ −15%) to slim the
                                    // chat composer. Settings TextFields keep
                                    // Material3 default padding — those are
                                    // 1-shot config inputs, not the daily-
                                    // friction surface the user wants tightened.
                                    // T185: 12dp horizontal lines the
                                    // typed text up with the +/slash and
                                    // mic/send icon-button row below
                                    // (Modifier.padding(horizontal = 12.dp)
                                    // there) and the attachment chip row
                                    // (also 12dp). 16dp left an unaligned
                                    // jog where the text started further
                                    // right than every other composer
                                    // element.
                                    contentPadding = PaddingValues(
                                        horizontal = 12.dp,
                                        vertical = 7.dp,
                                    ),
                                )
                            },
                        )
                    }

                    // Button row below text field (iOS layout: + / ... mic send)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // T185: 12dp horizontal lines the +/slash and
                            // mic/send icon-button column up with the
                            // attachment row + textfield + Move-to popup.
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left: + button (iOS: 34×34 circle, secondary bg)
                        Box {
                            InputCircleButton(
                                onClick = { showAttachMenu = true },
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Attach",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            MinisMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false },
                            ) {
                                // iOS parity: Take Photo / Choose Photos & Videos / Add File
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_attach_take_photo)) },
                                    leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            android.Manifest.permission.CAMERA,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            launchCamera()
                                        } else {
                                            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_attach_choose_photos_videos)) },
                                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        mediaPickerLauncher.safeLaunchPicker(
                                            androidx.activity.result.PickVisualMediaRequest(
                                                ActivityResultContracts.PickVisualMedia.ImageAndVideo,
                                            ),
                                            context,
                                            "ChatScreen",
                                        )
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.chat_attach_add_file)) },
                                    leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                                    onClick = {
                                        showAttachMenu = false
                                        // OpenMultipleDocuments takes a mime-
                                        // type array; "*/*" stays the wildcard.
                                        filePickerLauncher.safeLaunchPicker(arrayOf("*/*"), context, "ChatScreen")
                                    },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Left: "/" slash command button (iOS: italic /, bold)
                        InputCircleButton(onClick = {
                            if (viewModel.showSlashMenu.value) {
                                viewModel.setInputText(viewModel.dismissSlashMenu(inputText))
                            } else {
                                viewModel.setInputText(viewModel.showSlashMenuOverInput(inputText))
                            }
                        }) {
                            Text(
                                "/",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // T187: Exit Edit Mode pill, only while editingMessageId
                        // is non-null. Tap clears the edit flag + composer text
                        // without truncating history. iOS parity:
                        // AIChatView.swift L1586 editExitButton.
                        val editingId by viewModel.editingMessageId.collectAsState()
                        if (editingId != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ChatColors.inputBg,
                                modifier = Modifier.clickable {
                                    viewModel.cancelEdit()
                                    viewModel.setInputText("")
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.chat_edit_exit_button),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ChatColors.secondaryText,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        // Right: Mic button — only renders when a speech engine
                        // is actually available on this device (handles the
                        // AOSP / HarmonyOS / GMS-free case).
                        val sttAvailable by com.openminis.app.speech.SpeechRecognitionManager
                            .isAvailable.collectAsState()
                        val sttState by com.openminis.app.speech.SpeechRecognitionManager
                            .state.collectAsState()
                        val sttLocale by com.openminis.app.speech.SpeechRecognitionManager
                            .locale.collectAsState()
                        var showLangSheet by remember { mutableStateOf(false) }
                        // While recording, a tappable 2-letter language pill
                        // appears to the left of the mic button. Outside a
                        // session the mic button's own badge stays hidden and
                        // the pill is not rendered — matches iOS.
                        if (sttAvailable && !com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive &&
                            (sttState == com.openminis.app.speech.RecognitionState.RECORDING ||
                                sttState == com.openminis.app.speech.RecognitionState.STARTING)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(ChatColors.inputIconBg, CircleShape)
                                    .border(0.5.dp, ChatColors.inputIconBorder, CircleShape)
                                    .clip(CircleShape)
                                    .clickable { showLangSheet = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = sttLocale.language.uppercase().take(2),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ChatColors.primaryText,
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        if (showLangSheet) {
                            SpeechLanguagePickerSheet(onDismiss = { showLangSheet = false })
                        }
                        // Extracted so the app-icon "voice chat" quick action
                        // (DeepLinkCoordinator.ChatAction.START_VOICE) can
                        // fire the same flow on first compose without
                        // duplicating the 3-stage permission dance.
                        val triggerVoiceInput: () -> Unit = lambda@{
                            // [T-android-voice-panel] The mic button now toggles
                            // the INLINE VOICE PANEL (mirrors iOS MicButton →
                            // voiceInputActive). Capture start/stop lives inside
                            // the panel; this button only enters/exits the mode.
                            if (com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive) {
                                // Exit voice → keyboard. Keep the transcript: the
                                // composer mirrors it (iOS keyboard-text-carry).
                                if (com.openminis.app.speech.SpeechRecognitionManager.state.value !=
                                    com.openminis.app.speech.RecognitionState.IDLE
                                ) {
                                    com.openminis.app.speech.SpeechRecognitionManager.stopRecording()
                                }
                                com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive = false
                                ComposerInputModePrefs.save(context, voice = false)
                                voiceUsedSinceClear = false
                            } else {
                                // [T-android-voice-entry-always-available]
                                // Entering voice mode is an explicit retry — give
                                // every engine a fresh start so a past transient
                                // failure (mic was busy, permission since granted,
                                // provider since configured) doesn't keep the
                                // feature dead for the rest of the process.
                                com.openminis.app.speech.SpeechRecognitionManager
                                    .clearDegradationAndRefresh()
                                voiceUsedSinceClear = true
                                com.openminis.app.ui.chat.voice.VoiceModePrefs.enteredFromText = true
                                com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive = true
                            }
                        }

                        // App-icon quick action: when the user launched via
                        // `minis://action/voice_chat`, auto-fire the mic on
                        // first compose. Consumed exactly once so re-entering
                        // the chat later does NOT re-trigger.
                        //
                        // [T-android-voice-entry-always-available] Gated on the
                        // STRUCTURAL check, not the sttAvailable runtime probe.
                        // The probe is false on ROMs without a system speech
                        // service (ColorOS et al.), which made this shortcut a
                        // silent no-op there — while the mic button itself had
                        // already moved to hasMicrophoneHardware. Entering the
                        // panel without a live engine is fine: the panel owns
                        // the "no engine → here's how to configure one" story.
                        LaunchedEffect(Unit) {
                            if (!com.openminis.app.speech.SpeechRecognitionManager
                                    .hasMicrophoneHardware
                            ) {
                                return@LaunchedEffect
                            }
                            val pending = com.openminis.app.deeplink.DeepLinkCoordinator
                                .pendingChatAction.value
                            if (pending == com.openminis.app.deeplink.DeepLinkCoordinator
                                    .ChatAction.START_VOICE
                            ) {
                                com.openminis.app.deeplink.DeepLinkCoordinator
                                    .consumePendingChatAction()
                                triggerVoiceInput()
                            }
                        }

                        // [T-android-remove-auto-enter-voice] Auto-enter-voice on
                        // cold launch / new chat removed (was ec95451a). The
                        // composer now always starts in text mode; voice is only
                        // entered when the user taps the mic button below.
                        // [T-android-voice-panel] "Read replies" TTS toggle —
                        // shown only while the voice panel is active (mirrors
                        // iOS readAloudToolbarToggle, 2-state on Android).
                        // [T-android-edit-readreplies-hide] Hidden while message
                        // edit mode is active: the Exit-Edit pill lives in the
                        // same bottom row, and both capsules plus their spacers
                        // overflow the constrained width and render overlapped
                        // (iOS af9f3d3e parity).
                        if (com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive && editingId == null) {
                            // [T-android-tts-capsule] Source of truth is the
                            // GLOBAL VoiceOutputState (same "readReplies" pref
                            // key as before), shared with the floating
                            // speech-player capsule — so the pill reflects the
                            // capsule's mute/close actions too. Mirrors iOS
                            // readAloudToolbarToggle's three states:
                            //   active → muted → off → active …
                            LaunchedEffect(Unit) {
                                com.openminis.app.speech.VoiceOutputState.init(context)
                            }
                            val ttsEnabled by com.openminis.app.speech.VoiceOutputState
                                .isEnabled.collectAsState()
                            val ttsMuted by com.openminis.app.speech.VoiceOutputState
                                .isMuted.collectAsState()
                            val readReplies = ttsEnabled && !ttsMuted
                            // [T-android-provider-tts-readaloud] Routes each
                            // utterance through the resolved Voice Output
                            // selection (provider TTS, system engine as
                            // fallback) instead of always using the on-device
                            // engine, and sanitizes Markdown before speaking.
                            val replyTts = remember {
                                com.openminis.app.speech.ReadAloudPlayer(context)
                            }
                            // The previous bare TextToSpeechManager() was never
                            // shut down, leaking an engine binding on every
                            // entry into the voice panel.
                            DisposableEffect(replyTts) {
                                onDispose { replyTts.shutdown() }
                            }
                            // [T-android-read-replies-pill-metrics] Sizing mirrors
                            // iOS readAloudToolbarToggle: 10/6 padding around a
                            // 5pt-spaced icon+label, on a capsule that HUGS its
                            // content (iOS pins it with .fixedSize()).
                            //
                            // Two Compose-specific corrections are needed to land
                            // on the same result:
                            //  • wrapContentWidth() + centered arrangement — this
                            //    pill sits between weight(1f) spacers, so without
                            //    hugging it absorbs slack and the un-arranged Row
                            //    packed icon+text against the start edge, which is
                            //    what read as "not horizontally centered".
                            //  • the label's line height is pinned to the font size
                            //    and its font padding disabled. Compose Text
                            //    otherwise reserves the font's full ascent/descent
                            //    leading on top of the 6dp padding, making the pill
                            //    visibly taller than iOS's for the same numbers.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .wrapContentWidth()
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (ttsEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                        else ChatColors.secondaryText.copy(alpha = 0.10f),
                                    )
                                    .clickable {
                                        // iOS tap-cycle (readAloudToolbarToggle):
                                        // active → mute (capsule stays visible);
                                        // muted → fully off (capsule hides);
                                        // off → on, un-muted.
                                        val s = com.openminis.app.speech.VoiceOutputState
                                        when {
                                            ttsEnabled && !ttsMuted -> s.setMuted(true)
                                            ttsEnabled && ttsMuted -> s.setEnabled(false)
                                            else -> { s.setMuted(false); s.setEnabled(true) }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    if (readReplies) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (ttsEnabled) MaterialTheme.colorScheme.primary else ChatColors.secondaryText,
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    stringResource(R.string.voice_panel_read_replies),
                                    // Metrics live IN the style, not as separate
                                    // Text parameters: passing `style =` replaces
                                    // the merged style, so a lineHeight given
                                    // alongside it can be lost.
                                    //
                                    // includeFontPadding=false drops the font's
                                    // ascent/descent slack that Compose otherwise
                                    // adds on top of the 6dp padding — that slack
                                    // was what made the pill overshoot its
                                    // siblings. lineHeight is pinned to 1.25× the
                                    // font size (a normal text leading) and
                                    // centered, so the label occupies a
                                    // predictable box and the 6dp padding reads
                                    // evenly above and below.
                                    style = LocalTextStyle.current.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 16.25.sp,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        lineHeightStyle = LineHeightStyle(
                                            alignment = LineHeightStyle.Alignment.Center,
                                            trim = LineHeightStyle.Trim.None,
                                        ),
                                    ),
                                    color = if (ttsEnabled) MaterialTheme.colorScheme.primary else ChatColors.secondaryText,
                                )
                            }
                            // [T-android-streaming-readaloud] Speak the reply AS
                            // IT STREAMS. Previously this waited for isStreaming
                            // to flip false and then spoke the whole finished
                            // message, so the user heard nothing until
                            // generation completed — while the sentence-splitting
                            // machinery built for exactly this sat uncalled.
                            //
                            // Now each new chunk of the in-flight assistant
                            // message is fed to the player, which emits complete
                            // sentences immediately and flushes the tail at
                            // stream end (mirrors iOS feedDynamicTTS).
                            //
                            // `spokenUpTo` tracks how much of the current
                            // message has been handed over, so a recomposition
                            // mid-stream doesn't re-speak the prefix. It resets
                            // whenever the target message identity changes.
                            val lastAssistant = messages.lastOrNull { it.role == "assistant" }
                            val lastAssistantId = lastAssistant?.id
                            var spokenUpTo by remember(lastAssistantId) { mutableStateOf(0) }
                            // [T-android-readreplies-sidechannel] Feed the TTS
                            // from the STREAMING SIDE-CHANNEL, not the messages
                            // list. The previous effect keyed on
                            // `lastAssistant?.content` — but under
                            // T-streaming-side-channel the canonical list stays
                            // STATIC during a turn (per-token text rides
                            // streamingById; messages is only rewritten at turn
                            // end). So the effect fired exactly twice per turn:
                            //  1. Turn start (empty placeholder): fell through
                            //     the guard, marked lastSpokenAssistantKey, had
                            //     no text to feed — spokenUpTo stayed 0.
                            //  2. Turn end (final content lands): spokenUpTo was
                            //     still 0, and the key it now compared against
                            //     was the one IT marked in step 1 —
                            //     alreadySeen=true, whole message suppressed.
                            // Net effect: TTS engines bound and initialized on
                            // every panel entry and speak() was never called
                            // once — minis-2026-08-16.log has 5 "suppressed"
                            // lines, 0 "feeding" lines, which is exactly the
                            // reported "朗读回复开了但没有任何声音". The
                            // self-poisoning also explains the paradoxical
                            // `alreadySeen=true streaming=true` entries.
                            //
                            // Keys are (id, toggle) ONLY — the effect survives
                            // the whole turn and collects live deltas inside,
                            // so the history guard runs once per message
                            // identity and can no longer poison itself.
                            LaunchedEffect(lastAssistantId, readReplies) {
                                if (!readReplies || lastAssistantId == null) return@LaunchedEffect
                                val key = lastAssistantId.hashCode()
                                val alreadySeen = com.openminis.app.ui.chat.voice.VoiceModePrefs
                                    .lastSpokenAssistantKey == key
                                val liveAtEntry =
                                    viewModel.streamingById.value.containsKey(lastAssistantId)
                                // History on entry must not be read aloud: only
                                // a message that is live right now (or mid-turn
                                // awaiting its first token) is followed.
                                if (alreadySeen || (!viewModel.isStreaming.value && !liveAtEntry)) {
                                    android.util.Log.i(
                                        "ReadReplies",
                                        "suppressed: alreadySeen=$alreadySeen " +
                                            "streamingNow=${viewModel.isStreaming.value} " +
                                            "(history is never spoken)",
                                    )
                                    com.openminis.app.ui.chat.voice.VoiceModePrefs
                                        .lastSpokenAssistantKey = key
                                    return@LaunchedEffect
                                }
                                com.openminis.app.ui.chat.voice.VoiceModePrefs
                                    .lastSpokenAssistantKey = key
                                // [T-android-tts-scope-align] New reply → stop
                                // the PREVIOUS reply's still-playing speech and
                                // drop its queue, exactly once per followed
                                // message. iOS does this on the first text delta
                                // of a turn (hasClearedTTSForCurrentTurn +
                                // stopSpeechForThisSession); without it the old
                                // reply keeps talking and the new one queues
                                // BEHIND it, minutes late on long replies.
                                replyTts.stop()
                                // [T-android-tts-scope-align] Tool-boundary
                                // flush, from iOS's toolCallStart handler: text
                                // that streamed just before a tool call and
                                // never met a terminator must speak BEFORE the
                                // tool runs, not sit buffered until stream end.
                                var lastToolCount = 0
                                kotlinx.coroutines.flow.combine(
                                    viewModel.streamingById,
                                    viewModel.isStreaming,
                                ) { stream, streamingNow ->
                                    Triple(
                                        stream[lastAssistantId]?.content,
                                        streamingNow,
                                        stream[lastAssistantId]?.toolBlocks ?: emptyList(),
                                    )
                                }.collect { (live, streamingNow, toolBlocks) ->
                                    val toolCount = toolBlocks.size
                                    if (toolCount > lastToolCount) {
                                        // Flush first so the half-sentence that
                                        // preceded the tool call is spoken
                                        // BEFORE the announcement, not after it.
                                        replyTts.flush()
                                        // [T-android-tts-tool-announce] Announce
                                        // each newly-started tool, mirroring iOS
                                        // (makeToolSpeech + speakQueued). Without
                                        // this a listener hears the narration stop
                                        // dead for however long the tool runs,
                                        // with no cue as to why — the screen shows
                                        // a pill, but the whole point of read-aloud
                                        // is not having to look.
                                        //
                                        // Queued, never speak(): that would stop
                                        // playback and cut off the sentence just
                                        // flushed above.
                                        for (i in lastToolCount until toolCount) {
                                            val b = toolBlocks.getOrNull(i) ?: continue
                                            replyTts.speakQueued(
                                                com.openminis.app.speech.ToolSpeech.announcement(
                                                    name = b.toolName,
                                                    argsJson = b.toolArgs,
                                                    title = b.toolTitle.takeIf { it.isNotBlank() },
                                                )
                                            )
                                        }
                                        lastToolCount = toolCount
                                    }
                                    // Turn end drains the side-channel AFTER
                                    // publishing the final list — fall back to
                                    // the canonical message so the tail past the
                                    // last delta still gets spoken.
                                    val text = live
                                        ?: viewModel.messages.value
                                            .lastOrNull { it.id == lastAssistantId }?.content
                                        ?: return@collect
                                    if (text.length > spokenUpTo) {
                                        // [T-android-tts-diag] Kept: a field log
                                        // must show WHY nothing spoke (or that
                                        // feeding did happen and the fault is
                                        // further down, in the player/engine).
                                        android.util.Log.i(
                                            "ReadReplies",
                                            "feeding tts +${text.length - spokenUpTo} chars " +
                                                "(total=${text.length}) live=${live != null} " +
                                                "streaming=$streamingNow",
                                        )
                                        replyTts.appendText(text.substring(spokenUpTo))
                                        spokenUpTo = text.length
                                    }
                                    // Stream over and side-channel drained —
                                    // flush the trailing fragment that never got
                                    // a sentence terminator.
                                    if (!streamingNow && live == null) replyTts.flush()
                                }
                            }
                            // [T-android-read-replies-pill-metrics] Balancing
                            // spacer. There is a weight(1f) spacer BEFORE the
                            // pill but the trailing side only had a fixed 8dp,
                            // so all the row's slack collected on the left and
                            // pushed the pill right of the bar's centre (measured
                            // +59px on a 1080px screen). Matching weights on both
                            // sides centre it between the leading (+, /) and
                            // trailing (keyboard, mic/send) button groups.
                            Spacer(modifier = Modifier.weight(1f))
                        }

                        // [T-android-voice-entry-always-available] The voice /
                        // keyboard toggle is ALWAYS shown. It used to be gated on
                        // `sttAvailable`, a runtime probe — so when the active
                        // engine degraded mid-session the button disappeared while
                        // `isVoiceActive` stayed true, leaving the user inside the
                        // voice panel with no way back to the keyboard (the toggle
                        // IS this button). Gating an escape hatch on the health of
                        // the thing you're escaping from is the bug.
                        //
                        // Existence now depends only on a structural fact —
                        // microphone hardware. "No speech service", "engine
                        // degraded" and "no ASR provider configured" are all
                        // RECOVERABLE states, explained inside the panel with a
                        // link to the relevant settings rather than by silently
                        // removing the control.
                        if (com.openminis.app.speech.SpeechRecognitionManager.hasMicrophoneHardware) {
                            MicButton(
                                isRecording = !com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive &&
                                    (sttState == com.openminis.app.speech.RecognitionState.RECORDING ||
                                        sttState == com.openminis.app.speech.RecognitionState.STARTING),
                                localeBadge = null,
                                onClick = { triggerVoiceInput() },
                                onLongClick = { showLangSheet = true },
                                isVoiceActive = com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive,
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // Right: 3-state Send / Enqueue / Stop button (mirrors iOS sendButton).
                        //   • streaming + hasText  → SEND (routes through viewModel.sendMessage,
                        //     which dispatches to enqueuePrompt since _isStreaming is true).
                        //     Visual feedback for the queued prompt comes from the dashed
                        //     bubble that ChatViewModel.enqueuePrompt appends to the message
                        //     list — no extra button badge needed (matches iOS).
                        //   • streaming + !hasText → STOP (cancel current run).
                        //   • !streaming           → SEND (full color when hasText, dimmed
                        //     when empty; same as before).
                        // T180: an attachments-only send (no caption) is a
                        // valid message — mirrors iOS where !attachments.isEmpty
                        // satisfies the composer's send guard. Without this an
                        // image-only "look at this" send is impossible.
                        val hasText = inputText.isNotBlank()
                        // [T-voice-send-waits-for-asr] Voice mode has captured
                        // speech that is not text yet. Send must be tappable
                        // then — tapping it is how the user says "I'm done" —
                        // even though the composer may still be empty; the tap
                        // finishes recognition and then sends or enqueues.
                        val voiceOwesText = com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive &&
                            (sttState != com.openminis.app.speech.RecognitionState.IDLE ||
                                com.openminis.app.ui.chat.voice.VoiceSendGate.isFinishingForSend)
                        val hasContent = hasText || attachments.isNotEmpty() || voiceOwesText
                        // [T-android-showstop-subagent] "Is this conversation
                        // working" is not "is this VM streaming". Once the
                        // parent delegates, it stops streaming and waits for the
                        // callback — sub agents are burning tokens, the cards
                        // are visibly spinning, and the Stop button vanished,
                        // leaving no way to halt any of it. Same blind spot A6
                        // fixed in the sidebar (d94cfdf57); this is the composer
                        // half, reusing the primitive that commit added.
                        //
                        // The StateFlow, not hasAgentWork(): a synchronous read
                        // inside composition would not recompose when the work
                        // starts or ends, so the button would appear late and
                        // linger after everything stopped.
                        //
                        // [T-scheduled-active-session-android] Now the tracker's
                        // one "processing" set - own loop, sub agents, or a
                        // scheduled task of this chat still due - the same set
                        // the list spinner and keep-alive follow.
                        val processingSessions by com.openminis.app.service.SessionActivityTracker
                            .processingSessions.collectAsState()
                        val sessionBusy = isStreaming ||
                            viewModel.currentSessionId in processingSessions
                        val showStop = sessionBusy && !hasContent
                        if (showStop) {
                            // [T-scheduled-active-session-android] Stop also turns
                            // off this chat's scheduled tasks; ask first when
                            // there is one to lose, as iOS does
                            // ([T-scheduled-stop-confirm]). A plain "stop the
                            // reply" stays immediate.
                            // [T-stop-choice] Replaces that warning: with sub
                            // agents or scheduled tasks to lose, ask what to stop.
                            var stopChoice by remember { mutableStateOf<StopSummary?>(null) }
                            var stopChoiceTurn by remember { mutableStateOf<Long?>(null) }
                            // [T-stop-confirm] "Stop this task?" - the turn it
                            // was opened for, so its Stop never ends the next.
                            var confirmStop by remember { mutableStateOf(false) }
                            var confirmStopTurn by remember { mutableStateOf<Long?>(null) }
                            val scheduledOnly = !isStreaming &&
                                viewModel.currentSessionId in
                                com.openminis.app.service.SessionActivityTracker.scheduledSessions.collectAsState().value
                            // [T-stop-mode-longpress] Tap stops (or asks first);
                            // long-press picks Stop Immediately / Confirm Before
                            // Stopping, like the Send button's Return-key chooser.
                            ComposerStopButton(
                                contentDescription = if (scheduledOnly) {
                                    stringResource(R.string.chat_stop_scheduled_tasks)
                                } else {
                                    "Stop"
                                },
                                onStop = {
                                    // [T-stop-confirm] Read at tap time so a
                                    // change in Settings applies at once.
                                    val confirmEnabled = com.openminis.app.ui.settings.getAppearancePrefs(context)
                                        .getBoolean(StopConfirmPolicy.SETTINGS_KEY, StopConfirmPolicy.DEFAULT_ENABLED)
                                    val summary = viewModel.stopSummary()
                                    when (StopConfirmPolicy.onTap(summary.hasBackground, confirmEnabled)) {
                                        StopConfirmPolicy.TapAction.CHOOSE_SCOPE -> {
                                            stopChoiceTurn = viewModel.liveTurnToken()
                                            stopChoice = summary
                                        }
                                        StopConfirmPolicy.TapAction.CONFIRM_STOP -> {
                                            confirmStopTurn = viewModel.liveTurnToken()
                                            confirmStop = true
                                        }
                                        StopConfirmPolicy.TapAction.STOP_NOW -> viewModel.stopByUser()
                                    }
                                },
                            )
                            if (confirmStop) {
                                MinisAlertDialog(
                                    onDismissRequest = { confirmStop = false },
                                    title = stringResource(R.string.chat_stop_confirm_title),
                                    text = stringResource(R.string.chat_stop_confirm_message),
                                    confirmText = stringResource(R.string.chat_stop_confirm_stop),
                                    dismissText = stringResource(R.string.chat_stop_confirm_keep_running),
                                    isDestructive = true,
                                    onConfirm = {
                                        confirmStop = false
                                        // The turn may have ended while the dialog
                                        // was up (and a queued prompt started).
                                        if (StopConfirmPolicy.confirmStillApplies(confirmStopTurn, viewModel.liveTurnToken(), sessionBusy)) {
                                            viewModel.stopByUser()
                                        } else {
                                            com.openminis.app.logging.AppLogger.info(
                                                "ChatScreen", "[StopConfirm] Stop tapped after the task ended; ignored",
                                            )
                                        }
                                    },
                                )
                            }
                            stopChoice?.let { summary ->
                                StopChoiceDialog(
                                    summary = summary,
                                    // Only this chat's own turn has a current
                                    // tool; with background work alone the
                                    // choice is Stop All or keep running.
                                    canStopToolOnly = stopChoiceTurn != null,
                                    onDismiss = { stopChoice = null },
                                    onToolOnly = {
                                        stopChoice = null
                                        // Never the next turn's tools.
                                        if (StopConfirmPolicy.confirmStillApplies(stopChoiceTurn, viewModel.liveTurnToken(), sessionBusy)) {
                                            viewModel.stopCurrentToolOnly()
                                        } else {
                                            com.openminis.app.logging.AppLogger.info(
                                                "ChatScreen", "[StopChoice] Stop Current Tool Only tapped after the turn ended; ignored",
                                            )
                                        }
                                    },
                                    onStopAll = {
                                        stopChoice = null
                                        // Everything this chat runs, whichever
                                        // turn is live now.
                                        viewModel.stopByUser()
                                    },
                                )
                            }
                        } else {
                            // Streaming with content → Send-into-queue; Idle with content → Send.
                            // Idle without text or attachments → disabled.
                            val canActivate = hasContent
                            // [T-send-longpress-return-mode] Extracted to
                            // ComposerSendButton so long-press can open the
                            // Return-key chooser — including on the grey
                            // button, which the old clickable(enabled=false)
                            // made gesture-dead. Tap semantics are unchanged:
                            // only sends when canActivate.
                            ComposerSendButton(
                                canActivate = canActivate,
                                busy = com.openminis.app.ui.chat.voice.VoiceModePrefs.isVoiceActive &&
                                    com.openminis.app.ui.chat.voice.VoiceSendGate.isFinishingForSend,
                                onSend = {
                                    // T-drag-send-queue: route through the
                                    // shared send-or-enqueue handler. Same
                                    // semantics as before: slash short-
                                    // circuit, snapshot text, clear input
                                    // + focus, then sendMessage (which
                                    // routes to enqueuePrompt when
                                    // _isStreaming is true), then re-pin
                                    // the list to index 0 with a 100ms
                                    // re-pin to catch the late-mounting
                                    // "thinking" indicator.
                                    performSendOrEnqueue(inputText)
                                },
                            )
                        }
                    }
                }
                // [T-in-chat-search] The search bar, in the composer's place,
                // over the hidden card (same Box, so the same height slot).
                if (chatSearch.isActive) {
                    com.openminis.app.ui.chat.search.ChatSearchBar(
                        controller = chatSearch,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
                // --- Swipe-to-send floating hint (extracted helper) ---
                SwipeToSendHint(
                    progress = sendSwipeProgress,
                    armFraction = swipeArmFraction,
                    location = sendSwipeLocation,
                    hoverAbovePx = swipeHapticOffsetPx,
                    arrowHalfPx = swipeArrowHalfPx,
                    // While streaming, sendMessage() routes the prompt
                    // through enqueuePrompt() instead — surface that in
                    // the hint so the user knows the gesture still works
                    // mid-stream (mirrors the send-button's send/enqueue
                    // toggle, since on Android there's no separate visual
                    // state for the queued case).
                    isEnqueue = isStreaming,
                )
            } // end swipe-to-send Box wrapping the composer Column
}
