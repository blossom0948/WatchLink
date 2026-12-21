import Foundation
import Combine
import CoreBluetooth
import WatchKit
import UserNotifications

struct MirroredNotification: Identifiable {
    let id: String
    let package: String
    let appLabel: String
    let groupKey: String
    let title: String
    let body: String
    let canReply: Bool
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
    private let reassembler = Reassembler()
    private var sendQueue: [Data] = []
    private var writing = false
    private let seenMessageIds = MessageIdLedger()
    private var batteryTimer: Timer?

    func start() {
        guard central == nil else { return }
        UNUserNotificationCenter.current().delegate = self
        refreshNotificationPermission()
        hideNotificationContent = UserDefaults.standard.bool(forKey: "hideNotificationContent")
        replyTemplates = Self.normalizedReplyTemplates(
            UserDefaults.standard.stringArray(forKey: "replyTemplates") ?? Self.defaultReplyTemplates,
        )
        settingsSyncPending = UserDefaults.standard.bool(forKey: "hideNotificationContentPending")
        if UserDefaults.standard.data(forKey: "trustedPublicKey") == nil {
            UserDefaults.standard.removeObject(forKey: peripheralIdentifierKey)
        }
        WKInterfaceDevice.current().isBatteryMonitoringEnabled = true
        refreshBattery()
        HealthSync.restoreAutomaticSync(link: self)
        central = CBCentralManager(delegate: self, queue: .main,
                                   options: [CBCentralManagerOptionRestoreIdentifierKey: "dev.watchlink.central.v1"])
        batteryTimer = Timer.scheduledTimer(withTimeInterval: 300, repeats: true) { [weak self] _ in self?.sendBattery() }
    }

    @MainActor
    func prepareForBackgroundBluetoothAlert() async {
        if central == nil { start() }
    }

    func setAppVisible(_ visible: Bool) { appVisible = visible }

