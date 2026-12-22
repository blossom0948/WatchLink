import Foundation
import Combine
import CoreBluetooth
import WatchKit
import UserNotifications
import CryptoKit
import ClockKit

enum WatchDeliveryStage: String {
    case queued, transportDispatched, peerReceived, remoteResult, rejected
    var label: String {
        switch self {
        case .queued: return "암호화 보관"
        case .transportDispatched: return "BLE 전송 완료"
        case .peerReceived: return "상대 앱 수신 확인"
        case .remoteResult: return "상대 기능 응답"
        case .rejected: return "저장 거부"
        }
    }
}

struct MirroredNotification: Identifiable {
    let id: String
    let package: String
    let appLabel: String
    let groupKey: String
    let title: String
    let body: String
    let canReply: Bool
    let canMarkRead: Bool
    let postedAt: Date
    let imageData: Data?
}

struct MirroredCall {
    let id: String
    let state: String
    let name: String
    let maskedNumber: String
    let audioRoute: String
    let endpoints: [MirroredAudioEndpoint]
}

struct MirroredRecentCall: Identifiable {
    let id: String
    let name: String
    let number: String
    let type: String
    let date: Date
    let durationSeconds: Int
}

struct MirroredAudioEndpoint: Identifiable {
    let id: String
    let label: String
    let type: String
    let current: Bool
}

struct WatchCalendarEvent: Identifiable {
    let id: String
    let title: String
    let start: Date
    let end: Date
}

struct WatchWeatherSnapshot {
    let location: String
    let temperatureC: Double
    let feelsLikeC: Double
    let humidityPercent: Int
    let precipitationMm: Double
    let condition: String
    let windKmh: Double
    let localTime: String
    let source: String
}

struct WatchSharedContact: Identifiable {
    let id: String
    let name: String
    let number: String
}

final class WatchLinkManager: NSObject, ObservableObject, CBCentralManagerDelegate, CBPeripheralDelegate, UNUserNotificationCenterDelegate {
    private static let defaultReplyTemplates = ["확인했어요", "곧 갈게요", "고마워요"]

    @Published var status = "연결되지 않음"
    @Published var transportPhase: WatchTransportPhase = .stopped
    @Published var batteryPercent: Int?
    @Published var batteryCharging = false
    @Published var galaxyBatteryPercent: Int?
    @Published var galaxyCharging = false
    @Published var galaxyFull = false
    @Published var galaxyBatteryUpdatedAt: Date?
    @Published var sas: String?
    @Published var isPaired = false
    @Published var notifications: [MirroredNotification] = []
    @Published var currentCall: MirroredCall?
    @Published var recentCalls: [MirroredRecentCall] = []
    @Published var lastResult: String?
    @Published var lastSeen: Date?
    @Published var healthStatus = "동기화 전"
    @Published var hrvSdnnStatus = "확인 전"
    @Published var hrvSdnnValue: Double?
    @Published var hrvSdnnAt: Date?
    @Published var ecgStatus = "확인 전"
    @Published var hideNotificationContent = false
    @Published var replyTemplates = WatchLinkManager.defaultReplyTemplates
    @Published var settingsStatus = "앱 설정 동기화 대기"
    @Published var calendarEvents: [WatchCalendarEvent] = []
    @Published var calendarStatus = "Galaxy에서 일정을 공유해 주세요"
    @Published var currentWeather: WatchWeatherSnapshot?
    @Published var weatherStatus = "Galaxy에서 도시 날씨를 공유해 주세요"
    @Published var sharedContacts: [WatchSharedContact] = []
    @Published var contactsStatus = "Galaxy에서 연락처를 선택해 공유해 주세요"
    @Published var cameraStatus = "Galaxy 카메라 화면을 열어 주세요"
    @Published var mediaTitle = "재생 중인 미디어 없음"
    @Published var mediaArtist = ""
    @Published var mediaAlbum = ""
    @Published var mediaIsPlaying = false
    @Published var mediaVolumePercent = 0
    @Published var mediaArtworkData: Data?
    @Published var notificationPermissionStatus = "워치 알림 허용 전"
    @Published var apnsStatus = "APNs 등록 전"
    @Published var internetProbeStatus = "HTTPS 확인 주소를 입력해 주세요"
    @Published var internetProbeUpdatedAt: Date?
    @Published var relayStatus = "인터넷 relay 설정 전"
    @Published var outboxCount = 0
    @Published var outboxBytes = 0
    @Published var lastPeerAckAt: Date?
    @Published var lastPeerAckLatencyMs: Int?
    @Published var lastDeliveryStage: WatchDeliveryStage?
    @Published var lastDeliveryMessageID: String?
    @Published var lastDeliveryDetail: String?
    @Published var pendingWatchFaceName: String?
    @Published var watchFaceImportStatus = ""
    @Published var isWatchFaceImporting = false
    private var settingsSyncPending = false
    private var appVisible = false
    private var notificationSnapshot = NotificationSnapshotReconciler()
    private let galaxyBatteryAlertKey = "watchLinkGalaxyBatteryLowAlertActive"
    private let galaxyBatteryFullAlertKey = "watchLinkGalaxyBatteryFullAlertActive"

    private var central: CBCentralManager?
    private var peripheral: CBPeripheral?
    private let peripheralIdentifierKey = "watchLinkGalaxyPeripheralIdentifier"
    private var phoneRX: CBCharacteristic?
    private var watchRX: CBCharacteristic?
    private var pairing = SecurePairing()
    private let durableOutbox = WatchDurableOutbox()
    private let reassembler = Reassembler()
    private var sendQueue: [Data] = []
    private var writing = false
    private var transportOutboxMessageID: String?
    private var readinessProbeMessageID: String?
    private struct IncomingWatchFaceTransfer {
        let id: String
        let fileName: String
        let totalBytes: Int
        let totalChunks: Int
        let sha256: String
        let fileURL: URL
        let handle: FileHandle
        var receivedBytes = 0
        var receivedChunks = 0
    }
    private var incomingWatchFaceTransfer: IncomingWatchFaceTransfer?
    private var pendingWatchFaceURL: URL?
    private var pendingWatchFaceTransferID: String?
    private var pendingWatchFaceFinishMessageID: String?
    private let seenMessageIds = MessageIdLedger()
    private var batteryTimer: Timer?
    private var outboxRetryTimer: Timer?
    private var relayTimer: Timer?
    private var relayOperationRunning = false

    private var canRouteToGalaxy: Bool {
        pairing.ready || (pairing.trustedPeerIdentity != nil && WatchRelayConfigurationStore().load() != nil)
    }

