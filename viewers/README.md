# Simply TV Viewers

Use **Second viewer** when someone needs their own YouTube, Plex and other app sign-ins. The TV switches between two Android users. [Android gives each user their own app data](https://source.android.com/docs/devices/admin/multi-user). The app version and physical TV are shared. The standard **Add account** button keeps a profile in the current Android user.

This is an optional, experimental Windows controller for a compatible Fire TV, tested on a third-generation Stick. It needs an awake, authorised PC on the same trusted network when switching. Simply TV still runs on the Stick.

## Already paired

<img src="switch.png" alt="Second viewer tile with a turquoise TV and the words Separate apps" width="156" align="right">

1. Open **Simply TV Viewers** on the PC. A small Simply TV icon appears near the Windows clock. Right-click it to check the connection.
2. On the TV, select your picture, then select it again to open **Who’s watching?** Choose the turquoise TV labelled **Second viewer**. Wait for the welcome screen. The first change can take longer while Fire OS starts the new user.
3. Choose **Sign in with Google** or **Continue as guest**. Pick the apps this viewer wants. **Add to this viewer** uses a supported app already on this Stick. Other apps may need the store. Sign in once inside each player you want to use. The separate Plex link in Simply TV is for the launcher’s library and Continue watching.
4. To go back, choose **Main viewer** on the welcome screen or under **Who’s watching?** The original profiles are still there. **Second viewer** has a separate setup, even if the same Google account already exists in the main user.

The switch tile appears only while the controller is connected. If it disappears, reopen the controller and wait a few seconds. **Add account** always adds a local launcher profile. Both users can have several such profiles.

<br clear="right">

## Getting back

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

Use a Windows x64 PC with PowerShell 7.4 or newer and Android SDK Platform Tools at `%LOCALAPPDATA%\Android\Sdk\platform-tools`. Use the [normal installer](../docs/INSTALL.md) to set up Simply TV 1.3.8 or newer first. Authorise only your own PC. Keep ADB on a trusted LAN. Never forward port 5555 to the internet.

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

The controller uses an ADB pipe with a fresh session ID. It checks the device serial hash, generated user label, foreground user and launcher before a TV request. It opens no listening port, reads no app credentials and collects no remote keys. See the [privacy guide](../PRIVACY.md).
