'use strict';

// Mirror QuickLayout and QuickView. Only a user's edited slots are persisted.
let quickIndex=0,quickClosing=0,quickEpoch=0;
let networkInfo=null,quickViewer=null;
const quickExitMs=125; // Match quickExit and quickUndim in quick.css.
const clearedNotices=new Set();
const quickButtons=()=>Array.from(document.querySelectorAll('#panel button:not(:disabled)'));

function resetQuickPanel() {
  clearTimeout(quickClosing);
  ++quickEpoch;
  quickOrigin=null;
  quickIndex=0;
  const veil=byId('veil');
  veil.classList.remove('quickLeaving');
  veil.hidden=true;
  veil.removeAttribute('aria-hidden');
  byId('panel').textContent='';
}
function hideQuickPanel() {
  const veil=byId('veil'),opener=quickOrigin;
  menu='';
  const animate=!prefs.motion && !document.hidden && !matchMedia('(prefers-reduced-motion: reduce)').matches;
  // Keep the painted drawer alive while focus returns to the underlying tile.
  if(animate) veil.classList.add('quickLeaving');
  veil.hidden=true;
  quickOrigin=null;
  focusOn(opener && opener.isConnected?opener:byId('settings'));
  if(!animate) return resetQuickPanel();
  veil.setAttribute('aria-hidden','true');
  quickClosing=setTimeout(resetQuickPanel,quickExitMs);
}

function readConnection(done) {
  if(!window.webOS || !webOS.service) return;
  // No network names or addresses are retained.
  try {
    webOS.service.request('luna://com.palm.connectionmanager',{
      method:'getStatus',parameters:{},onFailure:()=>{},
      onSuccess:r=>{
        if(!r || r.returnValue!==true || typeof r.isInternetConnectionAvailable!=='boolean') return;
        const wired=r.wired && r.wired.state==='connected',wifi=r.wifi && r.wifi.state==='connected';
        networkInfo={name:wired?'Ethernet':wifi?'Wi-Fi':'Network',online:r.isInternetConnectionAvailable,
          icon:wired?'ethernet':wifi?'wifi':'wifi_off'};
        done();
      }
    });
  } catch(_) {}
}
function connection() {
  if(networkInfo && networkInfo.icon==='ethernet')
    return navigator.onLine===false?{...networkInfo,online:false}:networkInfo;
  if(navigator.onLine===false) return {name:'Network',online:false,icon:'wifi_off'};
  return networkInfo||{name:'Network',online:true,icon:'wifi'};
}

