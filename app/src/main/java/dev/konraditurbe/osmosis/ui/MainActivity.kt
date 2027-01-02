package dev.konraditurbe.osmosis.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import android.net.LinkProperties
import android.net.Network
import android.net.wifi.WifiManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.ArrayAdapter
import android.widget.Spinner
import dev.konraditurbe.osmosis.R
import dev.konraditurbe.osmosis.ble.Brand
import dev.konraditurbe.osmosis.ble.CameraModel
import dev.konraditurbe.osmosis.ble.GattClient
import dev.konraditurbe.osmosis.ble.OsmoScanner
import dev.konraditurbe.osmosis.camera.PathAddressing
import dev.konraditurbe.osmosis.core.CameraFile
import dev.konraditurbe.osmosis.core.urlPath
import dev.konraditurbe.osmosis.core.CameraStatus
import dev.konraditurbe.osmosis.core.FileLog
import dev.konraditurbe.osmosis.core.SavedCameras
import dev.konraditurbe.osmosis.core.TrimRange
import dev.konraditurbe.osmosis.duml.DjiMessage
import dev.konraditurbe.osmosis.duml.DjiPairMessagePayload
import dev.konraditurbe.osmosis.duml.OsmoCommands
import dev.konraditurbe.osmosis.stream.RtmpStreamer
import dev.konraditurbe.osmosis.net.ApJoiner
import dev.konraditurbe.osmosis.net.BindFailure
import dev.konraditurbe.osmosis.net.DatalinkProfile
import dev.konraditurbe.osmosis.net.HttpClient
import dev.konraditurbe.osmosis.camera.CameraSession
import dev.konraditurbe.osmosis.camera.OffloadStartup
import dev.konraditurbe.osmosis.core.MediaSession
import dev.konraditurbe.osmosis.drone.DronePairing
import dev.konraditurbe.osmosis.drone.DroneSession
import dev.konraditurbe.osmosis.net.ImageLoader
import dev.konraditurbe.osmosis.net.MediaDownloader
import dev.konraditurbe.osmosis.net.MetaLoader
import com.google.android.material.button.MaterialButton
import dev.konraditurbe.osmosis.rsdk.GpsService
import dev.konraditurbe.osmosis.rsdk.GpsSyncState
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Phase 1: scan for the Osmo Nano, auto-connect to the first camera-looking device, bring up
 * the GATT DUML channel, and stream decoded telemetry to the log. The self-test from Phase 0
 * still runs on launch to prove the DUML core on-device.
 */
class MainActivity : AppCompatActivity(), OsmoScanner.Listener {

    private lateinit var grid: RecyclerView
    private var gridCols = 3   // current grid column count (3 portrait / 6 landscape); updated on rotation
    private enum class HomeTab { GALLERY, QUEUE, INFO, STATS, TOOLS }
    private var activeTab = HomeTab.GALLERY
    private var lastDlSpeedBytesPerSec = 30_000_000L
    private var dlBatchSaved = 0
    private var dlBatchTotalBytes = 0L
    private var dlLastOverallPct = 0
    private var dlPendingAutoStart = false
    private var dlActiveKey: String? = null
    private val dlProgressMap = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val dlCompletedRows = mutableListOf<QueueRow>()
    private val dlCompletedKeys = HashSet<String>()
    private var queueAdapter: QueueListAdapter? = null
    private lateinit var galSwipeRefresh: androidx.swiperefreshlayout.widget.SwipeRefreshLayout
    private lateinit var tabGalleryPage: View
    private lateinit var tabQueuePage: View
    private lateinit var tabInfoPage: View
    private lateinit var tabStatsPage: View
    private lateinit var tabToolsPage: View
    private lateinit var bottomTabBar: View
    private lateinit var selContextWrap: View
    private lateinit var btnGalBack: android.widget.ImageButton
    private lateinit var galTitle: TextView
    private lateinit var galBattWrap: View
    private lateinit var galBattIcon: android.widget.ImageView
    private lateinit var galBattPct: TextView
    private lateinit var btnSelectAll: TextView
    private lateinit var galFilterDot: View
    private lateinit var galLockBanner: TextView
    private lateinit var galEmptyWrap: View
    private lateinit var galSkeleton: GallerySkeletonView
    private lateinit var galLoadBar: com.google.android.material.progressindicator.LinearProgressIndicator
    private lateinit var galDlRibbon: View
    private lateinit var galDlRibbonFill: View
    private lateinit var galDlRibbonFiles: TextView
    private lateinit var galDlRibbonRem: TextView
    private lateinit var galDlRibbonPct: TextView
    private lateinit var selRibbonSize: TextView
    private lateinit var selRibbonEta: TextView
    private lateinit var btnSelectPending: TextView
    private lateinit var ctxDownload: View
    private lateinit var ctxFavorite: View
    private lateinit var ctxFavoriteIcon: android.widget.ImageView
    private lateinit var ctxFavoriteLabel: TextView
    private lateinit var btnQuickFav: View
    private lateinit var icQuickFav: android.widget.ImageView
    private lateinit var btnQuickPhotos: View
    private lateinit var icQuickPhotos: android.widget.ImageView
    private lateinit var btnQuickVideos: View
    private lateinit var icQuickVideos: android.widget.ImageView
    private lateinit var btnViewGrid: View
    private lateinit var icViewGrid: android.widget.ImageView
    private lateinit var btnViewList: View
    private lateinit var icViewList: android.widget.ImageView
    private lateinit var queueListRv: RecyclerView
    private lateinit var queueEmptyWrap: View
    private lateinit var qTotalCard: View
    private lateinit var qTotalLabel: TextView
    private lateinit var qTotalSpeed: TextView
    private lateinit var qTotalBar: LinearProgressIndicator
    private lateinit var qTotalBytes: TextView
    private lateinit var qTotalDone: TextView
    private lateinit var qFooter: View
    private lateinit var qFooterMetaRow: View
    private lateinit var qFooterCount: TextView
    private lateinit var qFooterTotal: TextView
    private lateinit var qActiveActionsRow: View
    private lateinit var btnQueueDownloadAll: com.google.android.material.button.MaterialButton
    private lateinit var btnQueuePause: com.google.android.material.button.MaterialButton
    private lateinit var btnQueueCancel: com.google.android.material.button.MaterialButton
    private lateinit var btnQueueClear: View
    private lateinit var tabQueueBadge: TextView
    private lateinit var infoCamModel: TextView
    private lateinit var infoCamSsid: TextView
    private lateinit var infoSignalBars: android.widget.ImageView
    private lateinit var infoBattIcon: android.widget.ImageView
    private lateinit var infoBattLabel: TextView
    private lateinit var infoBattPct: TextView
    private lateinit var infoBattBar: AnimatedBatteryBarView
    private lateinit var infoBattStatus: TextView
    private lateinit var infoBattPower: TextView
    private lateinit var btnInfoStorageViewMore: TextView
    private lateinit var infoStorageLabel: TextView
    private lateinit var infoStoragePct: TextView
    private lateinit var infoStorageBar: LinearProgressIndicator
    private lateinit var infoStorageUsed: TextView
    private lateinit var infoStorageFree: TextView
    private lateinit var infoStorageGrid: View
    private lateinit var infoSdMissingCard: View
    private lateinit var infoThumbCache: TextView
    private lateinit var statsRangeBtn: View
    private lateinit var statsRangeLabel: TextView
    private lateinit var statsCustomRow: View
    private lateinit var statsCustomText: TextView
    private lateinit var btnStatsCustomChange: View
    private lateinit var statsOvFiles: TextView
    private lateinit var statsOvSize: TextView
    private lateinit var statsOvMax: TextView
    private lateinit var statsOvAvg: TextView
    private lateinit var statsAvgSpeedCard: View
    private lateinit var btnStatsViewAll: View
    private lateinit var statsRecentContainer: android.widget.LinearLayout
    private lateinit var btnStatsReset: View
    private var statsRange = dev.konraditurbe.osmosis.core.TransferStatsStore.Range.ALL
    private var statsCustomFromMs = 0L
    private var statsCustomToMs = 0L
    private val thumbCacheScanRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    private val statsListener: () -> Unit = { runOnUiThread { if (!isFinishing && !isDestroyed && activeTab == HomeTab.STATS) renderStatsTab() } }
    private lateinit var infoGpsCard: View
    private lateinit var infoGpsDesc: TextView
    private lateinit var infoGpsBtn: View
    private lateinit var infoGpsBtnIcon: android.widget.ImageView
    private lateinit var infoGpsBtnText: TextView
    private lateinit var infoRtmpCard: View
    private lateinit var infoRtmpDesc: TextView
    private lateinit var cameraList: RecyclerView
    private lateinit var cameraAdapter: CameraListAdapter
    private lateinit var homeGroup: View
    private lateinit var homeFeaturePager: androidx.viewpager2.widget.ViewPager2
    private lateinit var homeSliderDots: android.widget.LinearLayout
    private lateinit var setupGroup: View
    private lateinit var selectorGroup: View
    private lateinit var gridGroup: View
    private var findDeviceSheet: FindDeviceSheetController? = null
    private val homeSlideRunnable = object : Runnable {
        override fun run() {
            if (homeGroup.visibility == View.VISIBLE && ::homeFeaturePager.isInitialized) {
                val count = homeFeaturePager.adapter?.itemCount ?: 0
                if (count > 1) {
                    homeFeaturePager.setCurrentItem((homeFeaturePager.currentItem + 1) % count, true)
                }
            }
            main.postDelayed(this, 3500L)
        }
    }
    private lateinit var selectorHint: TextView
    private lateinit var scanDot: View
    private lateinit var connectBar: LinearProgressIndicator
    private lateinit var savedCameras: SavedCameras
    private lateinit var lockBanner: TextView
    private var vpnSeenAtStart = false
    private var setupShownOnce = false
    private var overflowPopup: android.widget.PopupWindow? = null
    private val connSheetController by lazy {
        ConnectionSheetController(this) {
            if (connecting || offloadMode) {
                teardownOffload()
                if (gridGroup.visibility != View.VISIBLE) startCameraScan(select = true)
            }
        }
    }
    private val emaRssi = HashMap<String, Double>()
    private val lastSeenMs = HashMap<String, Long>()
    private var pendingGpsTarget: Pair<String, String>? = null // (mac, name) awaiting location perms

    // GPS-sync lockout: while the R-SDK link owns the camera's BLE, media browsing must be blocked
    // (both flows fight over one GATT). The service publishes its state on GpsSyncState; we mirror it
    // into a banner + a locked selector, and the banner doubles as the stop control. An RTMP stream
    // locks the same way (see renderLock).
    private val gpsStateListener = dev.konraditurbe.osmosis.rsdk.GpsSyncState.Listener { _, _ ->
        main.post { renderLock() }
    }
    private var camRows: List<CamRow> = emptyList()
    private var currentStatus = CameraStatus()
    private val main = Handler(Looper.getMainLooper())

    private var btAdapter: BluetoothAdapter? = null
    private var scanner: OsmoScanner? = null
    @Volatile private var gattClient: GattClient? = null
    private var apJoiner: ApJoiner? = null
    private var connecting = false

    // ---- download / AP-loss state (all main-thread confined) ----------------
    // One download run at a time. Without this every tap on Download spawned another thread over the
    // same jobs: otherwise we got N MediaDownloaders opening the
    // SAME MediaStore URI "rw", each seeking to the shared statSize — three writers racing on one
    // file and three transfers competing for the camera's AP, for one file's worth of progress.
    private var downloadRunning = false
    private var wifiUp = false
    /** True once the first join has kicked off [startDatalink]; a later join is a rejoin, not a start. */
    private var datalinkStarted = false
    /** Why the process is not bound to the camera network, or null when it is. See [BindFailure]. */
    private var cameraBindFailure: BindFailure? = null
    /** The datalink never answered on this join: [reportUnreachable] ran, and a rejoin would be pointless. */
    private var cameraUnreachable = false
    private var wifiRejoins = 0
    private var resumeDownloadOnRejoin = false

    /**
     * Generation stamp for the datalink worker, bumped on every start and every teardown.
     *
     * [startDatalink] does its work on a thread, and the slow part — `fetchFileList`, 10-20 s — runs
     * before the session is ever assigned to [datalink]. So a reconnect during that window could not
     * see the session in flight, could not close it, and simply started a second one: two
     * `CameraSession`s on udp/9004 against a camera that has exactly one session. Caught on a Pocket 3
     * where connect #4 began 0.4 s *before* connect #3 reported its result, and the two failed
     * attempts got zero `0x00/0x27` frames while the camera pushed 1000+ of everything else — the
     * query was reaching a camera whose session we had already replaced underneath it.
     *
     * A worker compares this on completion and drops its result if it has been superseded. Atomic
     * because it is touched from the main thread and the ConnectivityManager callback.
     */
    private val datalinkGen = java.util.concurrent.atomic.AtomicInteger(0)

    /** The session a worker is building. Published *before* the fetch so teardown can close it. */
    @Volatile private var pendingSession: dev.konraditurbe.osmosis.core.MediaSession? = null

    private val http = HttpClient("192.168.2.1") { s -> logLine(s) }
    private var imageLoader: ImageLoader? = null
    private var metaLoader: MetaLoader? = null
    private var adapter: MediaGridAdapter? = null

