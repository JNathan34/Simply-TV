// Portable Fire TV layouts and Library choices. All writes stay on this TV.
(function (root) {
  'use strict';

  const storageKey = 'simply.tv.webos.v1';
  const tabs = ['Search', 'For you', 'Movies', 'Shows', 'Apps', 'Library'];
  const fixed = ['Search', 'For you', 'Apps'];
  // Wallpapers.FILES and the first webOS release use different indices.
  const wallIndex = [7, 4, 0, 2, 5, 6, 1, 3];
  const switches = ['contrast', 'navSound', 'clock12', 'badges', 'showSpotlight', 'clock', 'rotate',
    'recent', 'resume', 'appsFirst', 'youtubePicks', 'motion', 'paperHome'];
  const personal = ['simpleMode', 'recentApps'];
  const limits = {topTabs:126, landing:6, theme:3, size:2, spotlight:3,
    paper:7, paperTime:4, paperDelay:60, paperBrightness:10};
  const lists = ['fav', 'appOrder', 'homeUnpinned'];
  const shelves = ['compactOrder', 'compactHidden', 'libraryOrder', 'libraryHidden'];
  const core = ['Your apps', 'Continue watching', 'Recently added', 'Plex', 'Top picks for you'];
  const extras = ['YouTube subscriptions', 'Picks from your subscriptions', 'Highly rated',
    'Favourites', 'Movies for you', 'Shows for you', 'On TV today  ·  UK',
    'Recently opened on this TV · YouTube', 'From your watchlist'];
  const oldRows = new Map([
    ['New from your subscriptions  ·  YouTube', 'YouTube'],
    ['BBC iPlayer  ·  Today on the BBC', 'BBC iPlayer'],
    ['Recent releases  ·  Prime Video', 'Prime Video'],
    ['Recent releases  ·  Netflix', 'Netflix']
  ]);

  // StoreData.APPS includes the Google Play and mobile aliases for each service.
  const packages = {
    youtube:['com.amazon.firetv.youtube', 'com.google.android.youtube.tv', 'com.google.android.youtube'],
    plex:['com.plexapp.android'], netflix:['com.netflix.ninja', 'com.netflix.mediaclient'],
    prime:['com.amazon.firebat', 'com.amazon.amazonvideo.livingroom', 'com.amazon.avod.thirdpartyclient'],
    live:['com.amazon.tv.livetv'], spotify:['com.spotify.tv.android', 'com.spotify.music'],
    bbc:['uk.co.bbc.iplayer', 'bbc.iplayer.android'], disney:['com.disney.disneyplus'],
    appletv:['com.apple.atve.amazon.appletv', 'com.apple.atve.androidtv.appletv'],
    itvx:['air.ITVMobilePlayer', 'uk.co.freeview.itv'], now:['com.bskyb.nowtv.beta'],
    twitch:['tv.twitch.android.app'], paramount:['com.cbs.ca', 'com.cbs.app'],
    browser:['com.amazon.cloud9'], store:['com.amazon.venezia', 'com.android.vending'],
    channel4:['com.channel4.ondemand', 'uk.co.freeview.ch4_vod'], channel5:['com.mobileiq.demand5'],
    ytmusic:['com.google.android.youtube.tvmusic', 'com.google.android.apps.youtube.music'],
    crunchyroll:['com.crunchyroll.crunchyroid'], tubi:['com.tubitv'], plezy:['com.edde746.plezy'],
    luna:['com.amazon.spiderpork'], amazonMusic:['com.amazon.bueller.music'],
    vlc:['org.videolan.vlc'], kodi:['org.xbmc.kodi']
  };
  const aliases = new Map();
  for (const key of Object.keys(packages)) for (const id of packages[key]) aliases.set(id, key);
  const shortcuts = new Set(['com.amazon.shoptv.firetv.client', 'com.amazon.shoptv.client',
    'com.amazon.firetv.troubleshooting', 'com.amazon.audiohome', 'com.amazon.dummy.music',
    'com.amazon.minitv.android.app', 'com.amazon.gamehub', 'com.amazon.tv.launcher',
    'com.amazon.ftv.profilepicker', 'com.amazon.ftv.screensaver', 'com.amazon.ssm',
    'com.amazon.smarthomemapviewapp', 'com.amazon.vizzini.ftvcds', 'com.android.documentsui',
    'com.android.providers.downloads.ui']);
  const own = (obj, key) => Object.prototype.hasOwnProperty.call(obj, key);
  const record = value => value !== null && typeof value === 'object' && !Array.isArray(value);
  const strings = value => Array.isArray(value) && value.every(x => typeof x === 'string');
  const unique = values => Array.from(new Set(values));
  const input = key => /^hdmi\d+$/i.test(key);
  const service = id => aliases.get(id) || id;
  const sizeOf = value => new TextEncoder().encode(JSON.stringify(value)).byteLength;
  const validTab = (list, tab) => list.includes(tab) ? tab : list.includes('For you') ? 'For you' : 'Apps';
  function settings(local) {
    const p = {
      contrast:false, navSound:true, twelve:true, badges:false, showSpotlight:true, clock:false,
      pause:false, recent:true, resume:true, appsFirst:false, youtubePicks:true, motion:false,
      paperHome:false, simple:false, recentApps:false, tabs:['Search','For you','Apps','Library'],
      landing:'For you', theme:0, size:1, spotlight:0, wall:7, paperTime:2, paperDelay:3,
      paperBrightness:7, saved:[], liked:[], compactOrder:[], compactHidden:extras.slice(),
      libraryOrder:[], libraryHidden:['Spotify'], appOrder:[], homeUnpinned:[],
      lgHidden:[], simpleHidden:[], lgStoreHidden:false,
      pins:['spotify', 'youtube', 'plezy', 'live', 'netflix', 'prime', 'bbc', 'plex', 'store']
    };
    if (!record(local)) return p;
    // Guest v1 stored only its explicit pins. Do not silently add removed apps on upgrade.
    if (strings(local.pins) && !own(local, 'homeUnpinned')) p.explicitPins = true;
    for (const key of Object.keys(local)) {
      if (key === '__proto__' || key === 'constructor' || key === 'prototype') continue;
      if (Array.isArray(p[key]) || key === 'appsSelected') {
        if (strings(local[key])) p[key] = unique(local[key]);
      } else if (!own(p, key) || typeof p[key] === typeof local[key]) p[key] = local[key];
    }
    // Installed profiles from older webOS builds may still hold raw Fire
    // package IDs for services which have since acquired a known LG match.
    for (const field of ['pins','appsSelected','homeUnpinned','appOrder','recentKeys','quick']) {
      if (strings(p[field])) p[field]=unique(p[field].map(service));
    }
    p.tabs = tabs.filter(name => p.tabs.includes(name));
    if (!p.tabs.some(name => name === 'For you' || name === 'Apps')) p.tabs = settings().tabs;
    p.landing = validTab(p.tabs, p.landing);
    if (!wallIndex.includes(p.wall)) p.wall = 7;
    return p;
  }
  function keyFor(owner) {
    if (typeof owner !== 'string') throw new Error('Invalid profile');
    return owner ? storageKey + '.profile.' + owner : storageKey;
  }
  function load(owner = '') {
    const key = keyFor(owner);
    try { return settings(JSON.parse(root.localStorage.getItem(key))); }
    catch (_) { return settings(); }
  }
  function save(owner, p) {
    if (!record(p)) return false;
    try { root.localStorage.setItem(keyFor(owner), JSON.stringify(p)); return true; }
    catch (_) { return false; }
  }
  function check(ok) {
    if (!ok) throw new Error('Unsupported Simply TV layout');
  }
  function items(array, apps) {
    check(strings(array) && array.length <= (apps ? 400 : 140));
    for (const item of array) {
      check(item.length && item.length <= 180);
      check(apps ? /^[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)*$/.test(item) : !/[\x00-\x1f\x7f-\x9f]/.test(item));
    }
    return unique(apps ? array.filter(id => !shortcuts.has(id)) : array);
  }
  // Mirror LayoutData.decode. Never merge arbitrary backup fields into local settings.
  function decode(file, current) {
    check(record(file) && Object.keys(file).length === 3 && file.format === 1 &&
      Number.isSafeInteger(file.saved) && file.saved > 0 && record(file.layout) && sizeOf(file) <= 65536);
    const body = file.layout, p = settings(current);
    const extra = personal.concat('appsSelected').filter(k => own(body, k));
    check(Object.keys(body).length === switches.length + Object.keys(limits).length +
      lists.length + shelves.length + extra.length);
    for (const k of switches.concat(personal)) {
      if (personal.includes(k) && !own(body, k)) continue;
      check(typeof body[k] === 'boolean');
      if (k === 'clock12') p.twelve = body[k];
      else if (k === 'rotate') p.pause = !body[k];
      else if (k === 'simpleMode') p.simple = body[k];
      else p[k] = body[k];
    }
    for (const k of Object.keys(limits)) {
      const n = body[k];
      check(Number.isInteger(n) && n >= 0 && n <= limits[k]);
      if (k === 'topTabs') {
        check(!(n & ~126) && (n & 36) !== 36);
        p.tabs = tabs.filter((tab, i) => fixed.includes(tab) !== !!(n & (1 << (i+1))));
      } else if (k === 'landing') {
        check(n > 0);
        p.landing = validTab(p.tabs, tabs[n-1]);
      } else if (k === 'paper') p.wall = wallIndex[n];
      else {
        if (k === 'paperDelay') check([0, 1, 3, 5, 10, 15, 30, 60].includes(n));
        p[k] = n;
      }
    }
    // Two Android packages may share one LG tile. Keep the IDs per list so
    // a second store, a sideloaded alias or an unavailable app survives a save.
    p.fireLists = {};
    p.firePackages = {};
    p.explicitPins = false;
    function mapApps(field) {
      p.fireLists[field] = items(body[field], true);
      return unique(p.fireLists[field].map(id => {
        const key = aliases.get(id);
        if (!key) return id;
        if (!own(p.firePackages, key)) p.firePackages[key] = id;
        return key;
      }));
    }
    const localInputs = p.pins.filter(input);
    p.pins = unique(mapApps('fav').concat(localInputs));
    p.appOrder = mapApps('appOrder');
    if (own(body, 'homeUnpinned')) p.homeUnpinned = mapApps('homeUnpinned');
    else {
      items(body.hiddenApps, true);
      p.homeUnpinned = [];
    }
    if (own(body, 'appsSelected')) p.appsSelected = mapApps('appsSelected');
    else delete p.appsSelected;
    for (const k of shelves) {
      p[k] = unique(items(body[k], false).map(name => k.startsWith('library') ?
        oldRows.get(name) || name : name === 'New on YouTube' ? 'YouTube' : name));
    }
    p.compactHidden = p.compactHidden.filter(name => name !== 'Your apps');
    if (!own(body, 'simpleMode') && !p.libraryHidden.includes('Spotify')) p.libraryHidden.push('Spotify');
    p.layoutSaved = file.saved;
    return p;
  }
  function packageId(p, key) {
    if (p.firePackages && own(p.firePackages, key) && aliases.get(p.firePackages[key]) === key)
      return p.firePackages[key];
    return own(packages, key) ? packages[key][0] : key;
  }
  // Hidden and unavailable tiles retain their slots across profile changes,
  // app installations and moves. Any additional visible tiles follow the old slots.
  function reorder(oldOrder, visibleKeys) {
    const next = unique(visibleKeys), moving = new Set(next);
    let pos = 0;
    return unique(oldOrder).map(key => moving.has(key) ? next[pos++] : key).concat(next.slice(pos));
  }
  // A portable in-memory snapshot, excluding LG-only inputs, logins and local data.
  function encode(current, stamp = Date.now(), all) {
    const p = settings(current), layout = {};
    for (const k of switches) layout[k] = k === 'clock12' ? p.twelve : k === 'rotate' ? !p.pause : p[k];
    layout.simpleMode = p.simple;
    layout.recentApps = p.recentApps;
    for (const k of Object.keys(limits)) layout[k] = p[k];
    layout.topTabs = tabs.reduce((n, tab, i) => fixed.includes(tab) === p.tabs.includes(tab) ?
      n : n | (1 << (i+1)), 0);
    layout.landing = tabs.indexOf(p.landing)+1;
    layout.paper = wallIndex.indexOf(p.wall);
    const available = all && new Set(all.filter(t => t.id && !p.lgHidden.includes(t.key)).map(t => t.key));
    const imported = new Set();
    if (p.fireLists) for (const field of lists.concat('appsSelected')) {
      for (const id of p.fireLists[field] || []) imported.add(id);
    }
    // LG IDs can be valid Android package syntax, too. Only translate known
    // services or return IDs which were actually in the Fire TV backup.
    const supported = key => !input(key) && (own(packages,key) || aliases.has(key) || imported.has(key));
    function portable(field, keys) {
      const old = p.fireLists && p.fireLists[field] ? items(p.fireLists[field],true).filter(supported) : [];
      const groups = new Map();
      for (const id of old) {
        const key = service(id);
        if (!groups.has(key)) groups.set(key, []);
        groups.get(key).push(id);
      }
      let order = keys.filter(supported);
      // Preserve the positions of unavailable tiles when moving visible ones,
      // as ProfileApps.merge does on Fire TV. Only a known inventory can
      // distinguish an unavailable tile from an intentional removal.
      if (available && old.length) {
        order = order.filter(key => available.has(key) || !groups.has(key));
        let position = 0;
        for (const key of groups.keys()) {
          if (!available.has(key)) order.splice(position,0,key);
          position++;
        }
      }
      const prior = Array.from(groups.keys());
      if (prior.length === order.length && prior.every((key,i) => key === order[i])) return old;
      const result = [];
      for (const key of order) result.push(...(groups.get(key) || [packageId(p,key)]));
      return items(result,true);
    }
    if (p.appsSelected) {
      const chosen = portable('appsSelected',p.appsSelected);
      if (p.fireLists && p.fireLists.appsSelected) {
        // A viewer can explicitly pin a newly discovered service on Home.
        // Merely listing it on the LG Apps page must never change the backup.
        const prior = new Set(p.fireLists.fav.map(service));
        for (const key of p.pins) {
          if (key !== 'store' && !prior.has(key) && !p.appsSelected.includes(key) && supported(key))
            chosen.push(packageId(p,key));
        }
      }
      // Early backups predate appsSelected. Choosing an LG lineup must not
      // strip unavailable Fire packages from that older layout.
      if (available && p.fireLists && !p.fireLists.appsSelected) {
        for (const field of lists) for (const id of p.fireLists[field] || []) {
          if (supported(id) && !available.has(service(id))) chosen.push(id);
        }
      }
      layout.appsSelected = items(unique(chosen),true).sort();
    }
    if (p.explicitPins && available)
      p.homeUnpinned = unique(p.homeUnpinned.concat(Array.from(available).filter(key => !p.pins.includes(key))));
    for (const name of lists) {
      const ids = portable(name,name === 'fav' ? p.pins : p[name]);
      layout[name] = layout.appsSelected ? ids.filter(id => layout.appsSelected.includes(id)) : ids;
    }
    for (const name of shelves) layout[name] = items(p[name], false);
    const file = {format:1, saved:stamp, layout};
    decode(file);
    return file;
  }
  function apps(p, all) {
    // Fire TV selection describes that device's Home. On LG the app grid
    // follows the detected inventory, minus explicit per-profile LG exclusions.
    // The built-in Appstore is available even without an LG Store launch ID.
    const hidden = new Set(p.lgHidden || []);
    const installed = all.filter(item => item.key === 'store' ||
      (item.id && (!input(item.key) || p.pins.includes(item.key))));
    const detected = new Map(installed.map(item => [item.key, item]));
    const available = installed.filter(item => item.key === 'store' || input(item.key) || !hidden.has(item.key))
      .sort((a,b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase())).map(item => item.key);
    const ordered = keys => unique(keys).filter(key => available.includes(key)).map(key => detected.get(key));
    const grid = ordered(p.appOrder.concat(p.pins, available));
    const importedPins = new Set(p.fireLists ? p.fireLists.fav.map(service) : []);
    const home = p.explicitPins ? p.pins : p.pins.concat(p.appOrder,available);
    const pins = ordered(home.concat('store')).filter(({key}) => {
      if (key === 'store') return !p.lgStoreHidden;
      if (p.homeUnpinned.includes(key)) return false;
      return !p.appsSelected || p.appsSelected.includes(key) || input(key) ||
        (p.pins.includes(key) && !importedPins.has(key));
    });
    // A locally hidden app still exists on this TV. Do not suggest reinstalling
    // it or list the stock, never-selected Fire shortcuts on a fresh profile.
    const requested = p.appsSelected || (p.fireLists ?
      unique(lists.reduce((ids,field) => ids.concat(p.fireLists[field] || []),[]).map(service)) : []);
    const missingKeys = requested.filter(key => !input(key) && key !== 'store' && !detected.has(key));
    const missing = missingKeys.map(key => packageId(p,key));
    return {apps:grid, pins, missing, missingKeys};
  }
  function rows(p, array, library = false) {
    const order = (library ? p.libraryOrder : p.compactOrder.length ? p.compactOrder : core).slice();
    if (!library) for (let i=1; i<=3; i++) {
      if (!order.includes(core[i])) order.splice(order.indexOf(core[i-1])+1, 0, core[i]);
    }
    const hidden = library ? p.libraryHidden : p.compactHidden;
    const name = item => typeof item === 'string' ? item : item.name || item.title;
    const position = item => order.includes(name(item)) ? order.indexOf(name(item)) : order.length;
    return array.filter(item => (!library && name(item) === 'Your apps') || !hidden.includes(name(item)))
      .sort((a,b) => position(a)-position(b));
  }

  // LibraryChoices.java uses a separate decision per title and per list. A choice
  // with no payload is a deletion, even if a different device also kept an add.
  async function digest(text) {
    if (!root.crypto || !root.crypto.subtle) throw new Error('Library verification is unavailable');
    const bytes = await root.crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
    return btoa(String.fromCharCode(...new Uint8Array(bytes)))
      .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  }
  const serverTag = server => digest('Simply TV Plex\n' + server);
  const choiceHash = (type, source, id) => digest(type + '\n' + source + '\n' + id);
  function verify(ok) {
    if (!ok) throw new Error('Unsupported Simply TV Library');
  }
  function label(value, limit) {
    if (typeof value !== 'string' || value.length > 4096) return '';
    const cleaned = value.replace(/[\x00-\x1f\x7f-\x9f\u00ad\u061c\u200b-\u200f\u202a-\u202e\u2060-\u206f\ufeff]/g, ' ').trim();
    if (/(:\/\/|x-plex-token|bearer |[?&](token|auth|key)=)/i.test(cleaned)) return '';
    return cleaned.slice(0, limit).replace(/[\ud800-\udbff]$/, '');
  }
  function portable(type, id) {
    if (typeof id !== 'string') return false;
    if (type === 0 || type === 2) return /^[0-9]{1,20}$/.test(id);
    if (type === 1) return /^[A-Za-z0-9_-]{11}$/.test(id);
    return type === 5 && /^UC[A-Za-z0-9_-]{22}$/.test(id);
  }
  function art(value, type) {
    if (typeof value !== 'string' || value.length > 300) return '';
    if (type === 0 && /^\/library\/metadata\/[0-9]+\/(?:thumb|art|clearLogo)(?:\/[0-9]+)?$/.test(value)) return value;
    if (type === 2 && /^https:\/\/static\.tvmaze\.com\/uploads\/images\/[A-Za-z0-9_/-]+\.(jpg|jpeg|png|webp)$/.test(value)) return value;
    return '';
  }
  function provider(name) {
    const n = name.toLowerCase();
    if (/^bbc(?: |$)/.test(n)) return 'bbc';
    if (/^itv(?: |[x1-4]$|be$|$)/.test(n)) return 'itvx';
    if (/^(channel 4|more4|e4|film4|4seven)$/.test(n)) return 'channel4';
    if (/^(channel 5|5|5usa|5star|5action)$/.test(n)) return 'channel5';
    if (/^(amazon|amazon prime video|prime video)$/.test(n)) return 'prime';
    if (/^apple tv\+?$/.test(n)) return 'appletv';
    if (/^(netflix|tubi|now|crunchyroll|paramount\+|disney\+)$/.test(n)) return n.replace('+','');
    return 'live';
  }
  function unpack(data) {
    const type = data.o, id = data.id, video = type === 1 || type === 5;
    const source = type === 0 ? 'Plex' : video ? 'YouTube' : label(data.p,64);
    const title = {
      key:type+'::'+id, id, origin:type, server:'', name:label(data.t,240), source, provider:source,
      app:type === 0 ? 'plex' : video ? 'youtube' : provider(source),
      kind:label(data.k,24), genre:label(data.g,100), rating:label(data.r,10),
      year:label(data.y,8), season:label(data.se,148), episode:data.ep === true,
      runtime:Number.isInteger(data.rt) ? Math.max(0, Math.min(data.rt,1440)) : 0,
      art:art(data.a,type), thumb:art(data.th,type), logo:art(data.l,type),
      feed:video ? label(data.f,100) : type === 2 ? 'TVmaze' : '',
      channelId:type === 1 && portable(5,data.cid) ? data.cid : '',
      streamId:type === 2 && typeof data.streamId === 'string' && /^[0-9]{5,12}$/.test(data.streamId) ? data.streamId : '',
      progress:0, air:0, section:'', summary:'', line:''
    };
    if (type === 1) {
      title.art = 'https://i.ytimg.com/vi/' + id + '/maxresdefault.jpg';
      title.thumb = 'https://i.ytimg.com/vi/' + id + '/hqdefault.jpg';
    }
    const min = title.runtime;
    const duration = [min >= 60 && Math.floor(min/60)+' hr', min%60 && min%60+' min'].filter(Boolean).join(' ');
    title.sub = [title.season, !title.episode && title.year, title.rating, duration, title.genre]
      .filter(s => s && s !== 'null').join('   •   ');
    return title;
  }
  // Keep digest jobs bounded on small TVs when a backup contains many titles.
  async function batches(list, action) {
    for (let i=0; i<list.length; i+=64) await Promise.all(list.slice(i,i+64).map(action));
  }
  async function readChoices(files, owner) {
    verify(Array.isArray(files) && files.length <= 64 && typeof owner === 'string' && /^[a-f0-9]{64}$/.test(owner));
    const account = await digest('Simply TV Library\n' + owner);
    const latest = new Map(), writers = new Set(), tomorrow = Date.now()+86400000;
    let total = 0;
    for (const file of files) {
      verify(record(file) && file.format === 1 && file.account === account &&
        typeof file.writer === 'string' && /^[a-f0-9]{32}$/.test(file.writer) && !writers.has(file.writer) &&
        Array.isArray(file.choices) && file.choices.length <= 6000);
      const size = sizeOf(file), writer = file.writer, seen = new Set();
      total += size;
      verify(size <= 1048576 && total <= 4194304);
      writers.add(writer);
      await batches(file.choices, async row => {
        verify(Array.isArray(row) && (row.length === 2 || row.length === 3));
        const [id, at, data] = row;
        verify(typeof id === 'string' && /^[WL][A-Za-z0-9_-]{43}$/.test(id) && !seen.has(id) &&
          Number.isSafeInteger(at) && at > 0 && at <= tomorrow);
        seen.add(id);
        const item = {id, at, writer};
        if (row.length === 3) {
          verify(record(data) && portable(data.o,data.id) && label(data.t,240));
          const source = own(data, 'source') ? data.source : '';
          verify(typeof source === 'string' && (data.o === 0 ? /^[A-Za-z0-9_-]{43}$/.test(source) : source === ''));
          verify(id.slice(1) === await choiceHash(data.o, source, data.id));
          item.tag = source;
          item.title = unpack(data);
        }
        const old = latest.get(id);
        if (!old || at > old.at || (at === old.at &&
          (!!item.title !== !!old.title ? !item.title : writer > old.writer))) latest.set(id, item);
      });
    }
    return latest;
  }
  async function library(files, owner, current) {
    const p = settings(current);
    if (Array.isArray(files) && !files.length) return p;
    const latest = await readChoices(files, owner);
    const hashes = new Map(), servers = new Map();
    await batches(unique(p.saved.concat(p.liked)), async key => {
      const match = /^([0125]):([^:]*):([^:]+)$/.exec(key);
      if (!match || !portable(Number(match[1]), match[3]) || (match[1] === '0') !== !!match[2]) return;
      const server = match[2];
      if (server && !servers.has(server)) servers.set(server, serverTag(server));
      hashes.set(key, await choiceHash(match[1], server ? await servers.get(server) : '', match[3]));
    });
    const prior = new Map((Array.isArray(p.libraryTitles) ? p.libraryTitles : []).map(t => [t.key, t]));
    const kept = new Map();
    const additions = Array.from(latest.values()).filter(event => event.title)
      .sort((a,b) => a.at-b.at || (a.id < b.id ? -1 : 1));
    p.pendingPlex = [];
    for (const field of ['saved','liked']) {
      const prefix = field === 'saved' ? 'W' : 'L';
      const before = new Map(p[field].map(key => [prefix+hashes.get(key), key]));
      const list = p[field].filter(key => !latest.has(prefix+hashes.get(key)));
      let position = list.length;
      for (const event of additions) {
        if (event.id[0] !== prefix) continue;
        const old = before.get(event.id);
        if (event.tag && !old) {
          p.pendingPlex.push({field, position, tag:event.tag, title:event.title});
        } else {
          const key = old || event.title.key;
          list.push(key);
          kept.set(key, old && prior.get(old) || Object.assign({}, event.title,
            {key, server:event.tag ? key.split(':')[1] : ''}));
        }
        position++;
      }
      p[field] = list;
      for (const key of list) if (!kept.has(key) && prior.has(key)) kept.set(key,prior.get(key));
    }
    p.libraryTitles = Array.from(kept.values());
    return p;
  }
  // A rating key is only meaningful on its original Plex server. Wait for a
  // matching signed-in library before constructing local keys for those entries.
  async function bindPlex(current, media) {
    const item = media.find(t => t.server);
    if (!item || !Array.isArray(current.pendingPlex) || !current.pendingPlex.length) return current;
    const server = item.server, tag = await serverTag(server);
    if (!current.pendingPlex.some(entry => entry.tag === tag)) return current;
    const p = settings(current);
    const known = new Map((p.libraryTitles || []).map(t => [t.key, t]));
    const waiting = [], skipped = {saved:0, liked:0};
    for (const entry of p.pendingPlex) {
      const {field, position, title} = entry;
      if (field !== 'saved' && field !== 'liked') continue;
      if (entry.tag !== tag) {
        waiting.push(entry);
        skipped[field]++;
        continue;
      }
      const key = '0:'+server+':'+title.id;
      if (!p[field].includes(key)) p[field].splice(Math.max(0, position-skipped[field]), 0, key);
      if (!known.has(key)) known.set(key, Object.assign({}, title, {key, server}));
    }
    p.pendingPlex = waiting;
    p.libraryTitles = Array.from(known.values());
    return p;
  }
  function titles(p, media) {
    const known = new Map(media.map(t => [t.key, t]));
    const servers = new Set(media.map(t => t.server).filter(Boolean));
    const active = new Set(p.saved.concat(p.liked));
    if (Array.isArray(p.libraryTitles)) for (const t of p.libraryTitles) {
      if (active.has(t.key) && !known.has(t.key) && (!t.server || servers.has(t.server))) known.set(t.key,t);
    }
    return Array.from(known.values());
  }

  root.TVLayout = {load, save, decode, encode, apps, reorder, rows, library, bindPlex, titles};
})(typeof window !== 'undefined' ? window : globalThis);
