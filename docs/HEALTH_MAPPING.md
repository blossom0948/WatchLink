# 건강 데이터 매핑과 제한

워치의 **건강 → 지난 7일 동기화**를 누르면 HealthKit anchored query로 각 유형의 변경 사항과 삭제를 읽습니다. Health Connect 쓰기 ACK를 받은 경우에만 해당 HealthKit anchor를 저장합니다. 한 번의 조회는 유형별 최대 500개 변경을 반환하며, 앱 전송 창은 최대 8개 메시지입니다. 더 남은 변경은 다음 동기화에서 이어집니다.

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
| `HKWorkout` | `ExerciseSessionRecord` | 세션 시각과 지원되는 운동 유형을 전달합니다. 운동 경로와 세부 라운드는 포함하지 않습니다. |

각 레코드의 source UUID를 Health Connect `clientRecordId`로 사용하고 이후 변경에는 더 큰 `clientRecordVersion`을 전달합니다. 삭제도 같은 ID만 대상으로 요청하므로 다른 앱의 기록을 지우지 않습니다. 데이터는 WatchLink BLE로만 Galaxy에 전달됩니다. WatchLink 서버로 건강 기록을 보내지 않습니다.

## 다시 전송과 삭제

- 메시지마다 Health Connect가 `health_ack`로 적용 또는 삭제 결과를 회신합니다.
- 성공한 모든 메시지를 확인한 뒤에만 anchor를 진행합니다. 하나라도 실패하면 그 유형의 anchor를 유지하고 다시 동기화할 때 재조회합니다.
- 현재 쿼리는 최근 30일의 변경 범위를 감시하되 새 레코드 쓰기는 시작 시각이 최근 7일 안에 있는 데이터로 제한합니다. 오래된 기록의 삭제는 원본 ID가 같을 때 전달할 수 있습니다.
- 동기화는 사용자가 버튼을 눌렀을 때 실행됩니다. 자동 HealthKit observer, 상시 백그라운드 동기화, 프로세스 재시작을 넘는 별도 outbox는 없습니다. 재시작 뒤 버튼을 다시 누르면 마지막 anchor 이후 변경을 재조회합니다.
- Health Connect가 기록을 저장했다고 해서 Samsung Health 화면에 표시됐다고 판단하지 않습니다. 그 부분은 실제 Galaxy에서 확인해야 합니다.

## 아직 지원하지 않는 건강 항목

- HRV SDNN은 Health Connect RMSSD로 치환하지 않습니다.
- ECG는 HealthKit에서 읽기 전용이며 Health Connect에 동등한 ECG waveform record가 없습니다. 현재 전송하지 않습니다.
- Series 7 GPS 자체에서 손목 온도를 측정하는 기능은 없습니다. 다른 기기나 앱의 온도 데이터를 워치 자체 측정으로 표시하지 않습니다.
- Apple Watch 센서 및 지역별 혈중 산소 저장 동작은 이 Mac에서 실기기 확인하지 않았습니다.
- 안정 시 심박과 VO₂ max mapping은 추가했으며, 실제 Series 7 GPS 샘플과 Samsung Health 반영은 아직 확인하지 않았습니다.

## 근거

- Apple의 [`HKAnchoredObjectQuery`](https://developer.apple.com/documentation/healthkit/HKAnchoredObjectQuery)는 신규·변경 sample과 삭제 목록, 다음 anchor를 반환합니다. 삭제 객체는 HealthKit이 변경 query에서 제공합니다.
- Android Health Connect의 [RestingHeartRateRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/RestingHeartRateRecord), [Vo2MaxRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/Vo2MaxRecord), [OxygenSaturationRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/OxygenSaturationRecord), [SleepSessionRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/SleepSessionRecord), [ExerciseSessionRecord](https://developer.android.com/reference/kotlin/androidx/health/connect/client/records/ExerciseSessionRecord)는 앱별 쓰기 record 유형입니다.
- Apple HealthKit의 [ECG 유형](https://developer.apple.com/documentation/healthkit/hkelectrocardiogramtype)은 ECG sample을 읽기 전용으로 정의합니다.
