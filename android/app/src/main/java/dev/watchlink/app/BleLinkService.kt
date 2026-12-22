package dev.watchlink.app

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import android.annotation.SuppressLint
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.json.JSONObject
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

data class LinkState(
    val status: String = "연결되지 않음",
    val transportPhase: GattTransportPhase = GattTransportPhase.STOPPED,
    val advertising: Boolean = false,
    val paired: Boolean = false,
    val sas: String? = null,
    val watchBattery: Int? = null,
    val watchCharging: Boolean? = null,
    val watchBatteryUpdatedAt: Long? = null,
    val galaxyBattery: Int? = null,
    val galaxyCharging: Boolean? = null,
    val galaxyFull: Boolean = false,
    val galaxyBatteryUpdatedAt: Long? = null,
    val watchDeviceName: String = "",
    val watchDeviceModel: String = "",
    val watchLocalizedModel: String = "",
    val watchSystemVersion: String = "",
    val watchScreenWidthPoints: Double? = null,
    val watchScreenHeightPoints: Double? = null,
    val watchScreenScale: Double? = null,
    val watchDeviceInfoUpdatedAt: Long? = null,
    val lastSeen: Long? = null,
    val lastError: String? = null,
    val lastResult: String? = null,
    val healthStatus: String = "동기화 전",
    val watchWorkoutActive: Boolean = false,
    val watchWorkoutPaused: Boolean = false,
    val watchWorkoutActivity: String = "",
    val watchWorkoutHeartRateBpm: Int? = null,
    val watchWorkoutUpdatedAt: Long? = null,
    val hideNotificationContent: Boolean = false,
    val replyTemplates: List<String> = ReplyTemplatePolicy.defaults,
    val settingsStatus: String = "앱 설정 동기화 대기",
    val outboxCount: Int = 0,
    val outboxBytes: Long = 0,
    val lastPeerAckAt: Long? = null,
    val lastPeerAckLatencyMs: Long? = null,
)

enum class SendTicketStage(val rank: Int) {
    QUEUED(0), TRANSPORT_DISPATCHED(1), PEER_RECEIVED(2), REMOTE_RESULT(3), REJECTED(4), EXPIRED(4),
}

data class SendTicket(
    val messageId: String,
    val peerIdentityHash: String?,
    val stage: SendTicketStage,
    val updatedAtMs: Long,
    val detail: String? = null,
)

data class ActiveCallSnapshot(
    val id: String,
    val state: String,
    val displayName: String,
    val maskedNumber: String,
    val audioRoute: String = "확인 중",
)

data class CallEndpointSnapshot(
    val id: String,
    val label: String,
    val type: String,
    val current: Boolean,
)

object LinkRuntime {
    val state = MutableStateFlow(LinkState())
    val galaxyInternet = MutableStateFlow(GalaxyInternetSnapshot(false, 0L, "설정에서 확인 필요"))
    val relayStatus = MutableStateFlow("인터넷 relay 설정 전")
    val observedPackages = MutableStateFlow<Set<String>>(emptySet())
    val activeCalls = MutableStateFlow<List<ActiveCallSnapshot>>(emptyList())
    val callEndpoints = MutableStateFlow<List<CallEndpointSnapshot>>(emptyList())
    data class CameraRequest(val messageId: String, val action: String, val delaySeconds: Int = 0)
    val cameraRequests = MutableSharedFlow<CameraRequest>(extraBufferCapacity = 8)
    @Volatile var cameraPageActive: Boolean = false
    @Volatile var activePeerAddress: String? = null
    @Volatile var trustedPeerIdentity: String? = null
    @Volatile var service: BleLinkService? = null
    @Volatile private var durableOutbox: DurableMessageOutbox? = null
    private val ticketLock = Any()
    private val tickets = LinkedHashMap<String, SendTicket>()
    val deliveryEvents = MutableSharedFlow<SendTicket>(extraBufferCapacity = 64)

    fun configure(context: Context) {
        if (durableOutbox == null) synchronized(this) {
            if (durableOutbox == null) durableOutbox = DurableMessageOutbox(context.applicationContext)
        }
        if (trustedPeerIdentity == null) trustedPeerIdentity = runCatching {
            SecurePairing(context.applicationContext).trustedPeerIdentity
        }.getOrNull()
        relayStatus.value = if (RelayConfigStore(context.applicationContext).load() != null)
            "relay 설정 저장됨 · 서버 확인 필요" else "인터넷 relay 설정 전"
        refreshOutboxMetrics()
        refreshGalaxyInternet(context)
    }

    fun refreshGalaxyInternet(context: Context, hotspotStatus: String? = null) {
        val previous = galaxyInternet.value
        galaxyInternet.value = GalaxyOnlyConnectivity.snapshot(context,
            hotspotStatus ?: previous.hotspotRequestStatus)
    }

    fun reportHotspotRequest(context: Context, result: HotspotRequestResult, detail: String) {
        galaxyInternet.value = GalaxyOnlyConnectivity.snapshot(context,
            when (result) {
                HotspotRequestResult.STARTED -> "핫스팟 시작 승인 · 워치 연결 별도 확인"
                HotspotRequestResult.FAILED -> detail
                HotspotRequestResult.NOT_AVAILABLE -> detail
            })
    }

    internal fun outbox(): DurableMessageOutbox? = durableOutbox

    fun refreshOutboxMetrics() {
        val metrics = runCatching { durableOutbox?.metrics() }.getOrNull() ?: return
        state.value = state.value.copy(outboxCount = metrics.first, outboxBytes = metrics.second)
    }

    fun clearPeer(peerIdentity: String?) {
        if (!peerIdentity.isNullOrBlank()) durableOutbox?.clearPeer(peerIdentity)
        refreshOutboxMetrics()
    }

    fun resetAfterLocalErase() {
        synchronized(this) {
            runCatching { durableOutbox?.clearAll() }
            durableOutbox?.close()
            durableOutbox = null
            trustedPeerIdentity = null
            synchronized(ticketLock) { tickets.clear() }
            state.value = LinkState()
        }
    }

