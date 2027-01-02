// Search follows Finder, TvKeys, SearchRows and Screen.search in the Android app.
(function () {
  'use strict';
  const letters = ['qwertyuiop','asdfghjkl,','^zxcvbnm.<'];
  const numbers = ['1234567890','@#$%&-+()/','^!?*\':;=.<'];
  const more = ['1234567890','~£€¥_<>[]\\','^|{}€"%@.<'];
  const actions = ['?123','left','right','space','-','_','search'];
  const edge = [0,1,2,3,6,7,8,10];
  const symbols = {left:'e314',right:'e315',delete:'e14a',space:'e256',shift:'e5f2',search:'ef7a'};
  const groups = ['Plex','YouTube','YouTube channels','Prime Video','Netflix','BBC iPlayer','ITVX',
    'Channel 4','5','Live TV','Spotify','Apps'];
  const count = r => r === 3 ? 7 : 10;
  const start = (r,c) => r === 3 ? edge[c] : c;
  const span = (r,c) => start(r,c+1)-start(r,c);
  const names = new WeakMap();
  function family(t) {
    let item = names.get(t);
    if (!item || item.original !== t.name) {
      item = {original:t.name,lower:t.name.trim().toLowerCase()};
      names.set(t,item);
    }
    return item.lower;
  }
  const clean = value => value.replace(/[\x00-\x1f\x7f\s]+/g,' ').trim().slice(0,96).replace(/[\ud800-\udbff]$/,'');
  let keys, keyboard, category, remote, waiting, queued, run = 0, hold;
  let firstKey, previewRow, list, resultStart, currentTerm, panel, message, fieldText, apps, enabled;
  function catalog() {
    apps = TVLayout.apps(prefs,all).apps;
    enabled = new Set(apps.map(t => t.key));
  }

  function reset() {
    clearTimeout(queued);
    cancelHold();
    run++;
    keyboard = waiting = false;
    query = category = currentTerm = '';
    panel = list = message = fieldText = apps = enabled = null;
    keys = {r:0,c:0,anchor:0,cursor:0,symbols:false,shift:false};
    remote = [];
  }
  function label(r,c) {
    if (r === 3) return c === 0 && keys.symbols ? 'ABC' : actions[c];
    if (r === 2 && c === 0) return keys.symbols ? keys.shift ? '1/2' : '2/2' : 'shift';
    if (r === 2 && c === 9) return 'delete';
    const ch = (keys.symbols ? keys.shift ? more : numbers : letters)[r][c];
    return !keys.symbols && keys.shift ? ch.toUpperCase() : ch;
  }
  function display(r,c = 0) {
    if (keyboard && panel && panel.isConnected && rows[firstKey] && panel.contains(rows[firstKey].section)) {
      updateKeyboard();
    } else render();
    if (r === 'keys') select(firstKey+keys.r,keys.c);
    else if (r === 'results') select(rows[resultStart] ? resultStart : 0,c);
    else select(r,c);
  }
  function openKeyboard() {
    keyboard = true;
    category = '';
    display('keys');
  }
  function remember() {
    const term = clean(query);
    if (!term || prefs.hidePersonal) return;
    prefs.queries = [term].concat((prefs.queries || []).filter(v => v.toLowerCase() !== term.toLowerCase())).slice(0,7);
    save();
  }
  function jump() {
    const command = query.toLowerCase().replace(/[’']/g,'').replace(/[?.!]$/,'')
      .replace(/^what is /,'whats ').replace(/^show me /,'');
    const target = /^(whats new|new|recently added) on plex$/.test(command) ? 'Recently added' :
      /^(whats new|new) on youtube$/.test(command) ? 'YouTube' :
      /^continue watching( on plex)?$/.test(command) ? 'Continue watching' :
      /^(open )?my apps$/.test(command) ? 'Your apps' : '';
    if (!target) return false;
    const pageName = target === 'Your apps' ? 'Apps' : 'For you';
    if (!prefs.tabs.includes(pageName)) return false;
    if (pageName !== 'Apps' && !shelfList(false).some(s => s.name === target && s.items.length)) return false;
    if (pageName !== 'Apps' && prefs.compactHidden.includes(target)) {
      reset();
      category = target;
      display('results');
    } else {
      showTab(tabs.indexOf(pageName));
      select(Math.max(0,rows.findIndex(r => r.name === target)));
    }
    return true;
  }
  function lookup(submitted) {
    clearTimeout(queued);
    const term = clean(query), request = ++run;
    if (term !== currentTerm) remote = [];
    currentTerm = term;
    if (!enabled) catalog();
    const plex = enabled.has('plex') && Plex.linked();
    // Only an explicit submit with the guide preference enabled can send a
    // search phrase to the public TV listing service.
    const guide = submitted && prefs.searchGuide === true;
    waiting = term.length >= 2 && (plex || guide);
    if (!waiting) return;
    queued = setTimeout(async () => {
      let found;
      if (request !== run || clean(query) !== term) return;
      try { found = await Plex.search(term,{plex,guide:guide && prefs.searchGuide === true,apps:Array.from(enabled)}); }
      catch (_) { found = []; }
      if (request !== run || clean(query) !== term) return;
      remote = found;
      waiting = false;
      if (!screenEl.classList.contains('search') || menu || !flow.hidden || hold) return;
      const [r,c] = position();
      const key = rows[r] && rows[r].items[c].key;
      const name = rows[r] && rows[r].name;
      if (keyboard && r >= firstKey) return display('keys');
      if (keyboard && r === previewRow && r >= 0) {
        updateKeyboard();
        if (previewRow < 0) return select(firstKey+keys.r,keys.c);
        const index = rows[previewRow].items.findIndex(item => item.key === key);
        return select(previewRow,index < 0 ? c : index);
      }
      if (r < resultStart) return display(submitted && r === 0 ? 'results' : r,c);
      render();
      const i = rows.findIndex(entry => entry.name === name);
      select(i >= 0 ? i : 0,i >= 0 ? Math.max(0,rows[i].items.findIndex(item => item.key === key)) : 0);
    },submitted ? 0 : 390);
  }
  function submit(value) {
    query = clean(value);
    keys.cursor = query.length;
    keys.shift = false;
    if (!query) return openKeyboard();
    if (jump()) return;
    remember();
    keyboard = false;
    category = '';
    lookup(true);
    display('results');
  }
  function type(text) {
    const before = query.slice(0,keys.cursor), after = query.slice(keys.cursor);
    if (text === 'delete') {
      const chars = Array.from(before);
      chars.pop();
      keys.cursor = chars.join('').length;
      query = chars.join('') + after;
    } else if (query.length + text.length <= 96 &&
      !(text === ' ' && (!before || before.endsWith(' ') || after.startsWith(' ')))) {
      query = before + text + after;
      keys.cursor += text.length;
    }
    category = '';
    keyboard = true;
    lookup(false);
    display('keys');
  }
  function press(r,c,longPress) {
    keys.r = r;
    keys.c = c;
    const key = label(r,c);
    if (longPress && r === 0 && !keys.symbols) return type(numbers[0][c]);
    if (r === 2 && c === 0) keys.shift = !keys.shift;
    else if (key === 'delete') {
      if (!longPress) return type('delete');
      query = '';
      keys.cursor = 0;
      keys.shift = false;
      lookup(false);
    } else if (key === 'search') return submit(query);
    else if (r === 3 && c === 0) { keys.symbols = !keys.symbols; keys.shift = false; }
    else if (key === 'left') {
      const chars = Array.from(query.slice(0,keys.cursor));
      if (chars.length) keys.cursor -= chars[chars.length-1].length;
    } else if (key === 'right') {
      if (keys.cursor < query.length) keys.cursor += Array.from(query.slice(keys.cursor))[0].length;
    } else {
      if (r !== 3 && !keys.symbols) keys.shift = false;
      return type(key === 'space' ? ' ' : key);
    }
    display('keys');
  }
  function group(t) {
    if (t.ids) return 'Apps';
    if (t.app === 'plex') return 'Plex';
    if (t.app === 'youtube') return t.origin === 5 ? 'YouTube channels' : 'YouTube';
    if (t.app === 'spotify') return 'Spotify';
    const station = (t.provider || t.source || '').toLowerCase();
    if (/^bbc/.test(station)) return 'BBC iPlayer';
    if (/^itv/.test(station)) return 'ITVX';
    if (/^(channel 4|more4|e4|film4|4seven)$/.test(station)) return 'Channel 4';
    if (/^(channel 5|5|5usa|5star|5action)$/.test(station)) return '5';
    return t.app === 'prime' ? 'Prime Video' : t.app === 'netflix' ? 'Netflix' : 'Live TV';
  }
  function collect(sources,limit,allowed) {
    const seen = new Set();
    const found = [];
    for (const items of sources) for (const t of items) {
      if (!t || !t.name || seen.has(t.key) || !allowed(t)) continue;
      seen.add(t.key);
      found.push(t);
      if (found.length >= limit) return found;
    }
    return found;
  }
  // Match once per item, preserving the Fire order of groups and exact,
  // prefix, substring and provider-only matches within each group.
  function matches(q,allowed) {
    const seen = new Set(), buckets = new Map();
    for (const source of [apps,media,remote]) for (const t of source) {
      if (!t || !t.name || seen.has(t.key) || !allowed(t)) continue;
      const name = family(t), pos = name.indexOf(q);
      if (pos < 0 && source !== remote) continue;
      seen.add(t.key);
      const type = group(t);
      if (!buckets.has(type)) buckets.set(type,[[],[],[],[]]);
      const rank = pos < 0 ? 3 : pos > 0 ? 2 : name === q ? 0 : 1;
      const bucket = buckets.get(type)[rank];
      if (!keyboard || bucket.length < 5) bucket.push(t);
    }
    const hits = [];
    let remaining = keyboard ? 5 : Infinity;
    for (const name of groups) if (buckets.has(name)) {
      const items = [].concat(...buckets.get(name)).slice(0,remaining);
      hits.push({name,items});
      remaining -= items.length;
      if (!remaining) break;
    }
    return hits;
  }
  function results() {
    const q = clean(query).toLowerCase();
    const allowed = t => !t.app || enabled.has(t.app);
    if (q) return matches(q,allowed);
    const s = Plex.rows(), shelves = [];
    const suggestions = limit => collect([s.watching,s.movies,s.shows,videos,s.guide,media],limit,
      t => t.origin !== 5 && allowed(t));
    if (keyboard) return [{name:'Suggestions for you',items:suggestions(5)}];
    const add = (name,items,style) => {
      const visible = items.filter(allowed);
      if (visible.length) shelves.push({name,items:visible,style});
    };
    if (category) {
      const shelf = shelfList(false).find(r => r.name === category);
      if (shelf && shelf.items.length) {
        add(category,shelf.items);
        return shelves;
      }
    }
    const genres = new Map();
    const films = collect([s.rated,s.movies,s.shows,s.recent,s.guide,media],200,allowed);
    for (const item of films) for (const name of (item.genre || '').split(', ')) {
      if (!name.trim()) continue;
      if (!genres.has(name)) genres.set(name,[]);
      genres.get(name).push(item);
    }
    if (category && genres.has(category)) {
      add(category,genres.get(category));
      return shelves;
    }
    category = '';
    const used = new Set(), covers = [];
    for (const [name,items] of Array.from(genres).sort((a,b) => b[1].length-a[1].length)) {
      const cover = items.find(t => !used.has(t.art || t.key)) || items[0];
      if (used.has(cover.art || cover.key) && items.length < 2) continue;
      used.add(cover.art || cover.key);
      covers.push(Object.assign({},cover,{genre:name}));
      if (covers.length === 14) break;
    }
    add('Explore by genre',covers,'genres');
    const suggested = suggestions(12);
    add('Suggestions for you',suggested);
    add('On YouTube',videos.slice(0,18));
    add('On TV today',s.guide.slice(0,18),'small');
    const usedNames = new Set(suggested.map(family));
    add('Recently added',s.recent.filter(t => !usedNames.has(family(t))).slice(0,32));
    return shelves;
  }
  function drawField() {
    row('',query && !keyboard ? ['field','clear'] : ['field'],(parent,part) => {
      if (part === 'clear') {
        const clear = button(parent,'Clear search',() => { reset(); display(0); });
        clear.className = 'find-clear';
        clear.textContent = '×';
        return;
      }
      const field = button(parent,'Search titles and apps',openKeyboard);
      field.textContent = '';
      field.className = 'find-box';
      glyph(field,'ef7a');
      fieldText = el(field,'span','find-text');
      updateField();
      if (waiting && !keyboard) el(field,'i','find-busy');
    },'find-field');
  }
  function updateField() {
    const track = fieldText;
    track.textContent = '';
    if (!query) el(track,'span','find-hint','Search movies, shows, apps and videos');
    else el(track,'span','',query.slice(0,keys.cursor));
    const caret = keyboard ? el(track,'i','find-cursor') : null;
    if (query && keys.cursor < query.length) el(track,'span','',query.slice(keys.cursor));
    // Ordinary terms fit in the 1412px text area. Only a long term needs a
    // measurement, after the rest of the current draw has reached the DOM.
    if (query.length > 35 || track.scrolled) requestAnimationFrame(() => {
      if (track !== fieldText || !track.isConnected || (caret && !caret.isConnected)) return;
      const end = caret ? caret.offsetLeft : track.scrollWidth;
      track.scrollLeft = Math.max(0,end-track.clientWidth+12);
      track.scrolled = query.length > 35;
    });
  }
  function drawHit(parent,t) {
    if (t.ids) tile(parent,t);
    else card(parent,t);
    const b = parent.lastElementChild;
    const open = b.onclick;
    b.onclick = () => { remember(); open(); };
  }
  function drawGenre(parent,t) {
    card(parent,t,true);
    parent.lastElementChild.onclick = () => { category = t.genre; display('results'); };
  }
  function preview(shelves) {
    const hits = shelves.reduce((a,g) => a.concat(g.items),[]);
    const old = previewRow >= 0 && rows[previewRow];
    if (old && old.items.length === hits.length && hits.every((item,i) => item === old.items[i])) return;
    if (old) {
      if (typeof cardObserver !== 'undefined' && cardObserver) {
        old.buttons.forEach(b => cardObserver.unobserve(b));
      }
      old.section.remove();
      rows.splice(previewRow,1);
    }
    if (message) { message.remove(); message = null; }
    previewRow = hits.length ? 1 : -1;
    if (hits.length) {
      row('',hits,drawHit,'find-preview');
      const entry = rows.pop();
      rows.splice(previewRow,0,entry);
      if (panel) panel.parentElement.insertBefore(entry.section,panel);
    } else message = el(rails,'div','find-message',waiting ? 'Searching…' :
      query ? 'No matches on this TV' : 'Enter a title, an app or a channel');
    firstKey = hits.length ? 2 : 1;
  }
  function keyLabel(b,key,r,c) {
    b.setAttribute('aria-label',key === 'search' ? 'Search' : key);
    b.className = '';
    b.textContent = key;
    if (key.length > 1) b.classList.add('find-action');
    if (key === 'search') b.classList.add('find-submit');
    if (Object.prototype.hasOwnProperty.call(symbols,key)) {
      b.textContent = '';
      glyph(b,symbols[key]);
      if (key === 'shift' && keys.shift) b.classList.add('find-shift');
    } else if (key.length > 1) b.classList.add('find-mode');
    if (r === 0 && !keys.symbols) el(b,'small','',numbers[0][c]);
  }
  function updateKeyboard() {
    if (panel.term !== query || panel.cursor !== keys.cursor) updateField();
    if (panel.term !== query || panel.remote !== remote || panel.waiting !== waiting) preview(results());
    if (panel.shift !== keys.shift || panel.symbols !== keys.symbols) {
      for (let r=0;r<4;r++) {
        const entry = rows[firstKey+r];
        entry.buttons.forEach((b,c) => {
          const key = label(r,c);
          if (entry.items[c].key === key && key !== 'shift') return;
          entry.items[c].key = key;
          keyLabel(b,key,r,c);
        });
      }
    }
    rememberKeyboard();
  }
  function rememberKeyboard() {
    Object.assign(panel,{term:query,cursor:keys.cursor,remote,waiting,shift:keys.shift,symbols:keys.symbols});
  }
  function drawKeyboard(shelves) {
    previewRow = -1;
    preview(shelves);
    panel = el(rails,'div','find-keyboard');
    rememberKeyboard();
    firstKey = rows.length;
    for (let r=0;r<4;r++) {
      const labels = Array.from({length:count(r)},(_,c) => ({key:label(r,c),c}));
      row('',labels,(parent,{key,c}) => {
        const b = button(parent,key === 'search' ? 'Search' : key,() => press(r,c,false));
        b.style.width = (span(r,c)*153.9-15)+'px';
        keyLabel(b,key,r,c);
        b.addEventListener('focus',() => {
          keys.r = r;
          keys.c = c;
          if (keys.anchor < start(r,c) || keys.anchor >= start(r,c+1)) keys.anchor = start(r,c);
        });
      },'find-keys');
      panel.appendChild(rows[rows.length-1].section);
    }
  }
  function draw() {
    // The app-level Back action can clear query while a request is pending.
    if (!keys || (!query && currentTerm)) reset();
    panel = list = message = null;
    catalog();
    drawField();
    const shelves = results();
    if (keyboard) return drawKeyboard(shelves);
    const history = !query && !category && !prefs.hidePersonal && Array.isArray(prefs.queries) ?
      prefs.queries.filter(v => typeof v === 'string').slice(0,5) : [];
    row('',history,(parent,term) => {
      const b = button(parent,term,() => submit(term));
      b.textContent = '';
      glyph(b,'e8b3');
      el(b,'span','',term);
    },'find-history');
    resultStart = rows.length;
    if (!shelves.length) {
      el(rails,'div','find-empty',waiting ? 'Searching…' : query ? 'No matches on this TV' : 'Find something to watch');
      if (!waiting) el(rails,'div','find-tip','Select the search field to type');
      return;
    }
    const clip = el(rails,'div','find-clip');
    if (history.length) clip.classList.add('find-recent');
    list = el(clip,'div','find-list');
    for (const shelf of shelves) {
      const kind = shelf.style || (shelf.name === 'YouTube channels' ? 'small' : 'wide');
      row(shelf.name,shelf.items,kind === 'genres' ? drawGenre : drawHit,'find-results find-'+kind);
      const entry = rows[rows.length-1];
      entry.columns = kind === 'genres' || kind === 'small' ? 5 : shelf.name === 'Apps' ? Fire.columns(prefs.size) : 4;
      if (query && shelf.name !== 'Apps') {
        entry.caption = el(entry.section,'div','find-caption');
        if (shelf.name === 'Plex') entry.section.firstChild.className = 'find-plex';
        if (shelf.name.startsWith('YouTube')) entry.section.firstChild.className = 'find-tube';
      }
      list.appendChild(entry.section);
    }
    if (category) el(list,'div','find-info');
  }
  function reveal() {
    if (keyboard || !list || !list.isConnected) return;
    const [r,c] = position(), entry = r >= resultStart ? rows[r] : null;
    const previous = list.active;
    if (!entry && !previous) return;
    // Read layout for the focused row only, before changing any transforms
    // or caption text. Every card has a fixed size on the 1920px TV surface.
    const first = entry ? Fire.windowStart(c,entry.items.length,entry.columns) : 0;
    let x = 0, y = 0;
    if (entry) {
      if (first && first !== entry.first) {
        const target = entry.buttons[first] || (typeof ensureButton === 'function' && ensureButton(entry,first));
        x = target ? target.offsetLeft : 0;
      }
      if (entry.y === undefined) {
        const box = entry.section;
        entry.y = box.offsetTop + box.offsetHeight > list.parentElement.clientHeight - 54 ? box.offsetTop : 0;
      }
      y = entry.y;
    }
    if (previous && previous !== entry) {
      previous.track.style.transform = '';
      previous.first = 0;
      if (previous.caption) previous.caption.textContent = '';
    }
    if (entry) {
      if (first !== entry.first) {
        entry.track.style.transform = first ? 'translateX('+(-x)+'px)' : '';
        entry.first = first;
      }
      if (entry.caption) entry.caption.textContent = [entry.items[c].name,entry.items[c].year].filter(Boolean).join('   •   ');
      if (category) {
        const item = entry.items[c], info = list.querySelector('.find-info');
        info.textContent = '';
        el(info,'strong','',item.name);
        el(info,'div','',item.sub || item.genre || item.source);
        el(info,'p','',item.summary || item.line || '');
      }
    }
    if (previous !== entry) list.style.transform = y ? 'translateY('+(-y)+'px)' : '';
    list.active = entry;
  }
  function canReuse() {
    return !query && !category && !keyboard && !waiting && !hold &&
      !!rows[0] && rows[0].section.classList.contains('find-field');
  }
  function resume() {
    resultStart = rows.findIndex(entry => entry.section.classList.contains('find-results'));
    list = resultStart >= 0 ? rows[resultStart].section.parentElement : null;
    if (!list) resultStart = rows.length;
    else if (list.active) {
      list.active.track.style.transform = '';
      list.active.first = 0;
      list.active = null;
      list.style.transform = '';
    }
  }
  function backFromCategory() {
    const previous = category;
    category = '';
    render();
    const i = rows.findIndex(entry => entry.name === 'Explore by genre');
    if (i < 0) return select(0);
    select(i,Math.max(0,rows[i].items.findIndex(t => t.genre === previous)));
  }
  function cancelHold() {
    if (hold) clearTimeout(hold.timer);
    hold = null;
  }
  function key(name,event) {
    const code = event.keyCode, [r,c] = position();
    if (event.ctrlKey || event.metaKey || event.altKey) return false;
    if (name && name.length === 1 && !/[\x00-\x1f\x7f]/.test(name)) {
      event.preventDefault();
      type(name);
      return true;
    }
    if (r < 0) return false;
    if (keyboard && (code === 8 || code === 412 || code === 417)) {
      event.preventDefault();
      type(code === 417 ? ' ' : 'delete');
      return true;
    }
    if (code === 27 || code === 461 || code === 8) {
      event.preventDefault();
      if (event.repeat) return true;
      play('back');
      cancelHold();
      if (category) backFromCategory();
      else if (keyboard) { keyboard = false; display(0); }
      else select(r === 0 && c === 0 ? -1 : 0);
      return true;
    }
    if (!keyboard) {
      if (category && r === resultStart && code === 38) {
        event.preventDefault();
        backFromCategory();
        return true;
      }
      return false;
    }
    if (code === 13 && r >= firstKey) {
      event.preventDefault();
      if (hold || event.repeat) return true;
      play('select');
      const i = r-firstKey;
      if (i === 0 && !keys.symbols || i === 2 && c === 9) {
        hold = {i,c,timer:setTimeout(() => {
          cancelHold();
          if (keyboard && screenEl.classList.contains('search') && !menu && flow.hidden &&
            keys.r === i && keys.c === c) press(i,c,true);
        },500)};
      } else press(i,c,false);
      return true;
    }
    if (code < 37 || code > 40) return false;
    event.preventDefault();
    play('move');
    cancelHold();
    const dir = code === 37 || code === 38 ? -1 : 1;
    const horizontal = code === 37 || code === 39;
    if (r === previewRow) {
      if (horizontal) select(r,Math.max(0,c+dir));
      else if (dir < 0) { keyboard = false; display(0); }
      else select(firstKey+keys.r,keys.c);
    } else if (r >= firstKey) {
      const i = r-firstKey;
      if (horizontal) {
        const col = (c+dir+count(i))%count(i);
        keys.anchor = start(i,col)+(dir < 0 ? span(i,col)-1 : 0);
        select(r,col);
      } else if (i === 0 && dir < 0) {
        if (previewRow >= 0) select(previewRow,Math.floor(c/2));
        else { keyboard = false; display(0); }
      } else {
        const next = Math.min(3,i+dir);
        let col = 0;
        while (col+1 < count(next) && keys.anchor >= start(next,col+1)) col++;
        select(firstKey+next,col);
      }
    }
    return true;
  }
  document.addEventListener('keyup',event => {
    if (event.keyCode !== 13 || !hold) return;
    const {i,c} = hold;
    cancelHold();
    if (keyboard && screenEl.classList.contains('search') && !menu && flow.hidden &&
      keys.r === i && keys.c === c) press(i,c,false);
  });
  window.addEventListener('blur',cancelHold);
  document.addEventListener('visibilitychange',cancelHold);
  window.search = draw;
  window.searchKey = key;
  window.searchReveal = reveal;
  window.searchReset = reset;
  window.searchCanReuse = canReuse;
  window.searchResume = resume;
})();
