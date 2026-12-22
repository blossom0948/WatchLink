import SwiftUI
import UIKit
import UserNotifications
import WatchKit

@main
struct WatchLinkWatchApp: App {
    @StateObject private var link = WatchLinkManager()
    @WKApplicationDelegateAdaptor(WatchWorkoutAppDelegate.self) private var workoutDelegate
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var internetProbeEndpoint = UserDefaults.standard.string(forKey: "watchLinkInternetProbeEndpoint") ?? ""
    @State private var relayBaseURL = UserDefaults.standard.string(forKey: "watchLinkRelayBaseURL") ?? ""
    @State private var relayPairID = UserDefaults.standard.string(forKey: "watchLinkRelayPairID") ?? "watchlink-pair"
    @State private var relayLocalDeviceID = UserDefaults.standard.string(forKey: "watchLinkRelayLocalDeviceID") ?? "watch"
    @State private var relayRemoteDeviceID = UserDefaults.standard.string(forKey: "watchLinkRelayRemoteDeviceID") ?? "galaxy"
    @State private var relayBearerToken = ""

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                List {
                    Section {
                        VStack(alignment: .leading, spacing: 9) {
                            HStack(spacing: 9) {
                                Image(systemName: link.transportPhase.isReady ? "checkmark.circle.fill" : "applewatch")
                                    .font(.title3)
                                    .foregroundStyle(link.transportPhase.isReady ? .green : .secondary)
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(link.transportPhase.isReady ? "Galaxy 연결됨" : "내 워치")
                                        .font(.headline)
                                    Text(link.transportPhase.displayLabel)
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .contentTransition(.opacity)
                                        .animation(reduceMotion ? nil : .snappy(duration: 0.22), value: link.transportPhase)
                                }
                            }
                            if let sas = link.sas {
                                VStack(alignment: .leading, spacing: 7) {
                                    Text("연결 코드")
                                        .font(.caption).foregroundStyle(.secondary)
                                    Text(sas).font(.title2.monospacedDigit())
                                    if !link.isPaired {
                                        Button("Galaxy와 같은 코드입니다") { link.confirmPairing() }
                                            .buttonStyle(.borderedProminent)
                                            .watchLinkGlassEffect()
                                    }
                                }
                                .padding(.top, 3)
                            }
                            if link.outboxCount > 0 {
                                Label("전송 대기 \(link.outboxCount)개 · 암호화됨", systemImage: "arrow.up.circle")
                                    .font(.caption2).foregroundStyle(.secondary)
                            }
                            if let stage = link.lastDeliveryStage {
                                Text("최근 메시지 · \(stage.label)")
                                    .font(.caption2).foregroundStyle(.secondary)
                            }
                            if let lastSeen = link.lastSeen {
                                Text("마지막 통신 · \(lastSeen.formatted(date: .omitted, time: .shortened))")
                                    .font(.caption2).foregroundStyle(.tertiary)
                            }
                        }
                        .padding(.vertical, 3)
                    } header: {
                        Text("연결 상태")
                    }

                    Section("자주 쓰는 기능") {
                        NavigationLink("알림 · 답장") { NotificationList(link: link) }
                        NavigationLink("건강 동기화") { HealthView(link: link) }
                        NavigationLink("전화 제어") { CallView(link: link) }
                        NavigationLink("음악 · 기기 찾기") { DailyView(link: link) }
                        NavigationLink("캘린더") { CalendarView(link: link) }
                        NavigationLink("날씨") { WeatherView(link: link) }
                        NavigationLink("연락처") { SharedContactsView(link: link) }
                        NavigationLink("Galaxy 카메라") { CameraRemoteView(link: link) }
                    }

                    Section("Galaxy 알림") {
                        Label(link.notificationPermissionStatus, systemImage: "bell.badge")
                            .font(.caption).foregroundStyle(.secondary)
                        Text(link.apnsStatus).font(.caption2).foregroundStyle(.secondary)
                        Button("워치 알림 허용") { link.requestNotificationPermission() }
                            .buttonStyle(.bordered)
                            .watchLinkGlassEffect()
                        Text("허용한 Galaxy 앱 알림과 답장을 표시합니다. 원거리 generic alert는 WatchLink 앱 알림으로 표시되며, 원본 앱 identity는 복제하지 않습니다.")
                            .font(.caption2).foregroundStyle(.secondary)
                    }