function quickDevice(name,help) {
  dialog(name,[['Open LG Settings',async()=>{
    const result=await request('launch',{id:'com.palm.app.settings'});
    if(!result.returnValue) notify('Use the Settings button on your LG remote.');
  }],['Back',openSettings]],openSettings,0,help);
}
function quickChoices() {
  const net=connection(),apps=appList().apps,live=apps.find(t=>t.key==='live');
  const controls=[
    ['screen','Screensaver','ambient',()=>{closeSettings();startAmbient();}],
    ['network',net.name,net.icon,()=>quickDevice(connection().name,'Choose Network in LG Settings to manage your connection.'),
      net.online?'Connected':'Offline',net.online],
    ['access','Accessibility','access',()=>settingsPage(6,'',0)],
    ['inputs','TV inputs','display',()=>inputsPage(openSettings)],
    ['account','Accounts & sign-in','person',()=>settingsPage(2)],
    ['simple','Simple mode','dots',()=>{prefs.simple=!prefs.simple;save();refreshNeeded=true;returnToPage();},prefs.simple?'On':'Off',prefs.simple],
    ['appearance','Appearance','appearance',()=>settingsPage(3,'appearance',0)],
    ['services','Your services','services',()=>settingsPage(2,'services',0)],
    ...TVRemote.controls()
  ];
  if(live) controls.push(['live','Live TV','guide',()=>launch(live)]);
  const order=Fire.quickControls.map(key=>key==='ambient'?'screen':key);
  const rank=key=>order.includes(key)?order.indexOf(key):order.length;
  controls.sort((a,b)=>rank(a[0])-rank(b[0]));
  // 'live' in the old LG list becomes the Fire TV guide shortcut.
  return controls.concat(apps.map(t=>[t.key==='live'?'app:live':t.key,t.name,t,()=>launch(t)]));
}
function quickKeys(choices=quickChoices()) {
  const keys=choices.map(a=>a[0]);
  const defaults=keys.slice(0,6);
  if(!keys.includes('live')) {
    defaults.splice(defaults.indexOf('display'),1);
    defaults.splice(2,0,'display');
  }
  const saved=Array.isArray(prefs.quick)?prefs.quick.map(k=>k==='ambient'?'screen':k):[];
  // An uninstalled app is a temporary gap, not a reason to move every
  // later control. Leave the stored selection intact for a future reinstall.
  const fixed=saved.filter(k=>keys.includes(k));
  const result=[];
  for(let i=0;i<6;i++) {
    const k=saved[i];
    if(keys.includes(k) && !result.includes(k)) result.push(k);
    else {
      const first=!k?defaults[i]:k==='live'?'display':'apps';
      result.push([first,...defaults,...keys].find(id=>!fixed.includes(id) && !result.includes(id)));
    }
  }
  return result;
}
function quickFace(b,entry) {
  const [key,name,logo,,subtitle,enabled]=entry;
  b.classList.toggle('quickEnabled',!!enabled);
  b.classList.toggle('quickLandscape',key==='screen');
  b.setAttribute('aria-label',name);
  if(typeof logo==='object') return appFace(b,logo);
  b.textContent='';
  if(logo==='ethernet') {
    const ns='http://www.w3.org/2000/svg';
    const socket=document.createElementNS(ns,'svg'),path=document.createElementNS(ns,'path');
    socket.setAttribute('class','symbol ethernet');
    socket.setAttribute('viewBox','0 0 24 24');
    socket.setAttribute('aria-hidden','true');
    path.setAttribute('fill','currentColor');
    path.setAttribute('fill-rule','evenodd');
    path.setAttribute('d',Fire.ethernetPath);
    socket.appendChild(path);b.appendChild(socket);
  } else if(key!=='screen') glyph(b,Fire.symbols[logo]);
  const caption=el(b,'span','',name);
  if(subtitle) el(caption,'small','',subtitle);
}
function quickEditor(cancel,index=0) {
  return TVRemote.edit(cancel,index);
}
function refreshNotices() {
  const box=byId('panel').querySelector('.quickNotices');
  if(!box || !menu || !flow.hidden || TVLock.locked()) return;
  const active=document.activeElement;
  const inside=box.contains(active);
  const footer=active.parentElement===byId('footer');
  const key=inside && active.getAttribute('aria-label');
  quickNotices(box);
  if(inside) {
    const restored=quickButtons().find(b=>b.getAttribute('aria-label')===key && box.contains(b));
    focusOn(restored||byId('cells').children[4+selectedColumn]);
  } else if(footer) quickIndex=quickButtons().indexOf(active);
}
function quickNotices(box) {
  // As on Fire TV, dismissals last until the issue clears or viewer changes.
  if(owner!==quickViewer) {clearedNotices.clear();quickViewer=owner;}
  const items=[];
  function add(key,when,title,description,icon,fn,badge) {
    if(!when) return clearedNotices.delete(key);
    if(!clearedNotices.has(key)) items.push({key,title,description,icon,fn,badge});
  }
  const apps=appList().apps;
  add('offline',!connection().online,'No connection','Open network settings','wifi_off',
    ()=>quickDevice('Network','Choose Network in LG Settings to reconnect.'));
  add('plex',plexChecked && apps.some(a=>a.key==='plex') && !Plex.linked(),'Connect Plex',
    'Use your own Plex account on this profile','library',()=>plexSettings(openSettings),'setup/plex.webp');
  add('youtube',viewer && viewer.youtube && prefs.youtubePicks && youtubeRelinkNeeded && apps.some(a=>a.key==='youtube'),
    'Reconnect YouTube','Refresh your connection','play',()=>googleLogin({id:owner,youtube:true},openSettings),'setup/youtube.webp');
  renderNotices(box,items,()=>quickNotices(box));
}
function renderNotices(box,items,refresh) {
  box.textContent='';
  el(box,'h2','','Notifications');
  const clear=button(box,'Clear all',()=>{
    for(const item of items) clearedNotices.add(item.key);
    focusOn(byId('cells').children[4+selectedColumn]);
    refresh();
  });
  clear.className='quickClear';
  clear.prepend(glyph(clear,Fire.symbols.trash));
  clear.disabled=!items.length;
  if(!items.length) {
    const empty=el(box,'div','quickEmpty');
    glyph(empty,Fire.symbols.notifications);
    el(empty,'span','','No notifications');
    return;
  }
  const list=el(box,'div','quickList');
  for(const {title,description,icon,fn,badge} of items) {
    const b=button(list,title,fn);
    b.className='notification';b.textContent='';
    if(badge) {
      const img=el(b,'img');img.alt='';img.src=badge;
    } else glyph(b,Fire.symbols[icon]);
    const text=el(b,'div','',title);el(text,'small','',description);
    b.onfocus=()=>{
      list.scrollTop=Math.max(0,b.offsetTop+b.offsetHeight-list.clientHeight);
    };
  }
}

