// The OAuth client secret lives in the Worker's secret store, never in an APK.
// No persistence, log statements, redirects, client-selected scopes or upstream URLs.
import {publicPage} from './pages.mjs'

const scope = new Map([
  ['profile', 'openid profile'],
  ['layout', 'openid profile https://www.googleapis.com/auth/drive.file'],
  ['home', 'openid profile https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/youtube.readonly'],
  ['youtube', 'openid https://www.googleapis.com/auth/youtube.readonly'],
])
const headers = {
  'Content-Type': 'application/json; charset=utf-8',
  'Cache-Control': 'private, no-store, max-age=0',
  'Pragma': 'no-cache',
  'X-Content-Type-Options': 'nosniff',
  'Referrer-Policy': 'no-referrer',
  'Content-Security-Policy': "default-src 'none'; frame-ancestors 'none'",
}
const respond = (payload, status = 200) => new Response(JSON.stringify(payload), {status, headers})
const failure = (error, status) => respond({error}, status)
const permittedErrors = new Set(['authorization_pending', 'slow_down', 'access_denied',
  'expired_token', 'invalid_grant', 'invalid_scope', 'invalid_request', 'temporarily_unavailable'])

async function bounded(stream, max) {
  if (!stream) throw Error()
  const reader = stream.getReader()
  const block = new Uint8Array(max)
  let offset = 0
  try {
    while (true) {
      const {done, value} = await reader.read()
      if (done) break
      if (offset + value.byteLength > max) {
        await reader.cancel()
        throw Error()
      }
      block.set(value, offset)
      offset += value.byteLength
    }
    return new TextDecoder('utf-8', {fatal: true}).decode(block.subarray(0, offset))
  } finally {
    reader.releaseLock()
  }
}

async function relay(request, env) {
  const url = new URL(request.url)
  // Opt-in weather. Return a coarse grid cell to the requester. No IP lookup
  // service, user input, Google credentials or server-side location storage.
  if(url.protocol==='https:' && url.pathname==='/area' && !url.search && request.method==='GET'){
    if(request.headers.has('Origin') || request.headers.has('Authorization'))return failure('invalid_request',400)
    const {latitude, longitude}=request.cf || {}
    const lat=Number(latitude), lon=Number(longitude)
    if(!latitude || !longitude || !Number.isFinite(lat) || !Number.isFinite(lon) ||
        Math.abs(lat)>90 || Math.abs(lon)>180)return failure('unavailable',404)
    return respond({lat:Math.round(lat*10)/10,lon:Math.round(lon*10)/10})
  }
  if (url.protocol === 'https:' && !url.search && ['/', '/privacy'].includes(url.pathname)
      && (request.method === 'GET' || request.method === 'HEAD')) {
    return publicPage(url.pathname, request.method === 'HEAD', env.GOOGLE_SITE_VERIFICATION)
  }
  const start = url.pathname === '/start'
  const poll = url.pathname === '/token'
  if (url.protocol !== 'https:' || url.search || request.method !== 'POST'
      || (!start && !poll && url.pathname !== '/refresh')) return failure('not_found',404)
  if (request.headers.has('Origin') || !/^application\/x-www-form-urlencoded(?:;|$)/i
      .test(request.headers.get('Content-Type') || '')) return failure('invalid_request',400)
  if (!env.GOOGLE_TV_ID || !env.GOOGLE_TV_SECRET) return failure('temporarily_unavailable',503)
  const ip = request.headers.get('CF-Connecting-IP')
  if (!ip) return failure('invalid_request',400)
  const limiter = start ? env.NEW_CODES : env.EXCHANGES
  if (!(await limiter.limit({key: ip})).success) return failure('slow_down',429)
  let values
  try {
    values = new URLSearchParams(await bounded(request.body, 8192))
  } catch {
    return failure('invalid_request',400)
  }
  const field = start ? 'feature' : poll ? 'device_code' : 'refresh_token'
  const value = values.get(field)
  if ([...values].length !== 1 || !value || (start ? !scope.has(value) : !/^[!-~]{8,4096}$/.test(value))) {
    return failure('invalid_request',400)
  }
  const body = new URLSearchParams({client_id: env.GOOGLE_TV_ID})
  if (start) {
    body.set('scope', scope.get(value))
  } else {
    body.set('client_secret', env.GOOGLE_TV_SECRET)
    body.set('grant_type', poll ? 'urn:ietf:params:oauth:grant-type:device_code' : 'refresh_token')
    body.set(field, value)
  }
  const destination = start ? 'https://oauth2.googleapis.com/device/code' : 'https://oauth2.googleapis.com/token'
  const upstream = await fetch(destination, {
    method: 'POST', body, redirect: 'manual', signal: AbortSignal.timeout(9500),
    headers: {'Content-Type':'application/x-www-form-urlencoded', 'Cache-Control':'no-store'},
  })
  // Never forward a code or refresh token to a redirect target.
  if (upstream.status >= 300 && upstream.status < 400) return failure('temporarily_unavailable',502)
  const response = JSON.parse(await bounded(upstream.body, 65536))
  if (response.error || !upstream.ok) {
    if (permittedErrors.has(response.error)) return failure(response.error,400)
    return failure('temporarily_unavailable',502)
  }
  let result = {}
  if (start) {
    const link = new URL(response.verification_url)
    if (link.protocol !== 'https:' || link.username || link.password || link.port
        || !/^(?:[a-z0-9-]+\.)*google\.com$/i.test(link.hostname)
        || !/^[A-Za-z0-9 -]{4,24}$/.test(response.user_code || '')
        || typeof response.device_code !== 'string') return failure('temporarily_unavailable',502)
    result = {verification_url:link.toString(), user_code:response.user_code, device_code:response.device_code,
      interval:Math.max(5, Math.min(120, Number(response.interval) || 5))}
  } else {
    if (typeof response.access_token !== 'string') return failure('temporarily_unavailable',502)
    result.access_token = response.access_token
    if (typeof response.scope === 'string') result.scope = response.scope
    if (poll && typeof response.refresh_token === 'string') result.refresh_token = response.refresh_token
  }
  result.expires_in = Math.max(1,Math.min(86400,Number(response.expires_in) || (start ? 900 : 3600)))
  return respond(result)
}

export default {
  async fetch(request, env) {
    try {
      return await relay(request, env)
    } catch {
      return failure('temporarily_unavailable',503)
    }
  },
}