    func start() {
        guard central == nil else { return }
        cleanupIncompleteWatchFaceTransfers()
        UNUserNotificationCenter.current().delegate = self
        refreshNotificationPermission()
        hideNotificationContent = UserDefaults.standard.bool(forKey: "hideNotificationContent")
        replyTemplates = Self.normalizedReplyTemplates(
            UserDefaults.standard.stringArray(forKey: "replyTemplates") ?? Self.defaultReplyTemplates,
        )
        settingsSyncPending = UserDefaults.standard.bool(forKey: "hideNotificationContentPending")
        relayStatus = WatchRelayConfigurationStore().load() == nil
            ? "인터넷 relay 설정 전" : "relay 설정 저장됨 · 연결 확인 필요"
        apnsStatus = "WatchLink 알림 허용 뒤 APNs 등록을 시도합니다"
        if UserDefaults.standard.data(forKey: "trustedPublicKey") == nil {
            UserDefaults.standard.removeObject(forKey: peripheralIdentifierKey)
        }
        WKInterfaceDevice.current().isBatteryMonitoringEnabled = true
        refreshBattery()
        HealthSync.restoreAutomaticSync(link: self)
        central = CBCentralManager(delegate: self, queue: .main,
                                   options: [CBCentralManagerOptionRestoreIdentifierKey: "dev.watchlink.central.v1"])
        if canRouteToGalaxy {
            sendDeviceInfo()
            sendBattery()
            Task { await pollRelayInbox() }
        }
        batteryTimer = Timer.scheduledTimer(withTimeInterval: 300, repeats: true) { [weak self] _ in self?.sendBattery() }
        outboxRetryTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.flushOutbox() }
        relayTimer = Timer.scheduledTimer(withTimeInterval: 30, repeats: true) { [weak self] _ in
            guard let self, self.appVisible else { return }
            Task { await self.pollRelayInbox() }
        }
    }

    @MainActor
    func probeWatchInternet(endpoint: String) async {
        let trimmed = endpoint.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let base = URL(string: trimmed), base.scheme?.lowercased() == "https",
              base.host != nil, base.user == nil, base.password == nil,
              base.query == nil, base.fragment == nil else {
            internetProbeStatus = "HTTPS 서버 주소를 확인해 주세요"
            return
        }
        UserDefaults.standard.set(trimmed, forKey: "watchLinkInternetProbeEndpoint")
        internetProbeStatus = "워치에서 직접 HTTPS 확인 중…"
        let nonce = UUID().uuidString.lowercased()
        var components = URLComponents(url: base, resolvingAgainstBaseURL: false)
        let path = base.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if path.isEmpty { components?.path = "/healthz" }
        else if !path.hasSuffix("/healthz") { components?.path = "/\(path)/healthz" }
        components?.queryItems = [URLQueryItem(name: "nonce", value: nonce)]
        guard let url = components?.url else {
            internetProbeStatus = "확인 주소 형식 오류"
            return
        }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 8)
        request.httpMethod = "GET"
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let delegate = WatchProbeRedirectPolicy()
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200,
                  response.url?.scheme == url.scheme, response.url?.host == url.host,
                  data.count <= 2_048,
                  let object = try JSONSerialization.jsonObject(with: data) as? [String: Any],
                  object["ok"] as? Bool == true, object["nonce"] as? String == nonce else {
                internetProbeStatus = "응답 검증 실패 · 주소, 연결 또는 서버 상태 확인"
                internetProbeUpdatedAt = nil
                return
            }
            internetProbeUpdatedAt = Date()
            internetProbeStatus = "워치 HTTPS 응답 확인됨 · WatchLink 원거리 relay 사용 가능 여부는 별도 설정"
        } catch {
            internetProbeUpdatedAt = nil
            internetProbeStatus = "워치 인터넷 확인 실패 · \(error.localizedDescription)"
        }
    }

    @MainActor
    func configureRelay(baseURL: String, pairID: String, localDeviceID: String,
                        remoteDeviceID: String, bearerToken: String) -> String {
        let config = WatchRelayConfiguration(baseURL: baseURL.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/")),
                                             pairID: pairID, localDeviceID: localDeviceID,
                                             remoteDeviceID: remoteDeviceID, bearerToken: bearerToken)
        guard WatchRelayConfigurationStore().save(config) else {
            return "설정 형식 오류 · HTTPS 주소, device ID와 token을 확인해 주세요"
        }
        relayStatus = "relay 설정 저장됨 · 서버 확인 필요"
        return relayStatus
    }

    @MainActor
    func clearRelaySettings() async {
        let store = WatchRelayConfigurationStore()
        if let config = store.load() {
            do { try await WatchRelayClient().revoke(config) }
            catch {
                relayStatus = "서버 pair revoke 실패 · 설정을 보존했습니다"
                return
            }
        }
        WatchRelayCiphertextStore.shared.clear()
        store.clear()
        relayStatus = "서버 pair 해제 완료 · 이 워치 설정을 삭제했습니다"
    }

    @MainActor
    func probeRelayServer() async {
        guard let config = WatchRelayConfigurationStore().load() else {
            relayStatus = "relay 설정을 먼저 저장해 주세요"
            return
        }
        relayStatus = "워치에서 relay 서버 확인 중…"
        do {
            try await WatchRelayClient().healthProbe(config)
            _ = try await WatchRelayClient().inbox(config)
            relayStatus = "워치 HTTPS nonce와 Watch 전용 token 인증 inbox를 확인했습니다"
        } catch {
            relayStatus = "relay 서버 또는 Watch token 확인 실패 · \(error.localizedDescription)"
        }
    }

    @MainActor
    private func pollRelayInbox() async {
        guard !relayOperationRunning, let config = WatchRelayConfigurationStore().load() else { return }
        relayOperationRunning = true
        defer { relayOperationRunning = false }
        do {
            let client = WatchRelayClient()
            let items = try await client.inbox(config)
            for item in items where item.senderDeviceID == config.remoteDeviceID {
                let plain = try pairing.decryptRelay(item.ciphertext, pairID: config.pairID,
                    senderDeviceID: item.senderDeviceID, recipientDeviceID: config.localDeviceID,
                    logicalMessageID: item.logicalMessageID, createdAtMs: item.createdAtMs,
                    expiresAtMs: item.expiresAtMs)
                handlePlain(plain)
                try await client.acknowledge(config, item: item, applied: true)
            }
            relayStatus = "relay inbox 확인됨 · \(items.count)개"
        } catch {
            relayStatus = "relay inbox 보류 · \(error.localizedDescription)"
        }
    }

    @MainActor
    private func flushRelayOutbox() async {
        guard !relayOperationRunning, let config = WatchRelayConfigurationStore().load(),
              let peer = pairing.trustedPeerIdentity,
              let item = durableOutbox.due(peerIdentity: peer) else { return }
        relayOperationRunning = true
        defer { relayOperationRunning = false }
        do {
            let client = WatchRelayClient()
            let response = try await client.enqueue(config, message: item.message, pairing: pairing)
            guard response["persisted"] as? Bool == true else { throw WatchRelayError.invalidResponse }
            durableOutbox.markAttempt(item)
            updateDelivery(item.id, stage: .transportDispatched, detail: "relay durable persistence accepted; app receipt pending")
            relayStatus = "relay에 암호화 메시지 보관됨 · 워치 수신 확인 대기"
            refreshOutboxMetrics()
        } catch {
            relayStatus = "relay 전송 보류 · \(error.localizedDescription)"
        }
    }

    @MainActor
    func prepareForBackgroundBluetoothAlert() async {
        if central == nil { start() }
    }

    func setAppVisible(_ visible: Bool) {
        appVisible = visible
        if visible { Task { await pollRelayInbox() } }
    }

    func requestNotificationPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { [weak self] granted, error in
            DispatchQueue.main.async {
                if let error { self?.notificationPermissionStatus = "워치 알림 권한 오류: \(error.localizedDescription)" }
                else {
                    self?.notificationPermissionStatus = granted ? "WatchLink 알림 허용됨" : "알림은 워치 앱 안에서만 확인 가능"
                    if granted { self?.registerForRemoteNotifications() }
                }
            }
        }
    }

    @MainActor
    func registerForRemoteNotifications() {
        guard WatchRelayConfigurationStore().load() != nil else {
            apnsStatus = "알림 허용됨 · relay 설정 저장 후 APNs token을 서버에 등록합니다"
            return
        }
        apnsStatus = "Apple APNs token 요청 중…"
        WKApplication.shared().registerForRemoteNotifications()
    }

    @MainActor
    func registerAPNsDeviceToken(_ deviceToken: Data) async {
        guard let config = WatchRelayConfigurationStore().load() else {
            apnsStatus = "Apple token 수신됨 · relay 설정이 없어 등록하지 않았습니다"
            return
        }
        guard !deviceToken.isEmpty else { apnsStatus = "Apple APNs token이 비어 있습니다"; return }
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        #if DEBUG
        let environment = "sandbox"
        #else
        let environment = "production"
        #endif
        let topic = Bundle.main.bundleIdentifier ?? "dev.watchlink.watch"
        do {
            try await WatchRelayClient().registerPushToken(config, token: token, topic: topic, environment: environment)
            apnsStatus = "Watch APNs token을 relay에 등록했습니다 · \(environment) · token 미보관"
        } catch {
            apnsStatus = "APNs token 서버 등록 실패 · \(error.localizedDescription)"
        }
    }

    private func refreshNotificationPermission() {
        UNUserNotificationCenter.current().getNotificationSettings { [weak self] settings in
            DispatchQueue.main.async {
                switch settings.authorizationStatus {
                case .authorized, .provisional:
                    self?.notificationPermissionStatus = "WatchLink 알림 허용됨"
                    Task { @MainActor [weak self] in self?.registerForRemoteNotifications() }
                case .denied: self?.notificationPermissionStatus = "알림 권한이 꺼져 있습니다"
                default: self?.notificationPermissionStatus = "워치 알림 허용 전"
                }
            }
        }
    }

    private func alertForIncomingNotification(_ item: MirroredNotification) {
        let defaults = UserDefaults.standard
        let timestampKey = "watchLink.notified.\(item.id)"
        let postedAt = item.postedAt.timeIntervalSince1970
        guard postedAt > defaults.double(forKey: timestampKey) else { return }
        defaults.set(postedAt, forKey: timestampKey)
        if Date().timeIntervalSince1970 - defaults.double(forKey: "watchLink.lastRemoteAlertAt") < 60 { return }
        if appVisible {
            WKInterfaceDevice.current().play(.notification)
            return
        }
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
            let content = UNMutableNotificationContent()
            content.title = item.title.isEmpty ? "Galaxy 알림" : item.title
            content.body = item.body.isEmpty ? item.package : item.body
            content.sound = .default
            let request = UNNotificationRequest(
                identifier: "watchlink.\(item.id)",
                content: content,
                trigger: UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false))
            UNUserNotificationCenter.current().add(request)
        }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        let messageID = notification.request.content.userInfo["watchlink_message_id"] as? String
        if let messageID, !messageID.isEmpty {
            UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: "watchLink.lastRemoteAlertAt")
            Task { await pollRelayInbox() }
            completionHandler([.banner, .sound])
        } else {
            completionHandler([.banner, .sound])
        }
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        if response.notification.request.content.userInfo["watchlink_message_id"] as? String != nil {
            UserDefaults.standard.set(Date().timeIntervalSince1970, forKey: "watchLink.lastRemoteAlertAt")
            Task { await pollRelayInbox() }
        }
        completionHandler()
    }

    func centralManager(_ central: CBCentralManager, willRestoreState dict: [String: Any]) {
        guard let restored = dict[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral],
              let peripheral = restored.first else { return }
        self.peripheral = peripheral
        peripheral.delegate = self
        status = "Bluetooth 연결 복원 중"
        transportPhase = peripheral.state == .connected ? .radioConnected : .connecting
        if peripheral.state == .connected {
            peripheral.discoverServices([CBUUID(nsuuid: Wire.service)])
        } else if peripheral.state == .disconnected {
            central.connect(peripheral)
        }
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        switch central.state {
        case .poweredOn:
            if let peripheral = self.peripheral {
                if peripheral.state == .connected {
                    if phoneRX == nil || watchRX == nil {
                        status = "Galaxy 연결됨 · 서비스 확인 중"
                        transportPhase = .radioConnected
                        peripheral.discoverServices([CBUUID(nsuuid: Wire.service)])
                    }
                } else if peripheral.state != .connecting {
                    status = "Galaxy 재연결 중"
                    transportPhase = .connecting
                    central.connect(peripheral)
                }
            } else if let saved = UserDefaults.standard.string(forKey: peripheralIdentifierKey),
                      let identifier = UUID(uuidString: saved),
                      let known = central.retrievePeripherals(withIdentifiers: [identifier]).first {
                self.peripheral = known
                known.delegate = self
                status = "저장된 Galaxy에 재연결 중"
                transportPhase = .connecting
                central.connect(known)
            } else {
                status = "Galaxy 검색 중"
                transportPhase = .scanning
                central.scanForPeripherals(withServices: [CBUUID(nsuuid: Wire.service)])
            }
        case .unauthorized:
            status = "Bluetooth 권한 필요"
            transportPhase = .permissionRequired
        case .unsupported:
            status = "이 Apple Watch는 Bluetooth LE를 지원하지 않음"
            transportPhase = .stopped
        case .poweredOff:
            if HealthSync.connectionLost() { healthStatus = "연결 중단 · 다시 동기화해 주세요" }
            status = "Bluetooth를 켜주세요"
            transportPhase = .radioUnavailable
        case .resetting, .unknown:
            status = "Bluetooth 상태 확인 중"
            transportPhase = .retryWait
        @unknown default:
            status = "Bluetooth 상태를 확인할 수 없음"
            transportPhase = .retryWait
        }
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String : Any], rssi RSSI: NSNumber) {
        guard self.peripheral == nil else { return }
        self.peripheral = peripheral
        peripheral.delegate = self
        central.stopScan()
        status = "Galaxy 연결 중"
        transportPhase = .connecting
        central.connect(peripheral)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        status = "서비스 확인 중"
        transportPhase = .radioConnected
        peripheral.discoverServices([CBUUID(nsuuid: Wire.service)])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        disconnectAndRetry()
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        disconnectAndRetry()
    }

    private func disconnectAndRetry() {
        if HealthSync.connectionLost() { healthStatus = "연결 중단 · 다시 동기화해 주세요" }
        peripheral = nil; phoneRX = nil; watchRX = nil; isPaired = false; sas = nil
        sendQueue.removeAll(); writing = false; transportOutboxMessageID = nil
        pairing = SecurePairing()
        status = "연결 끊김 · 재검색 대기"
        transportPhase = .retryWait
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self] in
            guard let self, self.central?.state == .poweredOn, self.peripheral == nil else { return }
            self.status = "Galaxy 검색 중"
            self.transportPhase = .scanning
            self.central?.scanForPeripherals(withServices: [CBUUID(nsuuid: Wire.service)])
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard error == nil, let service = peripheral.services?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.service) }) else {
            status = "WatchLink 서비스 없음"; transportPhase = .retryWait; return
        }
        transportPhase = .servicesDiscovered
        peripheral.discoverCharacteristics([CBUUID(nsuuid: Wire.phoneRX), CBUUID(nsuuid: Wire.watchRX)], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard error == nil else { status = "특성 확인 실패"; transportPhase = .retryWait; return }
        phoneRX = service.characteristics?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.phoneRX) })
        watchRX = service.characteristics?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.watchRX) })
        guard let watchRX, phoneRX != nil else { status = "연결 특성 없음"; transportPhase = .retryWait; return }
        peripheral.setNotifyValue(true, for: watchRX)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == CBUUID(nsuuid: Wire.watchRX) else { return }
        guard error == nil else {
            status = "알림 구독 실패"
            transportPhase = .retryWait
            return
        }
        if characteristic.uuid == CBUUID(nsuuid: Wire.watchRX) && characteristic.isNotifying {
            status = "앱 인증 대기"
            transportPhase = .sasPending
            sendPlain(pairing.hello())
        } else {
            status = "알림 구독이 꺼져 있습니다"
            transportPhase = .radioConnected
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil, let value = characteristic.value else { return }
        do { if let data = try reassembler.accept(value) { try handle(Wire.decode(data)) } }
        catch { lastResult = "수신 패킷 오류" }
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        writing = false
        if error != nil { sendQueue.removeAll(); transportOutboxMessageID = nil; lastResult = "전송 실패" }
        else {
            pump()
            if sendQueue.isEmpty && !writing {
                if !pairing.peerSupports("app_ack_v1"),
                   let id = transportOutboxMessageID,
                   let peer = pairing.trustedPeerIdentity {
                    _ = durableOutbox.acknowledge(peerIdentity: peer, id: id)
                    updateDelivery(id, stage: .transportDispatched,
                        detail: "ATT writes completed; peer has no app receipt capability")
                    refreshOutboxMetrics()
                } else if let id = transportOutboxMessageID {
                    updateDelivery(id, stage: .transportDispatched, detail: "ATT writes completed")
                }
                transportOutboxMessageID = nil
                flushOutbox()
            }
        }
    }

    private func handle(_ message: [String: Any]) throws {
        guard Wire.valid(message) else { return }
        if message["type"] as? String == "hello" {
            sas = try pairing.receiveHello(message)
            isPaired = pairing.ready
            status = isPaired ? "암호화 연결 확인 중" : "양쪽 코드 확인 필요"
            transportPhase = isPaired ? .authenticated : .sasPending
            if isPaired {
                if let peripheral {
                    UserDefaults.standard.set(peripheral.identifier.uuidString, forKey: peripheralIdentifierKey)
                }
                beginReadinessProbe()
                sendDeviceInfo()
                sendBattery()
                if settingsSyncPending { syncAppSettings() }
                HealthSync.syncIfAutomatic(link: self)
                flushOutbox()
            }
            return
        }
        guard pairing.ready, message["type"] as? String == "secure" else { return }
        handlePlain(try pairing.decrypt(message))
    }

    private func handlePlain(_ plain: [String: Any]) {
        guard Wire.valid(plain) else { return }
        guard let id = plain["id"] as? String,
              let expiration = Wire.expirationMs(plain) else { return }
        switch seenMessageIds.claim(id, expiresAtMs: expiration) {
        case .accepted:
            if pairing.peerSupports("app_ack_v1"), plain["type"] as? String != "ack" {
                _ = sendSecure(Wire.message("ack", ["for": id, "status": "received"]))
            }
        case .duplicate:
            if plain["type"] as? String == "ack" { return }
            guard pairing.peerSupports("app_ack_v1") else { return }
            _ = sendSecure(Wire.message("ack", ["for": id, "status": "duplicate"]))
            return
        case .expired:
            return
        case .full:
            lastResult = "중복 방지 저장 공간이 가득 찼습니다"
            return
        case .persistenceFailure:
            lastResult = "명령 중복 방지 정보를 저장하지 못했습니다"
            return
        }
        lastSeen = Date()
        let payload = plain["payload"] as? [String: Any] ?? [:]
        switch plain["type"] as? String {
        case "relay_config":
            guard let baseURL = payload["baseUrl"] as? String,
                  let pairID = payload["pairId"] as? String,
                  let galaxyID = payload["galaxyDeviceId"] as? String,
                  let watchID = payload["watchDeviceId"] as? String,
                  let watchToken = payload["watchToken"] as? String else {
                relayStatus = "Galaxy에서 받은 relay 설정 필드가 올바르지 않습니다"
                return
            }
            let config = WatchRelayConfiguration(baseURL: baseURL, pairID: pairID,
                localDeviceID: watchID, remoteDeviceID: galaxyID, bearerToken: watchToken)
            guard config.isValid, WatchRelayConfigurationStore().save(config) else {
                relayStatus = "암호화 BLE 설정을 검증하거나 Watch Keychain에 저장하지 못했습니다"
                return
            }
            WatchRelayCiphertextStore.shared.clear()
            relayStatus = "Galaxy의 encrypted BLE 설정을 Watch Keychain에 저장했습니다"
            Task { @MainActor [weak self] in
                await self?.probeRelayServer()
                if self?.notificationPermissionStatus.contains("허용됨") == true {
                    self?.registerForRemoteNotifications()
                }
            }
        case "ack":
            let ackStatus = payload["status"] as? String
            let appAckV1 = pairing.peerSupports("app_ack_v1")
            guard let peer = pairing.trustedPeerIdentity,
                  let messageID = payload["for"] as? String,
                  WatchAppReceiptPolicy.isValid(status: ackStatus, appAckV1: appAckV1) else { return }
            let result = durableOutbox.acknowledge(peerIdentity: peer, id: messageID)
            if result.removed {
                if let config = WatchRelayConfigurationStore().load() {
                    WatchRelayCiphertextStore.shared.remove(config, logicalMessageID: messageID)
                }
                lastPeerAckAt = Date()
                lastPeerAckLatencyMs = result.latencyMs
                updateDelivery(messageID, stage: .peerReceived, detail: payload["status"] as? String ?? "received")
                if WatchTransportReadinessPolicy.shouldMarkReady(
                    pendingProbeID: readinessProbeMessageID,
                    acknowledgedID: messageID,
                    outboxItemRemoved: result.removed,
                    status: ackStatus,
                    appAckV1: appAckV1) {
                    readinessProbeMessageID = nil
                    transportPhase = .ready
                    status = "Galaxy 앱 연결됨"
                }
                refreshOutboxMetrics()
            }
        case "notification_snapshot_begin":
            guard let snapshotID = payload["snapshotId"] as? String,
                  notificationSnapshot.begin(snapshotID) else { return }
        case "notification_snapshot_end":
            guard let snapshotID = payload["snapshotId"] as? String,
                  let staleIDs = notificationSnapshot.finish(snapshotID, existing: Dictionary(
                    notifications.map { ($0.id, $0.postedAt) }, uniquingKeysWith: max)) else { return }
            notifications.removeAll { staleIDs.contains($0.id) }
            staleIDs.forEach(removeMirroredNotification)
        case "notification":
            guard let key = payload["key"] as? String else { return }
            let item = MirroredNotification(id: key,
                package: payload["package"] as? String ?? "",
                appLabel: String((payload["appLabel"] as? String ?? payload["package"] as? String ?? "알림 앱").prefix(80)),
                groupKey: String((payload["groupKey"] as? String ?? "").prefix(160)),
                title: payload["title"] as? String ?? "",
                body: payload["body"] as? String ?? "",
                canReply: payload["canReply"] as? Bool ?? false,
                canMarkRead: payload["canMarkRead"] as? Bool ?? false,
                postedAt: Date(timeIntervalSince1970: Double(payload["postedAt"] as? Int ?? 0) / 1000),
                imageData: (payload["imageJpeg"] as? String).flatMap { Data(base64Encoded: $0) })
            let incomingSnapshotID = payload["snapshotId"] as? String
            if !notificationSnapshot.observe(key: key, snapshotID: incomingSnapshotID) {
                alertForIncomingNotification(item)
            }
            notifications.removeAll { $0.id == key }
            notifications.insert(item, at: 0)
            if notifications.count > 100 { notifications.removeLast() }
        case "notification_remove":
            if let key = payload["key"] as? String {
                removeMirroredNotification(key)
            }
        case "watch_face_import_begin":
            guard pairing.peerSupports("watch_face_import_v1") else {
                respondToFaceTransfer(messageID: id, status: "unsupported_peer")
                return
            }
            receiveWatchFaceBegin(payload, messageID: id)
        case "watch_face_import_chunk":
            receiveWatchFaceChunk(payload, messageID: id)
        case "watch_face_import_finish":
            finishWatchFaceTransfer(payload, messageID: id)
        case "watch_face_import_cancel":
            cancelWatchFaceTransfer(payload, messageID: id)
        case "call_state":
            let endpoints = (payload["endpoints"] as? [[String: Any]] ?? []).prefix(8).compactMap { item -> MirroredAudioEndpoint? in
                guard let id = item["id"] as? String, !id.isEmpty else { return nil }
                return MirroredAudioEndpoint(
                    id: String(id.prefix(128)),
                    label: String((item["label"] as? String ?? "오디오").prefix(60)),
                    type: String((item["type"] as? String ?? "").prefix(24)),
                    current: item["current"] as? Bool ?? false)
            }
            let call = MirroredCall(id: payload["callId"] as? String ?? "",
                state: payload["state"] as? String ?? "UNKNOWN",
                name: payload["name"] as? String ?? "",
                maskedNumber: payload["maskedNumber"] as? String ?? "",
                audioRoute: payload["audioRoute"] as? String ?? "Galaxy 오디오",
                endpoints: endpoints)
            currentCall = call.state == "DISCONNECTED" ? nil : call
        case "call_history_snapshot":
            let values = (payload["calls"] as? [[String: Any]] ?? []).prefix(10)
            recentCalls = values.compactMap { item in
                guard let number = item["number"] as? String,
                      let dateMs = (item["dateMs"] as? NSNumber)?.doubleValue,
                      !number.isEmpty else { return nil }
                return MirroredRecentCall(
                    id: String((item["id"] as? String ?? UUID().uuidString).prefix(64)),
                    name: String((item["name"] as? String ?? "").prefix(80)),
                    number: String(number.prefix(40)),
                    type: String((item["type"] as? String ?? "통화").prefix(16)),
                    date: Date(timeIntervalSince1970: dateMs / 1000),
                    durationSeconds: min(86_400, max(0, (item["durationSeconds"] as? NSNumber)?.intValue ?? 0)))
            }
            sendSecure(Wire.message("result", ["for": id, "status": "call_history_received", "count": recentCalls.count]))
        case "calendar_snapshot":
            let values = (payload["events"] as? [[String: Any]] ?? []).prefix(8)
            calendarEvents = values.compactMap { item in
                guard let title = item["title"] as? String,
                      let start = (item["startMs"] as? NSNumber)?.doubleValue,
                      let end = (item["endMs"] as? NSNumber)?.doubleValue,
                      end >= start else { return nil }
                return WatchCalendarEvent(
                    id: item["id"] as? String ?? UUID().uuidString,
                    title: String(title.prefix(100)),
                    start: Date(timeIntervalSince1970: start / 1000),
                    end: Date(timeIntervalSince1970: end / 1000))
            }
            calendarStatus = calendarEvents.isEmpty ? "다음 7일 일정이 없습니다" : "\(calendarEvents.count)개 일정 · Galaxy에서 동기화됨"
            sendSecure(Wire.message("result", ["for": id, "status": "calendar_received", "count": calendarEvents.count]))
        case "weather_snapshot":
            guard let location = payload["location"] as? String,
                  let temperature = (payload["temperatureC"] as? NSNumber)?.doubleValue else {
                sendSecure(Wire.message("result", ["for": id, "status": "weather_invalid"]))
                return
            }
            currentWeather = WatchWeatherSnapshot(
                location: String(location.prefix(80)),
                temperatureC: temperature,
                feelsLikeC: (payload["feelsLikeC"] as? NSNumber)?.doubleValue ?? temperature,
                humidityPercent: min(100, max(0, (payload["humidityPercent"] as? NSNumber)?.intValue ?? 0)),
                precipitationMm: max(0, (payload["precipitationMm"] as? NSNumber)?.doubleValue ?? 0),
                condition: String((payload["condition"] as? String ?? "날씨").prefix(40)),
                windKmh: max(0, (payload["windKmh"] as? NSNumber)?.doubleValue ?? 0),
                localTime: String((payload["localTime"] as? String ?? "").prefix(40)),
                source: String((payload["source"] as? String ?? "").prefix(40)))
            weatherStatus = "마지막 공유 · \(currentWeather?.localTime ?? "")"
            sendSecure(Wire.message("result", ["for": id, "status": "weather_received"]))
        case "contacts_snapshot":
            let values = (payload["contacts"] as? [[String: Any]] ?? []).prefix(20)
            sharedContacts = values.compactMap { item in
                guard let name = item["name"] as? String,
                      let number = item["number"] as? String,
                      !name.isEmpty, !number.isEmpty else { return nil }
                return WatchSharedContact(
                    id: String((item["id"] as? String ?? UUID().uuidString).prefix(64)),
                    name: String(name.prefix(80)),
                    number: String(number.prefix(40)))
            }
            contactsStatus = "\(sharedContacts.count)명 · Galaxy에서 동기화됨"
            sendSecure(Wire.message("result", ["for": id, "status": "contacts_received", "count": sharedContacts.count]))
        case "phone_battery":
            guard let level = payload["level"] as? Int, (0...100).contains(level),
                  let charging = payload["charging"] as? Bool else { return }
            let full = payload["full"] as? Bool ?? (charging && level >= 99)
            galaxyBatteryPercent = level
            galaxyCharging = charging
            galaxyFull = full
            if let observedAt = (payload["observedAt"] as? NSNumber)?.doubleValue,
               observedAt > 0, observedAt < 4_102_444_800_000 {
                galaxyBatteryUpdatedAt = Date(timeIntervalSince1970: observedAt / 1000)
            } else {
                galaxyBatteryUpdatedAt = Date()
            }
            updateGalaxyBatteryAlert(level: level, charging: charging, full: full)
        case "result":
            let result = payload["status"] as? String ?? ""
            lastResult = result
            if let messageID = payload["for"] as? String {
                updateDelivery(messageID, stage: .remoteResult, detail: result)
            }
            if result.hasPrefix("camera_") { cameraStatus = cameraResultLabel(result) }
            if let media = payload["media"] as? [String: Any] {
                let title = (media["title"] as? String).flatMap { $0.isEmpty ? nil : $0 }
                    ?? (media["status"] as? String ?? "재생 중인 미디어 없음")
                mediaTitle = String(title.prefix(120))
                mediaArtist = String((media["artist"] as? String ?? "").prefix(120))
                mediaAlbum = String((media["album"] as? String ?? "").prefix(120))
                mediaIsPlaying = media["isPlaying"] as? Bool ?? false
                mediaVolumePercent = min(100, max(0, media["volumePercent"] as? Int ?? 0))
                mediaArtworkData = (media["artworkJpeg"] as? String).flatMap { Data(base64Encoded: $0) }
            }
        case "find_watch":
            WKInterfaceDevice.current().play(.notification)
            sendSecure(Wire.message("result", ["for": id, "status": "워치 햅틱 재생 요청됨"]))
        case "settings_patch":
            if let values = payload["values"] as? [String: Any] {
                let revision = payload["revision"] as? Int ?? 0
                let origin = payload["origin"] as? String ?? "galaxy"
                let lastRevision = UserDefaults.standard.integer(forKey: "watchLink.settingsRevision.galaxy")
                guard SettingsRevisionPolicy.accepts(origin: origin, expectedOrigin: "galaxy",
                                                      revision: revision, lastAccepted: lastRevision,
                                                      now: Int(Date().timeIntervalSince1970 * 1000)) else {
                    sendSecure(Wire.message("settings_result", ["for": id, "revision": revision, "status": "stale"]))
                    return
                }
                if settingsSyncPending {
                    syncAppSettings()
                    sendSecure(Wire.message("settings_result", ["for": id, "revision": revision, "status": "local_pending"]))
                    return
                }
                var applied = false
                if let hidden = values["hideNotificationContent"] as? Bool {
                    hideNotificationContent = hidden
                    UserDefaults.standard.set(hidden, forKey: "hideNotificationContent")
                    settingsSyncPending = false
                    UserDefaults.standard.set(false, forKey: "hideNotificationContentPending")
                    applied = true
                }
                if let templates = values["replyTemplates"] as? [String] {
                    replyTemplates = Self.normalizedReplyTemplates(templates)
                    UserDefaults.standard.set(replyTemplates, forKey: "replyTemplates")
                    applied = true
                }
                if applied {
                UserDefaults.standard.set(revision, forKey: "watchLink.settingsRevision.galaxy")
                settingsStatus = "Galaxy 설정 적용됨"
                sendSecure(Wire.message("settings_result", [
                    "for": id,
                    "revision": payload["revision"] as? Int ?? 0,
                    "status": "applied"
                ]))
                } else {
                    sendSecure(Wire.message("settings_result", ["for": id, "status": "unsupported"]))
                }
            } else {
                sendSecure(Wire.message("settings_result", ["for": id, "status": "unsupported"]))
            }
        case "settings_result":
            let result = payload["status"] as? String ?? "unknown"
            if let messageID = payload["for"] as? String {
                updateDelivery(messageID, stage: .remoteResult, detail: "settings:\(result)")
            }
            settingsStatus = result == "applied" ? "Galaxy에 적용 완료" : "설정 결과: \(result)"
            if result == "applied" {
                settingsSyncPending = false
                UserDefaults.standard.set(false, forKey: "hideNotificationContentPending")
            }
        case "health_ack":
            if let messageID = payload["for"] as? String {
                updateDelivery(messageID, stage: .remoteResult,
                    detail: payload["status"] as? String ?? "health result")
            }
            HealthSync.acknowledge(payload, link: self)
        case "unpair":
            if let peer = pairing.trustedPeerIdentity { durableOutbox.clearPeer(peer) }
            pairing.resetTrust(); refreshOutboxMetrics(); isPaired = false; status = "WatchLink 연결 해제"
        case "ping":
            if !pairing.peerSupports("app_ack_v1") { sendSecure(Wire.message("ack", ["for": id])) }
        default: break
        }
    }

    private var watchFaceTransferDirectory: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("WatchLinkFaceImports", isDirectory: true)
    }

    private func cleanupIncompleteWatchFaceTransfers() {
        incomingWatchFaceTransfer?.handle.closeFile()
        incomingWatchFaceTransfer = nil
        try? FileManager.default.createDirectory(at: watchFaceTransferDirectory,
                                                  withIntermediateDirectories: true)
        for url in (try? FileManager.default.contentsOfDirectory(at: watchFaceTransferDirectory,
                                                                  includingPropertiesForKeys: nil)) ?? [] {
            if pendingWatchFaceURL != url { try? FileManager.default.removeItem(at: url) }
        }
    }

    private func respondToFaceTransfer(messageID: String, status: String) {
        _ = sendSecure(Wire.message("result", ["for": messageID, "status": status], ttlMs: 120_000))
    }

    private func receiveWatchFaceBegin(_ payload: [String: Any], messageID: String) {
        guard let transferID = payload["transferId"] as? String,
              transferID.range(of: #"^[A-Za-z0-9-]{1,64}$"#, options: .regularExpression) != nil,
              let fileName = payload["fileName"] as? String,
              fileName.utf8.count <= 160,
              fileName.lowercased().hasSuffix(".watchface"),
              let totalBytes = payload["totalBytes"] as? Int, (1...10_000_000).contains(totalBytes),
              let totalChunks = payload["totalChunks"] as? Int,
              totalChunks == (totalBytes + 2_999) / 3_000,
              let expectedHash = payload["sha256"] as? String,
              expectedHash.range(of: #"^[0-9a-fA-F]{64}$"#, options: .regularExpression) != nil,
              incomingWatchFaceTransfer == nil else {
            respondToFaceTransfer(messageID: messageID, status: "invalid_or_busy")
            return
        }
        do {
            try FileManager.default.createDirectory(at: watchFaceTransferDirectory,
                                                      withIntermediateDirectories: true)
            let fileURL = watchFaceTransferDirectory.appendingPathComponent("\(UUID().uuidString).watchface")
            guard FileManager.default.createFile(atPath: fileURL.path, contents: nil,
                                                  attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication]) else {
                respondToFaceTransfer(messageID: messageID, status: "storage_error")
                return
            }
            let handle = try FileHandle(forWritingTo: fileURL)
            incomingWatchFaceTransfer = IncomingWatchFaceTransfer(
                id: transferID, fileName: String(fileName.prefix(160)), totalBytes: totalBytes,
                totalChunks: totalChunks, sha256: expectedHash.lowercased(), fileURL: fileURL, handle: handle)
            watchFaceImportStatus = "페이스 파일을 암호화된 BLE로 받는 중입니다."
            respondToFaceTransfer(messageID: messageID, status: "begin_accepted")
        } catch {
            respondToFaceTransfer(messageID: messageID, status: "storage_error")
        }
    }

    private func receiveWatchFaceChunk(_ payload: [String: Any], messageID: String) {
        guard var transfer = incomingWatchFaceTransfer,
              payload["transferId"] as? String == transfer.id,
              let index = payload["index"] as? Int, index == transfer.receivedChunks,
              let encoded = payload["data"] as? String,
              let bytes = Data(base64Encoded: encoded), !bytes.isEmpty, bytes.count <= 3_000,
              transfer.receivedBytes + bytes.count <= transfer.totalBytes else {
            respondToFaceTransfer(messageID: messageID, status: "invalid_chunk")
            return
        }
        let expectedSize = min(3_000, transfer.totalBytes - transfer.receivedBytes)
        guard bytes.count == expectedSize else {
            respondToFaceTransfer(messageID: messageID, status: "invalid_chunk_size")
            return
        }
        do {
            try transfer.handle.write(contentsOf: bytes)
            transfer.receivedBytes += bytes.count
            transfer.receivedChunks += 1
            incomingWatchFaceTransfer = transfer
            respondToFaceTransfer(messageID: messageID, status: "chunk_\(index)_accepted")
        } catch {
            cancelIncomingWatchFaceTransfer()
            respondToFaceTransfer(messageID: messageID, status: "storage_error")
        }
    }

    private func finishWatchFaceTransfer(_ payload: [String: Any], messageID: String) {
        guard let transferID = payload["transferId"] as? String,
              let transfer = incomingWatchFaceTransfer, transfer.id == transferID,
              transfer.receivedBytes == transfer.totalBytes,
              transfer.receivedChunks == transfer.totalChunks else {
            respondToFaceTransfer(messageID: messageID, status: "incomplete_transfer")
            return
        }
        do {
            try transfer.handle.synchronize()
            transfer.handle.closeFile()
            incomingWatchFaceTransfer = nil
            let data = try Data(contentsOf: transfer.fileURL, options: .mappedIfSafe)
            let digest = SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
            guard digest == transfer.sha256 else {
                try? FileManager.default.removeItem(at: transfer.fileURL)
                respondToFaceTransfer(messageID: messageID, status: "hash_mismatch")
                return
            }
            pendingWatchFaceURL = transfer.fileURL
            pendingWatchFaceTransferID = transfer.id
            pendingWatchFaceFinishMessageID = messageID
            pendingWatchFaceName = transfer.fileName
            watchFaceImportStatus = "워치에서 확인을 누르면 Apple 페이스 라이브러리로 가져옵니다."
            respondToFaceTransfer(messageID: messageID, status: "pending_user_confirmation")
        } catch {
            try? FileManager.default.removeItem(at: transfer.fileURL)
            respondToFaceTransfer(messageID: messageID, status: "file_verification_failed")
        }
    }

    private func cancelWatchFaceTransfer(_ payload: [String: Any], messageID: String) {
        guard let transferID = payload["transferId"] as? String else {
            respondToFaceTransfer(messageID: messageID, status: "invalid_transfer_id")
            return
        }
        var cancelled = false
        if incomingWatchFaceTransfer?.id == transferID {
            cancelIncomingWatchFaceTransfer()
            cancelled = true
        }
        if pendingWatchFaceTransferID == transferID, isWatchFaceImporting {
            respondToFaceTransfer(messageID: messageID, status: "import_in_progress")
            return
        }
        if pendingWatchFaceTransferID == transferID, let url = pendingWatchFaceURL, pendingWatchFaceName != nil {
            try? FileManager.default.removeItem(at: url)
            pendingWatchFaceURL = nil
            pendingWatchFaceTransferID = nil
            pendingWatchFaceName = nil
            pendingWatchFaceFinishMessageID = nil
            cancelled = true
        }
        guard cancelled else {
            respondToFaceTransfer(messageID: messageID, status: "unknown_transfer")
            return
        }
        watchFaceImportStatus = "가져오기를 취소했습니다."
        respondToFaceTransfer(messageID: messageID, status: "cancelled")
    }

    private func cancelIncomingWatchFaceTransfer() {
        guard let transfer = incomingWatchFaceTransfer else { return }
        transfer.handle.closeFile()
        try? FileManager.default.removeItem(at: transfer.fileURL)
        incomingWatchFaceTransfer = nil
    }

    func acceptWatchFaceImport() {
        guard let fileURL = pendingWatchFaceURL, !isWatchFaceImporting else { return }
        guard #available(watchOS 7.0, *) else {
            watchFaceImportStatus = "이 기능에는 watchOS 7 이상이 필요합니다."
            return
        }
        isWatchFaceImporting = true
        watchFaceImportStatus = "Apple 페이스 라이브러리 가져오기 요청 중입니다."
        CLKWatchFaceLibrary().addWatchFace(at: fileURL) { [weak self] error in
            DispatchQueue.main.async {
                guard let self else { return }
                self.isWatchFaceImporting = false
                if let error {
                    self.watchFaceImportStatus = "Apple이 가져오기를 완료하지 않았습니다: \(error.localizedDescription)"
                    if let id = self.pendingWatchFaceFinishMessageID {
                        self.respondToFaceTransfer(messageID: id, status: "apple_import_failed")
                    }
                } else {
                    self.watchFaceImportStatus = "Apple 페이스 라이브러리에서 가져오기를 완료했습니다. 활성 페이스 변경은 별도입니다."
                    if let id = self.pendingWatchFaceFinishMessageID {
                        self.respondToFaceTransfer(messageID: id, status: "apple_import_completed")
                    }
                }
                if let fileURL = self.pendingWatchFaceURL { try? FileManager.default.removeItem(at: fileURL) }
                self.pendingWatchFaceURL = nil
                self.pendingWatchFaceTransferID = nil
                self.pendingWatchFaceName = nil
                self.pendingWatchFaceFinishMessageID = nil
            }
        }
    }

    func cancelWatchFaceImport() {
        guard !isWatchFaceImporting else { return }
        if let fileURL = pendingWatchFaceURL { try? FileManager.default.removeItem(at: fileURL) }
        pendingWatchFaceURL = nil
        pendingWatchFaceTransferID = nil
        pendingWatchFaceName = nil
        pendingWatchFaceFinishMessageID = nil
        watchFaceImportStatus = "워치에서 페이스 가져오기를 취소했습니다."
    }

    private func removeMirroredNotification(_ key: String) {
        notifications.removeAll { $0.id == key }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["watchlink.\(key)"])
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: ["watchlink.\(key)"])
        UserDefaults.standard.removeObject(forKey: "watchLink.notified.\(key)")
    }

    func confirmPairing() {
        pairing.confirm()
        guard pairing.ready else { return }
        if let peripheral { UserDefaults.standard.set(peripheral.identifier.uuidString, forKey: peripheralIdentifierKey) }
        sas = nil; isPaired = true; status = "암호화 연결 확인 중"
        beginReadinessProbe()
        sendDeviceInfo()
        sendBattery()
        if settingsSyncPending { syncAppSettings() }
    }

    func unpair() {
        if let peer = pairing.trustedPeerIdentity { durableOutbox.clearPeer(peer) }
        WatchRelayCiphertextStore.shared.clear()
        pairing.resetTrust()
        refreshOutboxMetrics()
        UserDefaults.standard.removeObject(forKey: peripheralIdentifierKey)
        isPaired = false
        status = "이 워치의 연결 정보 삭제됨"
        transportPhase = .stopped
        readinessProbeMessageID = nil
        peripheral.map { central?.cancelPeripheralConnection($0) }
    }

    private func beginReadinessProbe() {
        guard pairing.ready else { return }
        let probe = Wire.message("ping")
        readinessProbeMessageID = probe["id"] as? String
        transportPhase = .authenticated
        status = "암호화 연결 확인 중"
        if !sendSecure(probe) { readinessProbeMessageID = nil }
    }

    func sendBattery() {
        let level = WKInterfaceDevice.current().batteryLevel
        guard level >= 0 else { batteryPercent = nil; return }
        let percent = Int((level * 100).rounded())
        batteryPercent = percent
        batteryCharging = WKInterfaceDevice.current().batteryState == .charging
        guard canRouteToGalaxy else { return }
        sendSecure(Wire.message("battery", ["level": percent,
                                               "charging": batteryCharging]))
    }

    private func sendDeviceInfo() {
        guard canRouteToGalaxy else { return }
        let device = WKInterfaceDevice.current()
        let bounds = device.screenBounds
        sendSecure(Wire.message("device_info", [
            "name": String(device.name.prefix(80)),
            "model": String(device.model.prefix(80)),
            "localizedModel": String(device.localizedModel.prefix(80)),
            "systemName": String(device.systemName.prefix(40)),
            "systemVersion": String(device.systemVersion.prefix(40)),
            "screenWidthPoints": Double(bounds.width),
            "screenHeightPoints": Double(bounds.height),
            "screenScale": Double(device.screenScale),
        ], ttlMs: 86_400_000))
    }

    private func refreshBattery() { sendBattery() }

    private func updateGalaxyBatteryAlert(level: Int, charging: Bool, full: Bool) {
        if charging || level >= 22 {
            UserDefaults.standard.set(false, forKey: galaxyBatteryAlertKey)
            UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["watchlink-galaxy-battery-low"])
        } else if level <= 15, !UserDefaults.standard.bool(forKey: galaxyBatteryAlertKey) {
            scheduleGalaxyBatteryNotice(
                identifier: "watchlink-galaxy-battery-low",
                title: "Galaxy 배터리 부족",
                body: "Galaxy 배터리가 \(level)%입니다. 충전 상태를 확인하세요.",
                key: galaxyBatteryAlertKey
            )
        }
        if !full && level < 95 {
            UserDefaults.standard.set(false, forKey: galaxyBatteryFullAlertKey)
        }
        guard full, !UserDefaults.standard.bool(forKey: galaxyBatteryFullAlertKey) else { return }
        scheduleGalaxyBatteryNotice(
            identifier: "watchlink-galaxy-battery-full",
            title: "Galaxy 충전 완료",
            body: "Galaxy 배터리가 완전히 충전되었습니다.",
            key: galaxyBatteryFullAlertKey
        )
    }

    private func scheduleGalaxyBatteryNotice(identifier: String, title: String, body: String, key: String) {
        UNUserNotificationCenter.current().getNotificationSettings { settings in
            guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
            let content = UNMutableNotificationContent()
            content.title = title
            content.body = body
            content.sound = .default
            let request = UNNotificationRequest(
                identifier: identifier,
                content: content,
                trigger: nil
            )
            UNUserNotificationCenter.current().add(request) { error in
                guard error == nil else { return }
                UserDefaults.standard.set(true, forKey: key)
            }
        }
    }

    func reply(to key: String, text: String) {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        sendSecure(Wire.message("reply", ["key": key, "text": String(text.prefix(1000))], ttlMs: 30_000))
    }
    func snooze(_ key: String, minutes: Int) {
        sendSecure(Wire.message("snooze", ["key": key, "durationMs": minutes * 60_000], ttlMs: 30_000))
    }
    func dismissNotification(_ key: String) {
        guard !key.isEmpty else { return }
        sendSecure(Wire.message("notification_dismiss", ["key": key], ttlMs: 30_000))
    }
    func markNotificationRead(_ key: String) {
        guard !key.isEmpty else { return }
        guard pairing.peerSupports("notification_mark_read_v1") else {
            lastResult = "상대 앱이 읽음 처리 요청을 지원하지 않습니다"
            return
        }
        sendSecure(Wire.message("notification_mark_read", ["key": key], ttlMs: 30_000))
    }
    func refreshNotifications() {
        guard canRouteToGalaxy else { return }
        sendSecure(Wire.message("notification_refresh", ttlMs: 30_000))
    }
    func sendWorkoutLive(action: String, activity: String, heartRateBpm: Int?, timestamp: Date) {
        guard canRouteToGalaxy,
              ["start", "sample", "pause", "resume", "end"].contains(action),
              WatchLinkWorkoutKind(rawValue: activity) != nil else { return }
        let timestampMs = Int64(timestamp.timeIntervalSince1970 * 1000)
        guard WorkoutLiveSamplePolicy.accepts(activity: activity, heartRateBpm: heartRateBpm,
                                              timestampMs: timestampMs, nowMs: Int64(Date().timeIntervalSince1970 * 1000)) else { return }
        var payload: [String: Any] = ["action": action, "activity": activity, "sampleAtMs": timestampMs]
        if let heartRateBpm { payload["heartRateBpm"] = heartRateBpm }
        sendSecure(Wire.message("workout_live", payload, ttlMs: 30_000))
    }
    func callCommand(_ action: String) {
        guard let call = currentCall else { return }
        sendSecure(Wire.message("call_command", ["callId": call.id, "action": action], ttlMs: 10_000))
    }
    func setCallAudioRoute(_ endpoint: MirroredAudioEndpoint) {
        guard currentCall != nil else { return }
        sendSecure(Wire.message("call_command", [
            "action": "audio_route",
            "endpointId": endpoint.id
        ], ttlMs: 10_000))
    }
    func requestDial(_ number: String) {
        let value = String(number.prefix(32)).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty, canRouteToGalaxy else { return }
        sendSecure(Wire.message("call_command", ["action": "dial", "number": value], ttlMs: 10_000))
    }
    func requestMessage(to number: String, name: String, text: String) {
        let body = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard canRouteToGalaxy, !body.isEmpty, body.count <= 1000 else { return }
        sendSecure(Wire.message("message_compose", [
            "number": String(number.prefix(40)),
            "name": String(name.prefix(80)),
            "text": body,
        ], ttlMs: 30_000))
    }
    func findPhone() { sendSecure(Wire.message("find_phone", ttlMs: 10_000)) }
    func requestGalaxyTimer(seconds: Int) -> Bool {
        guard canRouteToGalaxy, seconds > 0, seconds <= 86_400 else { return false }
        return sendSecure(Wire.message("timer_request", ["seconds": seconds], ttlMs: 30_000))
    }
    func requestCameraShutter(delaySeconds: Int = 0) {
        guard canRouteToGalaxy else { return }
        cameraStatus = delaySeconds == 0 ? "Galaxy에 셔터 요청 전송 중" : "Galaxy에 \(delaySeconds)초 촬영 요청 전송 중"
        sendSecure(Wire.message("camera_command", ["action": "shutter", "delaySeconds": delaySeconds], ttlMs: 15_000))
    }
    func requestCameraLens(front: Bool) {
        guard canRouteToGalaxy else { return }
        cameraStatus = front ? "Galaxy 전면 렌즈 요청 중" : "Galaxy 후면 렌즈 요청 중"
        sendSecure(Wire.message("camera_command", ["action": front ? "lens_front" : "lens_back"], ttlMs: 10_000))
    }
    func music(_ action: String) {
        sendSecure(Wire.message("music_command", ["action": action], ttlMs: 10_000))
    }
    func sendHealthMessage(_ message: [String: Any]) -> Bool { sendSecure(message) }
    func setHideNotificationContent(_ hidden: Bool) {
        hideNotificationContent = hidden
        settingsStatus = canRouteToGalaxy ? "Galaxy에 적용 요청 중" : "워치에 저장됨 · Galaxy 연결 시 다시 적용"
        UserDefaults.standard.set(hidden, forKey: "hideNotificationContent")
        settingsSyncPending = true
        UserDefaults.standard.set(true, forKey: "hideNotificationContentPending")
        if canRouteToGalaxy { syncAppSettings() }
    }
    private func syncAppSettings() {
        guard canRouteToGalaxy else { return }
        settingsStatus = "Galaxy에 개인정보 설정 적용 요청 중"
        let revision = nextSettingsRevision()
        sendSecure(Wire.message("settings_patch", [
            "origin": "watch",
            "revision": revision,
            "values": [
                "hideNotificationContent": hideNotificationContent,
                "replyTemplates": replyTemplates
            ]
        ], ttlMs: 30_000))
    }

    private func nextSettingsRevision() -> Int {
        let key = "watchLink.settingsRevision.watch"
        let revision = SettingsRevisionPolicy.next(
            previous: UserDefaults.standard.integer(forKey: key),
            now: Int(Date().timeIntervalSince1970 * 1000))
        UserDefaults.standard.set(revision, forKey: key)
        return revision
    }

    private static func normalizedReplyTemplates(_ values: [String]) -> [String] {
        let cleaned = values.map { String($0.trimmingCharacters(in: .whitespacesAndNewlines).prefix(24)) }
            .filter { !$0.isEmpty }
        let unique = Array(NSOrderedSet(array: cleaned)) as? [String] ?? []
        return Array(unique.prefix(3)).isEmpty ? defaultReplyTemplates : Array(unique.prefix(3))
    }

    @discardableResult
    private func sendSecure(_ message: [String: Any]) -> Bool {
        guard let peer = pairing.trustedPeerIdentity,
              durableOutbox.enqueue(message, peerIdentity: peer) else {
            lastResult = "보안 전송함에 저장하지 못했습니다"
            if let id = message["id"] as? String { updateDelivery(id, stage: .rejected, detail: "outbox rejected") }
            return false
        }
        if let id = message["id"] as? String { updateDelivery(id, stage: .queued, detail: nil) }
        refreshOutboxMetrics()
        flushOutbox()
        if !pairing.ready || peripheral == nil || phoneRX == nil {
            lastResult = "보안 전송함에 저장 · 사용 가능한 연결 경로 확인 중"
            Task { await flushRelayOutbox() }
        }
        return true
    }

    private func updateDelivery(_ id: String, stage: WatchDeliveryStage, detail: String?) {
        guard !id.isEmpty else { return }
        lastDeliveryMessageID = id
        lastDeliveryStage = stage
        lastDeliveryDetail = detail
    }

    private func refreshOutboxMetrics() {
        let metrics = durableOutbox.metrics()
        outboxCount = metrics.count
        outboxBytes = metrics.bytes
    }

    private func flushOutbox() {
        guard pairing.ready, let peer = pairing.trustedPeerIdentity,
              peripheral != nil, phoneRX != nil, !writing, sendQueue.isEmpty,
              let item = durableOutbox.due(peerIdentity: peer) else {
            if peripheral == nil || phoneRX == nil { Task { await flushRelayOutbox() } }
            return
        }
        do {
            let wrapped = try pairing.encrypt(item.message)
            transportOutboxMessageID = item.id
            guard sendPlain(wrapped) else { transportOutboxMessageID = nil; return }
            durableOutbox.markAttempt(item)
            refreshOutboxMetrics()
        } catch { lastResult = "암호화 전송 보류" }
    }
    @discardableResult
    private func sendPlain(_ message: [String: Any]) -> Bool {
        guard let peripheral, phoneRX != nil else { return false }
        do {
            let size = max(20, min(185, peripheral.maximumWriteValueLength(for: .withResponse)))
            let packets = try Fragmenter(maxPacket: size).split(Wire.encode(message))
            guard sendQueue.count + packets.count <= 1_024 else {
                lastResult = "Bluetooth 전송 대기열 가득 참"
                return false
            }
            sendQueue += packets
            pump()
            return true
        } catch { lastResult = "메시지 크기 오류"; return false }
    }
    private func pump() {
        guard !writing, !sendQueue.isEmpty, let peripheral, let phoneRX else { return }
        writing = true
        peripheral.writeValue(sendQueue.removeFirst(), for: phoneRX, type: .withResponse)
    }
}

