# WatchLink visual system

The interface follows the calm, grouped iOS direction used in the earlier EchoPods project. WatchLink uses its own Compose components, tokens, wording, and icons. No EchoPods source code, screenshots, fonts, or assets were copied.

## Visual decisions

- Light canvas `#F2F2F7`, white grouped surfaces, dark primary text, and muted secondary labels.
- Dark canvas `#000000`, grouped surfaces `#1C1C1E`, and high-contrast primary labels.
- WatchLink blue `#007AFF` for primary actions and selection, with Apple green `#34C759` for positive connection states.
- Large Korean page headings, readable status copy, compact grouped settings, and a floating three-item tab bar.
- The Android navigation follows the observed Apple Watch app structure. **내 시계** is the connection dashboard and settings list, **기능** is a gallery of real WatchLink features, and **발견하기** contains setup guidance and compatibility limits.
- The My Watch page uses a watch identity/status card followed by native-style grouped rows for notifications, calls, health, calendar, weather, contacts, camera, and settings. Descriptive filler under each row was removed.
- The Features tab is a compact categorized list. Discover separates app-level WatchLink functions from Apple system functions that are unavailable through the current public APIs.
- Notifications now has searchable, icon-labelled Android app rows and a local RemoteInput test alert. Settings can export a sanitized diagnostics text file through Android's document picker.
- The Settings page includes an Apple-style grouped update card with installed version, check status, progress, release notes, and a clear install action.
- The Android tab capsule uses a translucent gradient, a fine highlight stroke, a soft shadow, and a selected-item lens. Compose draws this as a glass-style treatment. Apple’s SwiftUI Liquid Glass API is unavailable to Android apps.
- The iPhone test peer uses SwiftUI's grouped list and tab controls. On iOS 26 and newer, the search action uses the native `.glassProminent` button style and the connection status uses `.glassEffect(.regular, in: Capsule())`. Earlier iOS versions use standard SwiftUI controls.
- The watch pairing controls keep their availability-gated native `glassEffect` on watchOS 26 and newer. Older watchOS versions fall back to standard controls.
- The iPhone test peer includes a **화면 켜짐 유지** setting. When enabled, `UIApplication.shared.isIdleTimerDisabled` is set while the peer is active.

## Glass and content hierarchy

Glass-like styling is reserved for the floating tab control and small status treatments. Health data and long settings lists remain on solid grouped surfaces for legibility. Native Liquid Glass is used only by SwiftUI targets.

See [Apple's material guidance](https://developer.apple.com/design/human-interface-guidelines/materials), [the SwiftUI `glassEffect` API](https://developer.apple.com/documentation/SwiftUI/View/glassEffect%28_%3Ain%3A%29), and [Apple's Liquid Glass adoption overview](https://developer.apple.com/documentation/TechnologyOverviews/adopting-liquid-glass).

## Interaction and accessibility

- The tab targets are taller than the icon and label, with color and text indicating selection.
- Main actions use full-width buttons with clear verbs and visible permission or pairing requirements.
- Empty readings use an em dash. No health or battery sample is generated to fill empty states.
- Screens use the system tab bar and grouped-list scrolling, with content padding for the final row.
- SwiftUI controls use native Digital Crown scrolling and VoiceOver labels. Android controls retain Material semantics and system text scaling.

## Current screen set

| Surface | Main content |
|---|---|
| My Watch | WatchLink connection state, battery, last packet, pairing code, haptic request, and grouped links to working feature screens |
| Notifications | Listener access, searchable allowed app list, local reply test, privacy switch, and current sync status |
| Calls | Companion association, Telecom permission, supported request flow, and audio-route statement |
| Health | Today Health Connect aggregate readings and permission controls |
| Settings | Privacy, permissions, sanitized diagnostic export, app updates, battery, and local pairing-key reset |

The iPhone 13 mini is paired to Xcode over USB. The built-in Apple Watch app was inspected on the physical phone. No Apple Watch is paired, so My Watch showed the first-pairing guide. Face Gallery and Discover were accessible. The iPhone test peer is only a developer BLE tool. The revised Android home screen was launched and captured on the `echo_verify` emulator at 1080 × 2400. This confirms layout rendering only. It does not verify Galaxy hardware, BLE communication, or Apple Watch delivery. A physical Apple Watch Series 7 GPS and its installed watchOS version remain unavailable.
