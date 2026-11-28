# Store listing draft

Created by MetroThemeEverything, with AI assistance. Third-party credits and licenses are documented in CREDITS.md.

Working name: Metro Home. An existing Windows widget uses the same name; this is not a trademark-clearance claim. GitHub release first; Google Play is deferred.
Price: free. No subscriptions, in-app purchases, or developer advertising.

Short description:
A customizable tile launcher for Android TV with live media and remote controls.

Full description:
Make your TV Home screen your own. Arrange square, tiny, double-wide, and large tiles; adjust colors and transparency; and keep every installed app available through All Apps.

See supported media-session titles and artwork on app tiles, add weather for a location you select, and choose an offline background, local photo, or optional online wallpaper. A short 3D turnstile animation opens app tiles, with an instant option for reduced motion.

Supported remote buttons can open the apps you choose. This feature uses an optional, key-only Android accessibility service and depends on your remote/device. It cannot read screen content and does not keep key history. Live media tiles require optional notification access; notification text is not processed.

Optional network filtering uses Android's VPN interface locally to filter DNS requests for certain video streaming services, to try to reduce advertising. It does not route video through a remote VPN, decrypt streams, hide your IP, or guarantee ad removal. No DNS traffic logs are saved. It is off until enabled, requires Android's VPN approval, and can be stopped at any time. One VPN may run at a time.

No accounts, analytics SDKs, or developer-operated servers. Optional weather and wallpaper providers receive the public IP and the information needed for those requests. See the privacy policy for provider details.

Default launcher support, remote key support, and media metadata availability vary by firmware and app. The launcher does not remove system software or bypass streaming subscriptions.

## Submission work remaining

- Publisher: MetroThemeEverything. Repository: https://github.com/MetroThemeEverything/Metro-Home. Support: repository Issues. Privacy policy: PRIVACY.md in the repository; a Play submission may require a separately hosted policy page.
- Actual screenshots from the final APK; do not label design mockups as screenshots.
- Google Play accessibility declaration, VPN declaration and demonstration, foreground-service declaration, Data safety, content rating, TV device/testing setup, and review.
- Accurately describe the filtering purpose and technical scope in reviewer forms. Generic public service wording must not conceal the feature from review or claim an unrelated purpose.
- Resolve VPN eligibility with Play: launcher functionality alone does not establish eligibility under the allowed-use policy. Do not promise acceptance or secretly enable omitted functionality after review.
- Complete on-device tests of final Stop/restart behavior, layout retention, media and playback, new weather/location UI, online wallpaper choices, and turnstile/cancellation/reduced-motion behavior.
- Confirm any account-specific closed-testing and release requirements in Play Console. No account has been accessed or publication attempted.

Policy references:
https://support.google.com/googleplay/android-developer/answer/12564964
https://support.google.com/googleplay/android-developer/answer/10964491
https://support.google.com/googleplay/android-developer/answer/11926878

