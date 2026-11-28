# Privacy — public preview

Updated November 28, 2026. Publisher: MetroThemeEverything. Project: https://github.com/MetroThemeEverything/Metro-Home. Support and privacy questions: https://github.com/MetroThemeEverything/Metro-Home/issues. Issues are public; do not include sensitive personal information.

The launcher has no accounts, analytics SDKs, ad SDKs, or developer-operated backend. Home layout, colors, button choices, selected weather location, and cached images/weather stay on the device. Uninstalling removes the app's own data. No permission to obtain the device's location is requested.

## Weather and location search

Off until configured. A city/postal-code search is sent over HTTPS to geocoding-api.open-meteo.com. Selecting a result enables forecast requests to api.open-meteo.com using that result's coordinates. The provider receives the public IP and request contents. Forecast data is cached, normally refreshed at most every 45 minutes while Home is open. Automatic updates can be switched off.

Open-Meteo is an independent provider and may retain request logs containing coordinates and IP information under its own policy: https://open-meteo.com/en/terms. The launcher developer does not receive these queries. Weather data is attributed to Open-Meteo under CC BY 4.0.

## Wallpapers

Original bundled backgrounds require no network access. A local photo is read only after the user chooses it through Android's document picker; no broad photo-library permission is requested.

Online wallpaper sources are optional. Microsoft Bing metadata/images use www.bing.com. Commons images use thumb.wikimedia.org or upload.wikimedia.org from a bundled catalog with recorded licenses. The providers receive the public IP associated with each download. The app does not send account IDs, device IDs, or location to these wallpaper providers. No cookies are set by the app, and no attribution tracking parameters are included in the curated Commons image URLs. Redirects to other hosts are not followed. Successful images and their credits are cached; automatic refresh is at most once per local day while Home is open. Users can turn downloads off.

Microsoft privacy: https://privacy.microsoft.com/privacystatement
Wikimedia privacy: https://foundation.wikimedia.org/wiki/Policy:Privacy_policy

## Media tiles and remote buttons

The optional notification-listener grant lets the app obtain media-session title, artist, and artwork from Android. Notification text is not read or saved. Recent media details are held only in bounded RAM and cleared when the process/listener stops.

The optional accessibility service handles supported remote keys only. It cannot retrieve window/screen content. It does not monitor ordinary app launches or keep key history. No accessibility data is uploaded.

## Optional VPN/DNS filtering

Off on a fresh installation. Android's VPN interface is used locally to filter DNS requests for certain video streaming services and the launcher, to try to reduce advertising. Only configured app UIDs are included. Other apps retain their normal network connection.

The filter reads the DNS names it receives, checks an exact local hostname rule, and forwards allowed queries to the existing underlying network DNS servers. Blocked names receive a local empty-address response. Queries are not sent to a new developer-operated DNS or VPN service. The existing network/ISP DNS providers can process/log forwarded DNS under their own policies. DNS to the underlying resolver is not encrypted by this feature.

The app does not capture/decrypt video, forward video through a remote VPN server, hide the user's IP, or provide anonymity. No DNS traffic logs or browsing histories are written. Only aggregate session counters are kept in RAM. There are no automatic blocklist downloads. Android displays its VPN consent and status indicator; only one VPN app can be active at a time.

Filtering may be stopped in Customize > Network filtering or the foreground notification. Resume when Home opens is configurable and applies only while filtering remains enabled. The filter can fail to remove ads, cause playback errors, or be bypassed by encrypted DNS. It is experimental.
