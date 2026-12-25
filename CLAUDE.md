# Monodot launcher: notes for Claude Code

Monodot is an Android home screen app in the spirit of Nothing Launcher: monochrome, dot-matrix type, dot-matrix icons. It has an original look of its own. Never copy Nothing's name, logos, NDot font, icon art or exact layouts.

`docs/chat-history.md` holds the whole conversation it was built in. Read it before changing anything the owner has already asked for, so you don't undo a decision.

## Stack

- Kotlin 2.0.21 with the Compose compiler plugin, AGP 8.7.3, Gradle 8.11.1, Java 17.
- compileSdk and targetSdk 35, minSdk 26. Package and applicationId `com.monodot.launcher`. Never change the applicationId, because the owner installs each build over the last one.
- Version: `versionCode` and `versionName` in `app/build.gradle.kts`, plus the About line `Text("Monodot X.Y", …)` in `ui/SettingsScreen.kt`. Bump all three for every build you hand over.

## Building and releasing

The `/monodot-release` skill has the exact steps.

- **CI build:** builds run on GitHub Actions (`.github/workflows/build.yml`) on every push. A push to `main` replaces the `latest` release with a new `Monodot.apk`. The owner installs that file on their phone.
- **Local build:** `./gradlew assembleRelease` works if you have the Android SDK. Without the signing key it signs with the debug key, so that APK won't install over the owner's copy.
- **Signing:** the key is made on the first CI build and kept in the Actions cache under `monodot-signing-key-v1`.
  - GitHub deletes a cache that goes unused for 7 days. If that happens, the next build makes a new key, and the owner must uninstall Monodot once before installing.
  - To keep the key for good, the owner can add it as repository secrets themselves.
  - Never commit a keystore or password, or print one in a reply.
- **Lint:** `lintVitalRelease` runs in the release build and fails it on NewApi errors. Put a call that needs a newer API in a `@RequiresApi` function behind a `Build.VERSION.SDK_INT` check.

## Code map (`app/src/main/java/com/monodot/launcher/`)

- **App and state:**
  - `MainActivity.kt` is the home activity: singleTask, transparent, shows the wallpaper, and stays in recents.
  - `LauncherViewModel.kt` holds app state.
- **`data/`:**
  - `Prefs.kt` holds every setting (SharedPreferences "monodot").
  - `HomeLayout.kt` holds the home grid of apps and widgets. Item ids are Long.
  - `Apps.kt` handles the app list.
- **`icons/`:**
  - `IconEngine.kt` makes dot-matrix and full icons, including the adaptive icon option for apps with no icon in the pack.
  - `IconPack.kt` reads installed icon packs.
- **`ui/`:**
  - `LauncherApp.kt` is the root. It handles the drawer gesture, the blur layers, dialogs and status bar hiding.
  - `HomeScreen.kt` is the grid. Hold briefly to move an item, hold longer for the Move and Edit menu. A widget stays picked up after you let go, so it can be resized.
  - `AppDrawer.kt` is the drawer. It supports grid or list, columns, labels and the search bar options.
  - `SettingsScreen.kt` is settings as category pages. Changes apply instantly, with no Done button.
  - `WallpaperBlur.kt` makes the blur behind the drawer (see below).
  - `WallpaperPreview.kt` is the wallpaper picker with live previews.
  - `DotFont.kt` and `DotMatrix.kt` hold the dot font. It also covers Chinese, Japanese and Korean.
  - `Theme.kt` covers the palette and Material You.
  - `widgets/` holds Monodot's own widgets: clock, battery, weather, the pixel widget for PNG and GIF, and more. It also has the widget sheets.
- **`system/`:**
  - `Wallpapers.kt` holds the stock wallpapers. Each one is still at t=0 and animated when t>0.
  - `LiveDots.kt` is the animated wallpaper service: the moving designs plus tap ripples.
  - `LockService.kt` is the accessibility service, used for double tap to lock and for the blur screenshot.
  - `StatusIcons.kt` hides status bar icons per widget. `Weather.kt` provides weather. `System.kt` holds helpers such as `startSafely`.

## How the drawer blur works (it took many rounds, so don't undo it)