                    Section("외출 인터넷") {
                        TextField("HTTPS 확인 서버 주소", text: $internetProbeEndpoint)
                            .textContentType(.URL)
                            .autocorrectionDisabled()
                            .textInputAutocapitalization(.never)
                        Button("워치에서 인터넷 확인") {
                            Task { await link.probeWatchInternet(endpoint: internetProbeEndpoint) }
                        }
                        Text(link.internetProbeStatus)
                            .font(.caption2).foregroundStyle(.secondary)
                        if let checkedAt = link.internetProbeUpdatedAt {
                            Text("직접 응답 확인 · \(checkedAt.formatted(date: .omitted, time: .shortened))")
                                .font(.caption2).foregroundStyle(.tertiary)
                        }
                        Text("Wi‑Fi·BLE·relay는 별도 경로입니다. 이 확인은 워치가 직접 HTTPS 응답을 받았을 때만 성공으로 표시합니다.")
                            .font(.caption2).foregroundStyle(.secondary)
                    }

                    Section("원거리 서버 · 고급") {
                        TextField("HTTPS relay 주소", text: $relayBaseURL)
                            .textContentType(.URL).autocorrectionDisabled().textInputAutocapitalization(.never)
                        TextField("pair ID", text: $relayPairID).autocorrectionDisabled().textInputAutocapitalization(.never)
                        TextField("이 워치 device ID", text: $relayLocalDeviceID).autocorrectionDisabled().textInputAutocapitalization(.never)
                        TextField("Galaxy device ID", text: $relayRemoteDeviceID).autocorrectionDisabled().textInputAutocapitalization(.never)
                        SecureField("이 워치 전용 bearer token", text: $relayBearerToken)
                            .textContentType(.password).autocorrectionDisabled().textInputAutocapitalization(.never)
                        Button("relay 설정 저장") {
                            link.relayStatus = link.configureRelay(baseURL: relayBaseURL, pairID: relayPairID,
                                localDeviceID: relayLocalDeviceID, remoteDeviceID: relayRemoteDeviceID,
                                bearerToken: relayBearerToken)
                            relayBearerToken = ""
                        }
                        Button("서버 연결 확인") { Task { await link.probeRelayServer() } }
                        Text(link.relayStatus).font(.caption2).foregroundStyle(.secondary)
                        Button("서버 pair 해제 및 relay 설정 삭제", role: .destructive) {
                            Task { await link.clearRelaySettings() }
                        }
                        Text("Token은 Keychain에 저장됩니다. Galaxy에는 다른 device ID와 전용 token을 입력합니다. APNs 등록은 알림 권한 허용 후 시도하며, 실제 전송에는 공개 HTTPS relay와 Apple Push 자격 증명이 필요합니다.")
                            .font(.caption2).foregroundStyle(.secondary)
                    }

                    Section("페이스") {
                        if let faceName = link.pendingWatchFaceName {
                            Text("가져올 페이스 · \(faceName)").font(.caption)
                            Button(link.isWatchFaceImporting ? "Apple로 가져오는 중…" : "Apple 페이스 라이브러리에 추가") {
                                link.acceptWatchFaceImport()
                            }
                            .disabled(link.isWatchFaceImporting)
                            .buttonStyle(.borderedProminent).watchLinkGlassEffect()
                            Button("가져오기 취소", role: .cancel) { link.cancelWatchFaceImport() }
                                .disabled(link.isWatchFaceImporting)
                        } else {
                            Text(link.watchFaceImportStatus.isEmpty
                                ? "Galaxy에서 직접 선택한 .watchface 파일을 보내면 여기서 Apple에 추가할 수 있습니다."
                                : link.watchFaceImportStatus)
                        }
                        Text("활성 페이스 읽기·자동 변경은 지원하지 않습니다.")
                            .font(.caption2).foregroundStyle(.secondary)
                        Text("시계 페이스와 complication 호환성은 Apple이 검사합니다. 일부 face는 기기 또는 설치된 앱에 따라 추가되지 않을 수 있습니다.")
                            .font(.caption2).foregroundStyle(.secondary)
                    }

