'use strict';
const categories=['Display & sound','Connections','Accounts & sign-in','Home screen','Apps','Privacy','Accessibility','System'];
const symbols=['display','wifi','person','home','dots','shield','access','settings'];
let priorPosition,priorSettings,quickOrigin,refreshNeeded=false;
function rememberPage() {
  priorPosition=position();priorSettings=document.activeElement===byId('settings');
}
function returnToPage(manualPlex=false) {
  dismissFlow();resetQuickPanel();menu='';byId('veil').hidden=true;
  applyPrefs();render();
  if(!priorPosition || priorSettings) focusOn(byId('settings'));
  else select(...priorPosition);
  if(refreshNeeded || manualPlex===true){refreshNeeded=false;loadMedia(manualPlex===true);}
}
function closeSettings() {
  if(refreshNeeded) return returnToPage();
  hideQuickPanel();
}
function line(parent,entry,run) {
  const [name,,value]=entry;
  const b=button(parent,name,run);b.className='settingRow';b.textContent='';
  if(entry.actionIcon) {
    const path=appActionPaths[entry.actionIcon];
    if(path) b.innerHTML='<svg class="symbol" aria-hidden="true" width="42" height="42" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="'+path+'"/></svg>';
    else glyph(b,Fire.symbols[entry.actionIcon]);
  }
  el(b,'span','label',name);
  if(typeof value==='boolean') {
    b.setAttribute('aria-pressed',String(value));el(b,'span','switch');
  } else if(value) el(b,'small','',value);
  else glyph(b,'e315');
  return b;
}
function dialog(title,options,cancel,selected=0,description='') {
  let pos=selected;
  const draw=()=>{
    openFlow('modal',cancel,k=>{
      if(k===37) return cancel();
      if(k===39) return document.activeElement.click();
      const next=pos+(k===38?-1:1);
      if(next>=0&&next<options.length){pos=next;draw();}
    });
    const pane=el(flow,'div','dialog');el(pane,'h2','',title);
    if(description) el(pane,'p','',description);
    const start=Fire.settingsOffset(options.length,pos);
    options.slice(start,start+7).forEach((entry,i)=>{
      const b=line(pane,entry,entry[1]);
      b.onfocus=()=>{pos=i+start;};
      if(pos===i+start) focusOn(b);
    });
  };
  draw();
}
function profileSwitch(account) {
  TVLock.check(account,()=>enterProfile(account),()=>profiles());
}
function enterProfile(account) {
  try {
    setViewer(GoogleTV.switchTo(account?account.id:''));
    if(prefs.completed) finishSetup();
    else if(account) googleLogin({id:owner,youtube:viewer.youtube},finishSetup,true);
    else welcome(false,()=>profiles());
  } catch(e) {notify(e.message);}
}
function profiles(cancel=returnToPage) {
  const list=GoogleTV.profiles().concat(TVLock.showGuest()?[null]:[]);
  const selected=Math.max(0,list.findIndex(p=>(p?p.id:'')===owner));
  openFlow('profiles',cancel,k=>vertical(flow,k,true));
  el(flow,'h1','','Who’s watching?');
  const box=el(flow,'div');
  list.concat([undefined]).forEach((p,i)=>{
    const add=p===undefined;
    const name=add?'Add account':p?p.name:'Guest';
    const b=button(box,name,()=>add?welcome(true,()=>profiles(cancel)):profileSwitch(p));
    b.className='profile';b.textContent='';
    const face=el(b,'div','avatar person');
    if(add) glyph(face,'e145');else if(p) avatar(face,p);else face.textContent='G';
    el(b,'strong','',name);if(i===selected) el(b,'small','','Current');
    b.onfocus=()=>{box.style.transform='translateX('+(list.length>4?(list.length/2-i)*344:0)+'px)';};
    if(i===selected) focusOn(b);
  });
}
function accounts(cancel) {
  const options=GoogleTV.profiles().map(p=>[p.name,()=>p.id===owner?manage():profileSwitch(p),p.id===owner?'Active':'Switch to manage']);
  options.push(['Add Google account',()=>welcome(true,()=>accounts(cancel)),'+']);
  if(viewer) options.push(['Guest',()=>profileSwitch(null),'Switch']);
  dialog('Manage accounts',options,cancel);
  function manage() {
    const back=()=>accounts(cancel);
    dialog(viewer.name,[
      ['Google Drive',()=>driveMenu(back),'Layout and backup'],
      ['Reconnect Google',()=>googleLogin({id:owner,youtube:true},back)],
      ['Sign out',()=>dialog('Sign out of Simply TV?',[
        ['Cancel',back],['Sign out',()=>TVLock.check(viewer,async()=>{
          ++generation;
          const account=viewer;
          try {
            await Plex.disconnect();
            await GoogleTV.signOut();
            TVLock.erase(account);
            if(TVLock.showGuest()) profileSwitch(null);
            else {setViewer(null);TVLock.lock();}
          }catch(_){notify('Couldn’t finish removing this account.');}
        },back)]],back,0,'The account will be removed from Simply TV on this LG. Your Google Drive backup stays unchanged.')]
    ],back);
  }
}
function plexSettings(cancel) {
  if(!Plex.linked()) return openPlex(finishSetup,cancel);
  dialog('Plex',[
    ['Refresh library',()=>{returnToPage(true);notify('Refreshing Plex…');}],
    ['Disconnect Plex',async()=>{
      ++generation;
      try {await Plex.disconnect();} catch(_) {notify('Couldn’t remove the stored Plex connection.');}
      media=TVLayout.titles(prefs,Plex.items().concat(videos,channels));refreshNeeded=true;returnToPage();
    }]
  ],cancel,0,Plex.persistent()?'Connected to this profile':'Connected for this session');
}
function inputsPage(cancel) {
  const options=inputs.filter(i=>i.id).map(a=>[a.name,()=>launch(a)]);
  if(options.length) dialog('TV inputs',options,cancel);else notify('No TV inputs available.');
}
function about(cancel) {
  dialog('About Simply TV',[['Back',cancel]],cancel,0,
    'Simply TV for LG webOS 0.4.20 · Jacob Nathan\nTV listings from TVmaze · tvmaze.com/api · CC BY-SA\nWallpapers by Romain Guy · CC0\nGoogle Sans · SIL OFL\nMaterial Symbols · Apache 2.0\nQR Code Generator by Kazuhiko Arase · MIT');
}
function settingsPage(category=0,sub='',index=-1) {
  const inside=index>=0;
  const previous=()=>{
    if(sub) return settingsPage(category,'',0);
    if(inside) return settingsPage(category);
    return openSettings();
  };
  const again=()=>settingsPage(category,sub,index);
  const toggle=(label,k,reverse=false)=>[label,()=>{prefs[k]=!prefs[k];changed();},!!prefs[k]!==reverse];
  const link=(label,id,value)=>[label,()=>settingsPage(category,id,0),value];
  const cycle=(label,k,options,values=options.map((_,i)=>i))=>{
    const n=values.indexOf(prefs[k]);
    return [label,()=>{prefs[k]=values[(n+1)%values.length];changed();},options[n]];
  };
  function changed() {
    if(!prefs.tabs.includes(prefs.landing)) prefs.landing=prefs.tabs.includes('For you')?'For you':'Apps';
    save();applyPrefs();refreshNeeded=true;again();
  }
  const info=(label,text)=>[label,()=>dialog(label,[['Back',again]],again,0,text)];
  const motion=toggle('Reduce motion','motion');
  const clock=toggle('12-hour clock','twelve');
  const simple=toggle('Simple mode','simple');
  const weather=['Show weather',()=>WeatherTV.settings(again),WeatherTV.status()];
  const restore=['Google Drive',()=>driveMenu(again),viewer?'Layout and backup':'Sign in'];
  const picker=['Apps on this profile',()=>chooseApps(finishSetup,again,true)];
  const reset=['Reset home layout',()=>dialog('Reset layout?',[
    ['Cancel',again],['Reset layout',()=>{
      const base=TVLayout.load('__defaults__');
      for(const k of Object.keys(base)) if(!['saved','liked'].includes(k)) prefs[k]=base[k];
      prefs.explicitPins=false;changed();
    }]],again,0,'Keep your account, watchlist and likes. This only changes Simply TV on this LG.')];
  const homeRows=['Customise home',()=>editShelves(false,again)];
  const libraryRows=['Customise Library',()=>editShelves(true,again)];
  const selectLG=()=>launch(catalogue.find(a=>a.key==='store'));
  const settings=[
    [info('Display','Simply TV displays at 1920 × 1080. Use the LG Settings button to adjust picture settings.'),
      info('Audio output','Use the LG Settings button to choose speakers and sound output.'),
      link('Screensaver','screensaver'),toggle('Navigation sounds','navSound'),motion],
    [info('Wi-Fi & network',navigator.onLine?'Online. Open LG Settings to change the TV network.':'Check the network in LG Settings.'),
      info('Bluetooth','Use the LG Settings button to connect Bluetooth devices.'),
      ['TV inputs',()=>inputsPage(again)],['Remote shortcuts',()=>TVRemote.help(again)]],
    [[viewer?viewer.name:'Guest',()=>profiles(again),'Switch profile'],['Manage accounts',()=>accounts(again)],restore,link('Your services','services'),['Profiles & PIN',()=>TVLock.settings(again)]],
    [simple,homeRows,toggle('Recently used apps first','recentApps'),libraryRows,link('Top tabs','tabs'),link('Appearance','appearance'),
      ['Quick settings',()=>quickEditor(again)],toggle('Continue watching','resume'),toggle('Recently added','recent'),toggle('Show spotlight','showSpotlight'),
      toggle('Slideshow','pause',true),toggle('Service badges','badges'),link('Wallpapers','screensaver'),clock,['Run setup again',()=>welcome(!!viewer,again)]],
    [picker,['Your apps',()=>dialog('Your apps',appList().apps.map(a=>[a.name,()=>launch(a)]),again)],
      ['Appstore',selectLG],['Scan for apps',()=>Store.scan(again)],['Favourites',()=>editPins(again)],['Unavailable apps',()=>missingApps(again),String(appList().missing.length)]],
    [toggle('Search TV listings','searchGuide'),toggle('Remember videos I open','forgetVideos',true),
      ['Hidden titles',()=>TVRemote.hidden(again)],['Clear recent videos',()=>{prefs.videoHistory=[];save();notify('Cleared recent videos.');}],
      info('Google Drive','When you restore, Simply TV reads this account’s layout and Library files. Layout backup requires confirmation. Likes and watchlist changes stay on this TV. Sign out in Manage accounts.'),
      info('TV listings','With Search TV listings enabled, submitted search terms go to TVmaze. The TV guide uses UK listings.')],
    [motion,toggle('High contrast','contrast'),['Larger app tiles',()=>{prefs.size=prefs.size===2?1:2;changed();},prefs.size===2],
      info('Device accessibility','Open LG Settings to adjust captions and accessibility options.')],
    [info('About this device','LG webOS TV · Simply TV at 1920 × 1080'),clock,['About Simply TV',()=>about(again)],reset,
      ['LG Settings',()=>launch({name:'LG Settings',id:'com.palm.app.settings'})]]
  ];
  const wallpaper=Fire.files.indexOf(walls[prefs.wall]);
  const more={
    appearance:['Appearance',[link('Wallpapers','screensaver'),cycle('Accent colour','theme',['White','Sky','Apricot','Lilac']),
      cycle('App size','size',['Small','Medium','Large']),cycle('Spotlight','spotlight',['Plex picks','Continue watching','Recently added','Highly rated']),
      toggle('Slideshow','pause',true),toggle('Show clock','clock'),weather,motion,reset]],
    tabs:['Top tabs',tabs.map(name=>[name,()=>{
      const set=new Set(prefs.tabs);
      if(!set.delete(name)) set.add(name);
      if(!set.has('Apps')&&!set.has('For you')) return notify('Keep For you or Apps visible.');
      prefs.tabs=tabs.filter(t=>set.has(t));changed();
    },prefs.tabs.includes(name)]).concat([cycle('Start on','landing',prefs.tabs,prefs.tabs)])],
    screensaver:['Screensaver',[
      ['Preview',()=>startAmbient()],['Wallpaper',()=>{prefs.wall=walls.indexOf(Fire.files[(wallpaper+1)%walls.length]);changed();},Fire.titles[wallpaper]],
      cycle('Start after','paperDelay',Fire.minutes.map(n=>n?n+' min':'Off'),Fire.minutes),
      cycle('Rotate photos','paperTime',Fire.intervals.map(n=>n?n+' min':'Off')),
      cycle('Brightness','paperBrightness',Array.from({length:11},(_,i)=>i*10+'%')),toggle('Show on Home','paperHome')]],
    services:['Your services',[
      ['Plex',()=>plexSettings(again),Plex.linked()?'Connected':'Connect Plex'],
      ['YouTube',()=>googleLogin({id:owner,youtube:true},again),viewer&&viewer.youtube?'Reconnect':'Sign in'],
      toggle('YouTube picks','youtubePicks'),toggle('TV guide','guide'),toggle('Streaming services','services'),toggle('Search TV listings','searchGuide')]]
  };
  const [title,options]=sub?more[sub]:[categories[category],settings[category]];
  openFlow('fullSettings',previous,k=>{
    if(k===37) return previous();
    if(k===39) return inside?options[index][1]():settingsPage(category,'',0);
    const next=(inside?index:category)+(k===38?-1:1);
    if(next>=0 && next<(inside?options:categories).length) {
      if(inside) settingsPage(category,sub,next);else settingsPage(next);
    }
  });
  flow.style.setProperty('--scene',byId('wall').style.backgroundImage);
  el(flow,'h1','','Settings');
  el(flow,'time','',byId('mini').textContent);
  avatar(el(flow,'div','avatar'),viewer);
  const left=el(flow,'div','categories');
  categories.forEach((name,i)=>{
    const b=line(left,[name],()=>settingsPage(i,'',0));
    b.prepend(glyph(b,Fire.symbols[symbols[i]]));b.onmousemove=null;
    if(i===category) {
      b.classList.add('chosen');if(!inside) focusOn(b);
    }
  });
  const pane=el(flow,'div','settingsPane');el(pane,'h2','',title);
  const start=Fire.settingsOffset(options.length,Math.max(0,index));
  options.slice(start,start+7).forEach((entry,i)=>{
    const b=line(pane,entry,()=>index===i+start?entry[1]():settingsPage(category,sub,start+i));b.onmousemove=null;
    if(i+start===index) focusOn(b);
  });
}
function editPins(cancel,index=0) {
  const list=appList(),available=list.apps.concat(inputs.filter(a=>a.id&&!list.apps.includes(a)));
  dialog('Favourites',available.map((a,i)=>[a.name,()=>{
    pin(a);editPins(cancel,i);
  },list.pins.includes(a)]),cancel,index);
}
function pin(item) {
  const pinned=appList().pins.includes(item);
  if(item.key==='store') {prefs.lgStoreHidden=pinned;save();return;}
  prefs.pins=prefs.pins.filter(k=>k!==item.key);
  prefs.homeUnpinned=prefs.homeUnpinned.filter(k=>k!==item.key);
  if(pinned) prefs.homeUnpinned.push(item.key);else prefs.pins.unshift(item.key);
  save();
}
function editShelves(library,cancel,index=0) {
  const order=library?'libraryOrder':'compactOrder',hidden=library?'libraryHidden':'compactHidden';
  const names=TVLayout.rows(Object.assign({},prefs,{[hidden]:[]}),shelfList(library),library).map(s=>s.name);
  dialog(library?'Customise Library':'Customise home',names.map((name,i)=>[name,()=>{
    const current=()=>editShelves(library,cancel,i);
    const moveBy=direction=>{
      const dest=i+direction;
      if(dest<0||dest>=names.length) return;
      names.splice(i,1);names.splice(dest,0,name);
      prefs[order]=Array.from(new Set(names.concat(prefs[order])));save();editShelves(library,cancel,dest);
    };
    const options=[];
    if(i>0) options.push(['Move up',()=>moveBy(-1)]);
    if(i+1<names.length) options.push(['Move down',()=>moveBy(1)]);
    if(name!=='Your apps') options.push([prefs[hidden].includes(name)?'Show row':'Hide row',()=>{
      prefs[hidden]=prefs[hidden].includes(name)?prefs[hidden].filter(n=>n!==name):prefs[hidden].concat(name);
      save();current();
    }]);
    dialog(name,options,current);
  },!prefs[hidden].includes(name)]),cancel,index);
}
const appActionPaths={
  open:'M14 4h6v6 M20 4l-9 9 M10 5H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-5',
  move:'M12 2v20 M2 12h20 M9 5l3-3 3 3 M9 19l3 3 3-3 M5 9l-3 3 3 3 M19 9l3 3-3 3'
};
function itemMenu() {
  const [r,c]=position();if(r<0 || !rows[r].items[c]) return;
  rememberPage();
  const item=rows[r].items[c], options=[];
  const action=(name,actionIcon,run)=>options.push(Object.assign([name,run],{actionIcon}));
  if(item.app) return TVRemote.titleMenu(item);
  if(all.includes(item)) {
    action('Open','open',()=>{returnToPage();launch(item);});
    if(!prefs.simple) {
      const pinned=appList().pins.includes(item);
      action(pinned?'Unpin from Home':'Pin to Home',pinned?'unpin':'pin',()=>{pin(item);returnToPage();});
    }
    action('Move','move',()=>startMove(item));
    if(prefs.simple) action('Unpin from Simple mode','unpin',()=>{
      prefs.simpleHidden.push(item.key);
      const cols=Fire.gridColumns(prefs.size);
      const index=Math.max(0,Math.min(r*cols+c,gridApps().length-1));
      priorPosition=[Math.floor(index/cols),index%cols];
      save();returnToPage();
    });
    action('Choose apps','dots',()=>chooseApps(finishSetup,returnToPage,true));
  }
  if(!prefs.simple) action(tabs[page]==='Library'?'Customise Library':'Customise home','appearance',()=>editShelves(tabs[page]==='Library',returnToPage));
  if(!options.length)return;
  dialog(item.name||'Options',options,returnToPage);
}
function startMove(item) {
  if(!prefs.simple && tabs[page]==='Search') {
    const target=prefs.tabs.includes('Apps')?'Apps':'For you';
    page=tabs.indexOf(target);searchReset();
  }
  const grid=prefs.simple||tabs[page]==='Apps', key=grid?'appOrder':'pins';
  const ids=(grid?gridApps():appList().pins).map(t=>t.key);
  if(!ids.includes(item.key)) return returnToPage();
  moving={key,grid,ids,old:prefs[key],index:ids.indexOf(item.key),recent:prefs.recentApps};
  prefs.recentApps=false;returnToPage();moveItem(0,0);
}
function moveItem(dx,dy) {
  const {ids,index,key,grid}=moving,cols=grid?Fire.gridColumns(prefs.size):ids.length;
  const target=Fire.moveTo(index,ids.length,cols,dx,dy);
  ids.splice(target,0,ids.splice(index,1)[0]);moving.index=target;
  prefs[key]=TVLayout.reorder(moving.old,ids);render();
  select(grid?Math.floor(target/cols):rows.findIndex(s=>s.name==='Your apps'),target%cols);
  document.activeElement.classList.add('picked');
}
function dropItem(keep) {
  const pos=position();
  if(!keep){prefs[moving.key]=moving.old;prefs.recentApps=moving.recent;}
  moving=null;save();render();select(...pos);
}