`rememberBlurredWallpaper` in `WallpaperBlur.kt` and the blur block in `LauncherApp.kt` pick the first source that works:

1. **Monodot's own wallpaper**, animated or still. Monodot draws it again itself, so it is always exact.
2. **The phone's wallpaper picture**, via `WallpaperManager`. This works only for a still picture, and only once access is granted: READ_MEDIA_IMAGES on Android 13, otherwise MANAGE_EXTERNAL_STORAGE or READ_EXTERNAL_STORAGE. Without access, Android hands back its default picture. That is why the blur once showed the wrong picture.
3. **A screenshot of Monodot's own home screen**, taken through `LockService` (`canTakeScreenshot`, Android 11 and newer). It's taken only while the drawer is closed, the window has focus and the home screen has been still for about 650 ms, then again every 2.5 s. It is made small, box-blurred and kept in memory only. This is what works on the owner's phone.
4. **The system window blur**, `setBackgroundBlurRadius` and `FLAG_BLUR_BEHIND`. Monodot asks for it even when `isCrossWindowBlurEnabled` is false. Many phones, the owner's included, simply ignore it.

Never fill the drawer with a solid colour or a blend of the wallpaper's colours as a stand-in. Never show a different picture. Never ask the owner to pick their wallpaper by hand. The owner rejected all three firmly.

**The owner's phone:** a Transsion phone (Infinix or Tecno, XOS) on Android 13 or newer. It shows every wallpaper through its own live wallpaper app "Custom Pictorial". No other app can read that picture, and the phone reports cross-window blur as off. Accessibility toggles for sideloaded apps start greyed out. The fix is App info, ⋮, Allow restricted settings, and the owner has done it once.

## What the owner wants (from the chat)

- **Snappy above all:** gestures should feel instant. That covers drawer open and close, return home, and the notification shade swipe both ways. Build the drawer ahead of time and keep it parked off screen.
- **Settings UX:** neat category pages like a typical Android launcher, not one long dropdown. Changes apply instantly.
- **Customisation:** dot-matrix or full icons, icon packs with an optional adaptive mode for missing icons, and widgets that can be freely moved and resized. Search bars can be turned off, and Google search is optional. The drawer has 0 to 100% transparency and a separate blur toggle and strength. The clock and battery in the status bar hide when the matching home widget is shown.
- **Automatic over manual:** if something can work without the owner choosing or setting anything, make it work that way.
- **Wallpapers:** Nothing-inspired abstract designs, each with an animated version where the design itself moves, not only a tap ripple.

## Working with the owner

- Every change ships as an APK they install over the last one. Verify the APK holds the new version string before you say it's ready.
- **Try every build before you send it. A build that compiles is not enough.** Push the exact commit to a `check/…` branch: `.github/workflows/emulator-check.yml` runs the release APK on a real emulator (phone and tablet, App drawer and Home screen only), turns it upright, sideways both ways and back, opens the drawer, tries a drag, checks nothing tappable sits under a notch or camera hole (`OVERLAP`), and checks that the saved home layout is unchanged and that Monodot never crashed. Read the result (`RESULT: ALL SAME`, no `CRASH` lines), download the pictures from the `emulator-check-<branch>` pre-release and look at them yourself. Add steps to `tools/emulator/check.sh` for whatever the change touches. Only then send the APK, and say what was tested and what wasn't.
- Landscape has its own wider grid (`data/LandscapePlan.kt`), worked out from the upright layout and never saved. Nothing is moved by hand while sideways. Every change to home is worked out on the upright grid (`dataCols`, `dataRows` in `HomeScreen.kt`).
- Be honest about what you couldn't test on a device. They lose patience with guesses presented as fixes. Find the real cause first, from their screenshots and from Android's actual rules.
- Keep replies short and plain, and lead with what changed.

## Do not change without asking

- **The hold menu on an app inside an open folder** (`ui/Folders.kt`): Remove from folder, then Move to home, then App info. The owner is happy with it and said not to touch it. Work on dragging apps out of folders must leave this menu, its order and what each item does exactly as they are.
- **The first-run setup guide** (`ui/SetupGuide.kt`) is written in Monodot's own dot font (`Fonts.dot`), as the owner asked.