                    Section("기기") {
                        Label("Galaxy 배터리", systemImage: link.galaxyCharging ? "battery.100percent.bolt" : "battery.50percent")
                        Text(link.galaxyBatteryPercent.map {
                            "\($0)% · \(link.galaxyFull ? "충전 완료" : (link.galaxyCharging ? "충전 중" : "배터리 사용 중"))"
                        } ?? "Galaxy 연결 후 상태를 받습니다")
                            .font(.caption).foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                            .animation(reduceMotion ? nil : .snappy(duration: 0.24), value: link.galaxyBatteryPercent)
                        if let updatedAt = link.galaxyBatteryUpdatedAt {
                            Text("업데이트 \(updatedAt.formatted(date: .omitted, time: .shortened))")
                                .font(.caption2).foregroundStyle(.tertiary)
                        }
                        Label("워치 배터리", systemImage: "battery.75")
                        Text(link.batteryPercent.map {
                            "\($0)% · \(link.batteryCharging ? "충전 중" : "마지막 읽음")"
                        } ?? "배터리 상태 확인 불가")
                            .font(.caption).foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                            .animation(reduceMotion ? nil : .snappy(duration: 0.24), value: link.batteryPercent)
                        Button("Galaxy에 배터리 보내기") { link.sendBattery() }
                            .buttonStyle(.bordered)
                            .watchLinkGlassEffect()
                        Button("이 워치의 연결 정보 삭제", role: .destructive) { link.unpair() }
                    }

                    Section("개인정보") {
                        Toggle("알림 내용 가리기", isOn: Binding(
                            get: { link.hideNotificationContent },
                            set: { link.setHideNotificationContent($0) }
                        ))
                        Text(link.settingsStatus).font(.caption2).foregroundStyle(.secondary)
                    }
                    if let result = link.lastResult {
                        Section("최근 결과") { Text(result).font(.caption) }
                    }
                }
                .navigationTitle("WatchLink")
            }
            .onAppear {
                workoutDelegate.onAPNsDeviceToken = { token in
                    Task { await link.registerAPNsDeviceToken(token) }
                }
                workoutDelegate.onAPNsRegistrationFailure = { reason in
                    link.apnsStatus = "Apple APNs 등록 실패 · \(reason)"
                }
                link.setAppVisible(scenePhase == .active)
                link.start()
            }
            .onChange(of: scenePhase) { _, phase in link.setAppVisible(phase == .active) }
        }
        .backgroundTask(.bluetoothAlert) {
            await link.prepareForBackgroundBluetoothAlert()
        }
    }

}

private extension View {
    @ViewBuilder
    func watchLinkGlassEffect() -> some View {
        if #available(watchOS 26.0, *) {
            self.glassEffect(.regular, in: Capsule())
        } else {
            self
        }
    }
}

private struct NotificationList: View {
    @ObservedObject var link: WatchLinkManager

    private var groups: [NotificationGroup] {
        let grouped = Dictionary(grouping: link.notifications) { note in
            note.groupKey.isEmpty ? "item:\(note.id)" : "source:\(note.package):\(note.groupKey)"
        }
        return grouped.map { entry in
            let ordered = entry.value.sorted { $0.postedAt > $1.postedAt }
            return NotificationGroup(
                id: entry.key,
                title: ordered.first?.appLabel ?? "알림",
                items: ordered,
                isSourceGroup: entry.key.hasPrefix("source:") && ordered.count > 1)
        }.sorted { ($0.items.first?.postedAt ?? .distantPast) > ($1.items.first?.postedAt ?? .distantPast) }
    }

    var body: some View {
        List {
            Section {
                Button("Galaxy 알림 새로고침", systemImage: "arrow.clockwise") {
                    link.refreshNotifications()
                }.disabled(!link.isPaired)
                if let result = link.lastResult { Text(result).font(.caption2).foregroundStyle(.secondary) }
            }
            if groups.isEmpty { Text("전달된 알림이 없습니다") }
            ForEach(groups) { group in
                if group.isSourceGroup {
                    NavigationLink {
                        NotificationGroupDetail(link: link, group: group)
                    } label: {
                        NotificationGroupRow(link: link, group: group)
                    }
                } else if let note = group.items.first {
                    NavigationLink {
                        NotificationDetail(link: link, note: note)
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(link.hideNotificationContent ? "알림 내용 가림" : note.title).font(.headline)
                            if !link.hideNotificationContent {
                                Text(note.body).font(.caption).lineLimit(2)
                            }
                            Text(note.appLabel).font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }.navigationTitle("Galaxy 알림")
    }
}

private struct NotificationGroup: Identifiable {
    let id: String
    let title: String
    let items: [MirroredNotification]
    let isSourceGroup: Bool
}

private struct NotificationGroupRow: View {
    @ObservedObject var link: WatchLinkManager
    let group: NotificationGroup

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(group.title).font(.headline)
                Spacer()
                Text("\(group.items.count)").font(.caption2).foregroundStyle(.secondary)
            }
            if let latest = group.items.first {
                Text(link.hideNotificationContent ? "알림 내용 가림" : latest.title)
                    .font(.caption).lineLimit(1)
                if !link.hideNotificationContent {
                    Text(latest.body).font(.caption2).lineLimit(1).foregroundStyle(.secondary)
                }
            }
        }
    }
}