private final class WatchProbeRedirectPolicy: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

struct WatchRelayConfiguration {
    let baseURL: String
    let pairID: String
    let localDeviceID: String
    let remoteDeviceID: String
    let bearerToken: String

    var isValid: Bool {
        guard let url = URL(string: baseURL), url.scheme?.lowercased() == "https",
              url.host != nil, url.user == nil, url.password == nil,
              url.query == nil, url.fragment == nil else { return false }
        let pattern = "^[A-Za-z0-9._:-]{1,128}$"
        return pairID.range(of: pattern, options: .regularExpression) != nil &&
            localDeviceID.range(of: pattern, options: .regularExpression) != nil &&
            remoteDeviceID.range(of: pattern, options: .regularExpression) != nil &&
            localDeviceID != remoteDeviceID &&
            bearerToken.range(of: "^[A-Za-z0-9_-]{40,128}$", options: .regularExpression) != nil
    }
}

final class WatchRelayConfigurationStore {
    private let defaults = UserDefaults.standard
    private let service = "WatchLinkRelayCredentialV1"
    private let account = "watch-token"

    func load() -> WatchRelayConfiguration? {
        guard let token = readToken() else { return nil }
        let config = WatchRelayConfiguration(
            baseURL: defaults.string(forKey: "watchLinkRelayBaseURL") ?? "",
            pairID: defaults.string(forKey: "watchLinkRelayPairID") ?? "",
            localDeviceID: defaults.string(forKey: "watchLinkRelayLocalDeviceID") ?? "",
            remoteDeviceID: defaults.string(forKey: "watchLinkRelayRemoteDeviceID") ?? "",
            bearerToken: token)
        return config.isValid ? config : nil
    }

