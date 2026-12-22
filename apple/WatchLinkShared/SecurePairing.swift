import Foundation
import CryptoKit
import Security

final class SecurePairing {
    private let privateKey: P256.KeyAgreement.PrivateKey
    private let nonce: Data
    private var trafficKey: SymmetricKey?
    private var peerPublic: Data?
    private(set) var sas: String?
    private(set) var ready = false
    private(set) var peerCapabilities = Set<String>()
    var trustedPeerIdentity: Data? { UserDefaults.standard.data(forKey: "trustedPublicKey") }
    func peerSupports(_ capability: String) -> Bool { peerCapabilities.contains(capability) }

    init() {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrService as String: "WatchLinkIdentityV1",
                                    kSecAttrAccount as String: "key",
                                    kSecReturnData as String: true,
                                    kSecMatchLimit as String: kSecMatchLimitOne]
        var item: CFTypeRef?
        if SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
           let data = item as? Data,
           let key = try? P256.KeyAgreement.PrivateKey(rawRepresentation: data) {
            privateKey = key
        } else {
            let key = P256.KeyAgreement.PrivateKey()
            privateKey = key
            let add: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                      kSecAttrService as String: "WatchLinkIdentityV1",
                                      kSecAttrAccount as String: "key",
                                      kSecValueData as String: key.rawRepresentation,
                                      kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
            SecItemAdd(add as CFDictionary, nil)
        }
        var bytes = [UInt8](repeating: 0, count: 16)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        nonce = Data(bytes)
    }

    func hello() -> [String: Any] {
        Wire.message("hello", ["publicKey": privateKey.publicKey.x963Representation.base64EncodedString(),
                               "nonce": nonce.base64EncodedString(),
                               "capabilities": ["durable_outbox_v1", "app_ack_v1", "notification_mark_read_v1",
                                                "watch_face_import_v1"]])
    }

    func receiveHello(_ message: [String: Any]) throws -> String {
        guard Wire.valid(message), message["type"] as? String == "hello",
              let payload = message["payload"] as? [String: Any],
              let publicString = payload["publicKey"] as? String,
              let nonceString = payload["nonce"] as? String,
              let remotePublic = Data(base64Encoded: publicString), remotePublic.count == 65,
              let remoteNonce = Data(base64Encoded: nonceString), remoteNonce.count == 16 else { throw Wire.WireError.invalid }
        peerCapabilities = Set((payload["capabilities"] as? [String] ?? []).filter { !$0.isEmpty && $0.utf8.count <= 64 })
        let remoteKey = try P256.KeyAgreement.PublicKey(x963Representation: remotePublic)
        let shared = try privateKey.sharedSecretFromKeyAgreement(with: remoteKey)
        let sharedData = shared.withUnsafeBytes { Data($0) }
        let material = PairDerivation.derive(shared: sharedData, ownPublic: privateKey.publicKey.x963Representation,
                                             ownNonce: nonce, peerPublic: remotePublic, peerNonce: remoteNonce)
        trafficKey = SymmetricKey(data: material.key)
        sas = material.sas
        peerPublic = remotePublic
        ready = UserDefaults.standard.data(forKey: "trustedPublicKey") == remotePublic
        return sas!
    }

    func confirm() {
        guard let peerPublic, trafficKey != nil else { return }
        UserDefaults.standard.set(peerPublic, forKey: "trustedPublicKey")
        ready = true
    }

    func resetTrust() {
        UserDefaults.standard.removeObject(forKey: "trustedPublicKey")
        ready = false
        peerCapabilities = []
    }

    func encrypt(_ message: [String: Any]) throws -> [String: Any] {
        guard ready, let key = trafficKey else { throw Wire.WireError.invalid }
        let iv = AES.GCM.Nonce()
        let sealed = try AES.GCM.seal(Wire.encode(message), using: key, nonce: iv, authenticating: Data("WatchLink-v1".utf8))
        return Wire.message("secure", ["nonce": Data(iv).base64EncodedString(),
                                       "ciphertext": (sealed.ciphertext + sealed.tag).base64EncodedString()])
    }

    func decrypt(_ wrapped: [String: Any]) throws -> [String: Any] {
        guard ready, let key = trafficKey, Wire.valid(wrapped), wrapped["type"] as? String == "secure",
              let payload = wrapped["payload"] as? [String: Any],
              let ivString = payload["nonce"] as? String, let ivData = Data(base64Encoded: ivString), ivData.count == 12,
              let text = payload["ciphertext"] as? String, let encrypted = Data(base64Encoded: text), encrypted.count >= 17 else { throw Wire.WireError.invalid }
        let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: ivData),
                                        ciphertext: encrypted.dropLast(16), tag: encrypted.suffix(16))
        let plain = try AES.GCM.open(box, using: key, authenticating: Data("WatchLink-v1".utf8))
        let message = try Wire.decode(plain)
        guard Wire.valid(message) else { throw Wire.WireError.invalid }
        return message
    }

    func encryptRelay(_ message: [String: Any], pairID: String,
                      senderDeviceID: String, recipientDeviceID: String) throws -> Data {
        guard Wire.valid(message), let id = message["id"] as? String,
              let createdAtMs = message["timestamp"] as? Int,
              let expiresAtMs = Wire.expirationMs(message) else { throw Wire.WireError.invalid }
        let key = try relayKey(pairID: pairID)
        let aad = try relayAAD(pairID: pairID, sender: senderDeviceID, recipient: recipientDeviceID,
                               id: id, createdAtMs: createdAtMs, expiresAtMs: expiresAtMs)
        let nonce = AES.GCM.Nonce()
        let sealed = try AES.GCM.seal(Wire.encode(message), using: key, nonce: nonce, authenticating: aad)
        let packed = Data(nonce) + sealed.ciphertext + sealed.tag
        guard packed.count <= 8_192 else { throw Wire.WireError.tooLarge }
        return packed
    }

    func decryptRelay(_ ciphertext: Data, pairID: String, senderDeviceID: String,
                      recipientDeviceID: String, logicalMessageID: String,
                      createdAtMs: Int, expiresAtMs: Int) throws -> [String: Any] {
        guard ciphertext.count >= 29, ciphertext.count <= 8_192,
              createdAtMs > 0, expiresAtMs > createdAtMs else { throw Wire.WireError.invalid }
        let nonceData = ciphertext.prefix(12)
        let encrypted = ciphertext.dropFirst(12)
        let nonce = try AES.GCM.Nonce(data: nonceData)
        let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: encrypted.dropLast(16), tag: encrypted.suffix(16))
        let aad = try relayAAD(pairID: pairID, sender: senderDeviceID, recipient: recipientDeviceID,
                               id: logicalMessageID, createdAtMs: createdAtMs, expiresAtMs: expiresAtMs)
        let plain = try AES.GCM.open(box, using: relayKey(pairID: pairID), authenticating: aad)
        let message = try Wire.decode(plain)
        guard Wire.valid(message), message["id"] as? String == logicalMessageID,
              message["timestamp"] as? Int == createdAtMs,
              Wire.expirationMs(message) == expiresAtMs else { throw Wire.WireError.invalid }
        return message
    }

    private func relayKey(pairID: String) throws -> SymmetricKey {
        guard pairID.range(of: "^[A-Za-z0-9._:-]{1,128}$", options: .regularExpression) != nil,
              let trustedPeer = trustedPeerIdentity else { throw Wire.WireError.invalid }
        let remote = try P256.KeyAgreement.PublicKey(x963Representation: trustedPeer)
        let shared = try privateKey.sharedSecretFromKeyAgreement(with: remote)
        let key = PairDerivation.deriveRelayKey(shared: shared.withUnsafeBytes { Data($0) },
                                                ownPublic: privateKey.publicKey.x963Representation,
                                                peerPublic: trustedPeer, peerID: pairID)
        return SymmetricKey(data: key)
    }

    private func relayAAD(pairID: String, sender: String, recipient: String, id: String,
                          createdAtMs: Int, expiresAtMs: Int) throws -> Data {
        let pattern = "^[A-Za-z0-9._:-]{1,128}$"
        guard pairID.range(of: pattern, options: .regularExpression) != nil,
              sender.range(of: pattern, options: .regularExpression) != nil,
              recipient.range(of: pattern, options: .regularExpression) != nil,
              id.range(of: pattern, options: .regularExpression) != nil,
              createdAtMs > 0, expiresAtMs > createdAtMs else { throw Wire.WireError.invalid }
        return Data("WatchLink-relay-envelope-v1\0\(pairID)\0\(sender)\0\(recipient)\0\(id)\0\(createdAtMs)\0\(expiresAtMs)".utf8)
    }

}

