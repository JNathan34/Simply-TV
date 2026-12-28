# Google on Simply TV

**This is optional.** Apps, the Home shortcut, wallpapers, public channels and Plex work without Google setup. The release includes no shared Google account, client secret or search key. The PC step is needed once for a new installation. After that you can add profiles by QR code from the TV.

| Feature | What you supply |
|---|---|
| Profile QR sign-in | Your own Google Cloud **TVs and Limited Input devices** client JSON |
| YouTube subscriptions | The same client, the YouTube Data API v3 and a second read-only approval |
| Native Google entity cards and YouTube results | Your own restricted API key |

## 1. Create a TV client

1. Open [Google Cloud](https://console.cloud.google.com/projectcreate). Choose or create a personal project. Keep the same project selected throughout.
2. In [Google Auth Platform](https://console.cloud.google.com/auth/overview), set up the consent screen if prompted. Use an app name you recognise, such as **My Simply TV**, and your support address.
3. For a private test, select **External** and **Testing** under [Audience](https://console.cloud.google.com/auth/audience), then add the Google accounts that will sign in as test users. Workspace accounts may have extra restrictions.
4. For YouTube sync, enable [YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com). Under [Data Access](https://console.cloud.google.com/auth/scopes), include basic OpenID profile access and, if needed, `https://www.googleapis.com/auth/youtube.readonly`. No write access is needed.
5. Open [Clients](https://console.cloud.google.com/auth/clients) and choose **Create client → TVs and Limited Input devices**. Give it a name, create it and download its JSON. Keep this file private.

A desktop or web client uses a different flow. See [Google’s TV sign-in guide](https://developers.google.com/identity/protocols/oauth2/limited-input-device) if the TV client type is unavailable.

## 2. Optional search key

Skip this section if you only want a profile or subscriptions. Without a key, Google searches use an in-app web view and YouTube searches open YouTube.

1. Enable [YouTube Data API v3](https://console.cloud.google.com/apis/library/youtube.googleapis.com) and [Knowledge Graph Search API](https://console.cloud.google.com/apis/library/kgsearch.googleapis.com) where available.
2. In [APIs & Services → Credentials](https://console.cloud.google.com/apis/credentials), create an API key and edit its restrictions. For **Application restrictions**, select **Android apps** and add the following package and SHA-1 for the official download.
3. Under **API restrictions** allow only the two APIs above. Save the changes. Use your own certificate fingerprint if you built the APK yourself.

| Setting | Value |
|---|---|
| Android package | `uk.plexpoint.tvhome` |
| Certificate SHA-1 | `50:58:38:E4:66:D6:B7:59:BE:3F:BA:46:8A:53:DB:5B:6D:9E:C5:4E` |

Check [Google's API key restrictions](https://cloud.google.com/docs/authentication/api-keys) and project quotas. Setup never asks for billing. There is no need to enable a paid service to use the launcher. If an API is unavailable, leave that feature off.

## 3. Send the setup to the TV

1. Install Simply TV first. Keep ADB Debugging on during this step. Open **Google setup** in the same [Windows Setup](https://github.com/JNathan34/Simply-TV/releases/latest/download/Simply-TV-Setup.exe) version.
2. Enter the Fire TV’s IP address, select the downloaded TV client JSON and enter the optional restricted search key. Empty fields leave existing settings unchanged.
3. Select **Send to TV** and approve this PC on the TV if needed. The installer checks the installed launcher against its embedded APK and sends the configuration over a short, encrypted ADB connection. You can now switch ADB Debugging off.

<p align="center"><img src="images/google-setup.png" width="520" alt="Windows client file picker and optional API key field"></p>

## 4. Scan to sign in

On the TV, open the **Menu on the top bar → profile picture → Add account**. Use your phone camera to scan the QR code, check you’re on Google’s site, enter the code on the screen, and approve your account. The QR opens Google’s verification page. Never post the code or a screenshot of it.

To connect subscriptions, open **Settings → Accounts & sign-in → YouTube → Connect YouTube**. Scan again and choose the same Google account. The extra request is read-only. The launcher signs in its own profiles. Streaming apps keep separate sign-ins.

## If it stops working

- **Account blocked** — Check the project’s test users and that you downloaded the TV client type.
- **Reconnect YouTube** — An external app in testing can have [refresh tokens that expire in seven days](https://developers.google.com/identity/protocols/oauth2#expiration). Reconnect on the TV if prompted. Do not publish an unverified consent screen simply to avoid a prompt.
- **Empty native results** — Check API availability, enabled services, quota, package and signing certificate. Google Knowledge Graph returns entities, while **Web results** uses a web view inside the launcher.
- **No YouTube history** — Google’s API [doesn’t expose the live watch-history playlist](https://developers.google.com/youtube/v3/docs/playlistItems/list) or [the YouTube Home feed](https://developers.google.com/youtube/v3/docs/activities/list). Simply TV uses local opens and recent uploads from your subscriptions.

[Your controls](PERSONALISE.md) · [Privacy and removal](../PRIVACY.md) · [Install guide](INSTALL.md)
