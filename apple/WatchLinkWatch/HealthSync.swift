import Foundation
import HealthKit
import CoreLocation
import Combine
import WatchKit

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
    private static let backgroundLock = NSLock()
    private static let automaticSyncKey = "watchLink.health.automaticSyncEnabled"
    private static var pendingBatches: [String: PendingBatch] = [:]
    private static var batchForMessage: [String: String] = [:]
    private static var backgroundStore: HKHealthStore?
    private static var observerQueries: [HKObserverQuery] = []
    private static let anchorPrefix = "watchLink.health.anchor."
    private static let queryStartKey = "watchLink.health.queryStartMs"
    private static let includeWorkoutRoutesKey = "watchLink.health.includeWorkoutRoutes"

    static var workoutRoutesEnabled: Bool {
        UserDefaults.standard.bool(forKey: includeWorkoutRoutesKey)
    }

    static func setWorkoutRoutesEnabled(_ enabled: Bool) {
        UserDefaults.standard.set(enabled, forKey: includeWorkoutRoutesKey)
    }

    static var automaticSyncEnabled: Bool {
        UserDefaults.standard.bool(forKey: automaticSyncKey)
    }

    static func setAutomaticSync(_ enabled: Bool, link: WatchLinkManager,
                                 completion: @escaping (Bool, String) -> Void) {
        guard HKHealthStore.isHealthDataAvailable() else {
            completion(false, "HealthKit 사용 불가")
            return
        }
        let types = syncReadSampleTypes()
        let store = HKHealthStore()
        if !enabled {
            UserDefaults.standard.set(false, forKey: automaticSyncKey)
            backgroundLock.lock()
            let activeStore = backgroundStore ?? store
            let queries = observerQueries
            backgroundStore = nil
            observerQueries.removeAll()
            backgroundLock.unlock()
            queries.forEach { activeStore.stop($0) }
            for type in types { activeStore.disableBackgroundDelivery(for: type) { _, _ in } }
            completion(true, "자동 건강 동기화가 꺼졌습니다")
            return
        }

        store.requestAuthorization(toShare: [], read: Set<HKObjectType>(types.map { $0 as HKObjectType })) { _, error in
            if let error {
                DispatchQueue.main.async { completion(false, "건강 권한 오류: \(error.localizedDescription)") }
                return
            }
            let group = DispatchGroup()
            let failureLock = NSLock()
            var failures: [String] = []
            for type in types {
                group.enter()
                store.enableBackgroundDelivery(for: type, frequency: .hourly) { success, deliveryError in
                    if !success {
                        failureLock.lock()
                        failures.append(deliveryError?.localizedDescription ?? "백그라운드 전달 권한 없음")
                        failureLock.unlock()
                    }
                    group.leave()
                }
            }
            group.notify(queue: .main) {
                failureLock.lock()
                let errorMessage = failures.first
                failureLock.unlock()
                guard errorMessage == nil else {
                    for type in types { store.disableBackgroundDelivery(for: type) { _, _ in } }
                    UserDefaults.standard.set(false, forKey: automaticSyncKey)
                    completion(false, "자동 전달을 설정하지 못했습니다: \(errorMessage!)")
                    return
                }
                UserDefaults.standard.set(true, forKey: automaticSyncKey)
                attachObserverQueries(link: link, store: store, types: types)
                completion(true, "자동 동기화 사용 · HealthKit은 대략 시간 단위로 전달할 수 있습니다")
            }
        }
    }

    static func restoreAutomaticSync(link: WatchLinkManager) {
        guard automaticSyncEnabled, HKHealthStore.isHealthDataAvailable() else { return }
        attachObserverQueries(link: link, store: HKHealthStore(), types: syncReadSampleTypes())
    }

    static func syncIfAutomatic(link: WatchLinkManager) {
        guard automaticSyncEnabled else { return }
        sync(link: link) { }
    }

    private static func attachObserverQueries(link: WatchLinkManager, store: HKHealthStore,
                                              types: [HKSampleType]) {
        backgroundLock.lock()
        guard observerQueries.isEmpty else {
            backgroundLock.unlock()
            return
        }
        backgroundStore = store
        let queries = types.map { type in
            HKObserverQuery(sampleType: type, predicate: nil) { _, completion, error in
                guard error == nil else {
                    DispatchQueue.main.async { link.healthStatus = "HealthKit 백그라운드 조회 오류" }
                    completion()
                    return
                }
                guard link.isPaired else {
                    completion()
                    return
                }
                sync(link: link) { completion() }
            }
        }
        observerQueries = queries
        backgroundLock.unlock()
        queries.forEach { store.execute($0) }
    }

    private static func syncReadSampleTypes() -> [HKSampleType] {
        let quantityTypes: [HKQuantityTypeIdentifier] = [
            .stepCount, .heartRate, .distanceWalkingRunning, .distanceCycling,
            .activeEnergyBurned, .restingHeartRate, .vo2Max, .oxygenSaturation,
        ]
        var types: [HKSampleType] = quantityTypes.compactMap { HKObjectType.quantityType(forIdentifier: $0) }
        if let sleep = HKObjectType.categoryType(forIdentifier: .sleepAnalysis) { types.append(sleep) }
        types.append(HKObjectType.workoutType())
        return types
    }

    static func readLatestSdnn(link: WatchLinkManager) {
        guard HKHealthStore.isHealthDataAvailable(),
              let type = HKObjectType.quantityType(forIdentifier: .heartRateVariabilitySDNN) else {
            link.hrvSdnnStatus = "이 워치에서 HRV SDNN을 사용할 수 없습니다"
            return
        }
        let store = HKHealthStore()
        store.requestAuthorization(toShare: [], read: [type]) { _, error in
            if let error {
                DispatchQueue.main.async { link.hrvSdnnStatus = "HealthKit 오류: \(error.localizedDescription)" }
                return
            }
            let predicate = HKQuery.predicateForSamples(
                withStart: Date().addingTimeInterval(-30 * 24 * 60 * 60), end: nil, options: [])
            let query = HKSampleQuery(sampleType: type, predicate: predicate, limit: 1,
                                      sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierEndDate, ascending: false)]) {
                _, samples, queryError in
                DispatchQueue.main.async {
                    guard queryError == nil,
                          let sample = (samples as? [HKQuantitySample])?.first else {
                        link.hrvSdnnValue = nil
                        link.hrvSdnnAt = nil
                        link.hrvSdnnStatus = "최근 30일 기록이 없거나 HealthKit 읽기 권한이 꺼져 있습니다"
                        return
                    }
                    let value = sample.quantity.doubleValue(for: HKUnit.secondUnit(with: .milli))
                    guard value.isFinite, value > 0, value <= 1000 else {
                        link.hrvSdnnStatus = "SDNN 기록 형식을 확인할 수 없습니다"
                        return
                    }
                    link.hrvSdnnValue = value
                    link.hrvSdnnAt = sample.endDate
                    link.hrvSdnnStatus = "HealthKit SDNN · 최근 30일의 마지막 기록"
                }
            }
            store.execute(query)
        }
    }

    static func readLatestECG(link: WatchLinkManager) {
        guard HKHealthStore.isHealthDataAvailable() else {
            link.ecgStatus = "HealthKit 사용 불가"
            return
        }
        let type = HKObjectType.electrocardiogramType()
        let store = HKHealthStore()
        store.requestAuthorization(toShare: [], read: [type]) { _, error in
            if let error {
                DispatchQueue.main.async { link.ecgStatus = "HealthKit 오류: \(error.localizedDescription)" }
                return
            }
            let predicate = HKQuery.predicateForSamples(
                withStart: Date().addingTimeInterval(-30 * 24 * 60 * 60), end: nil, options: [])
            let query = HKSampleQuery(sampleType: type, predicate: predicate, limit: 1,
                                      sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierEndDate, ascending: false)]) {
                _, samples, queryError in
                DispatchQueue.main.async {
                    guard queryError == nil,
                          let sample = (samples as? [HKElectrocardiogram])?.first else {
                        link.ecgStatus = "최근 30일 기록이 없거나 HealthKit 읽기 권한이 꺼져 있습니다"
                        return
                    }
                    link.ecgStatus = "\(Self.ecgLabel(sample.classification)) · \(sample.endDate.formatted(date: .abbreviated, time: .shortened))"
                }
            }
            store.execute(query)
        }
    }

    private static func ecgLabel(_ classification: HKElectrocardiogram.Classification) -> String {
        switch classification {
        case .sinusRhythm: "Apple 분류 · 동율동"
        case .atrialFibrillation: "Apple 분류 · 심방세동 신호"
        case .inconclusiveHighHeartRate: "Apple 분류 · 심박이 높아 판정 불가"
        case .inconclusiveLowHeartRate: "Apple 분류 · 심박이 낮아 판정 불가"
        case .inconclusivePoorReading: "Apple 분류 · 기록 품질 부족"
        case .inconclusiveOther: "Apple 분류 · 판정 불가"
        case .unrecognized: "Apple 분류 · 인식할 수 없음"
        case .notSet: "Apple 분류 · 결과 미설정"
        @unknown default: "Apple 분류 · 새 결과 유형"
        }
    }

    static func sync(link: WatchLinkManager, includeWorkoutRoutes: Bool = false, windowDays: Int = 7,
                     done: @escaping () -> Void) {
        guard HKHealthStore.isHealthDataAvailable() else {
            link.healthStatus = "HealthKit 사용 불가"
            done()
            return
        }

        let syncWindowDays = windowDays == 30 ? 30 : 7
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
        var readTypes = Set(quantities.map(\.type) + [sleepType, workoutType].compactMap { $0 })
        if includeWorkoutRoutes { readTypes.insert(HKSeriesType.workoutRoute()) }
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

            let startMs = queryStartMs(for: syncWindowDays)
            let predicate = HKQuery.predicateForSamples(
                withStart: Date(timeIntervalSince1970: Double(startMs) / 1000), end: nil, options: [])
            let writeCutoffMs = Int64(Date().timeIntervalSince1970 * 1000) -
                Int64(syncWindowDays) * 24 * 60 * 60 * 1000
            let group = DispatchGroup()
            let resultLock = NSLock()
            var queryErrors: [String] = []
            var queuedCount = 0

            for spec in quantities {
                group.enter()
                let syncAnchorKey = anchorKey(for: spec.kind, windowDays: syncWindowDays)
                let query = HKAnchoredObjectQuery(type: spec.type, predicate: predicate,
                                                  anchor: loadAnchor(for: syncAnchorKey), limit: 500) {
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
                                "syncWindowDays": syncWindowDays,
                                "sourceName": quantity.sourceRevision.source.name,
                                "deviceModel": quantity.device?.model ?? "unknown",
                                "manufacturer": quantity.device?.manufacturer ?? "unknown",
                                "recordVersion": HealthRecordVersionPolicy.resolve(
                                    quantity.metadata?[HKMetadataKeySyncVersion])
                            ], ttlMs: 604_800_000))
                        }
                        messages += (deleted ?? []).map {
                            Wire.message("health", [
                                "operation": "delete", "kind": spec.kind, "sourceId": $0.uuid.uuidString
                            ], ttlMs: 604_800_000)
                        }
                        enqueue(messages, kind: syncAnchorKey, anchorData: anchorData,
                                link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                    }
                }
                store.execute(query)
            }

            if let sleepType {
                group.enter()
                let syncAnchorKey = anchorKey(for: "sleepSession", windowDays: syncWindowDays)
                let query = HKAnchoredObjectQuery(type: sleepType, predicate: predicate,
                                                  anchor: loadAnchor(for: syncAnchorKey), limit: 500) {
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
                                "syncWindowDays": syncWindowDays,
                                "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: category.startDate),
                                "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: category.endDate),
                                "sourceName": category.sourceRevision.source.name,
                                "deviceModel": category.device?.model ?? "unknown",
                                "manufacturer": category.device?.manufacturer ?? "unknown",
                                "recordVersion": HealthRecordVersionPolicy.resolve(
                                    category.metadata?[HKMetadataKeySyncVersion])
                            ], ttlMs: 604_800_000))
                        }
                        messages += (deleted ?? []).map {
                            Wire.message("health", [
                                "operation": "delete", "kind": "sleepSession", "sourceId": $0.uuid.uuidString
                            ], ttlMs: 604_800_000)
                        }
                        enqueue(messages, kind: syncAnchorKey, anchorData: anchorData,
                                link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                    }
                }
                store.execute(query)
            }

            group.enter()
            let workoutAnchorKey = anchorKey(for: "workout", windowDays: syncWindowDays)
            let workoutQuery = HKAnchoredObjectQuery(type: workoutType, predicate: predicate,
                                                      anchor: loadAnchor(for: workoutAnchorKey), limit: 500) {
                _, samples, deleted, newAnchor, queryError in
                DispatchQueue.main.async {
                    guard queryError == nil, let newAnchor,
                          let anchorData = try? NSKeyedArchiver.archivedData(
                            withRootObject: newAnchor, requiringSecureCoding: true) else {
                        resultLock.lock(); queryErrors.append("운동 조회 실패"); resultLock.unlock()
                        group.leave()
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
                            "syncWindowDays": syncWindowDays,
                            "title": workout.workoutActivityType.name,
                            "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: workout.startDate),
                            "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: workout.endDate),
                            "sourceName": workout.sourceRevision.source.name,
                            "deviceModel": workout.device?.model ?? "unknown",
                            "manufacturer": workout.device?.manufacturer ?? "unknown",
                            "recordVersion": HealthRecordVersionPolicy.resolve(
                                workout.metadata?[HKMetadataKeySyncVersion])
                        ], ttlMs: 604_800_000))
                    }
                    messages += (deleted ?? []).map {
                        Wire.message("health", [
                            "operation": "delete", "kind": "workout", "sourceId": $0.uuid.uuidString
                        ], ttlMs: 604_800_000)
                    }
                    guard includeWorkoutRoutes else {
                        enqueue(messages, kind: workoutAnchorKey, anchorData: anchorData,
                                link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                        group.leave()
                        return
                    }
                    fetchWorkoutRouteMessages(store: store, predicate: predicate,
                                              writeCutoffMs: writeCutoffMs, syncWindowDays: syncWindowDays) {
                        routeMessages, routeError in
                        DispatchQueue.main.async {
                            guard routeError == nil, let routeMessages else {
                                resultLock.lock(); queryErrors.append(routeError ?? "운동 경로 조회 실패"); resultLock.unlock()
                                group.leave()
                                return
                            }
                            let routeSourceIDs = Set(routeMessages.compactMap {
                                (($0["payload"] as? [String: Any])?["sourceId"] as? String)
                            })
                            messages.removeAll {
                                guard let payload = $0["payload"] as? [String: Any],
                                      payload["kind"] as? String == "workout",
                                      payload["operation"] as? String == "upsert",
                                      let sourceID = payload["sourceId"] as? String else { return false }
                                return routeSourceIDs.contains(sourceID)
                            }
                            messages += routeMessages
                            enqueue(messages, kind: workoutAnchorKey, anchorData: anchorData,
                                    link: link, queuedCount: &queuedCount, queryErrors: &queryErrors)
                            group.leave()
                        }
                    }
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

    private static func fetchWorkoutRouteMessages(store: HKHealthStore, predicate: NSPredicate,
                                                   writeCutoffMs: Int64, syncWindowDays: Int,
                                                   completion: @escaping ([[String: Any]]?, String?) -> Void) {
        let query = HKSampleQuery(sampleType: HKObjectType.workoutType(), predicate: predicate,
                                  limit: 500, sortDescriptors: nil) { _, samples, error in
            guard error == nil else { completion(nil, "최근 운동 조회 실패"); return }
            let workouts = (samples as? [HKWorkout] ?? []).sorted { $0.startDate < $1.startDate }
            var messages: [[String: Any]] = []
            func process(_ index: Int) {
                guard index < workouts.count else { completion(messages, nil); return }
                let workout = workouts[index]
                fetchWorkoutRoutePoints(store: store, workout: workout) { points, routeError in
                    if let routeError { completion(nil, routeError); return }
                    if let points, workout.startDate.timeIntervalSince1970 * 1000 >= Double(writeCutoffMs) {
                        messages.append(Wire.message("health", [
                            "operation": "upsert", "kind": "workout",
                            "sourceId": workout.uuid.uuidString,
                            "startMs": Int(workout.startDate.timeIntervalSince1970 * 1000),
                            "endMs": Int(workout.endDate.timeIntervalSince1970 * 1000),
                            "syncWindowDays": syncWindowDays,
                            "exerciseType": exerciseType(workout.workoutActivityType),
                            "title": workout.workoutActivityType.name,
                            "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: workout.startDate),
                            "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: workout.endDate),
                            "sourceName": workout.sourceRevision.source.name,
                            "deviceModel": workout.device?.model ?? "unknown",
                            "manufacturer": workout.device?.manufacturer ?? "unknown",
                            "recordVersion": HealthRecordVersionPolicy.resolve(
                                workout.metadata?[HKMetadataKeySyncVersion]),
                            "routePoints": points,
                        ], ttlMs: 604_800_000))
                    }
                    process(index + 1)
                }
            }
            process(0)
        }
        store.execute(query)
    }

    private static func fetchWorkoutRoutePoints(store: HKHealthStore, workout: HKWorkout,
                                                 completion: @escaping ([[Any]]?, String?) -> Void) {
        let routeType = HKSeriesType.workoutRoute()
        let query = HKAnchoredObjectQuery(type: routeType,
                                          predicate: HKQuery.predicateForObjects(from: workout),
                                          anchor: nil, limit: HKObjectQueryNoLimit) { _, samples, _, _, error in
            guard error == nil else { completion(nil, "운동 경로 읽기 실패"); return }
            let routes = samples as? [HKWorkoutRoute] ?? []
            guard !routes.isEmpty else { completion(nil, nil); return }
            var allLocations: [CLLocation] = []
            func processRoute(_ index: Int) {
                guard index < routes.count else {
                    let start = workout.startDate
                    let end = workout.endDate
                    let valid = allLocations.sorted { $0.timestamp < $1.timestamp }.filter { location in
                        location.timestamp >= start && location.timestamp <= end &&
                            location.horizontalAccuracy >= 0 &&
                            location.coordinate.latitude.isFinite && location.coordinate.longitude.isFinite &&
                            (-90...90).contains(location.coordinate.latitude) &&
                            (-180...180).contains(location.coordinate.longitude)
                    }
                    guard valid.count >= 2 else { completion(nil, nil); return }
                    let sampleCount = min(64, valid.count)
                    let points: [[Any]] = (0..<sampleCount).map { index in
                        let offset = sampleCount == 1 ? 0 : index * (valid.count - 1) / (sampleCount - 1)
                        let location = valid[offset]
                        let altitude: Any = location.verticalAccuracy >= 0 && location.altitude.isFinite
                            ? location.altitude : NSNull()
                        return [Int(location.timestamp.timeIntervalSince1970 * 1000),
                                location.coordinate.latitude, location.coordinate.longitude, altitude]
                    }
                    completion(points, nil)
                    return
                }
                var locations: [CLLocation] = []
                let routeQuery = HKWorkoutRouteQuery(route: routes[index]) { _, batch, done, error in
                    if error != nil { completion(nil, "운동 경로 좌표 조회 실패"); return }
                    if let batch { locations.append(contentsOf: batch) }
                    guard done else { return }
                    allLocations.append(contentsOf: locations)
                    processRoute(index + 1)
                }
                store.execute(routeQuery)
            }
            processRoute(0)
        }
        store.execute(query)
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

    private static func anchorKey(for kind: String, windowDays: Int) -> String {
        // Preserve the existing seven-day anchors so upgraded installs continue incrementally.
        windowDays == 7 ? kind : "\(kind).window\(windowDays)"
    }

    private static func queryStartMs(for windowDays: Int) -> Int64 {
        let defaults = UserDefaults.standard
        let key = windowDays == 7 ? queryStartKey : "\(queryStartKey).window\(windowDays)"
        if let saved = defaults.object(forKey: key) as? NSNumber { return saved.int64Value }
        let startMs = Int64(Date().timeIntervalSince1970 * 1000) -
            Int64(windowDays) * 24 * 60 * 60 * 1000
        defaults.set(startMs, forKey: key)
        return startMs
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

enum WatchLinkWorkoutKind: String, CaseIterable, Identifiable, Hashable {
    case walking, running, cycling, other
    var id: String { rawValue }
    var title: String {
        switch self {
        case .walking: "걷기"
        case .running: "달리기"
        case .cycling: "자전거"
        case .other: "기타"
        }
    }
    var activityType: HKWorkoutActivityType {
        switch self {
        case .walking: .walking
        case .running: .running
        case .cycling: .cycling
        case .other: .other
        }
    }
}

final class WatchLiveWorkoutController: NSObject, ObservableObject,
    HKWorkoutSessionDelegate, HKLiveWorkoutBuilderDelegate {
    static let shared = WatchLiveWorkoutController()

    @Published private(set) var isActive = false
    @Published private(set) var isPaused = false
    @Published private(set) var activity = WatchLinkWorkoutKind.running
    @Published private(set) var heartRateBpm: Int?
    @Published private(set) var status = "운동 시작 전"

    private let healthStore = HKHealthStore()
    private var session: HKWorkoutSession?
    private var builder: HKLiveWorkoutBuilder?
    private weak var link: WatchLinkManager?
    private var lastTransmittedHeartRateAtMs: Int64?
    private var finishing = false

    func attach(link: WatchLinkManager) {
        self.link = link
    }

    func start(activity: WatchLinkWorkoutKind, outdoors: Bool, link: WatchLinkManager) {
        guard session == nil else { status = "이미 운동 세션이 실행 중입니다"; return }
        guard HKHealthStore.isHealthDataAvailable(),
              let heartRateType = HKObjectType.quantityType(forIdentifier: .heartRate) else {
            status = "이 워치에서 HealthKit 운동 측정을 사용할 수 없습니다"
            return
        }
        self.link = link
        self.activity = activity
        status = "HealthKit 권한 확인 중…"
        healthStore.requestAuthorization(toShare: [HKObjectType.workoutType()], read: [heartRateType]) { [weak self] _, error in
            DispatchQueue.main.async {
                guard let self else { return }
                if let error {
                    self.status = "운동 권한 오류: \(error.localizedDescription)"
                    return
                }
                guard self.healthStore.authorizationStatus(for: HKObjectType.workoutType()) == .sharingAuthorized else {
                    self.status = "운동 기록 저장 권한을 허용해 주세요"
                    return
                }
                self.createSession(activity: activity, outdoors: outdoors)
            }
        }
    }

    func pauseOrResume() {
        guard let session else { return }
        if isPaused { session.resume() } else { session.pause() }
    }

    func stop() {
        guard isActive, !finishing else { return }
        status = "운동 마무리 중…"
        session?.stopActivity(with: Date())
    }

    func recoverActiveWorkout() {
        guard session == nil, HKHealthStore.isHealthDataAvailable() else { return }
        healthStore.recoverActiveWorkoutSession { [weak self] recovered, error in
            guard let self else { return }
            if let error {
                DispatchQueue.main.async { self.status = "운동 복구 오류: \(error.localizedDescription)" }
                return
            }
            guard let recovered else { return }
            DispatchQueue.main.async {
                self.session = recovered
                self.activity = WatchLinkWorkoutKind(rawValue: Self.activityName(recovered.workoutConfiguration.activityType)) ?? .other
                self.attach(recovered)
                self.isActive = recovered.state == .running || recovered.state == .paused || recovered.state == .stopped
                self.isPaused = recovered.state == .paused
                self.status = "HealthKit 운동 세션 복구됨"
                self.link?.sendWorkoutLive(action: self.isPaused ? "pause" : "resume",
                                            activity: self.activity.rawValue, heartRateBpm: nil, timestamp: Date())
                if recovered.state == .stopped { self.finish(recovered.endDate ?? Date()) }
            }
        }
    }

    private func createSession(activity: WatchLinkWorkoutKind, outdoors: Bool) {
        let configuration = HKWorkoutConfiguration()
        configuration.activityType = activity.activityType
        configuration.locationType = outdoors ? .outdoor : .indoor
        do {
            let newSession = try HKWorkoutSession(healthStore: healthStore, configuration: configuration)
            session = newSession
            self.activity = activity
            attach(newSession)
            status = "운동 세션 시작 중…"
            let start = Date()
            newSession.startActivity(with: start)
            builder?.beginCollection(withStart: start) { [weak self] success, error in
                DispatchQueue.main.async {
                    guard let self else { return }
                    if !success {
                        self.status = "운동 데이터 수집 시작 실패: \(error?.localizedDescription ?? "오류")"
                        self.isActive = false
                        self.isPaused = false
                        self.link?.sendWorkoutLive(action: "end", activity: self.activity.rawValue,
                                                   heartRateBpm: nil, timestamp: Date())
                        self.session?.end()
                        self.session = nil
                        self.builder = nil
                    }
                }
            }
        } catch {
            session = nil
            builder = nil
            status = "운동 세션을 열지 못했습니다: \(error.localizedDescription)"
        }
    }

    private func attach(_ workoutSession: HKWorkoutSession) {
        workoutSession.delegate = self
        let workoutBuilder = workoutSession.associatedWorkoutBuilder()
        workoutBuilder.dataSource = HKLiveWorkoutDataSource(
            healthStore: healthStore, workoutConfiguration: workoutSession.workoutConfiguration)
        workoutBuilder.delegate = self
        builder = workoutBuilder
    }

    private func finish(_ endDate: Date) {
        guard !finishing, let builder, let session else { return }
        finishing = true
        builder.endCollection(withEnd: endDate) { [weak self] success, error in
            guard let self else { return }
            guard success else {
                DispatchQueue.main.async {
                    self.status = "운동 기록을 마무리하지 못했습니다: \(error?.localizedDescription ?? "오류")"
                    self.isActive = false
                    self.isPaused = false
                    self.session = nil
                    self.builder = nil
                    self.finishing = false
                }
                session.end()
                return
            }
            builder.finishWorkout { [weak self] workout, finishError in
                guard let self else { return }
                session.end()
                DispatchQueue.main.async {
                    self.isActive = false
                    self.isPaused = false
                    self.heartRateBpm = nil
                    self.status = workout != nil
                        ? "운동을 건강 앱에 저장했습니다"
                        : "운동 저장 실패: \(finishError?.localizedDescription ?? "오류")"
                    self.session = nil
                    self.builder = nil
                    self.finishing = false
                }
            }
        }
    }

    func workoutSession(_ workoutSession: HKWorkoutSession, didChangeTo toState: HKWorkoutSessionState,
                        from fromState: HKWorkoutSessionState, date: Date) {
        DispatchQueue.main.async {
            switch toState {
            case .running:
                self.isActive = true
                self.isPaused = false
                self.status = "\(self.activity.title) · 운동 중"
                self.link?.sendWorkoutLive(action: fromState == .paused ? "resume" : "start",
                                           activity: self.activity.rawValue, heartRateBpm: nil, timestamp: date)
            case .paused:
                self.isActive = true
                self.isPaused = true
                self.status = "\(self.activity.title) · 일시 정지"
                self.link?.sendWorkoutLive(action: "pause", activity: self.activity.rawValue,
                                           heartRateBpm: self.heartRateBpm, timestamp: date)
            case .stopped:
                self.status = "운동 데이터를 건강 앱에 저장 중…"
                self.link?.sendWorkoutLive(action: "end", activity: self.activity.rawValue,
                                           heartRateBpm: nil, timestamp: date)
                self.finish(date)
            case .ended:
                if !self.finishing && self.isActive { self.finish(date) }
            default:
                break
            }
        }
    }

    func workoutSession(_ workoutSession: HKWorkoutSession, didGenerate event: HKWorkoutEvent) { }

    func workoutSession(_ workoutSession: HKWorkoutSession, didFailWithError error: Error) {
        DispatchQueue.main.async {
            self.status = "운동 세션 오류: \(error.localizedDescription)"
            self.isActive = false
            self.isPaused = false
            self.session = nil
            self.builder = nil
            self.finishing = false
        }
    }

    func workoutBuilder(_ workoutBuilder: HKLiveWorkoutBuilder, didCollectDataOf collectedTypes: Set<HKSampleType>) {
        guard let heartRateType = HKObjectType.quantityType(forIdentifier: .heartRate),
              collectedTypes.contains(heartRateType),
              let quantity = workoutBuilder.statistics(for: heartRateType)?.mostRecentQuantity() else { return }
        let bpm = Int(quantity.doubleValue(for: HKUnit.count().unitDivided(by: .minute())).rounded())
        guard (30...240).contains(bpm) else { return }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        guard WorkoutLiveSamplePolicy.shouldTransmit(lastSentMs: lastTransmittedHeartRateAtMs, nowMs: nowMs) else { return }
        lastTransmittedHeartRateAtMs = nowMs
        DispatchQueue.main.async {
            self.heartRateBpm = bpm
            if self.isActive {
                self.link?.sendWorkoutLive(action: "sample", activity: self.activity.rawValue,
                                           heartRateBpm: bpm, timestamp: Date())
            }
        }
    }

    func workoutBuilderDidCollectEvent(_ workoutBuilder: HKLiveWorkoutBuilder) { }

    private static func activityName(_ type: HKWorkoutActivityType) -> String {
        switch type {
        case .walking: "walking"
        case .running: "running"
        case .cycling: "cycling"
        default: "other"
        }
    }
}

final class WatchWorkoutAppDelegate: NSObject, WKApplicationDelegate {
    @MainActor var onAPNsDeviceToken: ((Data) -> Void)?
    @MainActor var onAPNsRegistrationFailure: ((String) -> Void)?

    func didRegisterForRemoteNotifications(withDeviceToken deviceToken: Data) {
        Task { @MainActor in onAPNsDeviceToken?(deviceToken) }
    }

    func didFailToRegisterForRemoteNotificationsWithError(_ error: Error) {
        Task { @MainActor in onAPNsRegistrationFailure?(error.localizedDescription) }
    }

    func handleActiveWorkoutRecovery() {
        WatchLiveWorkoutController.shared.recoverActiveWorkout()
    }
}