    func requestNotificationPermission() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { [weak self] granted, error in
            DispatchQueue.main.async {
                if let error { self?.notificationPermissionStatus = "워치 알림 권한 오류: \(error.localizedDescription)" }
                else { self?.notificationPermissionStatus = granted ? "WatchLink 알림 허용됨" : "알림은 워치 앱 안에서만 확인 가능" }
            }
        }
    }

    private func refreshNotificationPermission() {
        UNUserNotificationCenter.current().getNotificationSettings { [weak self] settings in
            DispatchQueue.main.async {
                switch settings.authorizationStatus {
                case .authorized, .provisional: self?.notificationPermissionStatus = "WatchLink 알림 허용됨"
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

    func centralManager(_ central: CBCentralManager, willRestoreState dict: [String: Any]) {
        guard let restored = dict[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral],
              let peripheral = restored.first else { return }
        self.peripheral = peripheral
        peripheral.delegate = self
        status = "Bluetooth 연결 복원 중"
        if peripheral.state == .connected {
            peripheral.discoverServices([CBUUID(nsuuid: Wire.service)])
        } else if peripheral.state == .disconnected {
            central.connect(peripheral)
        }
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        if central.state == .poweredOn {
            if let peripheral = self.peripheral {
                if peripheral.state == .connected {
                    if phoneRX == nil || watchRX == nil {
                        status = "Galaxy 연결됨 · 서비스 확인 중"
                        peripheral.discoverServices([CBUUID(nsuuid: Wire.service)])
                    }
                } else if peripheral.state != .connecting {
                    status = "Galaxy 재연결 중"
                    central.connect(peripheral)
                }
            } else if let saved = UserDefaults.standard.string(forKey: peripheralIdentifierKey),
                      let identifier = UUID(uuidString: saved),
                      let known = central.retrievePeripherals(withIdentifiers: [identifier]).first {
                self.peripheral = known
                known.delegate = self
                status = "저장된 Galaxy에 재연결 중"
                central.connect(known)
            } else {
                status = "Galaxy 검색 중"
                central.scanForPeripherals(withServices: [CBUUID(nsuuid: Wire.service)])
            }
        } else {
            if HealthSync.connectionLost() { healthStatus = "연결 중단 · 다시 동기화해 주세요" }
            status = "Bluetooth를 켜주세요"
        }
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String : Any], rssi RSSI: NSNumber) {
        guard self.peripheral == nil else { return }
        self.peripheral = peripheral
        peripheral.delegate = self
        central.stopScan()
        status = "Galaxy 연결 중"
        central.connect(peripheral)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        status = "서비스 확인 중"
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
        sendQueue.removeAll(); writing = false
        pairing = SecurePairing()
        status = "연결 끊김 · 재검색 대기"
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) { [weak self] in
            guard let self, self.central?.state == .poweredOn, self.peripheral == nil else { return }
            self.status = "Galaxy 검색 중"
            self.central?.scanForPeripherals(withServices: [CBUUID(nsuuid: Wire.service)])
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard error == nil, let service = peripheral.services?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.service) }) else {
            status = "WatchLink 서비스 없음"; return
        }
        peripheral.discoverCharacteristics([CBUUID(nsuuid: Wire.phoneRX), CBUUID(nsuuid: Wire.watchRX)], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard error == nil else { status = "특성 확인 실패"; return }
        phoneRX = service.characteristics?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.phoneRX) })
        watchRX = service.characteristics?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.watchRX) })
        guard let watchRX, phoneRX != nil else { status = "연결 특성 없음"; return }
        peripheral.setNotifyValue(true, for: watchRX)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        if characteristic.uuid == CBUUID(nsuuid: Wire.watchRX) && characteristic.isNotifying {
            status = "앱 인증 대기"
            sendPlain(pairing.hello())
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil, let value = characteristic.value else { return }
        do { if let data = try reassembler.accept(value) { try handle(Wire.decode(data)) } }
        catch { lastResult = "수신 패킷 오류" }
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        writing = false
        if error != nil { sendQueue.removeAll(); lastResult = "전송 실패" }
        else { pump() }
    }

    private func handle(_ message: [String: Any]) throws {
        guard Wire.valid(message) else { return }
        if message["type"] as? String == "hello" {
            sas = try pairing.receiveHello(message)
            isPaired = pairing.ready
            status = isPaired ? "Galaxy 앱 연결됨" : "양쪽 코드 확인 필요"
            if isPaired {
                if let peripheral {
                    UserDefaults.standard.set(peripheral.identifier.uuidString, forKey: peripheralIdentifierKey)
                }
                sendDeviceInfo()
                sendBattery()
                if settingsSyncPending { syncAppSettings() }
                HealthSync.syncIfAutomatic(link: self)
            }
            return
        }
        guard pairing.ready, message["type"] as? String == "secure" else { return }
        let plain = try pairing.decrypt(message)
        guard let id = plain["id"] as? String,
              let expiration = Wire.expirationMs(plain) else { return }
        switch seenMessageIds.claim(id, expiresAtMs: expiration) {
        case .accepted:
            break
        case .duplicate, .expired:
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
            settingsStatus = result == "applied" ? "Galaxy에 적용 완료" : "설정 결과: \(result)"
            if result == "applied" {
                settingsSyncPending = false
                UserDefaults.standard.set(false, forKey: "hideNotificationContentPending")
            }
        case "health_ack":
            HealthSync.acknowledge(payload, link: self)
        case "unpair":
            pairing.resetTrust(); isPaired = false; status = "WatchLink 연결 해제"
        case "ping": sendSecure(Wire.message("ack", ["for": id]))
        default: break
        }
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
        sas = nil; isPaired = true; status = "Galaxy 앱 연결됨"
        sendDeviceInfo()
        sendBattery()
        if settingsSyncPending { syncAppSettings() }
    }

    func unpair() {
        pairing.resetTrust()
        UserDefaults.standard.removeObject(forKey: peripheralIdentifierKey)
        isPaired = false
        status = "이 워치의 연결 정보 삭제됨"
        peripheral.map { central?.cancelPeripheralConnection($0) }
    }

    func sendBattery() {
        let level = WKInterfaceDevice.current().batteryLevel
        guard level >= 0 else { batteryPercent = nil; return }
        let percent = Int((level * 100).rounded())
        batteryPercent = percent
        batteryCharging = WKInterfaceDevice.current().batteryState == .charging
        guard pairing.ready else { return }
        sendSecure(Wire.message("battery", ["level": percent,
                                               "charging": batteryCharging]))
    }

    private func sendDeviceInfo() {
        guard pairing.ready else { return }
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
        guard !key.isEmpty, pairing.ready else { return }
        sendSecure(Wire.message("notification_dismiss", ["key": key], ttlMs: 30_000))
    }
    func refreshNotifications() {
        guard pairing.ready else { return }
        sendSecure(Wire.message("notification_refresh", ttlMs: 30_000))
    }
    func sendWorkoutLive(action: String, activity: String, heartRateBpm: Int?, timestamp: Date) {
        guard pairing.ready,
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
        guard !value.isEmpty, pairing.ready else { return }
        sendSecure(Wire.message("call_command", ["action": "dial", "number": value], ttlMs: 10_000))
    }
    func requestMessage(to number: String, name: String, text: String) {
        let body = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard pairing.ready, !body.isEmpty, body.count <= 1000 else { return }
        sendSecure(Wire.message("message_compose", [
            "number": String(number.prefix(40)),
            "name": String(name.prefix(80)),
            "text": body,
        ], ttlMs: 30_000))
    }
    func findPhone() { sendSecure(Wire.message("find_phone", ttlMs: 10_000)) }
    func requestGalaxyTimer(seconds: Int) -> Bool {
        guard pairing.ready, seconds > 0, seconds <= 86_400 else { return false }
        return sendSecure(Wire.message("timer_request", ["seconds": seconds], ttlMs: 30_000))
    }
    func requestCameraShutter(delaySeconds: Int = 0) {
        guard pairing.ready else { return }
        cameraStatus = delaySeconds == 0 ? "Galaxy에 셔터 요청 전송 중" : "Galaxy에 \(delaySeconds)초 촬영 요청 전송 중"
        sendSecure(Wire.message("camera_command", ["action": "shutter", "delaySeconds": delaySeconds], ttlMs: 15_000))
    }
    func requestCameraLens(front: Bool) {
        guard pairing.ready else { return }
        cameraStatus = front ? "Galaxy 전면 렌즈 요청 중" : "Galaxy 후면 렌즈 요청 중"
        sendSecure(Wire.message("camera_command", ["action": front ? "lens_front" : "lens_back"], ttlMs: 10_000))
    }
    func music(_ action: String) {
        sendSecure(Wire.message("music_command", ["action": action], ttlMs: 10_000))
    }
    func sendHealthMessage(_ message: [String: Any]) -> Bool { sendSecure(message) }
    func setHideNotificationContent(_ hidden: Bool) {
        hideNotificationContent = hidden
        settingsStatus = pairing.ready ? "Galaxy에 적용 요청 중" : "워치에 저장됨 · Galaxy 연결 시 다시 적용"
        UserDefaults.standard.set(hidden, forKey: "hideNotificationContent")
        settingsSyncPending = true
        UserDefaults.standard.set(true, forKey: "hideNotificationContentPending")
        if pairing.ready { syncAppSettings() }
    }
    private func syncAppSettings() {
        guard pairing.ready else { return }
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
        guard pairing.ready else { return false }
        do { return sendPlain(try pairing.encrypt(message)) }
        catch { lastResult = "암호화 또는 전송 실패"; return false }
    }
    @discardableResult
    private func sendPlain(_ message: [String: Any]) -> Bool {
        guard let peripheral, phoneRX != nil else { return false }
        do {
            let size = max(20, min(185, peripheral.maximumWriteValueLength(for: .withResponse)))
            sendQueue += try Fragmenter(maxPacket: size).split(Wire.encode(message))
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
