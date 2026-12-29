# Simply TV Viewers

Use **Simply TV Viewers** when someone needs their own YouTube, Plex and other app sign-ins. The TV switches between two Android users. [Android gives each user their own app data](https://source.android.com/docs/devices/admin/multi-user). The app version and physical TV are shared. The standard **Add account** button keeps a profile in the current Android user.

This is an optional, experimental Windows controller for a compatible Fire TV, tested on a third-generation Stick. It needs an awake, authorised PC on the same trusted network when switching. Simply TV still runs on the Stick.

## Already paired

[![Current under the active viewer with the second photo highlighted](switch.png)](switch.png)

1. Open **Simply TV Viewers** on the PC. A small Simply TV icon appears near the Windows clock. Right-click it to check the connection.
2. On the TV, select your picture, then select it again to open **Who’s watching?** Choose the other person’s picture. **Current** marks the active profile. Before the other person signs in, choose **Set up profile** to start their setup.
3. Choose **Sign in with Google** or **Continue as guest**. Pick the apps this viewer wants. You can add compatible apps already on this Stick. Other apps may need the store. Sign in once inside each player you want to use. The separate Plex link in Simply TV is for the launcher’s library and Continue watching.
4. To go back, select the original viewer’s photo. If the original viewer has a PIN, enter it on the destination TV screen. Before sign-in, **Main viewer** also takes you back. Your original profiles and apps stay on the original Android user.

The other Android user’s photos are available while the paired PC is connected. If a name is missing, open the controller and wait a few seconds. Both users can have several local profiles. A profile with the same Google account on both sides can appear only once in the picker. Local profiles remain in **Manage accounts**.

## Get more apps

1. In the second viewer, open **Apps → Appstore**. The **On this TV** row includes available apps from the main user and shortcuts you can enable for this profile. Select an app to add it. Sign in inside that app once.
2. For a new download, choose **Find more apps** to browse Amazon or **View** on a suggested title. Choose a main profile. Enter its Simply TV PIN there if asked.
3. Confirm the app and any purchase with Amazon. A registered Amazon user and any required approval are still necessary. Nothing is bought automatically.
4. Once the installation finishes, return to the second profile. Choose **Appstore** and add the app under **On this TV**. Some providers and system apps cannot run under a second user.

[![Appstore for the second viewer](../docs/images/viewer-store.png)](../docs/images/viewer-store.png)

## Getting back

On the tested third-generation Stick, Fire OS can ignore Home under either user. Right-click the **Simply TV Viewers** tray icon. You can enable **Remote Home · main viewer** and **Remote Home · second viewer** independently. Wait for **ready** next to the active option, open a player, then tap **Home** once. Simply TV opens in the same Android user. Leave the PC awake and the controller open while using these shortcuts.

This shortcut supports the Amazon Fire TV Bluetooth remote with vendor `0171`, product `0421` and the tested Home mapping on 32-bit Fire OS. It stays off if that exact remote is missing or if more than one matches. Long presses remain with the TV. Untick the tray option to disable it. If Amazon’s first-run remote prompt appears, try **Open Simply TV** from the tray before changing any pairings.

Fire OS may leave **Home** unavailable while Amazon setup is unfinished. If the optional Simply TV Home Button helper is enabled for this viewer, try holding the three-line **Menu** button. On the first-run screen this can return you to setup. After setup it can open Quick Settings. Choose the profile picture there. The helper needs its own accessibility approval in each Android user and is optional. The pairing script leaves that permission alone.

| On the PC | What it does |
| --- | --- |
| Double-click the tray icon or choose **Open Simply TV** | Brings Simply TV to the front in the current user. Useful when the remote’s Home button stays in a player. |
| **Return to main viewer** | Switches to the original Android user and opens Simply TV, even from another app. |
| **Return to main and exit** | Requests a return to the main user and closes the controller. Check that the original screen is back before turning off the PC. |

If the controller is closed, run `%LOCALAPPDATA%\Simply TV\Viewers\Simply-TV-Viewers.exe` again. No Windows service or sign-in startup task is installed. If the TV is offline, restore its Wi-Fi and ADB connection first. The controller refuses a different TV or an unexpected Android user.

For manual recovery in PowerShell, use **only the original paired TV**. This checks the device identity, returns to user 0 and opens Simply TV. It does not remove either user.

```powershell
$pair = Get-Content -Raw "$env:LOCALAPPDATA\Simply TV\Viewers\pairing.json" | ConvertFrom-Json
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$target = $pair.Address + ':5555'
& $adb connect $target
$id = (& $adb -s $target shell getprop ro.serialno).Trim()
$hash = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($id)))
if ($hash -ne $pair.SerialHash) { throw 'Check the paired TV.' }
$current = (& $adb -s $target shell am get-current-user).Trim()
if ($current -eq [string]$pair.Second) { & $adb -s $target shell am switch-user 0 }
Start-Sleep -Seconds 4
if ((& $adb -s $target shell am get-current-user).Trim() -ne '0') { throw 'Wait for main and check again.' }
& $adb -s $target shell am start --user 0 -n uk.plexpoint.tvhome/.Home --ez viewer_arrival true
```

## Before pairing a new TV

**Keep a working way back to the main user.** Fire OS can show Amazon setup, leave Home unavailable or lose debugging during a change. If debugging is lost and the TV offers no user selector, recovery can require a device reset. This tool leaves Amazon setup, device registration and parental controls alone. A Simply TV PIN protects a launcher profile only.

Use a Windows x64 PC with PowerShell 7.4 or newer and Android SDK Platform Tools at `%LOCALAPPDATA%\Android\Sdk\platform-tools`. Use the [normal installer](../docs/INSTALL.md) to set up Simply TV 1.3.9 or newer first. Authorise only your own PC. Keep ADB on a trusted LAN. Never forward port 5555 to the internet.

Download and extract the [optional Viewers ZIP](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Viewers.zip). The standard Simply TV installer does not create users. If already paired, first select **Return to main and exit**, verify the main viewer is back and replace only the controller executable in `%LOCALAPPDATA%\Simply TV\Viewers`. Keep your original pairing file. Never run the creation step again on a paired TV.

From a directory containing the controller and pairing script, run the following commands in PowerShell. If building from source, first run `dotnet publish viewers/Simply-TV-Viewers.csproj -c Release -r win-x64 -o build/viewers` from the repository root with the .NET 10 SDK, then copy `viewers/Pair-Viewers.ps1` into `build/viewers`.

```powershell
$address = Read-Host 'Local IPv4 address of your Fire TV'
.\Pair-Viewers.ps1 -Address $address
```

The first command set checks the connection and existing users. To **create one additional Android user**, run this once on a compatible, single-user TV.

```powershell
.\Pair-Viewers.ps1 -Address $address -CreateSecondViewer
Start-Process "$env:LOCALAPPDATA\Simply TV\Viewers\Simply-TV-Viewers.exe" -WindowStyle Hidden
```

The script registers Simply TV, Plex and YouTube for the new viewer when already installed. Each starts with fresh local data. Other supported TV apps are offered individually during app selection. The controller can only enable a known app already present on this TV for the second user after you choose it. No app is downloaded by the PC. Some providers may require a registered device or a separate licence. Fire OS can supply system apps to both users.

## Turn it off

Choose **Return to main and exit** and verify you are back on the original screen. The TV switch option disappears. Keep the pairing file if you want to use the second viewer again. You can disable ADB in Fire TV settings once back in the main user. Closing the controller or uninstalling Simply TV leaves the second Android user on the device. Removing a system user erases that viewer’s local data, so the controller has no automatic removal command.

The controller uses an ADB pipe with a fresh session ID. It checks the device serial hash, generated user label, foreground user and launcher before a TV request. It opens no listening port and reads no app credentials. When you enable Remote Home, a separate process on the Stick filters the supported remote’s button events locally. Only a short Home press requests that the PC open Simply TV. No keystrokes are stored. See the [privacy guide](../PRIVACY.md).
