import Foundation

@main
struct WireSmoke {
    static func main() throws {
        let original = Data((0..<4096).map { UInt8($0 % 251) })
        let fragments = try Fragmenter(maxPacket: 20).split(original)
        let receiver = Reassembler()
        var rebuilt: Data?
        for fragment in fragments.reversed() {
            if let full = try receiver.accept(fragment) { rebuilt = full }
        }
        precondition(rebuilt == original)

        let bounded = Reassembler()
        let oversized = Data([0, 0, 0, 1, 0, 0, 32, 1, 1])
        do { _ = try bounded.accept(oversized); preconditionFailure("oversized count accepted") }
        catch Wire.WireError.invalid { }
        for id in 1...8 {
            let partial = Data([0, 0, 0, UInt8(id), 0, 0, 0, 2, 1])
            let result = try bounded.accept(partial)
            precondition(result == nil)
        }
        do {
            let ninth = Data([0, 0, 0, 9, 0, 0, 0, 2, 1])
            _ = try bounded.accept(ninth)
            preconditionFailure("pending state exceeded bound")
        } catch Wire.WireError.invalid { }

        let shared = Data((1...32).map(UInt8.init))
        let first = Data([4] + [UInt8](repeating: 1, count: 32) + [UInt8](repeating: 2, count: 32))
        let second = Data([4] + [UInt8](repeating: 3, count: 32) + [UInt8](repeating: 4, count: 32))
        let one = PairDerivation.derive(shared: shared, ownPublic: first,
                                        ownNonce: Data(repeating: 5, count: 16),
                                        peerPublic: second, peerNonce: Data(repeating: 6, count: 16))
        let two = PairDerivation.derive(shared: shared, ownPublic: second,
                                        ownNonce: Data(repeating: 6, count: 16),
                                        peerPublic: first, peerNonce: Data(repeating: 5, count: 16))
        precondition(one.key.map { String(format: "%02x", $0) }.joined() ==
                     "cb7dde7fa15c24c561f7a7b5d9afd15ddc6220ea8b48cac3b2e029c7d7880a56")
        precondition(one.sas == "548913" && two.sas == one.sas && two.key == one.key)

        let ledgerStore = MemoryLedgerStore()
        var ledgerNow = 10_000
        let firstLedger = MessageIdLedger(store: ledgerStore, nowMs: { ledgerNow })
        precondition(firstLedger.claim("command-1", expiresAtMs: 20_000) == .accepted)
        let restartedLedger = MessageIdLedger(store: ledgerStore, nowMs: { ledgerNow })
        precondition(restartedLedger.claim("command-1", expiresAtMs: 20_000) == .duplicate)
        ledgerNow = 20_000
        precondition(restartedLedger.claim("command-1", expiresAtMs: 20_000) == .expired)
        let expirationMessage = Wire.message("ping", ttlMs: 30_000)
        precondition(Wire.expirationMs(expirationMessage) == (expirationMessage["timestamp"] as! Int) + 30_000)

        var notificationSnapshot = NotificationSnapshotReconciler()
        let snapshotStart = Date(timeIntervalSince1970: 1_700_000_010)
        precondition(notificationSnapshot.begin("snapshot-1", at: snapshotStart))
        precondition(notificationSnapshot.observe(key: "active", snapshotID: "snapshot-1"))
        precondition(!notificationSnapshot.observe(key: "outside", snapshotID: nil))
        let currentNotifications = [
            "active": snapshotStart.addingTimeInterval(-100),
            "stale": snapshotStart.addingTimeInterval(-200),
            "arrived-during-snapshot": snapshotStart.addingTimeInterval(2),
        ]
        precondition(notificationSnapshot.finish("wrong-snapshot", existing: currentNotifications) == nil)
        precondition(notificationSnapshot.finish("snapshot-1", existing: currentNotifications) == ["stale"])

        precondition(SettingsRevisionPolicy.next(previous: 100, now: 99) == 101)
        precondition(SettingsRevisionPolicy.accepts(origin: "galaxy", expectedOrigin: "galaxy",
                                                     revision: 11, lastAccepted: 10, now: 11))
        precondition(!SettingsRevisionPolicy.accepts(origin: "watch", expectedOrigin: "galaxy",
                                                      revision: 11, lastAccepted: 10, now: 11))
        precondition(!SettingsRevisionPolicy.accepts(origin: "galaxy", expectedOrigin: "galaxy",
                                                      revision: 10, lastAccepted: 10, now: 11))
        precondition(WorkoutLiveSamplePolicy.accepts(activity: "running", heartRateBpm: 142,
                                                      timestampMs: 10_000, nowMs: 10_000))
        precondition(!WorkoutLiveSamplePolicy.accepts(activity: "running", heartRateBpm: 299,
                                                       timestampMs: 10_000, nowMs: 10_000))
        precondition(WorkoutLiveSamplePolicy.shouldTransmit(lastSentMs: nil, nowMs: 10_000))
        precondition(!WorkoutLiveSamplePolicy.shouldTransmit(lastSentMs: 9_999, nowMs: 10_000))
        precondition(WorkoutLiveSamplePolicy.shouldTransmit(lastSentMs: 5_000, nowMs: 10_000))

        let source = URL(fileURLWithPath: #filePath)
        let root = source.deletingLastPathComponent().deletingLastPathComponent()
        let fixtureDirectory = root.appendingPathComponent("protocol/fixtures/v1")
        let files = try FileManager.default.contentsOfDirectory(at: fixtureDirectory,
                                                                includingPropertiesForKeys: nil)
            .filter { $0.pathExtension == "json" }.sorted { $0.lastPathComponent < $1.lastPathComponent }
        precondition(files.count >= 18)
        let fixtureTime = Date(timeIntervalSince1970: 1_700_000_000)
        for file in files {
            let message = try Wire.decode(Data(contentsOf: file))
            precondition(Wire.valid(message, now: fixtureTime), "Invalid fixture \(file.lastPathComponent)")
        }
        let unknownType = Wire.message("unknown_v1_message")
        precondition(!Wire.valid(unknownType))
        print("Wire smoke: framing, cross-platform pairing, restart-safe deduplication, and \(files.count) shared JSON fixtures passed")
    }
}

private final class MemoryLedgerStore: MessageLedgerStore {
    private var values: [String: Int] = [:]
    func load() -> [String: Int] { values }
    func save(_ values: [String: Int]) -> Bool { self.values = values; return true }
}
