# Reelio

Reelio is a free Android focus app built around a Reels counter and blocking controls. It keeps its settings and counts on the phone.

## What it does

- Counts likely Instagram Reels as you open the Reels viewer and move through it.
- Shows a small live count badge over the Reels viewer.
- Shows today's count, a daily limit, and a simple within-limit streak.
- Lets you set a daily limit and a repeating quiet-hours window, including windows that cross midnight.
- Places a full-screen block over the Reels viewer during quiet hours or after you reach the limit.
- Stores settings and counts on the device. The app has no network permission, account, ads, or paid tier.

## Build and install

Open this folder in Android Studio, install Android SDK 35 if prompted, and run the `app` configuration on an Android device running Android 8.0 or newer. The project uses Android Gradle Plugin 8.13.2, Gradle 8.13, and JDK 17 or newer. You can also build a debug APK with `gradle :app:assembleDebug` after installing those prerequisites; Android Studio will show the APK under `app/build/outputs/apk/debug/`.

The included GitHub Actions workflow builds the debug APK on pushes to `main` and manual runs, then attaches `reelio-debug-apk` as a downloadable workflow artifact.

The source repository keeps build artifacts out of Git; the APK is available from the GitHub Actions artifact produced by the workflow.

On the phone, open Reelio, tap **Enable protection**, and turn on the Reelio accessibility service in Android Settings. Android requires the user to enable an accessibility service explicitly before it can observe UI events or draw an accessibility overlay. The service reads the active window only to decide whether Instagram's Reels viewer is open; it does not upload screen text or screenshots.

## How counting works

Instagram does not provide a public API for counting viewed Reels. Reelio watches accessibility events and looks for Reels viewer identifiers or a combination of Reels labels and playback controls. It counts the first detected Reel and subsequent scroll events, with a short debounce to avoid counting duplicate events from one swipe.

This is a heuristic. Instagram can change its accessibility tree between releases, and some app versions or custom accessibility settings may prevent Reelio from recognizing the viewer or every swipe. Check the counter against your own Instagram version before relying on it. If Instagram changes its UI, the detection rules in `ReelMonitorService.java` may need an update.

Blocking applies to the Reels viewer. Instagram's other screens remain available. The accessibility service must stay enabled for live counting and blocking to work.

## Current scope

The supplied APK's static strings and route names point to other features such as stats pages, daily and weekly summaries, a counter widget, friend/battle flows, Shorts blocking, and NFC challenges. Those names are clues from compiled metadata, not proof of exact behavior. This first project implements the counter, daily limit, quiet hours, and streak only; it does not include social, widget, NFC, Shorts, or subscription functionality.

## Platform references

- [REA Android analysis guide](https://github.com/morluto/rea/blob/main/docs/guides/android/android-analysis.md)
- [Android AccessibilityService reference](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService)
- [Android Gradle Plugin compatibility table](https://developer.android.com/build/releases/about-agp)
