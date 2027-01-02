'use strict';

// Keep Fire package names in the portable layout. Only this module knows LG's IDs.
window.Store=(()=>{
  const additional=[
    ['luna','Amazon Luna','com.amazon.luna'],
    ['uktv','U','com.fvp.uktv'],
    ['geforce','GeForce NOW','com.geforcenow.play'],
    ['boosteroid','Boosteroid TV','com.boosteroidtv.streaming'],
    ['gallery','Art Gallery','com.webos.app.igallery'],
    ['sports','Sports Alert','com.webos.app.sportsteamsettings'],
    ['radio','LG Radio+','com.twin.app.audiochannel'],
    ['lgmovies','LG Movies & TV','com.lgtvod.app'],
    ['gaming','LG Gaming Portal','com.twin.app.gamingportal'],
    ['discovery','discovery+','com.discovery.dplus'],
    ['pluto','Pluto TV','com.plutotv.app'],
    ['amazonMusic','Amazon Music','com.theadelab.amclient-lg'],
    ['appleMusic','Apple Music','com.apple.applemusic'],
    ['max','HBO Max','com.wbd.stream','com.hbo.hbomax'],
    ['britbox','BritBox','com.britbox.webos'],
    ['rakuten','Rakuten TV','ui30','com.rakuten.tv'],
    ['iplayerSounds','BBC Sounds','bbc.sounds','bbc.sounds.1.0'],
    ['lgchannels','LG Channels','lgchannels.uk','com.webos.app.lgchannels','lgchannels.gb'],
    ['mediaPlayer','Media Player','com.webos.app.mediadiscovery','com.webos.app.mediaplayer'],
    ['dashboard','Home Dashboard','com.webos.app.homeconnect']
  ];
  // LG says these system functions are launchable even when they have no
  // launcher entry. Don't probe them or re-import them from older inventories.
  const utilities=new Set(['recordings','scheduler','miracast','camera','tvuserguide']
    .map(id=>'com.webos.app.'+id));
  const aliases={
    itvhub:'itvx',itvx:'itvx',bbciplayer:'bbc',all4:'channel4',channel4:'channel4',my5:'channel5',
    channel5:'channel5',nowtv:'now',lgcontentstore:'store',lgapps:'store',apps:'store',
    amazonprimevideo:'prime',primevideo:'prime',amazonmusic:'amazonMusic',appletvplus:'appletv',
    appletv:'appletv',disneyplus:'disney',youtube:'youtube',bbciplayerwebapp:'bbc',
    bbciplayeruk:'bbc',bbciplayerbeta:'bbc',bbciplayer3:'bbc',paramountplus:'paramount',
    freeviewplay:'freeview',plex:'plex',tubi:'tubi',spotify:'spotify',netflix:'netflix'
  };
  function lineup(base,inventory) {
    const result=base.concat(additional).map(([key,name,...ids])=>({key,name,ids}));
    for(const row of inventory||[]) {
      if(!row || utilities.has(row.id) || typeof row.name!=='string' || !row.name.trim() ||
        !/^[a-z0-9._-]{1,128}$/i.test(row.id) || /^(uk\.plexpoint\.simplytv|com\.webos\.app\.hdmi\d|com\.webos\.app\.home$)/.test(row.id)) continue;
      const slug=s=>s.toLowerCase().replace(/\+/g,'plus').replace(/[^a-z0-9]/g,'');
      const key=slug(row.name);
      const known=result.find(t=>t.ids.includes(row.id))||result.find(t=>
        t.key!=='store' && (t.key===aliases[key] || slug(t.name)===key));
      if(known) {
        known.ids=[row.id].concat(known.ids.filter(id=>id!==row.id));
        known.verified=row.id;
      } else if(!/^com\.webos\.app\.(home|launcher|system|settings|hdmi|input|screensaver|notification|store|discovery|login|developer|password)/.test(row.id)) {
        result.push({key:'lg_'+row.id.replace(/[.-]/g,'_'),name:row.name.slice(0,64),ids:[row.id],verified:row.id});
      }
    }
    for(const item of result) {
      const info=(inventory||[]).find(row=>row.id===item.verified);
      if(info && typeof info.icon==='string' && /^[a-z0-9_.-]+\.(png|jpg|webp)$/i.test(info.icon)) {
        item.icon='icons/'+info.icon;
        if(typeof info.artwork==='string' && /\.(png|webp|svg)$/.test(info.artwork) &&
          info.artwork.slice(0,info.artwork.lastIndexOf('.'))===item.verified)
          item.artwork='hd/'+info.artwork;
        if(/^#[a-f0-9]{6}$/i.test(info.color)) item.color=info.color;
      }
    }
    return result;
  }
  const cacheKey='simply.tv.webos.inventory.v1';
  let pending, updating, lastCheck=0, returning=false, started=false;
  const absent=new Set();
  // Cache only device-wide launch IDs, never viewer choices or app metadata.
  // Treat the storage as untrusted. A cached ID must be one of this build's
  // allowed IDs for this exact tile. A new packaged app gets its own check.
  function seed() {
    const seen=new Map();
    try {
      const raw=localStorage.getItem(cacheKey);
      if(raw && raw.length<=65536) {
        const saved=JSON.parse(raw);
        if(Array.isArray(saved)) for(const row of saved) {
          if(Array.isArray(row) && row.length===3 && typeof row[0]==='string' && typeof row[1]==='string')
            seen.set(row[0],row);
        }
      }
    } catch(_) {}
    for(const item of all) {
      const row=seen.get(item.key);
      if(row && row[2]===(item.verified||'') && !row[1]) absent.add(item);
      else if(row && item.ids.includes(row[1])) item.id=row[1];
      else if(item.verified && item.ids.includes(item.verified)) item.id=item.verified;
    }
  }
  function remember() {
    const rows=[];
    for(const item of all) {
      if(item.id || (item.verified && absent.has(item))) rows.push([item.key,item.id||'',item.verified||'']);
    }
    try {
      const value=JSON.stringify(rows);
      if(localStorage.getItem(cacheKey)!==value) localStorage.setItem(cacheKey,value);
    } catch(_) {}
  }
  function start() {
    if(started) return;
    started=true;
    seed();
    // A new viewer can reach Choose apps and the Plex prompt immediately.
    // Begin checking those IDs during Welcome, without blocking its controls.
    if(!prefs.completed) {update(true);return;}
    // Give webOS a frame to paint the first usable screen before performing
    // any Luna requests. The app must not await these calls before PIN checks.
    const check=()=>setTimeout(()=>{
      if(!lastCheck && !updating && !document.hidden) update(true);
    },0);
    // A cached grid is ready for input. Avoid a burst of native app
    // checks while the opening mark is drawing on older TVs.
    requestAnimationFrame(()=>all.some(item=>item.id)?TVIntro.after(check):check());
  }
  function rememberLaunch(item) {
    if(item.key==='store') returning=true;
  }
  async function detect(item) {
    let uncertain=false;
    // Normally the last working alias answers immediately, so don't keep
    // probing several absent aliases every time the TV leaves standby.
    const ids=item.id && item.ids.includes(item.id) ? [item.id].concat(item.ids.filter(id=>id!==item.id)) : item.ids;
    for(const appId of ids) {
      const result=await request('getAppLoadStatus',{appId}).catch(()=>({}));
      if(result.exist===true) {
        absent.delete(item);
        item.id=appId;item.unknown=false;
        return;
      }
      if(result.exist!==false) {
        uncertain=true;
        if(item.id===appId) break;
      }
    }
    if(!uncertain) {absent.add(item);delete item.id;item.unknown=false;}
    else {
      item.unknown=true;
      if(!item.id && item.verified && !absent.has(item)) item.id=item.verified;
    }
  }
  function refresh(background=false) {
    if(pending) return pending;
    const before=new Set(all.filter(t=>t.id).map(t=>t.key));
    // Limit wake-up pressure on the LG application manager. If the entire
    // first batch times out, further checks can wait for resume/manual scan.
    let index=0, responses=0, misses=0;
    async function worker() {
      while(index<all.length) {
        if(background && (document.hidden || (!responses && misses>=4))) return;
        const item=all[index++];
        await detect(item);
        if(item.unknown) misses++;
        else responses++;
      }
    }
    pending=Promise.all(Array.from({length:background?4:10},worker)).then(()=>{
      lastCheck=Date.now();
      remember();
      if(typeof sharePanel==="function") sharePanel();
      const added=all.filter(t=>t.id && !before.has(t.key));
      const lost=all.filter(t=>!t.id && before.has(t.key));
      pending=null;
      return {added,lost};
    },e=>{pending=null;throw e;});
    return pending;
  }
  async function scan(done) {
    const previous=owner;
    const here=flow.firstElementChild;
    notify('Checking installed apps…');
    const {added,lost}=await refresh();
    if(owner!==previous || here!==flow.firstElementChild) return;
    if(added.length || lost.length) refreshNeeded=true;
    done();
    notify(added.length?'Added '+added.map(t=>t.name).join(', '):'Found '+catalogue.filter(t=>t.id).length+' apps on this TV.');
  }
  async function sync(silent) {
    const account=owner,changed=await refresh(true);
    if(!changed.added.length && !changed.lost.length) return;
    if(!ready || document.hidden || account!==owner || TVLock.locked() || !flow.hidden ||
       menu || detail || moving || ambientActive) {refreshNeeded=true;return;}
    const visible=changed.added.filter(t=>!prefs.lgHidden.includes(t.key));
    if(!silent && visible.length) notify('New in Apps · '+visible.map(t=>t.name).join(', '));
    const [r,c]=position(),key=rows[r] && rows[r].items[c] && rows[r].items[c].key;
    const settings=document.activeElement===byId('settings');
    render();
    if(settings) focusOn(byId('settings'));
    else {
      const target=key?rows.findIndex(row=>row.items.some(t=>t.key===key)):-1;
      if(target>=0) select(target,rows[target].items.findIndex(t=>t.key===key));
      else select(Math.min(r,rows.length-1),c);
    }
    if(visible.some(item=>!/^hdmi\d+$/.test(item.key))) loadMedia();
  }
  function update(silent) {
    if(!updating) updating=sync(silent).finally(()=>{updating=null;});
    return updating;
  }
  async function resume() {
    if(!ready || document.hidden) return;
    if(!returning && (updating || Date.now()-lastCheck<20000)) return updating;
    const fromStore=returning;
    returning=false;
    // A scan started before the store opened may have missed an installation.
    if(fromStore && (updating || pending)) await (updating || pending);
    if(!document.hidden) return update(false);
  }
  // The TV supplies square icons and matching tile colours. A few wordmarks
  // have generous solid margins above and below. Fit those to a 16:9 tile
  // using only the spare background, without stretching or redrawing the mark.
  const artworkHeight={
    youtube:143,netflix:151,plex:141,prime:111,bbc:148,iplayerSounds:148,appletv:140,
    disney:131,itvx:146,tubi:139,geforce:131,rakuten:146,lg_chilieu:135,
    store:121,browser:120,dashboard:120,mediaPlayer:120,sports:120,gallery:120
  };
  // Local setup artwork is only used if the LG app has no working icon.
  const fallback={
    discovery:['#091745',88,'jpg'],pluto:['#fef200',88,'jpg'],max:['#05060e',88,'jpg'],
    amazonMusic:['#35dde6',88,'jpg'],appleMusic:['#f6f6f7',88,'jpg'],
    crunchyroll:['#fe5e00',88,'jpg'],britbox:['#00182c',88,'jpg'],
    appletv:['#171717',179],bbc:['#000000',100],channel4:['#aaeb89',100],channel5:['#12253f',100],
    disney:['#054553',179],itvx:['#e3ee6b',150],netflix:['#ffffff',151],now:['#054a4f',179],
    paramount:['#0064ff',128],plex:['#000000',116],prime:['#0578ff',111],spotify:['#1ed760',100],
    tubi:['#45009d',179],twitch:['#000000',100],youtube:['#ffffff',100]
  };
  function title(face,item) {
    const container=face.parentElement;
    function label() {
      container.classList.remove('fromLG','fromSetup');
      container.classList.add('lgApp');
      face.textContent='';
      const text=el(face,'span','nativeName',item.name);
      if(item.name.length>15) text.style.fontSize='.72em';
    }
    function image(src,color,height,lg,sharp=false) {
      container.classList.remove('lgApp','fromLG','fromSetup');
      container.classList.toggle('highRes',sharp);
      container.classList.add(lg?'fromLG':'fromSetup');
      face.style.setProperty('--appColor',color);
      face.style.setProperty('--artHeight',height+'%');
      face.textContent='';
      const img=el(face,'img','tvIcon');
      img.alt='';
      img.onerror=()=>{
        if(img.parentNode!==face) return;
        if(sharp) original();else if(lg) setup();else label();
      };
      img.src=src;
    }
    function setup() {
      if(!Object.prototype.hasOwnProperty.call(fallback,item.key)) return label();
      const [color,height,ext='webp']=fallback[item.key];
      image('setup/'+item.key+'.'+ext,color,height,false);
    }
    const color=/^#[a-f0-9]{6}$/i.test(item.color)?item.color:'#242731';
    function original() {
      image(item.icon,color,artworkHeight[item.key]||100,true);
    }
    if(typeof item.icon!=='string' || !/^icons\/[a-z0-9_.-]+\.(png|jpg|webp)$/i.test(item.icon)) return setup();
    if(item.artwork && (!item.id || item.id===item.verified)) {
      image(item.artwork,item.key==='lgchannels'?'#fd322e':color,100,true,true);
    } else original();
  }
  function unavailable() {
    rememberPage();
    dialog('Appstore',[
      ['Check again',async()=>{
        const store=catalogue.find(a=>a.key==='store');
        await detect(store);
        if(store.id) {returnToPage();launch(store);}
        else notify('Open Apps from LG Home to install an app.');
      }],
      ['Back',returnToPage]
    ],returnToPage,0,'LG Apps isn’t responding. Press Home on your LG remote, choose Apps and install the app there. Simply TV checks for new apps when you return.');
  }
  return {lineup,start,detect,refresh,scan,resume,rememberLaunch,title,unavailable};
})();