struct WatchOutboxItem {
    let id: String
    let type: String
    let peerID: String
    let attempts: Int
    let lastAttemptAtMs: Int
    let message: [String: Any]
}

struct WatchOutboxAck {
    let removed: Bool
    let latencyMs: Int?
}

enum WatchTransportPhase: String, CaseIterable {
    case stopped = "STOPPED"
    case permissionRequired = "PERMISSION_REQUIRED"
    case radioUnavailable = "RADIO_UNAVAILABLE"
    case scanning = "SCANNING"
    case advertising = "ADVERTISING"
    case connecting = "CONNECTING"
    case radioConnected = "RADIO_CONNECTED"
    case servicesDiscovered = "SERVICES_DISCOVERED"
    case sasPending = "SAS_PENDING"
    case authenticated = "AUTHENTICATED"
    case ready = "READY"
    case retryWait = "RETRY_WAIT"

    var displayLabel: String {
        switch self {
        case .stopped: "연결되지 않음"
        case .permissionRequired: "Bluetooth 권한 필요"
        case .radioUnavailable: "Bluetooth 사용 불가"
        case .scanning: "Galaxy 검색 중"
        case .advertising: "워치 연결 대기 중"
        case .connecting: "Galaxy 연결 중"
        case .radioConnected: "Bluetooth 연결 · 서비스 확인 중"
        case .servicesDiscovered: "서비스 확인 · 보안 연결 대기"
        case .sasPending: "보안 코드 승인 대기"
        case .authenticated: "보안 연결 · 통신 확인 중"
        case .ready: "Galaxy와 데이터 연결됨"
        case .retryWait: "연결 재시도 대기"
        }
    }

