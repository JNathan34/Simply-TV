'use strict';

const crypto = require('crypto');
const {URL} = require('url');
const restore = require('./drive');
const youtube = require('./youtube');
const driveScope = 'https://www.googleapis.com/auth/drive.file';
const youtubeScope = 'https://www.googleapis.com/auth/youtube.readonly';
const info = 'https://openidconnect.googleapis.com/v1/userinfo';

function validToken(s) { return typeof s === 'string' && /^[!-~]{8,4096}$/.test(s); }
function permissions(scope) {
  const scopes = String(scope || '').split(/\s+/);
  return {drive:scopes.includes(driveScope), youtube:scopes.includes(youtubeScope) &&
    !scopes.some(s => s !== youtubeScope && s.includes('/auth/youtube'))};
}
function profile(data) {
  if (typeof data.sub !== 'string' || !data.sub) throw Error('invalid');
  const id = crypto.createHash('sha256').update('plexpoint-tv-v1:' + data.sub).digest('hex');
  const name = String(data.name || data.given_name || '').trim().replace(/\s+/g,' ').slice(0,100);
  const url = String(data.picture || '');
  const photo = url.length <= 1024 && /^https:\/\/(?:[a-z0-9-]+\.)+googleusercontent\.com\//i.test(url) ? url : '';
  return {id, name:name || 'Google profile', photo};
}

module.exports = function account(api, vault) {
  // Access tokens live only in the short-lived service process. Cache a
  // refresh shared by concurrent home, Library and subscription requests.
  const cache = new Map();
  const writing = new Set();
  function bearer(slot, response, grant) {
    if (!validToken(response.access_token)) throw Error('expired');
    const allowed = typeof response.scope === 'string' ? permissions(response.scope) : grant;
    const value = {access:response.access_token, expires:Date.now() + (Number(response.expires_in) || 3600) * 1000,
      drive:grant.drive && allowed.drive, youtube:grant.youtube && allowed.youtube};
    cache.set(slot, Promise.resolve(value));
    return value;
  }
  async function connection(params, feature) {
    const slot = params.slot;
    const entry = await vault.load(slot);
    if (!entry.user || entry.user.id !== params.id) throw Error('expired');
    if (!entry.user[feature]) throw Error('denied');
    let session = await cache.get(slot);
    if (!session || session.expires <= Date.now() + 30000) {
      if (!validToken(entry.refresh)) throw Error('expired');
      let pending = cache.get(slot);
      if (!pending || session) {
        pending = api.post('refresh', {refresh_token:entry.refresh}).then(result => {
          if (result.error) throw Error(['invalid_grant','access_denied','expired_token'].includes(result.error) ? 'expired' : 'network');
          return bearer(slot, result, entry.user);
        });
        cache.set(slot, pending);
      }
      try { session = await pending; }
      catch (e) { cache.delete(slot); throw e; }
    }
    if (!session[feature]) throw Error('expired');
    const get = (url, query, limit) => api.get(url, query, session.access, limit);
    if (feature==='drive' && params.confirmed===true) get.upload = file=>api.upload(file,session.access);
    return get;
  }
  async function start(params) {
    let feature = params.youtube === true ? 'home' : 'layout';
    let response = await api.post('start', {feature});
    if (feature === 'home' && ['invalid_scope','invalid_request'].includes(response.error)) {
      feature = 'layout';
      response = await api.post('start', {feature});
    }
    const code = response.user_code;
    if (!validToken(response.device_code) || !/^[A-Za-z0-9 -]{4,24}$/.test(code || '')) throw Error('start');
    const url = new URL(response.verification_url);
    if (url.protocol !== 'https:' || url.port || url.username || url.password ||
        !/^(?:[a-z0-9-]+\.)*google\.com$/i.test(url.hostname)) throw Error('invalid');
    const wait = Math.max(5, Math.min(120, Number(response.interval) || 5)) * 1000;
    const expiresAt = Date.now() + Math.min(86400, Number(response.expires_in) || 900) * 1000;
    await vault.save(params.slot, {feature, device:response.device_code, wait, next:Date.now()+wait,
      expiresAt, expected:params.id || ''});
    return {code, url:url.href, qrUrl:url.href, expiresAt, wait};
  }
  async function poll(params) {
    const slot = params.slot, pending = await vault.load(slot);
    if (!pending.device || Date.now() >= pending.expiresAt) throw Error('timeout');
    if (pending.next > Date.now()) return {wait:pending.next - Date.now()};
    let response;
    try { response = await api.post('token',{device_code:pending.device}); }
    catch (_) { response = {error:'temporarily_unavailable'}; }
    if (response.error) {
      if (response.error === 'access_denied') throw Error('declined');
      if (!['authorization_pending','slow_down','temporarily_unavailable'].includes(response.error))
        throw Error('timeout');
      if (response.error !== 'authorization_pending') pending.wait += 5000;
      pending.next = Date.now() + pending.wait;
      await vault.save(slot, pending);
      return {wait:pending.wait};
    }
    if (!validToken(response.access_token)) throw Error('invalid');
    const user = profile(await api.get(info, {}, response.access_token));
    if (pending.expected && pending.expected !== user.id) throw Error('different');
    const combined = pending.feature === 'home';
    const allowed = permissions(response.scope === undefined && !combined ? driveScope : response.scope);
    const refresh = validToken(response.refresh_token) ? response.refresh_token : '';
    user.drive = !!refresh && allowed.drive;
    user.youtube = !!refresh && combined && allowed.youtube;
    if (pending.expected && !user.drive) throw Error('denied');
    await vault.save(slot, {user, refresh:user.drive || user.youtube ? refresh : ''});
    bearer(slot, response, user);
    return {user};
  }
  return {
    ping:async () => { await api.trust(); return vault.ping(); },
    // Only the explicit local-weather action requests a coarse grid cell.
    // This is a standalone unauthenticated GET, never saved with the account.
    area:async () => {
      const cell = await api.area();
      if (!Number.isFinite(cell.lat) || !Number.isFinite(cell.lon) ||
          Math.abs(cell.lat) > 90 || Math.abs(cell.lon) > 180) throw Error('network');
      return {lat:cell.lat, lon:cell.lon};
    },
    start, poll,
    remove:async params => { cache.delete(params.slot); await vault.remove(params.slot); return {}; },
    restore:async p => restore(await connection(p,'drive'),{id:p.id}),
    prepareBackup:async p => restore.prepare(await connection(p,'drive')),
    backupLayout:async p => {
      if (p.confirmed!==true || writing.has(p.id) || !p.version) throw Error('conflict');
      writing.add(p.id);
      try {
        const get = await connection(p,'drive');
        return await restore.write(get,get.upload,p.layout,p.version);
      } finally { writing.delete(p.id); }
    },
    subscriptions:async p => youtube.subscriptions(await connection(p,'youtube')),
    uploads:async p => youtube.uploads(await connection(p,'youtube'), p.channels || [])
  };
};
