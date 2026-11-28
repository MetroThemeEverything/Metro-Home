# Metro Home 1.7 preview

Prepared November 28, 2026. Published by MetroThemeEverything under the MIT license, with separate third-party rights listed in CREDITS.md.

## Verified

- APK v2/v3 signatures verified; Android App Bundle validated with official bundletool 1.18.3.
- Android TV / Google TV, minimum Android 8 (SDK 26), target SDK 34, compiled with SDK 35. No native shared libraries.
- DNS codec passes 31 packet checks. An earlier integrated build passed on-device IPv4/IPv6 block-and-forward diagnostics.
- Five optional Commons image URLs downloaded successfully during preparation. Recorded sources and licenses appear in CREDITS.md and the image catalog.

## Testing still needed

- Final filtering Start/Stop lifecycle behavior, restart behavior, and playback compatibility.
- Turnstile animation, cancellation, and reduced-motion behavior on a real device.
- Public weather location picker and wallpaper-provider controls on a real device.
- Layout retention, media tiles, and remote button behavior across supported devices.

Ad removal in the final native 1.7 build is unverified and is not guaranteed. Optional filtering can cause playback errors; keep it off if it interferes with playback. Earlier diagnostics establish DNS handling, not ad-removal effectiveness.

The brand banner is not an app screenshot. Final app screenshots are still pending. This preview has not been submitted to Google Play.
