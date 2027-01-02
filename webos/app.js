'use strict';
const byId=id=>document.getElementById(id);
const nav=byId('nav'),panel=byId('panel'),screenEl=byId('screen');
let rails=byId('rails');
// Only reuse untouched top-level tabs for the current profile and data set.
const tabViews=new Map();
let cacheable=false;
function invalidateViews() {
  tabViews.clear();
  cacheable=false;
}
const tabs=Fire.tabs.slice(1,7);
const walls=[2,6,3,7,1,4,5,0].map(i=>Fire.files[i]);
const catalogue = Store.lineup([
  ['plex','Plex','cdp-30','com.plexapp.plex','plex'],
  ['youtube','YouTube','youtube.leanback.v4','youtube.leanback.v3'],
  ['netflix','Netflix','netflix'],
  ['disney','Disney+','com.disney.disneyplus-prod','disneyplus'],
  ['prime','Prime Video','amazon','amazon.global'],
  ['live','Live TV','com.webos.app.livetv'],
  ['spotify','Spotify','spotify-beehive','spotify'],
  ['bbc','BBC iPlayer','bbc.iplayer.3.0','bbciplayer','bbciplayer2','com.bbc.iplayer'],
  ['channel4','Channel 4','com.fvp.ch4','com.channel4.ondemand','all4','channel4'],
  ['channel5','Channel 5','demand5','my5'],
  ['tubi','Tubi','com.tubitv.ott.tubi','tubi','com.tubitv'],
  ['crunchyroll','Crunchyroll','crunchyroll'],
  ['appletv','Apple TV','com.apple.appletv'],
  ['itvx','ITVX','com.fvp.itv','itv','itvhub'],
  ['now','NOW','nowtv','com.nowtv'],
  ['twitch','Twitch','tv.twitch.tv.starshot.lg','tv.twitch.tv.starshot','twitch'],
  ['paramount','Paramount+','com.cbs-all-access.webapp.prod','com.cbs.ca','com.viacomcbs.paramountplus'],
  ['browser','Web browser','com.webos.app.browser'],
  ['store','Appstore','com.webos.app.discovery','com.webos.app.lgstore']
],window.tvInventory);
const inputs = [1,2,3].map(n => ({key:'hdmi'+n,name:'HDMI '+n,ids:['com.webos.app.hdmi'+n]}));
const all = catalogue.concat(inputs);
let viewer,owner='',prefs,page=1,ready=false,rows=[],detail=null,menu='',lastFocus;
let media=[],features=[],hero=0,query='',exitUntil=0,launching=false,toastTimer;
let returnPosition=[0,0], generation=0, videos=[], channels=[], refreshPending=false;
let spotlightTimer=0;
let moving=null, selectedColumn=0;
let youtubeRelinkNeeded=false,plexChecked=false;
const sounds={};
function play(name) {
  if(!prefs.navSound) return;
  try {
    const audio=sounds[name]||(sounds[name]=new Audio('sounds/'+name+'.wav'));
    audio.currentTime=0;audio.play().catch(()=>{});
  } catch(_) {}
}
function notify(text) {
  clearTimeout(toastTimer);
  byId('toast').textContent = text;
  byId('toast').hidden = false;
  toastTimer = setTimeout(() => byId('toast').hidden = true, 3200);
}
function save() {
  invalidateViews();
  sharePanel();
  if(!TVLayout.save(owner,prefs)) notify('Unable to save your settings on this TV.');
}
function fit() {
  byId('screen').style.transform = 'scale('+Math.min(innerWidth/1920,innerHeight/1080)+')';
}
function clock() {
  const now = new Date(), h = now.getHours(), m = String(now.getMinutes()).padStart(2,'0');
  const t = (prefs.twelve ? h%12 || 12 : String(h).padStart(2,'0')) + ':' + m;
  const period = prefs.twelve ? (h<12?' AM':' PM') : '';

  for(const node of [byId('mini'),byId('quickTime')]) {
    if(node && node.textContent!==t+period) node.textContent=t+period;
  }
}
function wallpaper() {
  if (!walls[prefs.wall]) prefs.wall=7;
  byId('wall').style.backgroundImage = 'url("wallpapers/'+walls[prefs.wall]+'.jpg"),linear-gradient(125deg,#09132b,#125479)';
}

// The public LG API checks individual IDs. A failed check isn't proof of absence.
function request(method, parameters) {
  return new Promise(resolve => {
    const timer = setTimeout(() => resolve({}), 2500);
    function done(result) { clearTimeout(timer); resolve(result || {}); }
    try {
      window.webOS.service.request('luna://com.webos.applicationManager',
        {method,parameters,onSuccess:done,onFailure:done});
    } catch (_) {done({});}
  });
}
function detect(item) {return Store.detect(item);}
async function launch(item,title) {
  if (launching) return;
  if(!item.id) {if(item.key==='store') Store.unavailable();return;}
  TVRemote.launching(item);
  Store.rememberLaunch(item);
  launching = true;
  const currentOwner=owner;
  const result=await request('launch',{id:item.id,params:Plex.params(title)});
  if(currentOwner!==owner) {launching=false;return;}
  if(result.returnValue && all.includes(item)) {
    prefs.recentKeys=[item.key].concat((prefs.recentKeys||[]).filter(id=>id!==item.key)).slice(0,64);
    if(title && !prefs.forgetVideos && title.app==='youtube') prefs.videoHistory=[title].concat((prefs.videoHistory||[]).filter(v=>v.key!==title.key)).slice(0,30);
    save();
  }
  launching = false;
  if (!result.returnValue && !document.hidden) {
    if(item.key==='store' && result.errorCode!==-102) return Store.unavailable();
    notify(result.errorCode === -102 ? item.name+' is locked on your TV.' :
      'Couldn’t open '+item.name+'. Check it in LG Home.');
  }
}
function button(parent,name,run) {
  const b = document.createElement('button');
  b.setAttribute('aria-label',name);
  b.textContent = name;
  b.onclick = run;
  b.onmousemove = () => {if (b!==document.activeElement && !nav.contains(b)) focusOn(b);};
  parent.appendChild(b);
  return b;
}
function focusOn(b) {
  if(!b || (!flow.hidden && !flow.contains(b)) || (byId('veil').hidden === panel.contains(b))) return;
  b.focus({preventScroll:true});
  lastFocus = b;
}

