# 건강 데이터 매핑과 제한

워치의 **건강 → 기간 → 선택 기간 동기화**에서 7일 또는 30일을 골라 누르면 HealthKit anchored query로 각 유형의 변경 사항과 삭제를 읽습니다. 기본 선택은 7일입니다. Health Connect 쓰기 ACK를 받은 경우에만 해당 HealthKit anchor를 저장합니다. 7일과 30일은 별도 anchor를 사용하며, 기존 7일 anchor도 이어서 사용합니다. 한 번의 조회는 유형별 최대 500개 변경을 반환하며, 앱 전송 창은 최대 8개 메시지입니다. 더 남은 변경은 다음 동기화에서 이어집니다.

HealthKit 요청은 다음 유형별 권한을 사용합니다.

| HealthKit | Health Connect | 동작 |
|---|---|---|
| `stepCount` | `StepsRecord` | 걸음 수와 시간 구간, 원본 UUID, 기기 출처를 씁니다. |
| `heartRate` | `HeartRateRecord` | BPM과 측정 시각을 씁니다. |
| `distanceWalkingRunning` | `DistanceRecord` | 미터 단위로 씁니다. |
| `distanceCycling` | `DistanceRecord` | 자전거 거리를 별도 원본 ID로 미터 단위 전송합니다. 같은 Health Connect record class를 쓰지만 걷기·달리기 source와 합치지 않습니다. |
| `activeEnergyBurned` | `ActiveCaloriesBurnedRecord` | kcal로 변환합니다. 기초대사량과 합치지 않습니다. |
| `restingHeartRate` | `RestingHeartRateRecord` | 안정 시 심박을 일반 심박 샘플과 구분해 BPM으로 씁니다. |
| `vo2Max` | `Vo2MaxRecord` | ml/kg/min 단위를 보존합니다. 시험 방법을 정확히 판별할 수 없을 때 Health Connect `OTHER`로 기록합니다. |
| `oxygenSaturation` | `OxygenSaturationRecord` | HealthKit 0.0–1.0 비율을 Health Connect 0–100 퍼센트로 변환합니다. 데이터가 없거나 지역·기기에서 비활성화된 경우 전달하지 않습니다. |
| `sleepAnalysis` | `SleepSessionRecord` | Apple HealthKit category sample 하나를 같은 구간의 Health Connect 수면 stage 하나로 보존합니다. 여러 stage를 묶은 밤 단위 요약은 만들지 않습니다. |
| `HKWorkout` | `ExerciseSessionRecord` | 수동 경로 포함 동기화를 켜면 Apple이 제공한 경로를 시간순 최대 64개 지점으로 줄여 전달합니다. 세션 기록과 경로 쓰기 권한이 모두 있어야 합니다. 경로 좌표는 Health Connect로 전달되고 자동 동기화에는 들어가지 않습니다. |

## 워치에서 시작하는 실시간 운동

워치의 건강 화면에서 걷기, 달리기, 자전거 또는 기타 운동을 직접 시작하고 종료할 수 있습니다. 시작 전에 HealthKit 운동 공유 권한을 요청하고 `HKWorkoutSession`과 `HKLiveWorkoutBuilder`로 Apple Watch 센서 세션을 실제로 실행합니다. 운동이 끝나면 HealthKit에 workout을 저장합니다. `workout_live` BLE 메시지는 현재 세션 상태와 30–240 BPM 범위의 최근 심박을 최대 5초 간격으로 Galaxy 화면에 표시합니다. 실시간 BPM은 Health Connect에 별도 레코드로 저장하지 않습니다. WatchLink에서 자동 시작하거나 인위적인 심박 샘플을 만들지 않습니다.

각 레코드의 source UUID를 Health Connect `clientRecordId`로 사용합니다. HealthKit object가 `HKMetadataKeySyncVersion`을 제공하면 그 NSNumber를 `clientRecordVersion`으로 전달해 재전송에서도 값이 바뀌지 않게 했습니다. 제공되지 않으면 버전 1을 사용합니다. 이 fallback은 같은 ID의 버전 메타데이터 없는 수정본을 구분할 수 없으므로 해당 기록의 수정 이력은 아직 보장하지 않습니다. 삭제도 같은 ID만 대상으로 요청하므로 다른 앱 기록은 삭제하지 않습니다. 데이터는 WatchLink BLE로만 Galaxy에 전달됩니다. WatchLink 서버로 건강 기록을 보내지 않습니다.

## 다시 전송과 삭제

