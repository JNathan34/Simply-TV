# Google on Simply TV

## Sign in on the TV

1. Choose **Sign in with Google** on the welcome screen. On an existing installation, hold **Menu**, select the profile picture beside the cog, then **Add account**.
2. Scan the QR code with your phone. Check you’re on Google’s site, enter the TV code if prompted and choose your account. Only approve a code you just requested. Never share a live code or screenshot.
3. Review the request for your name, photo and access to the individual Drive files the app uses. Google can also offer read-only access to your YouTube subscriptions in the same request. With Drive permission, Simply TV checks for its own backup. Pick **Restore layout** to use it or skip to leave it untouched. You can use **Continue as guest** without Google.
4. Pick the apps you want and complete setup. Your Google profile stays separate from the sign-ins used by Plex, YouTube and other apps.

| Google sign-in | Extra permission for an existing profile |
|---|---|
| [![Google device sign-in example](images/google-qr.webp)](images/google-qr.webp) | [![YouTube permission request example](images/youtube-qr.webp)](images/youtube-qr.webp) |

These are sample codes. Use the QR on your TV. [Google’s TV sign-in flow](https://developers.google.com/identity/protocols/oauth2/limited-input-device) supplies the verification address. Simply TV displays that address and the code separately.

The official download includes QR sign-in. You don’t need a PC, a developer project or a key for these steps. [How the sign-in service works](https://simply-tv-signin.jacobnathan1718.workers.dev/privacy)

## Save and restore your layout

With Drive access, automatic backup starts after first setup on an account with no previous backup. Simply TV creates **Simply TV layout.json** in My Drive. The TV looks for its own app marker and checks the owner and sharing status. Keep the file private. Avoid making duplicate copies in Drive.

When you set up another TV, choose the same Google account. Restoring a layout updates only the active profile. The layout includes selected apps, favourites, app order, Simple mode, wallpaper, top tabs and rows. Quick Settings pins, weather, PINs and recent app activity stay on each TV. If you skip an existing backup, automatic saves stay paused on this TV so it won’t replace the old layout.

Open **Settings → Accounts & sign-in → Google Drive** to back up now, restore, pause changes, reconnect or disconnect. Removing a TV profile clears its local connection.

## Sync your watchlist and likes

1. Sign in to Simply TV with the same Google account on each TV and allow Drive access. Each viewer should use their own Google account.
2. Open a film or a show and choose **Watchlist**, **Like**, or both. They work independently. Open **Library** on the other TV. For a Plex title, connect the same Plex server there and enable the service on that profile.
3. To check immediately, go to **Settings → Accounts & sign-in → Google Drive → Sync Library now**. You can turn **Sync watchlist and likes** off separately from **Automatic layout backup**.

[![Google Drive controls with Library sync enabled](images/library-sync.png)](images/library-sync.png)

Library sync runs after edits, when you return to Simply TV and while you browse Library. It works even if you skip restoring the layout. Existing local saves merge on the first sync. Offline changes wait for the connection to return. The most recent change to each choice wins. If two edits have exactly the same time, removal wins. Keep the TVs’ clocks accurate.

Each TV that writes changes uses its own private file named **Simply TV Library** followed by a short random code and **.json**. This lets two TVs edit different titles without replacing each other’s lists. All matching files belong in the same Google Drive. Avoid copying, sharing or modifying them. Guest activity, playback progress, searches and device-only preview links stay local. Disconnecting Plex removes its titles from this TV’s lists. Reconnecting the same server brings back the choices in Drive. Simply TV does not edit your watchlist or likes inside Plex or YouTube.

Turning Library sync off pauses transfers on that profile and TV. Edits made while paused sync when you turn it back on. To remove cloud data, [stop syncing on all TVs and remove the files from My Drive](../PRIVACY.md).

## Optional YouTube connection

When you choose **Add account**, turn off **Include YouTube** before selecting **Sign in with Google** to skip the YouTube permission. The new profile can still back up its layout and connect its own Plex library. Change this later under **Settings → Accounts & sign-in → Your services → YouTube → Show YouTube on this profile**. Switching this off pauses sync and hides YouTube rows and search results. **Disconnect YouTube** removes the local connection.

Simply TV reuses access you have already given this Google profile. If read-only access is missing, choose **Settings → Accounts & sign-in → Your services → YouTube → Allow with Google**. Use the same Google account. You can decline and keep using the profile. Google may limit this permission while verification is pending.

The YouTube row shows uploads from your subscriptions. For YouTube’s own recommendations, open the app. Its [Home timeline is unavailable through the YouTube Data API](https://developers.google.com/youtube/v3/docs/activities/list). On a single-viewer TV, Simply TV can display eligible previews that apps publish to Android. Once multiple profiles use the TV, Simply TV leaves those previews out. Signing into another app does not give Simply TV its credentials.

## If it stops working

- **Expired code** — Go back and request a new one. Confirm only the code on your current TV.
- **Account blocked** — Check for a managed account restriction. Google applies [limits on unverified permissions](https://support.google.com/cloud/answer/7454865). If Google blocks a permission, leave that feature off.
- **No backup** — Check the correct account is selected, Drive access was approved, the file is private, and both devices use the same Google project. Open **Google Drive → Restore layout from Drive**.
- **Missing YouTube history** — Google’s API [doesn’t expose the live watch-history playlist](https://developers.google.com/youtube/v3/docs/playlistItems/list) or [the YouTube Home feed](https://developers.google.com/youtube/v3/docs/activities/list). Simply TV uses local opens and recent uploads from connected channels.
- **No global YouTube search results** — The optional search key below is for searching the wider YouTube catalogue. Local results and connected uploads are separate.

## Advanced options for private installations

Skip this section for normal TV sign-in. A TV client supplied through **Google setup** overrides the hosted client for new connections on that TV. Existing refresh grants stay tied to their original issuer. Replacing a private client can require reconnecting. Earlier installations keep working with their saved grants. A different Google project cannot find a layout saved by the official client.

### 1. Create a TV client

1. Open [Google Cloud](https://console.cloud.google.com/projectcreate). Choose or create a personal project. Keep the same project selected throughout.
2. In [Google Auth Platform](https://console.cloud.google.com/auth/overview), set up the consent screen if prompted. Use an app name you recognise, such as **My Simply TV**, and your support address.
3. For a private test, select **External** and **Testing** under [Audience](https://console.cloud.google.com/auth/audience), then add the Google accounts that will sign in as test users. Workspace accounts may have extra restrictions.
4. For layout backup enable the [Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) and authorise the [per-file scope](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) `https://www.googleapis.com/auth/drive.file` alongside OpenID and profile. For YouTube sync, enable [YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com). Under [Data Access](https://console.cloud.google.com/auth/scopes), include basic OpenID profile access and, if needed, `https://www.googleapis.com/auth/youtube.readonly`. No write access is needed.
5. Open [Clients](https://console.cloud.google.com/auth/clients) and choose **Create client → TVs and Limited Input devices**. Give it a name, create it and download its JSON. Keep this file private.

A desktop or web client uses a different flow. See [Google’s TV sign-in guide](https://developers.google.com/identity/protocols/oauth2/limited-input-device) if the TV client type is unavailable.

### 2. Optional search key

Skip this if you only want to use profiles or subscriptions. The keyboard and voice input work independently of this key. Available matches from Plex, apps, listings and loaded channel feeds still appear. Search stays inside Simply TV.

1. Enable [YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com).
2. In [APIs & Services → Credentials](https://console.cloud.google.com/apis/credentials), create an API key and edit its restrictions. For **Application restrictions**, select **Android apps** and add the following package and SHA-1 for the official download.
3. Under **API restrictions** allow only YouTube Data API v3 and save. Use your own certificate fingerprint if you build and sign the APK yourself.

| Setting | Value |
|---|---|
| Android package | `uk.plexpoint.tvhome` |
| Certificate SHA-1 | `50:58:38:E4:66:D6:B7:59:BE:3F:BA:46:8A:53:DB:5B:6D:9E:C5:4E` |

Check [Google's API key restrictions](https://cloud.google.com/docs/authentication/api-keys) and project quotas. Setup never asks for billing. There is no need to enable a paid service to use the launcher. If an API is unavailable, leave that feature off.

### 3. Send the setup to the TV

1. Install Simply TV first. Keep ADB Debugging on during this step. Open **Google setup** in the same [Windows Setup](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe) version.
2. Enter the Fire TV’s IP address, choose the TV client file, enter a restricted search key or supply both. Empty fields leave existing settings unchanged.
3. Select **Send to TV** and approve this PC on the TV if needed. The installer checks the installed launcher against its embedded APK and sends the configuration over a short, encrypted ADB connection. You can now switch ADB Debugging off.

<p align="center"><img src="images/google-setup.png" width="520" alt="Windows client file picker and optional API key field"></p>

A project in testing can issue [refresh tokens that expire after seven days](https://developers.google.com/identity/protocols/oauth2#expiration). If prompted, reconnect on the TV. Review publishing and verification requirements before distributing a client.

[Your controls](PERSONALISE.md) · [Privacy and removal](../PRIVACY.md) · [Install guide](INSTALL.md)