private struct NotificationGroupDetail: View {
    @ObservedObject var link: WatchLinkManager
    let group: NotificationGroup

    var body: some View {
        List {
            Section(group.title) {
                ForEach(group.items) { note in
                    NavigationLink {
                        NotificationDetail(link: link, note: note)
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(link.hideNotificationContent ? "알림 내용 가림" : note.title).font(.headline)
                            if !link.hideNotificationContent { Text(note.body).font(.caption).lineLimit(2) }
                            Text(note.postedAt.formatted(date: .abbreviated, time: .shortened))
                                .font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }.navigationTitle("\(group.items.count)개 알림")
    }
}

private struct NotificationDetail: View {
    @ObservedObject var link: WatchLinkManager
    let note: MirroredNotification
    @State private var replyText = ""
    var body: some View {
        List {
            Text(link.hideNotificationContent ? "알림 내용 가림" : note.title).font(.headline)
            if !link.hideNotificationContent { Text(note.body) }
            if !link.hideNotificationContent,
               let data = note.imageData,
               let image = UIImage(data: data) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .accessibilityLabel("알림 이미지")
            }
            if note.canReply {
                Section("빠른 답장") {
                    ForEach(link.replyTemplates, id: \.self) { reply in
                        Button(reply) { link.reply(to: note.id, text: reply) }
                    }
                }
                TextField("답장 받아쓰기 또는 입력", text: $replyText)
                Button("답장 보내기") { link.reply(to: note.id, text: replyText); replyText = "" }
                    .disabled(replyText.isEmpty)
            }
            if note.canMarkRead {
                Button("읽음 처리 요청") { link.markNotificationRead(note.id) }
            }
            Button("15분 미루기") { link.snooze(note.id, minutes: 15) }
            Button("Galaxy 알림 지우기", role: .destructive) { link.dismissNotification(note.id) }
            if let result = link.lastResult {
                Text(result).font(.caption2).foregroundStyle(.secondary)
            }
        }.navigationTitle("알림")
    }
}

private struct CallView: View {
    @ObservedObject var link: WatchLinkManager
    @State private var number = ""
    @State private var pendingDialNumber: String?
    @State private var pendingDialLabel = "번호"
    var body: some View {
        List {
            Section("현재 통화") {
                if let call = link.currentCall {
                    Text(call.name.isEmpty ? call.maskedNumber : call.name).font(.headline)
                    Text(call.state)
                    Label("오디오 · \(call.audioRoute)", systemImage: "speaker.wave.2")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    if call.state == "RINGING" {
                        Button("수락") { link.callCommand("answer") }.tint(.green)
                        Button("거절", role: .destructive) { link.callCommand("reject") }
                    } else if ["ACTIVE", "DIALING", "HOLDING"].contains(call.state) {
                        Button("통화 종료", role: .destructive) { link.callCommand("hangup") }
                    }
                } else {
                    ContentUnavailableView("진행 중인 통화 없음", systemImage: "phone", description: Text("Galaxy에서 전달된 통화가 여기에 표시됩니다."))
                }
            }
            if let call = link.currentCall, !call.endpoints.isEmpty {
                Section("Galaxy 출력 기기") {
                    ForEach(call.endpoints) { endpoint in
                        Button {
                            link.setCallAudioRoute(endpoint)
                        } label: {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(endpoint.label)
                                    Text(endpoint.type).font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                if endpoint.current { Image(systemName: "checkmark.circle.fill").foregroundStyle(.tint) }
                            }
                        }.disabled(endpoint.current || !link.isPaired)
                    }
                }
            }
            Section("Galaxy에서 발신") {
                TextField("전화번호 입력", text: $number)
                Button {
                    pendingDialLabel = "입력한 번호"
                    pendingDialNumber = number.trimmingCharacters(in: .whitespacesAndNewlines)
                } label: {
                    Label("Galaxy 전화 앱에서 확인", systemImage: "phone.arrow.up.right")
                }
                .disabled(number.trimmingCharacters(in: .whitespacesAndNewlines).count < 3 || !link.isPaired)
                Text("워치에서 계속을 확인한 다음 Galaxy 전화 앱에서도 번호를 확인하고 직접 발신하세요.")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            Section("최근 통화 · 7일") {
                if link.recentCalls.isEmpty {
                    Text("Galaxy 통화 화면에서 권한을 허용하고 최근 통화를 공유하세요.")
                        .font(.caption).foregroundStyle(.secondary)
                }
                ForEach(link.recentCalls) { recent in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(recent.name.isEmpty ? recent.number : recent.name).font(.headline)
                        Text("\(recent.type) · \(recent.date.formatted(date: .abbreviated, time: .shortened))")
                            .font(.caption2).foregroundStyle(.secondary)
                        Button("Galaxy에서 번호 확인") {
                            pendingDialLabel = recent.name.isEmpty ? "최근 통화 번호" : recent.name
                            pendingDialNumber = recent.number
                        }.disabled(!link.isPaired)
                    }
                }
            }
        }
        .navigationTitle("전화 제어")
        .alert("Galaxy 발신 화면 열기", isPresented: Binding(
            get: { pendingDialNumber != nil },
            set: { if !$0 { pendingDialNumber = nil } },
        )) {
            Button("취소", role: .cancel) { pendingDialNumber = nil }
            Button("계속") {
                if let pendingDialNumber { link.requestDial(pendingDialNumber) }
                number = ""
                pendingDialNumber = nil
            }
        } message: {
            Text("Galaxy에 \(pendingDialLabel)의 번호를 보냅니다. 전화 앱에서 내용을 확인한 뒤 직접 발신하세요.")
        }
    }
}

private struct HealthView: View {
    @ObservedObject var link: WatchLinkManager
    @StateObject private var liveWorkout = WatchLiveWorkoutController.shared
    @State private var syncing = false
    @State private var selectedSyncWindowDays = 7
    @State private var includeWorkoutRoutes = HealthSync.workoutRoutesEnabled
    @State private var automaticSync = HealthSync.automaticSyncEnabled
    @State private var automaticSyncBusy = false
    @State private var automaticSyncStatus = ""
    @State private var selectedWorkout = WatchLinkWorkoutKind.running
    @State private var workoutOutdoors = true
    var body: some View {
        List {
            Section("실시간 운동") {
                Picker("종류", selection: $selectedWorkout) {
                    ForEach(WatchLinkWorkoutKind.allCases) { kind in
                        Text(kind.title).tag(kind)
                    }
                }.disabled(liveWorkout.isActive)
                Toggle("야외 운동", isOn: $workoutOutdoors).disabled(liveWorkout.isActive)
                if let bpm = liveWorkout.heartRateBpm {
                    Text("\(bpm) bpm")
                        .font(.title2.monospacedDigit().weight(.semibold))
                        .contentTransition(.numericText())
                        .animation(.snappy(duration: 0.2), value: bpm)
                }
                Text(liveWorkout.status).font(.caption).foregroundStyle(.secondary)
                if liveWorkout.isActive {
                    Button(liveWorkout.isPaused ? "운동 다시 시작" : "일시 정지") {
                        liveWorkout.pauseOrResume()
                    }.disabled(!link.isPaired)
                    Button("운동 종료 및 건강 앱에 저장", role: .destructive) {
                        liveWorkout.stop()
                    }
                } else {
                    Button("\(selectedWorkout.title) 운동 시작") {
                        liveWorkout.start(activity: selectedWorkout, outdoors: workoutOutdoors, link: link)
                    }
                }
                Text("실제 HealthKit 운동 세션을 시작하며 종료 시 건강 앱에 저장합니다. BLE 연결이 되면 최대 5초 간격으로 실시간 심박만 Galaxy에 전송합니다.")
                    .font(.caption2).foregroundStyle(.secondary)
            }
            Section("Health Connect 동기화") {
                Text(link.healthStatus)
                Picker("기간", selection: $selectedSyncWindowDays) {
                    Text("7일").tag(7)
                    Text("30일").tag(30)
                }.disabled(syncing)
                Button(syncing ? "동기화 중" : "선택 기간 동기화") {
                    syncing = true
                    HealthSync.sync(link: link, includeWorkoutRoutes: includeWorkoutRoutes,
                                    windowDays: selectedSyncWindowDays) { syncing = false }
                }.disabled(syncing || !link.isPaired)
                Text("기본 7일 · 최대 30일 · HealthKit 10개 항목 · 양쪽 기기의 권한 필요")
                    .font(.caption)
                Toggle("운동 경로 포함", isOn: Binding(
                    get: { includeWorkoutRoutes },
                    set: { enabled in
                        includeWorkoutRoutes = enabled
                        HealthSync.setWorkoutRoutesEnabled(enabled)
                    }
                ))
                Text("켜면 선택한 기간의 운동 경로를 최대 64개 좌표로 줄여 Galaxy에 보냅니다. 자동 동기화에는 위치 좌표를 포함하지 않습니다.")
                    .font(.caption2).foregroundStyle(.secondary)
                Toggle("자동 건강 동기화", isOn: Binding(
                    get: { automaticSync },
                    set: { enabled in
                        automaticSyncBusy = true
                        HealthSync.setAutomaticSync(enabled, link: link) { success, status in
                            automaticSync = success && enabled
                            automaticSyncBusy = false
                            automaticSyncStatus = status
                        }
                    }
                )).disabled(automaticSyncBusy)
                Text(automaticSyncStatus.isEmpty
                     ? "HealthKit 백그라운드 전달과 BLE 연결 시 재시도를 사용합니다. 시각과 전달 횟수는 watchOS가 조정합니다."
                     : automaticSyncStatus)
                    .font(.caption2).foregroundStyle(.secondary)
            }
            Section("워치 건강 기록") {
                Button("HRV · SDNN 확인") { HealthSync.readLatestSdnn(link: link) }
                if let value = link.hrvSdnnValue {
                    Text("\(value.formatted(.number.precision(.fractionLength(0...1)))) ms")
                        .font(.title3.monospacedDigit())
                    if let date = link.hrvSdnnAt {
                        Text(date.formatted(date: .abbreviated, time: .shortened))
                            .font(.caption2).foregroundStyle(.secondary)
                    }
                }
                Text(link.hrvSdnnStatus).font(.caption2).foregroundStyle(.secondary)
                Text("SDNN은 HealthKit 원본 단위로 표시하며 RMSSD로 변환하지 않습니다.")
                    .font(.caption2).foregroundStyle(.secondary)
                Button("ECG 결과 확인") { HealthSync.readLatestECG(link: link) }
                Text(link.ecgStatus).font(.caption2).foregroundStyle(.secondary)
                Text("Apple Watch와 지역에서 ECG 사용이 가능하고 사용자가 HealthKit 읽기를 허용한 경우에만 결과가 나타납니다. 결과는 진단이 아닙니다.")
                    .font(.caption2).foregroundStyle(.secondary)
                Text("Series 7에는 손목 온도 센서가 없습니다.")
                    .font(.caption2).foregroundStyle(.secondary)
            }
        }.navigationTitle("건강")
            .onAppear { liveWorkout.attach(link: link) }
    }
}

private struct DailyView: View {
    @ObservedObject var link: WatchLinkManager
    @AppStorage("watchlink.timer.deadline") private var timerDeadline = 0.0
    @State private var timerMinutes = 5
    @State private var timerStatus = "워치 자체 타이머"
    var body: some View {
        List {
            Section("음악") {
                if let imageData = link.mediaArtworkData, let image = UIImage(data: imageData) {
                    Image(uiImage: image).resizable().scaledToFit().frame(maxHeight: 100).clipShape(RoundedRectangle(cornerRadius: 12))
                }
                Text(link.mediaTitle).font(.headline).lineLimit(2)
                Label(link.mediaIsPlaying ? "재생 중" : "일시 정지", systemImage: link.mediaIsPlaying ? "waveform" : "pause.fill")
                    .font(.caption2)
                    .foregroundStyle(link.mediaIsPlaying ? .green : .secondary)
                if !link.mediaArtist.isEmpty { Text(link.mediaArtist).font(.caption).foregroundStyle(.secondary) }
                if !link.mediaAlbum.isEmpty { Text(link.mediaAlbum).font(.caption2).foregroundStyle(.secondary) }
                HStack {
                    Text("음량")
                    Spacer()
                    Text("\(link.mediaVolumePercent)%").monospacedDigit().foregroundStyle(.secondary)
                }
                HStack {
                    Button { link.music("previous") } label: {
                        Image(systemName: "backward.end.fill")
                    }.disabled(!link.isPaired)
                    Button { link.music(link.mediaIsPlaying ? "pause" : "play") } label: {
                        Image(systemName: link.mediaIsPlaying ? "pause.fill" : "play.fill")
                    }.disabled(!link.isPaired)
                    Button { link.music("next") } label: {
                        Image(systemName: "forward.end.fill")
                    }.disabled(!link.isPaired)
                }
                HStack {
                    Button("−") { link.music("volume_down") }.disabled(!link.isPaired)
                    Button("새로고침") { link.music("refresh") }.disabled(!link.isPaired)
                    Button("+") { link.music("volume_up") }.disabled(!link.isPaired)
                }
            }
            Section("기기 찾기") {
                Button("Galaxy에서 소리 재생") { link.findPhone() }.disabled(!link.isPaired)
            }
            Section("워치 타이머") {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    Text(timerText(at: context.date))
                        .font(.title2.monospacedDigit())
                        .frame(maxWidth: .infinity)
                }
                Stepper("\(timerMinutes)분", value: $timerMinutes, in: 1...120)
                Button("타이머 시작") { startLocalTimer() }
                    .disabled(timerDeadline > Date().timeIntervalSince1970)
                Button("타이머 취소", role: .destructive) { cancelLocalTimer() }
                    .disabled(timerDeadline <= 0)
                Button("Galaxy Clock에서 시작") {
                    timerStatus = link.requestGalaxyTimer(seconds: timerMinutes * 60)
                        ? "Galaxy에 요청했습니다. 알림을 눌러 Clock 타이머를 시작하세요."
                        : "Galaxy WatchLink 연결이 필요합니다."
                }
                .disabled(!link.isPaired)
                Text(timerStatus).font(.caption2).foregroundStyle(.secondary)
                Text("워치 자체 타이머와 Galaxy Clock 타이머는 별개입니다.")
                    .font(.caption2).foregroundStyle(.secondary)
            }
            if let result = link.lastResult { Text(result).font(.caption) }
        }
        .navigationTitle("빠른 제어")
        .onAppear { link.music("refresh") }
    }

