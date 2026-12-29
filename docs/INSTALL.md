# Install Simply TV

## Just the TV

1. Install the [official Simply-TV.apk](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk) with a TV download app or file manager you trust. You can also copy the signed APK from [the latest release](https://github.com/JNathan34/Simply-TV/releases/latest) to the TV. If Fire OS allows it, give just that installer permission under **My Fire TV → Developer Options → Install unknown apps**. Turn the permission off afterwards.
2. Open **Simply TV** in Apps. Choose **Sign in with Google**, scan the QR on your phone and enter the TV code on Google’s page. Only approve a code you just requested. You can also **Continue as guest**.
3. If there’s a saved layout, choose whether to restore it. Otherwise use **Left** and **Right** to browse, then **Select** to tick each app you want. Press **Down** once, select **Continue** and confirm any downloads in the TV’s store. Press **Back** to return to the next app. Select **Start watching**.
4. **Settings → Apps → Popular apps** reopens the catalogue. **Settings → Home screen → Run setup again** replays the guide. Updates keep your profiles and layout.

The launcher runs by itself. Google sign-in, backup, app selection and updates work from the TV. The optional Fire TV **Home** redirect may require a computer for initial setup. Fire OS controls which devices allow sideloading and accessibility services.

## With the Home shortcut

Use **[Simply TV Setup for Windows](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe)** on a 64-bit Windows 10 or 11 PC. It includes both signed Android apps and a Home button test. There’s no need to install Android Studio.

| You want to… | Choose |
|---|---|
| Get the launcher and make Home open it | Tick **Use Home and hold-Menu shortcuts**, then choose **Install Simply TV** |
| Try the launcher on its own | Leave the box unticked and choose **Install Simply TV**. Existing Home settings stay as they are. |
| Return to Amazon Home | **Restore Home** |
| Sign in or restore a layout | [Scan the QR code on your TV](GOOGLE.md) |
| Use another computer | [Mac and Linux](#mac-and-linux) or [manual installation](#manual-installation) |

## On your TV

1. Put your Fire TV and computer on the same trusted home network.
2. Open **Settings → My Fire TV → Developer Options**. If that menu is hidden, open **About**, highlight the device name and press **Select seven times**. Press Back. On some models the menu is called **Device & Software**.
3. Turn on **ADB Debugging**.
4. Open **My Fire TV → About → Network** and note the **IP address**. Keep the TV awake.

Use the address shown on your TV. The number in the picture below is just an example.

## On Windows

1. Open [Simply TV Setup](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe) and enter that IP address.
2. For both shortcuts, tick **Use Home and hold-Menu shortcuts**. Click **Install Simply TV**.
3. If you don’t have Android tools, Setup offers to download [Platform Tools](https://developer.android.com/tools/releases/platform-tools) directly from Google. Review the [Android SDK terms](https://developer.android.com/studio/terms) first.
4. On the TV choose **Allow** for this computer. Only accept the connection you started. With the box ticked, Setup installs both APKs, checks their hashes, enables the helper and sends a Home press. With the box unticked, it updates only the launcher.
5. On first launch, follow the welcome screen. **Continue as guest** works immediately. Tick the apps you want and choose **Continue**. If any need downloading, open the store when prompted, confirm **Get** or **Download**, then press **Back**. Repeat for the other apps or choose **Skip this app**. Choose **Start watching** to finish. Upgrading an existing installation keeps your layout. You can reach the same catalogue from **Settings → Apps → Popular apps**.
6. If you chose the shortcuts, launch another app and hold **Menu (☰)** for half a second. Check the quick panel appears, press **Back** to return to the app, then press **Home**. To change its destination, open **Settings → Home screen → Home button**. Leave the helper enabled for this to work on Fire TV. You can now [choose your services](PERSONALISE.md). Turn ADB Debugging off after setup unless you use [Simply TV Viewers](https://github.com/JNathan34/Simply-TV/tree/main/viewers).

<p align="center"><img src="images/setup.png" width="560" alt="Simply TV Setup showing where to enter the IP address and enable the Home shortcut"></p>

The Windows application is unsigned, so Windows may show an unknown publisher warning. Download from [this repository’s releases](https://github.com/JNathan34/Simply-TV/releases), verify the checksum and use the manual method if your computer blocks the app. You do not need to turn off Windows security or run Setup as administrator.

## Home button help

The Home button is handled by Fire OS. The optional **Simply TV Home Button** accessibility service listens for Amazon Home window changes and brings Simply TV back to the front. It can affect everyone using the TV. To recognise a held Menu button, Android sends the helper remote and keyboard events across apps. It checks only Menu, passes every key through, and stores and sends no keystrokes. It cannot read screen contents, use the microphone or connect to the internet.

- **Hold Menu** for about half a second to open quick settings over another app. **Back** closes the panel. A short press still reaches that app. Some apps also respond to a long press or pause while the panel is open. Fire OS can restrict overlays. Inside Simply TV the shortcut works without the helper. To edit a shortcut, hold **Select** on it, then press **Select** to choose an action.
- **Personalise the panel** under **Settings → Home screen → Quick settings**. Select a tile, choose **Move**, use the arrows, then press **Select** to save or **Back** to cancel. [See the controls](PERSONALISE.md#quick-settings).

- **First press is slower** — Fire OS may have closed Simply TV. Open it once from Apps. A warm return is usually quicker. Fire OS can still briefly show Amazon or delay a cold launch.
- **Home keeps opening Amazon** — Turn ADB Debugging back on and rerun Install with the Home option ticked. Some Fire OS releases restrict accessibility settings or background launches. If Setup cannot enable it, use Simply TV from Apps. Leave the Amazon launcher and system Settings installed.
- **Need Fire TV settings?** — Press Menu on the top bar, open the cog, then choose **System → Fire TV settings**. You can also hold Home for the system menu on devices that support it.
- **Prefer Amazon again?** — Enter the same TV address in Setup and choose **Restore Home → Restore Amazon Home**. This removes the helper from the accessibility list and keeps the apps and your preferences. If you previously changed the default launcher by another method, reverse that change separately.

<p align="center"><img src="images/restore-home.png" width="480" alt="Restore Home in Simply TV Setup. Enter the Fire TV address, then choose Restore Amazon Home."></p>

## Mac and Linux

1. Get [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools) for your computer. Run `adb version` in Terminal to check that it’s on your PATH.
2. Download and extract the [portable kit](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Portable.zip). Open Terminal in the extracted folder.
3. Run the following command, enter the TV address and answer **y** for the Home shortcut. Choose Allow on the TV.

```sh
sh setup.sh
```

For just the launcher, run `sh setup.sh app-only`. To stop redirecting Home, run `sh setup.sh restore`. The script checks the two APKs and preserves other accessibility services. Sign in from the TV or use Guest.

## Manual installation

The launcher works without the helper. [Download Simply-TV.apk](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk), open Terminal in the download folder and replace `TV_IP` below with the TV’s local address. Approve the connection on the TV.

```sh
adb connect TV_IP:5555
adb -s TV_IP:5555 install -r Simply-TV.apk
adb -s TV_IP:5555 shell am start -n uk.plexpoint.tvhome/.Home
```

For the Home button, the safest simple option is to run the Windows or portable installer with the box checked. Both preserve any other accessibility services. To install [the helper APK](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Home-Button.apk) manually, use the matching release.

```sh
adb -s TV_IP:5555 install -r Simply-TV-Home-Button.apk
adb -s TV_IP:5555 shell settings get secure enabled_accessibility_services
```

**Only when the last command prints `null` or an empty line**, enable the service as follows. If another service is listed, use Setup or the portable script to append Simply TV without overwriting the list.

```sh
adb -s TV_IP:5555 shell settings put secure enabled_accessibility_services uk.plexpoint.homekey/.HomeRedirect
adb -s TV_IP:5555 shell settings put secure accessibility_enabled 1
adb -s TV_IP:5555 shell input keyevent 3
```

End the connection with `adb disconnect TV_IP:5555`. Turn off ADB Debugging after setup unless you use Simply TV Viewers. The helper works independently of the PC.

## Other Android devices

The launcher APK targets Android 8 or newer. On a compatible Android TV or phone, install [Simply-TV.apk](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk) with your usual Android installer. Leave out the Fire TV Home helper. Open Simply TV as an app first. If your device supports changing the default Home app, you can select Simply TV there and reverse the change from device settings.

Use a D-pad, keyboard or compatible controller. On a touch display, swipe like a trackpad to move focus, tap to select, hold for Menu and use Android Back to return. The interface runs in landscape. A phone needs its own supported display output to drive a TV. Availability varies by model.

Open the **Apps** tab and choose the **Appstore** tile on Fire TV, or **Google Play Store** where installed. The [store decides which versions match the device](https://support.google.com/googleplay/answer/2851648?hl=en). Simply TV cannot add Google Play, certify a device for protected playback or make an installed mobile app use a TV interface. Each profile chooses its apps under **Settings → Apps → Apps on this profile**. The store stays available. To bring a tile back to Home, highlight it in Apps and choose **Menu → Pin to home**.

**Using a separate Fire TV user?** Open **Apps → Appstore** in the second viewer. Choose **Add** under **On this TV**, or **Find more apps** to browse the main Amazon Appstore. After installing there, switch back and choose **Add**. The [Viewers guide](https://github.com/JNathan34/Simply-TV/tree/main/viewers#get-more-apps) covers sign-in and recovery.

Choose the microphone in **Search** to speak on a compatible Android device. On a Fire TV without a speech service, use the phone option. Scan the code from the same Wi-Fi and use the microphone on your phone keyboard. [See all search controls](PERSONALISE.md#voice-input).

## Updates and removal

**Fire OS 7 and Android 9** · Versions through 1.3.0 can download the update and then report that verification failed. Install [Simply-TV.apk](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk) over the existing release once using your TV’s installer, [Windows Setup](#on-windows) or the [portable kit](#mac-and-linux). Keep your existing profiles and preferences by leaving the old copy installed. Version 1.3.1 requests the certificate fields these devices need. Subsequent releases can use the in-app updater. A private build signed with a different key still cannot update over an official one.

**From the 1.1 series onwards**, Simply TV checks GitHub when it comes to the foreground. A slow connection won’t block the home screen.

1. Choose **Install now** when a newer version appears. **Later** or Back skips the offer for this visit. To check again, press Menu on For you and select **Simply TV** at the bottom left of the panel. You can also use **Menu → cog → System → Software update**.
2. If prompted, choose **Allow updates** or open **Settings → Privacy → Permissions → Install updates**. Select **Allow in Fire TV settings**. In **My Fire TV → Developer Options → Install unknown apps**, allow only **Simply TV**, then press Back. Other Android devices show their own permission screen. You can revoke the permission later. If the switch is missing, use the PC installer.
3. Confirm the system installation. The launcher checks the APK size, SHA-256, app identity, newer version and signing certificate before opening the installer. Nothing installs silently. If an update fails, the installed app remains available.

**Updating the Home shortcut** · The on-TV updater installs only the launcher. To update the optional Home helper to **1.2.2**, run the matching Windows Setup with **Use Home and hold-Menu shortcuts** ticked or choose **y** in the portable installer. This also refreshes its accessibility connection. A manual APK replacement can leave the old connection active. The updated helper no longer plays the startup animation on a Home press. If you only use Simply TV inside the app, the launcher update is enough.

To update another app, highlight its tile and press **Menu → Check for updates**. Follow the listing in the app’s store. **Settings → Apps → App updates** opens the update options for your store. **Settings → Apps → Your apps** shows installed versions and offers removal for supported apps, with a system confirmation. Some sideloaded apps need an update directly from their publisher.

| Update available | Download in progress |
|---|---|
| [![Install now and Later](images/update.png)](images/update.png) | [![Download progress shown on Fire TV](images/downloading.webp)](images/downloading.webp) |

These examples show the update screens on a Fire TV using a sample release and progress value. The installer asks before applying a verified update.

- **Start fresh** under **Settings → System → Factory reset Simply TV**. This clears all local profiles, linked services, Google setup, PINs, caches and preferences. The launcher closes. Other apps and the Home helper stay installed. Check installation permission separately in system settings.
- **Remove** by restoring Home first, then uninstalling **Simply TV Home Button** and **Simply TV** under **Settings → Applications → Manage Installed Applications**. Removing the launcher deletes local profiles, links and settings. To revoke provider access, see [Privacy](../PRIVACY.md).
- **Remove PC tools** by closing Setup and deleting only the `%LOCALAPPDATA%\Simply TV\platform-tools` folder if Setup downloaded it. The Android SDK and other apps may share your computer’s ADB connection keys.

## Troubleshooting

| Symptom | Try this |
|---|---|
| No ADB option | Check the device name under About. This release requires Android-based Fire OS 7 or newer with ADB available. Vega OS and Fire OS 6 or earlier cannot run this build. |
| Can’t connect | Recheck the TV address and network. Guest Wi-Fi and VPNs may isolate devices. Use a private IPv4 address without a port. Never expose port 5555 on the internet. |
| No prompt | Leave the TV awake, switch ADB Debugging off and on, then retry. A previously authorised PC may connect without a prompt. |
| App missing | Check **Settings → Apps → Apps on this profile** first. To show a selected app on Home, press **Menu → Pin to home** on its tile. Find new apps in **Settings → Apps → Popular apps**. |
| Black or empty home | Press Home once, wait for the TV to reconnect, then check **Settings → Accounts & sign-in → Your services**. Apps and ambient wallpapers work without a linked account. |
| Google sign-in fails | Check the connection, back out and request a new code. See [Google sign-in help](GOOGLE.md). |
| Download finishes but the TV can’t verify it | On Fire OS 7 with 1.3.0 or older, follow the [one-time upgrade](#updates-and-removal). On a newer build, check the download source and try again. Keep signature checks enabled. |
| APK version or signature mismatch | Get the launcher and helper from the same release. Setup never automatically removes an incompatible installation. |

See [Amazon’s ADB guide](https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device.html) for device-specific connection help.

## Verify a download

Open [SHA256SUMS.txt](https://github.com/JNathan34/Simply-TV/releases/latest/download/SHA256SUMS.txt) from the same release. Compare the entire digest for your file. If it differs, discard that copy.

Windows PowerShell

```powershell
Get-FileHash -Algorithm SHA256 .\Simply-TV-Setup.exe
```

macOS or Linux

```sh
shasum -a 256 Simply-TV-Portable.zip
```

Use `sha256sum` on Linux if `shasum` is unavailable. Both official APKs share this signing certificate SHA-256 fingerprint.

```text
FD:77:E3:6B:89:F8:B7:49:C1:BC:15:D3:CE:03:E3:16:CD:A6:BF:8E:B5:7B:B0:D4:AB:9A:4A:35:CC:50:A2:B8
```

The Android package IDs and signing certificate retain the original PlexPoint names for compatible updates. The visible app name is Simply TV.
