# Reelio

Reelio is a free Android focus app built around a Reels counter and blocking controls. It keeps its settings and counts on the phone.

## What it does

- Counts the Reel viewer when it opens, then counts settled page changes rather than every accessibility callback.
- Shows the supplied Reelio cat beside the count in the app and in a compact translucent badge over Instagram Reels.
- Resets today's count at local midnight and lets you set a daily limit.
- Lets you set a repeating quiet-hours window, including windows that cross midnight.
- Places a full-screen block over the Reels viewer during quiet hours or after you reach the limit.
- Stores settings and counts on the device. The app has no network permission, account, ads, or paid tier.

## Build and install

Open this folder in Android Studio, install Android SDK 35 if prompted, and run the `app` configuration on an Android device running Android 8.0 or newer. The project uses Android Gradle Plugin 8.13.2, Gradle 8.13, and JDK 17 or newer. You can also build a debug APK with `gradle :app:assembleDebug` after installing those prerequisites; Android Studio will show the APK under `app/build/outputs/apk/debug/`.

The included GitHub Actions workflow builds the debug APK on pushes to `main` and manual runs, then attaches `reelio-debug-apk` as a downloadable workflow artifact.

The source repository keeps build artifacts out of Git; the APK is available from the GitHub Actions artifact produced by the workflow.

On the phone, open Reelio and tap **Set up access**. For APK installs on Android 13 or newer, first open **Settings > Apps > Reelio > ⋮ > Allow restricted settings**, confirm, then return to Reelio and enable Reelio under **Accessibility > Downloaded apps**. Android requires this one-app approval before a sideloaded app can use Accessibility; the permission cannot be pre-granted by the APK. Apps installed through Google Play may follow a different trust flow. Reelio needs Accessibility to read screen labels and page indexes locally, count Reels, and apply the blocker; it does not upload screen text or screenshots.

GitHub builds use a cached debug signing key so new APKs can update the installed app. The first APK signed with this key requires uninstalling older builds once because earlier APKs used temporary signing keys; uninstalling clears local settings and counts.

## How counting works

Instagram does not provide a public API for counting viewed Reels. Reelio only counts after it identifies the Reels viewer from its header or viewer identifier together with the right-side playback controls. It counts the first detected Reel once, then listens only for vertical scrolls from the full-screen Reels pager; scrolling captions, comments, and other screen text does not count. Scroll events settle for 500 ms, and a page-index or creator change must include at least 70% of a screen of vertical travel. If Instagram exposes neither index nor creator, a full-page travel of 85% is required. This filters out short drags that only reveal part of the next Reel. Dynamic captions and audio labels are ignored. The pet badge stays attached while the viewer remains open, and ambiguous accessibility updates keep an active block visible until Reelio confirms the viewer was left.

This is still a heuristic. Instagram can change its accessibility tree between releases, and some app versions may hide page indexes. In that fallback case, very fast swipes can be undercounted. Check the counter with your Instagram version; if its interface changes, the detection rules in `ReelMonitorService.java` may need an update.

When a block is active, Reelio covers the Reels viewer with a pause screen and a button to leave Instagram. The accessibility service must stay enabled for live counting and blocking to work.

## Current scope

Static strings and route names in the supplied APK point to other features such as stats pages, summaries, a counter widget, friend flows, Shorts blocking, and NFC challenges. Those names are clues from compiled metadata, not proof of exact behavior. This project focuses on the Reel counter, daily limit, quiet hours, and local pet badge; it does not include social, widget, NFC, Shorts, or subscription features.

## Platform references

- [REA Android analysis guide](https://github.com/morluto/rea/blob/main/docs/guides/android/android-analysis.md)
- [Android AccessibilityService reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- [Android Gradle Plugin compatibility table](https://developer.android.com/build/releases/about-agp)
