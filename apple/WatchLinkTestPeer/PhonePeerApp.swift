import SwiftUI
import UIKit

@main
struct WatchLinkTestPeerApp: App {
    @StateObject private var peer = PhonePeerManager()
    @AppStorage("keep_screen_awake") private var keepScreenAwake = true
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            PhonePeerView(peer: peer, keepScreenAwake: $keepScreenAwake)
                .onAppear { UIApplication.shared.isIdleTimerDisabled = keepScreenAwake }
                .onChange(of: keepScreenAwake) { _, value in
                    UIApplication.shared.isIdleTimerDisabled = value
                }
                .onChange(of: scenePhase) { _, phase in
                    UIApplication.shared.isIdleTimerDisabled = phase == .active && keepScreenAwake
                }
                .onDisappear { UIApplication.shared.isIdleTimerDisabled = false }
        }
    }
}

private struct PhonePeerView: View {
    @ObservedObject var peer: PhonePeerManager
    @Binding var keepScreenAwake: Bool

    var body: some View {
        TabView {
            WatchHomeView(peer: peer)
                .tabItem { Label("내 시계", systemImage: "applewatch") }

            NotificationInboxView(peer: peer)
                .tabItem { Label("알림", systemImage: "bell") }

            PeerDiagnosticsView(peer: peer, keepScreenAwake: $keepScreenAwake)
                .tabItem { Label("진단", systemImage: "waveform.path.ecg") }
        }
        .tint(.blue)
    }
}

private struct WatchHomeView: View {
    @ObservedObject var peer: PhonePeerManager

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 16) {
                        HStack(spacing: 14) {
                            Image(systemName: "applewatch")
                                .font(.system(size: 24, weight: .medium))
                                .foregroundStyle(.white)
                                .frame(width: 50, height: 50)
                                .background(.blue.gradient, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                            VStack(alignment: .leading, spacing: 4) {
                                Text("WatchLink")
                                    .font(.headline)
                                Text("iPhone 테스트 피어")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                            }

                            Spacer(minLength: 8)
                            ConnectionStatus(isConnected: peer.isPaired, isBusy: peer.isScanning)
                        }

                        Text(peer.status)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)

                        SearchGalaxyButton(isScanning: peer.isScanning) {
                            peer.isScanning ? peer.stopScanning() : peer.startScanning()
                        }
                    }
                    .padding(.vertical, 8)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
                }

                Section("보안 연결") {
                    LabeledContent("Galaxy", value: peer.deviceName ?? "검색 대기")
                    if let sas = peer.sas {
                        HStack {
                            Text("비교 코드")
                            Spacer()
                            Text(sas)
                                .font(.title3.monospacedDigit().weight(.semibold))
                                .tracking(2)
                                .accessibilityLabel("비교 코드 \(sas)")
                        }
                        if peer.isPaired {
                            Label("양쪽 기기에서 확인됨", systemImage: "checkmark.shield.fill")
                                .foregroundStyle(.green)
                        } else {
                            Button("두 기기의 코드가 같아요") { peer.confirmPairing() }
                                .tint(.blue)
                        }
                    } else {
                        Text("Galaxy를 찾으면 두 기기에서 같은 확인 코드를 비교합니다.")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }

                Section("연결 도구") {
                    Button {
                        peer.isScanning ? peer.stopScanning() : peer.startScanning()
                    } label: {
                        Label(peer.isScanning ? "검색 중지" : "Galaxy 검색", systemImage: "antenna.radiowaves.left.and.right")
                    }
                    .disabled(peer.isPaired)

                    Button {
                        peer.sendPing()
                    } label: {
                        Label("암호화 ping 보내기", systemImage: "arrow.up.right.circle")
                    }
                    .disabled(!peer.isPaired)
                }

                Section {
                    Text("테스트 피어는 Apple Watch 초기 설정이나 Series 7 연결을 검증하지 않습니다. 건강 기록과 통화 오디오는 전송하지 않습니다.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .listRowBackground(Color.clear)
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("내 시계")
            .navigationBarTitleDisplayMode(.large)
        }
    }
}

private struct NotificationInboxView: View {
    @ObservedObject var peer: PhonePeerManager

    var body: some View {
        NavigationStack {
            List {
                if let notification = peer.latestNotification {
                    Section("최근 Android 알림") {
                        Text(notification)
                            .font(.body)
                            .textSelection(.enabled)
                            .padding(.vertical, 4)
                    }
                } else {
                    ContentUnavailableView(
                        "받은 알림 없음",
                        systemImage: "bell.badge",
                        description: Text("Galaxy에서 알림 미러링을 켜고, 앱 알림이 도착하면 여기에 표시됩니다.")
                    )
                    .listRowBackground(Color.clear)
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("알림")
        }
    }
}

private struct PeerDiagnosticsView: View {
    @ObservedObject var peer: PhonePeerManager
    @Binding var keepScreenAwake: Bool

    var body: some View {
        NavigationStack {
            List {
                Section("연결 상태") {
                    LabeledContent("상태", value: peer.status)
                    LabeledContent("기기", value: peer.deviceName ?? "연결 전")
                    LabeledContent("암호화 세션", value: peer.isPaired ? "준비됨" : "대기 중")
                }

                Section("화면") {
                    Toggle("화면 켜짐 유지", isOn: $keepScreenAwake)
                    Text(keepScreenAwake
                         ? "WatchLink Peer가 앞에 열려 있는 동안 화면이 꺼지지 않습니다."
                         : "iPhone의 자동 잠금 설정을 따릅니다.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }

                Section("진단 기록") {
                    if peer.log.isEmpty {
                        Text("연결을 시작하면 기록이 여기에 쌓입니다.")
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(Array(peer.log.enumerated()), id: \.offset) { _, line in
                            Text(line)
                                .font(.caption.monospaced())
                                .textSelection(.enabled)
                                .padding(.vertical, 2)
                        }
                    }
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
            .background(Color(uiColor: .systemGroupedBackground))
            .navigationTitle("진단")
        }
    }
}

private struct ConnectionStatus: View {
    let isConnected: Bool
    let isBusy: Bool

    private var title: String {
        if isConnected { "연결됨" }
        else if isBusy { "검색 중" }
        else { "대기 중" }
    }

    private var color: Color {
        isConnected ? .green : (isBusy ? .blue : .secondary)
    }

    var body: some View {
        HStack(spacing: 5) {
            Circle().fill(color).frame(width: 7, height: 7)
            Text(title).font(.caption.weight(.semibold))
        }
        .foregroundStyle(color)
        .padding(.horizontal, 10)
        .padding(.vertical, 7)
        .background(.thinMaterial, in: Capsule())
        .modifier(AvailableGlass(shape: Capsule()))
    }
}

private struct SearchGalaxyButton: View {
    let isScanning: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(isScanning ? "검색 중지" : "Galaxy 검색", systemImage: isScanning ? "stop.fill" : "antenna.radiowaves.left.and.right")
                .frame(maxWidth: .infinity)
                .contentTransition(.symbolEffect(.replace))
        }
        .controlSize(.large)
        .modifier(AvailableGlassButton())
    }
}

private struct AvailableGlass: ViewModifier {
    let shape: Capsule

    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular, in: shape)
        } else {
            content
        }
    }
}

private struct AvailableGlassButton: ViewModifier {
    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.buttonStyle(.glassProminent)
        } else {
            content.buttonStyle(.borderedProminent)
        }
    }
}
