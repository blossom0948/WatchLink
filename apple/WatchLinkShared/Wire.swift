import Foundation

struct NotificationSnapshotReconciler {
    private(set) var snapshotID: String?
    private var startedAt = Date.distantPast
    private var observedKeys = Set<String>()

    mutating func begin(_ id: String, at date: Date = Date()) -> Bool {
        guard !id.isEmpty, id.utf8.count <= 80 else { return false }
        snapshotID = id
        startedAt = date
        observedKeys.removeAll(keepingCapacity: true)
        return true
    }

    @discardableResult
    mutating func observe(key: String, snapshotID id: String?) -> Bool {
        guard let id, id == snapshotID, !key.isEmpty else { return false }
        observedKeys.insert(key)
        return true
    }

    mutating func finish(_ id: String, existing: [String: Date]) -> Set<String>? {
        guard id == snapshotID else { return nil }
        let stale = Set(existing.compactMap { key, postedAt in
            observedKeys.contains(key) || postedAt >= startedAt ? nil : key
        })
        snapshotID = nil
        startedAt = .distantPast
        observedKeys.removeAll(keepingCapacity: true)
        return stale
    }
}

enum SettingsRevisionPolicy {
    static func next(previous: Int, now: Int) -> Int { max(previous + 1, now, 1) }

    static func accepts(origin: String, expectedOrigin: String, revision: Int,
                        lastAccepted: Int, now: Int) -> Bool {
        origin == expectedOrigin && revision > lastAccepted && revision > 0 && revision <= now + 60_000
    }
}

enum WorkoutLiveSamplePolicy {
    private static let activities: Set<String> = ["walking", "running", "cycling", "other"]

    static func accepts(activity: String, heartRateBpm: Int?, timestampMs: Int64, nowMs: Int64) -> Bool {
        guard activities.contains(activity), timestampMs > 0,
              timestampMs <= nowMs + 60_000, nowMs - timestampMs <= 30_000 else { return false }
        return heartRateBpm.map { (30...240).contains($0) } ?? true
    }

    static func shouldTransmit(lastSentMs: Int64?, nowMs: Int64) -> Bool {
        guard let lastSentMs else { return true }
        return nowMs - lastSentMs >= 5_000
    }
}

enum Wire {
    static let service = UUID(uuidString: "8b376f92-38d0-4ff8-99eb-6f6b7e604a51")!
    static let phoneRX = UUID(uuidString: "78e620f6-b202-4a90-b79b-9f7e40fa8cb0")!
    static let watchRX = UUID(uuidString: "a79ad52a-bec8-4e45-b36b-030c9df37a80")!
    static let maxBytes = 8192
    private static let knownTypes: Set<String> = [
        "hello", "secure", "ping", "ack", "result", "error",
        "notification", "notification_remove", "notification_snapshot_begin", "notification_snapshot_end", "notification_refresh", "reply", "snooze", "notification_dismiss", "notification_mark_read", "watch_face_import_begin", "watch_face_import_chunk", "watch_face_import_finish", "watch_face_import_cancel", "workout_live",
        "call_state", "call_command", "unpair", "health", "health_ack", "battery",
        "music_command", "find_phone", "find_watch", "settings_patch", "settings_result", "relay_config",
        "calendar_snapshot", "weather_snapshot", "contacts_snapshot", "camera_command", "message_compose", "call_history_snapshot", "timer_request", "phone_battery"
    ]

    static func message(_ type: String, _ payload: [String: Any] = [:], ttlMs: Int? = nil) -> [String: Any] {
        var result: [String: Any] = [
            "version": 1,
            "id": UUID().uuidString.lowercased(),
            "type": type,
            "timestamp": Int(Date().timeIntervalSince1970 * 1000),
            "payload": payload
        ]
        if let ttlMs { result["ttlMs"] = ttlMs }
        return result
    }

    static func valid(_ message: [String: Any], now: Date = Date()) -> Bool {
        guard let version = message["version"] as? Int, version == 1,
              let id = message["id"] as? String, !id.isEmpty, id.utf8.count <= 128,
              let type = message["type"] as? String, knownTypes.contains(type),
              let timestamp = message["timestamp"] as? Int, timestamp > 0,
              message["payload"] is [String: Any] else { return false }
        let nowMs = Int(now.timeIntervalSince1970 * 1000)
        let ttl: Int
        if let rawTTL = message["ttlMs"] {
            guard let value = rawTTL as? Int, value >= 1, value <= 604_800_000 else { return false }
            ttl = value
        } else {
            ttl = 300_000
        }
        return timestamp <= nowMs + 60_000 && nowMs - timestamp <= ttl
    }

    static func expirationMs(_ message: [String: Any]) -> Int? {
        guard let timestamp = message["timestamp"] as? Int else { return nil }
        let ttl: Int
        if let value = message["ttlMs"] {
            guard let parsed = value as? Int, parsed >= 1, parsed <= 604_800_000 else { return nil }
            ttl = parsed
        } else {
            ttl = 300_000
        }
        let (expiration, overflow) = timestamp.addingReportingOverflow(ttl)
        return overflow ? nil : expiration
    }

    static func encode(_ message: [String: Any]) throws -> Data {
        let data = try JSONSerialization.data(withJSONObject: message)
        guard data.count <= maxBytes else { throw WireError.tooLarge }
        return data
    }