    var isReady: Bool { self == .ready }
}

enum WatchAppReceiptPolicy {
    static func isValid(status: String?, appAckV1: Bool = true) -> Bool {
        status == "received" || status == "duplicate" || (!appAckV1 && status == nil)
    }
}

enum WatchTransportReadinessPolicy {
    static func shouldMarkReady(pendingProbeID: String?, acknowledgedID: String?,
                                outboxItemRemoved: Bool, status: String?, appAckV1: Bool = true) -> Bool {
        guard let pendingProbeID, !pendingProbeID.isEmpty,
              pendingProbeID == acknowledgedID, outboxItemRemoved else { return false }
        return WatchAppReceiptPolicy.isValid(status: status, appAckV1: appAckV1)
    }
}

enum WatchOutboxAckPolicy {
    static func mayAcknowledge(lastAttemptAtMs: Int, expiresAtMs: Int, nowMs: Int) -> Bool {
        lastAttemptAtMs > 0 && nowMs >= lastAttemptAtMs && nowMs < expiresAtMs
    }
}

/// Bounded encrypted application-message storage. Message bodies are AES-GCM sealed
/// with a Keychain key before the protected Application Support file is written.
final class WatchDurableOutbox {
    private struct Entry: Codable {
        var id: String
        var type: String
        var peerID: String
        var createdAtMs: Int
        var expiresAtMs: Int
        var priority: Int
        var attempts: Int
        var nextAttemptAtMs: Int
        var lastAttemptAtMs: Int
        var sealedMessage: Data
    }

    private let lock = NSRecursiveLock()
    private let fileURL: URL
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()
    private let maxRows = 128
    private let maxBytes = 1_048_576

    init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        let directory = base.appendingPathComponent("WatchLink", isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        fileURL = directory.appendingPathComponent("outbox-v1.json")
    }

    @discardableResult
    func enqueue(_ message: [String: Any], peerIdentity: Data, nowMs: Int = Int(Date().timeIntervalSince1970 * 1000)) -> Bool {
        lock.lock(); defer { lock.unlock() }
        guard Wire.valid(message, now: Date(timeIntervalSince1970: Double(nowMs) / 1000)),
              let id = message["id"] as? String,
              let type = message["type"] as? String,
              let created = message["timestamp"] as? Int,
              let expiry = Wire.expirationMs(message), !peerIdentity.isEmpty,
              let plain = try? Wire.encode(message), let peerID = Self.peerID(peerIdentity),
              let sealed = try? seal(plain, aad: aad(peerID, id, type, created, expiry)) else { return false }
        var entries: [Entry]
        do { entries = try load() } catch { return false }
        entries.removeAll { $0.expiresAtMs <= nowMs }
        if entries.contains(where: { $0.peerID == peerID && $0.id == id }) { return true }
        if Self.coalesces(type) { entries.removeAll { $0.peerID == peerID && $0.type == type } }
        let rowBytes = entries.reduce(0) { $0 + $1.sealedMessage.count }
        guard entries.count < maxRows, rowBytes + sealed.count <= maxBytes else { return false }
        entries.append(Entry(id: id, type: type, peerID: peerID, createdAtMs: created,
            expiresAtMs: expiry, priority: Self.priority(type), attempts: 0,
            nextAttemptAtMs: nowMs, lastAttemptAtMs: 0, sealedMessage: sealed))
        return persist(entries)
    }