    @discardableResult
    func save(_ config: WatchRelayConfiguration) -> Bool {
        guard config.isValid, let token = config.bearerToken.data(using: .ascii) else { return false }
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: service,
                                    kSecAttrAccount as String: account]
        let attributes: [String: Any] = [kSecValueData as String: token,
                                         kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
        let status = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        let savedToken = status == errSecSuccess || (status == errSecItemNotFound &&
            SecItemAdd(query.merging(attributes) { _, new in new } as CFDictionary, nil) == errSecSuccess)
        guard savedToken else { return false }
        defaults.set(config.baseURL, forKey: "watchLinkRelayBaseURL")
        defaults.set(config.pairID, forKey: "watchLinkRelayPairID")
        defaults.set(config.localDeviceID, forKey: "watchLinkRelayLocalDeviceID")
        defaults.set(config.remoteDeviceID, forKey: "watchLinkRelayRemoteDeviceID")
        return true
    }

    func clear() {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: service,
                                    kSecAttrAccount as String: account]
        SecItemDelete(query as CFDictionary)
        ["watchLinkRelayBaseURL", "watchLinkRelayPairID", "watchLinkRelayLocalDeviceID",
         "watchLinkRelayRemoteDeviceID"].forEach(defaults.removeObject(forKey:))
    }

    private func readToken() -> String? {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: service,
                                    kSecAttrAccount as String: account,
                                    kSecReturnData as String: true,
                                    kSecMatchLimit as String: kSecMatchLimitOne]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data, let token = String(data: data, encoding: .ascii) else { return nil }
        return token
    }
}

