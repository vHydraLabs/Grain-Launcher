<img src="docs/media/grain-seed.png" width="130" alt="">

# Grain Launcher

An offline Android home screen by **vHydra Labs**. Arrange apps and widgets over your wallpaper, keep your favorites in the dock, and swipe up to open the app drawer. With a compatible live weather wallpaper, the glass in the dock bends the rain and city lights as they move behind it.

**Android 14 or later** · **v0.14.0 preview** · Español, English, Português, Français

[Download the signed APK](https://raw.githubusercontent.com/vHydraLabs/Grain-Launcher/44ed3c09f106a193b3f614b96ec20e7faa317ee4/packages/Grain-Launcher-0.14.0-debug.apk) · [Release notes](docs/releases/v0.14.0.md) · [Version history](CHANGELOG.md) · [User guide](docs/guide.md)

## Make it your home screen

1. Install the APK and open Grain. Pick a language, then try Liquid Glass, Material 3 Expressive or HyperOS 4 with your clock and installed app icons.
2. Practice the app drawer gesture. You can choose Grain as your default home screen here. Enter a name for the greeting or leave it blank.
3. Swipe up on Home to see your apps. Hold an icon and drag it onto the desktop. Hold an empty space to add a widget or change the wallpaper, grid and icons.

Grain saves the layout, widget IDs, icon pack and appearance settings on your device. The onboarding screen remembers where you stopped. You can revisit it from **Customize → Home → Welcome to Grain**.

## Three interface styles

| Style | What changes |
| --- | --- |
| Liquid Glass | Wallpaper refraction, a narrow rim highlight and adjustable color dispersion. |
| Material 3 Expressive | Tonal surfaces follow the wallpaper palette. Blur strength has its own control. |
| HyperOS 4 | A centered clock, grouped glass panels and colored controls. |

In the app drawer, icons soften as they pass behind the **Apps** heading. The search field stays within thumb reach at the bottom. App names can be switched independently on the desktop, in the drawer and in the dock.

<details>
<summary>See how wallpaper refraction and app opening work</summary>

**Live wallpaper.** The two views show the same weather scene, with refraction enabled on the right. This is a shader rendering test captured during development. The wallpaper engine receives the bounds of each glass surface and applies the effect to its own frame.

![Comparison of a rainy city scene before and after refraction at the dock](docs/media/weather-refraction.webp)

**App opening.** A quarter-speed geometry study shows two motion profiles expanding from the same dock icon. Android controls the last part of the transition into the app window.

![Two opening profiles expanding from the dock at quarter speed](docs/media/dock-transition.webp)

</details>

## Install or update over USB

Download the APK and run the commands from your download directory. The preview is signed with the same test certificate as v0.13.0, so an in-place update keeps your setup.

```sh
adb -d install -r Grain-Launcher-0.14.0-debug.apk
adb -d shell am start -n studio.vhydra.grain/.GrainActivity
```

The release notes include the SHA-256 digest and the signing certificate fingerprint. [v0.14.0 verification details](docs/releases/v0.14.0.md)

## Build from source

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. The repository includes the Gradle 8.9 wrapper. Open the project root in Android Studio or use the command line.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. With an Android 14+ test device or emulator connected, run `./gradlew :app:connectedDebugAndroidTest` for the UI and storage tests. The SDK-only build script also checks APK alignment and signing. [Build script](scripts/build-apk.sh)

## Inside the project

| Path | Contents |
| --- | --- |
| [Launcher code](app/src/main/java/studio/vhydra/grain) | Home, drawer, gestures, widget hosting, icon cache and wallpaper rendering. |
| [Android resources](app/src/main/res) | Interface strings, the Grain seed and bundled Inter fonts. |
| [Unit tests](app/src/test/java/studio/vhydra/grain) | Layout, motion and interaction behavior. |
| [Device tests](app/src/androidTest/java/studio/vhydra/grain) | Onboarding, drawer rendering, widgets and persistent icons. |

Grain Launcher is developed by **vHydra Labs**, an independent, non-commercial software organization. Inter is bundled under the SIL Open Font License. [vHydra Labs](https://github.com/vHydraLabs) · [Wallpapers](https://github.com/vHydraLabs/Wallpapers) · [Inter license](app/src/main/res/raw/inter_license.txt)