    // Preview screen result: add/remove the previewed item (with optional trim) from the queue.
    private val previewLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@registerForActivityResult
        val ad = adapter ?: return@registerForActivityResult
        // Cells are identified by their (lead) path — stable across filtering/pagination.
        val leadPath = data.getStringExtra(MediaPreviewActivity.EXTRA_PATH) ?: return@registerForActivityResult
        val f = ad.fileForPath(leadPath) ?: return@registerForActivityResult
        val queued = data.getBooleanExtra(MediaPreviewActivity.EXTRA_QUEUED, false)
        val s = data.getLongExtra(MediaPreviewActivity.EXTRA_TRIM_START, -1L)
        val e = data.getLongExtra(MediaPreviewActivity.EXTRA_TRIM_END, -1L)
        // A burst preview queues the exact frame the user was viewing: the viewer hands back that frame's
        // own path/thumb (the grid never probed the group), so we rebuild it off the lead. Null → the lead.
        val selPath = data.getStringExtra(MediaPreviewActivity.EXTRA_GROUP_SEL_PATH)
        val member = selPath?.let {
            f.copy(path = it, thumbPath = data.getStringExtra(MediaPreviewActivity.EXTRA_GROUP_SEL_THUMB) ?: f.thumbPath)
        }
        ad.setQueuedByPath(leadPath, queued, if (s >= 0 && e > s) TrimRange(s, e) else null, member)
        // Favorite lives on the grid long-press now (see onGridLongPress), not the preview — the preview
        // no longer touches the datalink, so it can't perturb the browse keep-alive.
    }

    // The scan the user asked for, held while we send them to enable Bluetooth; resumed when they return.
    private var pendingScan: Pair<Boolean, String?>? = null
    private val enableBtLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (btAdapter?.isEnabled == true) pendingScan?.let { (sel, pk) -> pendingScan = null; startCameraScan(sel, pk) }
        else logLine("Bluetooth still off — tap Rescan once it's on.")
    }
    // Returning from the Wi-Fi settings panel: re-check and continue the camera Wi-Fi join.
    private val wifiPanelLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { promptWifiConsent(offloadSsid, offloadPass) }
    private val setupWifiLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { renderSetup() }
    private val setupBtLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { renderSetup() }

    // The datalink session keeps the camera AP alive (the Action 5 sleeps its AP the moment the
    // datalink goes idle). Held open during browse/download; closed on a new offload / exit.
    private var datalink: MediaSession? = null

    // What the last connect's fetchFileList threw, if it threw. An exception there means OUR code
    // crashed on the camera's answer — the media list was answered and then lost, so blaming the
    // card in the empty-list message would be wrong. Set in [startDatalink]'s catch, cleared on the
    // next connect, and read by [showGrid] on every empty-grid render: the warning repeats until a
    // fresh connect supersedes it, which is the point — the crash went unacknowledged in between.
    @Volatile private var lastDatalinkError: String? = null

    // EVERY camera write goes through this one worker. They can each fall back to tearing the keep-alive
    // down and re-handshaking, so two running at once fight over the socket. Observed on an Xtra Edge Pro:
    // four deletes tapped in ~15 s ran on four threads, the first one's verify re-list re-opened the
    // session underneath the other three, and the result was `handshake FAILED`, a 51-byte garbage
    // manifest, a grid emptied to 0 files and a dead session — from four deletes the camera had accepted.
    // Serialized, they queue behind each other instead.
    private val cmdExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val burstExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val burstLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val burstGroupCache = java.util.concurrent.ConcurrentHashMap<String, List<CameraFile>>()
    private val burstExpanding = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // Pairing PIN string sent in SetPairingPIN — an app-chosen token (any value pairs; the camera
    // shows its approval popup once, then stores it for silent re-pair). Overridable via
    // `am start ... --es pin <value>`.
    private var pairPin = "osmo"

    /** `--ez nojoin true` — skip the WiFi join/bind and talk over whatever network is already default. */
    private var noJoin = false
    private var legacyConnect = false

    /** Freeze the startup mode for the whole connection. Only the main thread updates BLE state. */
    private class ConnectionAttempt(val model: CameraModel, legacy: Boolean, private val log: (String) -> Unit) {
        val startup = if (legacy) OffloadStartup.STANDARD else model.startup
        var ssidQuerySent = false
        var passwordQuerySent = false
        var ssidReceived = false
        private val started = android.os.SystemClock.elapsedRealtime()
        private var previous = started

        @Synchronized fun mark(stage: String) {
            val now = android.os.SystemClock.elapsedRealtime()
            log("CONNECT $stage mode=${if (startup.fast) "fast" else "baseline"} attempt=$started " +
                "stage_ms=${now - previous} total_ms=${now - started} camera=${model.name}")
            previous = now
        }
    }

    private var connectionAttempt: ConnectionAttempt? = null

    private fun beginConnection() = ConnectionAttempt(currentModel, legacyConnect, ::logLine).also {
        connectionAttempt = it
        it.mark("started")
    }

    /** Serial + tag read off the drone's identity beacon over BLE, handed to the datalink session. */
    private var bleDroneSerial: Pair<ByteArray, Int>? = null
    private var pinOverride: String? = null // `--es pin <v>` test hook; wins over the per-model token

    // Shown while the camera/drone is waiting for the user to confirm pairing (0x07/45 → 0x02).
    // A camera confirms on its own screen; a drone (e.g. Mavic) needs a ~2 s press of its power button.
    private var pairingAlert: AlertDialog? = null

    // End-to-end offload: BLE-pair -> wake AP -> join WiFi -> probe manifest.
    private var offloadMode = false
    private var offloadSsid = ""
    private var offloadPass = ""
    private var offloadTriggered = false
    private var currentBrand = Brand.UNKNOWN
    private var currentModel = CameraModel.DEFAULT
    private var currentModelId: Int? = null
    private var currentAddress: String? = null

    // WiFi credentials over BLE: the camera hands out its own AP SSID + passphrase when asked
    // (0x07/0x07 = SSID, 0x07/0x0e = password), learned from the official app's BLE trace. We query
    // them right after pairing so no manual password entry is needed; a saved-password / prompt path
    // is the fallback for models that don't answer.
    private var credsRequested = false

    /** DJI's `LctActivateState`, off the camera's own 0x00/0x32 push. -1 until it says. */
    private var activateState = -1

    /** DJI's `LctActivateState` enum, from Mimo's `LctActivateState.java`. */
    private fun activateStateName(s: Int) = when (s) {
        0 -> "not activated"; 1 -> "activated"; 2 -> "uninitialized"; 3 -> "factory activated"
        0xFFFE -> "not supported"; else -> "unknown ($s)"
    }

    /** True only when the camera has said, in its own words, that it isn't activated yet. */
    private fun saysNotActivated() = activateState == 0 || activateState == 2

    // The Osmo 360 AP is marked WPA3-SAE, but some phones (e.g. Android 10 tablets) fail to SAE-join
    // it; on that failure we retry the same AP as WPA2 once before giving up. One-shot per offload.
    private var wpa3FallbackDone = false

    // Telemetry flood control: log each distinct DUML (flags/set/cmd) once, then every 25th.
    private val typeCounts = HashMap<Int, Int>()
    private val reqSeen = HashSet<Int>() // inbound request types already logged

    // BLE keepalive: the Nano drops an idle paired link after ~5-6s, so we ping it ~1 Hz.
    private var keepaliveOn = false
    private var keepaliveFailures = 0
    private var disconnectHandled = false
    private var lastPairStatus = -99
    private val wifiLostCheck = Runnable {
        if (!wifiUp && offloadMode && gridGroup.visibility == View.VISIBLE && !disconnectHandled) {
            handleCameraDisconnected("Wi-Fi link lost")
        }
    }
    private val keepalive = object : Runnable {
        override fun run() {
            // Mimo keeps the paired link alive with 0x00/0x2b `01 01` roughly every 0.5-1 s (HCI
            // snoop), not by re-sending SetPairingPIN as we used to — re-pairing every tick is both
            // noisier and, on a sleeping camera, part of what got us dropped.
            val ok = gattClient?.writeCommand(
                dev.konraditurbe.osmosis.duml.OsmoCommands.sessionPing(
                    dev.konraditurbe.osmosis.duml.OsmoCommands.SESSION_KEEPALIVE
                )
            ) ?: false
            if (ok) {
                keepaliveFailures = 0
            } else {
                keepaliveFailures++
                if (keepaliveFailures >= 2 && gridGroup.visibility == View.VISIBLE && !disconnectHandled) {
                    handleCameraDisconnected("BLE keepalive failed (${keepaliveFailures}x)")
                    return
                }
            }
            main.postDelayed(this, 1000)
        }
    }

    private fun startKeepalive() {
        if (keepaliveOn) return
        keepaliveOn = true
        keepaliveFailures = 0
        logLine("keepalive: started (0x00/0x2b every 1s, Mimo-style)")
        main.postDelayed(keepalive, 1000)
    }

    private fun stopKeepalive() {
        if (!keepaliveOn) return
        keepaliveOn = false
        keepaliveFailures = 0
        main.removeCallbacks(keepalive)
    }

    private fun handleCameraDisconnected(reason: String) {
        if (disconnectHandled || isFinishing || isDestroyed) return
        disconnectHandled = true
        main.removeCallbacks(wifiLostCheck)
        stopKeepalive()
        val hadDl = downloadRunning || dev.konraditurbe.osmosis.net.DownloadBridge.running
        val modelName = currentModel.name
        logLine("Camera disconnected ($reason) — returning to Choose Device.")
        dev.konraditurbe.osmosis.net.PreviewNav.onDisconnected?.invoke()
        if (hadDl) {
            cancelDownloadRequested = true
            dev.konraditurbe.osmosis.net.DownloadService.cancel(this)
        }
        loadingManifest = false
        galSkeleton.hide()
        hideGalleryLoadBar()
        dismissConnectionSheet()
        datalink?.close()
        apJoiner?.release()
        grid.adapter = null
        adapter = null
        switchToSelector(force = true)
        DisconnectedSheet.show(this, modelName, hadDl)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opt in explicitly instead of inheriting the targetSdk-35 default, so every supported release
        // behaves the same way. Without it, API 29-34 keeps opaque system bars while 35+ goes
        // edge-to-edge, which is two layouts to reason about and only one of them gets tested on the
        // device in front of you. The bar icon polarity auto()-picks off the system dark mode, matching
        // what @bool/osmo_light_system_bars does for the pre-35 theme.
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        // targetSdk 35+ forces edge-to-edge: android:statusBarColor/navigationBarColor in the theme are
        // ignored and the window draws under the bars. Pad the root by the bar + cutout insets so the
        // selector header and the bottom progress area stay clear of them.
        val root = findViewById<View>(R.id.mainRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        // targetSdk 36 turns predictive back on by default, and onBackPressed() is no longer called.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    gridGroup.visibility == View.VISIBLE && activeTab == HomeTab.GALLERY && adapter?.selectMode == true -> {
                        adapter?.exitSelectMode()
                    }
                    gridGroup.visibility == View.VISIBLE && activeTab != HomeTab.GALLERY -> {
                        showTab(HomeTab.GALLERY)
                    }
                    gridGroup.visibility == View.VISIBLE -> switchToHome()
                    selectorGroup.visibility == View.VISIBLE -> switchToHome(force = true)
                    setupGroup.visibility == View.VISIBLE -> switchToHome(force = true)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
        // Screen stays on only while connecting/joining Wi-Fi or actively downloading (see updateKeepScreenOn).
        grid = findViewById(R.id.grid)
        cameraList = findViewById(R.id.cameraList)
        homeGroup = findViewById(R.id.homeGroup)
        homeFeaturePager = findViewById(R.id.homeFeaturePager)
        homeSliderDots = findViewById(R.id.homeSliderDots)
        setupGroup = findViewById(R.id.setupGroup)
        selectorGroup = findViewById(R.id.selectorGroup)
        gridGroup = findViewById(R.id.gridGroup)
        selectorHint = findViewById(R.id.selectorHint)
        scanDot = findViewById(R.id.scanDot)
        connectBar = findViewById(R.id.connectBar)
        savedCameras = SavedCameras(getSharedPreferences("osmosis", MODE_PRIVATE))
        findViewById<View>(R.id.btnCamBack).setOnClickListener { switchToHome() }
        findViewById<View>(R.id.btnRescan).setOnClickListener { startCameraScan(select = true) }
        wireHomeScreen()
        cameraAdapter = CameraListAdapter(
            onTap = { r -> onCamRowClick(r) },
            onLongPress = { r -> onCamRowDelete(r) },
        )
        cameraList.layoutManager = LinearLayoutManager(this)
        cameraList.adapter = cameraAdapter
        (cameraList.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        wireHomeTabs()
        // Restore diagnostic file logging preference (toggled from Choose Device ⋮ menu).
        val prefs = getSharedPreferences("osmosis", MODE_PRIVATE)
        if (prefs.getBoolean("save_logs", false)) startFileLogging()

        // While GPS sync or RTMP holds the link, either banner acts as the in-app STOP control.
        lockBanner = findViewById(R.id.lockBanner)
        val stopSessionClick = View.OnClickListener {
            when {
                GpsSyncState.locked -> {
                    logLine("GPS sync: stop requested (banner tapped).")
                    GpsService.stop(this)
                }
                rtmpBusy || rtmpStreaming -> {
                    logLine("RTMP: stop requested (banner tapped).")
                    rtmp?.stop()
                }
            }
        }
        lockBanner.setOnClickListener(stopSessionClick)
        galLockBanner.setOnClickListener(stopSessionClick)

        wireSetupChecklist()

        btAdapter = (getSystemService(BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        vpnSeenAtStart = isVpnActive()

        logLine("Osmosis $packageName started")
        selfTestDuml()

        // Keep both timings in one build for hardware comparisons.
        legacyConnect = intent?.getBooleanExtra("legacyconnect", false) == true
        // Test hooks: `--es pin <v>` overrides the pairing PIN; `--ez autoscan true` auto-starts
        // a scan (perms permitting) so device testing doesn't depend on tapping. Dormant otherwise.
        intent?.getStringExtra("pin")?.let { pinOverride = it; pairPin = it; logLine("pairPin set to \"$it\"") }
        // `--ez nojoin true`: phone is already on the AP via Android WiFi settings, so skip the join +
        // bindProcessToNetwork. Needed to capture our own session — see maybeStartOffload.
        if (intent?.getBooleanExtra("nojoin", false) == true) {
            noJoin = true; logLine("nojoin: will use the current default network, no WiFi join")
        }
        // `--ez nowriterefresh true`: don't re-register before a write, so writes land on a session old
        // enough to have drifted. Needed to see whether the control window still loses them.
        if (intent?.getBooleanExtra("nowriterefresh", false) == true) {
            dev.konraditurbe.osmosis.camera.CameraSession.debugNoWriteRefresh = true
            logLine("nowriterefresh: writes will go out on old sessions, no re-registration")
        }
        // Pagination evidence hooks (DEBUG): `--ez pageforce true` walks past a short page; `--ei pagesize N`
        // asks for N records per query; `--ez pageauto true` keeps loading older pages by itself until
        // the session says there are none, so a full walk needs no pulling.
        if (intent?.getBooleanExtra("pageforce", false) == true) {
            dev.konraditurbe.osmosis.camera.CameraSession.debugPageForce = true
            logLine("pageforce: paging ignores the short-page end test")
        }
        intent?.getIntExtra("pagesize", 0)?.takeIf { it > 0 }?.let {
            dev.konraditurbe.osmosis.camera.CameraSession.debugPageSize = it
            logLine("pagesize: asking for $it records per list query")
        }
        if (intent?.getBooleanExtra("pageauto", false) == true) {
            pageAuto = true
            logLine("pageauto: older pages load automatically")
        }
        if (intent?.getBooleanExtra("autoscan", false) == true) {
            main.postDelayed({ startCameraScan(select = true) }, 500)
        }
        // WiFi-only flow (AP already awake): `--ez wifi true --es ssid X --es pass <psk>`.
        if (intent?.getBooleanExtra("wifi", false) == true) {
            val ssid = intent.getStringExtra("ssid") ?: "OsmoNano-C2D8"
            val pass = intent.getStringExtra("pass") ?: ""
            main.postDelayed({ startWifiFlow(ssid, pass) }, 500)
        }
        // Full offload (test): `--ez offload true [--es pick <name|brand>]` — auto-picks a camera.
        if (intent?.getBooleanExtra("offload", false) == true) {
            logLine("OFFLOAD (intent)")
            val pick = intent.getStringExtra("pick")
            main.postDelayed({ startCameraScan(select = true, pick = pick) }, 500)
        }
        // Camera selector is the launch screen: show saved cameras, then scan to mark which are in
        // range and surface new ones (unless a test hook is already driving a scan/flow).
        rebuildCameraList()
        // Keep the launcher App Shortcuts in sync with the current paired-camera set on every launch.
        CameraShortcuts.refresh(this)
        // App Shortcut launch: the user long-pressed the app icon and picked a paired camera. Assume
        // it's powered on and advertising, so scan and auto-connect to that MAC — same path as a tap.
        val shortcutMac = intent?.getStringExtra(CameraShortcuts.EXTRA_MAC)
        if (shortcutMac != null) { autoPickMac = shortcutMac; logLine("shortcut: connect to $shortcutMac") }
        val hookDriving = intent?.getBooleanExtra("autoscan", false) == true ||
            intent?.getBooleanExtra("offload", false) == true ||
            intent?.getBooleanExtra("wifi", false) == true
        when {
            shortcutMac != null -> {
                homeGroup.visibility = View.GONE
                selectorGroup.visibility = View.VISIBLE
                main.postDelayed({ startCameraScan(select = true) }, 300)
            }
            hookDriving -> { /* test hook drives scan */ }
            else -> {
                homeGroup.visibility = View.VISIBLE
                setupGroup.visibility = View.GONE
                selectorGroup.visibility = View.GONE
                gridGroup.visibility = View.GONE
                if (isSetupReady()) startCameraScan(select = true)
            }
        }
    }

    private val tabSwipeDetector by lazy {
        val minDist = 72f * resources.displayMetrics.density
        android.view.GestureDetector(
            this,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    e1: android.view.MotionEvent?,
                    e2: android.view.MotionEvent,
                    vx: Float,
                    vy: Float,
                ): Boolean {
                    val start = e1 ?: return false
                    if (gridGroup.visibility != View.VISIBLE) return false
                    if (activeTab == HomeTab.GALLERY && adapter?.selectMode == true) return false
                    val dx = e2.x - start.x
                    val dy = e2.y - start.y
                    if (kotlin.math.abs(dx) < minDist || kotlin.math.abs(dx) < kotlin.math.abs(dy) * 1.6f) return false
                    if (kotlin.math.abs(vx) < 500f) return false
                    val tabs = HomeTab.values()
                    val nextIdx = activeTab.ordinal + if (dx < 0) 1 else -1
                    if (nextIdx in tabs.indices && activeTab.ordinal <= HomeTab.INFO.ordinal && nextIdx <= HomeTab.INFO.ordinal) {
                        showTab(tabs[nextIdx])
                        return true
                    }
                    return false
                }
            },
        )
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.pointerCount == 1 && gridGroup.visibility == View.VISIBLE && !loadingManifest) {
            if (tabSwipeDetector.onTouchEvent(ev)) {
                val cancel = android.view.MotionEvent.obtain(ev).apply {
                    action = android.view.MotionEvent.ACTION_CANCEL
                }
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onPause() {
        main.removeCallbacks(homeSlideRunnable)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (setupGroup.visibility == View.VISIBLE) renderSetup()
        if (gridGroup.visibility == View.VISIBLE) adapter?.refreshDownloadedCache()
        findDeviceSheet?.let { sheet ->
            if (sheet.isShowing()) {
                sheet.refresh()
                if (isSetupReady()) startCameraScan(select = false)
            }
        }
        main.removeCallbacks(homeSlideRunnable)
        if (homeGroup.visibility == View.VISIBLE) {
            main.postDelayed(homeSlideRunnable, 3500L)
        }
    }

    /**
     * A launcher App Shortcut was tapped while we were already running (singleTop). Tear down any live
     * session, return to the selector, and connect to the chosen camera by MAC — see [CameraShortcuts].
     */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("legacyconnect")) legacyConnect = intent.getBooleanExtra("legacyconnect", false)
        val mac = intent.getStringExtra(CameraShortcuts.EXTRA_MAC) ?: return
        if (dev.konraditurbe.osmosis.rsdk.GpsSyncState.locked) {
            toast(getString(R.string.gps_active_select_blocked)); return
        }
        logLine("shortcut (running): connect to $mac")
        teardownOffload()
        switchToSelector()
        autoPickMac = mac
        startCameraScan(select = true)
    }

    override fun onDestroy() {
        dev.konraditurbe.osmosis.core.TransferStatsStore.removeListener(statsListener)
        super.onDestroy()
        main.removeCallbacks(homeSlideRunnable)
        main.removeCallbacks(wifiLostCheck)
        main.removeCallbacks(pruneStaleRunnable)
        main.removeCallbacks(scanBurstEnd)
        findDeviceSheet?.dismiss()
        dev.konraditurbe.osmosis.net.PreviewNav.clear()
        dev.konraditurbe.osmosis.net.DownloadBridge.clearCallbacks()
        // Deliberately NOT closing the log file here: GPS sync runs as a foreground service and the
        // user is usually out with the Activity long gone, so the file has to stay open for it. Every
        // line is flushed, so nothing is lost if the process dies; the toggle closes it explicitly.
        stopKeepalive()
        val closingDatalink = datalink
        datalink = null
        if (closingDatalink != null) {
            Thread { runCatching { closingDatalink.close() } }.start()
        }
        rtmp?.stop()
        scanner?.stop()
        gattClient?.disconnect()
        gattClient?.close()
        apJoiner?.release()
        adapter?.release()
        imageLoader?.shutdown()
        metaLoader?.shutdown()
        cmdExec.shutdownNow()
        burstExec.shutdownNow()
    }

    private var scanBurstActive = false
    private val scanBurstEnd = Runnable {
        scanBurstActive = false
        rebuildCameraList()
    }

    private val pruneStaleRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            val sheetOpen = findDeviceSheet?.isShowing() == true
            val selectorOpen = selectorGroup.visibility == View.VISIBLE
            if (!connecting && !offloadMode && !GpsSyncState.locked && !rtmpBusy && !rtmpStreaming &&
                (selectorOpen || sheetOpen)
            ) {
                val now = android.os.SystemClock.elapsedRealtime()
                val staleMs = if (scanner?.isLowLatency() == true) 1_500L else 2_500L
                val stale = lastSeenMs.filterValues { now - it > staleMs }.keys.toList()
                if (stale.isNotEmpty()) {
                    stale.forEach { mac ->
                        discovered.remove(mac)
                        lastSeenMs.remove(mac)
                        emaRssi.remove(mac)
                    }
                    rebuildCameraList()
                }
            }
            val nextDelay = if (sheetOpen || selectorOpen) 250L else 500L
            main.postDelayed(this, nextDelay)
        }
    }

    override fun onStart() {
        super.onStart()
        dev.konraditurbe.osmosis.rsdk.GpsSyncState.addListener(gpsStateListener)
        main.removeCallbacks(pruneStaleRunnable)
        main.postDelayed(pruneStaleRunnable, 250L)
        val sheetOpen = findDeviceSheet?.isShowing() == true
        if ((selectorGroup.visibility == View.VISIBLE || sheetOpen) &&
            !connecting && !GpsSyncState.locked && !rtmpBusy && !rtmpStreaming &&
            isBtEnabled() && hasNearbyPerms() && scanner?.isScanning() != true
        ) {
            startCameraScan(select = true, lowLatency = sheetOpen)
        }
    }

    override fun onStop() {
        super.onStop()
        main.removeCallbacks(pruneStaleRunnable)
        main.removeCallbacks(scanBurstEnd)
        scanBurstActive = false
        if (!connecting) scanner?.stop()
        dev.konraditurbe.osmosis.rsdk.GpsSyncState.removeListener(gpsStateListener)
    }

    /**
     * We opt out of Activity recreation on rotation (manifest `configChanges`) so a flip keeps the live
     * camera session — BLE/datalink/WiFi and the loaded grid — instead of tearing it all down and bouncing
     * to the selector. The only thing that actually needs to change is the grid's column count, so re-span
     * the layout manager in place (scroll position, queue and connection all preserved).
     */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientationChrome()
        val cols = gridColumns()
        if (galSkeleton.visibility == View.VISIBLE) galSkeleton.show(cols)
        if (cols == gridCols) return
        gridCols = cols
        (grid.layoutManager as? GridLayoutManager)?.let { lm ->
            lm.spanCount = cols
            lm.spanSizeLookup.invalidateSpanIndexCache()
            grid.invalidateItemDecorations()
            grid.requestLayout()
        }
    }

    /** Per-orientation chrome that the old land layout used to do — now dynamic since we don't recreate the
     *  Activity on rotation. Landscape: hide the status pill to give the grid the full height. */
    private fun applyOrientationChrome() {
        // Gallery top bar + bottom tabs stay compact across orientations.
    }

    /**
     * Mirror whichever session holds the camera's BLE link into the UI: GPS sync (the service's state,
     * via GpsSyncState) or an RTMP livestream. Both get the same banner, amber while connecting and red
     * once live, and a locked selector until they end; tapping the banner stops either. They never
     * overlap: each refuses to start while the other holds the link.
     */
    private fun renderLock() {
        val gps = GpsSyncState.phase
        val gpsWho = GpsSyncState.cameraName ?: getString(R.string.the_camera)
        val streamWho = rtmpRow?.let { it.name ?: it.mac } ?: getString(R.string.the_camera)
        val banner: Triple<Int, Int, String>? = when {
            gps == GpsSyncState.Phase.ACTIVE ->
                Triple(R.drawable.bg_lock_gps, R.color.osmo_accent, getString(R.string.gps_sync_active_banner, gpsWho))
            gps == GpsSyncState.Phase.STARTING ->
                Triple(R.drawable.bg_lock_gps, R.color.osmo_accent, getString(R.string.gps_sync_connecting_banner, gpsWho))
            rtmpStreaming ->
                Triple(R.drawable.bg_lock_rtmp, R.color.osmo_danger, getString(R.string.rtmp_live_banner, streamWho, rtmpHost) +
                    if (rtmpBattery in 0..100) "\n" + getString(R.string.rtmp_battery, rtmpBattery) else "")
            rtmpBusy ->
                Triple(R.drawable.bg_lock_rtmp, R.color.osmo_danger, getString(R.string.rtmp_connecting_banner, streamWho, rtmpStep))
            else -> null
        }
        // Keep the active-session ribbon off the Gallery page; show it only on Choose Device / Info + phone notification.
        galLockBanner.visibility = View.GONE
        if (banner != null) {
            lockBanner.setBackgroundResource(banner.first)
            lockBanner.setTextColor(ContextCompat.getColor(this, banner.second))
            lockBanner.text = banner.third
            lockBanner.visibility = View.VISIBLE
        } else {
            lockBanner.visibility = View.GONE
        }
        renderInfoGpsButton()
        val locked = banner != null
        cameraAdapter.locked = locked
        cameraAdapter.liveMac = if (rtmpStreaming) rtmpRow?.mac else null
        findViewById<View>(R.id.btnRescan).apply { isEnabled = !locked; alpha = if (locked) 0.4f else 1f }
    }

    // ---- Setup Checklist (Screen 0) -----------------------------------------

    private fun isBtEnabled(): Boolean = btAdapter?.isEnabled == true
    private fun isWifiEnabled(): Boolean = try {
        getSystemService(WifiManager::class.java)?.isWifiEnabled == true
    } catch (_: SecurityException) { true }

    private fun hasNearbyPerms(): Boolean = requiredPerms().all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun isSetupReady(): Boolean = isBtEnabled() && isWifiEnabled() && hasNearbyPerms()

    @Suppress("DEPRECATION")
    private fun isVpnActive(): Boolean = runCatching {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        cm.allNetworks.any { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }.getOrDefault(false)

    private fun wireSetupChecklist() {
        findViewById<View>(R.id.setupBtCard).setOnClickListener {
            if (!isBtEnabled()) {
                runCatching { setupBtLauncher.launch(android.content.Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                    .onFailure { runCatching { setupBtLauncher.launch(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) } }
            }
        }
        findViewById<View>(R.id.setupWifiCard).setOnClickListener {
            if (!isWifiEnabled()) {
                val panel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI)
                else android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                runCatching { setupWifiLauncher.launch(panel) }
                    .onFailure { runCatching { setupWifiLauncher.launch(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) } }
            }
        }
        findViewById<View>(R.id.setupPermsCard).setOnClickListener {
            val missing = requiredPerms().filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQ_SETUP_PERMS)
        }
        findViewById<View>(R.id.setupVpnCard).setOnClickListener {
            if (isVpnActive()) {
                runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) }
            }
        }
        findViewById<View>(R.id.btnSetupContinue).setOnClickListener {
            if (!isSetupReady()) return@setOnClickListener
            val ease = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            val shift = 24f * resources.displayMetrics.density
            setupGroup.animate().cancel()
            selectorGroup.animate().cancel()
            selectorGroup.alpha = 0f
            selectorGroup.translationX = shift
            selectorGroup.visibility = View.VISIBLE
            setupGroup.animate()
                .alpha(0f)
                .translationX(-shift * 0.5f)
                .setDuration(180L)
                .setInterpolator(ease)
                .withEndAction {
                    setupGroup.visibility = View.GONE
                    setupGroup.alpha = 1f
                    setupGroup.translationX = 0f
                }
                .start()
            selectorGroup.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(220L)
                .setInterpolator(ease)
                .withEndAction { startCameraScan(select = true) }
                .start()
        }
    }

    private fun renderSetup() {
        val btOn = isBtEnabled()
        val wifiOn = isWifiEnabled()
        val permsOn = hasNearbyPerms()
        val vpnOn = isVpnActive()
        val count = (if (btOn) 1 else 0) + (if (wifiOn) 1 else 0) + (if (permsOn) 1 else 0)
        val pct = (count * 100) / 3
        val ready = count == 3

        findViewById<TextView>(R.id.setupProgressLabel).apply {
            text = if (ready) getString(R.string.setup_progress_done) else getString(R.string.setup_progress_count, count)
            setTextColor(ContextCompat.getColor(this@MainActivity, if (ready) R.color.osmo_green else R.color.osmo_muted))
        }
        findViewById<TextView>(R.id.setupProgressPct).apply {
            text = "$pct%"
            setTextColor(ContextCompat.getColor(this@MainActivity, if (ready) R.color.osmo_green else R.color.osmo_muted))
        }
        findViewById<LinearProgressIndicator>(R.id.setupProgressBar).apply {
            setProgressCompat(pct, true)
            setIndicatorColor(ContextCompat.getColor(this@MainActivity, if (ready) R.color.osmo_green else R.color.osmo_accent))
        }

        fun styleCard(cardId: Int, iconBoxId: Int, iconId: Int, descId: Int, pillId: Int, isOn: Boolean, onDesc: Int, offDesc: Int, onPill: Int, offPill: Int) {
            findViewById<View>(cardId).setBackgroundResource(if (isOn) R.drawable.bg_card_ready else R.drawable.bg_card_neutral)
            findViewById<View>(iconBoxId).setBackgroundResource(if (isOn) R.drawable.bg_icon_box_ready else R.drawable.bg_icon_box)
            findViewById<android.widget.ImageView>(iconId).imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, if (isOn) R.color.osmo_green else R.color.osmo_accent)
            )
            findViewById<TextView>(descId).setText(if (isOn) onDesc else offDesc)
            findViewById<TextView>(pillId).apply {
                text = if (isOn) "✓ ${getString(onPill)}" else getString(offPill)
                setBackgroundResource(if (isOn) R.drawable.bg_pill_green else R.drawable.bg_pill_amber)
                setTextColor(ContextCompat.getColor(this@MainActivity, if (isOn) R.color.osmo_green else R.color.osmo_on_accent))
            }
        }

        styleCard(R.id.setupBtCard, R.id.setupBtIconBox, R.id.setupBtIcon, R.id.setupBtDesc, R.id.setupBtPill,
            btOn, R.string.setup_bt_on, R.string.setup_bt_off, R.string.setup_pill_on, R.string.turn_on)
        styleCard(R.id.setupWifiCard, R.id.setupWifiIconBox, R.id.setupWifiIcon, R.id.setupWifiDesc, R.id.setupWifiPill,
            wifiOn, R.string.setup_wifi_on, R.string.setup_wifi_off, R.string.setup_pill_on, R.string.turn_on)
        styleCard(R.id.setupPermsCard, R.id.setupPermsIconBox, R.id.setupPermsIcon, R.id.setupPermsDesc, R.id.setupPermsPill,
            permsOn, R.string.setup_perms_on, R.string.setup_perms_off, R.string.setup_pill_allowed, R.string.setup_pill_allow)

        // Conditional 4th VPN card: shown only when VPN was active at launch; flips to green "✓ Off" with NO toast.
        val vpnCard = findViewById<View>(R.id.setupVpnCard)
        if (vpnSeenAtStart) {
            vpnCard.visibility = View.VISIBLE
            vpnCard.setBackgroundResource(if (vpnOn) R.drawable.bg_card_neutral else R.drawable.bg_card_ready)
            findViewById<View>(R.id.setupVpnIconBox).setBackgroundResource(if (vpnOn) R.drawable.bg_icon_box else R.drawable.bg_icon_box_ready)
            findViewById<android.widget.ImageView>(R.id.setupVpnIcon).imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, if (vpnOn) R.color.osmo_accent else R.color.osmo_green)
            )
            findViewById<TextView>(R.id.setupVpnTitle).setText(if (vpnOn) R.string.setup_vpn_active_title else R.string.setup_vpn_off_title)
            findViewById<TextView>(R.id.setupVpnDesc).setText(if (vpnOn) R.string.setup_vpn_active_desc else R.string.setup_vpn_off_desc)
            findViewById<TextView>(R.id.setupVpnPill).apply {
                text = if (vpnOn) getString(R.string.setup_pill_turn_off) else "✓ ${getString(R.string.setup_pill_off)}"
                setBackgroundResource(if (vpnOn) R.drawable.bg_pill_amber else R.drawable.bg_pill_green)
                setTextColor(ContextCompat.getColor(this@MainActivity, if (vpnOn) R.color.osmo_on_accent else R.color.osmo_green))
            }
        } else {
            vpnCard.visibility = View.GONE
        }

        findViewById<MaterialButton>(R.id.btnSetupContinue).apply {
            isEnabled = ready
            alpha = if (ready) 1f else 0.45f
        }
    }

    // ---- Choose Device overflow & About sheet -------------------------------

    private fun showChooseDeviceMenu(anchor: View) {
        overflowPopup?.dismiss()
        overflowPopup = ChooseDeviceDialogs.showOverflowMenu(
            activity = this,
            anchor = anchor,
            onToggleLogs = { next ->
                if (next) {
                    startFileLogging()
                    toast("Diagnostic logging on")
                } else {
                    val saved = FileLog.currentFile()
                    stopFileLogging()
                    if (saved != null && saved.exists() && saved.length() > 0) offerToShareLogs(saved)
                }
            },
            onAbout = { ChooseDeviceDialogs.showAboutSheet(this) },
        )
    }

    // ---- Connection Bottom Sheet --------------------------------------------

    private fun showConnectionSheet(modelName: String, ssid: String) = connSheetController.show(modelName, ssid)

    private fun dismissConnectionSheet() = connSheetController.dismiss()

    private fun updateConnectionSheetSteps(pct: Int) = connSheetController.updateSteps(pct)

    private fun selfTestDuml() {
        try {
            val payload = dev.konraditurbe.osmosis.duml.DjiPairMessagePayload("love").encode()
            val msg = DjiMessage(target = 0x0702, id = 0x8092, type = 0x450740, payload = payload)
            val bytes = msg.encode()
            val decoded = DjiMessage.fromBytes(bytes)
            logLine("DUML self-test ok (${bytes.size} B): ${decoded.format()}")
        } catch (t: Throwable) {
            logLine("DUML self-test FAILED: ${t.message}")
        }
    }

    // ---- Scan / permissions -------------------------------------------------

    private data class Cam(val device: BluetoothDevice, val name: String?, val brand: Brand, val rssi: Int, val modelId: Int?, val model: CameraModel)
    private val discovered = LinkedHashMap<String, Cam>()
    private var autoPick: String? = null
    // MAC of a camera launched from a launcher App Shortcut: connect the moment it advertises, no tap
    // (see CameraShortcuts / onHit). Cleared once consumed.
    private var autoPickMac: String? = null

    private fun startCameraScan(select: Boolean, pick: String? = null, lowLatency: Boolean = false) {
        val adapter = btAdapter ?: run { logLine("No Bluetooth adapter."); toast(getString(R.string.no_bluetooth)); return }
        if (!adapter.isEnabled) { promptEnableBluetooth(select, pick); return }
        val missing = requiredPerms().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQ_PERMS)
            return
        }
        autoPick = pick
        connecting = false
        scanBurstActive = true
        main.removeCallbacks(scanBurstEnd)
        main.postDelayed(scanBurstEnd, 3_500L)
        val existing = scanner
        if (existing?.isScanning() != true || existing.isLowLatency() != lowLatency) {
            val s = existing ?: OsmoScanner(adapter, this).also { scanner = it }
            s.start(continuous = true, lowLatency = lowLatency)
        }
        rebuildCameraList()
        if (pick != null) {
            main.postDelayed({
                if (connecting) return@postDelayed
                autoPick?.let { pk ->
                    discovered.values.firstOrNull {
                        (it.name ?: "").contains(pk, true) || it.brand.name.equals(pk, true)
                    }?.let { onCameraChosen(it.device) }
                }
            }, 4000)
        }
    }

    /** Bluetooth is off — scanning would silently find nothing, so ask the user to turn it on and resume
     *  the scan when they return (via [enableBtLauncher]). Falls back to the BT settings screen if the
     *  in-app enable request can't run (e.g. BLUETOOTH_CONNECT not yet granted on API 31+). */
    private fun promptEnableBluetooth(select: Boolean, pick: String?) {
        logLine("Bluetooth is OFF — prompting to enable.")
        AlertDialog.Builder(this)
            .setTitle(R.string.bluetooth_off_title)
            .setMessage(R.string.bluetooth_off_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.turn_on) { _, _ ->
                pendingScan = select to pick
                runCatching { enableBtLauncher.launch(android.content.Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                    .onFailure {
                        logLine("BT enable request failed (${it.javaClass.simpleName}) — opening settings.")
                        runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    }
            }
            .show()
    }

    /** Grouped list for Choose Device: New Devices first, then Previously Connected (in-range sorted first). */
    private fun rebuildCameraList() {
        val scanned = discovered.values.toList()
        val byMac = scanned.associateBy { it.device.address }
        val saved = savedCameras.all()
        val savedMacs = saved.mapTo(HashSet()) { it.mac }
        val savedRows = saved.map { e ->
            val c = byMac[e.mac]
            val smooth = emaRssi[e.mac]?.toInt() ?: c?.rssi ?: -100
            CamRow(e.mac, c?.name ?: e.name,
                c?.model ?: CameraModel.resolve(e.modelId.takeIf { it >= 0 }, e.name, Brand.of(e.mac, e.name, djiCid = e.modelId >= 0)),
                inRange = c != null, saved = true, device = c?.device,
                signalLevel = if (c != null) CameraListAdapter.rssiToLevel(smooth) else 0)
        }.sortedByDescending { it.inRange }
        val newRows = scanned.filter { it.device.address !in savedMacs }.map { c ->
            val smooth = emaRssi[c.device.address]?.toInt() ?: c.rssi
            CamRow(c.device.address, c.name, c.model, inRange = true, saved = false, device = c.device,
                signalLevel = CameraListAdapter.rssiToLevel(smooth))
        }
        camRows = savedRows + newRows

        val listItems = mutableListOf<CamListItem>()
        if (newRows.isNotEmpty()) {
            listItems.add(CamListItem.Header(getString(R.string.section_new_devices), newRows.size))
            newRows.forEach { listItems.add(CamListItem.Row(it)) }
        }
        if (savedRows.isNotEmpty()) {
            listItems.add(CamListItem.Header(getString(R.string.section_prev_connected), savedRows.size))
            savedRows.forEach { listItems.add(CamListItem.Row(it)) }
        }
        cameraAdapter.submit(listItems)
        findDeviceSheet?.let { if (it.isShowing()) it.refresh() }
        selectorHint.text = if (scanBurstActive) getString(R.string.searching_devices) else getString(R.string.auto_scanning)
        scanDot.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(this, if (scanBurstActive) R.color.osmo_accent else R.color.osmo_green)
        )
    }

    private fun onCamRowClick(r: CamRow) {
        // Locked out while a GPS link is bound — tapping the banner is the only way forward.
        if (GpsSyncState.locked) {
            toast(getString(R.string.gps_active_select_blocked))
            return
        }
        // Same link, same problem: an RTMP session owns the BLE GATT, and the camera is on the home
        // network by then, so its AP isn't even reachable. Stop the stream first.
        if (rtmpBusy || rtmpStreaming) {
            toast(getString(R.string.rtmp_stop_first))
            return
        }
        val dev = r.device
        if (dev != null) onCameraChosen(dev)
        else Toast.makeText(this, getString(R.string.camera_not_in_range, r.name ?: r.mac), Toast.LENGTH_SHORT).show()
    }

    /** Swipe menu → Stream: the RTMP form. The stream takes the same BLE link a GPS-sync session holds. */
    private fun onCamRowLivestream(r: CamRow) {
        if (!r.model.livestream) return   // the row only offers it on models that stream; belt and braces
        if (GpsSyncState.locked) {
            toast(getString(R.string.gps_active_select_blocked))
            return
        }
        if (rtmpBusy || rtmpStreaming) {
            toast(getString(R.string.rtmp_stop_first))
            return
        }
        if (r.device == null) {
            Toast.makeText(this, getString(R.string.camera_not_in_range, r.name ?: r.mac), Toast.LENGTH_SHORT).show()
            return
        }
        promptRtmp(r)
    }

    /** Swipe menu → GPS sync: connect over R-SDK (BLE only, no WiFi) via the foreground service. */
    private fun onCamRowGps(r: CamRow) {
        if (!r.model.gpsSync) return   // the row only offers it on R-SDK models; belt and braces
        if (GpsSyncState.locked) {
            toast(getString(R.string.gps_active_select_blocked))
            return
        }
        if (r.device == null && !r.saved) {
            Toast.makeText(this, getString(R.string.camera_not_in_range, r.name ?: r.mac), Toast.LENGTH_SHORT).show()
            return
        }
        // A livestream holds the BLE link GPS sync needs: starting GPS ends it, so ask rather than cut it.
        if (rtmpBusy || rtmpStreaming) {
            AlertDialog.Builder(this)
                .setTitle(R.string.rtmp_stop_for_gps_title)
                .setMessage(R.string.rtmp_stop_for_gps_message)
                .setPositiveButton(R.string.rtmp_stop_button) { _, _ -> startGpsMode(r.mac, r.name ?: r.mac) }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        startGpsMode(r.mac, r.name ?: r.mac)
    }

    /** Forget confirmation opened from Choose Mode ⋮ menu. */
    private fun onCamRowDelete(r: CamRow) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_camera_title, r.model.name))
            .setMessage(R.string.delete_camera_message)
            .setPositiveButton(R.string.delete) { _, _ -> forgetCamera(r) }
            .setNegativeButton(R.string.cancel, null)
            .show()
            .getButton(AlertDialog.BUTTON_POSITIVE)
            .setTextColor(ContextCompat.getColor(this, R.color.osmo_danger))
    }

    /**
     * Forget a saved camera: its entry, its Wi-Fi password and its launcher shortcut. Returns to
     * Choose Device cleanly; a camera still in range reappears under New Devices.
     */
    private fun forgetCamera(r: CamRow) {
        savedCameras.remove(r.mac)
        getSharedPreferences("osmosis", MODE_PRIVATE).edit().remove("pass_${r.mac}").apply()
        logLine("Forgot ${r.name ?: r.mac}")
        CameraShortcuts.refresh(this)
        rebuildCameraList()
    }

    /** Start the R-SDK GPS-sync foreground service for [mac], requesting location/notification perms first. */
    private fun startGpsMode(mac: String, name: String) {
        val need = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = need.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            pendingGpsTarget = mac to name
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQ_GPS_PERMS)
            return
        }
        logLine("GPS sync: connecting R-SDK to $name ($mac)")
        // Cross-flow interlock: free the BLE GATT from any offload session first, so the R-SDK link
        // owns it exclusively. Running both at once is what caused the field disconnections. An RTMP
        // stream holds the same link, so it stops too — the camera is on the home network by then.
        teardownOffload()
        rtmp?.stop()
        GpsService.start(this, mac, name)
        Toast.makeText(this, getString(R.string.gps_sync_starting, name), Toast.LENGTH_LONG).show()
    }

    /** Drop any live WiFi-offload session (BLE GATT + datalink + WiFi request) so the R-SDK GPS flow
     *  can take the camera's single BLE link without contention. Safe to call when nothing is active. */
    private fun teardownOffload(clearProgress: Boolean = true) {
        stopKeepalive()
        main.removeCallbacks(wifiLostCheck)
        dev.konraditurbe.osmosis.net.Highlights.provider = null
        dev.konraditurbe.osmosis.net.PreviewNav.clear()
        // Supersede any datalink worker still running, and close the session it is mid-fetch on.
        // Bumping the generation alone is not enough — that only stops it *publishing* its result,
        // while its socket would keep holding udp/9004 against a camera the next connect is about to
        // handshake with. Closing it here is what actually frees the port.
        datalinkGen.incrementAndGet()
        runCatching { pendingSession?.close() }; pendingSession = null
        datalink?.close(); datalink = null
        apJoiner?.release(); apJoiner = null
        val gatt = gattClient
        gattClient = null
        gatt?.disconnect(); gatt?.close()
        connectionAttempt = null
        bleDroneSerial = null
        offloadMode = false; offloadTriggered = false; connecting = false; loadingManifest = false
        if (::galSkeleton.isInitialized) galSkeleton.hide()
        if (::galLoadBar.isInitialized) hideGalleryLoadBar()
        // A stale datalinkStarted would make the next session's first join look like a rejoin and skip
        // startDatalink entirely, leaving the camera connected with no grid.
        wifiUp = false; datalinkStarted = false; wifiRejoins = 0; resumeDownloadOnRejoin = false
        // close() above cancels the gatt callback, so onDisconnected won't fire to reset these — do it
        // here, or the next camera's pairing/REQ replies get mis-deduped against the last camera's state.
        lastPairStatus = -99; credsRequested = false; activateState = -1; reqSeen.clear()
        if (clearProgress) setConnectProgress(0)
    }

    // ---- RTMP livestream ----------------------------------------------------------------------

    /** Live RTMP session, if any. One at a time: it owns the camera's BLE link while it runs. */
    private var rtmp: RtmpStreamer? = null

    /**
     * Mimo's "Streaming Quality" is a bitrate preset — djictl exposes no quality enum, and these are
     * the DJI app's own ballpark values.
     */
    private val rtmpQualities = linkedMapOf(
        "Smooth — 2500 kbps" to 2500,
        "HD — 4000 kbps" to 4000,
        "High — 6000 kbps" to 6000,
        "Max — 10000 kbps" to 10000,
    )

    /** The phone's current SSID, to save typing. Blank when we can't read it (no location permission). */
    @Suppress("DEPRECATION") // connectionInfo still answers on every API we ship to; the replacement
    private fun currentSsid(): String = try { // needs a NetworkCallback we have no use for here.
        getSystemService(WifiManager::class.java)?.connectionInfo?.ssid
            ?.removeSurrounding("\"")?.takeIf { it != "<unknown ssid>" }.orEmpty()
    } catch (_: SecurityException) {
        ""
    }

    /**
     * The RTMP form: network, URL, resolution, bitrate and stabilization. The camera joins our home
     * network here, so this must not run while an offload session is live — [startRtmp] tears it down.
     *
     * The form only *edits* the saved settings; everything it writes goes to prefs and [startRtmp]
     * reads them back, so the next stream opens on the same settings. Once started, the lockout banner
     * carries the progress and the stop control, as it does for GPS sync.
     */
    private fun promptRtmp(r: CamRow) {
        // Non-null by construction: the swipe menu only offers this for a row with a live device.
        val dev = r.device ?: return
        val prefs = getSharedPreferences("osmosis", MODE_PRIVATE)
        val view = layoutInflater.inflate(R.layout.dialog_rtmp, null)
        val url = view.findViewById<EditText>(R.id.rtmpUrl)
        val ssid = view.findViewById<EditText>(R.id.rtmpSsid)
        val psk = view.findViewById<EditText>(R.id.rtmpPsk)
        val resSpin = view.findViewById<Spinner>(R.id.rtmpResolution)
        val qualSpin = view.findViewById<Spinner>(R.id.rtmpQuality)
        val eisSpin = view.findViewById<Spinner>(R.id.rtmpEis)

        url.setText(prefs.getString("rtmp_url", ""))
        ssid.setText(prefs.getString("rtmp_ssid", currentSsid()))
        psk.setText(prefs.getString("rtmp_psk", ""))

        // Resolution / quality / EIS labels come from the protocol tables, so the dialog can't drift
        // from the bytes on the wire.
        val resolutions = OsmoCommands.STREAM_RESOLUTIONS.keys.toList()
        val qualities = rtmpQualities.keys.toList()
        resSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, resolutions)
        qualSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, qualities)
        val savedRes = prefs.getString("rtmp_res", DEFAULT_STREAM_RESOLUTION)
        val savedQuality = prefs.getString("rtmp_quality", DEFAULT_STREAM_QUALITY)
        resSpin.setSelection(resolutions.indexOf(savedRes).coerceAtLeast(0))
        qualSpin.setSelection(qualities.indexOf(savedQuality).coerceAtLeast(0))

        // djictl only sends SetImageStabilization to an Action 4 / Action 5 Pro; on every other model
        // the camera keeps its own setting, so the picker is inert rather than missing.
        val eisChoices = OsmoCommands.STREAM_EIS.keys.toList()
        eisSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, eisChoices)
        eisSpin.setSelection(eisChoices.indexOf(prefs.getString("rtmp_eis", "Off")).coerceAtLeast(0))
        if (r.model.djiStreamType == CameraModel.DJI_TYPE_NONE) {
            eisSpin.isEnabled = false
            view.findViewById<TextView>(R.id.rtmpEisLabel).text = getString(R.string.rtmp_eis_unsupported)
        }

        val dlg = BlurredBottomSheetDialog(this)
        view.findViewById<TextView>(R.id.rtmpSheetTitle).text = getString(R.string.rtmp_title, r.name ?: r.mac)
        view.findViewById<View>(R.id.btnRtmpStart).setOnClickListener {
            val u = url.text.toString().trim()
            val s = ssid.text.toString().trim()
            when {
                u.isEmpty() -> toast(getString(R.string.rtmp_need_url))
                s.isEmpty() -> toast(getString(R.string.rtmp_need_ssid))
                else -> {
                    prefs.edit()
                        .putString("rtmp_url", u)
                        .putString("rtmp_ssid", s)
                        .putString("rtmp_psk", psk.text.toString())
                        .putString("rtmp_res", resSpin.selectedItem.toString())
                        .putString("rtmp_quality", qualSpin.selectedItem.toString())
                        .putString("rtmp_eis", eisSpin.selectedItem.toString())
                        .apply()
                    dlg.dismiss()
                    startRtmp(r, dev)
                }
            }
        }
        dlg.setContentView(view)
        dlg.show()
    }

    // ---- RTMP session state -------------------------------------------------------------------

    private var rtmpBusy = false
    private var rtmpStreaming = false
    private var rtmpBattery = -1
    private var rtmpHost = ""

    /** What the amber banner says the stream is doing: the streamer's latest step. */
    private var rtmpStep = ""

    /** The camera row the current stream uses: the banner names it, and its row wears the LIVE tag. */
    private var rtmpRow: CamRow? = null

    /** The stream settings the form saved; [startRtmp] reads them back. */
    private fun rtmpPref(key: String, def: String) =
        getSharedPreferences("osmosis", MODE_PRIVATE).getString(key, def).orEmpty()

    /**
     * Kick off the livestream sequence with whatever the dialog last saved. The camera leaves its own
     * AP when it joins the network, which kills every offload path — hence the teardown first, and
     * why stopping the stream is the only clean way back.
     */
    private fun startRtmp(r: CamRow, dev: BluetoothDevice) {
        val ssid = rtmpPref("rtmp_ssid", "")
        val url = rtmpPref("rtmp_url", "")
        val psk = rtmpPref("rtmp_psk", "")
        val resolutionByte = OsmoCommands.STREAM_RESOLUTIONS[rtmpPref("rtmp_res", DEFAULT_STREAM_RESOLUTION)] ?: 0x0A
        val bitrateKbps = rtmpQualities[rtmpPref("rtmp_quality", DEFAULT_STREAM_QUALITY)] ?: 6000
        val eisByte = if (r.model.djiStreamType == CameraModel.DJI_TYPE_NONE) null
            else OsmoCommands.STREAM_EIS[rtmpPref("rtmp_eis", "Off")]
        rtmpHost = url.substringAfter("//").substringBefore("/")
        rtmpRow = r
        rtmp?.stop()
        // The stream takes the camera off its AP, so the media grid behind us is dead anyway. Switch
        // first (it also does the teardown) so the user watches the BLE progress in the banner, not a
        // grid that can no longer load.
        switchToSelector()
        logLine("RTMP: ${r.name ?: r.mac} -> \"$ssid\", ${url.substringBefore('?')} @ ${bitrateKbps}kbps")
        val settings = RtmpStreamer.StreamSettings(
            ssid = ssid,
            psk = psk,
            url = url,
            resolutionByte = resolutionByte,
            bitrateKbps = bitrateKbps,
            // Mimo exposes no frame-rate setting; 30 is its default and djictl's.
            fpsByte = OsmoCommands.STREAM_FPS_30,
            eisByte = eisByte,
            action5Pro = r.model.djiStreamType == CameraModel.DJI_TYPE_ACTION5_PRO,
            pin = pinOverride ?: r.model.pairingToken,
            identifier = if (r.model.isDrone) {
                DronePairing.identifier(getSharedPreferences("osmosis", MODE_PRIVATE))
            } else {
                DjiPairMessagePayload.DEFAULT_IDENTIFIER
            },
        )
        rtmpBusy = true
        rtmpStreaming = false
        rtmpBattery = -1
        rtmp = RtmpStreamer(this, rtmpListenerFor(++rtmpSession))
        rtmpStep = getString(R.string.rtmp_starting, ssid)
        renderLock()
        logLine("RTMP: starting…")
        rtmp?.start(dev, settings)
    }

    /** Bumped per session so a previous streamer's late callbacks can't drive the current banner. */
    private var rtmpSession = 0

    /**
     * A fresh listener per session: [startRtmp] ends the previous streamer first, and its queued
     * `onDone` would otherwise land after the new one started and clear the banner.
     */
    private fun rtmpListenerFor(session: Int) = object : RtmpStreamer.Listener {
        private fun live() = session == rtmpSession

        override fun onLog(s: String) = logLine(s)

        override fun onStep(step: String) {
            main.post {
                if (!live()) return@post
                rtmpStep = step
                renderLock()
            }
        }

        override fun onStreaming() {
            main.post {
                if (!live()) return@post
                rtmpBusy = false
                rtmpStreaming = true
                renderLock()
            }
        }

        override fun onBattery(pct: Int) {
            main.post {
                if (!live()) return@post
                rtmpBattery = pct
                renderLock()
            }
        }

        override fun onDone(reason: String) {
            main.post {
                if (!live()) return@post
                rtmpBusy = false
                rtmpStreaming = false
                rtmpBattery = -1
                renderLock()
                // The banner goes with the session, so say how it ended (a stop, or why it failed).
                toast(reason)
                // The link is released by now, so the camera is advertising again — rescan so the list
                // marks it in range and it can be tapped for media without restarting the app.
                if (!isFinishing && !isDestroyed) startCameraScan(select = true)
            }
        }
    }

    private fun updateKeepScreenOn() {
        val keepOn = connecting || downloadRunning || (offloadMode && !wifiUp)
        val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (keepOn) window.addFlags(flag) else window.clearFlags(flag)
    }

    private fun switchToGrid() {
        selectorGroup.animate().cancel()
        gridGroup.animate().cancel()
        androidx.transition.TransitionManager.endTransitions(findViewById(R.id.mainRoot))
        androidx.transition.TransitionManager.endTransitions(selectorGroup as android.view.ViewGroup)
        connectBar.visibility = View.GONE
        dismissConnectionSheet()
        showTab(activeTab)

        if (gridGroup.visibility != View.VISIBLE) {
            val ease = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            val shift = 24f * resources.displayMetrics.density
            gridGroup.alpha = 0f
            gridGroup.translationX = shift
            gridGroup.visibility = View.VISIBLE
            gridGroup.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(220L)
                .setInterpolator(ease)
                .withEndAction {
                    selectorGroup.visibility = View.GONE
                    selectorGroup.alpha = 1f
                    selectorGroup.translationX = 0f
                }
                .start()
        } else {
            selectorGroup.visibility = View.GONE
            gridGroup.alpha = 1f
            gridGroup.translationX = 0f
        }
        updateKeepScreenOn()
    }

    private fun switchToSelector(force: Boolean = false) {
        if (!force && (downloadRunning || downloadPaused)) {
            AlertDialog.Builder(this)
                .setTitle("Stop active download?")
                .setMessage("Disconnecting from the camera will cancel your active download. Finished files stay saved on your phone.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Disconnect") { _, _ ->
                    cancelDownloadRequested = true
                    pauseDownloadRequested = false
                    dev.konraditurbe.osmosis.net.DownloadService.cancel(this)
                    switchToSelector(force = true)
                }
                .show()
            return
        }
        cleanupDownloadOnDisconnect()
        // Returning to the overview must fully release the current camera — GATT, datalink, WiFi binding,
        // AND the 1 Hz BLE keepalive. Leaving the old GATT connected (+ keepalive pinging it) kept the
        // camera from re-advertising ("not available" on rescan) and wedged the next camera's connect on
        // its first GATT step. teardownOffload is null-safe/idempotent, so redundant callers are fine.
        teardownOffload()
        activeTab = HomeTab.GALLERY
        homeGroup.visibility = View.GONE
        main.removeCallbacks(homeSlideRunnable)
        selectorGroup.animate().cancel()
        gridGroup.animate().cancel()
        androidx.transition.TransitionManager.endTransitions(findViewById(R.id.mainRoot))

        if (selectorGroup.visibility != View.VISIBLE) {
            val ease = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            val shift = 24f * resources.displayMetrics.density
            selectorGroup.alpha = 1f
            selectorGroup.translationX = 0f
            selectorGroup.visibility = View.VISIBLE
            gridGroup.animate()
                .alpha(0f)
                .translationX(shift)
                .setDuration(190L)
                .setInterpolator(ease)
                .withEndAction {
                    gridGroup.visibility = View.GONE
                    gridGroup.alpha = 1f
                    gridGroup.translationX = 0f
                }
                .start()
        } else {
            gridGroup.visibility = View.GONE
            selectorGroup.alpha = 1f
            selectorGroup.translationX = 0f
        }
        updateKeepScreenOn()
        startCameraScan(select = true)
    }

    private fun safeName(d: BluetoothDevice): String? = try { d.name } catch (_: SecurityException) { null }

    private fun onCameraChosen(device: BluetoothDevice, unrecognizedConfirmed: Boolean = false) {
        if (dev.konraditurbe.osmosis.rsdk.GpsSyncState.locked) {
            toast(getString(R.string.gps_stop_before_browse))
            return
        }
        val cam = discovered[device.address]
        val name = cam?.name ?: safeName(device)
        val brand = cam?.brand ?: Brand.of(device.address, name)
        val model = cam?.model ?: CameraModel.resolve(null, name, brand)
        if (!model.recognized && !unrecognizedConfirmed) {
            warnUnrecognized(device, name, cam?.modelId)
            return
        }
        currentBrand = brand
        currentModel = model
        currentModelId = cam?.modelId
        currentAddress = device.address
        offloadSsid = name ?: "camera"
        // Pairing token is per-device: a drone only releases its WiFi creds to "DJI FLY", cameras to
        // "osmo". An explicit `--es pin` (pinOverride) still wins, for testing.
        pairPin = pinOverride ?: currentModel.pairingToken
        // No up-front password prompt: the camera hands us the passphrase over BLE after pairing
        // (see onPaired). savedPassFor seeds the fallback for models that don't expose it.
        connectAndOffload(device)
    }

    /** Neither the advert id nor the name matched: the camera defaults are a guess, so say so first. */
    private fun warnUnrecognized(device: BluetoothDevice, name: String?, modelId: Int?) {
        val label = name ?: device.address
        logLine("unrecognized model: $label (${device.address}) id=" +
            (modelId?.let { "0x%04x".format(it) } ?: "none") + " — asking before connecting")
        AlertDialog.Builder(this)
            .setTitle(R.string.unrecognized_model_title)
            .setMessage(getString(R.string.unrecognized_model_message, label))
            .setNegativeButton(R.string.cancel) { _, _ -> logLine("unrecognized model: cancelled") }
            .setPositiveButton(R.string.connect_anyway) { _, _ ->
                logLine("unrecognized model: connecting anyway with the generic camera defaults")
                onCameraChosen(device, unrecognizedConfirmed = true)
            }
            .show()
    }

    private fun connectAndOffload(device: BluetoothDevice) {
        scanner?.stop()
        main.removeCallbacks(scanBurstEnd)
        scanBurstActive = false
        teardownOffload(clearProgress = false)   // fully release any prior camera (GATT, datalink, WiFi, keepalive) first —
                            // a leaked GATT/keepalive from the last camera otherwise stalls this connect
        offloadPass = savedPassFor(device.address)
        offloadMode = true
        offloadTriggered = false
        disconnectHandled = false
        credsRequested = false
        activateState = -1
        wpa3FallbackDone = false
        connecting = true
        connectBar.visibility = View.GONE
        showConnectionSheet(currentModel.name, offloadSsid)
        setConnectProgress(3) // tap → connecting
        logLine("OFFLOAD [$currentBrand] $offloadSsid (${device.address})")
        beginConnection()
        // No wake broadcast here: an HCI snoop of Mimo waking a sleeping Nano showed it never
        // advertises. The sleeping camera keeps advertising ADV_IND itself, and Mimo simply connects
        // and drives it with DUML (0x00/0x2b -> pair -> 0x53/0x10). That's the sequence we follow in
        // onReady/onPaired. (DJI also documents a 'WKP' wake *broadcast*; an HCI snoop proved Mimo
        // never advertises, so it isn't used here — see MEDIA_PROTOCOL.md § "Waking a sleeping camera".)
        lateinit var gc: GattClient
        gc = GattClient(this, object : GattClient.Listener {
            override fun onReady(gatt: GattClient) = onGattReady(gatt)
            override fun onLog(s: String) = logLine(s)
            override fun onNotification(sourceChar: java.util.UUID, raw: ByteArray, parsed: DjiMessage?) =
                onGattNotification(gc, sourceChar, raw, parsed)
            override fun onDisconnected() = onGattDisconnected(gc)
        })
        gattClient = gc
        gc.connect(device)
    }

    /** Password is stored per-camera (by MAC). No global fallback — that would leak one camera's
     *  password to another (e.g. the Nano's onto the Xtra). */
    private fun savedPassFor(addr: String): String =
        getSharedPreferences("osmosis", MODE_PRIVATE).getString("pass_$addr", "") ?: ""

    /** Per-camera password capture (keyed by MAC). SSID comes from the BLE device name. */
    /**
     * Shown instead of the password prompt when the camera reports it has never been activated
     * ([saysNotActivated]) — it keeps its WiFi off, so there is no network any password would reach.
     *
     * There is no Activate button because there is nothing we could put behind it: activation is a
     * challenge-response the camera answers only to DJI's servers (0x00/0x32, see the protocol map),
     * so pointing at Mimo is the honest answer rather than a placeholder.
     */
    private fun showNotActivated() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.camera_not_activated_title, pillName()))
            .setMessage(R.string.camera_not_activated_message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun promptPasswordFor(addr: String, onSaved: () -> Unit) {
        val prefs = getSharedPreferences("osmosis", MODE_PRIVATE)
        val input = EditText(this).apply {
            setHint(R.string.wifi_password_hint); setText(savedPassFor(addr)); setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.wifi_password_for, offloadSsid))
            .setMessage(R.string.wifi_password_message)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val p = input.text.toString().trim()
                if (p.isEmpty()) { logLine("Password empty — not saved."); return@setPositiveButton }
                prefs.edit().putString("pass_$addr", p).apply()
                onSaved()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun requiredPerms(): List<String> =
        if (Build.VERSION.SDK_INT >= 31) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_GPS_PERMS) {
            val target = pendingGpsTarget; pendingGpsTarget = null
            if (target != null && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                startGpsMode(target.first, target.second)
            } else logLine("GPS sync: location permission denied.")
            return
        }
        if (requestCode == REQ_SETUP_PERMS) {
            renderSetup()
            findDeviceSheet?.let { sheet ->
                if (sheet.isShowing()) {
                    sheet.refresh()
                    if (isSetupReady()) startCameraScan(select = false)
                }
            }
            return
        }
        if (requestCode != REQ_PERMS) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            startCameraScan(select = true)
        } else {
            logLine("Permissions denied — cannot scan.")
        }
    }

    // ---- WiFi manifest flow -------------------------------------------------

    /**
     * Paired — fetch the camera's WiFi SSID + passphrase over BLE (0x07/0x07, 0x07/0x0e) so no manual
     * entry is needed. The replies land in [onNotification] and drive the join. If the model doesn't
     * answer (older cameras), a fallback timer uses the saved password or prompts. Called once.
     */
    /**
     * The identity half of SetPairingPIN: DJI Fly's for a drone, the generic one for a camera. Both
     * call sites (first write + retry) must agree — a device keys its remembered approval on this
     * string, so two writes with different identities read as two different apps asking to pair.
     */
    private fun pairIdentity(): String =
        if (currentModel.isDrone) DronePairing.identifier(getSharedPreferences("osmosis", MODE_PRIVATE))
        else dev.konraditurbe.osmosis.duml.DjiPairMessagePayload.DEFAULT_IDENTIFIER

    /**
     * Prompt the user to confirm the pairing on the device.
     *
     * A camera says so on its own screen, so words are enough. A drone has no screen — the user has to
     * find one unlabelled button on the back of an aircraft they may have just unboxed — so it gets the
     * illustration, with the button blinking the same blue the aircraft's own lights use.
     */
    private fun showPairingApproval() {
        if (isFinishing || isDestroyed) return
        pairingAlert?.dismiss()
        val b = AlertDialog.Builder(this)
            .setTitle(getString(R.string.pairing_approval_title, currentModel.name))
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> gattClient?.disconnect() }
        if (currentModel.isDrone) {
            val view = layoutInflater.inflate(R.layout.dialog_drone_approval, null)
            view.findViewById<TextView>(R.id.approvalText).text = getString(R.string.drone_approval_message)
            startPowerBlink(view.findViewById(R.id.powerBlink))
            b.setView(view)
        } else {
            b.setMessage(R.string.pairing_approval_message)
        }
        pairingAlert = b.show()
    }

    /**
     * Pulse the blue power-button overlay while the dialog is up: a slow fade in/out that reads as the
     * button waiting to be pressed, matching the aircraft's own LEDs.
     *
     * Held so [dismissPairingApproval] can cancel it — an infinite animator on a detached view keeps
     * the view (and this Activity) reachable, and would otherwise outlive the dialog.
     */
    private var powerBlink: android.animation.Animator? = null

    private fun startPowerBlink(target: View) {
        powerBlink?.cancel()
        powerBlink = android.animation.ObjectAnimator.ofFloat(target, View.ALPHA, 1f, 0.15f).apply {
            duration = 900
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun dismissPairingApproval() {
        powerBlink?.cancel(); powerBlink = null
        pairingAlert?.dismiss(); pairingAlert = null
    }

    private fun postForGatt(gatt: GattClient, delayMs: Long = 0, action: () -> Unit) {
        main.postDelayed({
            if (gattClient === gatt && offloadMode && !isFinishing && !isDestroyed) action()
        }, delayMs)
    }

    private fun requestWifiSsid(gatt: GattClient, early: Boolean) {
        val attempt = connectionAttempt ?: return
        if (offloadTriggered || attempt.ssidReceived || (early && attempt.ssidQuerySent)) return
        attempt.ssidQuerySent = gatt.writeCommand(
            dev.konraditurbe.osmosis.duml.OsmoCommands.wifiQuery(0x07, id = 0x8007)
        )
    }

    private fun requestWifiPassword(gatt: GattClient, early: Boolean) {
        val attempt = connectionAttempt ?: return
        if (offloadTriggered || (early && attempt.passwordQuerySent)) return
        attempt.passwordQuerySent = gatt.writeCommand(
            dev.konraditurbe.osmosis.duml.OsmoCommands.wifiQuery(0x0E, id = 0x800E)
        )
    }

    private fun onPaired(gatt: GattClient) {
        // GATT notifications are dispatched straight off the BluetoothGattCallback, which is not
        // guaranteed to be the main thread — GattClient says as much, and `showPairingApproval` is
        // already posted for that reason. Everything below touches dialogs, animators and Activity
        // state, so hop first.
        //
        // This was load-bearing, not hygiene: `dismissPairingApproval` cancels the blink animator, and
        // ValueAnimator.cancel() throws AndroidRuntimeException outright on a thread with no Looper.
        // It threw before the dismiss AND before the credentials request, so a drone that had just
        // been approved sat with the dialog still up and the flow dead — recoverable only by
        // cancelling and reconnecting, which then took the silent already-paired path.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            logLine("onPaired: hopping to main from \"${Thread.currentThread().name}\"")
            postForGatt(gatt) { onPaired(gatt) }
            return
        }
        if (gattClient !== gatt) return
        dismissPairingApproval()
        if (!offloadMode || credsRequested) return
        credsRequested = true
        connectionAttempt?.mark("ble_paired")
        logLine("Paired — running Mimo's post-pair sequence, then reading WiFi creds…")
        // Paced writes: fff5 is write-without-response, so back-to-back frames drop, and an immediate
        // one also races the pairing-approval ACK. Order + spacing mirror the Mimo HCI snoop:
        //   0x53/0x10 -> (creds) 0x07/0x07 -> 0x07/0x0e
        // 0x53/0x10 is the one that matters: the camera answers 01 00 00 00 and wakes.
        val c = dev.konraditurbe.osmosis.duml.OsmoCommands
        postForGatt(gatt, 100) {
            gatt.writeCommand(c.session5310())
            logLine("sent 0x53/0x10 (wake)")
        }
        if (currentModel.isDrone) DronePairing.sendBleSetup(
            write = { f -> gatt.writeCommand(f) },
            schedule = { delay, action -> postForGatt(gatt, delay, action) },
            log = ::logLine,
        )
        // These scheduled writes also recover from an unanswered early request.
        postForGatt(gatt, 900) { requestWifiSsid(gatt, early = false) }
        postForGatt(gatt, 1400) { requestWifiPassword(gatt, early = false) }
        postForGatt(gatt, 4500) {
            if (offloadTriggered) return@postForGatt
            val addr = currentAddress
            // A camera that has never been activated keeps its WiFi off — there is no AP to join and no
            // password that would help — and it says so itself, in the 0x00/0x32 state push read below.
            // Show what's actually wrong rather than a password prompt for a network that doesn't exist.
            if (saysNotActivated()) {
                logLine("Camera is ${activateStateName(activateState)} — it has never been activated, so it has no WiFi AP to join.")
                showNotActivated()
                return@postForGatt
            }
            when {
                offloadPass.isNotEmpty() -> { logLine("No BLE creds — using the saved password."); maybeStartOffload() }
                addr != null -> {
                    logLine("No BLE creds — asking for the password.")
                    promptPasswordFor(addr) {
                        if (gattClient === gatt) {
                            offloadPass = savedPassFor(addr)
                            maybeStartOffload()
                        }
                    }
                }
            }
        }
    }

    /** Parse a `[status:1][PackString]` reply (0x07/0x07 SSID, 0x07/0x0e password): status byte, then
     *  a length-prefixed string. Ignore error replies and malformed values. */
    private fun parseStatusPackString(p: ByteArray): String? {
        if (p.size < 2 || p[0].toInt() != 0) return null
        val len = p[1].toInt() and 0xFF
        if (2 + len > p.size) return null
        return String(p, 2, len, Charsets.US_ASCII)
    }

    private fun maybeStartOffload(freshCredentials: Boolean = false) {
        val gatt = gattClient ?: return
        if (!offloadMode || offloadTriggered) return
        offloadTriggered = true
        connectionAttempt?.mark(if (freshCredentials) "ble_credentials_ready" else "credentials_fallback")
        setConnectProgress(28) // paired → waking the AP
        // The wake/AP now comes from the session sequence in onPaired() (0x00/0x2b to 0xF0, then
        // 0x53/0x10 to 0x1C). ConnectToWiFi (0x07/0x47) is NOT in Mimo's flow at all and correlated
        // with a sleeping camera terminating the link (status=19), so it's only a fallback for
        // models that never surfaced creds over BLE.
        if (offloadPass.isEmpty()) {
            logLine("OFFLOAD: no BLE creds — falling back to ConnectToWiFi(0x07/47)")
            gattClient?.writeCommand(
                dev.konraditurbe.osmosis.duml.OsmoCommands.connectWifi(offloadSsid, offloadPass)
            )
        } else {
            logLine("OFFLOAD: paired -> AP up via the session sequence (0x00/0x2b + 0x53/0x10)")
        }
        // DEBUG (`--ez nojoin true`): assume the phone is ALREADY on the camera/drone AP via Android's
        // own WiFi settings, and skip WifiNetworkSpecifier + bindProcessToNetwork entirely.
        //
        // This exists to make the session capturable. PCAPdroid captures through a VPN interface, but
        // bindProcessToNetwork pins our sockets to the AP network and bypasses that VPN — so a VPN-mode
        // capture sees none of our traffic (and on this tablet the bind then fails outright, killing the
        // datalink). Joining the AP normally makes it the DEFAULT route, so our traffic goes through the
        // VPN, gets captured, and still reaches the drone.
        if (noJoin) {
            logLine("OFFLOAD: --ez nojoin — skipping the WiFi join, using the current default network")
            postForGatt(gatt, 1500) { startDatalink() }
            return
        }
        // Android can already search for the AP while it finishes waking (upstream #63).
        // Keep the safe 3s settle when using fallback credentials.
        if (connectionAttempt?.startup?.fast == true && freshCredentials) promptWifiConsent(offloadSsid, offloadPass)
        else postForGatt(gatt, 3000) { promptWifiConsent(offloadSsid, offloadPass) }
    }

    /** Kick off the camera Wi-Fi join. Android's own WifiNetworkSpecifier consent popup is explanatory
     *  enough, so there's no app heads-up first — we only intervene if the *phone's* Wi-Fi is off (the
     *  join fails silently otherwise), routing the user to enable it and resuming here. */
    private fun promptWifiConsent(ssid: String, pass: String) {
        if (isFinishing || isDestroyed) return
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as? android.net.wifi.WifiManager
        if (wifi != null && !wifi.isWifiEnabled) { promptEnableWifi(); return }
        startWifiFlow(ssid, pass)
    }

    /** The phone's Wi-Fi is off, so the join would fail — send the user to turn it on. Apps can't enable
     *  Wi-Fi programmatically since Android 10, so open the slide-up Wi-Fi panel (settings on older); on
     *  return [wifiPanelLauncher] re-checks and continues the join. */
    private fun promptEnableWifi() {
        logLine("Wi-Fi is OFF — prompting to enable before the camera join.")
        AlertDialog.Builder(this)
            .setTitle(R.string.wifi_off_title)
            .setMessage(R.string.wifi_off_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.turn_on_wifi) { _, _ ->
                val intent = if (Build.VERSION.SDK_INT >= 29)
                    android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI)
                else android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                runCatching { wifiPanelLauncher.launch(intent) }
                    .onFailure { runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)) } }
            }
            .setCancelable(false)
            .show()
    }

    private fun startWifiFlow(ssid: String, pass: String) {
        apJoiner?.release() // release any prior request so only one WiFi specifier is pending
        setConnectProgress(35) // requesting the WiFi join
        logLine("WiFi flow: ssid=\"$ssid\" passLen=${pass.length}")
        val attempt = connectionAttempt ?: beginConnection()
        attempt.mark("wifi_requested")
        datalinkStarted = false; wifiRejoins = 0; resumeDownloadOnRejoin = false
        cameraBindFailure = null; cameraUnreachable = false
        lateinit var joiner: ApJoiner
        joiner = ApJoiner(this, object : ApJoiner.Listener {
            override fun onLog(s: String) = logLine(s)
            override fun onFailed(reason: String) {
                logLine(reason)
                main.post {
                    if (apJoiner !== joiner) return@post
                    attempt.mark("wifi_join_failed")
                    onWifiJoinFailed()
                }
            }
            // Both callbacks arrive on a ConnectivityManager thread; hop to main so the download /
            // AP-loss flags stay single-threaded and the check-and-set in onDownloadClicked is safe.
            override fun onNetwork(network: Network, link: LinkProperties?, bindFailure: BindFailure?) {
                val ip4 = link?.linkAddresses?.map { it.address }
                    ?.firstOrNull { it is java.net.Inet4Address }
                // Logged because every request goes to a hardcoded 192.168.2.1: a camera network
                // whose gateway is anything else would fail the same way an unbound process does.
                val gateway = link?.routes
                    ?.firstOrNull { it.isDefaultRoute && it.gateway is java.net.Inet4Address }
                    ?.gateway?.hostAddress
                main.post {
                    if (apJoiner !== joiner) return@post
                    wifiUp = true
                    main.removeCallbacks(wifiLostCheck)
                    cameraBindFailure = bindFailure
                    // A second onAvailable is a rejoin. Do NOT re-run startDatalink: it would re-fetch
                    // the whole manifest and rebuild the grid, throwing away the user's queue and
                    // scroll position mid-transfer. Downloads only need HTTP, which the rebind in
                    // onAvailable has just restored.
                    if (datalinkStarted) {
                        logLine("WiFi: rejoined (ip=${ip4?.hostAddress}) — grid kept; " +
                            "list/delete/paging may need a fresh Offload")
                        maybeResumeAfterRejoin()
                        return@post
                    }
                    datalinkStarted = true
                    attempt.mark("wifi_available")
                    setConnectProgress(58) // WiFi joined + bound
                    gattClient?.setConnectionPriority(android.bluetooth.BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
                    logLine("WiFi link: ip=${ip4?.hostAddress} gateway=$gateway")
                    // Keep the 4-step connection sheet open through session setup & media list loading
                    // so Gallery opens directly populated with real tiles (no blank skeleton flash).
                    loadingManifest = true
                    galSwipeRefresh.isRefreshing = false
                    galSwipeRefresh.isEnabled = false
                    galEmptyWrap.visibility = View.GONE
                    startDatalink()
                }
            }
            override fun onLost() {
                main.post {
                    if (apJoiner !== joiner) return@post
                    wifiUp = false
                    if (!offloadMode) return@post
                    // A rejoin restores HTTP for a grid that has a live session behind it. Here nothing
                    // ever answered, so it would only bring back an AP we cannot talk to (#32).
                    if (cameraUnreachable) {
                        logLine("WiFi: AP gone — not rejoining, the camera never answered over it")
                        return@post
                    }
                    // Remember to pick the transfer back up: the in-flight run is about to fail out
                    // with ENONET and its own resume loop can't help — with no network it moves zero
                    // bytes, trips the "no progress" guard, and pauses on the first attempt.
                    if (downloadRunning) resumeDownloadOnRejoin = true
                    if (gridGroup.visibility == View.VISIBLE) {
                        // Fail fast instead of waiting 5-15s for the BLE supervision timeout:
                        // give the quick rejoin ~1.5s, and if Wi-Fi is still gone, disconnect cleanly.
                        main.removeCallbacks(wifiLostCheck)
                        main.postDelayed(wifiLostCheck, 1_500L)
                    }
                    if (wifiRejoins >= MAX_WIFI_REJOINS) {
                        logLine("WiFi: AP gone and $MAX_WIFI_REJOINS rejoin attempts used")
                        if (gridGroup.visibility == View.VISIBLE) {
                            handleCameraDisconnected("Wi-Fi AP lost")
                        }
                        return@post
                    }
                    wifiRejoins++
                    logLine("WiFi: AP gone — rejoining (attempt $wifiRejoins/$MAX_WIFI_REJOINS)")
                    if (apJoiner?.rejoin() != true) logLine("WiFi: nothing to rejoin")
                }
            }
        })
        apJoiner = joiner
        val useWpa3 = currentModel.wpa3 && !wpa3FallbackDone
        joiner.join(ssid, pass, useWpa3)
    }

    private data class MediaListing(val session: MediaSession, val files: List<CameraFile>)

    /** Open the datalink and fetch the media list. Split out of the join callback so the `nojoin`
     *  debug path can run it against whatever network is already current. */
    private fun startDatalink() {
        val attempt = connectionAttempt ?: return
        val gen = datalinkGen.incrementAndGet()
        val model = attempt.model
        val serial = bleDroneSerial
        attempt.mark("datalink_started")
        Thread {
            fun open(profile: DatalinkProfile): MediaListing? {
                if (gen != datalinkGen.get()) return null
                logLine("=== media list [${model.name}] via udp/${profile.port} (poke=${profile.tcpPoke}) ===")
                val session = if (profile.isDrone) {
                    DroneSession(::logLine, knownSerial = serial)
                } else {
                    val startup = if (profile == model.datalink) attempt.startup else OffloadStartup.STANDARD
                    CameraSession(::logLine, profile, startup, onConnectStage = attempt::mark)
                }
                session.onStatus = { s -> main.post { onCameraStatus(s) } }
                session.onFetchProgress = { fp -> setConnectProgress(60 + fp * 38 / 100) } // 60→98
                // Teardown must be able to close the socket during the blocking fetch.
                pendingSession = session
                val files = runCatching { session.fetchFileList("192.168.2.1") }
                    .getOrElse { t ->
                        // Message alone is not enough: a 2026-12-19 log carried only
                        // "length=16052; index=16052" — a runtime-level message that is not
                        // even in this codebase — and there was no way to tell WHICH of the
                        // decoder's bounds checks fired. Class + frames, while it is fresh.
                        logLine("datalink error: ${t::class.java.name}: ${t.message}")
                        t.stackTrace.take(15).forEach { logLine("    at $it") }
                        lastDatalinkError = "${t::class.java.simpleName}: ${t.message}"
                        emptyList()
                    }
                if (gen != datalinkGen.get()) {
                    logLine("datalink: this connect was superseded by a newer one — dropping its session")
                    runCatching { session.close() }
                    return null
                }
                return MediaListing(session, files)
            }

            if (gen != datalinkGen.get()) return@Thread
            datalink?.close()
            lastDatalinkError = null
            val primary = model.datalink
            val first = open(primary) ?: return@Thread
            // An empty card is a successful connection. Only a missing handshake warrants a retry.
            val alt = primary.alternate
            val (dl, files) = if (!first.session.handshakeOk && alt != null) {
                logLine("datalink: nothing answered on udp/${primary.port} — trying udp/${alt.port}")
                runCatching { first.session.close() }
                open(alt) ?: return@Thread
            } else first

            try {
                pendingSession = null
                datalink = dl
                dev.konraditurbe.osmosis.net.Highlights.provider = { h -> dl.getHighlights(h) }
                // Even with no files, keep the AP up and poll status while the grid is open.
                val reached = dl.handshakeOk
                if (reached) dl.startKeepAlive()
                storageForBit.clear()
                val fixed = applyStorageAndSort(files)
                logLine("MANIFEST: ${fixed.size} files — " +
                    fixed.groupBy { it.storage }.entries.sortedBy { it.key }
                        .joinToString(", ") { (s, list) -> "storage=$s (${list.size} files)" } +
                    (if (dl.moreAvailable) " · more on scroll" else ""))
                main.post {
                    if (gen != datalinkGen.get()) return@post
                    showGrid(fixed, reached = reached)
                    attempt.mark(if (reached) "gallery_ready" else "datalink_failed")
                }
            } catch (t: Throwable) {
                logLine("datalink finalize error: ${t::class.java.name}: ${t.message}")
                lastDatalinkError = "${t::class.java.simpleName}: ${t.message}"
                main.post {
                    if (gen == datalinkGen.get() && !isFinishing && !isDestroyed) {
                        showGrid(emptyList(), reached = false)
                    }
                }
            }
        }.start()
    }

    /**
     * WiFi join failed (WifiNetworkSpecifier `onUnavailable` — wrong password, AP down, or the user
     * dismissed the system dialog; Android can't tell them apart). If we joined with a *saved*
     * password, the usual cause is a stale one — the camera was factory-reset and regenerated it — so
     * offer to re-enter it and retry, instead of silently stranding the saved camera. The AP is still
     * up from the ConnectToWiFi we just sent, so retrying the join alone (no re-pair) works once the
     * password is right. First-time cameras (no saved password) already prompt up front, so there's
     * nothing stale to fix — just leave the user on the selector.
     */
    private fun onWifiJoinFailed() {
        if (isFinishing || isDestroyed) return
        // A WPA3 AP (the 360) that won't SAE-join on this phone: retry the same join as WPA2 once,
        // silently, before falling through to the password dialog. If the 360 is actually WPA2 this
        // also self-corrects the model table's guess.
        if (currentModel.wpa3 && !wpa3FallbackDone) {
            wpa3FallbackDone = true
            logLine("WiFi: WPA3 join failed — retrying \"$offloadSsid\" as WPA2")
            startWifiFlow(offloadSsid, offloadPass)
            return
        }
        setConnectProgress(0)
        val addr = currentAddress ?: return
        if (savedPassFor(addr).isEmpty()) return
        // If we already tried BOTH securities (WPA3 then the WPA2 fallback) and still failed, the
        // password is almost certainly fine — it's the phone not joining this AP's Wi-Fi security.
        // Don't send the user chasing a password that isn't the problem (as the 360 did before).
        val bothSecuritiesTried = currentModel.wpa3 && wpa3FallbackDone
        val message = if (bothSecuritiesTried) getString(R.string.wifi_join_failed_wpa_message, offloadSsid)
        else getString(R.string.wifi_join_failed_message)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.couldnt_join_wifi, offloadSsid))
            .setMessage(message)
            .setPositiveButton(R.string.reenter_password) { _, _ ->
                promptPasswordFor(addr) {
                    offloadPass = savedPassFor(addr)
                    logLine("Retrying Wi-Fi join with the updated password…")
                    startWifiFlow(offloadSsid, offloadPass)
                }
            }
            .setNegativeButton(R.string.back_to_cameras) { _, _ -> switchToHome(force = true) }
            .setCancelable(false)
            .show()
    }

    /**
     * The phone joined the camera's Wi-Fi, but nothing answered the datalink on either port. Says so,
     * instead of reporting an empty camera. When Android also refused to bind us to that network, that
     * refusal is the cause (#32), and it is the user's to fix: a VPN, ad blocker or firewall app.
     */
    private fun reportUnreachable() {
        cameraUnreachable = true
        if (isFinishing || isDestroyed) return
        val bind = cameraBindFailure
        if (bind == null) {
            logLine("No media listed: the camera never answered over Wi-Fi, so this says nothing about its card.")
            toast(getString(R.string.camera_unreachable, pillName()))
            return
        }
        logLine("No media listed: nothing reached the camera, because Android would not route this app " +
            "over its network (${bind.describe()}).")
        AlertDialog.Builder(this)
            .setTitle(R.string.camera_network_blocked_title)
            .setMessage(getString(R.string.camera_network_blocked_message, offloadSsid))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ---- media grid + download ---------------------------------------------

    /** @param reached false when the datalink never handshook, so an empty [files] means "unreachable",
     *  not "empty camera". */
    private fun showGrid(files: List<CameraFile>, preserveFilters: Boolean = false, reached: Boolean = true) {
        // Reaching here = pairing + WiFi + datalink all worked → remember this camera, show the grid.
        loadingManifest = false
        galSkeleton.hide()
        hideGalleryLoadBar()
        dismissConnectionSheet()
        galSwipeRefresh.isRefreshing = false
        galSwipeRefresh.isEnabled = adapter?.selectMode != true
        findViewById<View>(R.id.btnGalEmptyAction).visibility = View.VISIBLE
        findViewById<TextView>(R.id.galEmptyTitle).setText(R.string.gallery_no_match_title)
        findViewById<TextView>(R.id.galEmptyDesc).setText(R.string.gallery_no_match_desc)
        setConnectProgress(100) // first media in — connection complete
        currentAddress?.let {
            savedCameras.save(it, offloadSsid, currentModelId)
            CameraShortcuts.refresh(this)   // just connected → float this camera to the top of the shortcuts
        }
        switchToGrid()
        renderBatteryAndInfo()
        applyOrientationChrome()
        if (!preserveFilters) resetGalleryChips()
        if (files.isEmpty()) {
            adapter?.release()
            adapter = null
            grid.adapter = null
            imageLoader?.shutdown(); imageLoader = null
            metaLoader?.shutdown(); metaLoader = null
            galEmptyWrap.visibility = View.VISIBLE
            hideGalleryLoadBar()
            updateQueueAndSelectionUi()
            if (!reached) { reportUnreachable(); return }
            // "No media" and "media the camera will not list" look identical on screen, and the
            // camera itself can tell them apart: it reports each store's used space in the same
            // session. Real content behind a zero-length list is a card the camera is not indexing —
            // typically one written by another body, or not formatted in this one — and saying so is
            // the difference between a user checking their card and filing a bug against us.
            val st = currentStatus
            val usedMb = maxOf(st.sdTotalMb - st.sdFreeMb, 0) +
                maxOf(st.internalTotalMb - st.internalFreeMb, 0)
            val crash = lastDatalinkError
            if (crash != null) {
                // The fetch threw: the camera answered the list and the app lost the answer. Whatever
                // the storage report says, the card is not the thing that failed here — saying so is
                // the difference between a user reconnecting and a user reformatting a full card.
                logLine("No media listed, but the list read itself crashed (${crash}) — the camera " +
                    "answered and the answer was lost inside the app. This is not the card: " +
                    "reconnect, and send the log if it persists.")
            } else if (usedMb > EMPTY_LIST_USED_MB) {
                if (datalink?.staleSessionSuspected == true) {
                    // Empty list AND the stale-session signature (and the in-fetchFileList re-handshake
                    // already failed to clear it): the camera never answered the list query, so the
                    // content is not the problem — the session is. Blaming the card here (the message
                    // below) would send a user to reformat a full one.
                    logLine("No media listed, yet the camera reports ${usedMb / 1024} GB in use — it may " +
                        "still be holding a session from a previous connection and not answering the list " +
                        "query. Reconnect; if it persists, power-cycle the camera.")
                } else {
                    logLine("No media listed, yet the camera reports ${usedMb / 1024} GB in use — the " +
                        "card may have been written by another camera, or may need formatting in this one.")
                }
            } else {
                logLine("No media found on camera.")
            }
            toast(getString(R.string.no_media_found, pillName()))
            return
        }
        if (preserveFilters && adapter != null && files.isNotEmpty()) {
            adapter?.replaceFiles(files)
            galEmptyWrap.visibility = if (adapter?.visibleFiles().isNullOrEmpty()) View.VISIBLE else View.GONE
            updateQueueAndSelectionUi()
            backfillMissingSizes(files)
            return
        }
        imageLoader?.shutdown()
        metaLoader?.shutdown()
        adapter?.release()
        burstGroupCache.clear()
        burstLocks.clear()
        burstExpanding.clear()
        val loader = ImageLoader(http, ::logLine)
        loader.onLoadProgress = { pending, completed, total ->
            if (!loadingManifest) {
                if (pending > 0 && total > 0) {
                    showGalleryLoadProgress(completed, total)
                } else {
                    fadeOutGalleryLoadBar()
                }
            }
        }
        val ml = MetaLoader(http)
        imageLoader = loader
        metaLoader = ml
        gridCols = gridColumns()
        val ad = MediaGridAdapter(
            this, files, loader, ml, gridCols,
            onOpen = { openPreview(it) },
            onBurstSkipped = {},
        )
        adapter = ad
        ad.onQueueChanged = { updateQueueAndSelectionUi() }
        ad.onSelectionChanged = {
            updateQueueAndSelectionUi()
            if (ad.selectMode) prefetchSelectedBursts(ad.multiSelectedFiles())
        }
        ad.onVisibleCountChanged = { count ->
            galEmptyWrap.visibility = if (count == 0) View.VISIBLE else View.GONE
        }
        dev.konraditurbe.osmosis.net.PreviewNav.isQueued = { p -> ad.isQueuedPath(p) }
        dev.konraditurbe.osmosis.net.PreviewNav.trimFor = { p -> ad.trimForPath(p) }
        dev.konraditurbe.osmosis.net.PreviewNav.setQueued = { p, q, t, m -> ad.setQueuedByPath(p, q, t, m) }
        dev.konraditurbe.osmosis.net.PreviewNav.expandBurst = { f, onResult ->
            val dl = datalink
            val key = f.groupKey
            val cached = key?.let { burstGroupCache[it] }
            if (cached != null) {
                onResult(cached)
            } else if (dl == null) {
                onResult(emptyList())
            } else {
                burstExec.execute {
                    val frames = if (datalink === dl && !isFinishing && !isDestroyed) expandBurstCached(f, dl) else emptyList()
                    main.post { onResult(frames) }
                }
            }
        }
        dev.konraditurbe.osmosis.net.PreviewNav.toggleFavorite = { f, on, onResult ->
            val dl = datalink
            val h = if (f.opHandle != 0L) f.opHandle else f.cmdHandle
            if (dl == null || h == 0L) {
                main.post { onResult(false) }
            } else {
                val prev = f.starred
                ad.setStarredByPath(f.path, on)
                cmdExec.execute {
                    val ok = runCatching { dl.setFavorite(h, on) }.getOrDefault(false)
                    main.post {
                        if (!ok) ad.setStarredByPath(f.path, prev)
                        onResult(ok)
                    }
                }
            }
        }
        dev.konraditurbe.osmosis.net.PreviewNav.deleteFile = { f, onResult ->
            val dl = datalink
            if (dl == null || !f.deletable) {
                toast(getString(if (dl == null) R.string.not_connected else R.string.bulk_delete_none))
                main.post { onResult(false) }
            } else {
                cmdExec.execute {
                    val status = runCatching { dl.deleteFiles(listOf(f.opHandle)) }.getOrNull()
                    main.post {
                        if (status == 0) {
                            toast(getString(R.string.deleted, f.name))
                            removeFromGrid(f.path)
                            onResult(true)
                        } else {
                            toast(if (status == null) getString(R.string.delete_no_response) else getString(R.string.delete_failed, status))
                            onResult(false)
                        }
                    }
                }
            }
        }
        // If the camera isn't reachable, back returns straight to Home.
        val lm = GridLayoutManager(this, gridCols)
        if (!preserveFilters) {
            val sp = getSharedPreferences(SettingsActivity.PREFS_NAME, MODE_PRIVATE)
            ad.setViewMode(
                if (sp.getString(SettingsActivity.KEY_DEFAULT_VIEW, "grid") == "list")
                    MediaGridAdapter.ViewMode.LIST else MediaGridAdapter.ViewMode.GRID
            )
            when (sp.getString(SettingsActivity.KEY_DEFAULT_SORT, "date_desc")) {
                "date_asc" -> ad.setSort(MediaGridAdapter.SortBy.DATE, asc = true)
                "size_desc" -> ad.setSort(MediaGridAdapter.SortBy.SIZE, asc = false)
                "name_asc" -> ad.setSort(MediaGridAdapter.SortBy.NAME, asc = true)
                else -> ad.setSort(MediaGridAdapter.SortBy.DATE, asc = false)
            }
        }
        lm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) =
                if (ad.isHeader(position) || ad.viewMode == MediaGridAdapter.ViewMode.LIST) gridCols else 1
        }
        grid.setHasFixedSize(true)
        grid.recycledViewPool.setMaxRecycledViews(0, 24)
        grid.recycledViewPool.setMaxRecycledViews(1, 24)
        grid.recycledViewPool.setMaxRecycledViews(2, 12)
        grid.layoutManager = lm
        installGridSpacing()
        grid.adapter = ad
        installGridPinchZoom()
        galEmptyWrap.visibility = if (ad.visibleFiles().isEmpty()) View.VISIBLE else View.GONE
        queueAdapter = QueueListAdapter(loader, ::fmtBytes) { key ->
            adapter?.dequeuePaths(listOf(key))
        }
        queueListRv.adapter = queueAdapter
        applyQuickChipsVisual()
        updateQueueAndSelectionUi()
        loadingMore = false
        installPullToLoadMore()
        backfillMissingSizes(files)
        logLine("Grid ready: ${files.size} files.")
    }

    /** Backfills real 64-bit HTTP Content-Length sizes (>4 GiB clips) first, then JPEG W×H dimensions. */
    private fun backfillMissingSizes(files: List<CameraFile>) {
        val sizeCandidates = files.filter { !it.isBurst && it.sizeBytes <= 0L }
        val dimCandidates = files.filter { !it.isVideo && it.resolution.isNullOrBlank() && it.ext.uppercase() in setOf("JPG", "JPEG") }
        if (sizeCandidates.isEmpty() && dimCandidates.isEmpty()) return
        Thread {
            var updatedSize = false
            // Pass 1: Fast HTTP HEAD sizes first so Videos & System Files settle immediately.
            for (f in sizeCandidates) {
                if (isFinishing || isDestroyed) return@Thread
                val newSize = runCatching { http.head(f.urlPath()) }.getOrDefault(-1L)
                if (newSize > 0L) {
                    updatedSize = true
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            adapter?.updateFileMeta(f.path, newSize, null)
                            if (activeTab == HomeTab.INFO) renderBatteryAndInfo()
                        }
                    }
                }
            }
            if (updatedSize) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && activeTab == HomeTab.INFO) {
                        renderBatteryAndInfo()
                    }
                }
            }
            // Pass 2: Slower JPEG header reads for list-view dimensions & aspect ratio.
            for (f in dimCandidates) {
                if (isFinishing || isDestroyed) return@Thread
                val hdr = runCatching { http.getHeadBytes(f.urlPath(), 524_288) }.getOrNull()
                val parsed = hdr?.let { bytes ->
                    dev.konraditurbe.osmosis.core.JpegDims.parseDimensions(bytes) ?: run {
                        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth}x${opts.outHeight}" else null
                    }
                }
                if (!parsed.isNullOrBlank()) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            adapter?.updateFileMeta(f.path, -1L, parsed)
                        }
                    }
                }
            }
        }.start()
    }

    /** Saved column count (default 3 portrait / 6 landscape), clamped to pinch range. */
    private fun gridColumns(): Int {
        val prefs = getSharedPreferences("osmosis", MODE_PRIVATE)
        val isLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        return if (isLand) {
            prefs.getInt("grid_cols_land", 6).coerceIn(4, 7)
        } else {
            prefs.getInt("grid_cols_port", 3).coerceIn(2, 5)
        }
    }

    private fun setGridColumns(cols: Int) {
        val isLand = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val clamped = if (isLand) cols.coerceIn(4, 7) else cols.coerceIn(2, 5)
        if (clamped == gridCols) return
        gridCols = clamped
        val prefs = getSharedPreferences("osmosis", MODE_PRIVATE)
        prefs.edit().putInt(if (isLand) "grid_cols_land" else "grid_cols_port", clamped).apply()
        (grid.layoutManager as? GridLayoutManager)?.let { lm ->
            lm.spanCount = clamped
            lm.spanSizeLookup.invalidateSpanIndexCache()
        }
        adapter?.setSpanCount(clamped)
        installGridSpacing()
        grid.invalidateItemDecorations()
        grid.requestLayout()
        grid.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }

    private var gridPinchListener: RecyclerView.OnItemTouchListener? = null

    private fun installGridPinchZoom() {
        gridPinchListener?.let { grid.removeOnItemTouchListener(it) }
        var accum = 1f
        var pinching = false
        val sgd = android.view.ScaleGestureDetector(
            this,
            object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(d: android.view.ScaleGestureDetector): Boolean {
                    val ad = adapter ?: return false
                    if (ad.viewMode != MediaGridAdapter.ViewMode.GRID || ad.selectMode || loadingManifest) return false
                    accum = 1f
                    pinching = true
                    galSwipeRefresh.isEnabled = false
                    grid.parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
                    if (!pinching) return false
                    accum *= d.scaleFactor
                    when {
                        accum > 1.18f -> {
                            setGridColumns(gridCols - 1)
                            accum = 1f
                        }
                        accum < 0.84f -> {
                            setGridColumns(gridCols + 1)
                            accum = 1f
                        }
                    }
                    return true
                }
                override fun onScaleEnd(d: android.view.ScaleGestureDetector) {
                    pinching = false
                    grid.parent?.requestDisallowInterceptTouchEvent(false)
                    galSwipeRefresh.isEnabled = adapter?.selectMode != true && !loadingManifest
                }
            },
        )
        val listener = object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: android.view.MotionEvent): Boolean {
                val ad = adapter
                if (ad == null || ad.viewMode != MediaGridAdapter.ViewMode.GRID || ad.selectMode || loadingManifest) {
                    pinching = false
                    return false
                }
                if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) pinching = false
                sgd.onTouchEvent(e)
                if (e.pointerCount >= 2 || pinching || sgd.isInProgress) {
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                }
                return pinching || sgd.isInProgress
            }
            override fun onTouchEvent(rv: RecyclerView, e: android.view.MotionEvent) {
                sgd.onTouchEvent(e)
                if (e.actionMasked == android.view.MotionEvent.ACTION_UP ||
                    e.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                ) {
                    if (pinching) {
                        pinching = false
                        rv.parent?.requestDisallowInterceptTouchEvent(false)
                        galSwipeRefresh.isEnabled = adapter?.selectMode != true && !loadingManifest
                    }
                }
            }
            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
        }
        gridPinchListener = listener
        grid.addOnItemTouchListener(listener)
    }

    // Only one spacing decoration is ever attached; re-created if the column count changes.
    private var gridSpacer: RecyclerView.ItemDecoration? = null

    /** Edge-to-edge sharp 1px hairline gaps for Grid tiles; zero gap override for List rows & headers. */
    private fun installGridSpacing() {
        gridSpacer?.let { grid.removeItemDecoration(it) }
        val gap = 1.coerceAtLeast((resources.displayMetrics.density * 0.8f).toInt())
        val dec = object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: android.graphics.Rect, view: View,
                                        parent: RecyclerView, state: RecyclerView.State) {
                val ad = adapter ?: return
                val pos = parent.getChildAdapterPosition(view)
                if (pos == RecyclerView.NO_POSITION || ad.isHeader(pos) || ad.viewMode == MediaGridAdapter.ViewMode.LIST) {
                    outRect.set(0, 0, 0, 0)
                } else {
                    outRect.set(0, 0, gap, gap)
                }
            }
        }
        gridSpacer = dec
        grid.addItemDecoration(dec)
    }

    private fun wireHomeTabs() {
        tabGalleryPage = findViewById(R.id.tabGalleryPage)
        tabQueuePage = findViewById(R.id.tabQueuePage)
        tabInfoPage = findViewById(R.id.tabInfoPage)
        tabStatsPage = findViewById(R.id.tabStatsPage)
        tabToolsPage = findViewById(R.id.tabToolsPage)
        bottomTabBar = findViewById(R.id.bottomTabBar)
        selContextWrap = findViewById(R.id.selContextWrap)
        galSwipeRefresh = findViewById(R.id.galSwipeRefresh)
        btnGalBack = findViewById(R.id.btnGalBack)
        galTitle = findViewById(R.id.galTitle)
        galBattWrap = findViewById(R.id.galBattWrap)
        galBattIcon = findViewById(R.id.galBattIcon)
        galBattPct = findViewById(R.id.galBattPct)
        btnSelectAll = findViewById(R.id.btnSelectAll)
        galFilterDot = findViewById(R.id.galFilterDot)
        galLockBanner = findViewById(R.id.galLockBanner)
        galEmptyWrap = findViewById(R.id.galEmptyWrap)
        galSkeleton = findViewById(R.id.galSkeleton)
        galLoadBar = findViewById(R.id.galLoadBar)
        galDlRibbon = findViewById(R.id.galDlRibbon)
        galDlRibbonFill = findViewById(R.id.galDlRibbonFill)
        galDlRibbonFiles = findViewById(R.id.galDlRibbonFiles)
        galDlRibbonRem = findViewById(R.id.galDlRibbonRem)
        galDlRibbonPct = findViewById(R.id.galDlRibbonPct)
        selRibbonSize = findViewById(R.id.selRibbonSize)
        selRibbonEta = findViewById(R.id.selRibbonEta)
        btnSelectPending = findViewById(R.id.btnSelectPending)
        ctxDownload = findViewById(R.id.ctxDownload)
        ctxFavorite = findViewById(R.id.ctxFavorite)
        ctxFavoriteIcon = findViewById(R.id.ctxFavoriteIcon)
        ctxFavoriteLabel = findViewById(R.id.ctxFavoriteLabel)
        btnQuickFav = findViewById(R.id.btnQuickFav)
        icQuickFav = findViewById(R.id.icQuickFav)
        btnQuickPhotos = findViewById(R.id.btnQuickPhotos)
        icQuickPhotos = findViewById(R.id.icQuickPhotos)
        btnQuickVideos = findViewById(R.id.btnQuickVideos)
        icQuickVideos = findViewById(R.id.icQuickVideos)
        btnViewGrid = findViewById(R.id.btnViewGrid)
        icViewGrid = findViewById(R.id.icViewGrid)
        btnViewList = findViewById(R.id.btnViewList)
        icViewList = findViewById(R.id.icViewList)
        queueListRv = findViewById(R.id.queueList)
        queueEmptyWrap = findViewById(R.id.queueEmptyWrap)
        qTotalCard = findViewById(R.id.qTotalCard)
        qTotalLabel = findViewById(R.id.qTotalLabel)
        qTotalSpeed = findViewById(R.id.qTotalSpeed)
        qTotalBar = findViewById(R.id.qTotalBar)
        qTotalBytes = findViewById(R.id.qTotalBytes)
        qTotalDone = findViewById(R.id.qTotalDone)
        qFooter = findViewById(R.id.qFooter)
        qFooterMetaRow = findViewById(R.id.qFooterMetaRow)
        qFooterCount = findViewById(R.id.qFooterCount)
        qFooterTotal = findViewById(R.id.qFooterTotal)
        qActiveActionsRow = findViewById(R.id.qActiveActionsRow)
        btnQueueDownloadAll = findViewById(R.id.btnQueueDownloadAll)
        btnQueuePause = findViewById(R.id.btnQueuePause)
        btnQueueCancel = findViewById(R.id.btnQueueCancel)
        btnQueueClear = findViewById(R.id.btnQueueClear)
        tabQueueBadge = findViewById(R.id.tabQueueBadge)
        infoCamModel = findViewById(R.id.infoCamModel)
        infoCamSsid = findViewById(R.id.infoCamSsid)
        infoSignalBars = findViewById(R.id.infoSignalBars)
        infoBattIcon = findViewById(R.id.infoBattIcon)
        infoBattLabel = findViewById(R.id.infoBattLabel)
        infoBattPct = findViewById(R.id.infoBattPct)
        infoBattBar = findViewById(R.id.infoBattBar)
        infoBattStatus = findViewById(R.id.infoBattStatus)
        infoBattPower = findViewById(R.id.infoBattPower)
        btnInfoStorageViewMore = findViewById(R.id.btnInfoStorageViewMore)
        infoStorageLabel = findViewById(R.id.infoStorageLabel)
        infoStoragePct = findViewById(R.id.infoStoragePct)
        infoStorageBar = findViewById(R.id.infoStorageBar)
        infoStorageUsed = findViewById(R.id.infoStorageUsed)
        infoStorageFree = findViewById(R.id.infoStorageFree)
        infoStorageGrid = findViewById(R.id.infoStorageGrid)
        infoSdMissingCard = findViewById(R.id.infoSdMissingCard)
        infoThumbCache = findViewById(R.id.infoThumbCache)
        statsRangeBtn = findViewById(R.id.statsRangeBtn)
        statsRangeLabel = findViewById(R.id.statsRangeLabel)
        statsCustomRow = findViewById(R.id.statsCustomRow)
        statsCustomText = findViewById(R.id.statsCustomText)
        btnStatsCustomChange = findViewById(R.id.btnStatsCustomChange)
        statsOvFiles = findViewById(R.id.statsOvFiles)
        statsOvSize = findViewById(R.id.statsOvSize)
        statsOvMax = findViewById(R.id.statsOvMax)
        statsOvAvg = findViewById(R.id.statsOvAvg)
        statsAvgSpeedCard = findViewById(R.id.statsAvgSpeedCard)
        btnStatsViewAll = findViewById(R.id.btnStatsViewAll)
        statsRecentContainer = findViewById(R.id.statsRecentContainer)
        btnStatsReset = findViewById(R.id.btnStatsReset)
        dev.konraditurbe.osmosis.core.TransferStatsStore.addListener(statsListener)
        infoGpsCard = findViewById(R.id.infoGpsCard)
        infoGpsDesc = findViewById(R.id.infoGpsDesc)
        infoGpsBtn = findViewById(R.id.infoGpsBtn)
        infoGpsBtnIcon = findViewById(R.id.infoGpsBtnIcon)
        infoGpsBtnText = findViewById(R.id.infoGpsBtnText)
        infoRtmpCard = findViewById(R.id.infoRtmpCard)
        infoRtmpDesc = findViewById(R.id.infoRtmpDesc)

        queueListRv.layoutManager = LinearLayoutManager(this)
        galSwipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.osmo_accent))
        galSwipeRefresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(this, R.color.osmo_surface_dim))
        galSwipeRefresh.setOnRefreshListener { refreshMediaLibrary() }

        btnGalBack.setOnClickListener {
            if (adapter?.selectMode == true) adapter?.exitSelectMode() else switchToHome()
        }
        findViewById<View>(R.id.btnGalMenu).setOnClickListener { if (!loadingManifest) showGalleryMenu(it) }
        btnSelectAll.setOnClickListener {
            maybeHaptic(it)
            val skipped = adapter?.selectAllVisibleMulti() ?: 0
            if (skipped > 0) toast("Skipped $skipped burst. Open it to pick a frame.")
        }
        btnSelectPending.setOnClickListener { maybeHaptic(it); adapter?.selectAllVisiblePendingMulti() }
        galDlRibbon.setOnClickListener { showTab(HomeTab.QUEUE) }
        findViewById<View>(R.id.btnGalEmptyAction).setOnClickListener {
            adapter?.resetAllFilters()
            applyQuickChipsVisual()
        }

        // Quick filter row (independent Favorites + zero-gap Photos | Videos + Grid | List)
        btnQuickFav.setOnClickListener {
            val ad = adapter ?: return@setOnClickListener
            ad.setFavedOnly(!ad.favedOnly)
            applyQuickChipsVisual()
        }
        btnQuickPhotos.setOnClickListener {
            val ad = adapter ?: return@setOnClickListener
            val next = if (ad.typeFilter == MediaGridAdapter.TypeFilter.PHOTOS) MediaGridAdapter.TypeFilter.ALL else MediaGridAdapter.TypeFilter.PHOTOS
            ad.setTypeFilter(next)
            applyQuickChipsVisual()
        }
        btnQuickVideos.setOnClickListener {
            val ad = adapter ?: return@setOnClickListener
            val next = if (ad.typeFilter == MediaGridAdapter.TypeFilter.VIDEOS) MediaGridAdapter.TypeFilter.ALL else MediaGridAdapter.TypeFilter.VIDEOS
            ad.setTypeFilter(next)
            applyQuickChipsVisual()
        }
        btnViewGrid.setOnClickListener {
            adapter?.setViewMode(MediaGridAdapter.ViewMode.GRID)
            (grid.layoutManager as? GridLayoutManager)?.spanSizeLookup?.invalidateSpanIndexCache()
            applyQuickChipsVisual()
            grid.invalidateItemDecorations()
        }
        btnViewList.setOnClickListener {
            adapter?.setViewMode(MediaGridAdapter.ViewMode.LIST)
            (grid.layoutManager as? GridLayoutManager)?.spanSizeLookup?.invalidateSpanIndexCache()
            applyQuickChipsVisual()
            grid.invalidateItemDecorations()
        }

        // Multi-Select context bar (Delete · Favorite · Download)
        findViewById<View>(R.id.ctxDelete).setOnClickListener { onMultiDeleteClicked() }
        findViewById<View>(R.id.ctxFavorite).setOnClickListener { onMultiFavoriteClicked() }
        ctxDownload.setOnClickListener {
            val ad = adapter ?: return@setOnClickListener
            if (ad.hasSavedInMultiSelection() || ad.multiSelectedCount() == 0) return@setOnClickListener
            val picked = ad.multiSelectedFiles().filter { !ad.isDownloaded(it.path) }
            if (picked.isEmpty()) {
                ad.exitSelectMode()
                return@setOnClickListener
            }
            fun dispatchQueued(queued: List<CameraFile>) {
                if (queued.isEmpty()) return
                if (downloadRunning) {
                    val queuedPaths = queued.mapTo(HashSet()) { it.path }
                    val extras = ad.selectedEntriesWithKeys()
                        .filter { it.first in queuedPaths }
                        .map { (k, f, t) -> k to MediaDownloader.Job(f, t) }
                    val appended = dev.konraditurbe.osmosis.net.DownloadBridge.enqueue(extras)
                    if (appended) {
                        var addedBytes = 0L
                        for ((k, j) in extras) {
                            if (k !in dlSessionOrder) {
                                dlSessionOrder.add(k)
                                val sz = if (j.trim != null && j.file.durationSec > 0) {
                                    (j.file.sizeBytes * j.trim.durationMs / (j.file.durationSec * 1000L)).coerceAtLeast(1L)
                                } else j.file.sizeBytes.coerceAtLeast(0L)
                                addedBytes += sz
                            }
                        }
                        dlPendingExtraBytes += addedBytes
                        dlSessionTotalCount = dlSessionOrder.size.coerceAtLeast(dlSessionTotalCount + extras.size)
                        val liveTotal = dlCurrentSessionTotalBytes + dlPendingExtraBytes
                        renderTotalProgressHeader(dlLastOverallDoneBytes, liveTotal, dlCurrentSessionDoneCount, dlSessionTotalCount)
                        updateQueueAndSelectionUi()
                        toast("Added ${queued.size} clip(s) to Queue")
                    } else {
                        dlPendingAutoStart = true
                        dev.konraditurbe.osmosis.net.DownloadBridge.hasMoreQueued.set(true)
                        toast("Added ${queued.size} clip(s) to Queue (will start next)")
                    }
                } else {
                    toast(getString(R.string.downloading_in_bg, queued.size))
                    onDownloadClicked()
                }
            }
            val bursts = picked.filter { it.isBurst }
            val dl = datalink
            if (bursts.isEmpty() || dl == null) {
                dispatchQueued(ad.queueMultiSelectedAndExit())
            } else {
                ad.exitSelectMode()
                toast(if (bursts.size == 1) "Expanding burst…" else "Expanding ${bursts.size} bursts…")
                Thread {
                    val expanded = ArrayList<CameraFile>()
                    for (f in picked) {
                        if (f.isBurst) {
                            expanded.addAll(expandBurstCached(f, dl))
                        } else {
                            expanded.add(f)
                        }
                    }
                    main.post {
                        if (!isFinishing && !isDestroyed) {
                            dispatchQueued(ad.enqueueFiles(expanded))
                        }
                    }
                }.start()
            }
        }

        // Queue tab controls
        findViewById<View>(R.id.btnQueueBrowse).setOnClickListener { showTab(HomeTab.GALLERY) }
        btnQueueClear.setOnClickListener {
            dlCompletedRows.clear()
            dlCompletedKeys.clear()
            dlSessionOrder.clear()
            dlProgressMap.clear()
            downloadPaused = false
            pauseDownloadRequested = false
            dev.konraditurbe.osmosis.net.DownloadBridge.pausedSegment = null
            adapter?.clearQueue()
            updateQueueAndSelectionUi()
        }
        btnQueuePause.setOnClickListener {
            if (downloadRunning) {
                pauseDownloadRequested = true
                dev.konraditurbe.osmosis.net.DownloadService.pause(this)
            } else if (downloadPaused) {
                if (dev.konraditurbe.osmosis.net.DownloadBridge.running) {
                    main.postDelayed({
                        if (!isFinishing && !isDestroyed && !downloadRunning) {
                            downloadPaused = false
                            pauseDownloadRequested = false
                            onDownloadClicked()
                        }
                    }, 120L)
                } else {
                    downloadPaused = false
                    pauseDownloadRequested = false
                    onDownloadClicked()
                }
            }
        }
        btnQueueCancel.setOnClickListener {
            if (downloadRunning) {
                cancelDownloadRequested = true
                pauseDownloadRequested = false
                dev.konraditurbe.osmosis.net.DownloadService.cancel(this)
            } else if (downloadPaused) {
                val ad = adapter
                val paths = ad?.selectedEntriesWithKeys()?.map { it.second.path }.orEmpty()
                if (paths.isNotEmpty()) {
                    Thread { MediaDownloader.discardPartialFiles(applicationContext, paths) }.start()
                }
                val saved = dlCompletedRows.size.coerceAtLeast(dlSessionSavedCount)
                val totalQueued = (dlCompletedRows.size + paths.size).coerceAtLeast(saved)
                val doneBytes = dlCompletedRows.sumOf { it.sizeBytes }
                val elapsedSec = ((android.os.SystemClock.elapsedRealtime() - dlSessionStartedElapsedMs) / 1000L).coerceAtLeast(1L)
                downloadPaused = false
                pauseDownloadRequested = false
                cancelDownloadRequested = false
                dev.konraditurbe.osmosis.net.DownloadBridge.pausedSegment = null
                dlSessionOrder.clear()
                dlProgressMap.clear()
                dlActiveKey = null
                dlLastOverallPct = 0
                ad?.clearQueue()
                ad?.clearAllDownloadProgress()
                updateQueueAndSelectionUi()
                if (!isFinishing && !isDestroyed) {
                    showDownloadSummarySheet(saved, doneBytes, elapsedSec, cancelled = true, totalQueued = totalQueued)
                }
            }
        }
        btnQueueDownloadAll.setOnClickListener { onDownloadClicked() }

        // Bottom tab bar (5 tabs: Gallery · Queue · Device · Stats · Tools)
        findViewById<View>(R.id.tabBtnGallery).setOnClickListener { showTab(HomeTab.GALLERY) }
        findViewById<View>(R.id.tabBtnQueue).setOnClickListener { showTab(HomeTab.QUEUE) }
        findViewById<View>(R.id.tabBtnInfo).setOnClickListener { showTab(HomeTab.INFO) }
        findViewById<View>(R.id.tabBtnStats).setOnClickListener { showTab(HomeTab.STATS) }
        findViewById<View>(R.id.tabBtnTools).setOnClickListener { showTab(HomeTab.TOOLS) }

        // Stats tab controls
        btnStatsReset.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Stats?")
                .setMessage("This will clear your transfer overview and recent transfer history for this camera. Saved photos and videos on your phone will not be deleted.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.reset_label) { _, _ ->
                    dev.konraditurbe.osmosis.core.TransferStatsStore.resetForCamera(this, currentModel.name)
                    renderStatsTab()
                    val msg = if (dev.konraditurbe.osmosis.core.TransferStatsStore.activeBatch != null)
                        "History cleared (active download continues)"
                    else "Stats reset"
                    toast(msg)
                }
                .show()
        }
        statsRangeBtn.setOnClickListener { showStatsRangePicker() }
        btnStatsCustomChange.setOnClickListener { showStatsCustomDateDialog() }
        statsAvgSpeedCard.setOnClickListener { showSpeedEstimatesDialog() }
        btnStatsViewAll.setOnClickListener {
            startActivity(
                android.content.Intent(this, AllTransfersActivity::class.java)
                    .putExtra(AllTransfersActivity.EXTRA_CAMERA_MODEL, currentModel.name),
            )
        }

        // Info tab + merged Tools
        findViewById<View>(R.id.btnInfoDisconnect).setOnClickListener { switchToHome() }
        infoGpsBtn.setOnClickListener {
            if (GpsSyncState.locked) {
                logLine("GPS sync: stop requested (Info tab button).")
                GpsService.stop(this)
                renderInfoGpsButton()
                return@setOnClickListener
            }
            val mac = currentAddress ?: return@setOnClickListener
            val msg = if (downloadRunning)
                "Switching to GPS Sync will stop your active download and close the Wi-Fi gallery."
            else "Switching to GPS Sync will close the Wi-Fi gallery and use Bluetooth for GPS streaming."
            AlertDialog.Builder(this)
                .setTitle("Switch to GPS Sync?")
                .setMessage(msg)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Switch") { _, _ ->
                    cancelDownloadRequested = true
                    dev.konraditurbe.osmosis.net.DownloadService.cancel(this)
                    onCamRowGps(CamRow(mac, offloadSsid, currentModel, true, true, discovered[mac]?.device))
                }
                .show()
        }
        infoRtmpCard.setOnClickListener {
            val mac = currentAddress ?: return@setOnClickListener
            val row = camRows.firstOrNull { it.mac == mac && it.device != null }
                ?: discovered[mac]?.let { c -> CamRow(c.device.address, c.name, c.model, true, true, c.device) }
            if (row == null) {
                toast("Disconnect to start RTMP livestream")
                return@setOnClickListener
            }
            onCamRowLivestream(row)
        }
    }

    @Volatile private var cancelDownloadRequested = false
    @Volatile private var pauseDownloadRequested = false
    private var downloadPaused = false
    private var dlSessionTotalCount = 0
    private var dlSessionSavedCount = 0
    private var dlSessionStartedMs = 0L
    private var dlSessionStartedElapsedMs = 0L
    @Volatile private var dlPendingExtraBytes = 0L
    @Volatile private var dlLastOverallDoneBytes = 0L
    @Volatile private var dlCurrentSessionTotalBytes = 0L
    @Volatile private var dlCurrentSessionDoneCount = 0
    private val dlSessionOrder = mutableListOf<String>()

    private fun refreshMediaLibrary() {
        val dl = datalink
        if (dl == null) {
            galSwipeRefresh.isRefreshing = false
            toast(getString(R.string.not_connected))
            return
        }
        if (loadingManifest || refreshInFlight) {
            galSwipeRefresh.isRefreshing = false
            return
        }
        if (downloadRunning || downloadPaused) {
            galSwipeRefresh.isRefreshing = false
            toast(if (downloadPaused) "Resume or cancel your paused download before refreshing" else "Wait for download to finish before refreshing")
            return
        }
        refreshInFlight = true
        val gen = datalinkGen.get()
        cmdExec.execute {
            val fresh = runCatching { applyStorageAndSort(dl.fetchFileList("192.168.2.1")) }.getOrNull()
            main.post {
                refreshInFlight = false
                galSwipeRefresh.isRefreshing = false
                if (isFinishing || isDestroyed || gen != datalinkGen.get() || datalink !== dl) return@post
                if (fresh != null) {
                    val existing = adapter
                    if (existing != null && fresh.isNotEmpty()) {
                        existing.replaceFiles(fresh)
                        galEmptyWrap.visibility = if (existing.visibleFiles().isEmpty()) View.VISIBLE else View.GONE
                        updateQueueAndSelectionUi()
                    } else {
                        showGrid(fresh, preserveFilters = true, reached = true)
                    }
                } else {
                    toast("Couldn't refresh media list")
                }
            }
        }
    }

    private fun showTab(tab: HomeTab) {
        val prevTab = activeTab
        activeTab = tab
        if (tab != HomeTab.GALLERY) adapter?.exitSelectMode()

        val pages = listOf(
            HomeTab.GALLERY to tabGalleryPage,
            HomeTab.QUEUE to tabQueuePage,
            HomeTab.INFO to tabInfoPage,
            HomeTab.STATS to tabStatsPage,
            HomeTab.TOOLS to tabToolsPage,
        )
        val dir = when {
            tab.ordinal > prevTab.ordinal -> 1f
            tab.ordinal < prevTab.ordinal -> -1f
            else -> 0f
        }
        val shift = 12f * resources.displayMetrics.density
        val ease = androidx.interpolator.view.animation.FastOutSlowInInterpolator()

        for ((t, page) in pages) {
            page.animate().cancel()
            if (t == tab) {
                if (page.visibility != View.VISIBLE || dir != 0f) {
                    page.alpha = 0f
                    page.translationX = dir * shift
                    page.visibility = View.VISIBLE
                    page.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .setDuration(170L)
                        .setInterpolator(ease)
                        .start()
                } else {
                    page.alpha = 1f
                    page.translationX = 0f
                }
            } else {
                page.visibility = View.GONE
                page.alpha = 1f
                page.translationX = 0f
            }
        }

        val accent = ContextCompat.getColor(this, R.color.osmo_accent)
        val muted = ContextCompat.getColor(this, R.color.osmo_muted)
        fun styleTab(pillId: Int, iconId: Int, labelId: Int, active: Boolean) {
            findViewById<View>(pillId).setBackgroundResource(if (active) R.drawable.bg_tab_pill_active else 0)
            findViewById<android.widget.ImageView>(iconId).imageTintList = android.content.res.ColorStateList.valueOf(if (active) accent else muted)
            findViewById<TextView>(labelId).apply {
                setTextColor(if (active) accent else muted)
                setTypeface(typeface, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            }
        }
        styleTab(R.id.tabPillGallery, R.id.tabIconGallery, R.id.tabLabelGallery, tab == HomeTab.GALLERY)
        styleTab(R.id.tabPillQueue, R.id.tabIconQueue, R.id.tabLabelQueue, tab == HomeTab.QUEUE)
        styleTab(R.id.tabPillInfo, R.id.tabIconInfo, R.id.tabLabelInfo, tab == HomeTab.INFO)
        styleTab(R.id.tabPillStats, R.id.tabIconStats, R.id.tabLabelStats, tab == HomeTab.STATS)
        styleTab(R.id.tabPillTools, R.id.tabIconTools, R.id.tabLabelTools, tab == HomeTab.TOOLS)

        if (tab == HomeTab.INFO) renderBatteryAndInfo()
        if (tab == HomeTab.TOOLS) {
            infoGpsCard.visibility = if (currentModel.gpsSync) View.VISIBLE else View.GONE
            infoRtmpCard.visibility = if (currentModel.livestream) View.VISIBLE else View.GONE
            infoRtmpDesc.text = getString(R.string.tools_rtmp_desc, currentModel.name)
            renderInfoLogsToggle()
        }
        if (tab == HomeTab.STATS) renderStatsTab()
        updateQueueAndSelectionUi()
    }

    private fun applyQuickChipsVisual() {
        val ad = adapter
        val fav = ad?.favedOnly == true
        val type = ad?.typeFilter ?: MediaGridAdapter.TypeFilter.ALL
        val isGrid = (ad?.viewMode ?: MediaGridAdapter.ViewMode.GRID) == MediaGridAdapter.ViewMode.GRID
        val accent = ContextCompat.getColor(this, R.color.osmo_accent)
        val onAccent = ContextCompat.getColor(this, R.color.osmo_on_accent)
        val muted = ContextCompat.getColor(this, R.color.osmo_muted)

        btnQuickFav.setBackgroundResource(if (fav) R.drawable.bg_chip_active else R.drawable.bg_chip_group)
        icQuickFav.setImageResource(if (fav) R.drawable.ic_lucide_heart_fill else R.drawable.ic_lucide_heart)
        icQuickFav.imageTintList = android.content.res.ColorStateList.valueOf(if (fav) onAccent else muted)

        val photosOn = type == MediaGridAdapter.TypeFilter.PHOTOS
        val videosOn = type == MediaGridAdapter.TypeFilter.VIDEOS
        btnQuickPhotos.setBackgroundResource(if (photosOn) R.drawable.bg_chip_active else 0)
        icQuickPhotos.imageTintList = android.content.res.ColorStateList.valueOf(if (photosOn) onAccent else muted)
        btnQuickVideos.setBackgroundResource(if (videosOn) R.drawable.bg_chip_active else 0)
        icQuickVideos.imageTintList = android.content.res.ColorStateList.valueOf(if (videosOn) onAccent else muted)

        btnViewGrid.setBackgroundResource(if (isGrid) R.drawable.bg_chip_active else 0)
        icViewGrid.imageTintList = android.content.res.ColorStateList.valueOf(if (isGrid) onAccent else muted)
        btnViewList.setBackgroundResource(if (!isGrid) R.drawable.bg_chip_active else 0)
        icViewList.imageTintList = android.content.res.ColorStateList.valueOf(if (!isGrid) onAccent else muted)

        val (maxSize, maxDur) = ad?.rangeCaps() ?: (100 to 60)
        val activeFilterCount = ad?.filterOptions?.activeCount(maxSize, maxDur) ?: 0
        galFilterDot.visibility = if (activeFilterCount > 0) View.VISIBLE else View.GONE
        galSwipeRefresh.isEnabled = ad?.selectMode != true && !loadingManifest && !downloadRunning && !downloadPaused
    }

    private fun resetGalleryChips() {
        adapter?.resetAllFilters()
        applyQuickChipsVisual()
    }

    private fun updateDownloadFab() = updateQueueAndSelectionUi()

    private fun updateQueueAndSelectionUi() {
        val ad = adapter
        if (!loadingManifest && ad != null && gridGroup.visibility == View.VISIBLE) {
            galEmptyWrap.visibility = if (ad.visibleFiles().isEmpty()) View.VISIBLE else View.GONE
        }
        val qCount = ad?.selectedCount() ?: 0
        tabQueueBadge.visibility = if (qCount > 0) View.VISIBLE else View.GONE
        tabQueueBadge.text = qCount.toString()

        // Gallery Multi-Select chrome
        val inSelect = activeTab == HomeTab.GALLERY && ad?.selectMode == true
        btnGalBack.setImageResource(if (inSelect) R.drawable.ic_lucide_x else R.drawable.ic_arrow_back)
        galTitle.text = if (inSelect) getString(R.string.n_selected, ad?.multiSelectedCount() ?: 0) else getString(R.string.tab_gallery)
        galBattWrap.visibility = if (inSelect) View.GONE else View.VISIBLE
        btnSelectAll.visibility = if (inSelect && ad?.allVisibleSelectableSelected() != true) View.VISIBLE else View.GONE
        selContextWrap.visibility = if (inSelect) View.VISIBLE else View.GONE
        bottomTabBar.visibility = if (inSelect) View.GONE else View.VISIBLE
        galDlRibbon.visibility = if (activeTab == HomeTab.GALLERY && !inSelect && downloadRunning) View.VISIBLE else View.GONE
        if (galDlRibbon.visibility == View.VISIBLE) {
            galDlRibbon.post {
                val rw = galDlRibbon.width
                if (rw > 0) {
                    galDlRibbonFill.layoutParams = galDlRibbonFill.layoutParams.apply {
                        width = (rw * dlLastOverallPct) / 100
                    }
                }
            }
        }
        galSwipeRefresh.isEnabled = !inSelect && !loadingManifest && !downloadRunning && !downloadPaused

        if (inSelect && ad != null) {
            val bytes = ad.multiSelectedBytes()
            val approx = ad.hasUnexpandedBurstInSelection()
            selRibbonSize.text = if (approx && bytes > 0) "~${fmtBytes(bytes)}" else fmtBytes(bytes)
            val etaSec = if (bytes > 0 && lastDlSpeedBytesPerSec > 0) (bytes / lastDlSpeedBytesPerSec).coerceAtLeast(1) else 0
            selRibbonEta.text = if (etaSec > 0) "· Est. ~${fmtEta(etaSec)}" else "· Est. —"
            btnSelectPending.visibility = if (!ad.allVisiblePendingSelected()) View.VISIBLE else View.GONE
            val dlDisabled = ad.multiSelectedCount() == 0 || ad.hasSavedInMultiSelection()
            ctxDownload.isEnabled = !dlDisabled
            ctxDownload.alpha = if (dlDisabled) 0.35f else 1f
            val pickedSel = ad.multiSelectedFiles()
            val favEmpty = pickedSel.isEmpty()
            ctxFavorite.isEnabled = !favEmpty
            ctxFavorite.alpha = if (favEmpty) 0.35f else 1f
            val allFav = !favEmpty && pickedSel.all { it.starred }
            ctxFavoriteIcon.setImageResource(if (allFav) R.drawable.ic_lucide_heart_fill else R.drawable.ic_lucide_heart)
            ctxFavoriteIcon.imageTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, if (allFav) R.color.osmo_danger else R.color.osmo_ink)
            )
            ctxFavoriteLabel.setText(if (allFav) R.string.unfavorite else R.string.favorite)
        }

        // Queue tab chrome — completed items always win over pending so green checkmarks never revert
        val qEntries = ad?.selectedEntriesWithKeys().orEmpty()
        val pendingRows = qEntries.filter { (key, _, _) -> key !in dlCompletedKeys }.map { (key, file, trim) ->
            val sz = if (trim != null && file.durationSec > 0) {
                (file.sizeBytes * trim.durationMs / (file.durationSec * 1000L)).coerceAtLeast(1L)
            } else file.sizeBytes.coerceAtLeast(0L)
            QueueRow(key, file, trim, sz, dlProgressMap[key] ?: 0, done = false)
        }
        val completedRows = dlCompletedRows.toList()
        val rows = if (dlSessionOrder.isNotEmpty()) {
            val byKey = LinkedHashMap<String, QueueRow>()
            for (r in pendingRows) byKey[r.key] = r
            for (r in completedRows) byKey[r.key] = r
            val ordered = mutableListOf<QueueRow>()
            val seen = HashSet<String>()
            for (k in dlSessionOrder) {
                val r = byKey[k] ?: continue
                ordered.add(r)
                seen.add(k)
            }
            for (r in byKey.values) {
                if (seen.add(r.key)) ordered.add(r)
            }
            ordered
        } else {
            pendingRows + completedRows
        }
        val hasQ = rows.isNotEmpty()
        val hasPending = pendingRows.isNotEmpty()
        queueEmptyWrap.visibility = if (hasQ) View.GONE else View.VISIBLE
        queueListRv.visibility = if (hasQ) View.VISIBLE else View.GONE
        val showActive = downloadRunning || downloadPaused
        btnQueueClear.visibility = if (!showActive && hasQ) View.VISIBLE else View.GONE
        qTotalCard.visibility = if (showActive) View.VISIBLE else View.GONE
        qFooter.visibility = if (showActive || hasPending) View.VISIBLE else View.GONE
        qFooterMetaRow.visibility = if (!showActive && hasPending) View.VISIBLE else View.GONE
        btnQueueDownloadAll.visibility = if (!showActive && hasPending) View.VISIBLE else View.GONE
        qActiveActionsRow.visibility = if (showActive) View.VISIBLE else View.GONE
        if (downloadPaused) {
            btnQueuePause.text = "Resume"
            btnQueuePause.setIconResource(R.drawable.ic_lucide_play)
            btnQueuePause.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.osmo_accent)
            )
            val onAcc = ContextCompat.getColor(this, R.color.osmo_on_accent)
            btnQueuePause.setTextColor(onAcc)
            btnQueuePause.iconTint = android.content.res.ColorStateList.valueOf(onAcc)
            btnQueuePause.strokeWidth = 0
        } else {
            btnQueuePause.text = "Pause"
            btnQueuePause.setIconResource(R.drawable.ic_lucide_pause)
            btnQueuePause.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.osmo_surface_dim)
            )
            val ink = ContextCompat.getColor(this, R.color.osmo_ink)
            btnQueuePause.setTextColor(ink)
            btnQueuePause.iconTint = android.content.res.ColorStateList.valueOf(ink)
            btnQueuePause.strokeWidth = (1 * resources.displayMetrics.density).toInt()
        }

        queueAdapter?.submit(rows, showActive, downloadPaused)
        val totalBytes = pendingRows.sumOf { it.sizeBytes }
        qFooterCount.text = getString(R.string.queue_clip_count, pendingRows.size)
        qFooterTotal.text = getString(R.string.total_size_label, fmtBytes(totalBytes))
        applyQuickChipsVisual()
    }

    private fun fmtEta(sec: Long): String = FormatUtils.fmtEta(sec)

    private fun showGalleryMenu(anchor: View) {
        val ad = adapter ?: return
        val pm = androidx.appcompat.widget.PopupMenu(this, anchor)
        val (maxSize, maxDur) = ad.rangeCaps()
        val fCount = ad.filterOptions.activeCount(maxSize, maxDur)
        val filterLabel = if (fCount > 0) "${getString(R.string.filter_menu)} ($fCount)" else getString(R.string.filter_menu)
        pm.menu.add(0, 1, 0, filterLabel)
        val sub = pm.menu.addSubMenu(0, 2, 1, getString(R.string.sort_by))
        val arrow = { by: MediaGridAdapter.SortBy ->
            if (ad.sortBy == by) (if (ad.sortAsc) " ↑" else " ↓") else ""
        }
        sub.add(1, 11, 0, getString(R.string.sort_date) + arrow(MediaGridAdapter.SortBy.DATE))
        sub.add(1, 12, 1, getString(R.string.sort_name) + arrow(MediaGridAdapter.SortBy.NAME))
        sub.add(1, 13, 2, getString(R.string.sort_size) + arrow(MediaGridAdapter.SortBy.SIZE))
        sub.add(1, 14, 3, getString(R.string.sort_duration) + arrow(MediaGridAdapter.SortBy.DURATION))
        pm.setOnMenuItemClickListener { item ->
            fun pickSort(by: MediaGridAdapter.SortBy) {
                val asc = if (ad.sortBy == by) !ad.sortAsc else (by == MediaGridAdapter.SortBy.NAME)
                ad.setSort(by, asc)
            }
            when (item.itemId) {
                1 -> GalleryFilterSheet.show(this, ad, !currentModel.singleSdStorage) { opts ->
                    ad.setFilterOptions(opts)
                    applyQuickChipsVisual()
                }
                11 -> pickSort(MediaGridAdapter.SortBy.DATE)
                12 -> pickSort(MediaGridAdapter.SortBy.NAME)
                13 -> pickSort(MediaGridAdapter.SortBy.SIZE)
                14 -> pickSort(MediaGridAdapter.SortBy.DURATION)
            }
            true
        }
        pm.show()
    }

    private fun wireHomeScreen() {
        findViewById<View>(R.id.btnHomeSettings).setOnClickListener {
            startActivity(android.content.Intent(this, SettingsActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }

        val slides = listOf(
            HomeFeatureSlide(R.drawable.ic_download, "Fast Transfer", "Browse, preview & download full-res clips over local Wi-Fi."),
            HomeFeatureSlide(R.drawable.ic_lucide_radio, "GPS Sync & RTMP Stream", "Stream phone GPS via Bluetooth or go live over your hotspot."),
            HomeFeatureSlide(R.drawable.ic_lucide_shield, "100% Private & Local", "No cloud uploads, no tracking, zero account required."),
            HomeFeatureSlide(R.drawable.ic_lucide_sliders, "Filters & Sorting", "Organize by date, size, type, or favorites in an instant."),
            HomeFeatureSlide(R.drawable.ic_lucide_hard_drive, "Device Overview", "Live battery health, charging status, and storage breakdown at a glance."),
            HomeFeatureSlide(R.drawable.ic_lucide_bar_chart, "Stats & Insights", "Track transfer speeds, history, and realistic ETA estimates per camera."),
            HomeFeatureSlide(R.drawable.ic_lucide_layers, "More Features", "Frame capture, lossless clip trimming, and dark-first design.")
        )
        homeFeaturePager.adapter = HomeFeatureAdapter(slides) {
            homeFeaturePager.setCurrentItem((homeFeaturePager.currentItem + 1) % slides.size, true)
        }
        buildHomeDots(slides.size, 0)
        homeFeaturePager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                buildHomeDots(slides.size, position)
                main.removeCallbacks(homeSlideRunnable)
                if (homeGroup.visibility == View.VISIBLE) main.postDelayed(homeSlideRunnable, 3500L)
            }
        })
        main.removeCallbacks(homeSlideRunnable)
        main.postDelayed(homeSlideRunnable, 3500L)

        // Clickable 2-line Terms & Privacy Policy links
        val legalView = findViewById<TextView>(R.id.homeLegalLine)
        val full = "By continuing, you agree to the\nTerms & Privacy Policy"
        val ss = android.text.SpannableString(full)
        fun spanLink(word: String, url: String) {
            val s = full.indexOf(word)
            if (s < 0) return
            ss.setSpan(object : android.text.style.ClickableSpan() {
                override fun onClick(widget: View) {
                    runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
                }
                override fun updateDrawState(ds: android.text.TextPaint) {
                    ds.color = ContextCompat.getColor(this@MainActivity, R.color.osmo_ink)
                    ds.isUnderlineText = true
                }
            }, s, s + word.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        spanLink("Terms", SettingsActivity.TERMS_URL)
        spanLink("Privacy Policy", SettingsActivity.PRIVACY_URL)
        legalView.text = ss
        legalView.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        legalView.highlightColor = android.graphics.Color.TRANSPARENT

        findDeviceSheet = FindDeviceSheetController(
            context = this,
            isBtOn = { isBtEnabled() },
            isWifiOn = { isWifiEnabled() },
            hasPerms = { hasNearbyPerms() },
            onFixBt = { promptEnableBluetooth(select = false, pick = null) },
            onFixWifi = { runCatching { startActivity(android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI)) } },
            onFixPerms = {
                val missing = requiredPerms().filter {
                    ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) ActivityCompat.requestPermissions(this, missing.toTypedArray(), REQ_SETUP_PERMS)
            },
            getNearbyDevices = {
                camRows.filter { it.inRange }.map { r ->
                    val rssi = discovered[r.mac]?.rssi ?: -65
                    SheetDevice(r.mac, r.model.name, r.name ?: r.mac, rssi)
                }
            },
            onRefresh = {
                startCameraScan(select = false, lowLatency = true)
            },
            onOpenAllDevices = {
                homeGroup.visibility = View.GONE
                setupGroup.visibility = View.GONE
                gridGroup.visibility = View.GONE
                selectorGroup.visibility = View.VISIBLE
                startCameraScan(select = true)
            },
            onPickDevice = { dev ->
                val row = camRows.firstOrNull { it.mac == dev.mac && it.inRange }
                if (row != null) {
                    onCamRowClick(row)
                } else {
                    toast("Camera went out of range. Please refresh.")
                }
            },
            onDismiss = {
                if (!connecting && homeGroup.visibility == View.VISIBLE &&
                    scanner?.isLowLatency() == true && isSetupReady()
                ) {
                    startCameraScan(select = false, lowLatency = false)
                }
            }
        )

        findViewById<View>(R.id.btnFindMyDevice).setOnClickListener {
            if (isSetupReady()) startCameraScan(select = false, lowLatency = true)
            findDeviceSheet?.show()
        }
    }

    private fun buildHomeDots(count: Int, active: Int) {
        val d = resources.displayMetrics.density
        if (homeSliderDots.childCount != count) {
            homeSliderDots.removeAllViews()
            for (i in 0 until count) {
                val dot = View(this).apply {
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        (6 * d).toInt(),
                        (6 * d).toInt()
                    ).apply {
                        marginStart = if (i == 0) 0 else (6 * d).toInt()
                    }
                    setOnClickListener { homeFeaturePager.setCurrentItem(i, true) }
                }
                homeSliderDots.addView(dot)
            }
        }
        for (i in 0 until count) {
            val isAct = i == active
            val dot = homeSliderDots.getChildAt(i)
            dot.setBackgroundResource(if (isAct) R.drawable.bg_dot_active else R.drawable.bg_dot_inactive)
            val lp = dot.layoutParams as android.widget.LinearLayout.LayoutParams
            val targetW = ((if (isAct) 18 else 6) * d).toInt()
            if (lp.width != targetW) {
                lp.width = targetW
                dot.layoutParams = lp
            }
            dot.setOnClickListener { homeFeaturePager.setCurrentItem(i, true) }
        }
        homeSliderDots.invalidate()
    }

    private fun cleanupDownloadOnDisconnect() {
        if (downloadRunning || dev.konraditurbe.osmosis.net.DownloadBridge.running) {
            cancelDownloadRequested = true
            pauseDownloadRequested = false
            dev.konraditurbe.osmosis.net.DownloadService.cancel(this)
        } else if (downloadPaused) {
            val paths = adapter?.selectedEntriesWithKeys()?.map { it.second.path }.orEmpty()
            if (paths.isNotEmpty()) {
                Thread { MediaDownloader.discardPartialFiles(applicationContext, paths) }.start()
            }
        }
        downloadPaused = false
        pauseDownloadRequested = false
        dlSessionOrder.clear()
        dlCompletedRows.clear()
        dlCompletedKeys.clear()
        dlProgressMap.clear()
        dlActiveKey = null
        dlLastOverallPct = 0
        dlSessionTotalCount = 0
        dlSessionSavedCount = 0
    }

    private fun switchToHome(force: Boolean = false) {
        if (!force && (downloadRunning || downloadPaused)) {
            AlertDialog.Builder(this)
                .setTitle("Stop active download?")
                .setMessage("Disconnecting from the camera will cancel your active download. Finished files stay saved on your phone.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Disconnect") { _, _ ->
                    cancelDownloadRequested = true
                    pauseDownloadRequested = false
                    dev.konraditurbe.osmosis.net.DownloadService.cancel(this)
                    switchToHome(force = true)
                }
                .show()
            return
        }
        cleanupDownloadOnDisconnect()
        teardownOffload()
        activeTab = HomeTab.GALLERY
        selectorGroup.visibility = View.GONE
        setupGroup.visibility = View.GONE
        gridGroup.visibility = View.GONE
        homeGroup.visibility = View.VISIBLE
        homeGroup.alpha = 1f
        homeGroup.translationX = 0f
        main.removeCallbacks(homeSlideRunnable)
        main.postDelayed(homeSlideRunnable, 3500L)
        renderInfoGpsButton()
    }

    private fun maybeHaptic(v: View) {
        if (getSharedPreferences(SettingsActivity.PREFS_NAME, MODE_PRIVATE)
                .getBoolean(SettingsActivity.KEY_HAPTIC_FEEDBACK, true)
        ) {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun renderInfoGpsButton() {
        val active = GpsSyncState.locked
        infoGpsDesc.setText(if (active) R.string.gps_streaming_sub else R.string.tools_gps_desc)
        infoGpsBtn.setBackgroundResource(if (active) R.drawable.bg_btn_log_stop else R.drawable.bg_btn_tonal_sm)
        val fg = ContextCompat.getColor(this, if (active) R.color.osmo_danger else R.color.osmo_ink)
        infoGpsBtnIcon.setImageResource(if (active) R.drawable.ic_lucide_stop else R.drawable.ic_lucide_play)
        infoGpsBtnIcon.setColorFilter(fg)
        infoGpsBtnText.setText(if (active) R.string.btn_stop else R.string.btn_start)
        infoGpsBtnText.setTextColor(fg)
    }

    private fun renderInfoLogsToggle() {
        renderInfoGpsButton()
    }

    @Suppress("DEPRECATION")
    private fun renderBatteryAndInfo() {
        val s = currentStatus
        val pct = s.batteryPercent
        val charging = s.charging
        val colorRes = when {
            pct < 0 -> R.color.osmo_muted
            charging -> R.color.osmo_green
            pct <= 20 -> R.color.osmo_danger
            pct < 90 -> R.color.osmo_accent
            else -> R.color.osmo_green
        }
        val color = ContextCompat.getColor(this, colorRes)
        val iconRes = if (charging) R.drawable.ic_battery_charging else R.drawable.ic_battery
        val text = if (pct in 0..100) "$pct%" else "—"

        // Gallery flat top-bar battery
        galBattIcon.setImageResource(iconRes)
        galBattIcon.imageTintList = android.content.res.ColorStateList.valueOf(color)
        galBattPct.text = text
        galBattPct.setTextColor(color)

        // Info hero card + live Wi-Fi signal bars
        infoCamModel.text = currentModel.name
        infoCamSsid.text = offloadSsid.ifBlank { currentAddress.orEmpty() }
        val rssi = runCatching { getSystemService(WifiManager::class.java)?.connectionInfo?.rssi ?: -60 }.getOrDefault(-60)
        val bars = CameraListAdapter.rssiToLevel(rssi)
        infoSignalBars.setImageResource(
            when (bars) {
                4 -> R.drawable.ic_signal_bars_4
                3 -> R.drawable.ic_signal_bars_3
                2 -> R.drawable.ic_signal_bars_2
                else -> R.drawable.ic_signal_bars_1
            }
        )

        // Device Battery card (title always "Battery"; animated green gradient when charging)
        val battColorRes = when {
            pct < 0 -> R.color.osmo_muted
            charging -> R.color.osmo_green
            pct <= 20 -> R.color.osmo_danger
            pct < 90 -> R.color.osmo_accent
            else -> R.color.osmo_green
        }
        val battColor = ContextCompat.getColor(this, battColorRes)
        infoBattIcon.setImageResource(iconRes)
        infoBattIcon.imageTintList = android.content.res.ColorStateList.valueOf(battColor)
        infoBattLabel.setText(R.string.battery_label)
        infoBattPct.text = text
        infoBattPct.setTextColor(if (pct < 0) ContextCompat.getColor(this, R.color.osmo_ink) else battColor)
        infoBattBar.progress = pct.coerceIn(0, 100)
        infoBattBar.charging = charging
        infoBattBar.barColor = battColor
        infoBattStatus.setText(if (charging) R.string.charger_connected else R.string.charger_not_connected)
        infoBattPower.text = if (s.hasPowerInfo) {
            val maText = when {
                s.batteryMilliAmps > 0 -> "+${s.batteryMilliAmps} mA"
                s.batteryMilliAmps < 0 -> "${s.batteryMilliAmps} mA"
                else -> "0 mA"
            }
            "${s.batteryMilliVolts} mV · $maText"
        } else {
            ""
        }

        // Device Storage section (single vs dual storage with per-store breakdown)
        val sdInserted = s.sdTotalMb > 0
        val hasInt = s.internalTotalMb > 0
        val hasDual = sdInserted && hasInt
        val files = adapter?.allFilesSnapshot().orEmpty()
        fun storeStats(usedMbForStore: Int, filter: (CameraFile) -> Boolean): Array<String> {
            val sub = files.filter(filter)
            val vids = sub.filter { it.isVideo }
            val photos = sub.filter { !it.isVideo }
            val favs = sub.filter { it.starred }
            val synced = sub.count { adapter?.isDownloaded(it.path) == true }
            val syncPct = if (sub.isNotEmpty()) (synced * 100) / sub.size else 0
            val fmt = dev.konraditurbe.osmosis.core.TransferStatsStore::fmtBytes
            val mediaBytes = vids.sumOf { it.sizeBytes } + photos.sumOf { it.sizeBytes }
            val usedBytes = usedMbForStore.toLong() * 1_048_576L
            val otherBytes = (usedBytes - mediaBytes).coerceAtLeast(0L)
            val otherText = if (usedMbForStore > 0 && otherBytes >= 1_048_576L) "~${fmt(otherBytes)}" else ""
            return arrayOf(
                "${vids.size} (${fmt(vids.sumOf { it.sizeBytes })})",
                "${photos.size} (${fmt(photos.sumOf { it.sizeBytes })})",
                "${favs.size} (${fmt(favs.sumOf { it.sizeBytes })})",
                "$synced / ${sub.size} ($syncPct%)",
                otherText,
            )
        }

        val intTotalMb = if (hasInt) s.internalTotalMb else if (sdInserted) 0 else s.storageTotalMb.coerceAtLeast(0)
        val intFreeMb = if (hasInt) s.internalFreeMb.coerceAtLeast(0) else if (sdInserted) 0 else s.storageFreeMb.coerceAtLeast(0)
        val intUsedMb = (intTotalMb - intFreeMb).coerceAtLeast(0)
        val sdTotalMb = if (sdInserted) s.sdTotalMb else 0
        val sdFreeMb = if (sdInserted) s.sdFreeMb.coerceAtLeast(0) else 0
        val sdUsedMb = (sdTotalMb - sdFreeMb).coerceAtLeast(0)

        val sdStats = storeStats(sdUsedMb) { if (hasDual) (it.storage == 0 && it.storageKnown) else true }
        val intStats = storeStats(intUsedMb) { if (hasDual) (it.storage != 0 && it.storageKnown) else true }
        val combStats = storeStats(intUsedMb + sdUsedMb) { true }

        fun bindGrid(root: View, vals: Array<String>) {
            root.findViewById<TextView>(R.id.kvVideos).text = vals[0]
            root.findViewById<TextView>(R.id.kvPhotos).text = vals[1]
            root.findViewById<TextView>(R.id.kvFavs).text = vals[2]
            root.findViewById<TextView>(R.id.kvSynced).text = vals[3]
            root.findViewById<TextView>(R.id.kvOther).text = vals[4].ifBlank { "—" }
        }

        val totalMb = if (hasDual) (intTotalMb + sdTotalMb) else if (sdInserted) sdTotalMb else intTotalMb
        val freeMb = if (hasDual) (intFreeMb + sdFreeMb) else if (sdInserted) sdFreeMb else intFreeMb
        val usedMb = (totalMb - freeMb).coerceAtLeast(0)
        val storPct = if (totalMb > 0) ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100) else 0
        val storColor = ContextCompat.getColor(
            this,
            when {
                storPct >= 90 -> R.color.osmo_danger
                storPct >= 78 -> R.color.osmo_warn
                else -> R.color.osmo_green
            },
        )
        infoStorageLabel.setText(
            when {
                hasDual -> R.string.internal_plus_sd
                sdInserted -> R.string.sd_card_title
                else -> R.string.internal_storage_title
            },
        )
        infoStoragePct.text = if (totalMb > 0) "$storPct%" else "—"
        infoStoragePct.setTextColor(if (totalMb > 0 && storPct >= 78) storColor else ContextCompat.getColor(this, R.color.osmo_ink))
        infoStorageBar.progress = storPct
        infoStorageBar.setIndicatorColor(storColor)
        infoStorageFree.text = if (totalMb > 0) "%.2f GB Free".format(java.util.Locale.US, freeMb / 1024f) else ""
        infoStorageUsed.text = if (totalMb > 0) "%.2f GB of %.2f GB used".format(java.util.Locale.US, usedMb / 1024f, totalMb / 1024f) else ""

        bindGrid(infoStorageGrid, if (hasDual) combStats else if (sdInserted) sdStats else intStats)
        infoSdMissingCard.visibility = if (!hasDual && !sdInserted) View.VISIBLE else View.GONE
        btnInfoStorageViewMore.visibility = if (hasDual) View.VISIBLE else View.GONE
        btnInfoStorageViewMore.setOnClickListener {
            startActivity(
                android.content.Intent(this, StorageDetailsActivity::class.java)
                    .putExtra(StorageDetailsActivity.EXTRA_INT_TOTAL_MB, intTotalMb.toLong())
                    .putExtra(StorageDetailsActivity.EXTRA_INT_USED_MB, intUsedMb.toLong())
                    .putExtra(StorageDetailsActivity.EXTRA_INT_FREE_MB, intFreeMb.toLong())
                    .putExtra(StorageDetailsActivity.EXTRA_INT_VIDEOS, intStats[0])
                    .putExtra(StorageDetailsActivity.EXTRA_INT_PHOTOS, intStats[1])
                    .putExtra(StorageDetailsActivity.EXTRA_INT_FAVS, intStats[2])
                    .putExtra(StorageDetailsActivity.EXTRA_INT_SYNCED, intStats[3])
                    .putExtra(StorageDetailsActivity.EXTRA_INT_OTHER, intStats[4])
                    .putExtra(StorageDetailsActivity.EXTRA_SD_TOTAL_MB, sdTotalMb.toLong())
                    .putExtra(StorageDetailsActivity.EXTRA_SD_USED_MB, sdUsedMb.toLong())
                    .putExtra(StorageDetailsActivity.EXTRA_SD_FREE_MB, sdFreeMb.toLong())
                    .putExtra(StorageDetailsActivity.EXTRA_SD_VIDEOS, sdStats[0])
                    .putExtra(StorageDetailsActivity.EXTRA_SD_PHOTOS, sdStats[1])
                    .putExtra(StorageDetailsActivity.EXTRA_SD_FAVS, sdStats[2])
                    .putExtra(StorageDetailsActivity.EXTRA_SD_SYNCED, sdStats[3])
                    .putExtra(StorageDetailsActivity.EXTRA_SD_OTHER, sdStats[4])
                    .putExtra(StorageDetailsActivity.EXTRA_COMB_VIDEOS, combStats[0])
                    .putExtra(StorageDetailsActivity.EXTRA_COMB_PHOTOS, combStats[1])
                    .putExtra(StorageDetailsActivity.EXTRA_COMB_FAVS, combStats[2])
                    .putExtra(StorageDetailsActivity.EXTRA_COMB_SYNCED, combStats[3])
                    .putExtra(StorageDetailsActivity.EXTRA_COMB_OTHER, combStats[4]),
            )
        }

        // Compute thumbnail cache size off the main thread (guarded against teardown & overlapping scans)
        if (thumbCacheScanRunning.compareAndSet(false, true)) {
            Thread {
                try {
                    val dir = cacheDir.resolve("thumb_cache")
                    val bytes = if (dir.exists()) dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L
                    val label = dev.konraditurbe.osmosis.core.TransferStatsStore.fmtBytes(bytes)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) infoThumbCache.text = label
                    }
                } finally {
                    thumbCacheScanRunning.set(false)
                }
            }.start()
        }

        // Model-gated Tools cards
        infoGpsCard.visibility = if (currentModel.gpsSync) View.VISIBLE else View.GONE
        infoRtmpCard.visibility = if (currentModel.livestream) View.VISIBLE else View.GONE
        infoRtmpDesc.text = getString(R.string.tools_rtmp_desc, currentModel.name)
        renderInfoLogsToggle()
    }

    private fun renderStatsTab() {
        val store = dev.konraditurbe.osmosis.core.TransferStatsStore
        val ov = store.computeOverview(this, currentModel.name, statsRange, statsCustomFromMs, statsCustomToMs)
        statsRangeLabel.text = statsRange.label
        statsOvFiles.text = "${ov.filesCount}"
        statsOvSize.text = store.fmtBytes(ov.totalBytes)
        statsOvMax.text = store.fmtSpeed(ov.maxSpeedBps)
        statsOvAvg.text = store.fmtSpeed(ov.avgSpeedBps)

        if (statsRange == dev.konraditurbe.osmosis.core.TransferStatsStore.Range.CUSTOM && statsCustomFromMs > 0L) {
            val df = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US)
            statsCustomRow.visibility = View.VISIBLE
            statsCustomText.text = "${df.format(java.util.Date(statsCustomFromMs))} – ${df.format(java.util.Date(statsCustomToMs))}"
        } else {
            statsCustomRow.visibility = View.GONE
        }

        val batches = store.getBatches(this, currentModel.name)
        btnStatsViewAll.visibility = if (batches.isNotEmpty()) View.VISIBLE else View.GONE
        statsRecentContainer.removeAllViews()
        if (batches.isEmpty()) {
            statsRecentContainer.addView(
                TransferUiHelpers.buildEmptyCard(
                    this,
                    "No transfers yet",
                    "Download clips from Gallery to see transfer speed & history.",
                ),
            )
        } else {
            batches.take(5).forEach { statsRecentContainer.addView(TransferUiHelpers.buildBatchCard(this, it)) }
        }
    }

    private fun showStatsRangePicker() {
        val ranges = dev.konraditurbe.osmosis.core.TransferStatsStore.Range.values()
        val labels = ranges.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Overview Range")
            .setItems(labels) { _, which ->
                val picked = ranges[which]
                if (picked == dev.konraditurbe.osmosis.core.TransferStatsStore.Range.CUSTOM) {
                    showStatsCustomDateDialog()
                } else {
                    statsRange = picked
                    renderStatsTab()
                }
            }
            .show()
    }

    private fun showStatsCustomDateDialog() {
        val nowCal = java.util.Calendar.getInstance()
        val startCal = java.util.Calendar.getInstance().apply {
            if (statsCustomFromMs > 0L) timeInMillis = statsCustomFromMs else add(java.util.Calendar.DAY_OF_YEAR, -7)
        }
        android.app.DatePickerDialog(
            this,
            { _, y, m, d ->
                val from = java.util.Calendar.getInstance().apply {
                    set(y, m, d, 0, 0, 0)
                    set(java.util.Calendar.MILLISECOND, 0)
                }
                val endInit = java.util.Calendar.getInstance().apply {
                    if (statsCustomToMs > 0L) timeInMillis = statsCustomToMs else timeInMillis = nowCal.timeInMillis
                    if (timeInMillis < from.timeInMillis) timeInMillis = from.timeInMillis
                }
                android.app.DatePickerDialog(
                    this,
                    { _, ey, em, ed ->
                        val to = java.util.Calendar.getInstance().apply {
                            set(ey, em, ed, 23, 59, 59)
                            set(java.util.Calendar.MILLISECOND, 999)
                        }
                        statsCustomFromMs = from.timeInMillis
                        statsCustomToMs = maxOf(from.timeInMillis, to.timeInMillis)
                        statsRange = dev.konraditurbe.osmosis.core.TransferStatsStore.Range.CUSTOM
                        renderStatsTab()
                    },
                    endInit.get(java.util.Calendar.YEAR),
                    endInit.get(java.util.Calendar.MONTH),
                    endInit.get(java.util.Calendar.DAY_OF_MONTH),
                ).apply {
                    setTitle("To date")
                    datePicker.minDate = from.timeInMillis
                }.show()
            },
            startCal.get(java.util.Calendar.YEAR),
            startCal.get(java.util.Calendar.MONTH),
            startCal.get(java.util.Calendar.DAY_OF_MONTH),
        ).apply { setTitle("From date") }.show()
    }

    private fun showSpeedEstimatesDialog() {
        val store = dev.konraditurbe.osmosis.core.TransferStatsStore
        val ov = store.computeOverview(this, currentModel.name, statsRange, statsCustomFromMs, statsCustomToMs)
        if (ov.avgSpeedBps <= 0L) {
            AlertDialog.Builder(this)
                .setTitle("Speed Estimates")
                .setMessage("Complete a transfer to unlock estimated offload times based on your camera's real-world speed.")
                .setPositiveButton("Close", null)
                .show()
            return
        }
        val s = currentStatus
        val sdIn = s.sdTotalMb > 0
        val intIn = s.internalTotalMb > 0
        val fullMb = when {
            sdIn && intIn -> (s.sdTotalMb + s.internalTotalMb).toLong()
            sdIn -> s.sdTotalMb.toLong()
            intIn -> s.internalTotalMb.toLong()
            else -> s.storageTotalMb.coerceAtLeast(0).toLong()
        }
        val freeMb = when {
            sdIn && intIn -> (s.sdFreeMb.coerceAtLeast(0) + s.internalFreeMb.coerceAtLeast(0)).toLong()
            sdIn -> s.sdFreeMb.coerceAtLeast(0).toLong()
            intIn -> s.internalFreeMb.coerceAtLeast(0).toLong()
            else -> s.storageFreeMb.coerceAtLeast(0).toLong()
        }
        val usedMb = (fullMb - freeMb).coerceAtLeast(0L)
        val gb = 1_073_741_824L
        val mb = 1_048_576L
        val usedBytes = usedMb * mb
        val fullBytes = fullMb * mb

        val wrap = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val pad = TransferUiHelpers.dp(this@MainActivity, 14)
            setPadding(pad, TransferUiHelpers.dp(this@MainActivity, 6), pad, 0)
        }
        wrap.addView(TextView(this).apply {
            text = "${store.fmtSpeed(ov.avgSpeedBps)} avg   ·   Max ${store.fmtSpeed(ov.maxSpeedBps)}"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.osmo_ink))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        if (usedBytes > 0L) {
            wrap.addView(android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setBackgroundResource(R.drawable.bg_reason_amber)
                setPadding(
                    TransferUiHelpers.dp(this@MainActivity, 12),
                    TransferUiHelpers.dp(this@MainActivity, 9),
                    TransferUiHelpers.dp(this@MainActivity, 12),
                    TransferUiHelpers.dp(this@MainActivity, 9),
                )
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = TransferUiHelpers.dp(this@MainActivity, 10) }
                addView(TextView(this@MainActivity).apply {
                    text = "Current data (%.2f GB)".format(java.util.Locale.US, usedMb / 1024.0)
                    setTextColor(0xFFFDE68A.toInt())
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    layoutParams = android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(TextView(this@MainActivity).apply {
                    text = store.fmtEstimate(usedBytes, ov.avgSpeedBps)
                    setTextColor(ContextCompat.getColor(this@MainActivity, R.color.osmo_accent))
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                })
            })
        }
        val rows = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card_neutral)
        }
        val presets = mutableListOf(
            "100 MB" to 100L * mb,
            "1 GB" to 1L * gb,
            "5 GB" to 5L * gb,
            "10 GB" to 10L * gb,
            "25 GB" to 25L * gb,
            "50 GB" to 50L * gb,
            "100 GB" to 100L * gb,
            "250 GB" to 250L * gb,
            "500 GB" to 500L * gb,
            "1 TB" to 1024L * gb,
            "1.5 TB" to 1536L * gb,
            "2 TB" to 2048L * gb,
        )
        if (fullBytes > 0L) {
            presets.add("Full camera (%.2f GB)".format(java.util.Locale.US, fullMb / 1024.0) to fullBytes)
        }
        presets.forEachIndexed { idx, (label, bytes) ->
            if (idx > 0) rows.addView(TransferUiHelpers.buildDivider(this))
            rows.addView(TransferUiHelpers.buildInfoRow(this, label, store.fmtEstimate(bytes, ov.avgSpeedBps)))
        }
        wrap.addView(android.widget.ScrollView(this).apply {
            addView(rows)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                TransferUiHelpers.dp(this@MainActivity, 320),
            ).apply { topMargin = TransferUiHelpers.dp(this@MainActivity, 10) }
        })
        wrap.addView(TextView(this).apply {
            text = "Estimated from ${store.fmtSpeed(ov.avgSpeedBps)} avg across ${ov.filesCount} file(s). Actual time varies with Wi-Fi signal and file count."
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.osmo_muted))
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = TransferUiHelpers.dp(this@MainActivity, 8) }
        })

        AlertDialog.Builder(this)
            .setTitle("Speed Estimates")
            .setView(wrap)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun onMultiFavoriteClicked() {
        val ad = adapter ?: return
        val dl = datalink ?: run { toast(getString(R.string.not_connected)); return }
        val picked = ad.multiSelectedFiles()
        if (picked.isEmpty()) return
        val targetStarred = picked.any { !it.starred }
        ad.exitSelectMode()
        val toChange = mutableListOf<Triple<CameraFile, Long, Boolean>>()
        var skipped = 0
        for (f in picked) {
            if (f.starred == targetStarred) continue
            val h = if (f.opHandle != 0L) f.opHandle else f.cmdHandle
            if (h == 0L) { skipped++; continue }
            val prev = f.starred
            ad.setStarredByPath(f.path, targetStarred)
            toChange.add(Triple(f, h, prev))
        }
        val verb = if (targetStarred) "Favorited" else "Unfavorited"
        if (toChange.isEmpty()) {
            if (skipped > 0) toast("$skipped unsupported")
            return
        }
        cmdExec.execute {
            var okCount = 0
            var failCount = 0
            val failed = mutableListOf<Pair<String, Boolean>>()
            for ((f, h, prev) in toChange) {
                if (datalink !== dl) {
                    failCount++
                    failed.add(f.path to prev)
                    continue
                }
                val ok = runCatching { dl.setFavorite(h, targetStarred) }.getOrDefault(false)
                if (ok) {
                    okCount++
                } else {
                    failCount++
                    failed.add(f.path to prev)
                }
            }
            main.post {
                for ((path, prev) in failed) ad.setStarredByPath(path, prev)
                val parts = mutableListOf<String>()
                if (okCount > 0) parts.add("$verb $okCount")
                if (failCount > 0) parts.add("$failCount failed")
                if (skipped > 0) parts.add("$skipped unsupported")
                if (parts.isNotEmpty()) toast(parts.joinToString(" · "))
            }
        }
    }

    private fun onMultiDeleteClicked() {
        val ad = adapter ?: return
        val dl = datalink ?: run { toast(getString(R.string.not_connected)); return }
        val picked = ad.multiSelectedFiles()
        if (picked.isEmpty()) return
        val (deletable, skipped) = picked.partition { it.deletable }
        val phonePicked = picked.filter { ad.isDownloaded(it.path) }
        if (deletable.isEmpty() && phonePicked.isEmpty()) {
            toast(getString(R.string.bulk_delete_none))
            return
        }
        val totalBytes = (if (deletable.isNotEmpty()) deletable else phonePicked).sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val body = buildString {
            val count = if (deletable.isNotEmpty()) deletable.size else phonePicked.size
            append("$count file(s) · ${fmtBytes(totalBytes)}")
            if (deletable.isNotEmpty() && skipped.isNotEmpty()) append("\n\n").append(getString(R.string.bulk_delete_skipping, skipped.size))
            when {
                deletable.isNotEmpty() && phonePicked.isNotEmpty() ->
                    append("\n\nDelete removes from the camera permanently. Delete from Phone only removes downloaded copies (${phonePicked.size}).")
                phonePicked.isNotEmpty() ->
                    append("\n\nThese files cannot be deleted from the camera, but you can remove their downloaded copies from your phone.")
                else ->
                    append("\n\nThis permanently deletes them from the camera. It cannot be undone.")
            }
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(if (deletable.isNotEmpty()) "Delete from camera?" else "Delete from phone?")
            .setMessage(body)
            .setNegativeButton(R.string.cancel, null)
        if (phonePicked.isNotEmpty()) {
            val phoneLabel = if (phonePicked.size < picked.size) {
                "Delete from Phone (${phonePicked.size})"
            } else {
                "Delete from Phone"
            }
            builder.setNeutralButton(phoneLabel) { _, _ ->
                ad.exitSelectMode()
                deleteFilesFromPhone(phonePicked)
            }
        }
        if (deletable.isNotEmpty()) {
            builder.setPositiveButton(R.string.delete) { _, _ ->
                ad.exitSelectMode()
                runBulkDelete(deletable, dl)
            }
        }
        val dlg = builder.show()
        if (deletable.isNotEmpty()) {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE)
                ?.setTextColor(ContextCompat.getColor(this, R.color.osmo_danger))
        }
        if (phonePicked.isNotEmpty()) {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL)
                ?.setTextColor(ContextCompat.getColor(this, R.color.osmo_accent))
        }
    }

    private fun deleteFilesFromPhone(files: List<CameraFile>) {
        Thread {
            val removedPaths = mutableListOf<String>()
            for (f in files) {
                val uri = MediaDownloader.downloadedUri(this, f) ?: continue
                val rows = runCatching { contentResolver.delete(uri, null, null) }.getOrDefault(0)
                if (rows > 0) removedPaths.add(f.path)
            }
            main.post {
                if (removedPaths.isNotEmpty()) {
                    adapter?.unmarkDownloaded(removedPaths)
                    toast("Deleted ${removedPaths.size} file(s) from phone")
                    logLine("DELETE PHONE OK: ${removedPaths.size} file(s)")
                } else {
                    toast("Could not delete from phone")
                }
            }
        }.start()
    }

    // ---- lazy grid pagination (pull up past the last row to load older pages) --------------------
    private var loadingMore = false
    /** DEBUG `--ez pageauto true`: chain [loadMorePages] until the session reports no older page. */
    private var pageAuto = false
    private var storageForBit = HashMap<Int, Int>()   // handle store-bit (0/1) -> resolved /v2 mount (cached)

    /** Stamp each file's HTTP storage index (per-file, by its handle's store bit) and sort newest-first —
     *  shared by the initial fetch and every lazily-loaded older page. See [resolveStorage]. */
    private fun applyStorageAndSort(files: List<CameraFile>): List<CameraFile> {
        // Drone media is index-addressed (/v1?file_index=…) — there is no /v2 mount to resolve, and its
        // names carry no `_<14 digits>_` stamp for the camera sort to key on, so order by the manifest's
        // own mtime + index instead. Probing storage here would fire a pointless HEAD per file.
        if (files.any { it.isIndexed }) return files.sortedWith(
            compareByDescending<CameraFile> { it.mtimeEpoch }.thenByDescending { it.fileIndex }
        )
        val out = files.map { f -> f.copy(storage = resolveStorage(f)) }
        return out.sortedWith(compareByDescending<CameraFile> { it.timestamp }.thenByDescending { it.seq })
    }

    /**
     * The `/v2?storage=N` mount for [f], resolved **per file** from its handle's store bit — so even a
     * manifest that fails to split its SD+internal lists into separate groups (the Action 6 has a history
     * of that) still stamps each file's own store correctly, rather than lumping one mount onto both.
     *
     * The handle encodes the physical store: internal sets bit `0x40000000` (Nano `0x4010xxxx`, Xtra/
     * Action 5 internal `0x4004xxxx` → `storage=1`), SD clears it (Xtra SD `0x0004xxxx` → `storage=0`).
     * That's only a **guess** (held 26/26 in the Xtra pcap + on the Nano, but single-store models aren't
     * uniform — Nano/Action 6 serve at storage=1, the Pocket 3 at storage=0), so one HEAD per distinct
     * store confirms it, correcting on a miss. The (bit → mount) result is cached, so a whole manifest
     * costs at most two probes. Photos carry no delete handle → use the group-fitted [CameraFile.cmdHandle];
     * a file with no handle at all (a photos-only list) → direct probe, uncached.
     */
    private fun resolveStorage(f: CameraFile): Int {
        // Pocket 3 (single microSD) is pinned to 0 — no handle math, no probe. See StorageRules.
        if (currentModel.singleSdStorage) return 0
        // The session already knows: this record came back from the store-specific query (cursor
        // 0x00000001 = SD, 0x40000001 = internal), so the mount is a fact, not an inference. Nothing
        // below this line runs for such a file — no handle bit, no HEAD.
        if (f.storageKnown) return f.storage
        // Guess the mount from the record handle's store bit, then confirm with one HEAD (cached per bit).
        val bit = dev.konraditurbe.osmosis.core.StorageRules.mountGuess(false, f.handle, f.cmdHandle)
            ?: return probeStorage(f)
        return storageForBit.getOrPut(bit) {
            val other = 1 - bit
            when {
                http.headCode(PathAddressing.byPath(bit, f.path)) == 200 -> bit
                http.headCode(PathAddressing.byPath(other, f.path)) == 200 -> other
                else -> bit
            }
        }
    }

    /** Blind mount probe for a file with no handle at all (e.g. a photos-only list, no fittable handle). */
    private fun probeStorage(f: CameraFile): Int {
        for (s in intArrayOf(1, 0)) if (http.headCode(PathAddressing.byPath(s, f.path)) == 200) return s
        return 0
    }

    /**
     * Pull-up-to-load-more: while the grid is scrolled to the very bottom and there are more pages, an
     * upward drag raises + fades in the bottom spinner; releasing past the threshold spins it and fetches
     * the next (older) page. We only OBSERVE touches (never consume them) so normal scrolling/taps still
     * work — the grid absorbs the scroll, and any extra past the bottom is our "pull".
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun installPullToLoadMore() {
        val spinner = findViewById<View>(R.id.loadMoreSpinner) ?: return
        val armPx = resources.displayMetrics.density * 88f       // drag distance to arm the load
        var lastY = 0f
        var pull = 0f
        fun render() {
            if (loadingMore) return
            val p = (pull / armPx).coerceIn(0f, 1f)
            if (p <= 0f) { spinner.visibility = View.GONE; return }
            spinner.visibility = View.VISIBLE
            spinner.alpha = p
            spinner.scaleX = 0.6f + 0.4f * p; spinner.scaleY = spinner.scaleX
            spinner.translationY = (1f - p) * armPx * 0.5f       // rises from below as you pull
        }
        grid.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { lastY = ev.y; pull = 0f }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dy = lastY - ev.y; lastY = ev.y
                    val more = datalink?.moreAvailable == true
                    if (!loadingMore && more && !grid.canScrollVertically(1) && dy > 0f)
                        pull = (pull + dy).coerceAtMost(armPx * 1.4f)
                    else if (pull > 0f && dy < 0f)
                        pull = (pull + dy).coerceAtLeast(0f)
                    render()
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    if (!loadingMore && pull >= armPx) loadMorePages()
                    else if (!loadingMore) spinner.animate().alpha(0f).setDuration(150)
                        .withEndAction { spinner.visibility = View.GONE }.start()
                    pull = 0f
                }
            }
            false   // never consume — grid keeps handling scroll + cell taps
        }
    }

    /** Fetch + append the next older page (guarded against re-entrancy); spinner spins meanwhile. */
    private fun loadMorePages() {
        val dl = datalink ?: return
        if (loadingMore || !dl.moreAvailable) return
        loadingMore = true
        findViewById<View>(R.id.loadMoreSpinner)?.apply {
            visibility = View.VISIBLE; alpha = 1f; scaleX = 1f; scaleY = 1f; translationY = 0f
        }
        Thread {
            val more = runCatching {
                applyStorageAndSort(dl.fetchNextPage())
            }.getOrElse { emptyList() }
            main.post {
                adapter?.append(more)
                findViewById<View>(R.id.loadMoreSpinner)?.animate()?.alpha(0f)?.setDuration(180)
                    ?.withEndAction { findViewById<View>(R.id.loadMoreSpinner)?.visibility = View.GONE }?.start()
                if (more.isNotEmpty()) logLine("Loaded ${more.size} older (${adapter?.totalFiles() ?: 0} total)")
                else logLine("No more media to load.")
                loadingMore = false
                if (pageAuto && dl.moreAvailable) main.postDelayed({ loadMorePages() }, 400)
            }
        }.start()
    }

    private fun pillName() = "${currentModel.name} ${offloadSsid.substringAfterLast('-', "")}".trim()

    /** Live camera status → refresh dynamic battery + Info cards. */
    private fun onCameraStatus(s: CameraStatus) {
        currentStatus = s
        if (gridGroup.visibility == View.VISIBLE) renderBatteryAndInfo()
    }

    /**
     * Connection progress shown in the selector (between the hint and the camera list), from tapping
     * a camera through pairing, WiFi join, and the datalink manifest to the first media. 0 hides it,
     * 100 completes and hides (the grid takes over).
     */
    private var connectT0Ms = 0L
    private var loadingManifest = false
    @Volatile private var refreshInFlight = false

    private fun showGalleryLoadIndeterminate() {
        if (!::galLoadBar.isInitialized) return
        galLoadBar.animate().cancel()
        galLoadBar.isIndeterminate = true
        galLoadBar.alpha = 1f
        galLoadBar.visibility = View.VISIBLE
    }

    private fun showGalleryLoadProgress(completed: Int, total: Int) {
        if (!::galLoadBar.isInitialized || total <= 0) return
        galLoadBar.animate().cancel()
        if (galLoadBar.isIndeterminate) {
            galLoadBar.isIndeterminate = false
        }
        galLoadBar.max = total
        galLoadBar.setProgressCompat(completed.coerceIn(0, total), true)
        galLoadBar.alpha = 1f
        galLoadBar.visibility = View.VISIBLE
    }

    private fun fadeOutGalleryLoadBar() {
        if (!::galLoadBar.isInitialized || galLoadBar.visibility != View.VISIBLE) return
        galLoadBar.animate().cancel()
        galLoadBar.animate()
            .alpha(0f)
            .setDuration(220L)
            .withEndAction {
                galLoadBar.visibility = View.GONE
                galLoadBar.alpha = 1f
            }
            .start()
    }

    private fun hideGalleryLoadBar() {
        if (!::galLoadBar.isInitialized) return
        galLoadBar.animate().cancel()
        galLoadBar.visibility = View.GONE
        galLoadBar.alpha = 1f
    }
    private var connectGattMs = 0L
    private var connectPairMs = 0L
    private var connectWifiMs = 0L
    private var connTimingLogged = false

    private fun logConnectMilestone(stage: Int) {
        val now = android.os.SystemClock.elapsedRealtime()
        when (stage) {
            3 -> {
                connectT0Ms = now; connectGattMs = 0L; connectPairMs = 0L; connectWifiMs = 0L
                connTimingLogged = false
            }
            15 -> if (connectT0Ms > 0L && connectGattMs == 0L) connectGattMs = now - connectT0Ms
            28 -> if (connectT0Ms > 0L && connectPairMs == 0L) connectPairMs = now - connectT0Ms
            58 -> if (connectT0Ms > 0L && connectWifiMs == 0L) connectWifiMs = now - connectT0Ms
            100 -> if (connectT0Ms > 0L && !connTimingLogged) {
                connTimingLogged = true
                val total = now - connectT0Ms
                logLine("CONNECT TIMING: gatt=${connectGattMs}ms pair=${connectPairMs}ms wifi=${connectWifiMs}ms total=${total}ms")
            }
        }
    }

    private fun setConnectProgress(pct: Int) {
        logConnectMilestone(pct)
        val apply = {
            connectBar.visibility = View.GONE
            when {
                pct <= 0 || pct >= 100 -> dismissConnectionSheet()
                else -> if (connSheetController.isShowing) updateConnectionSheetSteps(pct)
            }
            updateKeepScreenOn()
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            apply()
        } else {
            main.post { apply() }
        }
    }

    private fun expandBurstCached(f: CameraFile, dl: MediaSession): List<CameraFile> {
        val key = f.groupKey ?: return listOf(f)
        burstGroupCache[key]?.let { return it }
        val lock = burstLocks.computeIfAbsent(key) { Any() }
        synchronized(lock) {
            burstGroupCache[key]?.let { return it }
            val frames = runCatching { dl.expandBurstGroup(f) }.getOrElse { listOf(f) }
            if (frames.isNotEmpty()) {
                burstGroupCache[key] = frames
                main.post {
                    if (!isFinishing && !isDestroyed) {
                        adapter?.setBurstFrames(key, frames)
                    }
                }
            }
            return frames
        }
    }

    private fun prefetchSelectedBursts(selected: List<CameraFile>) {
        val dl = datalink ?: return
        for (f in selected) {
            val key = f.groupKey ?: continue
            if (!f.isBurst || burstGroupCache.containsKey(key) || !burstExpanding.add(key)) continue
            burstExec.execute {
                try {
                    if (datalink === dl && !isFinishing && !isDestroyed) {
                        expandBurstCached(f, dl)
                    }
                } finally {
                    burstExpanding.remove(key)
                }
            }
        }
    }

    /** Open the full-screen preview for the tapped cell; queue changes flow back via the launcher. For a
     *  burst/interval group, first enumerate its frames off-UI (cached) so the viewer opens with the
     *  thumbnail strip ready. */
    private fun openPreview(f: CameraFile) {
        val dl = datalink
        val key = f.groupKey
        if (f.isBurst && dl != null) {
            val cached = key?.let { burstGroupCache[it] }
            if (cached != null) {
                launchPreview(f, cached)
            } else {
                toast(getString(if (f.isVideo) R.string.loading_chapters else R.string.loading_burst))
                Thread {
                    val frames = expandBurstCached(f, dl)
                    main.post { launchPreview(f, frames) }
                }.start()
            }
        } else launchPreview(f, emptyList())
    }

    private fun launchPreview(f: CameraFile, group: List<CameraFile>) {
        val ad = adapter ?: return
        // Hand the preview the current filtered list + the tapped item's index so it can swipe prev/next.
        dev.konraditurbe.osmosis.net.PreviewNav.items = ad.visibleFiles()
        val startIndex = ad.visibleIndexOf(f.path)
        previewLauncher.launch(MediaPreviewActivity.intent(
            this, "192.168.2.1", f, startIndex, ad.isQueuedPath(f.path), ad.trimForPath(f.path), group))
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }

    /**
     * Long-press a cell → an actions dialog: **Favorite/Unfavorite** (DUML 0x02/0xbf) and, when the file
     * has a delete handle, **Delete** (0x00/0x28). Both are camera writes run off the UI thread. Keeping
     * these on the grid (not the preview) means the preview never touches the datalink.
     */
    private fun onGridLongPress(f: CameraFile) {
        val dl = datalink ?: run { logLine("Long-press: no live datalink session."); toast(getString(R.string.not_connected)); return }
        val fav = getString(if (f.starred) R.string.unfavorite else R.string.favorite)
        val del = getString(R.string.delete)
        val actions = if (f.deletable) arrayOf(fav, del) else arrayOf(fav)
        AlertDialog.Builder(this)
            .setTitle(f.name)
            .setItems(actions) { _, which ->
                if (actions[which] == del) confirmDelete(f, dl) else toggleFavorite(f, dl)
            }
            .show()
    }

    /** Toggle the camera's ⭐ favorite for [f] (DUML 0x02/0xbf). Optimistic grid badge; the write runs on
     *  the serialized favorite worker and reverts the badge on failure. */
    private fun toggleFavorite(f: CameraFile, dl: MediaSession) {
        val prev = f.starred
        val on = !prev
        // A drone addresses by file_index; a path camera by its manifest handle, or the manifest-fitted
        // one for photos (a hardcoded Nano formula is why photo favorites failed on the Xtra — see
        // withCmdHandles). opHandle covers handle and file_index; cmdHandle is the photo fallback.
        val favHandle = if (f.opHandle != 0L) f.opHandle else f.cmdHandle
        if (favHandle == 0L) { toast(getString(R.string.favorite_no_handle, f.name)); return }
        // Optimistic badge only — the camera's manifest is the single source of truth for star state, so a
        // reload shows whatever the camera reports (the Xtra reports none; that's fine, we don't fake it).
        adapter?.setStarredByPath(f.path, on)
        cmdExec.execute {
            val ok = runCatching { dl.setFavorite(favHandle, on) }.getOrDefault(false)
            if (!ok) main.post { adapter?.setStarredByPath(f.path, prev); toast(getString(R.string.favorite_failed)) }
        }
    }

    /** Confirm + delete [f] from the camera (DUML 0x00/0x28) — irreversible, so it's gated by a dialog. */
    private fun confirmDelete(f: CameraFile, dl: MediaSession) {
        val hx = "0x%08x".format(f.opHandle)
        val hasPhoneCopy = adapter?.isDownloaded(f.path) == true
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.delete_from_camera_title)
            .setMessage(getString(R.string.delete_from_camera_message, f.name, hx))
            .setNegativeButton(R.string.cancel, null)
        if (hasPhoneCopy) {
            builder.setNeutralButton("Delete from Phone") { _, _ ->
                deleteFilesFromPhone(listOf(f))
            }
        }
        builder.setPositiveButton(R.string.delete) { _, _ ->
            logLine("DELETE requested: ${f.name} (handle $hx)")
            toast(getString(R.string.deleting, f.name))
            cmdExec.execute {
                val status = runCatching { dl.deleteFiles(listOf(f.opHandle)) }.getOrNull()
                main.post {
                    when (status) {
                        0 -> {
                            logLine("DELETE OK (status 0x0000): ${f.name}")
                            toast(getString(R.string.deleted, f.name))
                            removeFromGrid(f.path)
                        }
                        null -> { logLine("DELETE: no response (timeout / no session)."); toast(getString(R.string.delete_no_response)) }
                        else -> {
                            logLine("DELETE failed: status 0x%04x for %s".format(status, f.name))
                            toast(getString(R.string.delete_failed, status))
                        }
                    }
                }
            }
        }
        val dlg = builder.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)
            ?.setTextColor(ContextCompat.getColor(this, R.color.osmo_danger))
        if (hasPhoneCopy) {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL)
                ?.setTextColor(ContextCompat.getColor(this, R.color.osmo_accent))
        }
    }

    /**
     * Confirm + delete everything ticked in Select mode.
     *
     * One `0x00/0x28` carries the whole selection — the official app deleting eleven files sends a
     * single command with eleven handles and gets one `0000` back, so this is not a loop over
     * [confirmDelete] and must not become one: eleven round trips would each pay the write-window
     * re-registration, and a partial failure halfway through leaves no way to say what went.
     *
     * Files the manifest gave no usable handle for are dropped from the batch rather than guessed at
     * — [CameraFile.deletable] already covers both a missing handle (a Pocket 3 still) and one shared
     * with another file, which for an irreversible command must disqualify every claimant.
     */
    private fun onBulkDeleteClicked() {
        val ad = adapter ?: return
        val dl = datalink ?: return
        val picked = ad.selectedEntries().map { it.first }
        if (picked.isEmpty()) return
        val (deletable, skipped) = picked.partition { it.deletable }
        if (deletable.isEmpty()) { toast(getString(R.string.bulk_delete_none)); return }

        // Name the first few rather than all of them: the count is in the title, and a dialog listing
        // forty filenames scrolls the buttons off screen.
        val shown = deletable.take(BULK_DELETE_NAMES_SHOWN).joinToString("\n") { it.name }
        val more = deletable.size - BULK_DELETE_NAMES_SHOWN
        val body = buildString {
            append(shown)
            if (more > 0) append("\n").append(getString(R.string.bulk_delete_and_more, more))
            if (skipped.isNotEmpty()) append("\n\n").append(getString(R.string.bulk_delete_skipping, skipped.size))
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.bulk_delete_title, deletable.size))
            .setMessage(getString(R.string.bulk_delete_message, body))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> runBulkDelete(deletable, dl) }
            .show()
    }

    private fun runBulkDelete(files: List<CameraFile>, dl: MediaSession) {
        val handles = files.map { it.opHandle }
        logLine("DELETE requested: ${files.size} files, handles " +
            handles.joinToString(" ") { "0x%08x".format(it) })
        toast(getString(R.string.bulk_deleting, files.size))
        cmdExec.execute {
            val status = runCatching { dl.deleteFiles(handles) }.getOrNull()
            main.post {
                when (status) {
                    0 -> {
                        logLine("DELETE OK (status 0x0000): ${files.size} files")
                        toast(getString(R.string.bulk_deleted, files.size))
                        removeFromGrid(files.map { it.path }.toSet())
                    }
                    // One command, one answer: there is no partial success to report. A no-reply may
                    // still have landed, which is why nothing is dropped from the grid here — the next
                    // list is the truth.
                    null -> { logLine("DELETE: no response (timeout / no session)."); toast(getString(R.string.delete_no_response)) }
                    else -> {
                        logLine("DELETE failed: status 0x%04x for %d files".format(status, files.size))
                        toast(getString(R.string.delete_failed, status))
                    }
                }
            }
        }
    }

    /**
     * Drop one cell after a confirmed delete by rebuilding the grid without it.
     *
     * The surviving files keep their handles. This used to zero them all, on the worry that a delete
     * might shift the camera's object table and leave us holding a handle that now points at a
     * different file — which for an irreversible command is the worst possible failure. A Mimo capture
     * settles it: across two deletes, the second file's handle was byte-identical before and after the
     * first was destroyed. Mimo does re-list after each delete, but to refresh what it *shows*, not
     * because the handles moved. Zeroing them made every delete after the first look unavailable.
     */
    private fun removeFromGrid(path: String) = removeFromGrid(setOf(path))

    private fun removeFromGrid(paths: Set<String>) {
        val ad = adapter ?: return
        ad.removePaths(paths)
        if (ad.totalFiles() == 0) {
            showGrid(emptyList(), preserveFilters = true)
        } else {
            updateQueueAndSelectionUi()
        }
    }

    private fun toastAnchor(): View? {
        if (::gridGroup.isInitialized && gridGroup.visibility == View.VISIBLE) {
            if (::selContextWrap.isInitialized && selContextWrap.visibility == View.VISIBLE) return selContextWrap
            if (::galDlRibbon.isInitialized && activeTab == HomeTab.GALLERY && galDlRibbon.visibility == View.VISIBLE) return galDlRibbon
            if (::qFooter.isInitialized && activeTab == HomeTab.QUEUE && qFooter.visibility == View.VISIBLE) return qFooter
            if (::bottomTabBar.isInitialized && bottomTabBar.visibility == View.VISIBLE) return bottomTabBar
        }
        return null
    }

    private fun toast(s: String) = UiFeedback.show(this, s, anchorProvider = ::toastAnchor)

    /**
     * Pick a transfer back up after the AP dropped and we got it back.
     *
     * Only fires when the previous run has actually finished — the loss and the rejoin race each
     * other, so this is called from both the rejoin and the run's teardown and whichever lands last
     * does the work. Failed items are still queued (`dequeuePaths` only drops what landed), and
     * `downloadOne` resumes from the partial file's size, so this continues rather than restarts.
     */
    private fun maybeResumeAfterRejoin() {
        if (!resumeDownloadOnRejoin || downloadRunning || !wifiUp) return
        resumeDownloadOnRejoin = false
        if ((adapter?.selectedCount() ?: 0) == 0) return
        logLine("resuming interrupted download after the WiFi rejoin")
        onDownloadClicked()
    }

    private fun onDownloadClicked() {
        // Re-entrancy guard. Main-thread confined, so a plain read/write is enough.
        if (downloadRunning || dev.konraditurbe.osmosis.net.DownloadBridge.running) {
            logLine("Download already running — ignoring the extra tap.")
            return
        }
        val ad = adapter ?: run { logLine("Nothing listed yet — tap Offload first."); return }
        val jobs = ad.selectedEntries().map { MediaDownloader.Job(it.first, it.second) }
        // Queue keys parallel to [jobs] — used to drop each cell from the queue once it lands. Bursts queue
        // under the lead's path (the map key), which is NOT job.file.path, so we map by index, not by file.
        val keys = ad.selectedKeys()
        if (jobs.isEmpty()) {
            logLine("No files queued (tap a cell to preview + queue).")
            return
        }
        val trimmed = jobs.count { it.trim != null }
        logLine("Downloading ${jobs.size} item(s)${if (trimmed > 0) " ($trimmed trimmed)" else ""} to gallery...")
        val isResuming = dlCompletedRows.isNotEmpty()
        cancelDownloadRequested = false
        pauseDownloadRequested = false
        downloadPaused = false
        val startedMs = System.currentTimeMillis()
        val startedElapsedMs = android.os.SystemClock.elapsedRealtime()
        dlPendingExtraBytes = 0L
        if (!isResuming) {
            dlSessionStartedMs = startedMs
            dlSessionStartedElapsedMs = startedElapsedMs
            dlSessionTotalCount = jobs.size
            dlSessionSavedCount = 0
            dlLastOverallDoneBytes = 0L
            dlCurrentSessionDoneCount = 0
            dlCurrentSessionTotalBytes = 0L
            dlSessionOrder.clear()
            dlSessionOrder.addAll(keys)
        } else {
            for (k in keys) if (k !in dlSessionOrder) dlSessionOrder.add(k)
            dlSessionTotalCount = (dlCompletedRows.size + jobs.size).coerceAtLeast(dlSessionTotalCount)
        }
        val liveJobs = java.util.Collections.synchronizedList(jobs.toMutableList())
        val liveKeys = java.util.Collections.synchronizedList(keys.toMutableList())
        val doneKeys = java.util.Collections.synchronizedList(mutableListOf<String>())
        val batchFailedKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val priorDoneCount = dlCompletedRows.size
        val priorDoneBytes = dlCompletedRows.sumOf { it.sizeBytes }
        var batchSaved = 0
        var batchSkipped = 0
        var batchFailed = 0
        var batchWasPaused = false
        var batchWasCancelled = false
        var batchTotalBytes = 0L
        val listener = object : MediaDownloader.Progress {
            private var totalBytes = 0L
            private var fileTotal = 0L
            private var count = 0
            private var savedCount = 0
            private var lastO = -1
            private var lastF = -1

            override fun onFileDone(index: Int, done: Boolean) {
                val key = liveKeys.getOrNull(index)
                val job = liveJobs.getOrNull(index)
                if (done && key != null) {
                    doneKeys.add(key)
                    savedCount++
                    // Only mark the grid cell downloaded when the FULL original non-burst file landed
                    // (for bursts, refreshDownloadedCache checks that ALL frames in the group are saved).
                    val isFullOriginal = job != null && !job.file.isBurst && job.trim == null && job.file.path == key
                    val burstKeyToRefresh = job?.file?.takeIf { it.isBurst }?.groupKey
                    val sz = if (job != null && job.trim != null && job.file.durationSec > 0) {
                        (job.file.sizeBytes * job.trim.durationMs / (job.file.durationSec * 1000L)).coerceAtLeast(1L)
                    } else (job?.file?.sizeBytes ?: 0L).coerceAtLeast(0L)
                    main.post {
                        if (dlActiveKey == key) dlActiveKey = null
                        dlBatchSaved = savedCount
                        dlCurrentSessionDoneCount = priorDoneCount + savedCount
                        dlProgressMap.remove(key)
                        if (job != null && dlCompletedKeys.add(key)) {
                            dlCompletedRows.add(QueueRow(key, job.file, job.trim, sz, 100, done = true))
                        }
                        adapter?.dequeuePaths(listOf(key))
                        queueAdapter?.markDone(key)
                        if (isFullOriginal) {
                            adapter?.markDownloaded(key)
                        } else if (burstKeyToRefresh != null) {
                            val leads = adapter?.allFilesSnapshot()?.filter { it.groupKey == burstKeyToRefresh }.orEmpty()
                            if (leads.isNotEmpty()) adapter?.refreshDownloadedCache(leads)
                        }
                        updateQueueAndSelectionUi()
                    }
                } else if (!done && key != null) {
                    batchFailedKeys.add(key)
                }
            }

            override fun onQueueExpanded(newTotalFiles: Int, newTotalBytes: Long) {
                count = newTotalFiles
                totalBytes = newTotalBytes
                dlBatchTotalBytes = newTotalBytes
                dlPendingExtraBytes = 0L
                val grandTotal = priorDoneBytes + newTotalBytes
                dlCurrentSessionTotalBytes = grandTotal
                val totalFilesAll = priorDoneCount + newTotalFiles
                dlSessionTotalCount = totalFilesAll.coerceAtLeast(dlSessionTotalCount)
                lastO = -1
                main.post {
                    val doneSoFar = priorDoneCount + savedCount
                    dlCurrentSessionDoneCount = doneSoFar
                    renderTotalProgressHeader(dlLastOverallDoneBytes, grandTotal, doneSoFar, dlSessionTotalCount)
                    updateQueueAndSelectionUi()
                }
            }

            override fun onStart(totalFiles: Int, tb: Long) {
                totalBytes = tb; count = totalFiles; dlBatchTotalBytes = tb; dlBatchSaved = 0
                val grandTotal = priorDoneBytes + tb + dlPendingExtraBytes
                dlCurrentSessionTotalBytes = grandTotal
                dlLastOverallDoneBytes = priorDoneBytes
                dlCurrentSessionDoneCount = priorDoneCount
                main.post {
                    if (!isResuming) {
                        dlCompletedRows.clear()
                        dlCompletedKeys.clear()
                        dlLastOverallPct = 0
                    }
                    renderTotalProgressHeader(priorDoneBytes, grandTotal, priorDoneCount, priorDoneCount + totalFiles)
                    updateQueueAndSelectionUi()
                }
            }

            override fun onFileStart(index: Int, name: String, fileBytes: Long) {
                fileTotal = fileBytes; lastF = -1
                val key = liveKeys.getOrNull(index)
                dlActiveKey = key
                if (key != null) {
                    main.post {
                        if (key in dlCompletedKeys) return@post
                        dlProgressMap[key] = 0
                        adapter?.setDownloadProgress(key, 0)
                        queueAdapter?.updateProgress(key, 0)
                    }
                }
            }

            override fun onTick(fileDone: Long, overallDone: Long) {
                val grandDone = priorDoneBytes + overallDone
                val grandTotal = priorDoneBytes + totalBytes + dlPendingExtraBytes
                dlCurrentSessionTotalBytes = grandTotal
                dlLastOverallDoneBytes = grandDone
                val op = if (grandTotal > 0) (grandDone * 100 / grandTotal).toInt().coerceIn(0, 100) else 0
                val fp = if (fileTotal > 0) (fileDone * 100 / fileTotal).toInt().coerceIn(0, 100) else 0
                if (op == lastO && fp == lastF) return
                lastO = op; lastF = fp
                val elapsedSec = ((android.os.SystemClock.elapsedRealtime() - startedElapsedMs) / 1000.0).coerceAtLeast(0.5)
                val speed = (overallDone / elapsedSec).toLong().coerceAtLeast(1L)
                lastDlSpeedBytesPerSec = speed
                val key = dlActiveKey
                dlLastOverallPct = op
                val totalDoneNow = priorDoneCount + savedCount
                dlCurrentSessionDoneCount = totalDoneNow
                val totalFilesAll = (priorDoneCount + count).coerceAtLeast(dlSessionTotalCount)
                main.post {
                    if (key != null && dlActiveKey == key && key !in dlCompletedKeys) {
                        dlProgressMap[key] = fp
                        adapter?.setDownloadProgress(key, fp)
                        queueAdapter?.updateProgress(key, fp)
                    }
                    renderTotalProgressHeader(grandDone, grandTotal, totalDoneNow, totalFilesAll, speed)
                }
            }

            override fun onComplete(saved: Int, skipped: Int, failed: Int) {
                batchSaved = saved
                batchSkipped = skipped
                batchFailed = failed
                batchTotalBytes = totalBytes
                batchWasPaused = pauseDownloadRequested || dev.konraditurbe.osmosis.net.DownloadBridge.pauseRequested.get()
                batchWasCancelled = cancelDownloadRequested || dev.konraditurbe.osmosis.net.DownloadBridge.cancelRequested.get()
                logLine(when {
                    batchWasCancelled -> "CANCELLED: $saved saved, $skipped skipped"
                    batchWasPaused -> "PAUSED: $saved saved, $skipped skipped"
                    else -> "DONE: $saved saved, $skipped skipped, $failed failed"
                })
            }
        }
        downloadRunning = true
        updateKeepScreenOn()
        updateQueueAndSelectionUi()
        dev.konraditurbe.osmosis.net.DownloadBridge.onExtraJobsDrained = { extras ->
            for ((k, j) in extras) {
                liveKeys.add(k)
                liveJobs.add(j)
            }
        }
        dev.konraditurbe.osmosis.net.DownloadService.start(
            ctx = this,
            http = http,
            jobs = jobs,
            listener = listener,
            log = ::logLine,
            cameraModel = currentModel.name,
            sourceLabel = when {
                currentStatus.sdTotalMb > 0 && currentStatus.internalTotalMb > 0 -> "Internal + SD"
                currentStatus.sdTotalMb > 0 -> "SD Card"
                else -> "Internal Storage"
            },
            destPath = "DCIM/TesserSync",
            onFinished = {
                // Runs on main AFTER DownloadService has cleared workerRunning & DownloadBridge.running.
                val elapsedSec = ((android.os.SystemClock.elapsedRealtime() - dlSessionStartedElapsedMs) / 1000L).coerceAtLeast(1L)
                val wasPaused = batchWasPaused
                val wasCancelled = batchWasCancelled
                val totalSaved = maxOf(dlCompletedRows.size, priorDoneCount + batchSaved, dlSessionSavedCount + batchSaved)
                dlSessionSavedCount = totalSaved
                val doneBytes = dlCompletedRows.sumOf { it.sizeBytes }

                downloadRunning = false
                cancelDownloadRequested = false
                pauseDownloadRequested = false
                imageLoader?.retryDeferred()

                if (wasPaused && !wasCancelled) {
                    adapter?.dequeuePaths(doneKeys.toList())
                    downloadPaused = true
                    qTotalLabel.text = "Paused · $dlLastOverallPct%"
                    qTotalSpeed.text = "Paused"
                    updateKeepScreenOn()
                    updateQueueAndSelectionUi()
                    adapter?.notifyDataSetChanged()
                } else if (wasCancelled) {
                    dlPendingAutoStart = false
                    dev.konraditurbe.osmosis.net.DownloadBridge.hasMoreQueued.set(false)
                    downloadPaused = false
                    dlSessionOrder.clear()
                    adapter?.clearQueue()
                    adapter?.clearAllDownloadProgress()
                    dlProgressMap.clear()
                    dlActiveKey = null
                    dlLastOverallPct = 0
                    updateKeepScreenOn()
                    updateQueueAndSelectionUi()
                    adapter?.notifyDataSetChanged()
                    if (!isFinishing && !isDestroyed) {
                        showDownloadSummarySheet(
                            totalSaved,
                            doneBytes,
                            elapsedSec,
                            cancelled = true,
                            totalQueued = dlSessionTotalCount.coerceAtLeast(totalSaved),
                        )
                    }
                } else {
                    downloadPaused = false
                    adapter?.dequeuePaths(doneKeys.toList())
                    val hasNextKeys = adapter?.selectedKeys()?.any { it !in batchFailedKeys } == true
                    val autoNext = dlPendingAutoStart && hasNextKeys
                    dlPendingAutoStart = false
                    dev.konraditurbe.osmosis.net.DownloadBridge.hasMoreQueued.set(false)

                    if (autoNext && wifiUp) {
                        dlActiveKey = null
                        onDownloadClicked()
                    } else if (autoNext && !wifiUp) {
                        resumeDownloadOnRejoin = true
                        dlActiveKey = null
                        updateKeepScreenOn()
                        updateQueueAndSelectionUi()
                        maybeResumeAfterRejoin()
                    } else {
                        adapter?.clearAllDownloadProgress()
                        dlProgressMap.clear()
                        dlActiveKey = null
                        dlLastOverallPct = 0
                        updateKeepScreenOn()
                        updateQueueAndSelectionUi()
                        adapter?.notifyDataSetChanged()
                        if (totalSaved > 0 && !isFinishing && !isDestroyed) {
                            showDownloadSummarySheet(totalSaved, if (doneBytes > 0L) doneBytes else batchTotalBytes, elapsedSec)
                        } else {
                            dlCompletedRows.clear()
                            dlCompletedKeys.clear()
                            dlSessionOrder.clear()
                            updateQueueAndSelectionUi()
                            toast(getString(R.string.download_done, batchSaved, batchSkipped, batchFailed))
                        }
                        maybeResumeAfterRejoin()
                    }
                }
            },
        )
    }

    private fun renderTotalProgressHeader(
        grandDone: Long,
        grandTotal: Long,
        doneFiles: Int,
        totalFiles: Int,
        speedBytesPerSec: Long = lastDlSpeedBytesPerSec,
    ) {
        val safeDone = grandDone.coerceAtLeast(0L)
        val safeTotal = grandTotal.coerceAtLeast(safeDone)
        val op = if (safeTotal > 0L) (safeDone * 100 / safeTotal).toInt().coerceIn(0, 100) else 0
        dlLastOverallPct = op
        val remBytes = (safeTotal - safeDone).coerceAtLeast(0L)
        qTotalBar.progress = op
        qTotalLabel.text = getString(R.string.total_progress_pct, op)
        if (speedBytesPerSec > 0L) {
            val eta = remBytes / speedBytesPerSec
            qTotalSpeed.text = "${fmtBytes(speedBytesPerSec)}/s · ~${fmtEta(eta)}"
        }
        qTotalBytes.text = "${fmtBytes(safeDone)} / ${fmtBytes(safeTotal)}"
        qTotalDone.text = "$doneFiles done"
        galDlRibbonFiles.text = "$doneFiles / ${totalFiles.coerceAtLeast(doneFiles)} files"
        galDlRibbonRem.text = "· ${fmtBytes(remBytes)} left"
        galDlRibbonPct.text = "$op%"
        val rw = galDlRibbon.width
        if (rw > 0) {
            galDlRibbonFill.layoutParams = galDlRibbonFill.layoutParams.apply {
                width = (rw * op) / 100
            }
        }
    }

    private fun showDownloadSummarySheet(
        savedCount: Int,
        totalBytes: Long,
        elapsedSec: Long,
        cancelled: Boolean = false,
        totalQueued: Int = savedCount,
    ) {
        DownloadSummarySheet.show(this, savedCount, totalBytes, elapsedSec, cancelled, totalQueued) {
            dlCompletedRows.clear()
            dlCompletedKeys.clear()
            dlSessionOrder.clear()
            dlSessionTotalCount = 0
            dlSessionSavedCount = 0
            updateQueueAndSelectionUi()
        }
    }

    private fun fmtBytes(b: Long): String = FormatUtils.fmtBytes(this, b)

    // ---- OsmoScanner.Listener ----------------------------------------------

    override fun onHit(device: BluetoothDevice, rssi: Int, name: String?, brand: Brand, modelId: Int?) {
        val addr = device.address
        val model = CameraModel.resolve(modelId, name, brand)
        val prevEma = emaRssi[addr]
        val nextEma = if (prevEma == null) rssi.toDouble() else 0.35 * rssi + 0.65 * prevEma
        val prevBars = prevEma?.let { CameraListAdapter.rssiToLevel(it.toInt()) }
        val nextBars = CameraListAdapter.rssiToLevel(nextEma.toInt())
        emaRssi[addr] = nextEma
        lastSeenMs[addr] = android.os.SystemClock.elapsedRealtime()
        val previous = discovered.put(addr, Cam(device, name, brand, rssi, modelId, model))
        if (previous == null || prevBars != nextBars) {
            if (previous == null) {
                logLine("found ${model.name} [$brand] (${name ?: addr}) rssi=$rssi" +
                    if (!model.verified) "  🧪" else "")
            }
            main.post { rebuildCameraList() }
            if (previous == null && !connecting && addr.equals(autoPickMac, ignoreCase = true)) {
                autoPickMac = null
                main.post { onCameraChosen(device) }
            }
        }
    }

    // ---- GattClient.Listener -----------------------------------------------

    private fun onGattReady(gatt: GattClient) {
        if (gattClient !== gatt) return
        postForGatt(gatt) { connectionAttempt?.mark("ble_ready") }
        if (offloadMode) setConnectProgress(15) // GATT connected + services ready
        // Mimo opens with 0x00/0x2b `04 00` *before* pairing — it's the first thing it writes to a
        // sleeping camera (HCI snoop). Pairing follows a beat later so the two writes don't collide
        // on fff5 (write-without-response drops back-to-back frames).
        val woke = gatt.writeCommand(
            dev.konraditurbe.osmosis.duml.OsmoCommands.sessionPing(
                dev.konraditurbe.osmosis.duml.OsmoCommands.SESSION_WAKE
            )
        )
        logLine("READY — sent session wake 0x00/0x2b[04 00] ok=$woke")
        postForGatt(gatt, 120) {
            val frame = dev.konraditurbe.osmosis.duml.OsmoCommands.setPairingPin(pairPin, identifier = pairIdentity())
            val ok = gatt.writeCommand(frame)
            logLine("sent SetPairingPIN(pin=\"$pairPin\" id=\"${pairIdentity().take(8)}…\") ok=$ok")
        }
        // The keepalive used to re-send SetPairingPIN every 2 s, which doubled as a retry if the
        // first write dropped (fff5 is write-without-response). Now that it pings 0x00/0x2b instead,
        // retry explicitly until the camera answers — but stop once paired, so we don't re-pair.
        for (delay in longArrayOf(2500, 5000)) {
            postForGatt(gatt, delay) {
                if (!credsRequested && lastPairStatus == -99) {
                    logLine("pairing: no reply yet — re-sending SetPairingPIN")
                    // Must carry the SAME identity as the first attempt. This retry used to omit it and
                    // fall back to the camera default, so a dropped first write silently re-paired a
                    // drone under the wrong identity — and, for the rotation test, quietly undid it.
                    gatt.writeCommand(
                        dev.konraditurbe.osmosis.duml.OsmoCommands.setPairingPin(pairPin, identifier = pairIdentity())
                    )
                }
            }
        }
    }

    private fun onGattNotification(gatt: GattClient, sourceChar: java.util.UUID, raw: ByteArray, parsed: DjiMessage?) {
        if (gattClient !== gatt) return
        // The camera sends some messages as REQUESTS (flags=0x40) and drops us (~6s) if we don't
        // answer. Auto-reply with a matching response (flags=0xC0, swapped target, echoed id, a
        // single 0x00 "ok" byte). This is what keeps the paired BLE session alive.
        if (parsed != null && parsed.flags == 0x40) {
            val respTarget = ((parsed.target and 0xFF) shl 8) or ((parsed.target shr 8) and 0xFF)
            val respType = (parsed.type and 0xFFFF00) or 0xC0
            val respPayload = if (parsed.cmdSet == 0x00 && parsed.cmdId == 0x81)
                dev.konraditurbe.osmosis.duml.OsmoCommands.APP_DEVICE_INFO else parsed.payload
            val resp = DjiMessage(respTarget, parsed.id, respType, respPayload).encode()
            val ok = gatt.writeCommand(resp)
            val rk = (parsed.cmdSet shl 8) or parsed.cmdId
            if (reqSeen.add(rk)) {
                logLine("REQ <- 0x%02x/%02x (flags40) -> responded ok=%s".format(parsed.cmdSet, parsed.cmdId, ok))
            }
            // First-time pairing: the camera signals approval as a 0x07/46 REQUEST (flags 0x40), not
            // a response — so it's handled here, before the CmdSet 0x07 block below. ACK it (done
            // above), then start offload exactly like the already-paired 0x45=0x01 path; otherwise a
            // fresh camera pairs but never proceeds to WiFi/grid. (maybeStartOffload is idempotent.)
            if (parsed.cmdSet == 0x07 && parsed.cmdId == 0x46) {
                logLine("PAIRING <- 0x07/46 APPROVED (req)  [${parsed.payload.toHex()}]")
                onPaired(gatt)
            }
            return
        }

        // A successful wake reply lets the first credential read go out before the timer.
        if (parsed?.cmdSet == 0x53 && parsed.cmdId == 0x10 && parsed.id == 0x8053 &&
            parsed.flags and 0x80 != 0 && parsed.payload.contentEquals(byteArrayOf(1, 0, 0, 0))) {
            postForGatt(gatt, 35) {
                if (connectionAttempt?.startup?.fast == true && credsRequested) requestWifiSsid(gatt, early = true)
            }
        }

        // Pairing/WiFi responses (CmdSet 0x07) are load-bearing — always log them in full.
        if (parsed != null && parsed.cmdSet == 0x07) {
            val p = parsed.payload
            when (parsed.cmdId) {
                0x45 -> {
                    val status = if (p.size >= 2) p[1].toInt() and 0xFF else -1
                    if (status != lastPairStatus) { // retries may re-ask; only log changes
                        lastPairStatus = status
                        val meaning = when (status) {
                            0x01 -> "ALREADY PAIRED"
                            0x02 -> "APPROVAL REQUIRED — approve on the camera / press the drone button 2s"
                            else -> "status=0x%02x".format(status)
                        }
                        logLine("PAIRING <- 0x07/45 $meaning  [${p.toHex()}]")
                        if (status == 0x02) postForGatt(gatt) { showPairingApproval() }
                    }
                    // onPaired() is load-bearing and idempotent (guarded by credsRequested) — call it on
                    // EVERY already-paired reply, not only when the status *changes*. Gating it on the
                    // log-dedup above wedged the next camera: lastPairStatus lingered at 0x01 from the
                    // previous session (teardown's disconnect+close cancels onDisconnected, so it never
                    // reset), so the new camera's identical 0x01 was skipped and offload never started.
                    if (status == 0x01) onPaired(gatt)
                }
                0x46 -> {
                    logLine("PAIRING <- 0x07/46 APPROVED  [${p.toHex()}]")
                    onPaired(gatt)
                }
                0x47 -> logLine("WIFI <- 0x07/47 result  [${p.toHex()}]")
                0x07 -> parseStatusPackString(p)?.takeIf { it.isNotEmpty() }?.let { ssid ->
                    postForGatt(gatt) {
                        offloadSsid = ssid
                        logLine("WIFI <- 0x07/07 SSID = \"$ssid\"")
                        val attempt = connectionAttempt ?: return@postForGatt
                        if (attempt.ssidQuerySent && parsed.id == 0x8007 && parsed.flags and 0x80 != 0) {
                            attempt.ssidReceived = true
                            if (attempt.startup.fast && credsRequested) {
                                postForGatt(gatt, 35) { requestWifiPassword(gatt, early = true) }
                            }
                        }
                    }
                }
                0x0E -> { // GetWifiPassword reply — only log its length.
                    val pass = parseStatusPackString(p)
                    if (!pass.isNullOrEmpty()) {
                        postForGatt(gatt) {
                            offloadPass = pass
                            currentAddress?.let { getSharedPreferences("osmosis", MODE_PRIVATE).edit().putString("pass_$it", pass).apply() }
                            logLine("WIFI <- 0x07/0e password retrieved over BLE (${pass.length} chars)")
                            val attempt = connectionAttempt ?: return@postForGatt
                            val matched = attempt.passwordQuerySent && parsed.id == 0x800E &&
                                parsed.flags and 0x80 != 0
                            maybeStartOffload(freshCredentials = matched && attempt.ssidReceived)
                        }
                    } else logLine("WIFI <- 0x07/0e no password in reply")
                }
                else -> logLine("CMD07 <- 0x07/%02x  [%s]".format(parsed.cmdId, p.toHex()))
            }
            return
        }

        // The camera volunteers its own activation state, once a second, until it is activated —
        // 0x00/0x32 (AMT.OneTimeVerify), sub-command 0x33, state byte at 20, then a length-prefixed
        // serial. Measured against an HCI snoop of a factory-fresh Nano being activated: 155 of these
        // before, and the push stops dead afterwards. The values are DJI's own LctActivateState.
        if (parsed != null && parsed.cmdSet == 0x00 && parsed.cmdId == 0x32) {
            val p = parsed.payload
            if (p.size >= 21 && p[0].toInt() == 0x33 && p[1].toInt() == 0x33) {
                val st = p[20].toInt() and 0xFF
                if (st != activateState) {
                    activateState = st
                    logLine("Activation state: ${activateStateName(st)}")
                }
            }
        }

        // A drone tunnels its identity beacon inside 0x51/0x01 — and sends it over BLE too, long before
        // its AP exists. Reading the serial here means the datalink never has to hunt for one.
        if (parsed != null && parsed.cmdSet == 0x51 && parsed.cmdId == 0x01 && bleDroneSerial == null) {
            dev.konraditurbe.osmosis.drone.DroneSerial.inTunnelFrame(parsed.payload)?.let { (s, tag) ->
                bleDroneSerial = s to tag
                logLine("drone serial over BLE: ${String(s, Charsets.US_ASCII)} " +
                    "(${s.size} chars, tag 0x%02x)".format(tag))
            }
        }

        val key = parsed?.let { (it.flags shl 16) or (it.cmdSet shl 8) or it.cmdId } ?: -1
        val n = (typeCounts[key] ?: 0) + 1
        typeCounts[key] = n
        if (n == 1) {
            if (parsed != null) logLine("NOTIFY ${parsed.format().truncatePayload()}")
            else logLine("NOTIFY[${short(sourceChar)}] raw ${raw.toHex()}")
        } else if (n % 25 == 0) {
            val label = if (parsed != null)
                "set=0x%02x cmd=0x%02x".format(parsed.cmdSet, parsed.cmdId) else "unparsed"
            logLine("NOTIFY $label x$n")
        }
    }

    private fun onGattDisconnected(gatt: GattClient) {
        main.post {
            if (gattClient !== gatt) return@post
            connecting = false
            stopKeepalive()
            lastPairStatus = -99
            dismissPairingApproval()
            if (isFinishing || isDestroyed) return@post
            // A BLE drop before the grid is the normal control→WiFi handoff (status=8) — ignore it.
            // A drop while the gallery is up (status=19, camera terminated) means the camera is gone:
            // the gallery is now stale, so tear the session down and return to the camera selector.
            if (gridGroup.visibility == View.VISIBLE) {
                handleCameraDisconnected("BLE disconnected")
            } else {
                logLine("Disconnected.")
                // A drop after pairing is the normal WiFi handoff (keep the progress bar going);
                // a drop before pairing means the connection failed early — clear the bar.
                if (!offloadTriggered) setConnectProgress(0)
            }
        }
    }

    // ---- log / util ---------------------------------------------------------

    override fun onLog(s: String) = logLine(s)

    private fun logLine(s: String) {
        android.util.Log.i("Osmosis", s) // always to logcat (adb logcat)
        FileLog.write(s)                 // ...and to the file when "Save logs" is on
    }

    /** Open a session log file. Shared with the background services via [FileLog], so GPS-sync lines
     *  keep landing in the file after this Activity is gone. */
    private fun startFileLogging() = FileLog.start(this)

    private fun stopFileLogging() = FileLog.stop()

    /** After the user turns "Save logs" off, ask whether to send the just-closed log to Konrad. */
    private fun offerToShareLogs(log: java.io.File) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.share_logs_title)
            .setMessage(log.name)
            .setPositiveButton(R.string.share) { _, _ -> shareLogGzipped(log) }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    /** gzip the log into external cache and hand a content:// URI to the system share sheet. */
    private fun shareLogGzipped(log: java.io.File) {
        runCatching {
            val baseCache = externalCacheDir ?: cacheDir
            val dir = java.io.File(baseCache, "shared_logs").apply { mkdirs() }
            val gz = java.io.File(dir, log.name + ".gz")
            java.util.zip.GZIPOutputStream(gz.outputStream().buffered()).use { out ->
                log.inputStream().buffered().use { it.copyTo(out) }
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", gz)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/gzip"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, getString(R.string.logs_email_subject, log.name))
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(android.content.Intent.createChooser(send, getString(R.string.share_logs_chooser)))
        }.onFailure {
            android.util.Log.e("Osmosis", "shareLogGzipped failed", it)
            android.widget.Toast.makeText(this, getString(R.string.share_logs_failed, it.message), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun short(u: java.util.UUID) = u.toString().substring(4, 8)

    companion object {
        private const val REQ_PERMS = 1001
        private const val REQ_GPS_PERMS = 1002
        private const val REQ_SETUP_PERMS = 1003
        /** Total AP rejoins allowed per offload session — a cap, deliberately not reset on success,
         *  so a flapping AP ends in a clear "tap Offload" rather than an endless reconnect loop. */
        private const val MAX_WIFI_REJOINS = 3
        /** Used space that makes an empty media list worth questioning rather than reporting.
         *  Comfortably above the few hundred MB of thumbnails, logs and settings a camera keeps
         *  on a card it considers empty. */
        private const val EMPTY_LIST_USED_MB = 2_000
        /** How many filenames the bulk-delete confirmation names before it says "…and N more". */
        private const val BULK_DELETE_NAMES_SHOWN = 6
        /** Preset labels double as the stored pref values, so the dialog and the bar's restart path
         *  must read the same one — renaming a preset here would reset everyone's saved stream. */
        private const val DEFAULT_STREAM_RESOLUTION = "1080p"
        private const val DEFAULT_STREAM_QUALITY = "High — 6000 kbps"
    }
}

private fun ByteArray.toHex(): String = joinToString(" ") { "%02X".format(it) }

/** Trim the "payload=<hex>" tail of DjiMessage.format() to keep telemetry lines short. */
private fun String.truncatePayload(): String {
    val idx = indexOf("payload=")
    if (idx < 0) return this
    val head = substring(0, idx)
    val hex = substring(idx + 8)
    val shown = if (hex.length > 64) hex.substring(0, 64) + "…(${hex.length / 2}B)" else hex
    return head + "payload=" + shown
}
