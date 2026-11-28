# Metro Home — public preview

Created by **MetroThemeEverything**, with AI assistance for implementation and documentation. See [CREDITS.md](CREDITS.md) for third-party contributions and licenses.

> I made this for my personal use with Codex and I like it. I figured other people might like it too. No trackers, ads, BS, or paid options. Just a clean working Metro style launcher.
>
> — MetroThemeEverything

![Metro Home banner](store-assets/banner-320x180.png)

A free tile launcher for Android TV / Google TV, with square and double-wide tiles, an All Apps page, per-app media tiles, remote button assignments, transparent tiles, weather, wallpapers, and a short turnstile animation when opening apps.

## Download

[Download Metro Home 1.7 preview APK](https://github.com/MetroThemeEverything/Metro-Home/raw/refs/heads/main/downloads/MetroHome-1.7-preview.apk). This is an experimental preview; read [release status](RELEASE-STATUS.md) before installing. Verify the download against [SHA256SUMS.txt](downloads/SHA256SUMS.txt).

Source and support: [MetroThemeEverything/Metro-Home](https://github.com/MetroThemeEverything/Metro-Home). Report problems through [GitHub Issues](https://github.com/MetroThemeEverything/Metro-Home/issues). Please omit private device information and account credentials from reports.

## Controls

- Arrows / OK: select and open a tile.
- Hold OK: move, resize, hide, change app, or open app info.
- All Apps: includes apps hidden from Home.
- TV / Guide or gear: Customize. Remote key support depends on the device.
- Customize > Tile appearance > App opening animation: turnstile cascade or instant. Android's animation-off setting is respected. Back cancels an in-progress launch.
- Customize > Weather > Choose location: search a city/postal code, choose a result, and enable weather.
- Customize > Wallpaper: original offline backgrounds, a local photo, Microsoft Bing daily photos, or a curated Wikimedia Commons rotation. Online downloads are off until a source is explicitly selected. Photo credits identify the image actually cached.

## Optional permissions

Remote remapping uses a key-only accessibility service. It cannot retrieve screen content and does not save key history. Media tiles use notification-listener access for media sessions; notification text is not processed. These features require user approval and work only where the device and source app support them.

Network filtering is optional and off on a fresh installation. It uses Android's VPN interface to filter DNS requests for certain video streaming services and this launcher, in an attempt to reduce advertising. It keeps no DNS logs, does not inspect/decrypt video, and does not send video through a remote VPN server. Android shows its normal consent dialog and VPN status indicator. One experimental hostname is blocked; all other DNS requests go to the network's existing DNS servers. It is not an anonymity VPN and does not guarantee ad removal. Only configured apps are affected. Apps using their own encrypted DNS can bypass the rule. See PRIVACY.md and CREDITS.md.

When enabled, filtering can resume when Home opens. Stop it from Customize > Network filtering or its Android notification. Other VPN apps cannot run concurrently. The implementation handles ordinary UDP DNS requests, with upstream TCP fallback for truncated replies; it is not a general TCP tunnel or firewall.

## Installation and removal

This preview requires Android TV / Google TV, Android 8 or newer. Install the signed APK using your normal trusted APK installation method. Choose the launcher as Home only if your firmware offers that option. Firmware controls default-Home behavior; installing an APK alone cannot guarantee that the stock launcher stops appearing.

The app does not disable or remove any system package. Default Home selection depends on the device firmware. Device-specific system modification scripts are not included.

To undo: select another Home app in Android settings, stop optional filtering, and uninstall this launcher. Other streaming apps and their data are kept. Uninstallation removes this app's VPN connection and its own data. If you manually changed Android's Private DNS or other system settings, restore those separately; this APK does not write those settings.

## Build

Windows PowerShell, JDK 17, Android SDK Platform 35, and Build Tools 35.0.0 are used. Set JAVA_HOME and ANDROID_SDK_ROOT to your existing installations. Keep the signing keystore outside this source folder and provide its password through the METRO_STORE_PASSWORD environment variable.

```powershell
.\build.ps1 -SigningKey ..\release-key.p12 -KeyAlias release
```

For an Android App Bundle, also pass `-Bundletool` with the official bundletool-all JAR. Unsigned development artifacts can be generated with `-Unsigned`. Outputs go to dist/, with SHA-256 checksums. No keystore or password is copied into the project.

The optional -Toolchain parameter supports the original development SDK directory layout; it is not required for a standard Android SDK installation.

Packet checks can be compiled with a JDK, without Android or network access:

```powershell
javac --release 8 -d .build/dns-tests src/local/metro/launcher/DnsWire.java tests/DnsWireTest.java
java -cp .build/dns-tests local.metro.launcher.DnsWireTest
```

## Status

The APK builds and its signatures verify. The AAB validates with official bundletool. The pure-Java DNS codec passes 31 checks. An earlier integrated build passed on-device IPv4/IPv6 block-and-forward diagnostics. The latest Stop lifecycle correction, public weather picker/wallpaper choices, and turnstile animation have not received final device testing. This is a preview, not a verified production release.

Published by MetroThemeEverything. Support is available through GitHub Issues. Real app screenshots and final runtime checks remain outstanding. The banner above is brand artwork, not an app screenshot. This project is not currently distributed through Google Play.

License: MIT for project code and original artwork, with separate third-party rights as described in CREDITS.md and artwork/.
