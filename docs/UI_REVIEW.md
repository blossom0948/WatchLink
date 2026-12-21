# WatchLink V7 UI review

## Implemented

- Centered device header with a 48 dp glass settings control and glass back control on detail routes.
- Original transparent Series 7 41 mm Starlight preview, with the generated nature of the asset disclosed in [ASSET_LICENSES.md](ASSET_LICENSES.md).
- Independent selected appearance versus public watch telemetry. Battery is displayed only while its sample is recent.
- Grouped 28 dp list surfaces, system sans-serif typography, minimal route rows, sea-glass light/dark palettes, and motion feedback.
- Actual connection and SAS actions, watch-find request, media transport and media-volume control, local photo picker/crop/delete, update and settings routes.
- Local photo previews are peer-scoped from the trusted public key and stored in app-private storage.

## Emulator captures

The app was installed and opened in the `medium_phone` Android emulator at 720 × 1600, 280 dpi. Home, Appearance, Settings, and the explicit dark theme were opened and inspected. The final home capture is [watchlink-v7-home-final.png](../work/watchlink-v7-home-final.png). Appearance and Settings captures are [watchlink-v7-appearance.png](../work/watchlink-v7-appearance.png) and [watchlink-v7-settings-final.png](../work/watchlink-v7-settings-final.png). The dark theme capture is [watchlink-v7-dark.png](../work/watchlink-v7-dark.png).

The Music route was opened and the real Android volume control was visible. Its missing-permission message was shortened afterward. The final message change passed the full test/build script, but that particular screen was not captured again. No emulator screen proves physical BLE or watchOS behavior.

## Manual review still required

- Galaxy hardware review for BLE pairing, animation performance, media-volume behavior, CameraX, and phone/OEM contrast.
- Apple Watch Series 7 review for the rendered face mask, telemetry freshness, and physical size/finish resemblance.
- Accessibility review with TalkBack and Android display/font scaling.
- Foldable and large-screen screenshots.
- Reduced/zero animator-scale review. Compose motion uses the system animator scale, but this is not a full accessibility audit.

Emulator evidence, when captured, confirms layout and route rendering only. It cannot confirm physical Galaxy or Apple Watch communication.
