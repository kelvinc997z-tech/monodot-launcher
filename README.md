# Monodot Launcher

A minimal, monochrome Android home screen: black and white, dot-matrix type, and
monochrome icons. Kotlin + Jetpack Compose, Android 8.0 (API 26) and up.

## What it does

- **Home screen:** large dot-matrix clock (follows your 12/24-hour setting), date, battery level,
  and up to 8 pinned apps. The first pins are your default phone, messages, browser and camera apps.
- **App drawer:** swipe up (it follows your finger) or tap the chevron. Search as you type;
  the keyboard's Go key opens the top result. Pull down at the top of the list, drag the header
  down, or press Back/Home to close it.
- **Long-press an app:** add to / remove from home, move left/right (on home), app info, uninstall.
- **Long-press empty space on home:** settings (icon fallback style, unlit clock dots,
  battery, wallpaper, default home app).
- **Swipe down on home:** opens the notification shade.
- **Icons:** apps that ship a monochrome (themed) icon layer (Android 13+) are drawn as a white
  glyph on a dark disc. Others use a greyscale version of their icon, or a dot-matrix letter.
- **Default launcher:** a banner and a settings entry open Android's "set as home app" dialog.
- Keeps itself current when apps are installed, updated or removed.

## Animations

- App opens grow out of the tapped icon.
- The drawer rises with a spring and tracks your finger; the home screen recedes behind it.
- The home screen zooms gently back in when you return to it.
- Clock digits change with a left-to-right dot sweep; the clock, date and battery sweep in each
  time home appears.
- Icons shrink with a springy bounce when pressed; the drawer chevron breathes.
- Search results animate into place as you type.

## Build

Requires the Android SDK (API 35) and JDK 17+.

**Android Studio:** File > Open, pick this folder, let Gradle sync, then Run (or
Build > Build App Bundle(s) / APK(s) > Build APK(s)).

**Command line:**

```
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

**GitHub:** push this folder to a GitHub repository; the included workflow
(`.github/workflows/build.yml`) builds the debug APK and attaches it to the run as an artifact.

## Install and set as default

1. Copy the APK to your phone and open it (allow installs from that source if asked), or
   `adb install app-debug.apk`.
2. Press Home. Android asks which home app to use: pick **Monodot**, then **Always**.
   Or open Monodot and tap **SET** on the banner, or go to
   Settings > Apps > Default apps > Home app.

To go back, pick your previous launcher in the same Default apps screen.

## Notes

- Work-profile apps are not shown yet.
- Widgets are not supported yet.
- The dot-matrix font in `ui/DotFont.kt` is original to this project.
- The release build is signed with the debug key for convenience; use your own key before
  publishing anywhere.
