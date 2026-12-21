import SwiftUI
import UIKit

@main
struct WatchLinkWatchApp: App {
    @StateObject private var link = WatchLinkManager()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                List {
                    Section("연결") {
                        Label(link.status, systemImage: link.isPaired ? "link" : "link.badge.plus")
                            .contentTransition(.opacity)
                        if let sas = link.sas {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("확인 코드")
                                Text(sas).font(.title2).monospacedDigit()
                                if !link.isPaired {
                                    Button("Galaxy와 같은 코드입니다") { link.confirmPairing() }
                                        .buttonStyle(.borderedProminent)
                                        .watchLinkGlassEffect()
                                }
                            }
                        }
                        if let lastSeen = link.lastSeen {
                            Text("마지막 통신: \(lastSeen.formatted(date: .omitted, time: .shortened))")
                                .font(.caption2).foregroundStyle(.secondary)
                        }
                    }
                    Section("Galaxy 알림") {
                        Label(link.notificationPermissionStatus, systemImage: "bell.badge")
                            .font(.caption).foregroundStyle(.secondary)
                        Button("워치 알림 허용") { link.requestNotificationPermission() }
                            .buttonStyle(.bordered)
                        Text("허용한 Galaxy 앱 알림과 답장을 표시합니다.")
                            .font(.caption2).foregroundStyle(.secondary)
                    }
                    Section("기능") {
                        NavigationLink("알림 · 답장") { NotificationList(link: link) }
                        NavigationLink("전화 제어") { CallView(link: link) }
                        NavigationLink("건강 동기화") { HealthView(link: link) }
                        NavigationLink("음악 · 폰 찾기") { DailyView(link: link) }
                        NavigationLink("캘린더") { CalendarView(link: link) }
                        NavigationLink("날씨") { WeatherView(link: link) }
                        NavigationLink("연락처") { SharedContactsView(link: link) }
                        NavigationLink("Galaxy 카메라") { CameraRemoteView(link: link) }
                    }
                    Section("기기") {
                        Label("워치 배터리", systemImage: "battery.75")
                        Text(link.batteryPercent.map {
                            "\($0)% · \(link.batteryCharging ? "충전 중" : "마지막 읽음")"
                        } ?? "배터리 상태 확인 불가")
                            .font(.caption).foregroundStyle(.secondary)
                            .contentTransition(.numericText())
                            .animation(.snappy(duration: 0.24), value: link.batteryPercent)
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
                link.setAppVisible(scenePhase == .active)
                link.start()
            }
            .onChange(of: scenePhase) { _, phase in link.setAppVisible(phase == .active) }
            .animation(.snappy(duration: 0.22), value: link.isPaired)
            .animation(.snappy(duration: 0.22), value: link.notifications.count)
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
    var body: some View {
        List {
            if link.notifications.isEmpty { Text("전달된 알림이 없습니다") }
            ForEach(link.notifications) { note in
                NavigationLink {
                    NotificationDetail(link: link, note: note)
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(link.hideNotificationContent ? "알림 내용 가림" : note.title).font(.headline)
                        if !link.hideNotificationContent {
                            Text(note.body).font(.caption).lineLimit(2)
                        }
                        Text(note.package).font(.caption2).foregroundStyle(.secondary)
                    }
                }
            }
        }.navigationTitle("Galaxy 알림")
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
                            .disabled(!link.isPaired)
                    }
                }
                TextField("답장 받아쓰기 또는 입력", text: $replyText)
                Button("답장 보내기") { link.reply(to: note.id, text: replyText); replyText = "" }
                    .disabled(replyText.isEmpty || !link.isPaired)
            }
            Button("15분 미루기") { link.snooze(note.id, minutes: 15) }.disabled(!link.isPaired)
        }.navigationTitle("알림")
    }
}

private struct CallView: View {
    @ObservedObject var link: WatchLinkManager
    @State private var number = ""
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
            Section("Galaxy에서 발신") {
                TextField("전화번호 입력", text: $number)
                Button {
                    link.requestDial(number)
                    number = ""
                } label: {
                    Label("Galaxy 전화 앱에서 확인", systemImage: "phone.arrow.up.right")
                }
                .disabled(number.trimmingCharacters(in: .whitespacesAndNewlines).count < 3 || !link.isPaired)
                Text("Galaxy에 확인 알림이 도착합니다. 알림을 누르고 번호를 확인한 뒤 직접 발신하세요.")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
        }.navigationTitle("전화 제어")
    }
}

private struct HealthView: View {
    @ObservedObject var link: WatchLinkManager
    @State private var syncing = false
    var body: some View {
        List {
            Text(link.healthStatus)
            Button(syncing ? "동기화 중" : "지난 7일 동기화") {
                syncing = true
                HealthSync.sync(link: link) { syncing = false }
            }.disabled(syncing || !link.isPaired)
            Text("최근 7일 · HealthKit 10개 항목 · 양쪽 기기의 권한 필요")
                .font(.caption)
        }.navigationTitle("건강")
    }
}

private struct DailyView: View {
    @ObservedObject var link: WatchLinkManager
    var body: some View {
        List {
            Section("음악") {
                HStack {
                    Button("이전") { link.music("previous") }
                    Button("재생") { link.music("play") }
                }
                HStack {
                    Button("일시정지") { link.music("pause") }
                    Button("다음") { link.music("next") }
                }
            }
            Section("기기 찾기") {
                Button("Galaxy에서 소리 재생") { link.findPhone() }
            }
            if let result = link.lastResult { Text(result).font(.caption) }
        }
        .navigationTitle("빠른 제어")
        .disabled(!link.isPaired)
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
    var body: some View {
        List {
            Section(contact.name) {
                Text(contact.number).font(.headline)
                Button {
                    link.requestDial(contact.number)
                    requested = true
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
        }.navigationTitle("연락처")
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
                    link.requestCameraShutter()
                } label: {
                    Label("사진 촬영", systemImage: "camera.shutter.button")
                }
                .disabled(!link.isPaired)
                Text("먼저 Galaxy에서 WatchLink 카메라 화면을 열어 주세요. 촬영 사진은 Galaxy에 저장됩니다.")
                    .font(.caption2).foregroundStyle(.secondary)
            }
        }.navigationTitle("카메라 셔터")
    }
}
