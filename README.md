# Clipboard Vault : Clipboard Manager

A clipboard history recorder for Android — like [Ditto](https://ditto-cp.sourceforge.io/) on Windows.
(Display name: **Clipboard Vault : Clipboard Manager**; internal project/package still `clipboardvault`/`com.tyler.clipboardvault`.)
Everything you copy is saved to a searchable history; tap any entry to copy it back,
pin the ones you want to keep, and delete what you don't.

## Features

- **Records everything you copy** — text clips are saved automatically.
- **Always-on background capture** via an Accessibility Service (see note below).
- **Search** your whole history.
- **Pin** important clips so they stay at the top and survive "Clear history".
- **Tap to copy** any past clip back to the clipboard.
- **Home-screen widget** — a resizable widget lists your recent clips (pinned first); tap one to copy it, tap the header to open the app. Add it by long-pressing your home screen → *Widgets* → **Clipboard Vault**.
- **Floating bubble** — an optional draw-over button (needs "Display over other apps") that floats over every app. Tap it to pop up your recent clips, tap one to copy it, then you're back in your previous app to paste. Tapping the bubble also captures whatever you just copied, so it works even where background capture is blocked.
- **Images** — copied images are saved and shown as thumbnails; tap to copy the image back.

- **Root background capture** — on a rooted (Magisk) device, Clipboard Vault reads your **keyboard's clipboard history** database in the background, so everything you copy is recorded without opening the app or tapping anything. Auto-discovers the clipboard DB for **Gboard**, **Samsung Keyboard (Honeyboard)**, and **Microsoft SwiftKey** (the keyboard's clipboard feature must be enabled). A green "Root background capture is on" card appears when active.

> **Capture note:** Stock, non-rooted Android (Pixel/AOSP) blocks apps from reading the clipboard in the background, even with an accessibility service — this is an OS privacy restriction (the focus-bypass permission `READ_CLIPBOARD_IN_BACKGROUND` is role-locked to system apps and can't be granted via ADB on Android 12+). So, in order of automation:
> 1. **Rooted:** fully automatic in the background (reads Gboard's history DB as root).
> 2. **Manufacturer ROMs** (Samsung/Xiaomi/etc.) sometimes allow the accessibility service to capture in the background.
> 3. **Stock, non-rooted:** captures reliably whenever Clipboard Vault has focus — when you **open the app** or **tap the floating bubble** (the bubble opens a focused window that grabs the current clip).
- **Delete** individual clips or clear all unpinned ones.
- **Local only** — history is stored in the app's private storage (`clips.json`). Nothing leaves your phone.
- **Stays alive in the background** — prompts to disable battery optimization so Android's Doze mode doesn't kill the recorder.
- **Built for current Android** — targets Android 16 (API 36), with edge-to-edge UI and the newer foreground-service rules handled. Runs on Android 8.0 (API 26) and up.

## The Android clipboard limitation (important)

Since **Android 10**, apps **cannot read the clipboard from the background**. Only:

1. the app currently in the foreground,
2. the active on-screen keyboard, or
3. a running **Accessibility Service**

…are allowed to read clipboard contents. This is an OS privacy restriction, not a limitation
of this app — every background clipboard manager on the Play Store works the same way.

So ClipboardVault uses an **Accessibility Service** to do the always-on recording. You enable it once:

> Open ClipboardVault → tap the "Always-on recording is off" banner (or the menu →
> *Enable always-on recording*) → find **ClipboardVault** in the Accessibility list → turn it on.

The service only listens for clipboard changes — it has `canRetrieveWindowContent="false"`,
so it does **not** read your screen.

A second banner, **"Battery optimization is on"**, asks you to allow unrestricted background
activity. Tap it and choose *Allow* — this keeps Android's Doze mode from suspending or killing
the recorder while the screen is off.

Without the accessibility service enabled, ClipboardVault can still record the clip that's present
whenever you open the app (because the app then has focus), but it won't capture in the background.

## Build

Requirements: JDK 17 and the Android SDK (platform 34, build-tools 34.0.0).

```powershell
# from the ClipboardVault/ folder
.\gradlew.bat assembleDebug
```

The APK is written to:

```
app\build\outputs\apk\debug\app-debug.apk
```

## Install on your phone

1. Enable **Developer options** and **USB debugging** on the phone
   (Settings → About phone → tap "Build number" 7 times, then Settings → System → Developer options).
2. Connect by USB and run:

   ```powershell
   C:\Android\sdk\platform-tools\adb.exe install -r app\build\outputs\apk\debug\app-debug.apk
   ```

   …or just copy `app-debug.apk` to the phone and tap it (allow "install from unknown sources").

3. Open ClipboardVault, grant the notification permission, and enable the accessibility service.

## Project layout

| File | Purpose |
|------|---------|
| `MainActivity.kt` | History list, search, pin/delete, copy-back, enables the service |
| `ClipStore.kt` | In-memory history + JSON persistence (dedupe, pin, 500-clip cap) |
| `ClipboardWatcher.kt` | Reads the current clip text and records it |
| `ClipboardService.kt` | Foreground service + persistent notification |
| `ClipAccessibilityService.kt` | Always-on background capture |
| `BootReceiver.kt` | Restarts recording after reboot |