const icon='<svg viewBox="0 0 30 25" fill="none" stroke="white" stroke-width="2.5"><rect x="2" y="2" width="26" height="18" rx="2"/><path d="M10 23h10"/><path fill="white" stroke="none" d="M12 6v10l8-5z"/></svg>';
function appFace(b,item) {
  const skin=item.key.startsWith('hdmi')?'hdmi':item.key;
  b.classList.add(skin);
  b.dataset.key=item.key;
  b.textContent='';
  const face=document.createElement('div');
  face.className='face';
  b.appendChild(face);
  if(!item.icon && (skin==='live'||skin==='hdmi')) {
    face.innerHTML=icon;
    face.appendChild(document.createTextNode(item.name));
  } else Store.title(face,item);
}

function tile(parent,item) {
  const b=button(parent,item.name,()=>launch(item));b.className='tile';appFace(b,item);
  b.oncontextmenu=e=>{e.preventDefault();focusOn(b);itemMenu();};
}
function avatar(b,user) {
  b.textContent='';b.style.backgroundImage='';
  b.classList.toggle('person',!!user);
  if(!user) el(b,'i');
  else {
    b.textContent=(user.name||'G').slice(0,1).toUpperCase();
    const photo=Plex.photo(user.photo);
    if(photo) {const img=el(b,'img');img.alt='';img.onerror=()=>img.remove();img.src=photo;}
  }
}
function setViewer(account) {
  resetQuickPanel();
  youtubeRelinkNeeded=false;
  plexChecked=false;
  invalidateViews();
  if(typeof clearArt==='function') clearArt(byId('art'));
  if(typeof searchReset==="function") searchReset();
  ++generation;viewer=account;owner=viewer?viewer.id:'';
  prefs=TVLayout.load(owner);Plex.viewer(owner);
  if(prefs.guide===undefined) prefs.guide=true;
  if(prefs.services===undefined) prefs.services=true;
  media=[];features=[];videos=[];channels=[];hero=0;detail=null;moving=null;refreshPending=false;
  avatar(byId('settings'),viewer);applyPrefs();
}
function applyPrefs() {
  if(prefs.simple && spotlightTimer) {
    clearInterval(spotlightTimer);spotlightTimer=0;
    ++generation;Plex.cancel();
    features=[];videos=[];channels=[];media=[];
  } else if(!prefs.simple && !spotlightTimer) {
    spotlightTimer=setInterval(()=>{
      if(!document.hidden && !menu && flow.hidden && !detail && !ambientActive && !prefs.pause && features.length>1 && document.activeElement===nav.children[page]) {
        hero=(hero+1)%features.length;spotlight(features[hero]);
      }
    },12000);
  }
  wallpaper();clock();
  byId('mini').hidden=!prefs.clock&&!prefs.simple;
  document.body.classList.toggle('still',prefs.motion);
  document.body.classList.toggle('contrast',prefs.contrast);
  document.body.dataset.theme=prefs.theme;
  tabs.forEach((name,i)=>nav.children[i].hidden=!prefs.tabs.includes(name));
  if(!prefs.tabs.includes(tabs[page])) page=tabs.indexOf(prefs.landing);
  const columns=Fire.columns(prefs.size);
  for(const [type,n] of [['home',columns],['grid',columns-2]]) {
    const w=(1674-30*(n-1))/n;
    screenEl.style.setProperty('--'+type+'W',w+'px');
    screenEl.style.setProperty('--'+type+'H',(w*9/16)+'px');
  }
}
function appList() {
  const list=TVLayout.apps(prefs,all);
  if(prefs.recentApps && prefs.recentKeys) {
    const rank=t=>prefs.recentKeys.includes(t.key)?prefs.recentKeys.indexOf(t.key):999;
    for(const items of [list.pins,list.apps]) items.sort((a,b)=>rank(a)-rank(b));
  }
  return list;
}
function gridApps() {
  const apps=appList().apps;
  return prefs.simple?apps.filter(a=>!prefs.simpleHidden.includes(a.key)):apps;
}
function goHome() {
  media=prefs.simple?[]:TVLayout.titles(prefs,Plex.items().concat(videos,channels));
  applyPrefs();showTab(tabs.indexOf(prefs.landing));
  markFirst('home-interactive');
  sharePanel();
  requestAnimationFrame(()=>requestAnimationFrame(()=>markFirst('home-painted')));
  loadMedia();
  if(window.WeatherTV) WeatherTV.viewer(prefs,save);
}
// Relative timings only, kept in this page's Performance timeline.
function markFirst(name) {
  if(performance.mark && !performance.getEntriesByName(name).length) performance.mark(name);
}
async function loadMedia(manualPlex=false) {
  if(prefs.simple && !manualPlex) {
    if(plexChecked) return;
    const current=generation;
    await Plex.restoreAccount();
    if(current!==generation || !prefs.simple || plexChecked) return;
    plexChecked=true;
    refreshNotices();
    markFirst('simple-account-ready');
    return;
  }
  const run=++generation;
  const enabled=appList().apps.map(a=>a.key);
  if(!prefs.simple && viewer && viewer.youtube && enabled.includes('youtube') && prefs.youtubePicks) {
    GoogleTV.subscriptions().then(async items=>{
      if(run!==generation) return;
      if(youtubeRelinkNeeded) {youtubeRelinkNeeded=false;refreshNotices();}
      channels=items.map(t=>Object.assign({},t,{source:'YouTube',app:'youtube',key:'5::'+t.id,origin:5,kind:'channel'}));
      if(channels.length) updateMedia();
      const results=await GoogleTV.uploads(items);
      if(run!==generation) return;
      videos=results.map(t=>Object.assign({},t,{source:'YouTube',app:'youtube',key:'1::'+t.id,origin:1,kind:'video',line:t.channel}));
      updateMedia();
    }).catch(e=>{if(run===generation && e.code==='expired') {
      youtubeRelinkNeeded=true;refreshNotices();notify('Reconnect Google in Accounts & sign-in.');
    }});
  } else {channels=[];videos=[];}
  await Plex.restore({apps:enabled,guide:!prefs.simple && prefs.guide!==false,services:!prefs.simple && prefs.services!==false},()=>{
    if(run===generation) updateMedia();
  });
  if(run!==generation) return;
  plexChecked=true;
  refreshNotices();
  markFirst('library-complete');
  if(Plex.linked() && !Plex.items().some(t=>t.server)) notify('Plex is signed in. Refresh the library in Your services.');
  if(prefs.pendingPlex && prefs.pendingPlex.length) {
    const base=prefs, restored=await TVLayout.bindPlex(base,Plex.items()).catch(()=>base);
    if(run!==generation || prefs!==base) return;
    if(restored!==base) {prefs=restored;save();WeatherTV.viewer(prefs,save);}
  }
  updateMedia();
}
function updateMedia() {
  if(prefs.simple) return;
  invalidateViews();
  media=TVLayout.titles(prefs,Plex.items().concat(videos,channels));
  if(media.length) markFirst('first-titles');
  if(Plex.rows().recent.length || Plex.rows().movies.length) markFirst('first-plex');
  if(!flow.hidden || menu || detail || moving) {refreshPending=true;return;}
  if(prefs.simple || tabs[page]==='Apps') return;
  if(!nav.contains(document.activeElement)) {
    const [r,c]=position();
    if(page===1 && r>=0 && rows[r].name==='Your apps') {
      render();select(rows.findIndex(t=>t.name==='Your apps'),c);
    } else refreshPending=true;
    return;
  }
  render();select(-1);
}
function position() {
  for(let i=0;i<rows.length;i++) {
    const col=rows[i].buttons.indexOf(document.activeElement);
    if(col>=0) return [i,col];
  }
  return [-1,0];
}
function select(r,c=0) {
  const row=rows[r];
  if(r<0 && refreshPending && !detail && flow.hidden && !menu) render();
  if(!row && prefs.simple && !rows.length) return focusOn(byId('settings'));
  focusOn(row?ensureButton(row,Math.min(c,row.items.length-1)):prefs.simple?byId('settings'):nav.children[page]);
}
// Keep a shelf's full logical length for D-pad positions and Back navigation.
// Only its visible posters and a small scrolling margin need real DOM nodes.
function populate(entry,first) {
  const {buttons,items,track,build}=entry;
  if(!build) return;
  const left=entry.posters?Math.max(0,first-2):0;
  const right=Math.min(items.length,first+(entry.columns||4)+2);
  if(entry.start<=left && entry.end>=right) return;
  if(entry.posters) {
    for(let i=entry.start;i<entry.end;i++) if(i<left || i>=right) {
      const old=buttons[i];
      if(cardObserver) cardObserver.unobserve(old);
      old.remove();delete buttons[i];
    }
  }
  const from=entry.posters?left:entry.end;
  for(let i=from;i<right;i++) {
    if(buttons[i]) continue;
    build(track,items[i]);
    const b=buttons[i]=track.lastElementChild;
    if(entry.posters) b.style.left=(427.5*i)+'px';
  }
  entry.start=left;
  entry.end=entry.posters?right:Math.max(entry.end,right);
}
function ensureButton(entry,index) {
  if(index<0 || index>=entry.items.length) return;
  if(entry.build) populate(entry,Fire.windowStart(index,entry.items.length,entry.columns||4));
  return entry.buttons[index];
}
function showNearbyShelves(index) {
  const home=screenEl.classList.contains('home');
  const first=home?Math.max(index,0):Math.max(index-2,0);
  const end=Math.min(rows.length,home && index<0?1:Math.max(0,index)+3);
  for(let i=first;i<end;i++) {
    const entry=rows[i];
    if(entry.posters && !entry.end) populate(entry,0);
  }
}
function row(name,items,build,kind='') {
  if(!items.length) return;
  const section=document.createElement('div');
  section.className='row '+kind;
  if(name) {
    const h=document.createElement('h2');
    h.textContent=name;section.appendChild(h);
  }
  const track=document.createElement('div');
  track.className='track';section.appendChild(track);
  const posters=build===card, results=kind.startsWith('find-results');
  const entry={name,section,track,items};
  if(posters||results) {
    Object.assign(entry,{build,posters,buttons:new Array(items.length),start:0,end:0});
    if(posters) track.classList.add('posterTrack');
    else {
      entry.columns=kind.includes('genres')||kind.includes('small')?5:name==='Apps'?Fire.columns(prefs.size):4;
      populate(entry,0);
    }
  } else {
    items.forEach(item=>build(track,item));
    entry.buttons=Array.from(track.children);
  }
  rails.appendChild(section);
  rows.push(entry);
}
// Keep offscreen Plex artwork out of the TV's network and decode queues.
const pendingCards=new Set();
let cardFrame=0;
function clearCardQueue() {
  if(!cardObserver) return;
  cardObserver.disconnect();
  cardObserver.takeRecords();
  if(cardFrame) cancelAnimationFrame(cardFrame);
  cardFrame=0;
  pendingCards.clear();
}
function loadVisibleCards() {
  cardFrame=0;
  // A fresh Search or Library view can intersect several rows at once.
  // Keep the top row first and leave room to paint the moving tab.
  let budget=byId('tabPill').hidden?Infinity:2;
  for(const b of pendingCards) {
    pendingCards.delete(b);
    if(!b.isConnected || !b.loadArt) continue;
    cardObserver.unobserve(b);
    b.loadArt();
    if(--budget===0) break;
  }
  if(pendingCards.size) cardFrame=requestAnimationFrame(loadVisibleCards);
}
const cardObserver=typeof IntersectionObserver==='function'?new IntersectionObserver(entries=>{
  for(const entry of entries) {
    if(entry.isIntersecting) pendingCards.add(entry.target);
    else pendingCards.delete(entry.target);
  }
  if(!cardFrame) loadVisibleCards();
},{root:byId('content'),rootMargin:'180px 260px'}):null;
function card(parent,item,genre=false) {
  const b=button(parent,genre?item.genre:item.name,()=>{
    if(genre) {query=item.genre;render();select(1);return;}
    if(!detail) returnPosition=position();
    detail=item;render();select(0);
    if(item.app==='plex') Plex.details(item).then(t=>{
      if(t && t!==item && detail===item && flow.hidden && !menu){
        const pos=position();detail=t;render();select(...pos);
      }
    }).catch(()=>{});
  });
  b.className=genre?'card genre':'card';
  b.innerHTML='<div class="poster"></div><strong></strong>';

  const label=b.lastChild;
  label.textContent=genre?item.genre:item.name;

  if(!genre && item.progress>0) el(b,'div','progress').style.width=(Math.min(1,item.progress)*100)+'%';
  if(!genre && prefs.badges && item.source) el(b,'small','badge',item.source);
  b.loadArt=()=>{
    paintArt(b.firstChild,item,false);
    if(!genre && item.logo) Plex.logo(item,()=>!b.isConnected).then(src=>{
      if(!src||!b.isConnected||b.querySelector('.titleLogo')) return;
      const logo=el(b,'img','titleLogo');logo.alt='';logo.onload=()=>label.hidden=true;logo.src=src;
    }).catch(()=>{});
  };
  if(cardObserver) cardObserver.observe(b);else b.loadArt();
}
function actions(list) {
  row('',list,(p,[name,fn])=>{button(p,name,fn).className='action';},'actions');
}