    static func decode(_ data: Data) throws -> [String: Any] {
        guard data.count <= maxBytes,
              let value = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw WireError.invalid }
        return value
    }

    enum WireError: Error { case invalid, tooLarge }
}

enum MessageClaim { case accepted, duplicate, expired, full, persistenceFailure }

protocol MessageLedgerStore {
    func load() -> [String: Int]
    func save(_ values: [String: Int]) -> Bool
}

final class UserDefaultsMessageLedgerStore: MessageLedgerStore {
    private let defaults: UserDefaults
    private let key: String

    init(defaults: UserDefaults = .standard, key: String = "watchLink.receivedMessageIds.v1") {
        self.defaults = defaults
        self.key = key
    }

    func load() -> [String: Int] {
        guard let saved = defaults.dictionary(forKey: key) else { return [:] }
        return saved.reduce(into: [:]) { result, entry in
            if let expiration = entry.value as? NSNumber, !entry.key.isEmpty {
                result[entry.key] = expiration.intValue
            }
        }
    }

    func save(_ values: [String: Int]) -> Bool {
        defaults.set(values, forKey: key)
        return true
    }
}

/// Persists message IDs and expiry only so duplicate encrypted commands stay inert after relaunch.
final class MessageIdLedger {
    static let defaultCapacity = 16_384
    private let store: MessageLedgerStore
    private let nowMs: () -> Int
    private let capacity: Int
    private let lock = NSLock()
    private var entries: [String: Int]

    init(store: MessageLedgerStore = UserDefaultsMessageLedgerStore(),
         nowMs: @escaping () -> Int = { Int(Date().timeIntervalSince1970 * 1000) },
         capacity: Int = MessageIdLedger.defaultCapacity) {
        precondition(capacity > 0)
        self.store = store
        self.nowMs = nowMs
        self.capacity = capacity
        self.entries = store.load()
    }

    func claim(_ id: String, expiresAtMs: Int) -> MessageClaim {
        lock.lock()
        defer { lock.unlock() }
        let now = nowMs()
        guard !id.isEmpty, id.utf8.count <= 128, expiresAtMs > now else { return .expired }
        entries = entries.filter { $0.value > now }
        if entries[id] != nil { return .duplicate }
        guard entries.count < capacity else { return .full }
        entries[id] = expiresAtMs
        guard store.save(entries) else {
            entries.removeValue(forKey: id)
            return .persistenceFailure
        }
        return .accepted
    }
}

struct Fragmenter {
    let maxPacket: Int
    func split(_ data: Data) throws -> [Data] {
        guard maxPacket >= 9, data.count <= Wire.maxBytes else { throw Wire.WireError.tooLarge }
        let bodySize = maxPacket - 8
        let count = (data.count + bodySize - 1) / bodySize
        guard count > 0 && count <= 65535 else { throw Wire.WireError.tooLarge }
        let id = UInt32.random(in: UInt32.min...UInt32.max)
        let bytes = [UInt8](data)
        return (0..<count).map { index in
            let start = index * bodySize
            let end = min(bytes.count, start + bodySize)
            let header: [UInt8] = [UInt8((id >> 24) & 255), UInt8((id >> 16) & 255),
                                   UInt8((id >> 8) & 255), UInt8(id & 255),
                                   UInt8((index >> 8) & 255), UInt8(index & 255),
                                   UInt8((count >> 8) & 255), UInt8(count & 255)]
            return Data(header + Array(bytes[start..<end]))
        }
    }
}

final class Reassembler {
    private let maxPendingMessages = 8
    private let now: () -> Date
    private struct Pending { let created: Date; let total: Int; var chunks: [Data?] }
    private var pending: [UInt32: Pending] = [:]

    init(now: @escaping () -> Date = Date.init) {
        self.now = now
    }

    func accept(_ packet: Data) throws -> Data? {
        let bytes = [UInt8](packet)
        guard bytes.count >= 9 else { throw Wire.WireError.invalid }
        let observedAt = now()
        pending = pending.filter { observedAt.timeIntervalSince($0.value.created) < 15 }
        let id = UInt32(bytes[0]) << 24 | UInt32(bytes[1]) << 16 | UInt32(bytes[2]) << 8 | UInt32(bytes[3])
        let index = Int(bytes[4]) << 8 | Int(bytes[5])
        let total = Int(bytes[6]) << 8 | Int(bytes[7])
        guard total > 0, total <= Wire.maxBytes, index < total else { throw Wire.WireError.invalid }
        guard pending[id] != nil || pending.count < maxPendingMessages else { throw Wire.WireError.invalid }
        var item = pending[id] ?? Pending(created: observedAt, total: total, chunks: Array(repeating: nil, count: total))
        guard item.total == total else { throw Wire.WireError.invalid }
        let body = Data(bytes.dropFirst(8))
        if let prior = item.chunks[index], prior != body { throw Wire.WireError.invalid }
        item.chunks[index] = body
        guard item.chunks.compactMap({ $0 }).reduce(0, { $0 + $1.count }) <= Wire.maxBytes else { throw Wire.WireError.tooLarge }
        if item.chunks.contains(where: { $0 == nil }) { pending[id] = item; return nil }
        pending.removeValue(forKey: id)
        return item.chunks.compactMap { $0 }.reduce(Data(), +)
    }
}