/// Reuses an already encrypted envelope across HTTP retries for the same outbox ID.
final class WatchRelayCiphertextStore {
    static let shared = WatchRelayCiphertextStore()
    private let lock = NSLock()
    private let directory: URL

    private init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        directory = base.appendingPathComponent("WatchLink/RelayEnvelopes", isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
    }

    func getOrCreate(_ config: WatchRelayConfiguration, messageID: String, expiresAtMs: Int,
                     create: () throws -> Data) throws -> Data {
        lock.lock(); defer { lock.unlock() }
        pruneExpired()
        let url = fileURL(config, messageID: messageID)
        if FileManager.default.fileExists(atPath: url.path) {
            let record = try Data(contentsOf: url)
            guard record.count >= 8 + 29 else { throw WatchRelayError.invalidResponse }
            let storedExpiry = record.prefix(8).reduce(UInt64(0)) { ($0 << 8) | UInt64($1) }
            guard storedExpiry == UInt64(expiresAtMs) else { throw WatchRelayError.invalidResponse }
            let cached = Data(record.dropFirst(8))
            guard cached.count <= 8_192 else { throw WatchRelayError.invalidResponse }
            return cached
        }
        let data = try create()
        guard data.count >= 29 && data.count <= 8_192 else { throw WatchRelayError.invalidResponse }
        let expiry = UInt64(expiresAtMs).bigEndian
        let record = withUnsafeBytes(of: expiry) { Data($0) } + data
        try record.write(to: url, options: [.atomic, .completeFileProtectionUnlessOpen])
        return data
    }

