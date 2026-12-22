import Foundation

enum HealthRecordVersionPolicy {
    static func resolve(_ metadataValue: Any?) -> Int64 {
        guard let number = metadataValue as? NSNumber else { return 1 }
        let candidate = number.doubleValue
        guard candidate.isFinite,
              candidate > 0,
              candidate <= Double(Int64.max),
              candidate.rounded(.towardZero) == candidate else { return 1 }
        return number.int64Value
    }
}
