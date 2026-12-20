import SwiftUI

@main
struct WatchLinkWatchApp: App {
    @StateObject private var link = WatchLinkManager()

    var body: some Scene {
        WindowGroup {
            NavigationStack {
                List {
                    Section("연결") {
                        Label(link.status, systemImage: link.isPaired ? "link" : "link.badge.plus")
                        if let sas = link.sas {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("이번 연결 확인 코드")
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
                    Section("기능") {
                        NavigationLink("알림 · 답장") { NotificationList(link: link) }
                        NavigationLink("전화 제어") { CallView(link: link) }
                        NavigationLink("건강 동기화") { HealthView(link: link) }
                        NavigationLink("음악 · 폰 찾기") { DailyView(link: link) }
                    }
                    Section("기기") {
                        Label("워치 배터리", systemImage: "battery.75")
                        Text(link.batteryPercent.map { "\($0)% · 마지막 읽음" } ?? "배터리 상태 확인 불가")
                            .font(.caption).foregroundStyle(.secondary)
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
            .onAppear { link.start() }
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
            if note.canReply {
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
                    Label("통화 음성은 Galaxy에서 재생", systemImage: "speaker.wave.2")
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
            Button(syncing ? "동기화 중" : "지난 24시간 동기화") {
                syncing = true
                HealthSync.sync(link: link) { syncing = false }
            }.disabled(syncing || !link.isPaired)
            Text("걸음·심박·이동 거리·활동 칼로리를 지난 24시간 기준으로 보냅니다. HealthKit과 Galaxy Health Connect 항목별 권한이 필요합니다.")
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
