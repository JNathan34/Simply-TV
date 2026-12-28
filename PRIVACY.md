# Simply TV privacy guide

Simply TV runs on your TV. It has no developer analytics endpoint, advertising SDK or hosted Simply TV account. The launcher and the Home button helper are separate apps. You can use the launcher as a Guest without installing the helper or setting up Google.

## What the TV keeps

| Data | Where and why |
|---|---|
| Apps and layout | The TV reads installed launcher activities, their labels, banners and icons. Favourites, hidden apps, appearance and top tabs are shared on the device. Row order and row visibility are stored for each profile. |
| Google profile | The TV device flow requests OpenID and profile access for an account identifier, display name and photo. A local profile does not sign you into streaming apps or grant Google Home access. |
| YouTube | A separate read-only grant can fetch up to 1,000 subscriptions and a rotating set of up to 90 uploads. The TV accepts cached subscription data for up to 24 hours. When enabled, the local recent list keeps up to 36 YouTube videos opened from Simply TV for up to 29 days. It cannot tell whether you watched them. |
| Plex | The launcher caches library titles, progress, images and metadata from your server. It requests available extras, related titles and other work by a lead performer when you open a title. The Plex connection is shared by all profiles. Your playback app manages its own viewing activity. |
| Personal choices | Watchlist, likes, hidden recommendations, selected channels and the last seven saved searches are stored per profile. Saved or liked items can include video and channel metadata. |
| Device status | The settings screen can show connection type, display mode, available audio outputs, language, time zone, model and available storage. The TV's system screens handle Wi-Fi credentials and device pairing. |

Credentials for Plex, the Google client configuration, optional API key, YouTube refresh grant, subscription snapshot and recently opened list use encryption backed by Android Keystore. Profile pictures, display names, preferences, watchlist entries, thumbnails, search terms and library snapshots can be stored in ordinary app-private files. Android app backup is disabled.

Anyone who can use the TV can switch local profiles. The profile switcher does not enforce a PIN. Choose what you connect with other viewers in mind. Keep parental controls enabled on the device and in individual streaming apps as appropriate.

## What goes online

- Linked Plex accounts connect to [Plex](https://www.plex.tv/about/privacy-legal/) and your server over HTTPS. Typing a query of at least two characters can send it to your linked server after a short pause, even before you submit it to a search service.
- Optional profile and subscription features connect to Google sign-in and YouTube API Services. Search sends your submitted query to the selected service. Opening a title, trailer, artist or channel can also pass a title or identifier to an installed player or provider. See [Google's privacy policy](https://policies.google.com/privacy) and [YouTube's terms](https://www.youtube.com/t/terms).
- Web results load Google in an Android WebView. First-party cookies and site storage can persist across profiles on this device. Google’s consent screens and ads on provider pages are controlled by Google. The launcher doesn't enter your profile credentials into that view.
- Public channel feeds and thumbnails come from YouTube. The UK programme guide and its images come from [TVmaze](https://www.tvmaze.com/api). These feeds can load in Guest mode. Optional Wikipedia images use page titles to request images and attribution from Wikimedia.
- The eight bundled landscapes are available offline. The launcher does not upload the list of your apps to a Simply TV server.

## PC setup and Home button

Setup uses ADB on a trusted local network. If you choose to download Android Platform Tools, the Windows installer contacts Google and checks the publisher signatures of the required binaries. APKs are embedded in the installer. Google configuration, if requested, is sent over a one-time encrypted pairing connection. Your downloaded Google client file stays on your PC. Protect it like any other sensitive file.

The optional offline accessibility helper receives window-change events from the Amazon launcher. It recognises its Home activity, can display a brief transition and requests the matching Simply TV app. It has no internet or microphone permission and cannot retrieve window content or filter keys. It can affect other Fire TV profiles. Turn off ADB Debugging after setup.

## Remove data or access

1. In **Profile → Privacy and preferences**, clear previous searches, reset recommendation preferences or turn off Wikipedia pictures. Remove saved titles individually from **Watchlist**.
2. In **Profile → Your services → YouTube**, pause or clear recent opens, or disconnect YouTube. Hiding a row leaves the connection intact. Removing the profile clears that profile’s local preferences and credentials.
3. To revoke access at Google, open [Google Account connections](https://myaccount.google.com/connections) and remove the app you configured. Disconnect Plex from **Your services** and remove the authorised device from Plex if needed.
4. Choose **Restore Home** in Setup to disable the helper. Clear Simply TV's application data or uninstall the app to remove its remaining settings, caches, web storage and device configuration. See [removal instructions](docs/INSTALL.md). Clearing data removes all local profiles.

If you report a bug, omit credentials, pairing codes, private IPs, account photos, library names and viewing history. Use the [offline preview](checks/preview) to reproduce layout issues with fictional content.
