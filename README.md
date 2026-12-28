<p align="center">
  <img src="docs/brand/title.png" alt="Simply TV" width="820">
</p>

<p align="center">
  <strong>Your favourite apps and shows, together on Fire TV.</strong><br>
  A Google TV–inspired home screen with no sponsored rows.
</p>

<p align="center">
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe"><strong>Download for Windows</strong></a> &nbsp; · &nbsp;
  <a href="docs/INSTALL.md">Install guide</a> &nbsp; · &nbsp;
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-tour.mp4">Watch the quick tour</a> &nbsp; · &nbsp;
  <a href="https://github.com/JNathan34/Simply-TV/releases/latest">All downloads</a>
</p>

[![Simply TV on Fire TV with an example film, recommendations and rectangular app shortcuts](docs/images/home.png)](docs/images/home.png)

## Set up in three steps

1. **On your Fire TV**, open **Settings → My Fire TV → Developer Options** and turn on **ADB Debugging**. If Developer Options is hidden, go to **About**, highlight the device name, press **Select seven times**, then press Back.
2. **Find your TV’s IP address** under **My Fire TV → About → Network**. Connect your PC to the same home network.
3. **On Windows**, open [Simply TV Setup](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe), enter the IP and click **Install Simply TV**. Choose **Allow** on your TV. Keep the Home option ticked to install, enable and test the shortcut.

Start in **Guest**. No account is required. Once setup is finished, turn ADB Debugging off. Use **Restore Home** in Setup to go back to Amazon’s Home screen.

**Compatibility** · Android-based Fire OS 7 and later with ADB access. Tested on a Fire TV Stick 4K Max (AFTKA) running Fire OS 7.7.1.3. Fire OS updates can limit the Home shortcut. Vega OS cannot run these APKs. The Windows x64 installer is unsigned. Both Android apps are signed.

[Mac and Linux setup](docs/INSTALL.md#mac-and-linux) · [Manual installation](docs/INSTALL.md#manual-installation) · [Home button help](docs/INSTALL.md#home-button-help) · [Verify a download](docs/INSTALL.md#verify-a-download)

## Make it yours

Press **Menu** on the top bar and choose **Customise home**. Pick up a row with Select, move it with Up or Down and press Select to put it down. Add hidden rows back whenever you like. Switch **Movies**, **Shows** or **Library** on or off under **Top tabs**.

| Browse | Discover |
|---|---|
| [![Your apps with the Netflix tile highlighted](docs/images/apps.png)](docs/images/apps.png) | [![Search with the field highlighted](docs/images/search.png)](docs/images/search.png) |
| **Your apps** · Pin, reorder or hide the apps installed on your TV. | **Search** · Hold Menu to focus the field. Press Select when you want the keyboard. |
| [![A film, playback controls and related titles](docs/images/details.png)](docs/images/details.png) | [![Watchlist and continue watching](docs/images/library.png)](docs/images/library.png) |
| **Title details** · Watch, save, like or explore extras, related films and more with the cast when available. | **Library** · Come back to saved titles, likes, unfinished films and videos opened from Simply TV. |
| [![Rearranging the home screen](docs/images/moving.png)](docs/images/moving.png) | [![Settings with display and sound controls](docs/images/settings.png)](docs/images/settings.png) |
| **Home rows** · Keep your apps first or give your favourite service the top spot. | **Settings** · See device status and jump to supported Fire TV controls. Some screens require the system PIN. |
| [![Gallery of eight landscapes](docs/images/wallpapers.png)](docs/images/wallpapers.png) | [![Landscape with ambient clock](docs/images/ambient.png)](docs/images/ambient.png) |
| **Wallpapers** · Pick one of eight offline 4K photos or rotate them. | **Ambient mode** · Open the clock tile for a full-screen gallery. |

The launcher screenshots were captured on a Fire TV Stick. The library and profile use [offline sample data](checks/preview) with original illustrative artwork. Your screen uses your own installed apps and services. No films, streaming subscriptions or third-party apps are bundled.

## Everyday controls

| Remote | What happens |
|---|---|
| Home | Returns to **For you** when the optional helper is active. |
| Tap Menu on the top bar | Opens the profile and settings panel. |
| Tap Menu on an app or title | Shows actions for that item. |
| Hold Menu | Opens Search inside Simply TV. The microphone button stays with Alexa. |
| Hold a top-row letter | Enters the small number shown on that key. Hold Delete to clear the search. |
| Back | Returns through the previous panel or row. |

[Set up your apps, Plex and YouTube](docs/PERSONALISE.md) · [Google QR sign-in](docs/GOOGLE.md) · [Wallpaper gallery and credits](docs/WALLPAPERS.md)

## What the Home helper does

The optional offline accessibility service recognises Amazon Home and brings Simply TV forward. Amazon Home and Fire TV Settings stay installed. There may be a brief transition, especially after a restart. The helper can affect all TV profiles. It has no network permission and cannot read screen contents or filter keystrokes.

Simply TV is an independent Android launcher. It does not install Google's operating system, Google Assistant or Play services. Optional Google features require your own Google Cloud configuration. Optional subscription rows use recent uploads from your channels and start hidden. YouTube's own recommendations stay in its app. Ads served by streaming apps and web pages are outside the launcher's control.

[Privacy](PRIVACY.md) · [Build and test](docs/BUILD.md) · [Notices](NOTICE.md) · [Release history](https://github.com/JNathan34/Simply-TV/releases)
