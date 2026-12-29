// Public information for Google's consent screen. No login fields, cookies or scripts.
const repo = 'https://github.com/JNathan34/Simply-TV'
const home = `
<h1>Make your TV feel like yours.</h1>
<p class="lead">Simply TV is an independent home screen for Fire TV and Android TV. Pick your favourite apps, arrange the rows and jump back into a film with your remote.</p>
<a class="action" href="${repo}/releases/latest">Get Simply TV</a>
<h2>Sign in on your TV</h2>
<p>Open Simply TV and choose <strong>Sign in with Google</strong>. Scan the QR code with your phone and enter the code on Google’s own page. Only enter a code you requested on a TV you control.</p>
<p>Google supplies your name and photo. With Google Drive access, Simply TV backs up your layout and syncs your watchlist and likes with your other TVs. You can also approve read-only YouTube access to see uploads from your subscriptions.</p>
<p>Prefer to keep things local? Choose <strong>Continue as guest</strong>. You can sign in later from your profile.</p>
`
const privacy = `
<h1>Privacy policy</h1>
<p class="lead">You can use Simply TV as a guest. Google sign-in, Google Drive sync and YouTube are optional.</p>
<h2>Your Google profile</h2>
<p>When you approve sign-in, Simply TV uses a Google account identifier to match your TV profile. Your display name and picture appear on the device. People using this TV may see them. A PIN can limit access to the profile inside Simply TV.</p>
<h2>Layout backup</h2>
<p>With your consent, the TV saves your chosen wallpaper, tabs, app IDs, favourites, apps unpinned from Home, home and library rows, display and navigation preferences to <strong>Simply TV layout.json</strong> in My Drive. Google grants access to individual files created or opened with the app. Simply TV looks for its own backup using a private app marker. It does not request access to your entire Drive. Keep the file private. If the TV detects a shared file, it stops syncing. A new TV asks before restoring. Backups exclude viewing history, sign-ins, PINs, passwords and network details.</p>
<h2>Watchlist and likes</h2>
<p>With Drive permission, Library sync runs automatically for your Google profile. It merges existing watchlist and liked titles, additions and removals with your other TVs. The TV writes a private <strong>Simply TV Library</strong> JSON file in My Drive with a random suffix for each installation that makes changes. Sign in with the same Google account on each TV to see your lists. Use different Google accounts for different people.</p>
<p>Library files contain title and service identifiers, display information, artwork references, hashed account and Plex server identifiers, a random installation identifier and dated choices. A removal leaves a dated identifier so it can sync. Another TV’s file may still contain the older entry. They exclude viewing progress, searches, playback history, passwords, PINs, server addresses and tokens. Device-only previews and Guest choices stay on the TV. Keep these files private.</p>
<h2>YouTube</h2>
<p>You can authorise YouTube during Google sign-in or add access later. Simply TV uses YouTube API Services to read your subscriptions and recent uploads. The TV refreshes cached subscriptions after 24 hours when connected. Recent opens from this launcher stay on the device for up to 29 days if enabled. Channel order, your choices, likes and recent opens in Simply TV help rank the videos shown. Other viewers using this profile can see those rows. YouTube’s <a href="https://www.youtube.com/t/terms">terms</a> and <a href="https://policies.google.com/privacy">Google’s privacy policy</a> apply.</p>
<h2>Optional weather</h2>
<p>When you enable weather, Cloudflare estimates your area from your internet connection. The TV asks <a href="https://open-meteo.com/">Open-Meteo</a> for conditions at coordinates rounded to one decimal place. No Google account, GPS position or viewing information is sent with this request. Turn it off under Home screen → Appearance.</p>
<h2>Who processes the data</h2>
<p>Google handles your password. For the official TV client, Cloudflare runs our sign-in service and processes network information including your IP address to limit requests. The service passes codes and tokens between your TV and Google in memory over HTTPS. It does not store them. The TV contacts Google directly for your profile, Drive files and subscriptions. Saved access credentials are encrypted with Android Keystore. Profile information and preferences stay in the app’s private storage.</p>
<p>Simply TV only uses this data to provide the features you choose. We do not sell Google user data, use it for advertising or train AI models with it. Our use and transfer of information received from Google APIs follows the <a href="https://developers.google.com/terms/api-services-user-data-policy">Google API Services User Data Policy</a>, including its Limited Use requirements.</p>
<h2>Your controls</h2>
<p>Under <strong>Settings → Accounts &amp; sign-in</strong>, open <strong>Your services → YouTube</strong> to disconnect YouTube. In <strong>Google Drive</strong>, turn off <strong>Automatic layout backup</strong> and <strong>Sync watchlist and likes</strong> separately or disconnect Drive. Changes made while Library sync is paused stay on this TV until you resume.</p>
<p>Remove a profile to clear its local sign-in and data. Use <strong>System → Factory reset Simply TV</strong> to clear all local profiles and caches. To erase cloud copies, pause syncing on all your TVs, then delete <strong>Simply TV layout.json</strong> and every <strong>Simply TV Library</strong> file in My Drive. You can revoke access in <a href="https://myaccount.google.com/connections">Google Account connections</a>.</p>
<p>Read the <a href="${repo}/blob/main/PRIVACY.md">full device privacy guide</a> for Plex, the Home helper, updates, other services and local controls. Contact Jacob Nathan using the support address on the Google consent screen. Never send a code, password or token.</p>
`

