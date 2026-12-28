# Arrange your home screen

Select the profile circle in the top right, or tap **Menu** on a top tab. This opens quick settings. The cog beside the avatar opens **Settings**. **Screensaver** starts the gallery. The other tiles offer network, Bluetooth, audio, accessibility and the TV’s live guide where supported. Notifications here belong to Simply TV. Clear all dismisses these cards without changing your device settings. Use Left and Right on the last line to choose **Simply TV** for a manual update check or **?** for remote shortcuts. Back slides the panel away. **Reduce motion** skips the animation.

A lit network tile shows the connection state. The Wi-Fi name appears only when Android makes it available with existing permission. An enabled Bluetooth radio says **On**. **Connected** requires evidence of a live accessory, audio route or input. No scan runs just because you opened this panel.

[![Quick settings with a sample profile](images/quick-settings.png)](images/quick-settings.png)

## Change what appears on Home

Open **Settings → Home screen**. Turn **Show spotlight** off to bring the rows up, or leave it on and switch **Slideshow** off to keep the header still. Highlighting a title still shows its artwork. The spotlight has no separate button. **Service badges** hides or shows the small marks at the bottom right of programme tiles. A marker on the left tracks your row as you scroll.

For you starts with four rows when there's content for them. Continue watching comes first, followed by Top picks for you, Recently added and Your apps. This compact layout starts once per profile when upgrading from 1.0. You can move rows or add any of the optional ones.

| Spotlight on | Spotlight off |
|---|---|
| [![Spotlight settings](images/homesettings.png)](images/homesettings.png) | [![Compact home with the spotlight hidden](images/compact-home.png)](images/compact-home.png) |

Choose **Customise home**. Use Left and Right across its four sections. Press Down to edit, then Back to return to the section names.

| Section | What to do |
|---|---|
| **Home rows** | Highlight a row, press Select, move it with Up or Down and press Select to save. Back cancels an unfinished move. To hide a row such as **On TV today**, press Right before picking it up. Right on **Your apps** edits favourites instead. |
| **Add rows** | Choose a row to bring it back. **More services** lets you choose sources. Rows need content before they can appear. |
| **Top tabs** | Toggle **Movies**, **Shows** or **Library**. The preview shows your new top bar. **Search**, **For you** and **Apps** stay available. |
| **Appearance** | Choose [wallpapers](WALLPAPERS.md), accent colour, app size, spotlight source, rotation, clock and motion. **Reset layout** asks before restoring defaults. |

| Home rows | Add rows |
|---|---|
| [![Previewing Continue watching](images/customise.png)](images/customise.png) | [![Restoring a hidden row](images/add-rows.png)](images/add-rows.png) |
| **Top tabs** | **Home with Movies and Shows visible** |
| [![Choosing optional tabs](images/top-tabs.png)](images/top-tabs.png) | [![Optional movies and shows tabs enabled](images/optional-tabs.png)](images/optional-tabs.png) |

Each profile keeps its own home rows. The appearance, top tabs and app choices apply to the whole TV.

## Choose your apps

1. Install the streaming apps you use from their official stores or publishers and sign in on the TV. Simply TV does not install or remove streaming apps.
2. Open **Settings → Apps → Favourites**. Select an app to pin or unpin it. Keep at least one favourite.
3. Tap **Menu** on a tile and choose **Move**. Move it with the four arrows. Press Select to save or Back to cancel. Moving an app in the grid also updates the relative order of your pinned apps.
4. Choose **Hide from Apps** to hide a tile without uninstalling it. To restore one, open **Menu → Show or hide apps** on another tile or go to **Settings → Apps → Show or hide apps**. Hidden tiles leave your favourites.

| Move a tile | Choose visible apps |
|---|---|
| [![Moving Spotify in the app grid](images/app-move.png)](images/app-move.png) | [![Show or hide apps with icons and switches](images/show-hide.png)](images/show-hide.png) |

The launcher looks for Spotify, YouTube, Plezy, Live TV, Netflix, Prime Video, BBC iPlayer and Plex first. You'll see the apps installed on your TV. The store, browser, file pickers, downloads and some system shortcuts start hidden.

## Watch films and series