    func remove(_ config: WatchRelayConfiguration, logicalMessageID: String) {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.removeItem(at: fileURL(config, messageID: logicalMessageID))
    }

    func clear() {
        lock.lock(); defer { lock.unlock() }
        try? FileManager.default.removeItem(at: directory)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
    }

    private func fileURL(_ config: WatchRelayConfiguration, messageID: String) -> URL {
        let material = "\(config.pairID)\0\(config.localDeviceID)\0\(config.remoteDeviceID)\0\(messageID)"
        let digest = SHA256.hash(data: Data(material.utf8)).map { String(format: "%02x", $0) }.joined()
        return directory.appendingPathComponent(digest + ".bin", isDirectory: false)
    }

    private func pruneExpired() {
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? []
        let now = UInt64(Date().timeIntervalSince1970 * 1000)
        for file in files {
            guard let record = try? Data(contentsOf: file), record.count >= 8 else { continue }
            let expiry = record.prefix(8).reduce(UInt64(0)) { ($0 << 8) | UInt64($1) }
            if expiry <= now { try? FileManager.default.removeItem(at: file) }
        }
    }
}

struct WatchRelayInboxItem {
    let sequence: Int
    let logicalMessageID: String
    let senderDeviceID: String
    let createdAtMs: Int
    let expiresAtMs: Int
    let ciphertext: Data
}

