# Clipboard Vault

A local clipboard history for Android 8 and later, inspired by [Ditto](https://ditto-cp.sourceforge.io/). Save a snippet or image, find it again, and tap to copy it back.

## Save your first clip

1. Copy text or an image in another app.
2. Open **Clipboard Vault**, either from its icon or from its ongoing notification. Open it **before copying the next item**: Android only exposes the current clipboard.
3. Tap a saved clip to copy it. To change text first, tap the **pencil**. **Save** updates history only; **Save & copy** also puts the edited text on the clipboard. Line breaks, indentation and pin status are preserved.

Search the history, pin favorites, or clear all unpinned clips from the menu. The vault keeps up to 500 unpinned clips. Add the **Clipboard Vault** home-screen widget to copy a recent text or image clip without opening the list.

## Does it save while another app is open?

- **Stock Android 10 and later:** ordinary apps need window focus to read the clipboard. There is no ADB setup step. On Android 11, “not a changeable permission type” is expected for `READ_CLIPBOARD_IN_BACKGROUND`. Accessibility, notification and battery settings do not grant that permission.
- **Android 8 and 9:** the running recorder can listen for copies in the background.
- **Other Android builds:** if the device delivers a copy event but denies the read, an optional **Item copied** notification or **Save** popup lets you save the current item with a tap. Some devices suppress the event entirely; open the app in that case. The popup requires *Display over other apps*.
- **Rooted devices:** keyboard text history import depends on root access and a supported keyboard (Gboard, Samsung Keyboard or SwiftKey) retaining a compatible history. Images are saved from the system clipboard, using the source app’s read permission.

History and saved images are kept in app-private storage and excluded from Android backup. Direct clipboard capture skips items marked sensitive by the source app. Unmarked text is treated as ordinary clipboard content.

## Install or build

Get the published APK from [GitHub Releases](https://github.com/TylerBuza/ClipboardVault/releases). To build from source, use JDK 17 and the Android SDK with platform **36**. From the repository root:

```powershell
.\gradlew.bat assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. With an Android emulator or USB-debugging device connected, run `.\gradlew.bat installDebug`. Debug builds install alongside the release with a separate history. Run the instrumentation suite on a test emulator with `.\gradlew.bat connectedDebugAndroidTest`. On macOS/Linux use `./gradlew` instead of `.\gradlew.bat`.