function openSettings(profile=false) {
  if(TVLock.locked()) return;
  const veil=byId('veil'),fresh=flow.hidden && !menu;
  if(fresh) {
    rememberPage();
    quickOrigin=document.activeElement;
    quickIndex=profile===true?1:0;
    selectedColumn=quickIndex;
  }
  if(!flow.hidden) dismissFlow();
  clearTimeout(quickClosing);
  veil.classList.remove('quickLeaving');
  veil.removeAttribute('aria-hidden');
  const epoch=++quickEpoch;
  menu='settings';veil.hidden=false;panel.textContent='';
  const choices=quickChoices();
  const entries=quickKeys(choices).map(key=>choices.find(o=>o[0]===key));
  const {netButton,notices}=drawQuickPanel(profile,entries,{
    settings:()=>settingsPage(0), profiles:()=>profiles(()=>openSettings(true)),
    avatar:user=>avatar(user,viewer), notices:quickNotices,
    about:()=>about(openSettings), remote:()=>TVRemote.help(openSettings)
  });
  const before=connection();
  readConnection(()=>{
    if(epoch!==quickEpoch || !menu || !notices.isConnected) return;
    const after=connection();
    if(before.icon===after.icon && before.online===after.online && before.name===after.name) return;
    if(netButton) quickFace(netButton,quickChoices().find(t=>t[0]==='network'));
    if(before.online!==after.online) refreshNotices();
  });
}
document.getElementById('panel').addEventListener('focusin',e=>{
  const buttons=quickButtons(),i=buttons.indexOf(e.target);
  if(i<0) return;
  quickIndex=i;
  if(i<8) selectedColumn=i%2;
  else if(i>=buttons.length-2) selectedColumn=i-buttons.length+2;
});

