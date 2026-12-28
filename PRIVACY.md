# Simply TV privacy guide

Simply TV runs on your TV. It has no developer analytics endpoint, advertising SDK or hosted Simply TV account. The launcher and the Home button helper are separate apps. You can use the launcher as a Guest without installing the helper or setting up Google.

## What the TV keeps

| Data | Where and why |
|---|---|
| Apps and layout | The TV reads installed launcher activities, their labels, banners and icons. Favourites, hidden apps, appearance and top tabs are shared on the device. Row order and row visibility are stored for each profile. |
| Google profile | The TV device flow requests OpenID and profile access for an account identifier, display name and photo. A local profile does not sign you into streaming apps or grant Google Home access. |
| YouTube | Read-only access, approved with your profile or separately, can fetch up to 1,000 subscriptions and up to 90 recent uploads. The automatic check samples up to 32 channels per refresh. You can choose a full check in the YouTube panel. The TV accepts cached subscription data for up to 24 hours. When enabled, the local recent list keeps up to 36 YouTube videos opened from Simply TV for up to 29 days. It cannot tell whether you watched them. |
| Plex | The launcher caches library titles, progress, images and metadata from your server. It requests available extras, related titles and other work by a lead performer when you open a title. The Plex connection is shared by all profiles. The Continue watching library selection is stored per profile and server. It filters this row only and is not a parental control. Your playback app manages its own viewing activity. |
| Personal choices | Watchlist, likes, hidden recommendations, selected channels and the last seven saved searches are stored per profile. Saved or liked items can include video and channel metadata. |
| Device status | Simply TV can display connection and audio routes, display modes, paired devices, time zone, model, storage and ADB status. The quick panel can show the Wi-Fi name when already permitted and checks Bluetooth status without starting discovery. Its alert cards use local status. It does not read notifications from other apps. |
| Nearby devices | Network discovery and Bluetooth pairing begin only after a selection. The TV may request location or nearby-device access for scans. The launcher does not request GPS coordinates. On supported systems the Wi-Fi password is entered on a protected screen, passed to Android and cleared from the field. Android can remember successful connections. Nearby network and device names are not sent to GitHub. |

Credentials for Plex, the Google client configuration, optional API key, YouTube refresh grant, subscription snapshot and recently opened list use encryption backed by Android Keystore. Profile pictures, display names, preferences, watchlist entries, thumbnails, search terms and library snapshots can be stored in ordinary app-private files. Android app backup is disabled.

A Google profile can have a four-digit PIN. Simply TV stores a profile-specific verifier made with an Android Keystore key. It does not save or transmit the digits. Repeated wrong entries trigger a cooldown. Profile choice at launch and after inactivity are optional. The Guest profile can be hidden while another profile is available.

A PIN gates that profile inside Simply TV. Device settings, shared Plex access, other streaming apps and system permissions stay outside this protection. Use device and provider parental controls where needed. Clearing the app’s data removes all its local profiles and PINs.

## What goes online

- The store tile opens the installed Amazon Appstore or Google Play. Your device’s store handles downloads, payments and account details. Simply TV does not install third-party apps itself.
- When Simply TV opens, it requests a small version file from [GitHub Releases](https://github.com/JNathan34/Simply-TV/releases/latest). GitHub and its download servers receive standard request information including your IP address and the app version. The updater does not send your accounts, media choices or device identifiers. Only **Install now** requests an APK. A private cached file is shared read-only with the system installer after integrity and signing checks. You choose whether to grant the installation permission and confirm the install.

- Plex connects to [Plex](https://www.plex.tv/about/privacy-legal/) and the linked server over HTTPS. A pause after you type two or more characters can send the current query to your Plex server.
- Optional profile and subscription features use Google sign-in and YouTube API Services. When YouTube is visible and a search key has been set up, submitting a title sends the query to YouTube. If Spotify exposes a search provider, Simply TV can also send the submitted query to the installed Spotify app. Opening a title, trailer or channel can pass a title or identifier to a player. See [Google’s privacy policy](https://policies.google.com/privacy) and [YouTube’s terms](https://www.youtube.com/t/terms).
- Voice input starts when you hold Menu or select the microphone. A compatible Android device may ask for microphone access for its [system speech service](https://developer.android.com/reference/android/speech/SpeechRecognizer). Its provider may process audio online. On devices without a speech service the shortcut opens the search field. Simply TV does not keep audio or run a background listener. A submitted voice query follows the same rules as a typed search. The search screen does not open Google web results.
- With a YouTube search key configured, Library can request the public UK most-popular chart from YouTube. The chart request sends the region and app credentials. You can switch it off in Your services. Opening Spotify links passes a collection or playlist identifier to Spotify. Simply TV never reads your Spotify, Prime Video or Netflix credentials or viewing activity. Netflix and Prime Video release listings come from TVmaze by date. They follow the guide preference until changed for that profile. Public schedules may be cached between launches. Optional **Search TVmaze** is off by default. If you turn it on in Search services, submitting a title sends that query to TVmaze for programme listings. The programme search does not include your credentials, a list of your apps or partial keystrokes. Artwork lookups use public programme IDs and image URLs.
- Public channel feeds and thumbnails come from YouTube. The UK programme guide and its images come from [TVmaze](https://www.tvmaze.com/api). These feeds can load in Guest mode.
- A new Wi-Fi password is hidden as you type unless you choose to reveal it. The entry is masked again after 15 seconds and cleared on exit. Android handles network credentials when you join.
- The eight bundled landscapes are available offline. The launcher does not upload the list of your apps to a Simply TV server.

## PC setup and Home button

Setup uses ADB on a trusted local network. If you choose to download Android Platform Tools, the Windows installer contacts Google and checks the publisher signatures of the required binaries. APKs are embedded in the installer. Google configuration, if requested, is sent over a one-time encrypted pairing connection. Your downloaded Google client file stays on your PC. Protect it like any other sensitive file.

The optional offline accessibility helper receives window-change events from the Amazon launcher. It recognises its Home activity, can display a brief transition and requests the matching Simply TV app. It has no internet or microphone permission and cannot retrieve window content or filter keys. It can affect other Fire TV profiles. Turn off ADB Debugging after setup.

## Remove data or access

1. In **Settings → Privacy → Preferences**, clear previous searches or reset recommendation preferences. Remove saved titles individually from **Watchlist**.
2. In **Settings → Accounts & sign-in → YouTube**, pause or clear recent opens, or disconnect YouTube. Hiding a row leaves the connection intact. Removing the profile clears that profile’s local preferences and credentials.
3. To revoke access at Google, open [Google Account connections](https://myaccount.google.com/connections) and remove the app you configured. Disconnect Plex from **Settings → Accounts & sign-in → Your services** and remove the authorised device from Plex if needed.
4. Choose **Restore Home** in Setup to disable the helper. Choose **Settings → System → Factory reset Simply TV** or uninstall the app to remove its remaining settings, caches, web storage and device configuration. See [removal instructions](docs/INSTALL.md). Clearing data removes all local profiles. Online grants and the system setting for installation permission may persist. Revoke these separately if needed.

If you report a bug, omit credentials, pairing codes, private IPs, account photos, library names and viewing history. Use the [offline preview](checks/preview) to reproduce layout issues with fictional content.
