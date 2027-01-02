# Simply TV for LG webOS

Simply TV runs on the TV without a PC. Open it from LG Apps, an available Quick Access number or the optional Home Helper. LG still controls the operating system and other apps' sign-in screens.

## Install on LG

1. Enable [LG Developer Mode](https://webostv.developer.lge.com/develop/getting-started/developer-mode-app) and pair the TV with the webOS CLI. Keep the TV and PC on the same local network. Extend the developer session before it expires.
2. Download [Simply-TV-webOS.ipk](https://github.com/JNathan34/Simply-TV/releases/download/webos-v0.4.20/Simply-TV-webOS.ipk). Open a terminal in the download folder. Replace `lg-oled` below with your paired device name.
3. Install and launch the app.

```powershell
ares-install -d lg-oled Simply-TV-webOS.ipk
ares-launch -d lg-oled uk.plexpoint.simplytv
```

The public package checks known LG apps. For additional local apps and artwork, see [Build on Windows](#build-on-windows). Home Helper is optional and installed separately.

## First run

1. Select **Sign in with Google**. Scan the QR code with your phone or visit the address on the TV and enter the displayed code. Choose the Google account you used on the Fire Stick. Approve Drive access to read your Simply TV backup. You can also choose **Continue as guest**.
2. Select **Restore layout** to import an existing Home screen, or choose your apps. Apps and Simple mode list the apps detected on this LG. Change local visibility under **Settings → Apps → Apps on this profile**. Home follows the imported pins, layout and explicit changes on this TV.
3. Link Plex separately using the TV code at [Plex Link](https://plex.tv/link). After authentication you can choose **Continue** during discovery. If the server is offline, go to **Settings → Accounts & sign-in → Your services → Plex → Refresh library**. The link is stored for this profile using a non-exportable local key where supported. Simply TV only uses HTTPS connections advertised by Plex and remembers the last successful route.
4. Select **Start watching**. Use the arrows and OK to move through the tabs, apps, titles and Search keyboard. Hold OK or press Red on a tile to move or pin it. Back returns to the previous view. Select the top-right avatar to open Quick settings. Choose the avatar again to switch profiles or the gear for Settings.

## Simple mode

Hold OK on an app and select **Unpin from Simple mode** to hide it on this profile. Restore it through **Choose apps**. In the five-column grid, press OK to toggle an app. Press Back or select Continue to save. Regular Home pins stay separate.

Simple mode checks the saved Plex connection locally. It skips automatic Plex library downloads, listings, recommendations and spotlight rotation. Switching back to the regular layout resumes these features according to your preferences. You can still refresh Plex manually in **Your services**.

## Opening animation

On a cold load after setup, the ribbon draws and the title fades into Home. The build reads the paths, gradients, type settings and 1.51-second timeline from the Fire TV source. On slower TVs the logo can stay on screen briefly while Home paints underneath it. Press any key to skip and use that key immediately. Ordinary Home presses, Quick Settings and Reduce motion skip the intro. With the optional standby build, a power-on request also plays the opening in an already running launcher.

The packaged opening uses a sheet of 72 ribbon frames and native transform and opacity animations. The launcher waits for the local sheet and font, then lets the compositor run the sequence. The build verifies the sheet and its Fire TV drawing constants against `ribbon.json`. The LG launch image and initial point of light share the same pose to avoid cutting back to black. To regenerate the artwork and manifest after changing the Android mark, run `node webos/render-ribbon.cjs` with `@napi-rs/canvas@0.1.100` on the Node module path. Ordinary builds only need the checked-in files.

## Screensaver

Simply TV shows the profile's wallpaper and moving clock after the saved idle delay, including over Quick Settings and the full settings screen. Back fades out the wallpaper and returns to the same control. Left and Right change photos. Choose **Screensaver** in Quick Settings for an immediate preview.

On supported OLED models the app requests [LG's Type 2 screensaver policy](https://webostv.developer.lge.com/develop/guides/screensaver). The TV can dim the interface and show its own protection screen after 30 minutes. Choose a delay below 30 minutes to see Simply TV first. Other apps and inputs keep their own screensavers.

## Apps, store and remote

- The Apps grid and Simple mode omit LG’s Recordings, TV Scheduler, Screen Share, Camera and User Guide system shortcuts. Live TV and the Appstore remain available. The original utilities stay on the TV.
- **Appstore** opens LG’s [Content Store](https://forum.webostv.developer.lge.com/t/is-it-possible-to-launch-lg-store-directly-to-the-publisher-app/325). Search for a provider and confirm the download on the LG screen. The Apps grid always has an Appstore tile, including after you unpin it from Home.
- Simply TV checks known app IDs on startup and again when you return from the store. You can also choose **Settings → Apps → Scan for apps**. **Unavailable apps** shows Fire apps without a matching installation. Android APKs do not run on this TV.
- In Simple mode, hold OK on a tile and select **Unpin from Simple mode** to hide it for this profile. To bring it back, hold OK on another tile, select **Choose apps**, tick the app and select **Continue**. An empty grid shows **Choose apps** directly. This leaves the app installed and preserves regular Home pins.
- Hold OK or press Red to edit an app, manage a title or customise a Quick Settings tile. Press Green or hold Red for Quick settings, Yellow for Search, or Blue for help. Play opens the selected app or supported title. Some remotes omit these buttons. Find the controls under **Settings → Connections → Remote shortcuts**.
- [LG reserves Home](https://webostv.developer.lge.com/develop/guides/magic-remote) and long Back. Home Helper works separately by relaunching Simply TV. A relaunch returns to the profile's landing tab. An ordinary return from another app keeps the selected tile.

## Quick settings

Press Green, hold Red for half a second, or select your profile picture. The Fire TV controls are Screensaver, Network, Live TV, Bluetooth, Audio output and Accessibility. Display takes the Live TV position when that app is missing. Ethernet and Wi-Fi are identified by LG's connection manager. Bluetooth, speaker selection and display adjustment use the TV's own Settings. The launcher has no reliable Magic Remote battery reading.

Press Red or hold OK on a shortcut, then press OK to move it, pin an app or choose another control. Confirm a move with OK or cancel with Back. The layout is local to the active profile. Clear all dismisses the current Simply TV notices. The remote icon at the bottom opens the shortcut guide. Press Back to return to the control or tile you were using.

## Optional Home button and standby wake

The [Home Helper 1.2.4 release](https://github.com/TheoGal/lg-homehelper/releases/tag/v1.2.4) includes a native controller and a settings app. The controller processes remote input locally and pairs with the TV for app and power information. It stores its own pairing on the TV. Enable it only if you want a background helper. Install Simply TV first and stop any other remote remapper.

```powershell
./webos/HomeHelper.ps1 Install
./webos/HomeHelper.ps1 Start
./webos/HomeHelper.ps1 Status
```

Press **Allow** on the TV if prompted. Wait a few seconds before checking status. Test one Home press from a different app. From standby, leave **Quick Start+** and **Home Auto Launch** enabled. The helper watches for LG Home, so it can appear briefly. Selecting a different input at wake can prevent the redirect. After a complete power loss the helper starts later and leaves the current screen alone. Test a physical Home press again once the TV finishes starting.

**Recovery** — Press Home three times in two seconds to stop the helper. Blue in Simply TV opens the remote guide, with buttons for a one-time visit to LG Home and Home Helper settings. In the settings app use **Stop Home Helper** before uninstalling the two helper packages. From the paired PC, run `./webos/HomeHelper.ps1 Stop` to stop and deregister the startup task even if Simply TV will not open. Run `./webos/HomeHelper.ps1 Start` to re-enable it.

### Faster standby wake on the 2021 OLED

The optional local build shortens the wake settling timer from 3000 to 450 ms and LG Home's stability check from 1500 to 180 ms on wake. It keeps the single correction, launch cooldown, emergency stop and app-exit timing. It uses Python 3 and Node.js. It verifies the official package's SHA-256 and all unchanged files. Do not publish the locally modified package as an upstream release.

```powershell
$bin = Join-Path $env:LOCALAPPDATA 'SimplyTV\webos-tools\node_modules\.bin'
$stock = Join-Path $env:LOCALAPPDATA 'SimplyTV\home-helper\v1.2.4\io.github.theogal.homehelper_1.2.4_arm.ipk'
python webos/quick-wake.py $stock
if ($LASTEXITCODE) { throw 'Package check failed' }
./webos/HomeHelper.ps1 Stop
Start-Sleep -Seconds 3
if ((./webos/HomeHelper.ps1 Status).Running -ne $false) { throw 'Check Home Helper before updating' }
& "$bin\ares-install.cmd" -d lg-oled build/webos/home-helper-quick-wake.ipk
./webos/HomeHelper.ps1 Start
```

To restore the original timing, repeat the stop, status, install and start steps with `$stock` as the package. No firmware changes or PC startup task are required. Developer Mode must stay active for all three packages.

### Optional Magic Remote Home hold

The stock Home Helper reports a normal Home press without its duration. The optional local variant uses the same pairing and launch target. Tap Home to open Simply TV or hold Home for 550 ms to request its Quick Settings panel. A tap takes effect on release. Inside Simply TV the launcher draws the menu. Over a different app the helper requests the separate **Simply TV Quick Settings** window. Press Back to dismiss it. It also closes after 45 seconds without input. Some apps or system screens may hide overlays or pause when they lose focus. The [overlay window type](https://www.webosbrew.org/develop/guides/appinfo/) is firmware-dependent. If LG explicitly rejects the launch, the helper opens the in-app panel instead. Standard IR remote behaviour stays unchanged. Three quick Home presses in two seconds remain the emergency stop.

Build with Python 3, Node, Git, and the pinned Zig package. The script checks the unmodified ARM executable against the official release before packaging the local change. It also applies the faster wake timings above. These commands only build and test on this computer.

```powershell
git clone --depth 1 --branch v1.2.4 https://github.com/TheoGal/lg-homehelper.git build/webos/helper-upstream-124
python -m pip install --target build/webos/helper-compiler --no-deps ziglang==0.14.1
$stock = Join-Path $env:LOCALAPPDATA 'SimplyTV\home-helper\v1.2.4\io.github.theogal.homehelper_1.2.4_arm.ipk'
python -B webos/home-hold.py $stock
python -B webos/home-hold.test.py $stock
```

Build the launcher using [Build on Windows](#build-on-windows) and pass its printed preview directory to the panel build. You can also download the [prebuilt Quick Settings panel](https://github.com/JNathan34/Simply-TV/releases/download/webos-v0.4.20/uk.plexpoint.simplytv.panel_0.1.1_all.ipk). The panel has no launcher tile. It uses the same layout, controls and fonts as the launcher. The launcher sends the six shortcut labels and icon names, theme, contrast, motion and clock format as launch parameters when the layout changes. The panel stores these preferences locally without drawing the menu during the update. PIN-protected profiles use the default controls. Account photos and private notifications stay inside Simply TV. Opening a full settings page, editing a shortcut or choosing an app can switch away from the current app.

```powershell
./webos/BuildPanel.ps1 -Stage $stage
$panel = (Get-ChildItem build/webos/panel-* -Directory | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
node webos/panel.test.cjs $panel
```

Install and launch the matching Simply TV package first. Test the overlay directly above another app before changing Home Helper.

```powershell
$bin = Join-Path $env:LOCALAPPDATA 'SimplyTV\webos-tools\node_modules\.bin'
& "$bin\ares-install.cmd" -d lg-oled build/webos/uk.plexpoint.simplytv.panel_0.1.1_all.ipk
& "$bin\ares-launch.cmd" -d lg-oled uk.plexpoint.simplytv.panel
```

Verify arrows change only the panel focus, Back restores control to the underlying app and playing video stays visible. Use the stop, status, install and start sequence above with `build/webos/home-helper-home-hold.ipk`. Restore the timing-only variant with `build/webos/home-helper-quick-wake.ipk` if a Home press behaves incorrectly. Verify a physical tap and a hold separately on the TV.

### Optional Simply TV opening on wake

The separate wake build includes the Magic Remote hold controls above. With Simply TV as the selected target, it requests the animation on Prepare Power On after standby. Where that event is missing, it uses the confirmed return to Active. It leaves ordinary Home, other launch targets, screensaver dismissal and startup after a full power loss alone. The standard helper still waits for LG Home.

Use the same tools and original `$stock` package as the hold build.

```powershell
python -B webos/home-hold.py $stock --wake-intro
python -B webos/home-hold.test.py $stock --wake-intro
```

Install Simply TV 0.4.12 or newer, then follow the helper stop, status, install and start steps above with `build/webos/home-helper-wake-intro.ipk`. Verify the helper is running and paired before switching off LG Home. Keep Quick Start+ on. On the 2021 OLED, open **All Settings → General → System → Additional Settings → Home Settings** and turn **Home Auto Launch** off. If the menu says **Power On Screen**, select **Recent Input**. [LG describes both options](https://www.lg.com/uk/support/product-support/troubleshoot/help-library/cs-CT00008333-20153529296869/). The last input may show until webOS accepts the app launch.

Test by putting the TV in standby for 15 seconds and powering on with the remote. Leave Home untouched and check the first visible screen, the opening and the landing page. To revert, enable Home Auto Launch again and use the same stop and install procedure with `build/webos/home-helper-home-hold.ipk`.

## Accounts and data

- Each Google profile has its own local preferences, Plex link, search history and library. **Profiles & PIN** sets a local PIN and optional inactivity timeout. The PIN controls access in Simply TV only.
- **Accounts & sign-in → Google Drive → Restore layout** reads the Fire Stick layout and matching Library files. Watchlist and Like records use the Fire app’s per-account format. Plex records need a matching server. New watchlist and like changes stay on this LG.
- **Back up layout** is a separate action and asks for confirmation. Replacing the Drive layout changes the backup other TVs can restore. It excludes sign-ins, HDMI inputs, Quick settings, PINs and Library files. Restore and ordinary local edits never trigger a Drive upload.
- YouTube subscriptions and recent uploads require the read-only YouTube grant. The TV guide and provider rows use [TVmaze](https://www.tvmaze.com/api) under CC BY-SA. Submitted title searches only go to TVmaze when **Search TV listings** is enabled. The optional weather display uses Open-Meteo and either a selected city or an approximate network location.
- **Open Plex** launches LG’s Plex app. It does not start the selected title automatically. Services that only exist on Android, including Fire remote helpers, are excluded.

## Quick Access and Developer Mode

- To try [LG Quick Access](https://www.lg.com/uk/lg-experience/lg-lab/magic-remote-user-guide/), hold an unused digit from 1 to 8 while Simply TV is open. Confirm only if LG offers to add Simply TV. From LG Home, hold the same digit to test. Availability is controlled by LG.
- Keep Developer Mode enabled. Use **Extend** before the session expires. LG removes development apps when Developer Mode is disabled. See [LG's pairing and session guide](https://webostv.developer.lge.com/develop/getting-started/developer-mode-app).

## Build on Windows

Use Node.js 20 or newer. This build uses LG's CLI template for webOSTV.js and the project's existing artwork, font and notices. Install the optional Python `fonttools` package to generate a smaller menu font. The full Google Sans face remains available for other languages. From the project root in PowerShell, run

```powershell
$tools = Join-Path $env:LOCALAPPDATA 'SimplyTV\webos-tools'
npm.cmd install --prefix $tools --no-save @webos-tools/cli@3.2.6
npm.cmd install --prefix "$env:LOCALAPPDATA\SimplyTV\qr" --no-save --ignore-scripts qrcode-generator@2.0.4
./webos/Build.ps1
```

### Optional local inventory

[LG’s in-app API](https://webostv.developer.lge.com/develop/references/application-manager) checks individual IDs. The [TV app cannot list all apps](https://forum.webostv.developer.lge.com/t/how-to-get-applist/8616). The optional PC utility asks for the TV’s approval for one list request and the matching launch icons. It uses a paired local [Connect SDK](https://connectsdk.com/en/latest/apis-and/and-webostvservice.html) connection. The pairing key remains in memory only. Run this step before packaging on a trusted home network if you want to include newly installed apps with unfamiliar IDs. Replace the placeholder with the TV’s private IPv4 address.

```powershell
$scan = Join-Path $env:LOCALAPPDATA 'SimplyTV\app-sync'
npm.cmd install --prefix $scan --no-save --ignore-scripts ws@8
$env:NODE_PATH = Join-Path $scan 'node_modules'
node webos/inventory.cjs 'TV-IP' build/webos/inventory
./webos/Build.ps1
```

The app names and icons stay in the ignored local build folder and in this personalised IPK. Keep a backup of that inventory before clearing the build folder. Omit the inventory for a generic package. If `build/webos/inventory/hd/sources.json` exists, the build matches the higher-resolution artwork to the exact LG app ID and checks its SHA-256 before copying the local file. The manifest records each source and the package includes the credits. Keep this folder with your personal inventory. Images fall back to the original TV icons, packaged setup artwork or a label. Tab transitions honour both Reduce motion and the web runtime’s reduced-motion preference. The TV paints cached or packaged app IDs first and rechecks installations in the background. The PC does not have to remain connected.

The package includes the TV app and its paired webOS JS service. The build generates shared navigation functions, widths, symbols and screensaver timings from the Fire source. It copies the existing fonts, graphics, sounds and wallpapers. The service uses the project’s sign-in relay and a trust bundle generated from the build runtime’s built-in roots. No PC service or OAuth client secret is packaged. QR Code Generator by Kazuhiko Arase is used under the MIT license.

With Playwright and Chromium available, run these offline checks. Set CHROME_BIN to override the Chromium executable. The integration test uses the printed stage directory, an isolated browser profile, a simulated application manager and mock accounts.

```powershell
node --test webos/google.test.cjs webos/layout.test.cjs
node webos/library.test.cjs
node webos/weather.test.cjs
node webos/lock.test.cjs
node webos/test.cjs <preview-directory>
node webos/remote.test.cjs <preview-directory>
node webos/quick.test.cjs <preview-directory>
node webos/inventory.test.cjs <preview-directory>
node webos/search.test.cjs <preview-directory>
node webos/tabs.test.cjs <preview-directory>
node webos/tab-motion.test.cjs <preview-directory>
node webos/intro.test.cjs <preview-directory>
```

## Install on a paired TV

Use the paired name from `ares-setup-device --list`. The example below uses `lg-oled`. Pairing credentials stay outside the repository.

```powershell
$bin = Join-Path $env:LOCALAPPDATA 'SimplyTV\webos-tools\node_modules\.bin'
& "$bin\ares-device.cmd" -d lg-oled --system-info
& "$bin\ares-install.cmd" -d lg-oled build\webos\uk.plexpoint.simplytv_0.4.20_all.ipk
& "$bin\ares-launch.cmd" -d lg-oled uk.plexpoint.simplytv
& "$bin\ares-launch.cmd" -d lg-oled --running
```

For a hardware check, confirm that the tiles fit, open an installed app and return to Simply TV. Test the physical remote separately from synthetic key events. The build is independent of the Android packaging scripts.