1. Install [Plezy](https://github.com/edde746/plezy/releases/latest) or Plex on the TV. Sign in to the player and make sure it can reach your Plex server.
2. In Simply TV, open **Settings → Accounts & sign-in → Your services → Connect Plex**. Visit [plex.tv/link](https://plex.tv/link) on your phone and enter the TV code.
3. Return to **For you**. Press Down once to browse the first row. Select a film or show for details.

[![Film details with playback controls and related titles](images/details.png)](images/details.png)

- Choose **Watch now** to send the title to your player. **Watchlist** saves it for later and **Like** helps personalise the launcher.
- Press Down from the controls to browse related films or shows, trailers and extras, and other titles with a lead performer. The available sections depend on your server's metadata and library. Press Back to return to the same row.
- If the server has no playable trailer, the Trailer action can search YouTube. The player needs its own sign-in. Playback prefers [Plezy deep links](https://github.com/edde746/plezy#deep-links), with a fallback to Plex. Some Plex versions may only open the app.

The launcher looks for a reachable server over HTTPS, trying owned servers first. All Simply TV profiles share this connection. **Library** collects your watchlist, likes, unfinished titles and recent YouTube opens where available. Hiding the tab keeps these items.

## Choose Continue watching libraries

Open **Settings → Home screen → Continue watching**. Select a library to include it or leave it out. Each profile remembers its selection per Plex server. If your server has **Movies** and **Shows** (or **TV Shows**), those are the initial choices. Otherwise all supported video libraries start enabled.

Selections apply to Continue watching on **For you** and in **Library**. They do not change your Plex server, watch history, recommendations in Plex HTPC, search or other rows. If a row disappears, check that the included libraries have unfinished items and that the row is enabled under **Customise home**.

[![Choose the libraries for this profile](images/sources.png)](images/sources.png)

## Search

Hold **Menu** for half a second inside Simply TV, or choose the **Search** tab and move down to the field. Press **Select** in the field to show the keyboard. Press **Back** to dismiss it.

| Choose a suggestion | Type a query |
|---|---|
| [![Search field and suggestions](images/search.png)](images/search.png) | [![Remote keyboard and service choices](images/keyboard.png)](images/keyboard.png) |

Before you start typing, move down past the field to browse genres, suggestions and other available rows. Use the service picker above the keyboard for Google, YouTube or Spotify. Hold a letter in the top row for its number. Use the bottom arrows to move the cursor. Hold Delete to clear the query.

## Browse by service

On **Library**, press Down to reach the service buttons. Pick a service to jump to its first available row. Back returns to the buttons and keeps the same one highlighted. Back again returns to the tabs.

| Service | What you can do |
|---|---|
| Plex | Jump to movies and shows from your linked server. Look further down for highly rated titles and genre collections when enough titles share a genre. |
| YouTube | See recent uploads from connected subscriptions, newest first. With a configured search key, **What’s trending** uses the [YouTube UK popularity chart](https://developers.google.com/youtube/v3/docs/videos/list). Toggle it under **Settings → Accounts & sign-in → Your services**. |
| Spotify | Open your library, Liked Songs or a featured playlist in Spotify. Its own app handles your sign-in and playback. |
| Live TV | Browse the UK programme guide. For stations without a dedicated installed app, the guide button opens the device's Live TV guide when available. |
| BBC iPlayer | Browse today’s BBC listings and open iPlayer. Some programmes may only be available live or at a later date. |
| Netflix and Prime Video | After signing in through each app, select its Library button and enable **Show in Library**. To change it later, highlight the service and press Menu. These preferences belong to the active profile. |

Netflix and Prime Video keep their sign-in and viewing history private. The optional rows use up to seven days of public [TVmaze streaming listings](https://www.tvmaze.com/api) for global and UK releases. The app hides empty rows. A supported Netflix title link opens the title. Other listings open the provider app. Check availability there.

| Choose a service | Add a streaming row |
|---|---|
| [![YouTube highlighted in the service row](images/shelves.png)](images/shelves.png) | [![Show in Library toggle for Netflix](images/netflix.png)](images/netflix.png) |

| Subscription uploads | Spotify shortcuts |
|---|---|
| [![Latest videos in the demo library](images/youtube.png)](images/youtube.png) | [![Spotify shortcuts on the Library tab](images/spotify.png)](images/spotify.png) |

## Google and YouTube

Complete [Google setup](GOOGLE.md) once on Windows if you want to add Google profiles. Choose **Menu → profile picture → Add account** and scan the QR code. For subscriptions, open **Settings → Accounts & sign-in → YouTube → Connect YouTube**. Choose the same account in both steps.

- **All subscriptions** has an A–Z index. Use Menu to jump to the letters and Rewind or Fast Forward to skip to the previous or next initial.
- **New from your subscriptions** appears in Library. To put uploads on For you too, select **Customise home → Add rows → New on YouTube**. Automatic refreshes check a rotating group of up to 32 channels. For a large account, choose **YouTube → Check every channel for uploads** to visit all synced channels, up to 1,000. This can take several minutes and uses more YouTube API quota. Up to 90 recent videos are retained. **YouTube in top picks** under **Your services** controls recommendations in the mixed row. **Open YouTube Home** opens YouTube for its own recommendations.
- **Remember videos I open** keeps up to 36 recent links opened from Simply TV for up to 29 days. Opening a video doesn't prove you watched it. Pause or clear the list in the YouTube panel.
- Tap Menu on a video to add or remove its channel from Library. You can turn off preset channels and the UK programme guide in **Your services**.

Menu on a film, show or programme opens playback, watchlist, like and hide actions. Search is always available by holding Menu.

[![Title actions on a film](images/title-actions.png)](images/title-actions.png)

## Device settings

Press **Menu** on the top bar, then select the cog. Select a category to move into its controls. Use Left or Back to return to the categories.

| Settings | Remote shortcuts |
|---|---|
| [![Display and sound options](images/settings.png)](images/settings.png) | [![Remote button guide](images/shortcuts.png)](images/shortcuts.png) |

- **Connections** groups Wi-Fi, Bluetooth, remotes and shortcuts. Discovery is opt-in. Android may ask for location or nearby-device permission. On compatible Android 8 and 9 devices, you can choose a supported network or enter a Wi-Fi password here. Bluetooth pairing may need a system confirmation.
- **Display & sound** shows the available screen modes, audio output and screensaver. A display change affects Simply TV and reverts after 15 seconds unless you keep it. Some TVs fix audio volume or restrict pairing.
- **Accessibility** includes larger tiles, reduced motion and higher contrast.
- **System** includes the device details, [software updates](INSTALL.md#updates-and-removal), date and time, layout reset and the explicit **Fire TV settings** shortcut. Use that last option for controls Fire OS reserves. The microphone and holding Home stay under [Fire OS control](https://developer.amazon.com/docs/fire-tv/remote-input).

[Install or restore Home](INSTALL.md) · [Privacy and data](../PRIVACY.md) · [Return to Simply TV](../README.md)