- 메시지마다 Health Connect가 `health_ack`로 적용 또는 삭제 결과를 회신합니다.
- Android는 번역 문구의 접두사가 아니라 `applied`, `deleted`, `deferred`, `skipped`, `permission_denied`, `malformed`, `failed` 결과 코드로 ACK를 판정합니다. 운동 경로를 보존하려고 경로 없는 세션 수정을 보류한 경우 `deferred`로 돌려보내며 HealthKit anchor를 진행하지 않습니다.
- 성공한 모든 메시지를 확인한 뒤에만 anchor를 진행합니다. 하나라도 실패하면 그 유형의 anchor를 유지하고 다시 동기화할 때 재조회합니다.
- 7일 또는 30일 선택에 맞춰 새 레코드 시작 시각을 제한합니다. 오래된 기록의 삭제는 원본 ID가 같을 때 전달할 수 있습니다. Health Connect 쪽은 경계 기록과 기기 시계의 작은 차이를 수용하도록 60초 허용 폭을 둡니다.
- 기본 동기화는 사용자가 버튼을 눌렀을 때 실행됩니다. 자동 동기화를 켜면 HealthKit observer를 시간 단위 빈도로 등록하고, 워치가 페어링된 BLE 연결을 보유할 때 동일한 anchored sync를 실행합니다. watchOS가 백그라운드 전달 시각과 횟수를 정하며 보장은 아닙니다. ACK 전에 연결이 끊기면 anchor를 저장하지 않으므로 다음 동기화에서 같은 HealthKit 변경을 재조회합니다.
- Health Connect가 기록을 저장했다고 해서 Samsung Health 화면에 표시됐다고 판단하지 않습니다. 그 부분은 실제 Galaxy에서 확인해야 합니다.

## WatchLink 워치 내 표시

- HRV SDNN은 사용자가 누를 때 HealthKit에서 최근 30일의 마지막 sample을 읽어 밀리초로 표시합니다. Health Connect RMSSD로 치환하지 않으며 Galaxy로 보내지 않습니다.
- ECG는 사용자가 누를 때 HealthKit에서 최근 30일의 마지막 Apple 분류와 시간을 표시합니다. ECG는 읽기 전용이고 waveform을 Health Connect로 보내지 않습니다. 이 분류는 진단이 아닙니다.
- Series 7 GPS 자체에서 손목 온도를 측정하는 기능은 없습니다. 다른 기기나 앱의 온도 데이터를 워치 자체 측정으로 표시하지 않습니다.
- Apple Watch 센서 및 지역별 혈중 산소 저장 동작은 이 Mac에서 실기기 확인하지 않았습니다.
- 안정 시 심박과 VO₂ max mapping은 추가했으며, 실제 Series 7 GPS 샘플과 Samsung Health 반영은 아직 확인하지 않았습니다.

## 근거

- Apple의 [`HKAnchoredObjectQuery`](https://developer.apple.com/documentation/healthkit/HKAnchoredObjectQuery)는 신규·변경 sample과 삭제 목록, 다음 anchor를 반환합니다. 삭제 객체는 HealthKit이 변경 query에서 제공합니다.
- Android Health Connect의 [RestingHeartRateRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/RestingHeartRateRecord), [Vo2MaxRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/Vo2MaxRecord), [OxygenSaturationRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/OxygenSaturationRecord), [SleepSessionRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/SleepSessionRecord), [ExerciseSessionRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/ExerciseSessionRecord)는 앱별 쓰기 record 유형입니다.
- Apple HealthKit의 [HRV SDNN 유형](https://developer.apple.com/documentation/healthkit/hkquantitytypeidentifier/heartratevariabilitysdnn)은 SDNN을 시간 단위로 정의합니다.
- Apple HealthKit의 [ECG 유형](https://developer.apple.com/documentation/healthkit/hkelectrocardiogramtype)은 ECG sample을 읽기 전용으로 정의합니다.
- [HealthKit observer query](https://developer.apple.com/documentation/healthkit/executing-observer-queries)와 [background delivery entitlement](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.developer.healthkit.background-delivery)는 백그라운드 전달 경로를 설명합니다. 시뮬레이터는 background server query 검증을 지원하지 않습니다.
- Apple [운동 세션 실행 문서](https://developer.apple.com/documentation/healthkit/running-workout-sessions)는 `HKWorkoutSession`, live builder, 사용자의 시작/종료 동작 및 운동 처리 background mode를 설명합니다. 이 프로젝트는 `HKHealthStore` 권한, `WKBackgroundModes=workout-processing`, crash recovery delegate를 추가했습니다. 센서 데이터는 실기기만 검증할 수 있습니다.
- [Apple HealthKit 운동 경로 읽기](https://developer.apple.com/documentation/healthkit/reading-route-data)는 경로 샘플과 좌표를 별도 비동기 query로 읽도록 규정합니다. WatchLink는 사용자가 수동 동기화 기간을 선택하고 경로 옵션을 켠 경우에만 경로 샘플을 조회하고 유효 좌표를 최대 64개로 낮춰 BLE로 전송합니다.
- [Android Health Connect 운동 경로](https://developer.android.com/health-and-fitness/health-connect/features/exercise-routes)는 별도 쓰기 권한과 사용자 동작을 설명합니다. WatchLink는 경로 권한을 별도 버튼으로 요청하고 앱이 쓴 경로 ID를 저장해 경로 없는 세션 갱신이 해당 경로를 지우지 않게 합니다. 다른 앱이 만든 기존 경로의 보존은 실기기에서 추가 확인해야 합니다.