    fun enqueue(message: JSONObject): Boolean {
        val peer = trustedPeerIdentity ?: return false
        val result = durableOutbox?.enqueue(message, peer) ?: return false
        val messageId = message.optString("id")
        reportDelivery(messageId, peer, if (result.accepted) SendTicketStage.QUEUED else SendTicketStage.REJECTED,
            result.status.name)
        refreshOutboxMetrics()
        if (result.accepted) service?.flushOutbox()
        return result.accepted
    }

    fun delivery(messageId: String): SendTicket? = synchronized(ticketLock) { tickets[messageId] }

    fun peerSupports(capability: String): Boolean = service?.peerSupports(capability) == true

    fun reportDelivery(messageId: String, peerIdentity: String?, stage: SendTicketStage, detail: String? = null) {
        if (messageId.isBlank()) return
        val peerHash = peerIdentity?.takeIf(String::isNotBlank)?.let {
            java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray(Charsets.UTF_8))
                .take(8).joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        }
        val ticket = synchronized(ticketLock) {
            val previous = tickets[messageId]
            if (previous != null && previous.stage.rank > stage.rank) return
            SendTicket(messageId, peerHash, stage, System.currentTimeMillis(), detail).also {
                tickets[messageId] = it
                while (tickets.size > 256) tickets.remove(tickets.keys.first())
            }
        }
        deliveryEvents.tryEmit(ticket)
    }

    fun sendTicket(type: String, payload: JSONObject = JSONObject(), ttlMs: Long? = null): SendTicket {
        val message = Protocol.message(type, payload)
        if (ttlMs != null) message.put("ttlMs", ttlMs)
        return sendTicket(message)
    }

    fun sendTicket(message: JSONObject): SendTicket {
        val activeService = service
        val accepted = LinkSendRoutingPolicy.dispatch(
            serviceAvailable = activeService != null,
            sendThroughService = { activeService?.sendSecure(message) == true },
            enqueueDurably = { enqueue(message) },
        )
        return delivery(message.optString("id") ?: "") ?: SendTicket(message.optString("id"), null,
            if (accepted) SendTicketStage.QUEUED else SendTicketStage.REJECTED, System.currentTimeMillis(),
            if (accepted) null else "No trusted peer or durable outbox available")
    }

    fun send(type: String, payload: JSONObject = JSONObject(), ttlMs: Long? = null): Boolean =
        LinkSendRoutingPolicy.wasAccepted(sendTicket(type, payload, ttlMs).stage)
}

