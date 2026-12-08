<p align="center">
  <img src="app/src/main/res/drawable-nodpi/reelio_launcher_art.png" alt="Reelio mascot" width="144">
</p>

<h1 align="center">Reelio</h1>
<p align="center">A free Android helper for spending less time in Instagram Reels.</p>
<p align="center">No subscription · No ads · No account</p>

## Download

**Current version: 1.7.0** · Android 8.0 or newer

[Download the Reelio APK](https://raw.githubusercontent.com/aounkazmi-dev/Reelio/main/downloads/Reelio-v1.7.0.apk) · [Verify its SHA-256](downloads/Reelio-v1.7.0.apk.sha256)

The APK is sideloaded from GitHub, not distributed through Google Play. Android may warn that it was installed from outside the Play Store or that it uses Accessibility. Review those prompts carefully. Keep Play Protect enabled; if your phone blocks the install without offering an explicit way to continue, do not bypass its protections.

## What Reelio does

- Shows a small pet badge with your Reels count for today while you are in Instagram's Reels viewer.
- Counts identified Reels, not ordinary Instagram feed scrolling. The daily count resets at local midnight.
- Lets you set a daily Reel limit and a repeating quiet-hours schedule, including schedules that cross midnight.
- Covers the Reels viewer with a pause screen when quiet hours begin or your limit is reached, with a button to leave Instagram.
- Keeps settings and counts on your device. Reelio is free and has no subscription, ads, account, or analytics.

## Install and set up

1. Download the APK on your Android phone and open it from Downloads. If Android asks, allow the browser or file manager to install this APK.
2. Open Reelio and tap **Set up access**. Follow its link to Accessibility settings, find Reelio under downloaded or installed apps, and enable the service.
3. On Android 13 and newer, Android may first require **Allow restricted settings**: open **Settings → Apps → Reelio → ⋮ → Allow restricted settings**, then return to Accessibility and enable Reelio. Menu names differ across Android versions and phone makers.
4. Return to Reelio, choose your daily limit and quiet hours, then open Instagram and enter Reels.

Accessibility is required for live counting and blocking. Android does not let an APK grant this access silently. Since Reelio is sideloaded, Android may show an additional Play Protect or restricted-settings warning. Do not disable Play Protect globally.

### Updating an older Reelio install

The first public APK uses Reelio's stable CI debug-signing key. Android may reject it as an update if an earlier test APK was signed with a different temporary key. If that happens, uninstall the old Reelio build and install this APK. Uninstalling clears Reelio's locally saved count and settings.

## Counting and blocking notes

Instagram does not provide Reelio with an official Reel-counting API. Reelio identifies the Reels viewer through Android Accessibility and looks for changes in the visible Reel's labels or page position. It waits for changes to settle to avoid counting every accessibility refresh as a new Reel. The counter is therefore a best-effort estimate: Instagram can change its accessibility information, and some Reels may be missed or counted late on some versions. The blocker also depends on Reelio's Accessibility service remaining enabled by Android.

If the counter or blocker stops responding, reopen Reelio and check that its Accessibility service is still enabled. Android battery controls can also stop background accessibility services on some phones. For a bug report, include your Reelio version, Android version, Instagram version, and the steps to reproduce; please leave out private feed screenshots or account details.

## Privacy

Reelio declares no Internet permission. It reads visible accessibility labels locally to recognize Reels and control the blocker; it does not upload screen text, screenshots, counts, or settings. Accessibility is a sensitive permission because Android allows the enabled service to observe parts of the screen and perform actions. Only enable it if you trust this app and its source.

## Build from source

Requirements: JDK 17, Android SDK Platform 35, and Gradle 8.13. From the repository root:

```sh
gradle :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. GitHub Actions also builds the APK on pushes to `main`; those workflow artifacts are temporary, so the versioned APK linked above is the stable download for this release.

## Project notes

Reelio is an independent project and is not affiliated with Instagram or Meta. The repository currently has no license file; making it public does not grant permission to reuse or redistribute its source code. You can still download and install the APK linked above.
