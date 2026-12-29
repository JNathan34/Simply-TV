# Build Simply TV

For everyday installation, use the [setup guide](INSTALL.md). The source build is for developers using Windows x64. The Android build uses the SDK command-line tools directly.

## Tools

- PowerShell 7.4 or later, Windows x64 and a current Git installation.
- [Android Studio](https://developer.android.com/studio) with Android SDK Platform 36, Build Tools 36.0.0 and Platform Tools. The scripts use `ANDROID_HOME` or `%LOCALAPPDATA%\Android\Sdk`.
- The scripts use the JDK in Android Studio's default installation, with `JAVA_HOME` as a fallback. The release build used the bundled JetBrains Runtime 25. Java sources target Java 8 bytecode and Android API 26 or later.
- The [.NET 10 SDK](https://dotnet.microsoft.com/download/dotnet/10.0) for Windows Setup. A self-contained Windows runtime is included when publishing.
- Node 22 or later for the sign-in service checks. Node is not needed on the TV.
- Optional Git Bash or a POSIX shell for the portable installer checks. Python 3 is optional for frame timing and regenerating the navigation sounds.

## Build and test

From PowerShell in the project root, run the complete package build.

```powershell
./Package.ps1
```

This runs the host checks, builds and signs both APKs, publishes the x64 installer, checks embedded APK hashes and certificate agreement, and creates the portable kit with checksums. The outputs are in `build/release`. This script does not install apps, contact a TV or upload anything. A fresh build may download dependencies. Keep the output folder free of unrelated files.

For individual steps, use the following commands.

```powershell
./checks/TestHome.ps1
./checks/TestSearch.ps1
./checks/TestDrive.ps1
./Build.ps1
./BuildHelper.ps1
dotnet publish installer/Simply-TV-Setup.csproj -c Release -r win-x64 -o build/installer
./Package.ps1 -UseBuild
```

The launcher is `build/Simply-TV.apk` and the helper is `build/key/Simply-TV-Home-Button.apk`. Build both before publishing Setup. The self-test rejects stale embedded APKs at packaging time. To include a reviewed, silent demo recording, pass `-Tour path/to/recording.mp4` when packaging. Video is optional.

For the optional [Windows viewer switcher](../viewers/README.md), use `./Package.ps1 -IncludeViewers`. With `-UseBuild`, first run `dotnet publish viewers/Simply-TV-Viewers.csproj -c Release -r win-x64 -o build/viewers`. Packaging checks the controller version and self-test, then adds only the executable, pairing script, instructions, example image, privacy guide and checksums to `Simply-TV-Viewers.zip`. Keep live pairing files on the PC.

- [Dependencies.ps1](../Dependencies.ps1) pins the Java components and verifies SHA-256 on downloads and cache hits. Failed checks stop the build.
- [TestHome.ps1](../checks/TestHome.ps1) covers keyboard actions, channel navigation, YouTube snapshots, metadata, optional tabs, row layouts, detail pages, the quick panel, app movement, library filters, profile timing and PIN retry rules, Home destinations, service grouping, query limits, package aliases and release metadata. [TestSearch.ps1](../checks/TestSearch.ps1) exercises text handling.
- [TestDrive.ps1](../checks/TestDrive.ps1) runs the in-process Drive fixture and the sign-in service tests. They check combined and partial grants, tile movement, app change notices, weather responses, tagged private files, restore, duplicate and sharing protection, redirects and limits using synthetic credentials. See the [service guide](../signin/README.md) for deployment. Use your own client and endpoint for a fork or set `GoogleAuth.RELAY` to an empty string to use private clients only.
- Run `sh checks/TestPortable.sh` in a POSIX shell. The test uses a simulated ADB executable and has no connection to a device.
- Run `build/installer/Simply-TV-Setup.exe --self-test` from a shell that waits for GUI applications or use the package command above. The self-test covers address validation, preserving other accessibility services, pairing inputs and payload integrity.
- [frames.py](../checks/frames.py) reads a text dump of Android's `dumpsys gfxinfo PACKAGE framestats` and reports timing percentiles. Use the OS summary too. Buffer and input times can span multiple display frames.

### Two-viewer check on Android

With an awake test device connected, use its exact serial from `adb devices`.

```powershell
./checks/TestProfiles.ps1 -Device (Read-Host 'Device serial')
./checks/TestRemoteHome.ps1 -Device (Read-Host 'Device serial')
```

For a paired test Stick, pass the foreground Android user’s number with `-UserId` to TestProfiles. Add `-Screenshots` for sample images with fictional profiles. The fixture checks both directions of the profile handoff, PIN handling, the fixed store, app selection, navigation contrast and screensaver transitions. TestRemoteHome passes generated events through the parser without reading the remote or sending keys to the TV. Verify a physical Home tap separately.

The [profile fixture](../checks/ProfileCheck.java) uses a separate temporary app, `tv.simply.profilecheck`, with no Android permissions. It creates synthetic Google, YouTube and Plex responses, including two viewers with different progress on the same movie. It checks Home and Library, optional YouTube, Plezy links, offline and rapid switches, a delayed QR approval, removal and older shared sign-ins. It also checks a new profile with no apps, service filtering in Search, opt-in Spotify rows, app launch cancellation and independent Quick Settings, Simple mode, app choices, layout and wallpaper preferences across switches and restarts. The setup tests cover an interrupted draft, skipping Plex, returning to an empty profile and using the Library actions. The fixture also reports the number of Android profiles available to the launcher and whether managed profiles are supported. These device readings do not establish that third-party account switching works. It removes the test app when it finishes. Add `-Screenshots` to save example screens to `build/profile-checks`.

The fixture never signs in to real services or starts playback. To check the player too, use two test accounts and open the same movie from each. Confirm the viewer inside the player before starting the movie. Check that switching back restores the first viewer’s progress.

The Drive suite also uses two simulated TVs and a private in-memory Drive. It tests offline edits, simultaneous changes, removals, lost upload responses, conflicting revisions, server identity, read-back, shared files and profile separation. The Android fixture checks saving, pausing and resuming sync, Guest isolation, a clean install, restoring from a different TV and promptly reconnecting to the same Plex server with sample data.

## Release checks

`Package.ps1` reads the actual signed launcher with aapt2 and creates `Simply-TV-update.json` beside the APK. Increase the Android version code on each release. Attach both `Simply-TV-update.json` and `Simply-TV.apk` to the same draft release under a tag `vMAJOR.MINOR.PATCH` matching the manifest. Keep the exact filenames. Verify the APK size and digest against the JSON, then publish the stable release as latest. Confirm the [update URL](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-update.json) serves that version without authentication. The URL follows [GitHub’s latest release asset convention](https://docs.github.com/en/repositories/releasing-projects-on-github/linking-to-releases).

The launcher allows only HTTPS GitHub release destinations and checks byte count, digest, app ID, version, minimum Android version, release mode and the installed signer. [Android checks the install permission](https://developer.android.com/reference/android/content/pm/PackageManager#canRequestPackageInstalls()) and displays the system confirmation. The [signing identity](https://developer.android.com/studio/publish/app-signing) must be preserved. Forks should use their own package, signing keys, matching provider authority, asset URL and release channel.

On a test device, the offline sample also supports `adb -s TEST_SERIAL shell am start -S --ez show_prompt true -n tv.simply.showcase/uk.plexpoint.tvhome.Home` to preview the prompt without downloading anything. Exercise Later, Back and the signed upgrade on a separate empty test profile before shipping.

## Signing

The first production build creates a local signing key under `%LOCALAPPDATA%\PlexPointHome\Signing`. Its password is protected by Windows DPAPI for your user. The launcher and helper use the same key to authenticate their private return-to-Home signals. Protect the signing directory and plan a secure backup before distributing your own builds. Never commit it. A different Windows account may be unable to decrypt a copied password file.

A new checkout on a different PC makes a different Android identity. It cannot replace the published APKs in place. Use an emulator or a separate test device to avoid losing local profiles. Use your own certificate fingerprint for any Android API key restrictions. No Google client, search key or account is needed to compile.

## Offline preview

The [preview fixture](../checks/preview) builds a separate `tv.simply.showcase` APK using fictional data. It has no internet permission, launcher tile or Home intent. It can still display installed app names, device settings and OS overlays. Use a test device and review every capture before sharing.

With a standard Android Studio debug keystore in `%USERPROFILE%\.android\debug.keystore`, run the following. Replace `TEST_SERIAL` with a connected Android TV emulator or test device listed by `adb devices`.

```powershell
./checks/preview/BuildPreview.ps1
adb -s TEST_SERIAL install -r build/preview/sample.apk
adb -s TEST_SERIAL shell am start -n tv.simply.showcase/uk.plexpoint.tvhome.Home
```

Test navigation with the emulator's remote or a physical D-pad. Use `-DemoApps` on an empty emulator to show nine example tiles in the offline preview. The normal preview uses installed apps from a short list. No provider sign-in or payment is required. The preview cannot start store downloads. For an offline Wi-Fi entry test, run `adb -s TEST_SERIAL shell am start -S --ez sample_wifi true -n tv.simply.showcase/uk.plexpoint.tvhome.Home`. Type only dummy text. Check **Show password**, the Menu shortcut, the 15-second hide timer and Back. This screen blocks captures. The sample cannot join a network.

Run `python checks/RenderSounds.py` to regenerate the three short UI sounds from source with the Python standard library.

`-SurfaceTest` exercises the optional UHD ambient surface even on a lower-resolution output. It cannot verify the physical display resolution. After testing, remove only the sample with `adb -s TEST_SERIAL uninstall tv.simply.showcase`. The production build excludes the preview source, debug keystore, sample library and captures.

## Real device verification

On [Android 9](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-9.0.0_r1/core/java/android/content/pm/PackageManager.java#L4413-L4418), the archive parser requires `GET_SIGNATURES` to collect certificates. The updater also requests `GET_SIGNING_CERTIFICATES` on API 28+ and compares the actual current signer list for the downloaded and installed packages. Missing signers fail validation. Run `checks/TestDrive.ps1` for the flag regression. On a test TV, check a newer release against the previous install, then check again after installing it. The second check should report that the app is up to date.

Use [Setup](INSTALL.md) against a compatible Fire TV you control. Verify return from another app, the system Settings path, Back navigation, profile persistence and recovery with Restore Home. The emulator is useful for layout checks. Only Fire OS can exercise Amazon Home window events, model-specific settings and the physical remote. Test **Settings → Home screen → Home button** with a different visible tab, cold start and Home from another app. Restore your preferred choice afterwards. Test Search with a known title, including Up from the keyboard, Enter, Back, and Left and Right between cards. Select the microphone in Search on a device with speech recognition and check the spoken query reaches the service rows. On a device without a recogniser, verify the QR fallback. Select the text field to open the Simply TV keyboard. Verify that the Amazon keyboard stays closed.

Use the [remote fixture](../checks/remote/README.md) to check short Menu, hold-Menu over another app, return focus and install/update notifications. Hold Select on a shortcut, move it across rows, cancel, then repeat and save. Pin an app, confirm the six slots keep their size and check that Clear all dims when empty. On For you, Apps and Library, check the scrollbar while moving vertically, two seconds later and immediately after pressing Left or Right.

Before publishing, inspect the Git index and the release directory separately. Keep device identifiers, personal libraries, logs, credentials, local scripts and signing material out of public files. Never publish pairing codes, user photos, account names, private searches, Wi-Fi names, watch progress or unreviewed screenshots. Use sample profiles for account screens.
