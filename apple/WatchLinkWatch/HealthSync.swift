import Foundation
import HealthKit

enum HealthSync {
    private struct QuantitySpec {
        let type: HKQuantityType
        let kind: String
        let unit: HKUnit
        let scale: Double
    }

    private struct PendingBatch {
        let kind: String
        let anchorData: Data
        let messages: [[String: Any]]
        let createdAt: Date
        var nextIndex: Int
        var inFlight: Set<String>
    }

    private static let lock = NSLock()
    private static var pendingBatches: [String: PendingBatch] = [:]
    private static var batchForMessage: [String: String] = [:]
    private static let anchorPrefix = "watchLink.health.anchor."
    private static let queryStartKey = "watchLink.health.queryStartMs"
    private static let maxWriteAgeMs: Int64 = 7 * 24 * 60 * 60 * 1000

    static func sync(link: WatchLinkManager, done: @escaping () -> Void) {
        guard HKHealthStore.isHealthDataAvailable() else {
            link.healthStatus = "HealthKit 사용 불가"
            done()
            return
        }

        let quantities: [QuantitySpec] = [
            HKObjectType.quantityType(forIdentifier: .stepCount).map { QuantitySpec(type: $0, kind: "steps", unit: .count(), scale: 1) },
            HKObjectType.quantityType(forIdentifier: .heartRate).map { QuantitySpec(type: $0, kind: "heartRate", unit: .count().unitDivided(by: .minute()), scale: 1) },
            HKObjectType.quantityType(forIdentifier: .distanceWalkingRunning).map { QuantitySpec(type: $0, kind: "distance", unit: .meter(), scale: 1) },
            HKObjectType.quantityType(forIdentifier: .distanceCycling).map { QuantitySpec(type: $0, kind: "cyclingDistance", unit: .meter(), scale: 1) },
            HKObjectType.quantityType(forIdentifier: .activeEnergyBurned).map { QuantitySpec(type: $0, kind: "activeCalories", unit: .kilocalorie(), scale: 1) },
            HKObjectType.quantityType(forIdentifier: .restingHeartRate).map { QuantitySpec(type: $0, kind: "restingHeartRate", unit: .count().unitDivided(by: .minute()), scale: 1) },
            HKObjectType.quantityType(forIdentifier: .vo2Max).map {
                let kilogramMinutes = HKUnit.gramUnit(with: .kilo).unitMultiplied(by: .minute())
                return QuantitySpec(type: $0, kind: "vo2Max",
                                    unit: HKUnit.literUnit(with: .milli).unitDivided(by: kilogramMinutes), scale: 1)
            },
            // HealthKit percentage quantities are fractions from 0.0 to 1.0.
            HKObjectType.quantityType(forIdentifier: .oxygenSaturation).map { QuantitySpec(type: $0, kind: "oxygenSaturation", unit: .percent(), scale: 100) },
        ].compactMap { $0 }
        let sleepType = HKObjectType.categoryType(forIdentifier: .sleepAnalysis)
        let workoutType = HKObjectType.workoutType()
        let readTypes = Set(quantities.map(\.type) + [sleepType, workoutType].compactMap { $0 })
        guard !readTypes.isEmpty else {
            link.healthStatus = "HealthKit 항목을 사용할 수 없습니다"
            done()
            return
        }

        let store = HKHealthStore()
        store.requestAuthorization(toShare: [], read: readTypes) { _, error in
            if let error {
                DispatchQueue.main.async {
                    link.healthStatus = "건강 권한 오류: \(error.localizedDescription)"
                    done()
                }
                return
            }

            let defaults = UserDefaults.standard
            let startMs: Int64
            if defaults.object(forKey: queryStartKey) == nil {
                startMs = Int64(Date().addingTimeInterval(-30 * 24 * 3600).timeIntervalSince1970 * 1000)
                defaults.set(startMs, forKey: queryStartKey)
            } else {
                startMs = defaults.object(forKey: queryStartKey) as? Int64 ??
                    Int64(Date().addingTimeInterval(-30 * 24 * 3600).timeIntervalSince1970 * 1000)
            }
            let predicate = HKQuery.predicateForSamples(
                withStart: Date(timeIntervalSince1970: Double(startMs) / 1000), end: nil, options: [])
            let writeCutoffMs = Int64(Date().timeIntervalSince1970 * 1000) - maxWriteAgeMs
            let group = DispatchGroup()
            let resultLock = NSLock()
            var queryErrors: [String] = []
            var queuedCount = 0

            for spec in quantities {
                group.enter()
                let query = HKAnchoredObjectQuery(type: spec.type, predicate: predicate,
                                                  anchor: loadAnchor(for: spec.kind), limit: 500) {
                    _, samples, deleted, newAnchor, queryError in
                    DispatchQueue.main.async {
                        defer { group.leave() }
                        guard queryError == nil, let newAnchor,
                              let anchorData = try? NSKeyedArchiver.archivedData(
                                withRootObject: newAnchor, requiringSecureCoding: true) else {
                            resultLock.lock(); queryErrors.append("\(spec.kind) 조회 실패"); resultLock.unlock()
                            return
                        }
                        var messages: [[String: Any]] = []
                        for sample in samples ?? [] {
                            guard let quantity = sample as? HKQuantitySample else { continue }
                            let sampleStartMs = Int64(quantity.startDate.timeIntervalSince1970 * 1000)
                            let sampleEndMs = Int64(quantity.endDate.timeIntervalSince1970 * 1000)
                            guard sampleStartMs >= writeCutoffMs else { continue }
                            messages.append(Wire.message("health", [
                                "operation": "upsert",
                                "kind": spec.kind,
                                "sourceId": quantity.uuid.uuidString,
                                "startMs": Int(sampleStartMs),
                                "endMs": Int(sampleEndMs),
                                "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: quantity.startDate),
                                "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: quantity.endDate),
                                "value": quantity.quantity.doubleValue(for: spec.unit) * spec.scale,
                                "sourceName": quantity.sourceRevision.source.name,
                                "deviceModel": quantity.device?.model ?? "unknown",
                                "manufacturer": quantity.device?.manufacturer ?? "unknown",
                                "recordVersion": Int64(Date().timeIntervalSince1970 * 1000)
                            ], ttlMs: 604_800_000))
                        }
                        messages += (deleted ?? []).map {
                            Wire.message("health", [
                                "operation": "delete", "kind": spec.kind, "sourceId": $0.uuid.uuidString
                            ], ttlMs: 604_800_000)
                        }
                        enqueue(messages, kind: spec.kind, anchorData: anchorData,
                                link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                    }
                }
                store.execute(query)
            }

            if let sleepType {
                group.enter()
                let query = HKAnchoredObjectQuery(type: sleepType, predicate: predicate,
                                                  anchor: loadAnchor(for: "sleepSession"), limit: 500) {
                    _, samples, deleted, newAnchor, queryError in
                    DispatchQueue.main.async {
                        defer { group.leave() }
                        guard queryError == nil, let newAnchor,
                              let anchorData = try? NSKeyedArchiver.archivedData(
                                withRootObject: newAnchor, requiringSecureCoding: true) else {
                            resultLock.lock(); queryErrors.append("수면 조회 실패"); resultLock.unlock()
                            return
                        }
                        var messages: [[String: Any]] = []
                        for sample in samples ?? [] {
                            guard let category = sample as? HKCategorySample,
                                  let stage = sleepStage(category.value) else { continue }
                            let startMs = Int64(category.startDate.timeIntervalSince1970 * 1000)
                            let endMs = Int64(category.endDate.timeIntervalSince1970 * 1000)
                            guard startMs >= writeCutoffMs else { continue }
                            messages.append(Wire.message("health", [
                                "operation": "upsert", "kind": "sleepSession",
                                "sourceId": category.uuid.uuidString,
                                "startMs": Int(startMs),
                                "endMs": Int(endMs), "stage": stage,
                                "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: category.startDate),
                                "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: category.endDate),
                                "sourceName": category.sourceRevision.source.name,
                                "deviceModel": category.device?.model ?? "unknown",
                                "manufacturer": category.device?.manufacturer ?? "unknown",
                                "recordVersion": Int64(Date().timeIntervalSince1970 * 1000)
                            ], ttlMs: 604_800_000))
                        }
                        messages += (deleted ?? []).map {
                            Wire.message("health", [
                                "operation": "delete", "kind": "sleepSession", "sourceId": $0.uuid.uuidString
                            ], ttlMs: 604_800_000)
                        }
                        enqueue(messages, kind: "sleepSession", anchorData: anchorData,
                                link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                    }
                }
                store.execute(query)
            }

            group.enter()
            let workoutQuery = HKAnchoredObjectQuery(type: workoutType, predicate: predicate,
                                                      anchor: loadAnchor(for: "workout"), limit: 500) {
                _, samples, deleted, newAnchor, queryError in
                DispatchQueue.main.async {
                    defer { group.leave() }
                    guard queryError == nil, let newAnchor,
                          let anchorData = try? NSKeyedArchiver.archivedData(
                            withRootObject: newAnchor, requiringSecureCoding: true) else {
                        resultLock.lock(); queryErrors.append("운동 조회 실패"); resultLock.unlock()
                        return
                    }
                    var messages: [[String: Any]] = []
                    for sample in samples ?? [] {
                        guard let workout = sample as? HKWorkout else { continue }
                        let startMs = Int64(workout.startDate.timeIntervalSince1970 * 1000)
                        let endMs = Int64(workout.endDate.timeIntervalSince1970 * 1000)
                        guard startMs >= writeCutoffMs else { continue }
                        messages.append(Wire.message("health", [
                            "operation": "upsert", "kind": "workout",
                            "sourceId": workout.uuid.uuidString,
                            "startMs": Int(startMs),
                            "endMs": Int(endMs), "exerciseType": exerciseType(workout.workoutActivityType),
                            "title": workout.workoutActivityType.name,
                            "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: workout.startDate),
                            "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: workout.endDate),
                            "sourceName": workout.sourceRevision.source.name,
                            "deviceModel": workout.device?.model ?? "unknown",
                            "manufacturer": workout.device?.manufacturer ?? "unknown",
                            "recordVersion": Int64(Date().timeIntervalSince1970 * 1000)
                        ], ttlMs: 604_800_000))
                    }
                    messages += (deleted ?? []).map {
                        Wire.message("health", [
                            "operation": "delete", "kind": "workout", "sourceId": $0.uuid.uuidString
                        ], ttlMs: 604_800_000)
                    }
                    enqueue(messages, kind: "workout", anchorData: anchorData,
                            link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                }
            }
            store.execute(workoutQuery)

            group.notify(queue: .main) {
                resultLock.lock()
                let errors = queryErrors
                let count = queuedCount
                resultLock.unlock()
                if errors.isEmpty {
                    link.healthStatus = count == 0
                        ? "새 건강 기록 없음 · 마지막 동기화 확인"
                        : "\(count)건 전송 · Health Connect ACK 대기"
                } else {
                    link.healthStatus = errors.joined(separator: " · ")
                }
                done()
            }
        }
    }

    @discardableResult
    static func connectionLost() -> Bool {
        lock.lock()
        let hadPending = !pendingBatches.isEmpty
        pendingBatches.removeAll()
        batchForMessage.removeAll()
        lock.unlock()
        return hadPending
    }

    static func acknowledge(_ payload: [String: Any], link: WatchLinkManager) {
        guard let messageId = payload["for"] as? String,
              let status = payload["status"] as? String else { return }
        lock.lock()
        guard let batchId = batchForMessage[messageId], var batch = pendingBatches[batchId] else {
            lock.unlock()
            return
        }
        if status != "applied" && status != "deleted" {
            let detail = payload["detail"] as? String ?? "Health Connect 쓰기 실패"
            removeBatch(batchId)
            lock.unlock()
            DispatchQueue.main.async { link.healthStatus = "\(batch.kind) 동기화 실패 · \(detail)" }
            return
        }
        batch.inFlight.remove(messageId)
        batchForMessage.removeValue(forKey: messageId)
        if batch.nextIndex == batch.messages.count && batch.inFlight.isEmpty {
            pendingBatches.removeValue(forKey: batchId)
            saveAnchor(batch.anchorData, for: batch.kind)
            lock.unlock()
            DispatchQueue.main.async { link.healthStatus = "\(batch.messages.count)건 · Health Connect 반영 확인" }
        } else {
            pendingBatches[batchId] = batch
            lock.unlock()
            pump(batchId, link: link)
        }
    }

    private static func enqueue(_ messages: [[String: Any]], kind: String, anchorData: Data,
                                link: WatchLinkManager, queuedCount: inout Int,
                                queryErrors: inout [String]) {
        guard !messages.isEmpty else {
            saveAnchor(anchorData, for: kind)
            return
        }
        guard let batchId = register(messages: messages, kind: kind, anchorData: anchorData) else {
            queryErrors.append("\(kind) 전송 준비 실패")
            return
        }
        queuedCount += messages.count
        pump(batchId, link: link)
    }

    private static func loadAnchor(for kind: String) -> HKQueryAnchor? {
        guard let data = UserDefaults.standard.data(forKey: anchorPrefix + kind) else { return nil }
        return try? NSKeyedUnarchiver.unarchivedObject(ofClass: HKQueryAnchor.self, from: data)
    }

    private static func saveAnchor(_ data: Data, for kind: String) {
        UserDefaults.standard.set(data, forKey: anchorPrefix + kind)
    }

    private static func register(messages: [[String: Any]], kind: String, anchorData: Data) -> String? {
        let ids = messages.compactMap { $0["id"] as? String }
        guard ids.count == messages.count, !ids.isEmpty else { return nil }
        lock.lock()
        expireOldBatches()
        let batchId = UUID().uuidString
        pendingBatches[batchId] = PendingBatch(kind: kind, anchorData: anchorData, messages: messages,
                                               createdAt: Date(), nextIndex: 0, inFlight: [])
        lock.unlock()
        return batchId
    }

    private static func pump(_ batchId: String, link: WatchLinkManager) {
        while true {
            lock.lock()
            guard var batch = pendingBatches[batchId], batch.inFlight.count < 8,
                  batch.nextIndex < batch.messages.count,
                  let id = batch.messages[batch.nextIndex]["id"] as? String else {
                lock.unlock()
                return
            }
            let message = batch.messages[batch.nextIndex]
            batch.nextIndex += 1
            batch.inFlight.insert(id)
            pendingBatches[batchId] = batch
            batchForMessage[id] = batchId
            lock.unlock()
            guard link.sendHealthMessage(message) else {
                lock.lock()
                removeBatch(batchId)
                lock.unlock()
                DispatchQueue.main.async { link.healthStatus = "\(batch.kind) 전송 대기 · 다시 동기화해 주세요" }
                return
            }
        }
    }

    private static func expireOldBatches() {
        let expired = pendingBatches.filter { Date().timeIntervalSince($0.value.createdAt) > 24 * 3600 }.map(\.key)
        for id in expired { removeBatch(id) }
    }

    private static func removeBatch(_ batchId: String) {
        guard let batch = pendingBatches.removeValue(forKey: batchId) else { return }
        for message in batch.messages {
            if let id = message["id"] as? String { batchForMessage.removeValue(forKey: id) }
        }
    }

    private static func sleepStage(_ value: Int) -> String? {
        switch value {
        case HKCategoryValueSleepAnalysis.inBed.rawValue: return "inBed"
        case HKCategoryValueSleepAnalysis.awake.rawValue: return "awake"
        case HKCategoryValueSleepAnalysis.asleepUnspecified.rawValue: return "sleeping"
        case HKCategoryValueSleepAnalysis.asleepCore.rawValue: return "light"
        case HKCategoryValueSleepAnalysis.asleepDeep.rawValue: return "deep"
        case HKCategoryValueSleepAnalysis.asleepREM.rawValue: return "rem"
        default: return nil
        }
    }

    private static func exerciseType(_ value: HKWorkoutActivityType) -> String {
        switch value {
        case .walking: return "walking"
        case .running: return "running"
        case .cycling: return "cycling"
        case .hiking: return "hiking"
        case .swimming: return "swimming"
        case .yoga: return "yoga"
        case .dance: return "dance"
        case .rowing: return "rowing"
        case .elliptical: return "elliptical"
        case .traditionalStrengthTraining: return "strengthTraining"
        case .functionalStrengthTraining: return "strengthTraining"
        case .highIntensityIntervalTraining: return "hiit"
        default: return "other"
        }
    }
}

private extension HKWorkoutActivityType {
    var name: String {
        switch self {
        case .walking: return "걷기"
        case .running: return "달리기"
        case .cycling: return "자전거"
        case .hiking: return "하이킹"
        case .swimming: return "수영"
        case .yoga: return "요가"
        case .dance: return "댄스"
        case .rowing: return "로잉"
        case .elliptical: return "일립티컬"
        case .traditionalStrengthTraining, .functionalStrengthTraining: return "근력 운동"
        case .highIntensityIntervalTraining: return "인터벌 트레이닝"
        default: return "운동"
        }
    }
}