function driveMenu(cancel) {
  if(!viewer) return welcome(true,cancel);
  const again=()=>driveMenu(cancel);
  const connect=()=>googleLogin({id:owner,youtube:!!viewer.youtube},again,viewer.drive&&!viewer.expired);
  const options=[[viewer.drive?'Restore layout':'Reconnect Google Drive',connect]];
  if(viewer.drive && !viewer.expired) options.push(['Back up layout',()=>prepareLayout(again)]);
  dialog('Google Drive',options,cancel,0,'Restore your saved layout, watchlist and likes. Back up layout saves the Home screen only.');
}
async function prepareLayout(cancel) {
  const run=++setupRun;
  const stop=()=>{++setupRun;GoogleTV.cancel();cancel();};
  const busy=()=>openFlow('modal',()=>{});
  busy();flowBack=stop;
  el(el(flow,'div','dialog'),'h2','','Checking Google Drive…');
  try {
    const remote=await GoogleTV.prepareBackup();
    if(run!==setupRun) return;
    const file=TVLayout.encode(prefs,Date.now(),all);
    const warning=remote.saved?'Replace your Simply TV layout from '+new Date(remote.saved).toLocaleDateString('en-GB')+' with this LG layout? This will change the layout other TVs can restore.':'Save the layout on this TV to your Google Drive?';
    const commit=async()=>{
      busy();
      el(el(flow,'div','dialog'),'h2','','Saving layout…');
      try {
        await GoogleTV.backupLayout(file,remote.version);
        if(run!==setupRun) return;
        prefs.layoutSaved=file.saved;save();cancel();notify('Layout saved to Google Drive.');
      } catch(e) {if(run===setupRun){cancel();notify(e.message);}}
    };
    dialog('Back up layout',[['Cancel',stop],[remote.saved?'Replace Drive backup':'Save to Drive',commit]],stop,0,warning+' Your watchlist, likes and sign-ins stay unchanged.');
  } catch(e) {if(run===setupRun){cancel();notify(e.message);}}
}


