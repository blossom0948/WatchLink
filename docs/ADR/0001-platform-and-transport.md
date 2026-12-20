# ADR 0001 · 공식 앱 링크와 연구 트랙 분리

- 상태: 채택
- 날짜: 2026-12-20

## 맥락

최종 목표에는 Apple Watch의 독립 초기 설정이 포함되지만 Apple 공식 설정은 iPhone 기반입니다. 공개 interop 저장소는 서로 다른 watch 모델, watchOS, Linux/Windows/Android host, root/USB 장치와 license 조건을 가집니다. Series 7 GPS·Galaxy 조합 결과로 일반화할 수 없습니다.

## 결정

1. 기본 제품 경로는 사용자가 소유한 워치를 Apple 공식 iPhone 절차로 정상 설정하고, 별도의 WatchLink BLE 앱 링크를 연다.
2. `NativePairing`/`NativeSystem` 관련 분석은 문서와 안전한 public API 진단에 한정하며, owner/activation/signature 보호를 우회하는 기능을 만들지 않는다.
3. Android BLE Peripheral와 Apple BLE Central은 현재 앱의 직접 통신에 사용한다. watchOS BLE 앱 연결이 HFP 통화 audio route라는 가정은 두지 않는다.
4. 라이선스가 불명확한 저장소와 개인 비상업 저장소의 코드/바이너리를 통합하지 않는다. OpiConnect의 APNs 구조는 개념 참고만 한다.
5. relay stub은 loopback-only, in-memory, opaque ciphertext, short TTL로 제한한다. 실 APNs, external deployment, LAN bind, credentials는 별도 설계와 계정이 필요하다.
6. v1 protocol을 계속 사용한다. CrossWatch의 v2 envelope/chunk 형식을 부분적으로 섞지 않는다. 새 version은 cross-platform fixtures와 migration test를 갖춰야 한다.

## 결과

개발 전에는 iOS CoreBluetooth test peer로 Galaxy 실 BLE를 확인할 수 있습니다. 이는 Series 7 GPS 검증이 아니고, 모든 기기 앱 연결의 성공을 증명하지 않습니다. 최종 기능은 실제 Watch와 Galaxy에서 다시 검증합니다.