class BleLinkService : Service(), TransportEngine {
    companion object {
        const val ACTION_START = "dev.watchlink.START"
        const val ACTION_STOP = "dev.watchlink.STOP"
        const val ACTION_CONFIRM = "dev.watchlink.CONFIRM"
        const val ACTION_UNPAIR = "dev.watchlink.UNPAIR"
        const val ACTION_RELAY_SYNC = "dev.watchlink.RELAY_SYNC"
        const val ACTION_RELAY_SETUP_WATCH = "dev.watchlink.RELAY_SETUP_WATCH"
    }
    private val serviceId = UUID.fromString(Protocol.SERVICE)
    private val phoneRxId = UUID.fromString(Protocol.PHONE_RX)
    private val watchRxId = UUID.fromString(Protocol.WATCH_RX)
    private var adapter: BluetoothAdapter? = null
    private var server: BluetoothGattServer? = null
    private var watchRx: BluetoothGattCharacteristic? = null
    @Volatile private var device: BluetoothDevice? = null
    @Volatile private var subscribed = false
    @Volatile private var mtu = 23
    private var sending = false
    @Volatile private var transportOutboxMessageId: String? = null
    @Volatile private var readinessProbeMessageId: String? = null
    private val queue = ArrayDeque<ByteArray>()
    private val reassembler = Reassembler()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var flushingOutbox = false
    private val outboxRetry = object : Runnable {
        override fun run() {
            flushOutbox()
            mainHandler.postDelayed(this, 1_000)
        }
    }
    private lateinit var seenMessageIds: MessageIdLedger
    private lateinit var pairing: SecurePairing
    private lateinit var healthWriter: HealthWriter
    private lateinit var dailyControls: DailyControls
    private var bluetoothReceiverRegistered = false
    private var batteryReceiverRegistered = false
    private val advertisingRecoveryToken = AtomicLong()
    private val advertisingFailureCount = AtomicInteger()
    private val relayConfigStore by lazy { RelayConfigStore(applicationContext) }
    private val relayClient by lazy { RelayHttpClient(ciphertextCache = RelayCiphertextCache(applicationContext)) }
    private val relayExecutor = Executors.newSingleThreadExecutor()
    private val relayFlushRunning = AtomicBoolean(false)
    private val relayPollRunning = AtomicBoolean(false)
    private val relayPoll = object : Runnable {
        override fun run() {
            if (relayConfigStore.load() != null) pollRelayInboxAsync()
            mainHandler.postDelayed(this, 30_000L)
        }
    }

    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> if (server == null) startBluetooth()
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    stopBluetoothResources()
                    update { it.copy(status = "Bluetooth를 켜주세요", transportPhase = GattTransportPhase.RADIO_UNAVAILABLE,
                        advertising = false, paired = false, sas = null) }
                }
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_BATTERY_CHANGED) return
            val percent = PhoneBatterySnapshotPolicy.percent(
                intent.getIntExtra("level", -1), intent.getIntExtra("scale", -1),
            ) ?: return
            val status = intent.getIntExtra("status", -1)
            val charging = PhoneBatterySnapshotPolicy.isCharging(status)
            val full = PhoneBatterySnapshotPolicy.isFull(status)
            val observedAt = System.currentTimeMillis()
            update { it.copy(galaxyBattery = percent, galaxyCharging = charging, galaxyFull = full, galaxyBatteryUpdatedAt = observedAt) }
            sendGalaxyBatterySnapshot(percent, charging, full, observedAt)
        }
    }

    override val transportName: String = "BLE GATT"
    override fun isReady(): Boolean = pairing.ready && subscribed && device != null
    override fun send(message: JSONObject): Boolean = sendSecure(message)

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        LinkRuntime.configure(applicationContext)
        LinkRuntime.service = this
        pairing = SecurePairing(this)
        LinkRuntime.trustedPeerIdentity = pairing.trustedPeerIdentity
        seenMessageIds = MessageIdLedger(
            SharedPreferencesMessageLedgerStore(
                getSharedPreferences("watchlink_message_ledger", MODE_PRIVATE),
            ),
        )
        healthWriter = HealthWriter(this)
        dailyControls = DailyControls(this)
        mainHandler.removeCallbacks(outboxRetry)
        mainHandler.postDelayed(outboxRetry, 1_000)
        mainHandler.removeCallbacks(relayPoll)
        mainHandler.postDelayed(relayPoll, 3_000)
        val savedHideContent = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
            .getBoolean("hide_notification_content", false)
        val savedReplyTemplates = ReplyTemplatePolicy.decode(
            getSharedPreferences("watchlink_settings", MODE_PRIVATE).getString("reply_templates", null),
        )
        update { it.copy(hideNotificationContent = savedHideContent, replyTemplates = savedReplyTemplates) }
        val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        adapter = manager.adapter
        val bluetoothFilter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(bluetoothStateReceiver, bluetoothFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(bluetoothStateReceiver, bluetoothFilter)
        }
        bluetoothReceiverRegistered = true
        val batteryFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(batteryReceiver, batteryFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(batteryReceiver, batteryFilter)
        }
        batteryReceiverRegistered = true
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel("watchlink_link", getString(R.string.service_channel), NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                getSharedPreferences("watchlink_settings", MODE_PRIVATE).edit()
                    .putBoolean("auto_reconnect_enabled", false).apply()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CONFIRM -> {
                runCatching {
                    pairing.confirm()
                    LinkRuntime.trustedPeerIdentity = pairing.trustedPeerIdentity
                    beginReadinessProbe()
                    syncSettingsToWatch()
                    sendGalaxyBatterySnapshot()
                    NotificationBridge.active?.syncActive()
                    flushOutbox()
                }.onFailure { fail(it.message ?: "인증 확인 실패") }
            }
            ACTION_RELAY_SYNC -> {
                flushOutbox()
                pollRelayInboxAsync()
            }
            ACTION_RELAY_SETUP_WATCH -> {
                val config = relayConfigStore.load()
                val watchToken = intent.getStringExtra("watch_token").orEmpty()
                if (!isReady()) {
                    LinkRuntime.relayStatus.value = "먼저 WatchLink BLE 페어링과 연결을 완료해 주세요"
                } else if (config == null || !watchToken.matches(Regex("[A-Za-z0-9_-]{40,128}"))) {
                    LinkRuntime.relayStatus.value = "Galaxy relay 설정을 저장하고 Watch용 token을 확인해 주세요"
                } else {
                    val message = Protocol.message("relay_config", JSONObject()
                        .put("baseUrl", config.baseUrl)
                        .put("pairId", config.pairId)
                        .put("galaxyDeviceId", config.localDeviceId)
                        .put("watchDeviceId", config.remoteDeviceId)
                        .put("watchToken", watchToken)).put("ttlMs", 120_000)
                    if (sendSecure(message)) {
                        LinkRuntime.relayStatus.value = "Watch 설정을 앱 암호화 BLE 전송함에 저장했습니다 · Watch 수신 ACK 대기"
                    }
                }
            }
            ACTION_UNPAIR -> {
                LinkRuntime.clearPeer(pairing.trustedPeerIdentity)
                pairing.resetTrust()
                LinkRuntime.trustedPeerIdentity = null
                getSharedPreferences("watchlink_settings", MODE_PRIVATE).edit()
                    .putBoolean("auto_reconnect_enabled", false).apply()
                update { it.copy(status = "이 Galaxy의 연결 정보 삭제됨", paired = false, sas = null) }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (intent?.action == ACTION_START) {
                    getSharedPreferences("watchlink_settings", MODE_PRIVATE).edit()
                        .putBoolean("auto_reconnect_enabled", true).apply()
                }
                startForeground(1, NotificationCompat.Builder(this, "watchlink_link")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle("WatchLink")
                    .setContentText(getString(R.string.service_running))
                    .setOngoing(true).build())
                startBluetooth()
            }
        }
        return START_STICKY
    }

    private fun startBluetooth() {
        if (server != null) return
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            update { it.copy(transportPhase = GattTransportPhase.PERMISSION_REQUIRED) }
            fail("Bluetooth 권한 필요"); return
        }
        val bt = adapter ?: run { fail("Bluetooth 미지원"); return }
        if (!bt.isEnabled) {
            update { it.copy(transportPhase = GattTransportPhase.RADIO_UNAVAILABLE) }
            fail("Bluetooth를 켜주세요"); return
        }
        if (bt.bluetoothLeAdvertiser == null) { fail("BLE 광고 미지원"); return }
        val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        val gattServer = manager.openGattServer(this, callbacks) ?: run { fail("GATT 서버 생성 실패"); return }
        server = gattServer
        val service = android.bluetooth.BluetoothGattService(serviceId, android.bluetooth.BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val phoneRx = BluetoothGattCharacteristic(phoneRxId,
            BluetoothGattCharacteristic.PROPERTY_WRITE,
            BluetoothGattCharacteristic.PERMISSION_WRITE)
        val tx = BluetoothGattCharacteristic(watchRxId,
            BluetoothGattCharacteristic.PROPERTY_INDICATE,
            BluetoothGattCharacteristic.PERMISSION_READ)
        tx.addDescriptor(BluetoothGattDescriptor(
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"),
            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE))
        service.addCharacteristic(phoneRx)
        service.addCharacteristic(tx)
        watchRx = tx
        if (!gattServer.addService(service)) {
            stopBluetoothResources()
            fail("GATT 서비스 등록 실패")
        }
    }

    private fun startAdvertising() {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
            markPermissionRequired("Bluetooth 주변 기기 권한 필요")
            return
        }
        val advertiser = adapter?.bluetoothLeAdvertiser ?: run {
            stopBluetoothResources()
            fail("BLE 광고 미지원")
            return
        }
        val settings = AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setConnectable(true).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).build()
        val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(serviceId)).setIncludeDeviceName(false).build()
        advertiser.startAdvertising(settings, data, advertCallback)
    }

    private fun stopBluetoothResources() {
        advertisingRecoveryToken.incrementAndGet()
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED) {
            runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertCallback) }
        }
        runCatching { server?.close() }
        server = null
        watchRx = null
        device = null
        LinkRuntime.activePeerAddress = null
        subscribed = false
        synchronized(queue) { queue.clear(); sending = false }
    }

    private fun scheduleAdvertisingRestart(delayMs: Long = 750L) {
        val expectedServer = server ?: return
        val recoveryToken = advertisingRecoveryToken.incrementAndGet()
        mainHandler.postDelayed({
            val permissionGranted = checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
            val bluetoothEnabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
            if (!BleAdvertisingRecoveryPolicy.shouldRestart(
                    serverOpen = server === expectedServer,
                    peerConnected = device != null,
                    bluetoothEnabled = bluetoothEnabled,
                    permissionGranted = permissionGranted,
                    tokenCurrent = recoveryToken == advertisingRecoveryToken.get(),
                )
            ) return@postDelayed
            runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(advertCallback) }
            startAdvertising()
        }, delayMs)
    }

    private fun syncSettingsToWatch() {
        val prefs = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
        val hidden = prefs.getBoolean("hide_notification_content", false)
        val templates = ReplyTemplatePolicy.decode(prefs.getString("reply_templates", null))
        val revision = nextSettingsRevision(prefs)
        sendSecure(Protocol.message("settings_patch", JSONObject()
            .put("origin", "galaxy")
            .put("revision", revision)
            .put("values", JSONObject()
                .put("hideNotificationContent", hidden)
                .put("replyTemplates", org.json.JSONArray(templates)))))
    }

    private fun sendGalaxyBatterySnapshot(
        level: Int? = LinkRuntime.state.value.galaxyBattery,
        charging: Boolean? = LinkRuntime.state.value.galaxyCharging,
        full: Boolean = LinkRuntime.state.value.galaxyFull,
        observedAt: Long? = LinkRuntime.state.value.galaxyBatteryUpdatedAt,
    ) {
        if (level == null || charging == null || observedAt == null) return
        sendSecure(Protocol.message("phone_battery", JSONObject()
            .put("level", level)
            .put("charging", charging)
            .put("full", full)
            .put("observedAt", observedAt)))
    }

    private val advertCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            advertisingFailureCount.set(0)
            if (device != null) {
                update { it.copy(advertising = false) }
            } else {
                update { it.copy(status = "워치 연결 대기", transportPhase = GattTransportPhase.ADVERTISING,
                    advertising = true, lastError = null) }
            }
        }
        override fun onStartFailure(errorCode: Int) {
            if (device != null) {
                update { it.copy(advertising = false) }
                return
            }
            if (errorCode == AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED ||
                errorCode == AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE
            ) {
                stopBluetoothResources()
                fail("BLE 광고를 지원하지 않음: $errorCode")
                return
            }
            val attempt = advertisingFailureCount.incrementAndGet()
            val delayMs = BleAdvertisingRecoveryPolicy.retryDelayMs(attempt)
            update { it.copy(advertising = false, transportPhase = GattTransportPhase.RETRY_WAIT,
                status = "BLE 광고 실패 · 재시도 대기", lastError = "광고 실패 코드 $errorCode") }
            scheduleAdvertisingRestart(delayMs)
        }
    }

    private val callbacks = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: android.bluetooth.BluetoothGattService) {
            if (service.uuid != serviceId || server == null) return
            if (status == BluetoothGatt.GATT_SUCCESS) {
                update { it.copy(transportPhase = GattTransportPhase.SERVICES_DISCOVERED) }
                startAdvertising()
            }
            else {
                stopBluetoothResources()
                fail("GATT 서비스 등록 실패: $status")
            }
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(remote: BluetoothDevice, status: Int, newState: Int) {
            if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                if (device != null && device != remote) {
                    if (hasBluetoothConnectPermission()) runCatching { server?.cancelConnection(remote) }
                    return
                }
                device = remote
                advertisingRecoveryToken.incrementAndGet()
                advertisingFailureCount.set(0)
                LinkRuntime.activePeerAddress = runCatching { remote.address }.getOrNull()
                subscribed = false
                mtu = 23
                update { it.copy(
                    status = "Bluetooth 연결됨 · 앱 인증 대기",
                    transportPhase = GattTransportPhase.RADIO_CONNECTED,
                    advertising = false,
                    paired = false,
                    sas = null,
                    watchBattery = null,
                    watchCharging = null,
                    watchBatteryUpdatedAt = null,
                    watchDeviceName = "",
                    watchDeviceModel = "",
                    watchLocalizedModel = "",
                    watchSystemVersion = "",
                    watchScreenWidthPoints = null,
                    watchScreenHeightPoints = null,
                    watchScreenScale = null,
                    watchDeviceInfoUpdatedAt = null,
                ) }
            } else if (remote == device) {
                device = null; subscribed = false; transportOutboxMessageId = null
                synchronized(queue) { queue.clear(); sending = false }
                LinkRuntime.activePeerAddress = null
                update { it.copy(status = "워치 재연결 대기", transportPhase = GattTransportPhase.RETRY_WAIT,
                    advertising = false, paired = false, sas = null) }
                scheduleAdvertisingRestart()
            }
        }

        override fun onMtuChanged(remote: BluetoothDevice, newMtu: Int) {
            if (remote == device) mtu = newMtu
        }

        @SuppressLint("MissingPermission")
        override fun onDescriptorWriteRequest(remote: BluetoothDevice, requestId: Int,
            descriptor: BluetoothGattDescriptor, preparedWrite: Boolean, responseNeeded: Boolean,
            offset: Int, value: ByteArray) {
            if (!hasBluetoothConnectPermission()) { markPermissionRequired("Bluetooth 연결 권한이 취소되었습니다"); return }
            val ok = remote == device && descriptor.uuid == UUID.fromString("00002902-0000-1000-8000-00805f9b34fb") &&
                !preparedWrite && offset == 0 && (value.contentEquals(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE) ||
                value.contentEquals(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE))
            if (responseNeeded) server?.sendResponse(remote, requestId,
                if (ok) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE, 0, null)
            if (!ok) return
            subscribed = value.contentEquals(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)
            if (subscribed) {
                update { it.copy(transportPhase = GattTransportPhase.SAS_PENDING) }
                sendPlain(pairing.hello())
            } else {
                update { it.copy(transportPhase = GattTransportPhase.RADIO_CONNECTED) }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(remote: BluetoothDevice, requestId: Int,
            characteristic: BluetoothGattCharacteristic, preparedWrite: Boolean,
            responseNeeded: Boolean, offset: Int, value: ByteArray) {
            if (!hasBluetoothConnectPermission()) { markPermissionRequired("Bluetooth 연결 권한이 취소되었습니다"); return }
            val ok = remote == device && characteristic.uuid == phoneRxId && !preparedWrite && offset == 0
            if (responseNeeded) server?.sendResponse(remote, requestId,
                if (ok) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE, 0, null)
            if (ok) runCatching { reassembler.accept(value)?.let { handle(Protocol.decode(it)) } }
                .onFailure { fail("수신 패킷 오류: ${it.javaClass.simpleName}") }
        }

        override fun onNotificationSent(remote: BluetoothDevice, status: Int) {
            var drained = false
            synchronized(queue) {
                sending = false
                if (status != BluetoothGatt.GATT_SUCCESS) queue.clear()
                else pump()
                drained = queue.isEmpty() && !sending
            }
            if (drained && status == BluetoothGatt.GATT_SUCCESS && !pairing.peerSupports("app_ack_v1")) {
                val id = transportOutboxMessageId
                if (!id.isNullOrBlank()) {
                    LinkRuntime.reportDelivery(id, pairing.trustedPeerIdentity, SendTicketStage.TRANSPORT_DISPATCHED,
                        "BLE indication sequence completed; legacy peer has no app receipt")
                    LinkRuntime.outbox()?.acknowledge(pairing.trustedPeerIdentity.orEmpty(), id)
                    transportOutboxMessageId = null
                    LinkRuntime.refreshOutboxMetrics()
                }
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                transportOutboxMessageId = null
            }
            if (drained && status == BluetoothGatt.GATT_SUCCESS && pairing.peerSupports("app_ack_v1")) {
                transportOutboxMessageId?.let { LinkRuntime.reportDelivery(it, pairing.trustedPeerIdentity,
                    SendTicketStage.TRANSPORT_DISPATCHED, "BLE indication sequence completed") }
            }
            if (drained) mainHandler.post { flushOutbox() }
        }
    }

    private fun handle(message: JSONObject) {
        if (!Protocol.valid(message)) return
        if (message.optString("type") == "hello") {
            val sas = pairing.receiveHello(message)
            LinkRuntime.trustedPeerIdentity = if (pairing.ready) pairing.trustedPeerIdentity else null
            update { it.copy(status = if (pairing.ready) "암호화 연결 확인 중" else "인증 코드 확인 필요",
                transportPhase = if (pairing.ready) GattTransportPhase.AUTHENTICATED else GattTransportPhase.SAS_PENDING,
                paired = pairing.ready, sas = sas, lastSeen = System.currentTimeMillis()) }
            if (pairing.ready) {
                beginReadinessProbe()
                syncSettingsToWatch()
                sendGalaxyBatterySnapshot()
                NotificationBridge.active?.syncActive()
                flushOutbox()
            }
            return
        }
        if (message.optString("type") != "secure" || !pairing.ready) return
        handlePlain(pairing.decrypt(message))
    }

    /** Relay envelopes use the stable pair key and enter the same native command handler as BLE. */
    internal fun handleRelayPlain(plain: JSONObject) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handlePlain(plain)
            return
        }
        val completed = CountDownLatch(1)
        mainHandler.post { try { handlePlain(plain) } finally { completed.countDown() } }
        completed.await(8, TimeUnit.SECONDS)
    }

    private fun handlePlain(plain: JSONObject) {
        if (!Protocol.valid(plain)) return
        val id = plain.optString("id")
        val expiration = MessageIdLedger.expiration(plain) ?: return
        when (seenMessageIds.claim(id, expiration)) {
            MessageClaim.ACCEPTED -> {
                if (pairing.peerSupports("app_ack_v1") && plain.optString("type") != "ack") sendSecure(Protocol.message("ack", JSONObject()
                    .put("for", id).put("status", "received")))
            }
            MessageClaim.DUPLICATE -> {
                if (pairing.peerSupports("app_ack_v1") && plain.optString("type") != "ack") sendSecure(Protocol.message("ack", JSONObject()
                    .put("for", id).put("status", "duplicate")))
                return
            }
            MessageClaim.EXPIRED -> return
            MessageClaim.FULL -> {
                fail("중복 방지 저장 공간이 가득 찼습니다. 앱을 다시 열어 정리해 주세요")
                return
            }
            MessageClaim.PERSISTENCE_FAILURE -> {
                fail("명령 중복 방지 정보를 저장하지 못했습니다")
                return
            }
        }
        update { it.copy(lastSeen = System.currentTimeMillis(),
            status = if (it.transportPhase == GattTransportPhase.READY) "앱 연결됨" else "암호화 연결 확인 중") }
        val p = plain.optJSONObject("payload") ?: JSONObject()
        when (plain.optString("type")) {
            "ack" -> {
                val ackStatus = p.optString("status").takeIf { p.has("status") }
                val appAckV1 = pairing.peerSupports("app_ack_v1")
                if (!AppReceiptPolicy.isValid(ackStatus, appAckV1)) return
                val result = LinkRuntime.outbox()?.acknowledge(
                    pairing.trustedPeerIdentity.orEmpty(), p.optString("for"),
                )
                if (result?.removed == true) {
                    relayConfigStore.load()?.let { relayClient.removeCached(it, p.optString("for")) }
                    LinkRuntime.reportDelivery(p.optString("for"), pairing.trustedPeerIdentity,
                        SendTicketStage.PEER_RECEIVED, p.optString("status", "received"))
                    if (TransportReadinessPolicy.shouldMarkReady(
                            pendingProbeID = readinessProbeMessageId,
                            acknowledgedID = p.optString("for"),
                            outboxItemRemoved = result.removed,
                            status = ackStatus,
                            appAckV1 = appAckV1,
                        )) {
                        readinessProbeMessageId = null
                        update { it.copy(status = "앱 연결됨", transportPhase = GattTransportPhase.READY, paired = true) }
                    }
                    update { it.copy(lastPeerAckAt = System.currentTimeMillis(), lastPeerAckLatencyMs = result.latencyMs) }
                    LinkRuntime.refreshOutboxMetrics()
                }
            }
            "battery" -> {
                val level = p.optInt("level", -1).takeIf { it in 0..100 }
                val charging = if (p.has("charging")) p.optBoolean("charging") else null
                update { it.copy(watchBattery = level, watchCharging = charging,
                    watchBatteryUpdatedAt = System.currentTimeMillis()) }
                if (level != null) {
                    val observedAt = System.currentTimeMillis()
                    WatchBatteryWidgetProvider.publish(this, level, charging, observedAt)
                    WatchBatteryAlert.onBatteryUpdate(this, level, charging)
                }
            }
            "device_info" -> {
                val width = p.optDouble("screenWidthPoints", Double.NaN).takeIf { it.isFinite() && it in 1.0..10_000.0 }
                val height = p.optDouble("screenHeightPoints", Double.NaN).takeIf { it.isFinite() && it in 1.0..10_000.0 }
                val scale = p.optDouble("screenScale", Double.NaN).takeIf { it.isFinite() && it in 1.0..8.0 }
                update { it.copy(
                    watchDeviceName = p.optString("name").take(80),
                    watchDeviceModel = p.optString("model").take(80),
                    watchLocalizedModel = p.optString("localizedModel").take(80),
                    watchSystemVersion = p.optString("systemVersion").take(40),
                    watchScreenWidthPoints = width,
                    watchScreenHeightPoints = height,
                    watchScreenScale = scale,
                    watchDeviceInfoUpdatedAt = System.currentTimeMillis(),
                ) }
            }
            "result" -> {
                val status = p.optString("status", "기기 응답 수신됨")
                LinkRuntime.reportDelivery(p.optString("for"), pairing.trustedPeerIdentity,
                    SendTicketStage.REMOTE_RESULT, status)
                update { it.copy(lastResult = status) }
            }
            "reply" -> {
                val result = NotificationBridge.active?.reply(p.optString("key"), p.optString("text")) ?: "알림 접근 권한 없음"
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "notification_refresh" -> {
                val bridge = NotificationBridge.active
                val status = if (bridge != null && isReady()) {
                    bridge.syncActive()
                    "Galaxy 알림 새로고침 요청됨"
                } else "알림 접근 권한 또는 BLE 연결 없음"
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", status)))
            }
            "snooze" -> {
                val result = NotificationBridge.active?.snooze(p.optString("key"), p.optLong("durationMs")) ?: "알림 접근 권한 없음"
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "notification_dismiss" -> {
                val result = NotificationBridge.active?.dismiss(p.optString("key")) ?: "알림 접근 권한 없음"
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "notification_mark_read" -> {
                val result = if (!pairing.peerSupports("notification_mark_read_v1")) "워치 앱 버전이 읽음 요청을 지원하지 않습니다"
                else NotificationBridge.active?.markRead(p.optString("key")) ?: "알림 접근 권한 없음"
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "call_command" -> {
                val action = p.optString("action")
                val result = if (action == "dial") {
                    DialRequestNotifier.post(this, p.optString("number"))
                } else if (action == "audio_route") {
                    if (Build.VERSION.SDK_INT >= 34)
                        CallBridge.active?.setAudioEndpoint(p.optString("endpointId")) ?: "전화 제어 권한 없음"
                    else "통화 오디오 경로 변경에는 Android 14 이상이 필요합니다"
                } else {
                    CallBridge.active?.execute(p.optString("callId"), action) ?: "전화 제어 권한 없음"
                }
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "message_compose" -> {
                val result = MessageRequestNotifier.post(
                    this,
                    p.optString("number"),
                    p.optString("name"),
                    p.optString("text"),
                    id,
                )
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "timer_request" -> {
                val result = TimerHandoffNotifier.post(this, p.optInt("seconds", -1))
                sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", result)))
            }
            "settings_patch" -> {
                val values = p.optJSONObject("values") ?: JSONObject()
                val revision = p.optLong("revision", 0)
                val origin = p.optString("origin", "watch")
                val prefs = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
                val lastRevision = prefs.getLong("settings_revision_watch", 0)
                if (!SettingsRevisionPolicy.accepts(origin, "watch", revision, lastRevision, System.currentTimeMillis())) {
                    sendSecure(Protocol.message("settings_result", JSONObject()
                        .put("for", id).put("revision", revision).put("status", "stale")))
                    return
                }
                val hasHideContent = values.has("hideNotificationContent")
                val hasReplyTemplates = values.has("replyTemplates")
                if (hasHideContent || hasReplyTemplates) {
                    val hidden = values.optBoolean("hideNotificationContent", LinkRuntime.state.value.hideNotificationContent)
                    val templateArray = values.optJSONArray("replyTemplates")
                    val templates = if (hasReplyTemplates) ReplyTemplatePolicy.normalize(
                        (0 until (templateArray?.length() ?: 0)).mapNotNull { index ->
                            templateArray?.optString(index)?.takeIf(String::isNotBlank)
                        },
                    ) else LinkRuntime.state.value.replyTemplates
                    prefs.edit().putLong("settings_revision_watch", revision).apply {
                        if (hasHideContent) putBoolean("hide_notification_content", hidden)
                        if (hasReplyTemplates) putString("reply_templates", ReplyTemplatePolicy.encode(templates))
                    }.apply()
                    if (hasHideContent) NotificationBridge.active?.syncActive()
                    update { it.copy(
                        hideNotificationContent = if (hasHideContent) hidden else it.hideNotificationContent,
                        replyTemplates = templates,
                        settingsStatus = "워치에서 설정 적용 확인됨",
                    ) }
                    sendSecure(Protocol.message("settings_result", JSONObject()
                        .put("for", id).put("revision", p.optLong("revision")).put("status", "applied")))
                } else {
                    sendSecure(Protocol.message("settings_result", JSONObject()
                        .put("for", id).put("revision", p.optLong("revision")).put("status", "unsupported")))
                }
            }
            "settings_result" -> {
                val status = p.optString("status", "미확인")
                LinkRuntime.reportDelivery(p.optString("for"), pairing.trustedPeerIdentity,
                    SendTicketStage.REMOTE_RESULT, "settings:$status")
                update { it.copy(settingsStatus = if (status == "applied") "Galaxy 설정을 워치에 적용했습니다" else "워치 설정 결과: $status") }
            }
            "health" -> healthWriter.apply(p) { outcome -> mainHandler.post {
                    sendSecure(Protocol.message("health_ack", JSONObject()
                        .put("for", id)
                        .put("sourceId", p.optString("sourceId"))
                        .put("kind", p.optString("kind"))
                        .put("status", outcome.wireStatus)
                        .put("detail", outcome.detail)))
                }
            }
            "workout_live" -> {
                val snapshot = WatchWorkoutLivePolicy.parse(p, System.currentTimeMillis()) ?: return
                val activity = when (snapshot.activity) {
                    "walking" -> "걷기"
                    "running" -> "달리기"
                    "cycling" -> "자전거"
                    else -> "운동"
                }
                update { previous ->
                    when (snapshot.action) {
                        "start", "resume" -> previous.copy(
                            watchWorkoutActive = true,
                            watchWorkoutPaused = false,
                            watchWorkoutActivity = activity,
                            watchWorkoutHeartRateBpm = snapshot.heartRateBpm,
                            watchWorkoutUpdatedAt = snapshot.sampleAtMs,
                        )
                        "sample" -> previous.copy(
                            watchWorkoutActive = true,
                            watchWorkoutPaused = false,
                            watchWorkoutActivity = activity,
                            watchWorkoutHeartRateBpm = snapshot.heartRateBpm,
                            watchWorkoutUpdatedAt = snapshot.sampleAtMs,
                        )
                        "pause" -> previous.copy(
                            watchWorkoutActive = true,
                            watchWorkoutPaused = true,
                            watchWorkoutActivity = activity,
                            watchWorkoutHeartRateBpm = snapshot.heartRateBpm ?: previous.watchWorkoutHeartRateBpm,
                            watchWorkoutUpdatedAt = snapshot.sampleAtMs,
                        )
                        "end" -> previous.copy(
                            watchWorkoutActive = false,
                            watchWorkoutPaused = false,
                            watchWorkoutActivity = activity,
                            watchWorkoutHeartRateBpm = null,
                            watchWorkoutUpdatedAt = snapshot.sampleAtMs,
                        )
                        else -> previous
                    }
                }
            }
            "find_phone" -> sendSecure(Protocol.message("result", JSONObject()
                .put("for", id).put("status", dailyControls.findPhone())))
            "music_command" -> {
                val action = p.optString("action")
                val status = dailyControls.music(action)
                val media = dailyControls.mediaSnapshot()
                sendSecure(Protocol.message("result", JSONObject()
                    .put("for", id).put("status", status).put("media", media)))
            }
            "camera_command" -> {
                val action = p.optString("action")
                val delaySeconds = p.optInt("delaySeconds", 0)
                val status = when {
                    !CameraCommandPolicy.accepts(action, delaySeconds) -> if (action == "shutter") "camera_timer_unsupported" else "camera_unsupported"
                    !LinkRuntime.cameraPageActive -> "camera_not_open"
                    LinkRuntime.cameraRequests.subscriptionCount.value == 0 -> "camera_busy"
                    !LinkRuntime.cameraRequests.tryEmit(LinkRuntime.CameraRequest(id, action, delaySeconds)) -> "camera_busy"
                    else -> null
                }
                status?.let {
                    sendSecure(Protocol.message("result", JSONObject().put("for", id).put("status", it)))
                }
            }
            "unpair" -> {
                LinkRuntime.clearPeer(pairing.trustedPeerIdentity)
                pairing.resetTrust()
                LinkRuntime.trustedPeerIdentity = null
                update { it.copy(status = "WatchLink 연결 해제", paired = false, sas = null) }
            }
            "ping" -> if (!pairing.peerSupports("app_ack_v1"))
                sendSecure(Protocol.message("ack", JSONObject().put("for", id)))
        }
    }

    fun sendSecure(message: JSONObject): Boolean {
        val peer = pairing.trustedPeerIdentity ?: return false
        val result = LinkRuntime.outbox()?.enqueue(message, peer) ?: return false
        LinkRuntime.reportDelivery(message.optString("id"), peer,
            if (result.accepted) SendTicketStage.QUEUED else SendTicketStage.REJECTED, result.status.name)
        LinkRuntime.refreshOutboxMetrics()
        if (!result.accepted) {
            fail(when (result.status) {
                OutboxEnqueueStatus.FULL -> "보안 전송함이 가득 차 메시지를 보관하지 못했습니다"
                OutboxEnqueueStatus.STORAGE_ERROR -> "보안 전송함 저장 실패"
                else -> "메시지를 전송함에 보관하지 못했습니다"
            })
            return false
        }
        flushOutbox()
        return true
    }

    fun peerSupports(capability: String): Boolean = pairing.peerSupports(capability)

    private fun beginReadinessProbe() {
        if (!pairing.ready) return
        val probe = Protocol.message("ping")
        readinessProbeMessageId = probe.optString("id")
        update { it.copy(status = "암호화 연결 확인 중", transportPhase = GattTransportPhase.AUTHENTICATED,
            paired = true, sas = null) }
        if (!sendSecure(probe)) readinessProbeMessageId = null
    }

    fun flushOutbox() {
        if (flushingOutbox) return
        if (!isReady()) {
            flushRelayOutboxAsync()
            return
        }
        synchronized(queue) { if (queue.isNotEmpty() || sending) return }
        val peer = pairing.trustedPeerIdentity ?: return
        val item = LinkRuntime.outbox()?.due(peer, limit = 1)?.firstOrNull() ?: return
        synchronized(this) {
            if (flushingOutbox) return
            flushingOutbox = true
        }
        try {
            transportOutboxMessageId = item.id
            if (sendPlain(pairing.encrypt(item.message))) {
                LinkRuntime.outbox()?.markAttempt(item)
                // Queue admission is not a BLE indication or an app receipt. The final GATT callback advances it.
            } else {
                transportOutboxMessageId = null
                fail("BLE 대기열에 메시지를 넣지 못했습니다. 다시 시도합니다")
            }
        } catch (error: Throwable) {
            fail("암호화 전송 보류: ${error.javaClass.simpleName}")
        } finally {
            flushingOutbox = false
            LinkRuntime.refreshOutboxMetrics()
        }
    }

    private fun flushRelayOutboxAsync() {
        if (!relayFlushRunning.compareAndSet(false, true)) return
        relayExecutor.execute {
            try {
                val config = relayConfigStore.load() ?: return@execute
                val peer = pairing.trustedPeerIdentity ?: return@execute
                val item = LinkRuntime.outbox()?.due(peer, limit = 1)?.firstOrNull() ?: return@execute
                val result = relayClient.enqueue(config, item.message, pairing)
                if (result.optBoolean("persisted")) {
                    LinkRuntime.relayStatus.value = "relay에 암호화 메시지 보관됨 · 워치 확인 대기"
                    LinkRuntime.outbox()?.markAttempt(item)
                    LinkRuntime.reportDelivery(item.id, peer, SendTicketStage.TRANSPORT_DISPATCHED,
                        "relay durable persistence accepted; recipient receipt pending")
                }
            } catch (error: Exception) {
                LinkRuntime.relayStatus.value = "relay 전송 보류 · ${error.javaClass.simpleName}"
                LinkRuntime.state.value = LinkRuntime.state.value.copy(
                    lastError = "Relay 전송 보류 · ${error.javaClass.simpleName}")
            } finally {
                relayFlushRunning.set(false)
                LinkRuntime.refreshOutboxMetrics()
            }
        }
    }

    private fun pollRelayInboxAsync() {
        if (!relayPollRunning.compareAndSet(false, true)) return
        relayExecutor.execute {
            try {
                val config = relayConfigStore.load() ?: return@execute
                val items = relayClient.inbox(config, limit = 50)
                LinkRuntime.relayStatus.value = "relay inbox 확인됨 · ${items.size}개"
                items.forEach { item ->
                    if (item.senderDeviceId != config.remoteDeviceId) return@forEach
                    val plain = pairing.decryptRelay(item.ciphertext, config.pairId,
                        item.senderDeviceId, config.localDeviceId, item.logicalMessageId,
                        item.createdAtMs, item.expiresAtMs)
                    handleRelayPlain(plain)
                    relayClient.acknowledge(config, item, applied = true)
                }
            } catch (error: Exception) {
                LinkRuntime.relayStatus.value = "relay inbox 보류 · ${error.javaClass.simpleName}"
                LinkRuntime.state.value = LinkRuntime.state.value.copy(
                    lastError = "Relay inbox 확인 보류 · ${error.javaClass.simpleName}")
            } finally {
                relayPollRunning.set(false)
            }
        }
    }

    private fun nextSettingsRevision(prefs: android.content.SharedPreferences): Long {
        val revision = SettingsRevisionPolicy.next(prefs.getLong("settings_revision_galaxy", 0), System.currentTimeMillis())
        prefs.edit().putLong("settings_revision_galaxy", revision).apply()
        return revision
    }

    private fun sendPlain(message: JSONObject): Boolean {
        val packetSize = minOf(185, mtu - 3).coerceAtLeast(20)
        val packets = runCatching { Fragmenter(packetSize).split(Protocol.encode(message)) }.getOrElse {
            fail("메시지 분할 실패: ${it.javaClass.simpleName}")
            return false
        }
        synchronized(queue) {
            if (!GattQueueAdmissionPolicy.canAccept(queue.size, packets.size)) {
                fail("전송 대기열 가득 참")
                return false
            }
            packets.forEach(queue::addLast)
            pump()
            return true
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun pump() {
        if (sending || queue.isEmpty()) return
        if (!hasBluetoothConnectPermission()) {
            sending = false
            markPermissionRequired("Bluetooth 연결 권한이 취소되었습니다")
            return
        }
        val remote = device ?: return
        val characteristic = watchRx ?: return
        val packet = queue.removeFirst()
        sending = true
        val result = if (Build.VERSION.SDK_INT >= 33)
            server?.notifyCharacteristicChanged(remote, characteristic, true, packet)
        else {
            characteristic.value = packet
            if (server?.notifyCharacteristicChanged(remote, characteristic, true) == true) BluetoothGatt.GATT_SUCCESS
            else BluetoothGatt.GATT_FAILURE
        }
        if (result != BluetoothGatt.GATT_SUCCESS) { sending = false; queue.clear(); fail("BLE 전송 오류: $result") }
    }

    private fun update(change: (LinkState) -> LinkState) { LinkRuntime.state.value = change(LinkRuntime.state.value) }
    private fun markPermissionRequired(reason: String) {
        update { it.copy(status = reason, lastError = reason, transportPhase = GattTransportPhase.PERMISSION_REQUIRED,
            advertising = false, paired = false, sas = null) }
        stopBluetoothResources()
    }
    private fun hasBluetoothConnectPermission(): Boolean = Build.VERSION.SDK_INT < 31 ||
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    private fun fail(reason: String) { update { it.copy(lastError = reason, status = reason) } }

    override fun onDestroy() {
        mainHandler.removeCallbacks(outboxRetry)
        mainHandler.removeCallbacks(relayPoll)
        if (bluetoothReceiverRegistered) runCatching { unregisterReceiver(bluetoothStateReceiver) }
        bluetoothReceiverRegistered = false
        if (batteryReceiverRegistered) runCatching { unregisterReceiver(batteryReceiver) }
        batteryReceiverRegistered = false
        stopBluetoothResources()
        relayExecutor.shutdown()
        LinkRuntime.service = null
        update { LinkState(status = "연결되지 않음") }
        LinkRuntime.refreshOutboxMetrics()
        super.onDestroy()
    }
}