    private func timerText(at date: Date) -> String {
        guard timerDeadline > 0 else { return "준비됨" }
        let remaining = max(0, Int(ceil(timerDeadline - date.timeIntervalSince1970)))
        if remaining == 0 { return "완료" }
        return String(format: "%02d:%02d", remaining / 60, remaining % 60)
    }

    private func startLocalTimer() {
        let seconds = timerMinutes * 60
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { granted, _ in
            DispatchQueue.main.async {
                timerDeadline = Date().timeIntervalSince1970 + Double(seconds)
                timerStatus = granted ? "워치 알림이 허용되어 화면이 꺼져도 알립니다." : "알림이 꺼져 있습니다. 워치 자체 타이머는 앱을 열어 둔 동안 표시됩니다."
                if granted {
                    let content = UNMutableNotificationContent()
                    content.title = "타이머 완료"
                    content.body = "WatchLink 타이머가 끝났습니다."
                    content.sound = .default
                    let request = UNNotificationRequest(
                        identifier: "watchlink.local.timer",
                        content: content,
                        trigger: UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(seconds), repeats: false))
                    UNUserNotificationCenter.current().add(request)
                }
            }
        }
    }

    private func cancelLocalTimer() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["watchlink.local.timer"])
        timerDeadline = 0
        timerStatus = "타이머를 취소했습니다."
    }
}

