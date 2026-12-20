import Foundation
import Combine
import CoreBluetooth

final class PhonePeerManager: NSObject, ObservableObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    @Published private(set) var status = "시작 전"
    @Published private(set) var deviceName: String?
    @Published private(set) var sas: String?
    @Published private(set) var isPaired = false
    @Published private(set) var isScanning = false
    @Published private(set) var latestNotification: String?
    @Published private(set) var log: [String] = []

    private var central: CBCentralManager?
    private var peripheral: CBPeripheral?
    private var phoneRX: CBCharacteristic?
    private var watchRX: CBCharacteristic?
    private var pairing = SecurePairing()
    private let reassembler = Reassembler()
    private var packets: [Data] = []
    private var writing = false
    private var wantsScan = false

    func startScanning() {
        wantsScan = true
        if central == nil { central = CBCentralManager(delegate: self, queue: .main) }
        else if central?.state == .poweredOn { scan() }
    }

    func stopScanning() {
        wantsScan = false
        isScanning = false
        central?.stopScan()
        status = peripheral == nil ? "검색 중지" : status
    }

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        guard central.state == .poweredOn else {
            status = "iPhone Bluetooth 사용 불가 · 상태 \(central.state.rawValue)"
            return
        }
        if wantsScan { scan() }
    }

    private func scan() {
        guard central?.state == .poweredOn, peripheral == nil else { return }
        status = "WatchLink Galaxy 검색 중"
        isScanning = true
        central?.scanForPeripherals(withServices: [CBUUID(nsuuid: Wire.service)],
                                    options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
    }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi RSSI: NSNumber) {
        guard self.peripheral == nil else { return }
        self.peripheral = peripheral
        deviceName = peripheral.name ?? "WatchLink Android"
        peripheral.delegate = self
        isScanning = false
        central.stopScan()
        status = "Galaxy GATT 연결 중"
        append("GATT peripheral 발견 · RSSI \(RSSI)")
        central.connect(peripheral)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        status = "GATT service 확인 중"
        peripheral.discoverServices([CBUUID(nsuuid: Wire.service)])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        resetConnection("연결 실패 · \(error?.localizedDescription ?? "원인 확인 불가")")
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        resetConnection("연결 끊김")
    }

    private func resetConnection(_ message: String) {
        peripheral = nil
        phoneRX = nil
        watchRX = nil
        isPaired = false
        sas = nil
        pairing = SecurePairing()
        packets.removeAll()
        writing = false
        status = message
        append(message)
        if wantsScan {
            DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.scan() }
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard error == nil, let service = peripheral.services?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.service) }) else {
            status = "WatchLink GATT service 확인 실패"
            append(status)
            return
        }
        peripheral.discoverCharacteristics([CBUUID(nsuuid: Wire.phoneRX), CBUUID(nsuuid: Wire.watchRX)], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard error == nil else { status = "GATT characteristic 실패"; return }
        phoneRX = service.characteristics?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.phoneRX) })
        watchRX = service.characteristics?.first(where: { $0.uuid == CBUUID(nsuuid: Wire.watchRX) })
        guard let watchRX, phoneRX != nil else { status = "GATT characteristic 누락"; return }
        peripheral.setNotifyValue(true, for: watchRX)
        status = "알림 구독 중"
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil, characteristic.uuid == CBUUID(nsuuid: Wire.watchRX), characteristic.isNotifying else { return }
        status = "SAS 인증 대기"
        sendPlain(pairing.hello())
        append("HELLO 전송 · 양쪽 SAS 비교 필요")
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil, let data = characteristic.value else { return }
        do {
            if let complete = try reassembler.accept(data) { try handle(Wire.decode(complete)) }
        } catch {
            append("수신 프레임 오류 · \(error.localizedDescription)")
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        writing = false
        if let error {
            packets.removeAll()
            append("전송 실패 · \(error.localizedDescription)")
        } else {
            pump()
        }
    }

    private func handle(_ message: [String: Any]) throws {
        guard Wire.valid(message) else { throw Wire.WireError.invalid }
        if message["type"] as? String == "hello" {
            sas = try pairing.receiveHello(message)
            isPaired = pairing.ready
            status = isPaired ? "암호화 세션 연결됨" : "양쪽에서 코드 확인 필요"
            append("Galaxy HELLO 수신 · SAS \(sas ?? "")")
            return
        }
        guard pairing.ready, message["type"] as? String == "secure" else { return }
        let inner = try pairing.decrypt(message)
        let payload = inner["payload"] as? [String: Any] ?? [:]
        switch inner["type"] as? String {
        case "ack":
            append("암호화 ACK 수신 · \(payload["for"] as? String ?? "id 없음")")
        case "notification":
            let title = payload["title"] as? String ?? "(제목 없음)"
            let body = payload["body"] as? String ?? ""
            let app = payload["package"] as? String ?? "Android 앱"
            latestNotification = "\(app)\n\(title)\n\(body)"
            append("Galaxy 앱 알림 수신 · 본문은 화면에만 표시")
        case "notification_remove":
            latestNotification = "Android 알림 삭제 이벤트 수신"
            append("notification_remove 수신")
        case "result":
            append("Android 결과 · \(payload["status"] as? String ?? "상태 없음")")
        case "ping":
            append("Galaxy ping 수신")
        default:
            append("암호화 메시지 수신 · \(inner["type"] as? String ?? "unknown")")
        }
    }

    func confirmPairing() {
        pairing.confirm()
        guard pairing.ready else { return }
        isPaired = true
        status = "양쪽 코드 확인 완료 · 테스트 가능"
        append("iPhone peer의 SAS 승인 완료 · Android에서도 별도 승인 필요")
    }

    func sendPing() {
        guard isPaired else { return }
        sendSecure(Wire.message("ping", ["origin": "iphone-test-peer"]))
        append("암호화 ping 전송 요청")
    }

    private func sendSecure(_ message: [String: Any]) {
        guard pairing.ready else { return }
        do { sendPlain(try pairing.encrypt(message)) }
        catch { append("메시지 암호화 실패") }
    }

    private func sendPlain(_ message: [String: Any]) {
        guard let peripheral, phoneRX != nil else { return }
        do {
            let packetSize = max(20, min(185, peripheral.maximumWriteValueLength(for: .withResponse)))
            packets += try Fragmenter(maxPacket: packetSize).split(Wire.encode(message))
            pump()
        } catch { append("메시지 인코딩 실패") }
    }

    private func pump() {
        guard !writing, !packets.isEmpty, let peripheral, let phoneRX else { return }
        writing = true
        peripheral.writeValue(packets.removeFirst(), for: phoneRX, type: .withResponse)
    }

    private func append(_ message: String) {
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm:ss"
        log.insert("\(formatter.string(from: Date()))  \(message)", at: 0)
        if log.count > 60 { log.removeLast(log.count - 60) }
    }
}