// The launcher and the transparent window share the same panel and focus order.
function drawQuickPanel(profile,entries,actions) {
  const top=el(panel,'div','quickTop'),time=el(top,'time');
  // The panel uses a fixed English date. Avoid loading Intl on the first press.
  const now=new Date(),day=['Sun','Mon','Tue','Wed','Thu','Fri','Sat'][now.getDay()];
  const month=['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'][now.getMonth()];
  el(time,'small','',day+', '+month+' '+now.getDate());
  el(time,'span').id='quickTime';clock();
  const gear=button(top,'Settings',actions.settings);gear.textContent='';glyph(gear,Fire.symbols.settings);
  const user=button(top,'Switch profile',actions.profiles);user.className='avatar';actions.avatar(user);
  const cells=el(panel,'div');cells.id='cells';
  let netButton;
  for(const entry of entries) {
    const key=entry[0];
    const b=button(cells,entry[1],entry[3]);
    quickFace(b,entry);
    if(key==='network') netButton=b;
  }
  const notices=el(panel,'section','quickNotices');
  actions.notices(notices);
  const footer=el(panel,'div');footer.id='footer';
  button(footer,'Simply TV',actions.about);
  const remote=button(footer,'Remote shortcuts',actions.remote);
  remote.textContent='';glyph(remote,Fire.symbols.remote);
  const buttons=quickButtons();
  focusOn(profile===true?user:buttons[quickIndex]||gear);
  return {netButton,notices};
}
function moveQuickPanel(key) {
  const buttons=quickButtons(),i=buttons.indexOf(document.activeElement);
  const delta=key===37||key===38?-1:1;
  const horizontal=key===37||key===39;
  focusOn(buttons[Fire.quick(i,buttons.length,horizontal?delta:0,horizontal?0:delta,selectedColumn)]);
}

// Share only presentation data with the optional overlay. Protected viewers
// always get the generic controls, including when they have unlocked Home.
const panelID='uk.plexpoint.simplytv.panel';
const panelCache='simply.tv.panel.layout.v1';
let panelTimer,panelGeneration=0,sharedPanel='';
try {sharedPanel=localStorage.getItem(panelCache)||'';} catch(_) {}
function sharePanel() {
  if(!window.webOS || !webOS.service) return;
  clearTimeout(panelTimer);
  const generation=++panelGeneration;
  panelTimer=setTimeout(async()=>{
    if(document.hidden || !ready || !prefs.completed || launching) return;
    const layout={motion:!!prefs.motion,contrast:!!prefs.contrast,twelve:!!prefs.twelve,theme:prefs.theme};
    if(!TVLock.locked() && !TVLock.pinned(viewer)) {
      const choices=quickChoices();
      layout.tiles=quickKeys(choices).map(k=>{
        const [key,name,icon,,subtitle,enabled]=choices.find(c=>c[0]===k);
        // Connection status is read by the overlay, never copied or cached.
        if(key==='network') return [key,'Network','wifi','',false];
        return [key,name,typeof icon==='string'?icon:'app',subtitle||'',!!enabled];
      });
    }
    const signature=JSON.stringify(layout);
    if(signature===sharedPanel) return;
    // On webOS 6, separate IPKs cannot read each other's private JS services.
    // An explicit layout launch stores the change without drawing a panel.
    const available=await request('getAppLoadStatus',{appId:panelID});
    if(!available.exist || generation!==panelGeneration || document.hidden || launching || !document.hasFocus())return;
    const result=await request('launch',{id:panelID,params:{simplyTVAction:'storeLayout',layout}});
    if(!result.returnValue || generation!==panelGeneration)return;
    sharedPanel=signature;
    try {localStorage.setItem(panelCache,signature);} catch(_) {}
  },450);
}

// Treat all relaunch parameters as untrusted. Resolve shortcuts against the
// current profile, and never allow an external request to change a preference.
function panelDestination(action) {
  if(menu!=='settings' || !flow.hidden || TVLock.locked() || typeof action!=='string') return;
  if(action==='settings') return settingsPage(0);
  if(action==='profile') return profiles(()=>openSettings(true));
  if(action==='about') return about(openSettings);
  if(action==='remote') return TVRemote.help(openSettings);
  if(/^edit:[0-5]$/.test(action)) return quickEditor(openSettings,Number(action.slice(-1)));
  if(action==='screen') {closeSettings();startAmbient();return;}
  if(action==='simple') return settingsPage(3,'',0);
  if(action==='lock') return settingsPage(5);
  if(!quickKeys().includes(action)) return;
  const item=quickChoices().find(c=>c[0]===action);
  if(item) item[3]();
}