function missingApps(cancel,index=0) {
  const names={
    'com.amazon.bueller.music':'Amazon Music','com.amazon.bueller.photos':'Amazon Photos',
    'com.amazon.hedwig':'Fire TV Channels','com.amazon.tahoe':'Amazon Kids','com.amazon.spiderpork':'Amazon Luna',
    'com.esaba.downloader':'Downloader','com.edde746.plezy':'Plezy','com.spotify.tv.android':'Spotify',
    'uk.co.bbc.iplayer':'BBC iPlayer','uk.co.freeview.ch4_vod':'Channel 4','uk.co.freeview.itv':'ITVX',
    'com.plexapp.android':'Plex','com.amazon.firetv.youtube':'YouTube','org.xbmc.kodi':'Kodi'
  };
  const options=appList().missing.map((id,i)=>[names[id]||id,()=>{
    const resume=()=>missingApps(cancel,i);
    const store=catalogue.find(a=>a.key==='store');
    const choices=[['Back',resume]];
    if(store) choices.push(['Open Appstore',()=>launch(store)]);
    dialog(names[id]||id,choices,resume,0,'Simply TV couldn’t find a matching installed app. Check LG Apps for availability. Your Fire Stick selection stays in your layout.');
  }]);
  if(!options.length) return notify('All selected apps are available.');
  dialog('Unavailable apps',options,cancel,index,'These Fire Stick apps have no detected match on this LG.');
}