export function publicPage(path, head, ownership) {
  const policy = path === '/privacy'
  // Each deployment verifies its own URL prefix. No tag on the privacy or API responses.
  const verification = !policy && /^[A-Za-z0-9_-]{32,128}$/.test(ownership || '')
    ? `<meta name="google-site-verification" content="${ownership}">` : ''
  const html = `<!doctype html>
<html lang="en-GB"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
${verification}
<title>${policy ? 'Privacy policy · Simply TV' : 'Simply TV · Fire TV and Android TV'}</title>
<style>
:root{color-scheme:dark;font:100%/1.65 system-ui,sans-serif;color:#f8f9fd;background:#101218}
body{margin:0;background:radial-gradient(ellipse 80% 34rem at 88% 0,#26394a,transparent),radial-gradient(ellipse 60% 22rem at 25% 0,#292437,transparent)}
main{max-width:44rem;padding:2.6rem max(6%,1.25rem);margin:auto}
header,footer,nav,.brand{display:flex;align-items:center;gap:.65rem 1.25rem;flex-wrap:wrap}
header,footer{justify-content:space-between}
.brand{gap:.45rem;font-size:1.35rem;font-weight:650;text-decoration:none;letter-spacing:-.04em}
svg{width:1.9rem;height:auto}
h1,h2{letter-spacing:-.04em;line-height:1.08;text-wrap:balance}
h1{font-size:clamp(2.6rem,7vw,4.4rem);margin:4rem 0 1.3rem}
h2{margin:2.5rem 0 .7rem;font-size:1.55rem}
p{color:#d3d8e0;margin:.8rem 0}.lead{font-size:1.2rem}
a,strong{color:white}a{text-underline-offset:.25em;text-decoration-color:#acb9cd}
a:focus-visible{outline:3px solid #94e4ff;outline-offset:5px}
.action{display:inline-block;font-weight:650;padding:.75rem 1.35rem;border-radius:2rem;background:white;color:#12151c;text-decoration:none;margin:.9rem 0}
footer{color:#b3bac5;font-size:.9rem;margin-top:3.25rem;border-top:1px solid #ffffff20;padding-top:1.3rem}
</style></head><body>
<main><header><a class="brand" href="/"><svg aria-hidden="true" viewBox="0 0 96 96"><defs><linearGradient id="r" x1="12%" y1="70%" x2="90%" y2="40%"><stop stop-color="#7776fb"/><stop offset="1" stop-color="#7cedff"/></linearGradient></defs><path fill="#4de5ed" d="M11.3 17.4L40 30L36.9 38.071L11.3 52.85Z"/><path fill="url(#r)" d="M26.6 8.566 L79.6 39.166 A10.2 10.2 0 0 1 79.6 56.834 L26.6 87.434 A10.2 10.2 0 0 1 16.4 69.766 L54.1 48 L16.4 26.234 A10.2 10.2 0 1 1 26.6 8.566 Z"/></svg>Simply TV</a>
<nav><a href="${repo}/blob/main/docs/INSTALL.md">Setup guide</a><a href="/privacy">Privacy policy</a></nav></header>
${policy ? privacy : home}
<footer><span>© Jacob Nathan</span><a href="${repo}">Simply TV on GitHub</a></footer></main></body></html>`
  return new Response(head ? null : html, {headers: {
    'Content-Type':'text/html; charset=utf-8',
    'Content-Security-Policy':"default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'",
    'X-Content-Type-Options':'nosniff',
    'Referrer-Policy':'no-referrer',
    'Cache-Control':'public, max-age=300',
  }})
}