    func due(peerIdentity: Data, nowMs: Int = Int(Date().timeIntervalSince1970 * 1000)) -> WatchOutboxItem? {
        lock.lock(); defer { lock.unlock() }
        guard let peerID = Self.peerID(peerIdentity), var entries = try? load() else { return nil }
        let before = entries.count
        entries.removeAll { $0.expiresAtMs <= nowMs }
        if entries.count != before { _ = persist(entries) }
        let ordered = entries.filter { $0.peerID == peerID && $0.nextAttemptAtMs <= nowMs }
            .sorted { $0.priority == $1.priority ? $0.createdAtMs < $1.createdAtMs : $0.priority > $1.priority }
        for entry in ordered {
            guard let plain = try? open(entry.sealedMessage,
                    aad: aad(entry.peerID, entry.id, entry.type, entry.createdAtMs, entry.expiresAtMs)),
                  let message = try? Wire.decode(plain),
                  Wire.valid(message, now: Date(timeIntervalSince1970: Double(nowMs) / 1000)) else { continue }
            return WatchOutboxItem(id: entry.id, type: entry.type, peerID: entry.peerID,
                attempts: entry.attempts, lastAttemptAtMs: entry.lastAttemptAtMs, message: message)
        }
        return nil
    }

    func markAttempt(_ item: WatchOutboxItem, nowMs: Int = Int(Date().timeIntervalSince1970 * 1000)) {
        lock.lock(); defer { lock.unlock() }
        guard var entries = try? load(), let index = entries.firstIndex(where: {
            $0.peerID == item.peerID && $0.id == item.id
        }) else { return }
        entries[index].attempts += 1
        let exponent = min(max(entries[index].attempts - 1, 0), 6)
        let base = min(1_000 * (1 << exponent), 60_000)
        entries[index].nextAttemptAtMs = nowMs + Int(Double(base) * Double(Int.random(in: 800...1_200)) / 1_000)
        entries[index].lastAttemptAtMs = nowMs
        _ = persist(entries)
    }

    func acknowledge(peerIdentity: Data, id: String, nowMs: Int = Int(Date().timeIntervalSince1970 * 1000)) -> WatchOutboxAck {
        lock.lock(); defer { lock.unlock() }
        guard let peerID = Self.peerID(peerIdentity), var entries = try? load(),
              let found = entries.first(where: { $0.peerID == peerID && $0.id == id }) else {
            return WatchOutboxAck(removed: false, latencyMs: nil)
        }
        guard WatchOutboxAckPolicy.mayAcknowledge(lastAttemptAtMs: found.lastAttemptAtMs,
                                                   expiresAtMs: found.expiresAtMs,
                                                   nowMs: nowMs) else {
            return WatchOutboxAck(removed: false, latencyMs: nil)
        }
        entries.removeAll { $0.peerID == peerID && $0.id == id }
        let saved = persist(entries)
        return WatchOutboxAck(removed: saved, latencyMs: saved && found.lastAttemptAtMs > 0
            ? max(0, nowMs - found.lastAttemptAtMs) : nil)
    }

    func clearPeer(_ identity: Data) {
        lock.lock(); defer { lock.unlock() }
        guard let peerID = Self.peerID(identity), var entries = try? load() else { return }
        entries.removeAll { $0.peerID == peerID }
        _ = persist(entries)
    }

    func metrics(nowMs: Int = Int(Date().timeIntervalSince1970 * 1000)) -> (count: Int, bytes: Int) {
        lock.lock(); defer { lock.unlock() }
        guard var entries = try? load() else { return (0, 0) }
        let before = entries.count
        entries.removeAll { $0.expiresAtMs <= nowMs }
        if entries.count != before { _ = persist(entries) }
        return (entries.count, entries.reduce(0) { $0 + $1.sealedMessage.count })
    }

    private func load() throws -> [Entry] {
        guard FileManager.default.fileExists(atPath: fileURL.path) else { return [] }
        return try decoder.decode([Entry].self, from: Data(contentsOf: fileURL))
    }

    private func persist(_ entries: [Entry]) -> Bool {
        guard let data = try? encoder.encode(entries) else { return false }
        return (try? data.write(to: fileURL, options: [.atomic, .completeFileProtection])) != nil
    }