enum WatchRelayError: Error {
    case invalidConfig, invalidResponse, http(Int), responseTooLarge
}

final class WatchRelayClient {
    func healthProbe(_ config: WatchRelayConfiguration) async throws {
        guard config.isValid else { throw WatchRelayError.invalidConfig }
        let nonce = UUID().uuidString.lowercased()
        let data = try await request(config.baseURL + "/healthz?nonce=\(nonce)", method: "GET", token: nil, body: nil)
        guard let object = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              object["ok"] as? Bool == true, object["nonce"] as? String == nonce else {
            throw WatchRelayError.invalidResponse
        }
    }

    func enqueue(_ config: WatchRelayConfiguration, message: [String: Any], pairing: SecurePairing) async throws -> [String: Any] {
        guard config.isValid, Wire.valid(message),
              let id = message["id"] as? String, let created = message["timestamp"] as? Int,
              let expires = Wire.expirationMs(message) else { throw WatchRelayError.invalidConfig }
        let ciphertext = try WatchRelayCiphertextStore.shared.getOrCreate(config, messageID: id, expiresAtMs: expires) {
            try pairing.encryptRelay(message, pairID: config.pairID,
                senderDeviceID: config.localDeviceID, recipientDeviceID: config.remoteDeviceID)
        }
        let body: [String: Any] = ["recipient_device_id": config.remoteDeviceID,
            "logical_message_id": id, "created_at_ms": created, "ttl_ms": expires - created,
            "notification_mode": (message["type"] as? String) == "notification" ? "alert" : "background",
            "ciphertext_b64": ciphertext.base64EncodedString()]
        let response = try await request(config.baseURL + "/v1/envelopes", method: "POST",
                                         token: config.bearerToken, body: body)
        guard let object = try JSONSerialization.jsonObject(with: response) as? [String: Any] else {
            throw WatchRelayError.invalidResponse
        }
        return object
    }

