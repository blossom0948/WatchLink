# WatchLink Android visual system

## Source of truth

The V5 implementation plan remains the functional and security baseline. Its 83 feature IDs continue to be tracked in [FEATURE_MATRIX.md](FEATURE_MATRIX.md), and this document replaces the earlier V6 visual plan with the V7 EchoPods-informed Android design. The V7 guidance is applied as an independent WatchLink Compose implementation.

The reference was the EchoPods design guide and actual Compose component behavior for grouped rows, toggle motion, sliders, press feedback, and restrained glass. EchoPods source files are GPL-3.0-or-later. No EchoPods source, font, image, screenshot, or copied component was added to WatchLink. WatchLink uses its own component code and wording.

## Product direction

- The home screen is a paired-device surface. A centered title and a single round glass settings control sit above the device preview.
- The first appearance profile is Apple Watch Series 7 aluminum, 41 mm, Starlight. It is explicitly a user-selected preview. GPS versus cellular, band, and actual finish are not inferred from display dimensions.
- The watch render sits on a flat, dark product field. The ring reports only a recent battery sample. Missing or stale telemetry stays unknown.
- Feature routes are grouped once under the device. Settings contains appearance, compatibility, updates, permissions, and diagnostics. The old three-item feature tab bar is removed.
- Grouped surfaces use short labels, system typography, and restrained detail. No SF Pro files are bundled.

## Tokens

| Token | Light | Dark |
|---|---|---|
| App canvas | `#F2F2F7` | `#000000` |
| Group surface | `#FFFFFF` | `#1C1C1E` |
| Main text | `#111315` | `#F4F6F5` |
| Secondary text | `#62696B` | `#B6BEBC` |
| Sea-glass accent | `#007D70` | `#8FE2D2` |
| Group radius | 28 dp | 28 dp |
| Standard row height | 52–56 dp | 52–56 dp |
| Side inset | 16 dp | 16 dp |
| Icon control hit target | 48 dp | 48 dp |

The design uses Android's system sans-serif and normal `sp` sizing. Users can choose system, light, or dark mode in Settings.

## Liquid Glass and motion

The Android app uses the Apache-2.0 `io.github.kyant0:backdrop` library for blur and lens treatment. Glass is limited to small navigation controls, action capsules, and slider thumbs. Long copy, settings, and health readings remain on opaque grouped surfaces. Backdrop capture nodes are siblings of readers to avoid sampling their own subtree. If a device cannot render a glass effect, the component's translucent fill, border, and content remain visible.

Press responses use a restrained spring, page changes use short fade and vertical movement, and face changes crossfade. Standard Compose motion follows Android's system animator scale. The custom slider exposes `ProgressBarRangeInfo` and `SetProgress`, has a 56 dp visual track within a 48 dp-or-larger touch area, and drives media volume or local photo crop values.

## Device appearance and face preview

`watch_s7_41_al_starlight.png` is an original generated render prepared for this app, not Apple product photography. The app does not include Apple's marketing images or native watch-face screenshots. `WKInterfaceDevice` supplies only the public name, model, localized model, watchOS version, screen bounds, and scale. Screen dimensions are not used to identify a Series or finish.

Users may choose a face screenshot through Android Photo Picker. WatchLink reads only the selected URI, downsizes and re-encodes it into app-private storage, which strips metadata, and scopes it to a hash of the trusted pairing public key rather than the Bluetooth address. A crop editor provides zoom and position controls. Users can clear the stored image. No broad gallery permission is requested.

A third-party watchOS app cannot query the active Apple system face through the public API. `CLKWatchFaceLibrary` imports a `.watchface` file and does not reveal the active face. The UI therefore labels imported screenshots as user-selected previews and labels its built-in digital face as a WatchLink preview. Neither changes the active Apple face.

## Routes and retained features

| Route | Primary function |
|---|---|
| My Apple Watch | Product preview, pairing/SAS, fresh battery, last contact, and direct links to V5 features |
| Notifications | Selected Android notification apps, content privacy, reply and snooze flows |
| Calls | Companion association, Telecom state, supported call actions and route display |
| Health | Health Connect permissions and read/write sync paths |
| Appearance | Peer-scoped alias, model information, local screenshot selection and crop |
| Face preview | WatchLink-native preview or the last user-selected screenshot |
| Music | Active Android media session, transport controls, and real Galaxy media-volume slider |
| Find devices | BLE watch find request and local Galaxy notification sound |
| Calendar, weather, contacts, camera | Existing V5 routes and their API permission/error states |
| Settings | Appearance mode, update, notification privacy, quick replies, compatibility, and diagnostics |

Unavailable Apple system actions remain described in the compatibility information rather than represented as active controls.

## Review checklist

- V5 feature access remains reachable from the device home or Settings.
- Review light and dark themes, system font scaling, narrow and wide layouts, and system animator scale.
- Verify unknown and stale battery states, unpaired peer isolation, face photo import/crop/delete, and slider accessibility.
- Capture an emulator screenshot for layout review. A simulator screenshot does not prove Galaxy Bluetooth or Apple Watch behavior.

## References

- [EchoPods](https://github.com/blossom0948/EchoPods) component and visual reference. Its GPL-3.0-or-later code was not copied.
- [AndroidLiquidGlass / Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) library.
- [Apple `WKInterfaceDevice`](https://developer.apple.com/documentation/watchkit/wkinterfacedevice).
- [Apple `CLKWatchFaceLibrary`](https://developer.apple.com/documentation/clockkit/clkwatchfacelibrary).
- [Android Photo Picker](https://developer.android.com/training/data-storage/shared/photo-picker).
- [Series 7 technical specifications](https://support.apple.com/ko-kr/111909).
