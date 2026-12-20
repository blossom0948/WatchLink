import Foundation
import HealthKit

enum HealthSync {
    static func sync(link: WatchLinkManager, done: @escaping () -> Void) {
        guard HKHealthStore.isHealthDataAvailable() else {
            link.healthStatus = "HealthKit 사용 불가"
            done(); return
        }
        let quantities: [(type: HKQuantityType, kind: String, unit: HKUnit)] = [
            HKObjectType.quantityType(forIdentifier: .stepCount).map { ($0, "steps", HKUnit.count()) },
            HKObjectType.quantityType(forIdentifier: .heartRate).map { ($0, "heartRate", HKUnit.count().unitDivided(by: .minute())) },
            HKObjectType.quantityType(forIdentifier: .distanceWalkingRunning).map { ($0, "distance", HKUnit.meter()) },
            HKObjectType.quantityType(forIdentifier: .activeEnergyBurned).map { ($0, "activeCalories", HKUnit.kilocalorie()) },
        ].compactMap { $0 }
        guard !quantities.isEmpty else {
            link.healthStatus = "HealthKit 항목을 사용할 수 없습니다"
            done(); return
        }
        let store = HKHealthStore()
        store.requestAuthorization(toShare: [], read: Set(quantities.map(\.type))) { _, error in
            if let error {
                DispatchQueue.main.async { link.healthStatus = "건강 권한 오류: \(error.localizedDescription)"; done() }
                return
            }
            let start = Date().addingTimeInterval(-24 * 3600)
            let predicate = HKQuery.predicateForSamples(withStart: start, end: Date(), options: .strictEndDate)
            let group = DispatchGroup()
            let countLock = NSLock()
            var sent = 0
            for (type, name, unit) in quantities {
                group.enter()
                let query = HKSampleQuery(sampleType: type, predicate: predicate, limit: 100,
                                          sortDescriptors: [NSSortDescriptor(key: HKSampleSortIdentifierEndDate, ascending: false)]) { _, samples, error in
                    if error == nil {
                        for sample in samples ?? [] {
                            guard let quantity = sample as? HKQuantitySample else { continue }
                            let value = quantity.quantity.doubleValue(for: unit)
                            DispatchQueue.main.async {
                                link.sendHealth(["kind": name, "sourceId": quantity.uuid.uuidString,
                                                 "startMs": Int(quantity.startDate.timeIntervalSince1970 * 1000),
                                                 "endMs": Int(quantity.endDate.timeIntervalSince1970 * 1000),
                                                 "startOffsetSeconds": TimeZone.current.secondsFromGMT(for: quantity.startDate),
                                                 "endOffsetSeconds": TimeZone.current.secondsFromGMT(for: quantity.endDate),
                                                 "value": value,
                                                 "sourceName": quantity.sourceRevision.source.name,
                                                 "deviceModel": quantity.device?.model ?? "unknown",
                                                 "manufacturer": quantity.device?.manufacturer ?? "unknown"])
                            }
                            countLock.lock()
                            sent += 1
                            countLock.unlock()
                        }
                    }
                    group.leave()
                }
                store.execute(query)
            }
            group.notify(queue: .main) {
                countLock.lock()
                let total = sent
                countLock.unlock()
                link.healthStatus = "\(total)건 전송 요청 · 걸음·심박·거리·활동 칼로리 · Galaxy 기록 확인 필요"
                done()
            }
        }
    }
}