    func inbox(_ config: WatchRelayConfiguration) async throws -> [WatchRelayInboxItem] {
        guard config.isValid else { throw WatchRelayError.invalidConfig }
        let data = try await request(config.baseURL + "/v1/inbox?limit=50", method: "GET",
                                     token: config.bearerToken, body: nil)
        guard let object = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let messages = object["messages"] as? [[String: Any]], messages.count <= 50 else {
            throw WatchRelayError.invalidResponse
        }
        return try messages.map { item in
            guard let sequence = item["sequence"] as? Int,
                  let logicalID = item["logical_message_id"] as? String,
                  let senderID = item["sender_device_id"] as? String,
                  let created = item["created_at_ms"] as? Int,
                  let expires = item["expires_at_ms"] as? Int,
                  let encoded = item["ciphertext_b64"] as? String,
                  let ciphertext = Data(base64Encoded: encoded), ciphertext.count <= 8_192 else {
                throw WatchRelayError.invalidResponse
            }
            return WatchRelayInboxItem(sequence: sequence, logicalMessageID: logicalID,
                senderDeviceID: senderID, createdAtMs: created, expiresAtMs: expires, ciphertext: ciphertext)
        }
    }

    func acknowledge(_ config: WatchRelayConfiguration, item: WatchRelayInboxItem, applied: Bool) async throws {
        guard config.isValid else { throw WatchRelayError.invalidConfig }
        let body: [String: Any] = ["sequence": item.sequence, "logical_message_id": item.logicalMessageID,
                                   "result": applied ? "applied" : "rejected"]
        let response = try await request(config.baseURL + "/v1/acks", method: "POST",
                                         token: config.bearerToken, body: body)
        guard let acknowledgement = try JSONSerialization.jsonObject(with: response) as? [String: Any],
              acknowledgement["acknowledged"] as? Bool != nil else { throw WatchRelayError.invalidResponse }
    }

    func registerPushToken(_ config: WatchRelayConfiguration, token: String,
                           topic: String, environment: String) async throws {
        guard config.isValid, token.range(of: "^(?:[A-Fa-f0-9]{2}){1,256}$", options: .regularExpression) != nil,
              topic.range(of: "^[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$", options: .regularExpression) != nil,
              ["sandbox", "production"].contains(environment) else { throw WatchRelayError.invalidConfig }
        let data = try await request(config.baseURL + "/v1/register", method: "POST", token: config.bearerToken,
            body: ["apns_token": token, "topic": topic, "environment": environment])
        guard let object = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              object["registered"] as? Bool == true,
              object["device_id"] as? String == config.localDeviceID,
              object["environment"] as? String == environment else { throw WatchRelayError.invalidResponse }
    }

    func revoke(_ config: WatchRelayConfiguration) async throws {
        guard config.isValid else { throw WatchRelayError.invalidConfig }
        let data = try await request(config.baseURL + "/v1/revoke", method: "POST",
                                     token: config.bearerToken, body: [:])
        guard (try JSONSerialization.jsonObject(with: data) as? [String: Any])?["revoked"] as? Bool == true else {
            throw WatchRelayError.invalidResponse
        }
    }

    private func request(_ address: String, method: String, token: String?, body: [String: Any]?) async throws -> Data {
        guard let url = URL(string: address), url.scheme?.lowercased() == "https", url.host != nil else {
            throw WatchRelayError.invalidConfig
        }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 8)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("no-store", forHTTPHeaderField: "Cache-Control")
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        if let body {
            request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body, options: [.sortedKeys])
        }
        let delegate = WatchProbeRedirectPolicy()
        let session = URLSession(configuration: .ephemeral, delegate: delegate, delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw WatchRelayError.invalidResponse }
        guard http.statusCode >= 200 && http.statusCode < 300 else { throw WatchRelayError.http(http.statusCode) }
        guard data.count <= 16_384 else { throw WatchRelayError.responseTooLarge }
        return data
    }
}

private func cameraResultLabel(_ status: String) -> String {
    switch status {
    case "camera_ready": return "Galaxy 카메라 준비됨"
    case "camera_saved": return "사진이 Galaxy에 저장되었습니다"
    case "camera_not_open": return "먼저 Galaxy에서 WatchLink 카메라를 열어 주세요"
    case "camera_busy": return "카메라가 촬영 중입니다. 잠시 뒤 다시 시도해 주세요"
    case "camera_failed": return "Galaxy 카메라 촬영에 실패했습니다"
    case "camera_lens_front": return "Galaxy 전면 렌즈로 전환했습니다"
    case "camera_lens_back": return "Galaxy 후면 렌즈로 전환했습니다"
    case "camera_lens_unavailable": return "요청한 Galaxy 렌즈를 사용할 수 없습니다"
    case "camera_timer_unsupported": return "지원하지 않는 촬영 타이머입니다"
    default: return "카메라 요청을 처리하지 못했습니다"
    }
}
