# 건강 데이터 mapping과 검증 계획

현재 Watch 앱은 사용자가 동기화를 눌렀을 때 최근 24시간의 걸음 수·심박·이동 거리·활동 칼로리 HealthKit 샘플을 유형별 최대 100개 조회해 Health Connect write 요청으로 보냅니다. Android 앱은 오늘의 Health Connect 집계와 최근 심박 sample도 읽어 보여 줍니다. 이는 incremental anchor/deletion을 지원하는 전체 동기화 엔진이 아닙니다. Samsung Health UI에 반영됐다고 아직 검증하지 않았습니다.

| HealthKit | Health Connect | 변환/출처 주의 | 현재 구현 |
|---|---|---|---|
| `stepCount` | `StepsRecord` | 같은 구간의 phone/watch 출처 중복 집계 주의. count 유지 | 부분 구현, 실기기 미검증 |
| `heartRate` | `HeartRateRecord` | sample timestamp, BPM, source/device 유지 | 부분 구현, 실기기 미검증 |
| walking/running distance | `DistanceRecord` | meter, time interval, sample UUID 및 device model/manufacturer 보존. HealthKit source name은 아직 Health Connect metadata에 복사하지 않음 | 부분 구현, 실기기 미검증 |
| active energy | `ActiveCaloriesBurnedRecord` | kcal 변환, basal과 합치지 않음. HealthKit source name은 아직 Health Connect metadata에 복사하지 않음 | 부분 구현, 실기기 미검증 |
| sleep analysis | `SleepSessionRecord` 및 stage | in-bed와 awake/core/deep/REM 의미 구별 | 미구현 |
| workout | `ExerciseSessionRecord` | session bounds, type, deletion | 미구현 |
| HRV SDNN | 별도 지표/지원 record 확인 필요 | SDNN과 RMSSD를 치환하지 않음 | 미구현 |
| ECG, SpO₂, wrist temperature | 항목별 public API 및 SE 2 sensor 확인 | 타 기기 source를 SE 2 자체 측정으로 표시 금지 | 미구현 |

## 데이터 신뢰성과 다음 구현 조건

1. HealthKit `HKAnchoredObjectQuery` change/deletion을 watchOS 버전과 entitlement 기준으로 확인합니다.
2. 각 레코드에 원본 UUID, source/device, 단위, UTC timestamp, local offset, update version을 보존합니다.
3. Android `clientRecordId` 및 `clientRecordVersion`으로 재전송을 idempotent하게 처리합니다.
4. Health ACK 성공 뒤에만 anchor/checkpoint를 진행합니다. timeout은 같은 batch를 재시도합니다.
5. 사용자가 WatchLink가 쓴 데이터만 정리할 수 있도록 origin을 구분합니다. Samsung Health 원본 삭제나 전체 삭제를 자동 실행하지 않습니다.
6. test profile/합성 fixture를 먼저 사용하고, 실제 건강 샘플은 사용자의 명시적 동의가 있어야 합니다.
7. 최종 기준은 HealthKit 원본 → WatchLink batch → Health Connect record → Samsung Health UI를 항목별로 대조하는 것입니다.

## 현재 확인된 동작 범위

- 워치에서 **지난 24시간 동기화**를 눌러야 HealthKit 읽기 권한 요청과 sample 전송이 시작됩니다.
- Android Health Connect 권한 화면에서 4개 유형의 읽기·쓰기 항목을 각각 허용해야 합니다. 허용하지 않은 유형만 제한됩니다.
- 오늘 대시보드는 Health Connect aggregate API로 걸음·거리·활동 칼로리를 읽고, 오늘 기간 중 가장 최근 심박 sample을 읽습니다.
- `clientRecordId`는 HealthKit sample UUID를 바탕으로 재전송 시 같은 출처 ID를 유지합니다.
- 100개 조회 제한, 지난 7일 입력 검사, 삭제된 HealthKit sample 반영 부재, background observer 부재는 남아 있습니다.
- Galaxy 자체 기록과 Apple Watch 기록 간 중복 정책 및 Samsung Health UI 반영은 실기기에서 검증해야 합니다.

## SDK 근거

- [Health Connect 읽기 및 aggregate 안내](https://developer.android.com/health-and-fitness/health-connect/read-data)
- [Health Connect 지원 데이터 유형과 record/aggregate 이름](https://developer.android.com/health-and-fitness/health-connect/data-types)
- [Health Connect write 방법과 cadence 안내](https://developer.android.com/health-and-fitness/health-connect/write-data)