function featureList() {
  const s=Plex.rows();
  const list=[s.features,s.watching,s.movies,s.rated][prefs.spotlight]||[];
  return TVRemote.recommend(list.length?list:s.features.length?s.features:videos).slice(0,5);
}
function spotlight(item) {
  const art=byId('art'),text=byId('title'),provider=byId('provider');
  if(!item || prefs.paperHome) {
    if(art.artKey || art.artLoader) {clearArt(art);Plex.pruneImages();}
    art.style.backgroundImage=byId('wall').style.backgroundImage;
  } else if(art.artKey!==item.key) paintArt(art,item,true);
  text.textContent=item?item.name:tabs[page];
  byId('blurb').textContent=item?(item.line||item.sub||item.summary||item.genre||''):'Explore your apps and services';
  provider.textContent=item?item.source:'';
  if(item && item.app==='plex') provider.innerHTML='<span class="mark"></span>';
  const dots=byId('dots');dots.textContent='';
  if(features.length>1) features.forEach((m,i)=>{
    const b=button(dots,m.name,()=>{hero=i;focusOn(nav.children[page]);spotlight(m);});
    b.onmousemove=null;b.textContent='';b.tabIndex=-1;
    if(hero===i) b.className='selected';
  });
}
function renderDetail() {
  const t=detail;
  paintArt(byId('art'),t,true);
  const info=el(rails,'div','summary');
  if(t.app==='plex') el(info,'span','mark');else el(info,'b','',t.source);
  el(info,'h1','',t.name);
  const time=t.runtime?(t.runtime>=60?Math.floor(t.runtime/60)+' hr ':'')+(t.runtime%60)+' min':'';
  el(info,'small','',[t.year,t.rating,time,t.genre].filter(Boolean).join('    •    '));
  el(info,'p','',t.summary||t.line||t.sub||'');
  if(t.cast || t.season || t.channel) el(info,'small','cast',t.cast?'Starring    '+t.cast:t.season||t.channel);
  const options=[];
  const app=all.find(a=>a.key===t.app && a.id);
  if(app) options.push([t.app==='youtube'&&t.origin===1?'▶  Watch now':'▶  Open '+app.name,()=>launch(app,t)]);
  else if(t.app==='plex') options.push(['Connect Plex',()=>openPlex(finishSetup,returnToPage)]);
  for(const [key,label] of [['saved','Watchlist'],['liked','Like']]) {
    const list=prefs[key], i=list.indexOf(t.key);
    options.push([(i>=0?'✓  ':key==='saved'?'+  ':'♡  ')+label,()=>{
      const pos=position();
      TVRemote.toggle(t,key);render();select(...pos);
    }]);
  }
  options.push(['More',()=>TVRemote.titleMenu(t)],['Back',back]);actions(options);
  row(t.origin===5?'Latest uploads':'Related titles',(t.related && t.related.length?t.related:media).filter(m=>m.key!==t.key && (t.origin===5?m.channelId===t.id:m.app===t.app)).slice(0,20),card);
}
function shelfList(library) {
  const s=Plex.rows();
  const byKey=new Map();
  if(prefs.saved.length || prefs.liked.length) for(const t of media) byKey.set(t.key,t);
  const lookup=keys=>keys.map(k=>byKey.get(k)).filter(Boolean);
  const saved=lookup(prefs.saved),liked=lookup(prefs.liked);
  const providers=Object.entries(s.providers).map(([key,list])=>[(all.find(a=>a.key===key)||list[0]||{}).name||key,list]);
  const tube=[['YouTube',videos],['YouTube subscriptions',channels],['Picks from your subscriptions',videos.slice(0,12)],['Recently opened on this TV · YouTube',prefs.videoHistory||[]]];
  const guide=['On TV today  ·  UK',s.guide];
  const shelves=library?[
    ['Watchlist',saved],['Continue watching',s.watching],['Liked',liked],
    ['Movies on Plex',s.movies],['Shows on Plex',s.shows],...providers,guide,...tube,['Highly rated on Plex',s.rated]
  ]:[
    ['Your apps',appList().pins,tile],['Continue watching',prefs.resume?s.watching:[]],
    ['Recently added',prefs.recent?s.recent:[]],['Plex',s.movies.concat(s.shows).slice(0,32)],
    ['Top picks for you',TVRemote.recommend(s.picks.length?s.picks:features)],...providers,...tube,guide,['From your watchlist',saved],
    ['Highly rated',s.rated],['Favourites',liked],['Movies for you',TVRemote.recommend(s.movies)],['Shows for you',TVRemote.recommend(s.shows)]
  ];
  return shelves.map(([name,items,build])=>({name,items,build:build||card}));
}
function prepareView() {
  const current=tabs[page], grid=prefs.simple||current==='Apps';
  screenEl.className=detail?'detail':grid?(prefs.simple?'simple':'apps'):current==='Search'?'search':current==='Library'?'library':prefs.showSpotlight?'home':'shelves';
  Array.from(nav.children).forEach((b,i)=>b.classList.toggle('active',i===page));
  if(!detail && !screenEl.classList.contains('home') && typeof clearArt==='function') clearArt(byId('art'));
}
function render(switching=false) {
  if(!switching) invalidateViews();
  clearCardQueue();
  refreshPending=false;
  rows=[];rails.textContent='';rails.style.transform='';rails.style.top='';
  prepareView();
  if(Plex.pruneImages) Plex.pruneImages();
  const current=tabs[page], grid=prefs.simple||current==='Apps';
  cacheable=!detail&&!moving&&!prefs.simple&&!query;
  if(detail) return renderDetail();
  if(grid) {
    const items=gridApps(),n=Fire.gridColumns(prefs.size);
    for(let i=0;i<items.length;i+=n) row(i?'':'Your apps',items.slice(i,i+n),tile);
    if(!items.length) actions([['Choose apps',()=>chooseApps(finishSetup,returnToPage,true)]]);
  } else if(current==='Search') search();
  else {
    const s=Plex.rows(), library=current==='Library';
    features=library?[]:featureList();
    if(current==='Movies'||current==='Shows') {
      const movie=current==='Movies',list=movie?s.movies:s.shows;
      if(list.length) features=TVRemote.recommend(list).slice(0,5);
      row(current+' for you',TVRemote.recommend(list),card);
      row(movie?'New to your library':'Recently added shows',s.recent.filter(t=>(t.kind==='movie')===movie),card);
      if(!movie) row('On TV today  ·  UK',s.guide,card);
    } else {
      const sorted=TVLayout.rows(prefs,shelfList(library),library);
      sorted.forEach(s=>row(s.name,s.items,s.build));
    }
    if(!rows.length || (library && !Plex.linked())) {
      const options=[];
      if(!Plex.linked()&&appList().apps.some(t=>t.key==='plex')) options.push(['Connect Plex',()=>openPlex(finishSetup,returnToPage)]);
      if(!rows.length) options.push(['Choose apps',()=>chooseApps(finishSetup,returnToPage,true)]);
      if(options.length) actions(options);
    }
    showNearbyShelves(-1);
    if(!library && prefs.showSpotlight) {
      if(hero>=features.length) hero=0;
      spotlight(features[hero]);homePosition(-1);
    }
  }
}
// One interruptible transition. The new tab owns input immediately and the
// existing shelf transforms stay independent of the page movement.
const tabMotion=(()=>{
  const pill=byId('tabPill'),content=byId('content');
  const reduce=window.matchMedia('(prefers-reduced-motion: reduce)');
  let active=[];
  function stop() {
    for(const animation of active) {
      animation.onfinish=null;
      animation.cancel();
    }
    active=[];
    pill.hidden=true;
  }
  function begin(next) {
    const previous=page,from=nav.children[previous];
    const enabled=ready && prefs.completed && !prefs.simple && !prefs.motion && !reduce.matches &&
      !document.hidden && !ambientActive && flow.hidden && !menu && !detail && !moving &&
      next!==previous && from && !from.hidden && nav.contains(document.activeElement) &&
      typeof content.animate==='function';
    let left,width;
    if(enabled) {
      if(!pill.hidden) {
        // Continue a reversal at the actual displayed point on the scaled TV.
        const rect=pill.getBoundingClientRect(),base=nav.getBoundingClientRect();
        const scale=base.height/84 || 1;
        left=(rect.left-base.left)/scale;width=rect.width/scale;
      } else {
        left=from.offsetLeft;width=from.offsetWidth;
      }
    }
    const repeat=active.length>0;
    stop();
    if(!enabled) return;
    const to=nav.children[next],end=to.offsetLeft,size=to.offsetWidth;
    return ()=>{
      if(document.activeElement!==to || !size) return;
      const direction=next>previous?1:-1;
      const duration=repeat?142:215;
      const timing={duration,easing:'cubic-bezier(.19,.79,.24,1)'};
      function play(node,frames,options=timing) {
        const anim=node.animate(frames,options);
        active.push(anim);
        return anim;
      }
      function enter(node,amount,alpha) {
        return play(node,[
          {opacity:alpha,transform:'translate3d('+(amount*direction)+'px,0,0)'},
          {opacity:1,transform:'translate3d(0,0,0)'}
        ]);
      }
      pill.style.width=size+'px';
      pill.style.transform='translate3d('+end+'px,0,0)';
      pill.hidden=false;
      const slide=play(pill,[
        {transform:'translate3d('+left+'px,0,0) scaleX('+(width/size)+')'},
        {transform:pill.style.transform}
      ]);
      // One colour change as the highlight passes each label. Avoid
      // repainting the header text on every frame of the slide.
      play(from,[{color:'#181818',easing:'step-end'},{color:'#fafafa',offset:.45},{color:'#fafafa'}]);
      play(to,[{color:'#fafafa',easing:'step-end'},{color:'#181818',offset:.55},{color:'#181818'}]);
      enter(content,repeat?22:46,repeat ? .63 : .34);
      if(screenEl.classList.contains('home')) {
        enter(byId('hero'),repeat?14:32,.42);
        play(byId('stage'),[{opacity:.42},{opacity:1}]);
      }
      if(tabs[next]==='Apps') enter(byId('appsHeading'),repeat?22:46,.34);
      slide.onfinish=stop;
    };
  }
  nav.addEventListener('focusout',event=>{if(!nav.contains(event.relatedTarget)) stop();});
  document.addEventListener('visibilitychange',stop);
  if(reduce.addListener) reduce.addListener(stop);
  return {begin,stop};
})();
let focusingTab=false;
function showTab(i) {
  TVIntro.stop();
  const animateTab=tabMotion.begin(i);
  const reuse=cacheable && !detail && !moving && !refreshPending && flow.hidden &&
    nav.contains(document.activeElement) && page!==i && !query &&
    (page!==0 || (window.searchCanReuse && searchCanReuse()));
  clearCardQueue();
  // Focus while the old layout is still valid. Calling focus after attaching
  // the new grid forces the TV to calculate its entire layout synchronously.
  if(animateTab) {
    focusingTab=true;
    try {focusOn(nav.children[i]);} finally {focusingTab=false;}
  }
  if(reuse) tabViews.set(page,{rails,rows,features,
    featuredHeight:screenEl.style.getPropertyValue('--featuredHeight')});
  const saved=tabViews.get(i);
  tabViews.delete(i);
  searchReset();
  menu='';detail=null;query='';page=i;hero=0;
  // Only the active tab is in the document. The other tabs retain their
  // small, already-built set of controls without participating in layout.
  if(reuse || saved) {
    const next=saved?saved.rails:document.createElement('div');
    next.id='rails';
    rails.parentNode.replaceChild(next,rails);
    rails=next;
  }
  if(saved) {
    rows=saved.rows;features=saved.features;cacheable=true;refreshPending=false;
    prepareView();
    if(Plex.pruneImages) Plex.pruneImages();
    if(page===0) searchResume();
    for(const b of rails.querySelectorAll('.card')) {
      if(!b.loadArt) continue;
      const logo=b.querySelector('.titleLogo');
      if(logo) {logo.remove();b.querySelector('strong').hidden=false;}
      if(cardObserver) cardObserver.observe(b);else b.loadArt();
    }
    if(screenEl.classList.contains('home')) {
      screenEl.style.setProperty('--featuredHeight',saved.featuredHeight);
      spotlight(features[0]);
    }
  } else render(true);
  if(!animateTab || document.activeElement!==nav.children[i]) select(prefs.simple?0:-1);
  if(animateTab) animateTab();
}
function leave() {
  if(Date.now()<exitUntil) {
    if(window.webOS && webOS.platformBack) webOS.platformBack();else window.close();
    return;
  }
  exitUntil=Date.now()+2750;notify('Press Back again to leave Simply TV');
}
function back() {
  if(!flow.hidden) return flowBack();
  if(menu) return closeSettings();
  if(moving) return dropItem(false);
  if(detail) {detail=null;render();select(...returnPosition);return;}
  if(page===0&&query) {query='';render();return select(0);}
  if(position()[0]>=0&&!prefs.simple) return select(-1);
  if(!prefs.simple && (page!==tabs.indexOf(prefs.landing)||document.activeElement===byId('settings'))) return showTab(tabs.indexOf(prefs.landing));
  leave();
}
function move(key) {
  if(!flow.hidden) return flowMove(key);
  const current=document.activeElement;
  const delta=key===37||key===38?-1:1;
  const horizontal=key===37||key===39;
  if(menu) return moveQuickPanel(key);
  if(moving) return moveItem(horizontal?delta:0,horizontal?0:delta);
  const top=Array.from(nav.children).filter(b=>!b.hidden).concat(byId('settings'));
  if(top.includes(current)){
    if(!horizontal && delta>0) select(0);
    else if(horizontal && !prefs.simple) {
      const target=top[top.indexOf(current)+delta];
      if(target===byId('settings')) focusOn(target);
      else if(target) showTab(Array.from(nav.children).indexOf(target));
    }
    return;
  }
  const [r,c]=position();
  if(r<0) return select(0);
  if(horizontal) {
    if(current.id!=='query') focusOn(ensureButton(rows[r],c+delta));
  } else if(r===0 && delta<0) {
    if(!detail) select(-1);
  } else if(rows[r+delta]) select(r+delta,tabs[page]==='Apps'||prefs.simple?c:0);
}
function homePosition(r) {
  const height=rows[0]?rows[0].track.offsetHeight:143;
  screenEl.style.setProperty('--featuredHeight',height+'px');
  rails.style.top=(r<0?Fire.featuredTop(height/1.5)*1.5-178-31:307)+'px';
  screenEl.classList.toggle('browse',r>=0);
  rows.forEach(({section},i)=>{
    const hide=r<0?i>0:i<r;
    section.style.opacity=hide?0:1;
    section.style.pointerEvents=hide?'none':'';
  });
}
function reveal() {
  if(!flow.hidden || menu) return;
  if(screenEl.classList.contains('search')) return searchReveal();
  const [r,c]=position(),row=rows[r];
  const onHome=screenEl.classList.contains('home');
  showNearbyShelves(r);
  if(onHome) homePosition(r);
  let y=0;
  if(row) {
    const b=row.buttons[c];
    const n=b.classList.contains('tile')?Fire.columns(prefs.size):b.classList.contains('genre')?5:4;
    const first=Fire.windowStart(c,row.buttons.length,n);
    const offset=b.classList.contains('action')?Math.max(0,b.offsetLeft+b.offsetWidth-1674):row.buttons[first].offsetLeft;
    row.track.style.transform='translateX('+(-offset)+'px)';
    if(onHome) {
      y=row.section.offsetTop;
      spotlight(row.items[c].source?row.items[c]:features[hero]);
    } else if(!detail && (prefs.simple || tabs[page]==='Apps') && rows.length>1) {
      const pitch=rows[1].section.offsetTop-rows[0].section.offsetTop;
      const space=1058-byId('content').offsetTop-rails.offsetTop;
      const count=Math.max(1,1+Math.floor((space-row.track.offsetHeight)/pitch));
      y=rows[Math.max(0,r+1-count)].section.offsetTop;
    } else if(!detail) {
      const height=1034-byId('content').offsetTop-rails.offsetTop;
      y=Math.max(0,row.track.offsetTop+row.track.offsetHeight-height);
    }
  } else {
    rows.forEach(entry=>{
      if(entry.posters && entry.start) populate(entry,0);
      entry.track.style.transform='';
    });
    if(onHome) spotlight(features[hero]);
  }
  rails.style.transform='translateY('+(-y)+'px)';
}
document.addEventListener('focusin',e=>{
  if(e.target.tagName==='BUTTON'||e.target.tagName==='INPUT') lastFocus=e.target;
  if(!focusingTab) reveal();
});
function activate() {
  if(moving && flow.hidden) return dropItem(true);
  const b=document.activeElement;
  if(nav.contains(b)) select(0);
  else if(b.id==='query') select(1);
  else if(b.tagName==='BUTTON') b.click();
}
document.addEventListener('keydown',e=>{
  const k=e.keyCode;
  if(!ready || e.defaultPrevented) return;
  activity=Date.now();
  if(ambientActive) {e.preventDefault();if(!e.repeat)ambientKey(k);return;}
  if(page===0&&!prefs.simple&&flow.hidden&&!detail&&!menu&&typeof searchKey==='function'&&searchKey(e.key,e)) return;
  if(![13,27,37,38,39,40,461,8,9,403,93].includes(k)) return;
  if(e.target.id==='query' && [8,37,39].includes(k)) return;
  e.preventDefault();
  if(k===461 || k===27 || k===8) {if(!e.repeat) {play('back');back();}return;}
  if(exitUntil) {exitUntil=0;byId('toast').hidden=true;}
  if(k===403 || k===93) {if(flow.hidden && !menu && !detail) itemMenu();return;}
  if(k===13) {
    if(e.repeat) return;
    play('select');activate();
  } else if(k!==9) {play('move');move(k);}
});
window.addEventListener('wheel',e=>{if(ready && e.deltaY) {activity=Date.now();move(e.deltaY>0?40:38);}});
window.addEventListener('mousemove',()=>{activity=Date.now();if(ambientActive)stopAmbient();});
window.addEventListener('resize',fit);
window.addEventListener('focus',()=>{if(ready && lastFocus && lastFocus.isConnected) focusOn(lastFocus);});
function resume(home=false,quick=false,action,wake=false){
  if(ready) TVLock.tick();
  clock();activity=Date.now();launching=false;exitUntil=0;byId('toast').hidden=true;
  if(pickRefresh) return pickRefresh();
  if(!wake) Store.resume();
  else requestAnimationFrame(()=>TVIntro.after(()=>Store.resume()));
  sharePanel();
  // Only an explicit launcher request opens the drawer. Keep Back anchored
  // to the current selection, including when returning from a different app.
  if(quick) {
    if(!ready || !prefs.completed || TVLock.locked() || !flow.hidden || moving) return;
    TVRemote.cancel();
    if(ambientActive) stopAmbient();
    if(!menu) openSettings();
    if(action) panelDestination(action);
    return;
  }
  // A launcher request is the Fire TV onNewIntent path. An ordinary return
  // from another app only changes visibility and should keep the selected tile.
  if(home && ready && prefs.completed && !TVLock.locked() &&
      (flow.hidden || flow.matches('.remote,.fullSettings'))) {
    TVRemote.cancel();
    if(ambientActive) stopAmbient();
    if(moving) dropItem(false);
    if(!flow.hidden || menu) returnToPage();
    const landing=tabs.indexOf(prefs.landing);
    if(page!==landing || detail || query || refreshPending) showTab(landing);
    else select(prefs.simple?0:-1);
    if(wake) TVIntro.start('wake');
    return;
  }
  if(!flow.hidden || menu || detail || !ready || moving) return;
  if(TVRemote.resume()) return;
  if(lastFocus && lastFocus.isConnected) focusOn(lastFocus);
}
let relaunchPending=null,lastWake=null;
function launcherEvent(event) {
  // LG delivers the action in event.detail, including on a cold launch.
  // Never fall back to the previous launch's parameters on ordinary resume.
  const quick=!!(event.detail && event.detail.simplyTVAction==='quickSettings');
  const action=quick && event.detail.panelDestination;
  const wake=!!(event.detail && event.detail.simplyTVAction==='wake');
  if(wake) {
    // A single power cycle can send a launch, a relaunch and a correction.
    // Never rewind an opening, even if the viewer has already skipped it.
    const token=event.detail.wakeId;
    if(token && token===lastWake) return;
    if(token) lastWake=token;
    if(event.type==='webOSLaunch'||TVIntro.active) return;
  } else {
    if(!quick && event.type==='webOSLaunch') return;
    TVIntro.stop();
  }
  if(document.hidden) {
    relaunchPending={quick,action,wake,viewer:owner};
    return;
  }
  relaunchPending=null;
  resume(true,quick,action,wake);
}
document.addEventListener('visibilitychange',()=>{
  if(document.hidden) return;
  const pending=relaunchPending;
  relaunchPending=null;
  const same=!!pending && pending.viewer===owner;
  resume(!!pending,same && pending.quick,pending && pending.action,same && pending.wake);
});
document.addEventListener('webOSLaunch',launcherEvent);
document.addEventListener('webOSRelaunch',launcherEvent);
function init() {
  ready=false;fit();
  tabs.forEach((name,i)=>button(nav,name,()=>showTab(i)).style.width=Fire.widths[i+1]*1.5+'px');
  nav.firstChild.insertAdjacentHTML('afterbegin','<svg viewBox="0 0 40 42" aria-hidden="true"><circle cx="11" cy="19" r="8.5" fill="#4285f4"/><circle cx="27" cy="16" r="4.5" fill="#ea4335"/><circle cx="23.5" cy="27.5" r="6" fill="#fbbc04"/><circle cx="33.5" cy="7.5" r="3" fill="#34a853"/></svg>');

  byId('settings').onclick=()=>{if(!menu && flow.hidden) openSettings(true);};
  setViewer(GoogleTV.current());
  setInterval(clock,10000);
  setInterval(()=>{TVLock.tick();ambientTick();},1000);
  Store.start();
  if(!prefs.completed && !owner) welcome();
  ready=true;
  if(!viewer && !TVLock.showGuest()) return TVLock.lock();
  TVLock.check(viewer,()=>{
    if(prefs.completed) goHome();
    else if(owner && prefs.layoutSaved) finishSetup();
    else if(owner) googleLogin({id:owner,youtube:!!viewer.youtube},finishSetup,true);
  });
}
init();
// The LG web runtime creates a new document on a cold load. A Home tap,
// return from another app or Quick Settings request should never replay it.
function coldOpening() {
  if(document.hidden) {
    document.addEventListener('visibilitychange',coldOpening,{once:true});
    return;
  }
  try {
    if(TVIntro.active)return;
    byId('startup').hidden=true;
    try {
      const system=window.webOSSystem||window.PalmSystem;
      const params=system && JSON.parse(system.launchParams||'{}');
      if(params && params.simplyTVAction==='quickSettings') return;
      if(params && params.simplyTVAction==='wake' && params.wakeId)lastWake=params.wakeId;
    } catch(_) {}
    TVIntro.start(lastWake?'wake':'cold');
  } finally {window.simplyRibbon=null;}
}
coldOpening();
