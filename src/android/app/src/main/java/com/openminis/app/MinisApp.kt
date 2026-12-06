package com.openminis.app

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.util.Log
import org.acra.ACRA
import org.acra.ReportField
import org.acra.config.CoreConfigurationBuilder
import org.acra.data.StringFormat
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.openminis.app.browser.BrowserTabPool
import com.openminis.app.data.db.AppDatabase
import com.openminis.app.data.db.DatabaseVersionGuard
import com.openminis.app.data.repository.BackgroundSettingsRepository
import com.openminis.app.data.repository.ChatRepository
import com.openminis.app.data.repository.EnvVarRepository
import com.openminis.app.data.MountedFoldersStore
import com.openminis.app.data.repository.MemoryRepository
import com.openminis.app.data.repository.ProviderRepository
import com.openminis.app.data.repository.WebAppShortcutRepository
import com.openminis.app.data.repository.MCPRepository
import com.openminis.app.data.repository.SkillRepository
import com.openminis.app.notification.BackgroundTaskNotifier
import com.openminis.app.logging.AppLogger
import com.openminis.app.network.NetworkMonitor
import com.openminis.app.offload.OffloadPermissionManager
import com.openminis.app.provider.ModelsDevApi
import com.openminis.app.sandbox.ExecutionCoordinator
import com.openminis.app.sandbox.MountedFolderCoordinator
import com.openminis.app.sandbox.NativeOffloadServer
import com.openminis.app.sandbox.PRootKernel
import com.openminis.app.sandbox.RootfsManager
import com.openminis.app.sandbox.offload.AccessibilityOffloadHandler
import com.openminis.app.sandbox.offload.AlarmOffloadHandler
import com.openminis.app.sandbox.offload.BrowserUseOffloadHandler
import com.openminis.app.sandbox.offload.CalendarOffloadHandler
import com.openminis.app.sandbox.offload.ClipboardOffloadHandler
import com.openminis.app.sandbox.offload.ContactsOffloadHandler
import com.openminis.app.sandbox.offload.DeviceOffloadHandler
import com.openminis.app.sandbox.offload.LocationOffloadHandler
import com.openminis.app.sandbox.offload.ModelUseOffloadHandler
import com.openminis.app.sandbox.offload.SessionsOffloadHandler
import com.openminis.app.sandbox.offload.ShizukuOffloadHandler
import com.openminis.app.sandbox.offload.NotificationOffloadHandler
import com.openminis.app.sandbox.offload.OpenOffloadHandler
import com.openminis.app.sandbox.offload.PhotosOffloadHandler
import com.openminis.app.sandbox.offload.PlayerOffloadHandler
import com.openminis.app.sandbox.offload.SpeakOffloadHandler
import com.openminis.app.sandbox.offload.SpeechOffloadHandler
import com.openminis.app.sandbox.offload.WeatherOffloadHandler
import com.openminis.app.service.SessionActivityTracker
import com.openminis.app.ui.MinisImageFetcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MinisApp : Application(), ImageLoaderFactory {
    /**
     * T-android-safemode-lateinit-crash: true once the heavy subsystem
     * block in [onCreate] has fully run (DB + every repository assigned).
     *
     * Safe-mode makes [onCreate] early-return BEFORE those assignments,
     * and that early return is permanent for the life of the process —
     * the Application object is never re-created just because the user
     * dismissed the crash dialog. Callers must therefore not use
     * `CrashFrequencyDetector.isSafeMode()` as a proxy for "are the
     * repositories usable": that flag flips back to false on dismiss
     * while the repositories stay unassigned forever.
     *
     * This flag is the authoritative signal instead — it only ever goes
     * false → true, and only after every lateinit below is assigned.
     */
    @Volatile
    var subsystemsInitialized: Boolean = false
        private set

    /**
     * [P0-4 完整异步初始化] 三态启动状态，与 [subsystemsInitialized] 并存、
     * 互不替代：
     *
     * - PENDING：onCreate 已返回，核心仓库仍在 IO 协程里构造。
     * - CORE_READY：全部 UI 层 lateinit 已赋值，[subsystemsInitialized]
     *   已为 true，MainActivity 可以 compose。
     * - FULLY_READY：第二阶段收尾（见 [runPhase2Init]）也跑完了。
     * - FAILED：核心构造失败，或安全模式跳过初始化；本进程内
     *   [subsystemsInitialized] 永远为 false，MainActivity 走
     *   crash 分享对话框（与原来完全一致）。
     *
     * 故意不把 [subsystemsInitialized] 本身改成三态：十几处调用方
     * （BackupExporter、ScheduledAgentRunner、AgentForegroundService、
     * ShareReceiverActivity、SpeechProviderBridge……）都把它当 Boolean
     * 用，改类型会扩散到整个启动契约。PENDING 对它们来说看起来与
     * 安全模式完全一样——[subsystemsReady()] 为 false、OrNull
     * 返回 null——即“还没好”，这是 GH#147 契约本身就定义好的
     * 降级行为，不需要它们改任何代码。
     */
    enum class InitState { PENDING, CORE_READY, FULLY_READY, FAILED }

    private val _initState = MutableStateFlow(InitState.PENDING)
    val initState: StateFlow<InitState> = _initState.asStateFlow()

    /**
     * [T-android-downgrade-compat] Why init was skipped, when it was.
     *
     * Distinguishes "the database is from a newer build" (recoverable: the
     * user just needs to reinstall the newer version, and nothing on disk has
     * been touched) from a genuine init failure, so MainActivity can show
     * accurate guidance instead of a generic crash-report prompt.
     */
    @Volatile
    var dbVersionDecision: DatabaseVersionGuard.Decision =
        DatabaseVersionGuard.Decision.PROCEED
        private set

    /**
     * [T-android-safemode-lateinit-crash-147] Null-safe view of
     * [chatRepository] for code that can run BEFORE (or entirely without)
     * MainActivity.
     *
     * GH#147: a user installed a third-party skill and the app then crashed on
     * every launch with `lateinit property chatRepository has not been
     * initialized`. MainActivity has guarded this since b72dc591, but that
     * guard only covers the UI entry point. Alarms, notification taps, the
     * notification-listener service and the scheduled-task runner can all
     * start the process with NO Activity at all: Android creates the
     * Application, `onCreate` early-returns under safe-mode, and the component
     * then reads a lateinit that will never be assigned for the life of the
     * process.
     *
     * Reading this property instead of the lateinit turns a hard crash into a
     * null the caller can handle — the process stays alive, the crash-burst
     * detector is not re-tripped, and the user is not locked out.
     *
     * Deliberately checks [subsystemsInitialized] rather than
     * `::chatRepository.isInitialized`: the latter would report true midway
     * through onCreate, when chatRepository is assigned but the repositories
     * assigned after it are not — callers would then trip over the NEXT
     * uninitialized field instead. One flag, one meaning: "everything the app
     * layer needs is ready".
     */
    val chatRepositoryOrNull: ChatRepository?
        get() = if (subsystemsInitialized) chatRepository else null

    /**
     * [T-android-share-launch-crash] Same contract as [chatRepositoryOrNull],
     * for the share-import path.
     *
     * ShareReceiverActivity is reachable from the system share sheet at any
     * time, including in a process whose [onCreate] early-returned under
     * safe-mode. Reading the `providerRepository` lateinit there would throw
     * UninitializedPropertyAccessException from a dialog callback and crash the
     * app — writing another crash log and feeding the very burst detector that
     * put the process in safe-mode. Returning null instead lets the caller show
     * "import failed", which it already does for the missing-Application case.
     */
    val providerRepositoryOrNull: ProviderRepository?
        get() = if (subsystemsInitialized) providerRepository else null

    /**
     * [T-android-safemode-lateinit-crash-147] True when the app-layer
     * dependencies are usable. Prefer this over
     * `CrashFrequencyDetector.isSafeMode()`, which flips back to false the
     * moment the user dismisses the crash dialog while the repositories stay
     * unassigned forever (that mismatch was the b72dc591 crash loop).
     */
    fun subsystemsReady(): Boolean = subsystemsInitialized

    lateinit var database: AppDatabase
        private set
    lateinit var chatRepository: ChatRepository
        private set
    lateinit var providerRepository: ProviderRepository
        private set
    lateinit var envVarRepository: EnvVarRepository
        private set
    lateinit var skillRepository: SkillRepository
        private set
    lateinit var mcpRepository: MCPRepository
        private set
    lateinit var memoryRepository: MemoryRepository
        private set
    lateinit var webAppShortcutRepository: WebAppShortcutRepository
        private set
    lateinit var backgroundSettingsRepository: BackgroundSettingsRepository
        private set
    lateinit var backgroundTaskNotifier: BackgroundTaskNotifier
        private set
    lateinit var mountedFoldersStore: MountedFoldersStore
        private set

    /**
     * T180-bg-notif: foreground-Activity counter, mutated by the
     * ActivityLifecycleCallbacks registered in [onCreate]. Read by
     * [BackgroundTaskNotifier] to decide whether to suppress completion
     * notifications (no notification while the user is already looking
     * at the app).
     */
    @Volatile
    private var foregroundActivityCount: Int = 0

    fun isAppForeground(): Boolean = foregroundActivityCount > 0

    /**
     * [UI-261023-07] A turn that ended with a reply marks its chat unread
     * (SessionUnreadStore), as iOS endBackgroundProcessing does. Not for a
     * paused turn (it has its own badge), not for a sub agent's chat (its
     * result goes into the parent), and not while the chat still has sub
     * agents working: the parent's turn that collects the last of them ends
     * here again and marks it then, so a fan-out raises the dot once.
     */
    private fun markUnreadOnCompletion(sessionId: String, outcome: com.openminis.app.notification.BackgroundTurnOutcome) {
        if (outcome == com.openminis.app.notification.BackgroundTurnOutcome.INTERRUPTED) return
        if (com.openminis.app.service.SessionUnreadStore.isViewing(sessionId)) return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val session = runCatching { chatRepository.getSession(sessionId) }.getOrNull() ?: return@launch
            if (session.isChild) return@launch
            if (com.openminis.app.agent.jobs.AgentJobRegistry.hasAgentWork(sessionId)) return@launch
            com.openminis.app.service.SessionUnreadStore.markUnread(sessionId)
        }
    }

    /**
     * T-bg-overlay phase 2: live "is the app foreground?" stream so the
     * AgentForegroundService can react to background ↔ foreground
     * transitions and toggle the floating tool-status overlay. Same
     * source as [isAppForeground] (started/stopped balanced count) —
     * just exposed as a StateFlow for collectors.
     */
    // Initial true: prevents overlay flash before first Activity onStart emits foreground=true
    // (T-overlay-startup-flash). ActivityLifecycleCallbacks below will flip to the real value
    // on the next lifecycle tick.
    private val _isAppForegroundFlow = kotlinx.coroutines.flow.MutableStateFlow(true)
    val isAppForegroundFlow: kotlinx.coroutines.flow.StateFlow<Boolean>
        get() = _isAppForegroundFlow

    /**
     * App-wide network monitor. Mirrors iOS NetworkMonitor.shared — observes
     * connectivity transitions, evicts shared OkHttp connection pools, and
     * refreshes the sandbox's /etc/resolv.conf when DNS servers change.
     */
    val networkMonitor: NetworkMonitor = NetworkMonitor()

    /**
     * Application-scoped BrowserTabPool for shell-invoked `minis-browser-use`.
     * Separate from the per-ChatViewModel pool so browser state driven from
     * within an ish shell doesn't collide with the agent's own tabs.
     */
    val sharedBrowserTabPool: BrowserTabPool by lazy {
        BrowserTabPool(this).also { it.setSession("minis-browser-use") }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // T283: install ACRA before any app-level singleton runs so a crash
        // anywhere from onCreate forward is captured. CrashFileSender
        // (registered via META-INF/services/org.acra.sender.ReportSenderFactory)
        // writes filesDir/logs/crash-<stamp>.log — same dir + .log extension
        // that AppLogger.listLogFiles already filters for, so reports surface
        // in LogManagementScreen with no extra UI.
        ACRA.init(
            this,
            CoreConfigurationBuilder()
                .withBuildConfigClass(BuildConfig::class.java)
                .withReportFormat(StringFormat.JSON)
                .withLogcatArguments(listOf("-t", "200", "-v", "time"))
                .withReportContent(
                    ReportField.APP_VERSION_NAME,
                    ReportField.APP_VERSION_CODE,
                    ReportField.ANDROID_VERSION,
                    ReportField.BUILD,
                    ReportField.PHONE_MODEL,
                    ReportField.BRAND,
                    ReportField.STACK_TRACE,
                    ReportField.LOGCAT,
                ),
        )
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // [T-oauth-wait-fgs] Before anything can start an OAuth callback server:
        // gives it a context to keep the process out of the freezer with.
        com.openminis.app.service.OAuthWaitKeepAlive.install(this)
        // [T-android-tls-trust-error] Localized text for a rejected certificate;
        // LLMError has no Context of its own.
        com.openminis.app.data.model.CertificateErrorText.resolver = { kind, host ->
            getString(
                when (kind) {
                    com.openminis.app.provider.TlsFailure.Kind.UNTRUSTED -> R.string.error_tls_untrusted
                    com.openminis.app.provider.TlsFailure.Kind.EXPIRED_OR_CLOCK -> R.string.error_tls_expired_or_clock
                    com.openminis.app.provider.TlsFailure.Kind.HOSTNAME_MISMATCH -> R.string.error_tls_hostname_mismatch
                },
                host,
            )
        }
        // [T-android-content-capture-off] Opt every Compose window out of
        // Android content capture, before any of them exists.
        //
        // With a content-capture service active (Pixel's Android System
        // Intelligence enables one), Compose re-walks the whole semantics tree
        // after UI changes to report screen content to it. Streaming replies
        // change the UI continuously, and a Pixel 6 perf-build profile of a
        // task put that walk (AndroidContentCaptureManager
        // .contentCaptureChangeChecker) at 10.45% of all app CPU — about a
        // quarter of the main thread, more than the frame work itself.
        //
        // Minis's own UI is unaffected: rendering, accessibility (a separate
        // path), autofill, IME and in-app selection all stay the same. What is
        // lost is system features that read app content through content
        // capture (e.g. text selection in Recents, some screen-content
        // suggestions), which also means chat text is no longer reported to
        // that service.
        //
        // Set once, here, rather than paused while tasks run: in Compose 1.9.1
        // a change check that finds the switch off returns WITHOUT clearing
        // its pending flag, so nothing schedules another check even after the
        // switch is turned back on. Only a switch that never flips is safe.
        androidx.compose.ui.contentcapture.ContentCaptureManager.isEnabled = false
        // [T-tools-granular-switches] Carry a pre-split delegation choice onto
        // the per-tool key, once, before anything reads it. Mirrors iOS
        // MinisApp.swift's AgentToolSwitch.migrateLegacyIfNeeded().
        com.openminis.app.tools.AgentToolSwitch.migrateLegacyIfNeeded(this)

        // T287-followup: ACRA spawns a separate reporter process named
        // "<package>:acra" (declared by the library's manifest) to send
        // the crash report after the main process dies. Application
        // subclasses run in EVERY process of the package, so without
        // this early-return the :acra process would also try to bind
        // the abstract socket / boot the database / register offload
        // handlers — racing the next main-process spawn for resources
        // it doesn't need. Symptom: main process gets EADDRINUSE on
        // LocalServerSocket and stays in a permanent restart loop on
        // the splash screen. Skip everything except ACRA.init (already
        // done in attachBaseContext, which is what makes the :acra
        // process do its job).
        if (ACRA.isACRASenderServiceProcess()) {
            Log.i("MinisApp", "skipping app init in :acra reporter process")
            return
        }

        // T-android-safemode-lateinit-crash: hand AppLogger a Context before
        // any early-return below can skip AppLogger.init(). This costs
        // nothing (no I/O, no prefs, no capture) and is what lets the in-app
        // log/crash list still find filesDir/logs on a safe-mode launch —
        // the exact launch where the user is trying to read the crash files.
        AppLogger.primeContext(this)

        // [T-codex-fast-mode] Capture the app context + warm the Fast Mode
        // flag cache so the provider layer (no Context) can read it at
        // request-build time — including offload / title-gen calls that
        // never pass through a ViewModel.
        com.openminis.app.data.FastModePrefs.prime(this)

        // Warm the auto-compact flag the same way: the pre-send context check
        // and the in-chat one-tap opt-in both read it from places that have no
        // Activity context.
        com.openminis.app.data.AutoCompactPrefs.prime(this)

        // T283: install NDK signal handler for native crashes (SIGSEGV/
        // SIGABRT/SIGBUS/SIGFPE/SIGILL/SIGSYS). Writes a one-shot text
        // report to filesDir/logs/native-crash-<stamp>.log before re-raising
        // the signal so the system tombstone is also generated. Runs
        // before any other native lib (proot, pty_bridge, …) is dlopen'd
        // by the rest of onCreate so the handler is in place when those
        // libs first execute.
        try {
            com.openminis.app.crash.NativeCrashHandler.install(
                java.io.File(filesDir, "logs"),
            )
        } catch (t: Throwable) {
            Log.w("MinisApp", "NativeCrashHandler install failed: ${t.message}")
        }

        // [T-android-alarm-reschedule-on-restart] Re-register scheduled-task
        // alarms on every process start.
        //
        // AlarmManager drops an app's pending alarms whenever the app is
        // force-stopped — which includes an app UPDATE, and the aggressive
        // "cleanup" some OEM launchers apply. Neither sends BOOT_COMPLETED, so
        // the receiver's boot branch never ran and the user's scheduled tasks
        // stayed dead until the next reboot. The MY_PACKAGE_REPLACED filter
        // added alongside this covers the update case promptly; this covers
        // everything else, at the cost of one cheap pass per launch.
        //
        // Safe to run unconditionally: registerAlarm() reuses one PendingIntent
        // per task id (requestCode = taskId.hashCode(), FLAG_UPDATE_CURRENT), so
        // re-registering REPLACES rather than duplicates. No debounce needed
        // even when the broadcast and this both fire during an update.
        //
        // On Dispatchers.IO, matching every other init in this method: it reads
        // the task store off disk and makes one binder call per task, and cold
        // start is not the place for either.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                com.openminis.app.scheduled.ScheduledTaskManager(this@MinisApp).rescheduleAll()
            }.onFailure {
                Log.w("MinisApp", "startup rescheduleAll failed: ${it.message}")
            }
        }

        // T-android-fgs-timeout-crash: chain an UncaughtExceptionHandler
        // ahead of ACRA's so we can intercept
        // android.app.RemoteServiceException$ForegroundServiceDidNotStopInTimeException
        // specifically. The mediaPlayback FGS type change removes the
        // dataSync 6h cap that was tripping this, but this handler keeps
        // the user from seeing a raw process-death if a future Android
        // version adds a new cap to mediaPlayback too. We can't actually
        // survive this exception (it's thrown on the main looper after
        // SystemServer has already decided to kill us) but we CAN:
        //  - stop the foreground service explicitly so the notification
        //    drops cleanly instead of lingering as a zombie row
        //  - delegate to ACRA so the crash log still hits disk
        try {
            val priorHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val isFgsTimeout = throwable.javaClass.name.endsWith(
                        "RemoteServiceException\$ForegroundServiceDidNotStopInTimeException",
                    ) || (throwable.message?.contains("foreground service of type") == true &&
                        throwable.message?.contains("did not stop within its timeout") == true)
                    if (isFgsTimeout) {
                        Log.w(
                            "MinisApp",
                            "FGS timeout caught; stopping service before deferring to ACRA: ${throwable.message}",
                        )
                        // Stop the service so the system tears the
                        // sticky binding down cleanly instead of
                        // re-spawning into the same trap.
                        runCatching {
                            val intent = Intent(this, com.openminis.app.service.AgentForegroundService::class.java)
                            stopService(intent)
                        }
                    }
                } catch (t: Throwable) {
                    Log.w("MinisApp", "FGS-timeout handler internal failure: ${t.message}")
                }
                // Always defer to the prior handler so ACRA's
                // dump-and-relaunch flow runs intact.
                priorHandler?.uncaughtException(thread, throwable)
            }
        } catch (t: Throwable) {
            Log.w("MinisApp", "install FGS-timeout handler failed: ${t.message}")
        }

        // T-android-crash-freq-share: local fallback for Crashlytics (#458).
        // Scan filesDir/logs/ for crash-*.log + native-crash-*.log files
        // touched in the last hour; if THRESHOLD+ are present, stash the
        // list so MainActivity.onCreate can prompt to share them.
        com.openminis.app.crash.CrashFrequencyDetector.checkAtLaunch(this)

        // [OpenMinis#363] Recover the PREVIOUS process death from the system.
        // A native SIGABRT kills us outright, so the only full account of it
        // is debuggerd's tombstone — which the app cannot read from
        // /data/tombstones/ and the user cannot fetch without adb.
        // ApplicationExitInfo hands the same content back through a channel
        // we ARE allowed to read, including the abort message and the memory
        // map that turns a raw PC into a library name.
        //
        // Off the main thread: it does file I/O and must not sit on startup.
        // Deliberately AFTER checkAtLaunch, which only stats existing files —
        // safe-mode's decision is about this launch, not the previous death,
        // and running before it would delay that decision for no gain.
        Thread {
            com.openminis.app.crash.ExitInfoCollector.collect(this)
        }.apply { isDaemon = true; name = "exit-info-collect" }.start()

        // Hard short-circuit: when checkAtLaunch flips safe-mode ON, skip
        // every heavy subsystem (DB, repositories, offload server, PRoot
        // bind mounts, network monitor, …). The only thing MainActivity
        // will do is pop the share-or-dismiss dialog and finish. Without
        // this guard, anything from `chatRepository = ChatRepository(...)`
        // onward is a potential re-crash trigger on a loop — the whole
        // point of safe-mode is to stop the bleeding before another
        // segfault rewrites the log files.
        if (com.openminis.app.crash.CrashFrequencyDetector.isSafeMode()) {
            Log.w("MinisApp", "safe-mode ON — skipping app subsystem init")
            // [P0-4] 安全模式仍是同步早期返回（契约不变），只是把状态也
            // 置为 FAILED，让 MainActivity 不用猜：PENDING=还在等，
            // FAILED=本进程永远好不了，走 crash 分享对话框。
            _initState.value = InitState.FAILED
            return
        }

        // Initialize the daily-rotating file logger first. When the user has
        // logging enabled in Settings, this also kicks off stdout/stderr
        // capture so subsequent println / Throwable.printStackTrace lines from
        // the rest of onCreate land in today's log file. Mirrors iOS
        // `LoggingManager.startIfEnabled()` (called from MinisApp.swift:143).
        AppLogger.init(this)

        // Bug 2 (MIUI silent kill) diagnostic: write a launch-cycle beacon
        // so a subsequent launch can observe whether the previous run
        // exited cleanly (onTerminate hit) or was force-killed by LMK /
        // MIUI's aggressive background cleaner. Read on next launch by
        // [com.openminis.app.diagnostics.LaunchCycleBeacon].
        // [batch2-coldstart] Off the main thread: recordLaunch reads the
        // tail of the beacon file + appends, i.e. file IO on the launch path.
        // The beacon is only ever read on the NEXT launch, so deferring the
        // write by milliseconds costs nothing.
        Thread {
            try {
                com.openminis.app.diagnostics.LaunchCycleBeacon.recordLaunch(this)
            } catch (t: Throwable) {
                Log.w("MinisApp", "LaunchCycleBeacon.recordLaunch failed: ${t.message}")
            }
        }.apply { isDaemon = true; name = "launch-beacon-write" }.start()

        // Start the main-thread hang watchdog before the heavier subsystems
        // (DB / repositories / iSH bring-up) get going so it can observe any
        // stall in onCreate itself. Posts heartbeats at 3s cadence; if the
        // main thread fails to land one for 9s (3 missed beats), the detector
        // dumps the main stack to filesDir/logs/stall-<date>.log and bumps a persisted
        // counter. AppNavigation reads that counter on cold start to
        // override the launch destination to home after 3 hangs in a row,
        // so a user trapped opening a session that hangs the UI gets
        // unstuck on the next launch.
        com.openminis.app.diagnostics.HangDetector.start(this)
        // [T-android-jankdiag] Frame / main-thread / streaming / device diagnostics.
        com.openminis.app.diagnostics.JankDiag.start(this)

        // [T-android-safemode-lateinit-crash-147] Structural backstop for the
        // whole repository block.
        //
        // The individual guards below (and inside SkillRepository) close the
        // known holes, but the failure MODE is what makes this dangerous: any
        // throw between the first assignment and `subsystemsInitialized = true`
        // leaves the Application permanently half-built. onCreate never re-runs,
        // so every later launch crashes reading an unassigned lateinit, each
        // crash re-trips the crash-burst detector, and the user is locked out
        // until they reinstall — exactly GH#147.
        //
        // Rethrowing here would keep that loop. Instead: log loudly, leave
        // subsystemsInitialized false, and let MainActivity's existing guard
        // show the crash-share dialog. The app still cannot do real work this
        // launch, but it FAILS VISIBLY AND RECOVERABLY instead of dying on the
        // first Compose frame forever.
        // [T-android-downgrade-compat] Probe the on-disk schema version BEFORE
        // Room opens the file. If the database was written by a newer build and
        // no downgrade migration covers the jump, Room would throw at first
        // access and the app could never start. Deciding here — while the file
        // is still untouched, read only via SQLiteDatabase.OPEN_READONLY — lets
        // the UI show recoverable guidance instead of dying, and guarantees
        // nothing has migrated or dropped a table by the time we choose.
        dbVersionDecision = DatabaseVersionGuard.evaluate(this)

        // [P0-4 完整异步初始化] 核心仓库构造改到 IO 协程：ProviderRepository
        // 的加密 prefs、MCP 的 servers.json、SkillRepository 的守卫构造、
        // EnvVarRepository 的 EncryptedValueStore 都不再占主线程。onCreate
        // 在这里之后立即返回，MainActivity 在 PENDING 期间显示加载态，
        // 等 CORE_READY 再放行。注意：launch 的接收者是 CoroutineScope，
        // 所以块里原来的裸 `this` 都要写成 `this@MinisApp`（下面已改）；
        // 裸属性访问（filesDir / chatRepository）仍解析到 MinisApp，不受影响。
        // 安全模式 / 新版 DB 的早期返回仍在主线程同步发生（见上），不受影响。
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        try {
        // Guard INSIDE the try, so a newer-schema database takes the very same
        // degraded-mode path the existing init-failure handling already
        // provides (subsystemsInitialized stays false and MainActivity shows a
        // recoverable screen) instead of returning early from onCreate — which
        // would also skip SoulStore, ConfigRegistry, RootfsManager and the rest
        // of startup that has nothing to do with the chat database.
        if (dbVersionDecision == DatabaseVersionGuard.Decision.SHOW_NEWER_DB_GUIDANCE) {
            error(
                "on-disk chat schema is newer than this build " +
                    "(code=${DatabaseVersionGuard.CODE_DB_VERSION}); refusing to open it. " +
                    "The database file is left completely untouched — upgrading restores everything."
            )
        }
        database = AppDatabase.getInstance(this@MinisApp)
        // [P0-2] Room 首次打开（含迁移）在 IO 线程暖机，不挡主线程。
        // 只暖机、不设障：getInstance 本身不打开文件，真正的开销在
        // 第一次访问；这里先打开一次，后面主线程的第一次查询就直接
        // 走已打开的库。调用方来得更早也没关系——Room 的 openHelper
        // 是同步的，先到的查询等暖机开完再进，不会崩、不会读到一半
        // 的库。失败也不致命（下次查询会再开一次），只记日志。
        // 注意：必须在 DatabaseVersionGuard.evaluate 之后（上面已做），
        // 否则新版 schema 的库会在这里先被打开。
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { database.openHelper.writableDatabase }.onFailure {
                Log.w("MinisApp", "Room warm-up failed (first query will open it): ${it.message}")
            }
        }
        chatRepository = ChatRepository(database.chatDao())
        // [T-p2-agent-series] How a background agent's completion reaches its
        // parent: submit the <agent_callback> as a PROGRAMMATIC prompt on the
        // parent's ViewModel (queued behind a running loop, never interrupting).
        // [T-subagent-termination] Sub agent termination records live in filesDir
        // so `minis-sessions-cli status` can read them after a restart.
        com.openminis.app.agent.jobs.SubAgentTerminationStore.install(filesDir)
        com.openminis.app.agent.jobs.AgentJobRegistry.followUpDispatcher = { parentId, text, jobId ->
            // [T-agent-port-round2] HeadlessChatRunner.prompt (not a bare
            // submitPrompt): it waits up to 5 s for the parent's provider to
            // resolve when the VM is freshly created (a scheduled child firing
            // while the parent chat is not open), and reports a real outcome.
            // A parent that no longer exists gets nothing — submitting would
            // re-create rows for a deleted session.
            // [T-subagent-termination] Each outcome lands on the child's
            // termination record as its delivery state (no-op for jobs that
            // have none): delivered / queued / failed.
            val terminations = com.openminis.app.agent.jobs.SubAgentTerminationStore.shared
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    if (chatRepository.getSession(parentId) == null) {
                        com.openminis.app.logging.AppLogger.warning("AgentJobRegistry", "followUp ${jobId.take(8)} dropped — parent ${parentId.take(8)} no longer exists")
                        terminations.setDeliveryForJob(jobId, com.openminis.app.agent.jobs.SubAgentTermination.Delivery.FAILED, "parent session no longer exists")
                        return@launch
                    }
                    val r = com.openminis.app.debug.HeadlessChatRunner.prompt(
                        context = this@MinisApp, sessionId = parentId, text = text,
                        attachments = emptyList(), thinkingLevel = null, wait = false, timeoutMs = 0L,
                    )
                    com.openminis.app.logging.AppLogger.info("AgentJobRegistry", "followUp ${jobId.take(8)} → parent ${parentId.take(8)} outcome=${r.status}")
                    when (r.status) {
                        "Running" -> terminations.setDeliveryForJob(jobId, com.openminis.app.agent.jobs.SubAgentTermination.Delivery.DELIVERED)
                        "Queued" -> terminations.setDeliveryForJob(jobId, com.openminis.app.agent.jobs.SubAgentTermination.Delivery.QUEUED, "waiting behind the parent's running turn")
                        else -> terminations.setDeliveryForJob(jobId, com.openminis.app.agent.jobs.SubAgentTermination.Delivery.FAILED, listOfNotNull(r.status, r.responseText).joinToString(": "))
                    }
                }.onFailure {
                    com.openminis.app.logging.AppLogger.warning("AgentJobRegistry", "followUp ${jobId.take(8)} failed: ${it.message}")
                    terminations.setDeliveryForJob(jobId, com.openminis.app.agent.jobs.SubAgentTermination.Delivery.FAILED, it.message ?: "delivery threw")
                }
            }
        }
        com.openminis.app.agent.jobs.AgentCallbackLabels.install(this@MinisApp)
        providerRepository = ProviderRepository(this@MinisApp)
        // [T-provider-quota] Upstream balance / quota cache; refreshes only while
        // the app is in the foreground.
        com.openminis.app.quota.QuotaStore.start(this@MinisApp, providerRepository)
        envVarRepository = EnvVarRepository(this@MinisApp)
        // [T-android-safemode-lateinit-crash-147] SkillRepository parses
        // third-party content (skills imported from external hubs), which
        // makes it the realistic source of a throw in this block. Its own
        // init is now fully guarded, so construction cannot escape here — see
        // the comment there for why an exception at this point permanently
        // breaks the Application and produces the GH#147 crash loop.
        skillRepository = SkillRepository(this@MinisApp)
        // [P0-2] 技能初始扫描改到 IO 暖机（见 SkillRepository.warmUpAsync）：
        // 构造本身不再同步读库 + 解析 SKILL.md，首屏不再等它。
        skillRepository.warmUpAsync()
        // [T-android-skill-scan-parity] Mirrors iOS reloading SkillStore on
        // scenePhase .active: pick up skills changed while the app was away.
        // Background and signature-gated, so a no-op resume costs one listing.
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : androidx.lifecycle.DefaultLifecycleObserver {
                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                    if (::skillRepository.isInitialized) skillRepository.requestReload("foreground")
                }
            }
        )
        mcpRepository = MCPRepository(this@MinisApp)
        memoryRepository = MemoryRepository(java.io.File(filesDir, "minis-global/memory"))
        webAppShortcutRepository = WebAppShortcutRepository(database.webAppShortcutDao())

        // T-android-safemode-lateinit-crash: every repository the UI layer
        // reads is now assigned, so MainActivity may safely compose. Set
        // here rather than at the end of onCreate: the remaining work
        // (sandbox, offload handlers, receivers) is all independently
        // guarded and none of it is required by AppNavigation's
        // constructor arguments. Setting it early keeps a failure in a
        // late, non-UI subsystem from permanently locking the user out
        // of an app whose UI dependencies are in fact ready.
        subsystemsInitialized = true
        // [T-update-channels] Automatic update checks on each return to the
        // foreground, throttled (24 h stable / 6 h beta); off on store builds.
        runCatching { com.openminis.app.data.UpdateAutoChecker.install(this@MinisApp) }
            .onFailure { Log.w("MinisApp", "update auto-check install failed: ${it.message}") }
        } catch (t: Throwable) {
            // subsystemsInitialized stays false — MainActivity will show the
            // crash-share dialog rather than composing against unassigned
            // repositories. Do NOT rethrow: that is what turns a one-off init
            // failure into an unrecoverable launch loop.
            Log.e("MinisApp", "subsystem init failed — app will start in degraded mode", t)
            _initState.value = InitState.FAILED
            return@launch
        }
        // 核心仓库全部就绪：先放行 UI（MainActivity 收到 CORE_READY 后
        // 进主界面），再在同一条 IO 协程里跑第二阶段收尾；主线程
        // 不再等它。失败也只记日志、不抛：phase-2 是 best-effort，
        // 任何一步失败都不应把已经能用的 UI 拖死。
        _initState.value = InitState.CORE_READY
        runPhase2Init()
        _initState.value = InitState.FULLY_READY
        }

        // [T-soul-md] Seed SOUL.md with the default content on first launch
        // so the Soul settings page and chat bubble identity have a real
        // file to read. Safe no-op on subsequent launches — never
        // overwrites existing user edits. Cache refresh primes the
        // synchronous metadata read-path (chat header / system prompt).
        // [P0-2] 创建 + 读取解析改到 IO 暖机：cachedMetadata 是带
        // DEFAULT 的 StateFlow，暖机没到之前读到的是默认值，到了就
        // 更新；系统提示词在用户发消息时才组装，那时暖机早已完成。
        // 失败不致命（下次 load() 会再读）。
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                com.openminis.app.agent.SoulStore.ensureExists(this@MinisApp)
                com.openminis.app.agent.SoulStore.refreshCache(this@MinisApp)
            }.onFailure {
                Log.w("MinisApp", "SoulStore warm-up failed: ${it.message}")
            }
        }

        // T-config: minis-config CLI surface — registry / audit log /
        // master-switch store. Initialized eagerly here so
        // ConfigRegistry.get() is safe from any thread for the rest of
        // the process. Mirrors iOS ConfigRegistry.shared.registerBuiltinsIfNeeded().
        com.openminis.app.config.MinisConfigPermissionStore.init(this)
        com.openminis.app.config.audit.ConfigAuditLog.init(this)

        // Initialize models.dev registry (loads from bundled asset, refreshes in background)
        ModelsDevApi.init(this)

        // [T-android-model-sort-anr] Build the model-release ranking index off
        // the main thread, before anything asks for a sorted model list.
        //
        // `ModelReleaseIndex.rank()` builds its tables lazily on first call, and
        // that build reads + parses the whole models.dev catalog (4.5 MB / 7561
        // models on a real device). The first caller pays for it synchronously,
        // and the first caller is normally `ChatViewModel.init` ->
        // `applyNewChatDefaultModel`, i.e. the main thread while opening a chat.
        // On a Pixel 4a under memory pressure that blew the 5s input-dispatch
        // deadline and ANR'd the app.
        //
        // MUST come after ModelsDevApi.init(this): the index reads the catalog
        // through ModelsDevApi, whose disk and bundled loaders both return null
        // until they have a Context. Warming before that produced an EMPTY index
        // (`full=0 tail=0`) that then stayed cached, silently unranking every
        // model list — a worse bug than the one being fixed. Verified on device.
        //
        // Warming it here means the index is almost always already built by the
        // time a chat opens. It is only a warm-up, not a barrier: `ensureIndex`
        // is @Synchronized and idempotent, so a caller that arrives first still
        // gets a correct (merely slower) answer, and one that arrives during the
        // build simply waits for it. Failure is non-fatal — an unbuilt index
        // means models fall back to their unranked order, never a crash.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { com.openminis.app.provider.ModelReleaseIndex.warmUp() }
                .onFailure {
                    com.openminis.app.logging.AppLogger.warning(
                        "MinisApp", "release-index warm-up failed: ${it.message}"
                    )
                }
        }


        // Initialize sandbox singletons (does not trigger extraction)
        RootfsManager.getInstance(this)
        ExecutionCoordinator.init(this)

        // Privacy Mode store + redactor wiring. Mirrors iOS
        // EnvVarPrivacyStore.init / EnvVarRedactor static handoff.
        com.openminis.app.data.EnvVarPrivacyStore.init(this)

        // Start network monitoring — mirrors iOS NetworkMonitor.shared.start().
        // The monitor writes /etc/resolv.conf immediately and on every
        // ConnectivityManager callback so shells inside the sandbox see fresh
        // DNS servers after Wi-Fi ↔ cellular swaps or VPN toggles.
        // [WeakNetworkQueue] 网络状态同步进离线队列：断网时 ChatViewModel
        // 把消息排队，不断网时照常发送。
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            networkMonitor.status.collect { status ->
                com.openminis.app.provider.WeakNetworkQueue.setOnline(
                    status == com.openminis.app.network.NetworkMonitor.NetworkStatus.CONNECTED,
                )
            }
        }
        // [008 新路] 插件宿主初始化（IO 线程：要落盘 3 个示例插件的脚本）。
        // 注册内置示例插件并解析 tools.json，之后 PluginHost.toAgentToolDefinitions()
        // 才能在每次请求时现算出已启用插件的可见工具。失败不阻塞启动——
        // 没初始化时只是没有插件工具，原生 + 005 工具照常可用。
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { com.openminis.app.plugin.PluginHost.init(this@MinisApp) }
                .onFailure {
                    com.openminis.app.logging.AppLogger.warning(
                        "MinisApp", "plugin host init failed: ${it.message}"
                    )
                }
        }

        // [H3] MCP 令牌宿主代理（IO 线程）：127.0.0.1:54547，只发 access_token。
        // 失败不阻塞启动——代理没起来时沙箱里的 MCP OAuth 调用报 AUTH_REQUIRED
        // （失败关闭），不回退到明文桥接文件。
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { com.openminis.app.mcp.oauth.McpTokenBroker.start(this@MinisApp) }
                .onFailure {
                    com.openminis.app.logging.AppLogger.warning(
                        "MinisApp", "mcp token broker failed to start: ${it.message}"
                    )
                }
        }

        // [T-net-android-phase2] Settings > Network (Tailscale + proxies). Does
        // nothing - no Go call, no listener - unless the user turned it on;
        // on each return to the foreground, and every 30 s while in front, a
        // published local entry is checked and restarted if it died (clients
        // go direct meanwhile), and the Tailscale status is refreshed.
        com.openminis.app.network.NetworkHub.init(this)
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : androidx.lifecycle.DefaultLifecycleObserver {
                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                    com.openminis.app.network.NetworkHub.onForeground()
                }

                override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                    com.openminis.app.network.NetworkHub.onBackground()
                }
            }
        )

        // Register global /var/minis/{memory,skills,shared} bind mounts up-front
        // so direct file I/O tools (file_read) resolve these paths even before
        // PRoot has booted or any shell has started.
        PRootKernel.registerGlobalBindMounts(this)

        // Register native_offload handlers and start the server eagerly —
        // the server only needs the rootfs tmp directory, which can be
        // materialized lazily. Starting here means the abstract socket is
        // reachable even before any shell session is launched.
        NativeOffloadServer.register("android-alarm", AlarmOffloadHandler(this))
        NativeOffloadServer.register("android-calendar", CalendarOffloadHandler(this))
        NativeOffloadServer.register("android-clipboard", ClipboardOffloadHandler(this))
        NativeOffloadServer.register("android-contacts", ContactsOffloadHandler(this))
        NativeOffloadServer.register("android-device", DeviceOffloadHandler(this))
        NativeOffloadServer.register("android-location", LocationOffloadHandler(this))
        NativeOffloadServer.register("android-notification", NotificationOffloadHandler(this))
        NativeOffloadServer.register("android-open", OpenOffloadHandler(this))
        NativeOffloadServer.register("android-photos", PhotosOffloadHandler(this))
        NativeOffloadServer.register("android-player", PlayerOffloadHandler())
        NativeOffloadServer.register("android-speak", SpeakOffloadHandler(this))
        NativeOffloadServer.register("android-speech", SpeechOffloadHandler(this))
        NativeOffloadServer.register("android-weather", WeatherOffloadHandler(this))
        // T323: UI-layer automation backed by MinisAccessibilityService.
        NativeOffloadServer.register("android-a11y-cli", AccessibilityOffloadHandler(this))
        // T-config: minis-config — agent-facing settings management
        // (read/write registered ConfigFields with audit + revert).
        // Mirrors iOS `config_offload_register()` in ISHKernel.m.
        NativeOffloadServer.register(
            "minis-config",
            com.openminis.app.sandbox.offload.ConfigOffloadHandler(),
        )
        NativeOffloadServer.register("minis-browser-use", BrowserUseOffloadHandler(this))
        // [T-android-scheduled-tasks-full] minis-scheduled — create/list/run
        // timed AI tasks (new chat / follow-up / re-run), mirroring the in-app
        // Scheduled Tasks editor and the iOS Shortcuts intent set.
        NativeOffloadServer.register(
            "minis-scheduled",
            com.openminis.app.sandbox.offload.ScheduledTaskOffloadHandler(this),
        )
        // T322: android-shizuku-cli — privileged Android control via Shizuku.
        // The handler short-circuits with a typed error envelope when the
        // user hasn't installed / started / authorized Shizuku, so we
        // can register unconditionally; ShizukuManager.init below wires
        // up the binder lifecycle listeners + StateFlow.
        NativeOffloadServer.register("android-shizuku-cli", ShizukuOffloadHandler(this))
        com.openminis.app.offload.ShizukuManager.init(this)

        // T-android-minis-debug-cli: shell-side CLI wrapper around the in-app
        // DebugServer (127.0.0.1:5321) JSON-RPC. DEBUG-only — Release builds
        // ship neither the DebugServer nor this handler, so the
        // `/usr/local/bin/minis-debug` stub is also absent (PRootKernel.
        // installHandlerStubs enumerates currently-registered handlers).
        if (BuildConfig.DEV_TOOLS) {
            NativeOffloadServer.register(
                "minis-debug",
                com.openminis.app.sandbox.offload.DebugOffloadHandler(this),
            )
        }

        // [T-native-offload-bind] start() no longer throws when the socket name
        // is taken - it degrades and retries in the background. The guard is
        // defence in depth: native offload is optional, so nothing it does may
        // fail Application.onCreate (that is what made a held socket name an
        // endless crash loop: "Unable to create application").
        try {
            NativeOffloadServer.start(RootfsManager.getInstance(this).rootfsDir)
        } catch (t: Throwable) {
            Log.e("MinisApp", "native offload server failed to start; continuing without it", t)
        }

        // Initialize session activity tracker for foreground service management
        SessionActivityTracker.init(this)

        // [T-android-user-ask-notify] A user_ask question asked while the app is
        // away is posted as a notification, answerable from it (iOS parity).
        com.openminis.app.notification.UserAskNotifier.install(this)

        // Track foreground state via ActivityLifecycleCallbacks. Counting
        // started/stopped balances out around configuration changes (the
        // Activity is briefly destroyed-then-created, so the count would
        // momentarily drop to zero if we used onResume/onPause). Started/
        // stopped is more conservative — counts non-zero while the
        // Activity is even partially visible.
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                val wasBackgrounded = foregroundActivityCount == 0
                foregroundActivityCount++
                if (wasBackgrounded) _isAppForegroundFlow.value = true
                // T298: as soon as the app transitions background → foreground,
                // clear any task-completed notifications still in the tray.
                // The user is back in front of the app — there's no point
                // making them swipe away a "task completed" entry for the
                // result they're about to look at directly.
                if (wasBackgrounded && ::backgroundTaskNotifier.isInitialized) {
                    backgroundTaskNotifier.cancelAllCompletedNotifications()
                }
                // [T-fgs-start-not-allowed-guard] A foreground-service start the
                // system refused in the background is retried now.
                if (wasBackgrounded) SessionActivityTracker.onAppForegrounded()
                // [T-android-session-paused-badge-hardkill] On foreground,
                // reconcile PAUSED badges from the DB tail (authoritative
                // interrupted-state) instead of the old heuristic that marked
                // every STILL-ACTIVE session paused. That heuristic was wrong:
                // a session still in activeSessions after backgrounding kept
                // RUNNING (keep-alive) — it is executing, not paused — which
                // surfaced a ⏸ badge on a live, spinning session. The DB tail
                // only looks "interrupted" for a session whose loop is actually
                // stranded; we additionally exclude currently-active sessions so
                // a mid-loop running session is never flagged.
                if (wasBackgrounded) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        // [P0-4] 核心可能还在 PENDING（例如 ShareReceiverActivity
                        // 先于 MainActivity 被拉起）；未就绪时直接跳过，徽章
                        // 会在主界面进来后由 phase-2 的 reconcile 补上。
                        if (!subsystemsReady()) return@launch
                        val interrupted = runCatching { chatRepository.interruptedSessionIds() }.getOrElse { emptySet() }
                        val active = SessionActivityTracker.activeSessions.value
                        com.openminis.app.service.SessionBadgeStore.reconcileInterruptedSessions(interrupted - active)
                    }
                }
            }
            override fun onActivityResumed(activity: Activity) {
                // T-android-crash-freq-share: if checkAtLaunch flagged a
                // recent burst, show the share-logs dialog on the first
                // Activity that resumes. One-shot — clears the pending
                // list internally so config-change re-resumes don't
                // re-prompt. Safe no-op when nothing is pending.
                com.openminis.app.crash.CrashFrequencyDetector.maybeShowOnActivity(activity)
                // T219-1: re-probe mounted-folder writability on every
                // foreground resume so OS permission revocations (user
                // toggled "Allow access" off in system Files, removable
                // storage unmounted, etc.) propagate into the UI badge
                // and the read-only enforcement gate. Mirrors iOS
                // MountedFoldersManager.refreshAllWritability().
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    // [P0-4] 见上：mountedFoldersStore 在 phase-2 才赋值。
                    if (::mountedFoldersStore.isInitialized) runCatching { mountedFoldersStore.refreshWritability() }
                }
                // [T-android-models-refresh-window] Re-check the model lists on
                // a foreground return. The call is internally gated by a
                // 6-hour rolling window, so this is a cheap no-op on ordinary
                // app switches and only actually fetches when the window has
                // expired while the app sat in the background.
                //
                // This is what closes the reported gap: a provider that turns
                // a model on mid-session (GitHub enabling gpt-6-astra
                // account-wide) used to be invisible until the next calendar
                // day, because launch was the only trigger. iOS hooks the same
                // event (scenePhase -> .active, fe625d5fd).
                // [P0-4] providerRepository 在 phase-2 前未赋值时跳过；
                // 开局那次刷新由 phase-2 补上。
                if (subsystemsReady()) providerRepository.refreshAllModelsIfNeeded(
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
                )
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                foregroundActivityCount = (foregroundActivityCount - 1).coerceAtLeast(0)
                if (foregroundActivityCount == 0) {
                    _isAppForegroundFlow.value = false
                    // [T-android-config-confirm-timeout] The user switched away
                    // while a config-confirm dialog may still be showing — nudge
                    // them so they can come back before the 120s timeout.
                    com.openminis.app.config.confirm.ConfigConfirmationGate.notifyPending()
                }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        // Initialize offload permission manager
        OffloadPermissionManager.init(this)

        // Initialize speech-recognition adapter layer (system + provider engines).
        com.openminis.app.speech.SpeechRecognitionManager.init(this)

        // Refresh model lists once per calendar day (mirrors iOS MinisApp.swift).
        // Runs per-instance in parallel; `autoRefreshModels` skips instances with custom models.

        // Propagate system timezone and HTTP-proxy changes into the sandbox.
        // iOS recomputes TZ for every command (ISHShellExecutor.m:335-353);
        // here we update PRootKernel.customEnvironment and push `export …`
        // into every live shell so interactive sessions pick up the change
        // without a restart.
        val sandboxSystemReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
                when (intent.action) {
                    Intent.ACTION_TIMEZONE_CHANGED -> scope.launch {
                        try {
                            ExecutionCoordinator.broadcastTimezoneChange()
                        } catch (t: Throwable) {
                            Log.w("MinisApp", "broadcastTimezoneChange failed: ${t.message}")
                        }
                    }
                    android.net.Proxy.PROXY_CHANGE_ACTION -> scope.launch {
                        try {
                            ExecutionCoordinator.broadcastProxyChange()
                        } catch (t: Throwable) {
                            Log.w("MinisApp", "broadcastProxyChange failed: ${t.message}")
                        }
                    }
                }
            }
        }
        registerReceiver(
            sandboxSystemReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(android.net.Proxy.PROXY_CHANGE_ACTION)
            },
        )

        // Debug server: only start in debug builds (NEVER in release)
        if (BuildConfig.DEV_TOOLS) {
            try {
                com.openminis.app.debug.DebugServer(this).start()
            } catch (e: Exception) {
                Log.w("MinisApp", "Failed to start debug server: ${e.message}")
            }
        }

        // T268: one-shot migration of pre-T266 internal alarms into the
        // system Clock app. Pre-T266 builds wrote alarms into Minis's own
        // SharedPreferences + AlarmManager; T266 retired that path but old
        // installs still have ghost entries that fire only inside Minis.
        // Replay each future-dated entry through the same SET_ALARM /
        // SET_TIMER intents the new path uses, then clear prefs so the
        // migration runs at most once. Wrapped in runCatching so an
        // unexpected prefs shape never blocks app launch.
        runCatching { migrateGhostAlarms() }
            .onFailure { Log.w("MinisApp", "ghost alarm migration failed: ${it.message}") }
    }

    /**
     * [P0-4 完整异步初始化] 第二阶段收尾，在核心 IO 协程里跑（见 onCreate
     * 里的 launch）：全部是“UI 不需要、但开局几秒内要用”的工作——
     * ConfigRegistry、网络监听、挂载目录、剩余 offload handler、
     * 定时任务/徽章/后台通知、开局模型刷新。原来它们全在 onCreate
     * 主线程同步跑，是冷启动 first frame 之前最后一段可观的阻塞。
     *
     * 只能放在这里（不能留在 onCreate 主线程）的统一原因：它们读
     * 核心 lateinit（chatRepository / providerRepository /
     * envVarRepository / mountedFoldersStore），而那些赋值现在
     * 发生在 IO 协程里；留在主线程读会抛 UninitializedPropertyAccessException。
     *
     * 仍在 onCreate 主线程的尾巴（故意不动）：SoulStore/模型索引/
     * PluginHost 的 IO 暖机（本来就是 launch）、ModelsDevApi.init、
     * RootfsManager/ExecutionCoordinator 的纯 Context 赋值、
     * NativeOffloadServer 的纯 Context handler 注册 + start（注释
     * 明确要求“onCreate 返回前 socket 必须监听”，start 本身只是一
     * 次 bind，不值得为它破这个不变量）、NetworkHub.init、
     * ActivityLifecycleCallbacks 注册、权限/语音 init、广播接收器、
     * DebugServer、migrateGhostAlarms。
     *
     * ConfigRegistry 竞态（已消除）：get() 不再在 init 前直接 throw，
     * 而是等初始化完成，分档等：首次默认等待 10s、之后 5s
     * （见 ConfigRegistry.FIRST_GET_TIMEOUT_MS / GET_TIMEOUT_MS）。
     * init 仍放在本函数第一位，窗口只有几十毫秒；真撞上时调用方
     * 等到的是真数据，而不是静默的旧数据。init 失败时 get() 立即
     * 抛失败原因，不用等满 5s；安全模式下 init 永远不跑，get() 等
     * 满 5s 后抛明确的 “not initialized” 错误——安全模式的
     * offload 入口本来就不会走到这里（见 onCreate 早期返回），
     * 所以那只是兜底。subsystemsInitialized / GH#147 契约不变。
     *
     * 本函数永不抛：外层 try/catch 兜底，单步的 runCatching 让
     * 一步失败不拖垮后面的步骤；失败只是降级（无后台通知 /
     * 无挂载快照 / 模型列表晚刷新），不影响已放行的 UI。
     */
    private fun runPhase2Init() {
        try {
        // ConfigRegistry.init — 放第一位，尽量缩短 ConfigRegistry.get() 还是
        // 未初始化的时间窗（见 runPhase2Init 头注释）。registerInto 本身是
        // 纯内存注册：ConfigBuiltins 的 runBlocking DAO 读都在 ClosureField
        // 的 reader/writer 闭包里（session.thinkingLevel / session.primaryModel），
        // 懒执行，不在注册时跑；放 IO 只是因为 phase-2 本来就在 IO 协程里。
        runCatching {
        val initStartMs = System.currentTimeMillis()
        com.openminis.app.config.ConfigRegistry.init(
            this, providerRepository, envVarRepository, chatRepository,
        )
        // 真机排查 init 耗时：正常几十 ms；若 logcat 里这行到几秒，
        // 说明 registerInto 被拖住（先看有没有新加的 eager DAO 读），
        // 再结合 get() 的 "not initialized …ms" 看调用方等了多久。
        Log.i("MinisApp", "phase-2 ConfigRegistry.init took ${System.currentTimeMillis() - initStartMs}ms")
        }.onFailure { Log.w("MinisApp", "phase-2 ConfigRegistry.init failed: ${it.message}") }

        ExecutionCoordinator.envVarRepository = envVarRepository

        com.openminis.app.data.EnvVarRedactor.envVarRepository = envVarRepository

        // networkMonitor.start 写 /etc/resolv.conf，放 IO。
        runCatching {
        networkMonitor.start(this)
        }.onFailure { Log.w("MinisApp", "phase-2 networkMonitor.start failed: ${it.message}") }

        // MountedFoldersStore 构造 + applyMountedFoldersSnapshot 都是
        // 磁盘 I/O；PRootKernel.boot 会在 rootfs 就绪后再次调用
        // applyMountedFoldersSnapshot，所以这里晚到也无妨。
        runCatching {
        // T219-1: load user-mounted external folders and seed PRoot's
        // bindMounts before the first proot invocation, so the very first
        // `shell_execute` already has `/var/minis/mounts/<name>/` visible.
        // Entries whose SAF tree URI didn't resolve to a real POSIX path
        // (cloud providers, unmounted SD card) are silently skipped by
        // bindMountSpecs.
        mountedFoldersStore = MountedFoldersStore(this)
        // T219-5: hand the singleton to PRootKernel so applyMountedFoldersSnapshot
        // can read the live state, and wire an onChange callback so any UI CRUD
        // (add/remove/rename/toggle) re-applies the snapshot.
        // T277: PersistentShell reuses one PRoot process per chat session for the
        // session's lifetime, so an applyMountedFoldersSnapshot call alone never
        // reaches the live shell — proot's `-b` argv is frozen at spawn time.
        // Kill any live shells so the next execute() rebuilds them with the
        // updated bind set. Mount CRUD is a Settings-screen action; the user
        // is not in chat mid-command, so this restart is safe and user-invisible.
        PRootKernel.mountedFoldersStore = mountedFoldersStore
        mountedFoldersStore.onChange = {
            PRootKernel.applyMountedFoldersSnapshot(this)
            ExecutionCoordinator.stopCurrentCommand()
        }
        // T219-6: route launch-time seeding through applyMountedFoldersSnapshot
        // so it (a) reads the live store consistently and (b) materializes the
        // /var/minis/mounts/<name> placeholder dirs that PRoot's `-b` needs.
        // Note: this runs before PRootKernel.boot, so rootfs may not yet exist —
        // applyMountedFoldersSnapshot tolerates that case (mkdirs fails silently
        // and PRootKernel.boot calls applyMountedFoldersSnapshot again at the
        // end of boot to materialize the targets once rootfs is on disk).
        PRootKernel.applyMountedFoldersSnapshot(this)
        }.onFailure { Log.w("MinisApp", "phase-2 mounted-folders init failed: ${it.message}") }

        NativeOffloadServer.register("minis-model-use", ModelUseOffloadHandler(this, providerRepository))

        // T188: minis-sessions-cli — agent-side query of chat history.
        // Registers next to the other minis-* tools so PRootKernel.
        // installHandlerStubs() picks it up on the next rootfs boot
        // (writes a 17-byte exit-0 stub at /usr/local/bin/minis-sessions-cli
        // so PATH lookup succeeds; PRoot intercepts the execve before
        // the stub runs and routes to this handler).
        NativeOffloadServer.register(
            "minis-sessions-cli",
            SessionsOffloadHandler(
                chatRepository,
                // [T-sessions-cli-update] `update --title-auto` = the list's Regenerate Title.
                titleRegenerator = { id ->
                    com.openminis.app.ui.sessions.SessionTitleRegenerator(chatRepository, providerRepository, this)
                        .regenerate(id, origin = "cli")
                },
            ),
        )

        // [T-scheduled-active-session-android] Chats their own scheduled task
        // keeps processing between fires. Derived from the persisted task list,
        // so it is right again from the first emission after a restart.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            com.openminis.app.scheduled.ScheduledSessionHold.observe(this@MinisApp).collect { held ->
                SessionActivityTracker.setScheduledSessions(held)
            }
        }
        // [FIX-261025-19] Timed tasks fire on time from inside the process
        // while it is alive; their alarm (inexact without the exact-alarm
        // permission) stays the fallback.
        com.openminis.app.scheduled.ScheduledInAppTimer.start(this)
        // [T-port-sched-wait-notification] The next run the ongoing
        // notification counts down to between fires, with the waiting chat's
        // title (iOS's waiting card shows the conversation title).
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            com.openminis.app.scheduled.ScheduledWaitModel.observe(this@MinisApp).collect { wait ->
                val title = wait?.let { w ->
                    runCatching { chatRepository.getSession(w.sessionId)?.title }.getOrNull()?.takeIf { it.isNotBlank() }
                }
                SessionActivityTracker.setScheduledWait(wait?.copy(chatTitle = title))
            }
        }
        // [T-port-sched-running-counter] The fire running now, for the
        // "· 2/30" counter on the running notification.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default).launch {
            com.openminis.app.scheduled.ScheduledWaitModel.observeFiring(this@MinisApp).collect {
                SessionActivityTracker.setScheduledFiring(it)
            }
        }

        // [T-android-session-paused-badge] Per-session badge-state queue
        // displayed in the session-list cell corner. Init early so the
        // session list can read persisted PAUSED badges on first compose.
        com.openminis.app.service.SessionBadgeStore.init(this)

        // [T-android-session-paused-badge-hardkill] Reconcile PAUSED badges
        // against the DB's interrupted-session set. The lifecycle-callback push
        // (onActivityStarted, below) only fires on a graceful background→
        // foreground round-trip; a hard kill (force-quit / process death) never
        // runs it, so the badge would be missing after restart. The persisted
        // message tail is the durable source of truth — scan it off-main and
        // reconcile. Runs after init() so it merges with the restored queues.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val interrupted = runCatching { chatRepository.interruptedSessionIds() }.getOrElse { emptySet() }
            // Exclude any session that is already actively streaming (defensive;
            // at cold start this is empty, but keeps the rule "active ⇒ never
            // paused" uniform with the foreground reconcile path).
            val active = SessionActivityTracker.activeSessions.value
            com.openminis.app.service.SessionBadgeStore.reconcileInterruptedSessions(interrupted - active)
        }

        // [T-android-zombie-child-sweep] Remove hidden sub agent sessions whose
        // parent is gone — killed mid-run, they are invisible to every picker
        // and accumulate with no way for the user to reach them. Runs after the
        // repository is up, on IO, and only at cold start: a restore happens
        // within a single app run, so it can never straddle this.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                com.openminis.app.data.session.OrphanChildSweeper.sweep(this@MinisApp, chatRepository)
            }.onFailure {
                com.openminis.app.logging.AppLogger.warning("OrphanSweep", "sweep threw: ${it.message}")
            }
        }

        // T180-bg-notif: background-settings + task-completion notifier.
        // The notifier is wired into SessionActivityTracker's completion
        // hook so any session whose stream finishes (success or error)
        // posts a tap-to-open notification when the app is backgrounded.
        // Mirrors iOS BackgroundKeepAliveManager.postBackgroundTaskNotification.
        backgroundSettingsRepository = BackgroundSettingsRepository(this)
        backgroundTaskNotifier = BackgroundTaskNotifier(
            context = this,
            chatRepository = chatRepository,
            backgroundSettings = backgroundSettingsRepository,
            isAppForeground = ::isAppForeground,
        )
        SessionActivityTracker.setCompletionListener { sessionId, outcome ->
            backgroundTaskNotifier.notifyTaskCompleted(sessionId, outcome)
            markUnreadOnCompletion(sessionId, outcome)
        }

        // [T-android-config-confirm-timeout] Wire the config-confirm background
        // notifier into the (Context-free) gate, so a minis-config approval that
        // is waiting while the app is backgrounded nudges the user before the
        // 120s timeout. Mirrors iOS ConfigConfirmationGate.notifyIfBackgrounded.
        val configConfirmNotifier = com.openminis.app.notification.ConfigConfirmNotifier(
            context = this,
            backgroundSettings = backgroundSettingsRepository,
            isAppForeground = ::isAppForeground,
        )
        com.openminis.app.config.confirm.ConfigConfirmationGate.backgroundNotifier = {
            configConfirmNotifier.notifyIfBackgrounded(it)
        }
        com.openminis.app.config.confirm.ConfigConfirmationGate.cancelNotification = {
            configConfirmNotifier.cancel(it)
        }

        providerRepository.refreshAllModelsIfNeeded(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        )
        } catch (t: Throwable) {
            Log.e("MinisApp", "phase-2 init failed (continuing degraded)", t)
        }
    }

    /**
     * T268: replay any pre-T266 internal alarm/timer entries from
     * minis_alarms_prefs through SET_ALARM / SET_TIMER, then clear the
     * prefs blob so subsequent launches no-op. Past-dated entries are
     * dropped (the OS never re-fires them anyway). Idempotent: if the
     * blob is missing or empty the function returns immediately.
     *
     * Silent migration rather than an in-app dialog — Application has no
     * Activity context to host one, and the user-visible outcome (alarms
     * reappear in their Clock app) is what they want regardless of any
     * prompt. AlarmOffloadManager's PendingIntents are left in place; the
     * OS will fire them once more if scheduled, but T268 also clears the
     * prefs blob that AlarmOffloadHandler previously read, so list/cancel
     * commands will no longer surface them.
     */
    private fun migrateGhostAlarms() {
        val prefs = getSharedPreferences("minis_alarms_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("alarms_json", null) ?: return
        if (raw.isBlank() || raw == "[]") return
        val arr = org.json.JSONArray(raw)
        if (arr.length() == 0) {
            prefs.edit().remove("alarms_json").apply()
            return
        }
        val now = System.currentTimeMillis()
        var migrated = 0
        var skipped = 0
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val triggerAt = entry.optLong("triggerAtMs", 0L)
            if (triggerAt in 1L..now && entry.optString("type") == "timer") {
                skipped++; continue  // Past timer — nothing to recover.
            }
            if (triggerAt in 1L..now && entry.optString("repeatMode", "ONCE") == "ONCE") {
                skipped++; continue  // Past one-shot alarm.
            }
            val migrationOk = runCatching {
                if (entry.optString("type") == "timer") {
                    val secs = entry.optInt("durationSec", -1)
                    val remaining = ((triggerAt - now) / 1000L).toInt()
                    if (remaining <= 0 && secs <= 0) return@runCatching false
                    val intent = android.content.Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(android.provider.AlarmClock.EXTRA_LENGTH, if (remaining > 0) remaining else secs)
                        putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, entry.optString("label", "Timer"))
                        putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                    true
                } else {
                    val intent = android.content.Intent(android.provider.AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(android.provider.AlarmClock.EXTRA_HOUR, entry.optInt("hour", 0))
                        putExtra(android.provider.AlarmClock.EXTRA_MINUTES, entry.optInt("minute", 0))
                        putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, entry.optString("label", "Alarm"))
                        putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                    true
                }
            }.getOrDefault(false)
            if (migrationOk) migrated++ else skipped++
        }
        // Clear the blob unconditionally — entries we couldn't replay are
        // still useless ghosts, and leaving the blob would re-trigger
        // migration on every launch.
        prefs.edit().remove("alarms_json").apply()
        Log.i("MinisApp", "T268 ghost alarm migration: migrated=$migrated skipped=$skipped (prefs cleared)")
    }

    /**
     * Coil global ImageLoader — registers [MinisImageFetcher] so `minis://`
     * URIs in Markdown images (e.g. `![alt](minis://attachments/x.png)`)
     * resolve to local files under /var/minis/.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            // [FEAT-261021-16] Remote images follow the default route in
            // Settings > Network. Coil's own default is a plain OkHttpClient();
            // that same client sends every request while nothing is configured.
            .callFactory {
                val base = okhttp3.OkHttpClient()
                okhttp3.Call.Factory { request -> com.openminis.app.network.NetworkHttp.client(com.openminis.app.network.NetworkHttp.DEFAULT_TAG, base).newCall(request) }
            }
            .components {
                add(MinisImageFetcher.Factory())
                add(MinisImageFetcher.UriFactory())
                // T-image-cache-mtime-35133: include File.lastModified() in
                // memory + disk cache key so Grok-style in-place rewrites of
                // minis://attachments/foo.jpg invalidate Coil's cached bitmap.
                add(MinisImageFetcher.MtimeKeyer())
                add(MinisImageFetcher.StringMtimeKeyer())
            }
            // [OPT-004] Explicit Coil cache caps. newImageLoader() had no
            // caps, so it used Coil 2 defaults (~25% of available memory
            // for the memory cache). 15% leaves headroom for chat history
            // and the sandbox; 50 MB disk cap keeps the image cache from
            // growing without bound on image-heavy sessions. This is an
            // OOM guard, not a startup speedup — do not expect a faster
            // cold start from it. Imports needed: coil.memory.MemoryCache,
            // coil.disk.DiskCache (Coil 2.7.0, already a dependency).
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(java.io.File(cacheDir, "coil_disk").apply { mkdirs() })
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .build()

    /**
     * [GH#206] Respond to system memory pressure.
     *
     * The app previously implemented NOTHING here (no `onTrimMemory`, no
     * `onLowMemory` anywhere in the codebase), so every warning the system sent
     * on the way to an OOM was ignored and the only remaining lever was killing
     * the process. The reported failure had the app pinned at a ~1.94 GB native
     * heap while ART ran 478 concurrent-copying GCs in 30 minutes without
     * recovering — expected, because the memory sat in NATIVE bitmap pixels that
     * Java GC cannot reclaim. These caches are exactly that memory, and every
     * entry is reconstructible by re-rendering, so dropping them is free apart
     * from a re-render.
     *
     * Deliberately staged rather than "clear everything on any signal":
     *   - RUNNING_LOW and above (and any BACKGROUND-class level, which means we
     *     are on the LRU list and cheap to kill): drop the formula bitmaps.
     *   - COMPLETE: additionally tear down the offscreen KaTeX WebView, which
     *     is itself a large native allocation. It is recreated on next render.
     *
     * RUNNING_MODERATE is intentionally NOT acted on: it fires routinely on
     * healthy devices, and re-rendering formulas on every mild dip would trade a
     * real user-visible cost for little memory.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // [T-loadtest-limits] Counted for debug.loadtest.snapshot (a few ints).
        com.openminis.app.debug.LoadTestDebugMethods.noteTrim(level)

        val dropFormulaCaches = when (level) {
            TRIM_MEMORY_RUNNING_LOW,
            TRIM_MEMORY_RUNNING_CRITICAL,
            TRIM_MEMORY_BACKGROUND,
            TRIM_MEMORY_MODERATE,
            TRIM_MEMORY_COMPLETE,
            -> true
            else -> false
        }
        if (!dropFormulaCaches) return

        Log.i("MinisApp", "onTrimMemory(level=$level): releasing formula bitmap caches")
        runCatching { com.openminis.app.ui.chat.KatexWebViewPool.evictAll() }
            .onFailure { Log.w("MinisApp", "KatexWebViewPool.evictAll failed: ${it.message}") }
        runCatching { com.openminis.app.ui.markdown.KaTeXRendererCache.evictAll() }
            .onFailure { Log.w("MinisApp", "KaTeXRendererCache.evictAll failed: ${it.message}") }

        // [T-android-browser-global-tab-cap] Browser tabs are the largest
        // reclaimable allocation in the process — each is an out-of-process
        // WebView renderer — so they go at the same staged threshold as the
        // formula bitmaps above rather than waiting for COMPLETE. Only IDLE
        // tabs are released; a tab an agent is mid-action on stays, because
        // failing a running task is a worse outcome than the memory it holds,
        // and the registry can still preempt it later if pressure persists.
        runCatching {
            com.openminis.app.browser.BrowserTabPoolRegistry.handleMemoryPressure()
        }.onFailure { Log.w("MinisApp", "BrowserTabPoolRegistry.handleMemoryPressure failed: ${it.message}") }

        // [T-android-trimmemory-vmstore] Cached ChatViewModels are the other
        // large reclaimable allocation: each holds a session's messages,
        // agentHistory and flattened render rows. ChatViewModelStore's own cap
        // is a soft, count-based LRU that only trims when a NEW session is
        // added, so four legitimately-cached heavy sessions survive any amount
        // of external memory pressure. This is the path that gives them back.
        //
        // RUNNING_CRITICAL and above only — deliberately one step stricter than
        // the formula/browser caches above. Dropping a cached session costs a
        // full DB reload + re-flatten when the user navigates back to it, which
        // is far more visible than re-rendering a formula bitmap, so it is not
        // worth doing on RUNNING_LOW. Sessions running an agent loop and the
        // on-screen session are exempt inside the store.
        // NOT a `level >= RUNNING_CRITICAL` test. The constants are not a
        // severity ladder: UI_HIDDEN (20) outranks RUNNING_CRITICAL (15) but
        // means only "the UI went away", which happens on every home-button
        // press. Treating that as pressure would throw away every cached
        // session on a routine app switch and make coming back slow for no
        // memory reason. Enumerate the levels that actually mean "reclaim".
        val dropCachedSessions = when (level) {
            TRIM_MEMORY_RUNNING_CRITICAL,   // still foreground, genuinely low
            TRIM_MEMORY_BACKGROUND,         // on the LRU list, cheap to kill
            TRIM_MEMORY_MODERATE,
            TRIM_MEMORY_COMPLETE,
            -> true
            else -> false
        }
        if (dropCachedSessions) {
            runCatching {
                val freed = com.openminis.app.ui.chat.ChatViewModelStore.handleMemoryPressure()
                Log.i("MinisApp", "onTrimMemory(level=$level): released $freed cached session store(s)")
            }.onFailure { Log.w("MinisApp", "ChatViewModelStore.handleMemoryPressure failed: ${it.message}") }
        }

        if (level >= TRIM_MEMORY_COMPLETE) {
            Log.i("MinisApp", "onTrimMemory(level=$level): tearing down the offscreen KaTeX WebView")
            runCatching { com.openminis.app.ui.chat.KatexWebViewPool.releaseWebView() }
                .onFailure { Log.w("MinisApp", "KatexWebViewPool.releaseWebView failed: ${it.message}") }
        }
    }

    override fun onTerminate() {
        // onTerminate is called only on emulators or when the system
        // explicitly tears down — real devices usually skip it. Still
        // worth marking the beacon: a present clean_exit on a real
        // device proves we shut down voluntarily; its absence is the
        // signal we care about for [LaunchCycleBeacon].
        try {
            com.openminis.app.diagnostics.LaunchCycleBeacon.recordCleanExit(this)
        } catch (t: Throwable) {
            Log.w("MinisApp", "LaunchCycleBeacon.recordCleanExit failed: ${t.message}")
        }
        super.onTerminate()
    }

}