private struct CalendarView: View {
    @ObservedObject var link: WatchLinkManager
    var body: some View {
        List {
            Section("다음 7일") {
                Text(link.calendarStatus).font(.caption).foregroundStyle(.secondary)
                if link.calendarEvents.isEmpty {
                    Text("Galaxy 앱에서 일정 공유를 눌러주세요")
                        .font(.caption)
                } else {
                    ForEach(link.calendarEvents) { event in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(event.title).font(.headline).lineLimit(2)
                            Text(event.start.formatted(date: .abbreviated, time: .shortened))
                                .font(.caption2).foregroundStyle(.secondary)
                            Text("종료 \(event.end.formatted(date: .omitted, time: .shortened))")
                                .font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }.navigationTitle("캘린더")
    }
}

private struct WeatherView: View {
    @ObservedObject var link: WatchLinkManager
    var body: some View {
        List {
            if let weather = link.currentWeather {
                Section(weather.location) {
                    Text("\(weather.temperatureC.formatted(.number.precision(.fractionLength(0))))°")
                        .font(.system(size: 42, weight: .semibold, design: .rounded))
                    Text(weather.condition).font(.headline)
                    LabeledContent("체감", value: "\(weather.feelsLikeC.formatted(.number.precision(.fractionLength(0))))°")
                    LabeledContent("습도", value: "\(weather.humidityPercent)%")
                    LabeledContent("바람", value: "\(weather.windKmh.formatted(.number.precision(.fractionLength(0)))) km/h")
                    LabeledContent("강수", value: "\(weather.precipitationMm.formatted(.number.precision(.fractionLength(1)))) mm")
                    Text("\(link.weatherStatus) · \(weather.source)")
                        .font(.caption2).foregroundStyle(.secondary)
                }
            } else {
                ContentUnavailableView("날씨 없음", systemImage: "cloud.sun", description: Text(link.weatherStatus))
            }
        }.navigationTitle("날씨")
    }
}

private struct SharedContactsView: View {
    @ObservedObject var link: WatchLinkManager
    var body: some View {
        List {
            Section(link.contactsStatus) {
                if link.sharedContacts.isEmpty {
                    Text("Galaxy에서 연락처를 골라 워치로 보내주세요")
                        .font(.caption).foregroundStyle(.secondary)
                }
                ForEach(link.sharedContacts) { contact in
                    NavigationLink {
                        ContactDetailView(link: link, contact: contact)
                    } label: {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(contact.name).font(.headline)
                            Text(contact.number).font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }.navigationTitle("연락처")
    }
}

private struct ContactDetailView: View {
    @ObservedObject var link: WatchLinkManager
    let contact: WatchSharedContact
    @State private var requested = false
    @State private var confirmDial = false
    @State private var messageText = ""
    @State private var confirmMessage = false
    @State private var messageStatus = ""
    var body: some View {
        List {
            Section(contact.name) {
                Text(contact.number).font(.headline)
                Button {
                    confirmDial = true
                } label: {
                    Label("Galaxy에서 전화 확인", systemImage: "phone.arrow.up.right")
                }
                .disabled(!link.isPaired)
                if requested {
                    Text("Galaxy에 확인 알림을 보냈습니다. 번호를 확인한 뒤 직접 발신하세요.")
                        .font(.caption).foregroundStyle(.secondary)
                } else {
                    Text("전화는 Galaxy의 확인을 거쳐 발신됩니다.")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            Section("문자") {
                TextField("내용 입력", text: $messageText)
                Button {
                    confirmMessage = true
                } label: {
                    Label("Galaxy에서 문자 작성", systemImage: "message")
                }
                .disabled(!link.isPaired || messageText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                Text(messageStatus.isEmpty
                     ? "Galaxy의 문자 앱에서 내용을 확인한 뒤 직접 보내세요."
                     : messageStatus)
                    .font(.caption2).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("연락처")
        .alert("Galaxy 발신 화면 열기", isPresented: $confirmDial) {
            Button("취소", role: .cancel) { }
            Button("계속") {
                link.requestDial(contact.number)
                requested = true
            }
        } message: {
            Text("Galaxy에 \(contact.name)의 번호를 보냅니다. Galaxy에서 번호를 확인한 뒤 직접 발신하세요.")
        }
        .alert("Galaxy 문자 작성", isPresented: $confirmMessage) {
            Button("취소", role: .cancel) { }
            Button("작성 화면 열기") {
                link.requestMessage(to: contact.number, name: contact.name, text: messageText)
                messageText = ""
                messageStatus = "Galaxy에 문자 작성 요청을 보냈습니다. 알림을 눌러 내용을 확인하세요."
            }
        } message: {
            Text("\(contact.name)에게 보낼 문자를 Galaxy 알림으로 보냅니다. 문자는 자동 전송되지 않습니다.")
        }
    }
}

private struct CameraRemoteView: View {
    @ObservedObject var link: WatchLinkManager
    var body: some View {
        List {
            Section("Galaxy 카메라") {
                Image(systemName: "camera.fill")
                    .font(.system(size: 34, weight: .medium))
                    .foregroundStyle(.tint)
                    .frame(maxWidth: .infinity)
                Text(link.cameraStatus)
                    .font(.caption)
                Button {
                    link.requestCameraShutter(delaySeconds: 0)
                } label: {
                    Label("지금 촬영", systemImage: "camera.shutter.button")
                }
                .disabled(!link.isPaired)
                Button("3초 타이머") { link.requestCameraShutter(delaySeconds: 3) }
                    .disabled(!link.isPaired)
                Button("10초 타이머") { link.requestCameraShutter(delaySeconds: 10) }
                    .disabled(!link.isPaired)
                HStack {
                    Button("전면 렌즈") { link.requestCameraLens(front: true) }
                    Button("후면 렌즈") { link.requestCameraLens(front: false) }
                }.disabled(!link.isPaired)
                Text("먼저 Galaxy에서 WatchLink 카메라 화면을 열어 주세요. 촬영 사진은 Galaxy에 저장됩니다.")
                    .font(.caption2).foregroundStyle(.secondary)
            }
        }.navigationTitle("카메라 셔터")
    }
}