    private func seal(_ data: Data, aad: Data) throws -> Data {
        try AES.GCM.seal(data, using: key(), authenticating: aad).combined!
    }

    private func open(_ data: Data, aad: Data) throws -> Data {
        try AES.GCM.open(AES.GCM.SealedBox(combined: data), using: key(), authenticating: aad)
    }

    private func key() throws -> SymmetricKey {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "WatchLinkOutboxV1", kSecAttrAccount as String: "aes-key",
            kSecReturnData as String: true, kSecMatchLimit as String: kSecMatchLimitOne]
        var result: CFTypeRef?
        if SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
           let data = result as? Data, data.count == 32 { return SymmetricKey(data: data) }
        let random = SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) }
        let add: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "WatchLinkOutboxV1", kSecAttrAccount as String: "aes-key",
            kSecValueData as String: random,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
        let status = SecItemAdd(add as CFDictionary, nil)
        if status == errSecSuccess { return SymmetricKey(data: random) }
        if status == errSecDuplicateItem { return try key() }
        throw NSError(domain: NSOSStatusErrorDomain, code: Int(status))
    }

    private func aad(_ peerID: String, _ id: String, _ type: String, _ created: Int, _ expires: Int) -> Data {
        Data("WatchLink-outbox-v1\0\(peerID)\0\(id)\0\(type)\0\(created)\0\(expires)".utf8)
    }

    private static func peerID(_ data: Data) -> String? {
        guard !data.isEmpty else { return nil }
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func coalesces(_ type: String) -> Bool {
        ["battery", "phone_battery", "device_info", "weather_snapshot", "call_state"].contains(type)
    }

    private static func priority(_ type: String) -> Int {
        switch type {
        case "ack": return 110
        case "call_state", "call_command", "reply", "notification_dismiss", "notification_mark_read", "snooze", "message_compose": return 100
        case "result", "settings_result", "health_ack", "relay_config": return 100
        case "camera_command", "timer_request", "music_command", "notification_refresh": return 90
        case "notification_remove", "notification", "notification_snapshot_begin", "notification_snapshot_end": return 70
        case "battery", "phone_battery", "device_info", "weather_snapshot": return 10
        default: return 50
        }
    }
}

enum PairDerivation {
    static func derive(shared: Data, ownPublic: Data, ownNonce: Data,
                       peerPublic: Data, peerNonce: Data) -> (key: Data, sas: String) {
        precondition(shared.count == 32 && ownPublic.count == 65 && peerPublic.count == 65 &&
                     ownNonce.count == 16 && peerNonce.count == 16)
        let ordered = ownPublic.lexicographicallyPrecedes(peerPublic)
            ? ownPublic + ownNonce + peerPublic + peerNonce
            : peerPublic + peerNonce + ownPublic + ownNonce
        let salt = Data(SHA256.hash(data: Data("WatchLink-v1".utf8) + ordered))
        let prk = Data(HMAC<SHA256>.authenticationCode(for: shared, using: SymmetricKey(data: salt)))
        let key = expand(prk, info: Data("traffic".utf8), count: 32)
        let digits = expand(prk, info: Data("sas".utf8), count: 4).reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
        return (key, String(format: "%06d", digits % 1_000_000))
    }

    static func deriveRelayKey(shared: Data, ownPublic: Data, peerPublic: Data, peerID: String) -> Data {
        precondition(shared.count == 32 && ownPublic.count == 65 && peerPublic.count == 65)
        precondition(peerID.range(of: "^[A-Za-z0-9._:-]{1,128}$", options: .regularExpression) != nil)
        let ordered = ownPublic.lexicographicallyPrecedes(peerPublic) ? ownPublic + peerPublic : peerPublic + ownPublic
        let salt = Data(SHA256.hash(data: Data("WatchLink-relay-kdf-v1\0\(peerID)\0".utf8) + ordered))
        let prk = Data(HMAC<SHA256>.authenticationCode(for: shared, using: SymmetricKey(data: salt)))
        return expand(prk, info: Data("envelope-e2ee-v1".utf8), count: 32)
    }

    private static func expand(_ prk: Data, info: Data, count: Int) -> Data {
        var previous = Data(), result = Data(), index: UInt8 = 1
        while result.count < count {
            previous = Data(HMAC<SHA256>.authenticationCode(for: previous + info + Data([index]), using: SymmetricKey(data: prk)))
            result += previous
            index += 1
        }
        return result.prefix(count)
    }
}
