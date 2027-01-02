'use strict';

const base = 'https://www.googleapis.com/youtube/v3/';
const channelId = /^UC[A-Za-z0-9_-]{22}$/;
function clean(s, limit) {
  return typeof s === 'string' ? s.replace(/\s+/g,' ').trim().slice(0,limit) : '';
}
function thumbnail(thumbs) {
  for (const size of ['medium','default','high']) {
    const url = thumbs && thumbs[size] && thumbs[size].url;
    if (typeof url === 'string' && url.length <= 1024 &&
        /^https:\/\/(?:[a-z0-9-]+\.)+(?:ggpht\.com|googleusercontent\.com|ytimg\.com)\//i.test(url)) return url;
  }
  return '';
}
async function subscriptions(get) {
  const channels = new Map(), seen = new Set();
  let token = '';
  for (let i = 0; i < 20; i++) {
    const params = {part:'snippet', mine:'true', order:'relevance', maxResults:50,
      fields:'nextPageToken,items(snippet(title,thumbnails,resourceId/channelId))'};
    if (token) params.pageToken = token;
    const page = await get(base + 'subscriptions', params, 512 * 1024);
    for (const row of page.items) {
      const sn = row.snippet || {}, id = (sn.resourceId || {}).channelId;
      const name = clean(sn.title, 180);
      if (channelId.test(id) && name && !channels.has(id))
        channels.set(id, {id, name, photo:thumbnail(sn.thumbnails)});
    }
    token = page.nextPageToken;
    if (!token || seen.has(token) || channels.size >= 1000) break;
    seen.add(token);
  }
  return Array.from(channels.values());
}
async function uploads(get, channels) {
  const requested = new Map();
  for (const c of channels.slice(0,10)) {
    if (c && channelId.test(c.id)) requested.set(c.id,clean(c.name,180));
  }
  if (!requested.size) return [];
  const playlists = await get(base + 'channels', {part:'contentDetails', maxResults:50,
    id:Array.from(requested.keys()).join(','), fields:'items(id,contentDetails/relatedPlaylists/uploads)'});
  const videos = new Map();
  async function fetchChannel(row) {
    const playlistId = ((row.contentDetails || {}).relatedPlaylists || {}).uploads;
    if (!requested.has(row.id) || !/^[A-Za-z0-9_-]{12,96}$/.test(playlistId || '')) return;
    let page;
    try {
      page = await get(base + 'playlistItems', {part:'snippet,contentDetails', playlistId,
        maxResults:requested.size === 1 ? 24 : 5,
        fields:'items(snippet(title,resourceId/videoId,videoOwnerChannelId,publishedAt),contentDetails/videoPublishedAt)'});
    } catch (e) {
      if (e.message === 'missing') return;
      throw e;
    }
    for (const item of page.items) {
      const sn = item.snippet || {}, id = (sn.resourceId || {}).videoId;
      const name = clean(sn.title,240);
      if (!/^[A-Za-z0-9_-]{11}$/.test(id || '') || !name || /^(private|deleted) video$/i.test(name) ||
          (sn.videoOwnerChannelId && sn.videoOwnerChannelId !== row.id)) continue;
      const time = Date.parse((item.contentDetails || {}).videoPublishedAt || sn.publishedAt);
      videos.set(id,{id, name, channel:requested.get(row.id), channelId:row.id,
        photo:'https://i.ytimg.com/vi/' + id + '/hqdefault.jpg',
        published:Number.isFinite(time) ? new Date(time).toISOString() : ''});
    }
  }
  // Bound simultaneous connections and the routine home-page API budget.
  for (let i = 0; i < playlists.items.length; i += 3)
    await Promise.all(playlists.items.slice(i, i+3).map(fetchChannel));
  return Array.from(videos.values()).sort((a,b) => b.published.localeCompare(a.published));
}
module.exports = {subscriptions, uploads};
