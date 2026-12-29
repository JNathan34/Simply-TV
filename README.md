<p align="center">
  <img src="docs/brand/title.png" alt="Simply TV" width="820">
</p>

<p align="center">
  <strong>A home screen for Fire TV with your apps, your library and no sponsored rows.</strong><br>
  Browse films from Plex, jump straight into an app or keep just the clock and your favourite tiles.
</p>

<p align="center">
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk"><strong>Download for TV</strong></a> &nbsp; · &nbsp;
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe"><strong>Windows setup</strong></a> &nbsp; · &nbsp;
  <a href="docs/INSTALL.md">Install guide</a> &nbsp; · &nbsp;
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-tour.mp4">Watch the tour</a> &nbsp; · &nbsp;
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest">Latest release</a>
</p>

[![For you on a Fire TV Stick, with a Plex spotlight above a row of app shortcuts](docs/images/home.webp)](docs/images/home.webp)

## Set up on the TV

1. Install the [signed TV app](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk) using your TV’s installer. [Step-by-step instructions](docs/INSTALL.md#just-the-tv)
2. Choose **Sign in with Google** and scan the QR code on your phone, or **Continue as guest**. If you have a saved layout, you can restore it now.
3. Pick your apps. Confirm any new downloads in the TV’s store, press **Back** to return, then choose **Start watching**.

**Use Plex?** Open **Settings → Accounts & sign-in → Your services → Connect Plex**. Scan the QR on your TV and approve the request on your phone. The code is already in the link. [Pairing help](docs/PERSONALISE.md#watch-films-and-series)

<p align="center">
  <a href="docs/images/sign-in.webp"><img src="docs/images/sign-in.webp" width="32%" alt="Google sign-in and Guest options"></a>
  <a href="docs/images/choose-apps.webp"><img src="docs/images/choose-apps.webp" width="32%" alt="Pick apps such as YouTube, Plex and BBC iPlayer"></a>
  <a href="docs/images/setup-ready.webp"><img src="docs/images/setup-ready.webp" width="32%" alt="Remote shortcuts and Start watching"></a>
</p>

## Make the remote open Simply TV

The optional Fire TV helper makes **Home** return to Simply TV. **Hold Menu (☰)** for half a second to bring up quick settings over another app. Press **Back** to return. Inside Simply TV, hold-Menu works with the launcher alone. The opening animation plays once at device startup. Pressing Home takes you straight back to your chosen page.

1. On Fire TV, turn on **Settings → My Fire TV → Developer Options → ADB Debugging**. If hidden, open **About**, highlight your device and press **Select seven times**. Press Back.
2. Find the TV’s IP address in **About → Network**. On a Windows PC on the same network, open [Simply TV Setup](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe) and enter that address.
3. Tick **Use Home and hold-Menu shortcuts**, then choose **Install Simply TV**. Approve your PC on the TV. Test both buttons from another app, then turn off ADB Debugging.

**Upgrading on Fire OS 7?** If version 1.3.0 or earlier downloads an update but can’t verify it, install the [latest APK](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV.apk) over your current copy once. Your profiles stay in place. Version 1.3.1 fixed the certificate check on these TVs. Run Setup with the shortcuts box ticked to update the Home helper to 1.2.1 and remove its old Home animation. **Restore Home** disables both shortcuts and keeps your layout.

The helper is an optional offline accessibility service. Android sends it remote and keyboard events across apps. It checks only Menu, forwards every key and saves none. It detects the Amazon Home window without reading what’s on screen. Fire OS may briefly show Amazon or restrict the shortcut. Some apps may pause or respond to Menu as well. [How it works](docs/INSTALL.md#home-button-help) · [Privacy](PRIVACY.md)

[Mac and Linux](docs/INSTALL.md#mac-and-linux) · [Portable kit](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Portable.zip) · [Manual install](docs/INSTALL.md#manual-installation) · [Verify your download](docs/INSTALL.md#verify-a-download)

## Share one TV

Hold **Menu**, select the profile picture and choose **Add account**. A second viewer can turn off **Include YouTube**, sign in with their own Google account and scan their own Plex QR. Switching profiles changes Continue watching, Library, watchlists, searches and subscriptions together.

New profiles start with no apps selected. Choose apps during setup or open **Settings → Apps → Apps on this profile**. Each viewer has their own app grid, pins, shortcuts, wallpaper, tabs and Simple mode setting. Display and connection settings apply to the whole TV. Profiles in the same Android user share installed apps and their sign-ins.

On shared TVs, compatible Plezy versions can open the matching Plex Home profile. Within one Android user, choose the viewer inside YouTube and the official Plex app before watching. [Set up profiles, player matching and PINs](docs/PERSONALISE.md#share-a-tv)

For separate app sign-ins on a compatible Fire TV, the optional [Simply TV Viewers controller](viewers/README.md) switches between two Android users from **Who’s watching?** This experimental feature needs a paired Windows PC and ADB while switching. Check the recovery instructions first.

## Quick settings

Hold **Menu** to see the connection status, audio output, remote battery when available and recent app installs and updates. Select a notice to open the app’s details. **Clear all** stays at the top right and dims when there’s nothing to clear.

| Quick settings | Your layout |
|---|---|
| [![A glass panel with six tiles, Notifications and remote battery](docs/images/quick-settings.webp)](docs/images/quick-settings.webp) | [![Six pinned app wordmarks above the notifications](docs/images/quick-app.webp)](docs/images/quick-app.webp) |

**Hold Select on a tile** to edit it in the same panel. Press Select, choose **Move**, then use the arrows. Press **Select** to save or **Back** to cancel. **Pin an app** and **Choose a control** change what the tile opens. You can also start in **Settings → Home screen → Quick settings**. [See the editor](docs/PERSONALISE.md#quick-settings)

| Choose a tile | Move it with the remote |
|---|---|
| [![Quick settings editor under Home screen](docs/images/quick-editor.webp)](docs/images/quick-editor.webp) | [![Moving the Wi-Fi shortcut with the D-pad](docs/images/move-shortcut.webp)](docs/images/move-shortcut.webp) |

## Choose your Home screen

**For you** opens with your apps below a spotlight of movies on your Plex server. Move down for **Continue watching**, **Recently added**, **Plex** and **Top picks for you**. Empty rows stay out of the way. You can choose libraries, rearrange rows and turn off the slideshow. The scrollbar fades after two seconds and disappears as soon as you move sideways.

**Simple mode** shows the app grid, clock and profile picture. Find it in **Settings → Home screen**. Turn on **Recently used apps first** for a row that follows what you launch. Switch back at any time to find your full layout.

| Simple mode | Your apps |
|---|---|
| [![Apps, clock and a profile shortcut](docs/images/simple.webp)](docs/images/simple.webp) | [![Large landscape tiles on the Apps tab](docs/images/apps.webp)](docs/images/apps.webp) |

| Films and shows | Library |
|---|---|
| [![Watch now, watchlist and related films on a Plex title](docs/images/details.webp)](docs/images/details.webp) | [![Prime Video, BBC iPlayer and Netflix rows](docs/images/provider-library.webp)](docs/images/provider-library.webp) |

| Search | Who’s watching? |
|---|---|
| [![On-screen keyboard with matching titles still visible](docs/images/keyboard.webp)](docs/images/keyboard.webp) | [![Profile picker with sample accounts](docs/images/profiles.webp)](docs/images/profiles.webp) |

## Find your way around

| On the remote | What it does |
|---|---|
| Press **Select** on your picture | Opens quick settings. Select the picture again to switch profiles. |
| Tap **Menu** on an app | Open it, move it, change its Home pin or check for an update. |
| Tap **Menu** on Library | Move, hide or bring back rows for this profile. |
| Select the Search field | Type on the TV keyboard. Enter or Play/Pause shows matches by service. |
| Select the Search microphone | Use a compatible Android speech service or scan the phone link on Fire TV. |
| Select **Simply TV** at the foot of the quick panel | Check GitHub for a launcher update. You choose when to install it. |

## Guides

- [Personalise Home, apps and Library](docs/PERSONALISE.md) · [Manage app updates](docs/INSTALL.md#updates-and-removal) · [4K wallpapers and screensaver](docs/WALLPAPERS.md)
- [Google sign-in, Drive backup and YouTube](docs/GOOGLE.md) · [Connect Plex](docs/PERSONALISE.md#watch-films-and-series) · [Voice and phone search](docs/PERSONALISE.md#voice-input)
- [Profiles and PINs](docs/PERSONALISE.md#profiles-and-pin) · [Connections and permissions](docs/PERSONALISE.md#device-settings) · [Troubleshooting](docs/INSTALL.md#troubleshooting)

**Compatibility** · Tested on a Fire TV Stick 4K Max and a Fire TV Stick (3rd Gen) with Android-based Fire OS 7. The helper needs ADB for setup. Vega OS cannot run Android APKs. For other Android 8+ devices, [try the launcher on its own](docs/INSTALL.md#other-android-devices). Both APKs are signed. The Windows x64 installer is unsigned.

**About the gallery** · The main Home, Apps, Library and settings pictures come from a signed-in Fire TV Stick with personal details hidden. Profile, sign-in, search, subscription, notification and update examples use sample data. The product includes no films, subscriptions or streaming apps. Plex requires a separate link. YouTube uses authorised subscriptions and recent uploads. The exact YouTube Home feed is available in YouTube. Other service rows use public listings or shortcuts where supported.

[Privacy](PRIVACY.md) · [Build and test](docs/BUILD.md) · [Notices](NOTICE.md) · [Release history](https://github.com/JNathan34/Simply-TV/releases)
