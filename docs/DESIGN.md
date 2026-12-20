# WatchLink visual system

The interface follows the calm, grouped iOS direction used in the earlier EchoPods project. WatchLink uses its own Compose components, tokens, wording, and icons. No EchoPods source code, screenshots, fonts, or assets were copied.

## Visual decisions

- Light canvas `#F2F2F7`, white grouped surfaces, dark primary text, and muted secondary labels.
- Dark canvas `#000000`, grouped surfaces `#1C1C1E`, and high-contrast primary labels.
- WatchLink blue `#007AFF` for primary actions and selection, with Apple green `#34C759` for positive connection states.
- Large Korean page headings, readable status copy, compact grouped settings, and a floating three-item tab bar.
- The Android navigation follows the observed Apple Watch app structure. **내 시계** is the connection dashboard and settings list, **기능** is a gallery of real WatchLink features, and **발견하기** contains setup guidance and compatibility limits.
- The My Watch page retains a settings search and routes to notifications, calls, health, privacy, and diagnostics. Feature tiles link to those same working screens.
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
| My Watch | WatchLink connection state, battery, last packet, pairing code, haptic request, settings search, and links to the feature screens |
| Notifications | Listener access, allowed app list, privacy switch, and current sync status |
| Calls | Companion association, Telecom permission, supported request flow, and audio-route statement |
| Health | Today Health Connect aggregate readings and feature evidence registry |
| Settings | Privacy, permissions, connection diagnostics, app updates, battery, and local pairing-key reset |

The iPhone 13 mini is paired to Xcode over USB. The built-in Apple Watch app was inspected on the physical phone. No Apple Watch is paired, so My Watch showed the first-pairing guide. Face Gallery and Discover were accessible. The iPhone test peer is only a developer BLE tool. The revised Android navigation compiled and its unit tests passed. A fresh visual render was blocked when the Android emulator's System UI became unresponsive. A physical Apple Watch Series 7 GPS and its installed watchOS version remain unavailable.
