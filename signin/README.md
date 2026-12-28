# Google TV sign-in relay

This Cloudflare Worker for the official build keeps the OAuth client secret out of distributed APKs. It serves the public home and privacy pages and three POST endpoints for device sign-in and token refresh. It never receives a layout file. The launcher reads and writes that file directly through Google Drive.

## For maintainers

1. In a dedicated Google Cloud project, configure a **TVs and Limited Input devices** client. Configure the audience and consent screen before inviting users. Enable Google Drive API. Enable YouTube Data API v3 if offering subscriptions. Use Google’s [TV device flow](https://developers.google.com/identity/protocols/oauth2/limited-input-device), [per-file access](https://developers.google.com/workspace/drive/api/guides/api-specific-auth) and [OAuth policies](https://developers.google.com/identity/protocols/oauth2/policies). Complete Google verification where required. A test audience is limited to registered test accounts.
2. Choose your own Worker name and unique rate-limit namespace IDs in `wrangler.jsonc`. Keep request logging and tracing disabled. Avoid third-party proxies, redirects and request body logging.
3. With the intended Cloudflare account selected, run `npx wrangler deploy` in this folder. The empty deployment rejects requests without both bindings. Use `npx wrangler secret put GOOGLE_TV_ID` and `npx wrangler secret put GOOGLE_TV_SECRET` to enter the two values at the hidden prompts. Keep downloaded JSON, tokens and codes out of Git and console history.
4. Set `GoogleAuth.RELAY` in your own build to the HTTPS origin you control, with no trailing slash. Clear the value to restrict a private build to a TV client you provision yourself. A saved grant is tied to its original issuer. Changing an endpoint requires reconnecting an affected profile. Keep the same Google Cloud project across upgrades so the original app data remains available.
5. Run `./checks/TestDrive.ps1` from the project root with Node 22 or later. These tests use synthetic credentials and in-process fixtures. Check real TV approval, profile switching, a restore on a second installation, token expiry and revocation before release.

## Data handling

OAuth requests use POST bodies. The `home` request combines profile, per-file Drive and read-only YouTube access. The TV recognises partial grants and can request missing permissions later. The Worker processes the device code or refresh token and the resulting Google response in memory. Rate limiting uses the requesting IP. The source has no database, cache writes or application logging. The hosting provider still processes connection metadata. Each access token is issued for the permissions accepted at Google. The launcher uses the access token with Google APIs directly. A separate public `GET /area` serves the optional weather feature. It returns network-based coordinates rounded to a tenth of a degree, without account data. To withdraw access, remove the app from [Google Account connections](https://myaccount.google.com/connections).

For removal, disconnect accounts first. Remove the Worker and revoke its OAuth client. Deleting a client can make existing app data inaccessible. Give users time to preserve their layouts.
