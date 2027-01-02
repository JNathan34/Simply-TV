'use strict';

const artTargets=new Set();
let artPruneQueued=false;
function lockedForArt() {return window.TVLock && window.TVLock.locked();}
function clearArt(el) {
  const loader=el.artLoader;
  if(loader) {
    loader.onload=loader.onerror=null;
    loader.removeAttribute('src');
    el.artLoader=null;
  }
  el.artGeneration=(el.artGeneration||0)+1;
  el.artKey='';
  el.style.backgroundImage='';
  artTargets.delete(el);
}
function releaseCard(el) {
  clearArt(el);
  // An evicted logo's object URL cannot be reused by a detached cached tab.
  const card=el.parentElement;
  if(!card || !card.classList.contains('card')) return;
  const logo=card.querySelector('.titleLogo');
  if(!logo) return;
  logo.onload=null;
  logo.removeAttribute('src');
  logo.remove();
  const label=card.querySelector('strong');
  if(label) label.hidden=false;
}

// Display objects follow Title.java. Authentication and connection details stay
// inside this module and are never embedded in a title, artwork URL or backup.
const Plex = (() => {
  const API = 'https://plex.tv/api/v2/';
  const MAZE = 'https://api.tvmaze.com/';
  const emptyPlex = () => ({watching:[], recent:[], movies:[], shows:[], rated:[], picks:[]});
  const blank = () => Object.assign(emptyPlex(), {features:[], guide:[], providers:{}});
  let session=0, profile='guest', account=null, server=null, persisted=false;
  let shelves=blank(), titles=[], pending=0;
  const images=new Map(), requests=new Map(), imageQueue=[], fetches=new Set(), artCache=new Map();
  const always=()=>false;
  // Several shelf items can share a still. A single detached consumer must
  // never cancel another card's download or release its current blob URL.
  function inUse(task) {
    for(const skip of task.consumers) if(skip()) task.consumers.delete(skip);
    return task.consumers.size>0;
  }
  const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
  const list=a=>Array.isArray(a)?a:[];
  const text=s=>typeof s==='string'?s.trim().replace(/\s+/g,' '):'';
  const words=(...parts)=>parts.filter(Boolean).join('   •   ');
  const path=s=>typeof s==='string' && /^\/library\/[\w./-]+$/.test(s) && !s.includes('..')?s:'';
  const digits=s=>/^\d+$/.test(String(s));
  const publicImage=s=>typeof s==='string' && /^https:\/\/static\.tvmaze\.com\/uploads\/images\/[\w/-]+\.(?:jpg|jpeg|png|webp)$/i.test(s)?s:'';
  function distinct(items,limit=1000,field='key') {
    const seen=new Set(), result=[];
    for(const item of items) {
      if(!item || !item[field] || seen.has(item[field])) continue;
      seen.add(item[field]); result.push(item);
      if(result.length>=limit) break;
    }
    return result;
  }
  function duration(n) {
    if(!n) return '';
    return n<60?n+' min':Math.floor(n/60)+' hr'+(n%60?' '+n%60+' min':'');
  }
  function blurb(t) {
    const tag=text(t.tagline);
    const body=tag.length>=12&&tag.length<=90?tag:t.summary||t.sub||t.name;
    const end=body.indexOf('. ');
    return end>26?body.slice(0,end+1):body;
  }

  // Store the account authorization, client ID and last route fingerprint using a
  // non-exportable device-local key per viewer. In runtimes without durable
  // CryptoKey support, a newly linked account remains in memory only.
  function storage(id,op,value,run=session) {
    return new Promise((resolve,reject)=>{
      const open=indexedDB.open('simply.plex.v1',1);
      open.onupgradeneeded=()=>open.result.createObjectStore('links');
      open.onblocked=open.onerror=()=>reject(new Error('Storage unavailable'));
      open.onsuccess=()=>{
        const db=open.result;
        if(op==='put' && run!==session) {db.close();reject(new Error('Profile changed'));return;}
        try {
          const tx=db.transaction('links',op==='get'?'readonly':'readwrite');
          const store=tx.objectStore('links');
          const req=op==='put'?store.put(value,id):store[op](id);
          tx.oncomplete=()=>resolve(req.result);
          tx.onabort=()=>reject(new Error('Storage operation failed'));
        } catch(err) {reject(err);}
        finally {db.close();}
      };
    });
  }
  const cipher=(id,iv)=>({name:'AES-GCM',iv,additionalData:new TextEncoder().encode(id)});
  async function remember(id,link,run) {
    const key=await crypto.subtle.generateKey({name:'AES-GCM',length:256},false,['encrypt','decrypt']);
    const iv=crypto.getRandomValues(new Uint8Array(12));
    const bytes=new TextEncoder().encode(JSON.stringify(link));
    const sealed=await crypto.subtle.encrypt(cipher(id,iv),key,bytes);
    if(run!==session) return false;
    await storage(id,'put',{key,iv,sealed},run);
    return true;
  }
  async function recall(id) {
    const row=await storage(id,'get');
    if(!row) return null;
    const data=await crypto.subtle.decrypt(cipher(id,row.iv),row.key,row.sealed);
    const saved=JSON.parse(new TextDecoder().decode(data));
    return saved && saved.client && saved.token?saved:null;
  }
  function serviceFailure(status=0) {
    const error=Error('Service unavailable');
    error.denied=status===401 || status===403;
    error.transient=!status || status===408 || (status>=500 && status<600);
    return error;
  }
  async function fetchData(url,link,options={}) {
    const controller=new AbortController();
    const timeout=setTimeout(()=>controller.abort(),options.timeout||7000);
    if(options.group) options.group.add(controller);
    fetches.add(controller);
    const headers={Accept:options.image?'image/*':'application/json'};
    if(link) {
      headers['X-Plex-Client-Identifier']=link.client;
      headers['X-Plex-Product']='Simply TV';
      headers['X-Plex-Version']='0.3.2';
      headers['X-Plex-Platform']='webOS';
      headers['X-Plex-Device-Name']='LG TV';
      if(link.token) headers['X-Plex-Token']=link.token;
    }
    try {
      let res;
      try {
        res=await fetch(url,{method:options.method||'GET',headers,credentials:'omit',
          cache:link?'no-store':'default',redirect:'error',signal:controller.signal});
      } catch(_) {throw serviceFailure();}
      if(!res.ok) throw serviceFailure(res.status);
      if(options.image) {
        if(res.headers && Number(res.headers.get('content-length'))>5000000) {
          controller.abort();throw Error('Unsupported image');
        }
        const blob=await res.blob();
        if(!/^image\/(?:png|jpeg|webp)$/i.test(blob.type)||blob.size>5000000) throw Error('Unsupported image');
        return blob;
      }
      try {return await res.json();}
      catch(err) {
        if(err.name==='AbortError'||err.name==='TypeError') throw serviceFailure();
        throw err;
      }
    } finally {
      clearTimeout(timeout);
      fetches.delete(controller);
      if(options.group) options.group.delete(controller);
    }
  }

  function plexTitle(m,serverID) {
    if(!m || !digits(m.ratingKey) || !text(m.title) || !['movie','episode','season','show'].includes(m.type)) return null;
    const tags=(name,n)=>list(m[name]).slice(0,n).map(g=>text(g.tag)).filter(Boolean).join(', ');
    const t={origin:0,server:serverID,id:String(m.ratingKey),source:'Plex',provider:'Plex',app:'plex',
      section:String(m.librarySectionID||''),name:text(m.title),summary:text(m.summary),kind:m.type,
      episode:m.type==='episode',year:String(m.year||''),rating:text(m.contentRating).toUpperCase(),
      runtime:Math.floor(Number(m.duration||0)/60000),genre:tags('Genre',3),cast:tags('Role',4),
      score:Number(m.audienceRating||m.rating||0),tagline:text(m.tagline),season:'',
      art:path(m.art)||path(m.grandparentArt)||path(m.parentArt),thumb:path(m.thumb),logo:'',
      progress:m.duration>0?Math.max(0,Math.min(1,(m.viewOffset||0)/m.duration)):0};
    for(const image of list(m.Image)) {
      if(!t.logo && image.type==='clearLogo') t.logo=path(image.url);
      if(!t.art && ['background','coverArt'].includes(image.type)) t.art=path(image.url);
    }
    if(t.episode) {
      t.season='S'+(m.parentIndex||0)+' E'+(m.index||0)+'   '+t.name;
      t.name=text(m.grandparentTitle)||t.name;
    } else if(m.type==='season') {
      t.season=t.name;
      t.name=text(m.parentTitle)||t.name;
      if(digits(m.parentRatingKey)) t.id=String(m.parentRatingKey);
      t.kind='show';
    }
    t.key='0:'+serverID+':'+t.id;
    t.sub=words(t.season,t.episode?'':t.year,t.rating,t.episode||t.kind==='movie'?duration(t.runtime):'',t.genre);
    t.line=blurb(t);
    return t;
  }
  const pageSize='?X-Plex-Container-Start=0&X-Plex-Container-Size=72';
  async function browse(link,run,recent,partial) {
    const deadline=Date.now()+4500;
    function available() {if(run!==session) throw Error('Profile changed');}
    async function container(route) {
      available();
      const remaining=deadline-Date.now();
      if(remaining<100) throw Error('Refresh timed out');
      const response=await fetchData(link.uri+route,link,{timeout:remaining});
      return response.MediaContainer||{};
    }
    const metadata=c=>list(c.Metadata).map(m=>plexTitle(m,link.id)).filter(Boolean);
    const rows=emptyPlex();
    rows.recent=recent;
    const tasks=[
      (async()=>{
        const resume=await container('/hubs/continueWatching/items'+pageSize)
          .catch(()=>container('/library/onDeck'+pageSize)).catch(()=>({}));
        rows.watching=metadata(resume);
        if(partial && rows.watching.length) partial(link,{watching:rows.watching});
      })(),
      (async()=>{
        const sections=list((await container('/library/sections').catch(()=>({}))).Directory)
          .filter(d=>digits(d.key) && ['movie','show'].includes(d.type));
        const main=sections.find(d=>d.type==='movie' && /^(movies|films)$/i.test(d.title))||sections.find(d=>d.type==='movie');
        if(main) sections.unshift(sections.splice(sections.indexOf(main),1)[0]);
        // A bounded selection of the main video libraries keeps LG startup and
        // artwork memory under control. No requests for music, photos or Live TV.
        const hubs=main?container('/hubs/sections/'+main.key+'?count=12&includeStations=0').catch(()=>({})):{};
        const collections=await Promise.all(sections.slice(0,6).map(async section=>{
          const route='/library/sections/'+section.key+'/all?X-Plex-Container-Start=0&';
          const query=(sort,size)=>container(route+'sort='+sort+'%3Adesc&X-Plex-Container-Size='+size)
            .then(metadata).catch(()=>[]);
          const additions=query('addedAt',48), ratings=query('rating',24);
          const added=await additions;
          if(partial && added.length && section===sections.find(s=>s.type===section.type)) {
            partial(link,section.type==='movie'?{movies:added}:{shows:added});
          }
          return {section,added,best:await ratings};
        }));
        for(const {section,added,best} of collections) {
          const dest=section.type==='movie'?rows.movies:rows.shows;
          for(const t of added) if(dest.length<72) {t.section=String(section.key);dest.push(t);}
          rows.rated.push(...best);
        }
        if(main) {
          for(const hub of list((await hubs).Hub)) {
            if(!/trending|popular|most watched|most played|top.?rated|highly rated|recently.?released|new releases/i.test(hub.hubIdentifier+' '+hub.title)) continue;
            rows.picks.push(...metadata(hub).filter(t=>t.kind==='movie' && (!t.section || t.section===String(main.key))));
          }
        }
      })()
    ];
    await Promise.all(tasks);
    available();
    if(!rows.movies.length) rows.movies=rows.recent.filter(t=>t.kind==='movie');
    if(!rows.shows.length) rows.shows=rows.recent.filter(t=>t.kind==='show');
    rows.rated=distinct(rows.rated.sort((a,b)=>b.score-a.score),48);
    rows.picks=distinct(rows.picks.concat(rows.movies,rows.rated).filter(t=>t.art && t.kind==='movie'),32,'name');
    if(!rows.recent.length&&!rows.movies.length&&!rows.shows.length&&!rows.watching.length) throw Error('No video titles available');
    return rows;
  }

  // A TV browser cannot override DNS or inspect the Android interface list.
  // Keep the original certificate hostname. Only use endpoints freshly
  // advertised by this account, including when a saved route is available.
  async function fingerprint(link) {
    try {
      const input=new TextEncoder().encode(link.id+'\n'+link.uri);
      const hash=await crypto.subtle.digest('SHA-256',input);
      return btoa(String.fromCharCode(...new Uint8Array(hash)));
    } catch(_) {return '';}
  }
  function rank(connection) {
    if(connection.relay) return 4;
    if(!connection.local) return 3;
    const address=connection.address||new URL(connection.uri).hostname.split('.')[0].replace(/-/g,'.');
    if(/^192\.168\./.test(address)) return 1;
    // A container server can advertise dozens of isolated bridge networks.
    if(/^172\.(1[6-9]|2[0-9]|3[01])\./.test(address)) return 5;
    return 2;
  }
  async function candidates(resources,saved) {
    const links=[], seen=new Set();
    for(const r of list(resources)) {
      if(!r || !String(r.provides).split(',').includes('server') || !r.clientIdentifier || !r.accessToken) continue;
      for(const c of list(r.connections)) {
        if(!c || !/^https:\/\/(?:[a-z0-9-]+\.)+plex\.direct(?::[0-9]{1,5})?$/i.test(c.uri)) continue;
        if(seen.has(c.uri)) continue;
        seen.add(c.uri);
        const link={uri:c.uri,client:saved.client,token:r.accessToken,id:r.clientIdentifier};
        links.push({link,priority:rank(c),owned:!!r.owned});
      }
    }
    if(saved.route) {
      await Promise.all(links.map(async item=>{
        if(await fingerprint(item.link)===saved.route) item.priority=0;
      }));
    }
    links.sort((a,b)=>a.priority-b.priority||Number(b.owned)-Number(a.owned));
    // Start one likely LAN path, a public path and a relay before exhausting
    // multiple interfaces of the same kind. Keep a known-good path first.
    const order=[];
    function take(match) {
      const i=links.findIndex(match);
      if(i>=0) order.push(links.splice(i,1)[0]);
    }
    take(t=>t.priority===0);
    take(t=>t.priority<=2);
    take(t=>t.priority===3);
    take(t=>t.priority===4);
    return order.concat(links);
  }
  function discover(routes,run) {
    return new Promise((resolve,reject)=>{
      const group=new Set();
      let stopped=false, workers=Math.min(3,routes.length), cursor=0;
      let temporary=false,denied=false;
      const deadline=setTimeout(()=>finish(null,true),9000);
      function finish(result,expired=false) {
        if(stopped) return;
        stopped=true;
        clearTimeout(deadline);
        group.forEach(controller=>controller.abort());
        if(result) resolve(result);
        else if((temporary || expired) && !denied) reject(serviceFailure());
        else reject(Error('No accessible Plex video library'));
      }
      async function worker(index) {
        if(index) await delay(index*320);
        while(!stopped && run===session && cursor<routes.length) {
          const {link,priority}=routes[cursor++];
          try {
            const timeout=priority===5?1700:priority===1?2400:3500;
            const response=await fetchData(link.uri+'/library/recentlyAdded'+pageSize,link,{group,timeout});
            if(stopped || run!==session) break;
            const container=response.MediaContainer;
            if(!container) continue;
            const recent=list(container.Metadata).map(m=>plexTitle(m,link.id)).filter(Boolean);
            if(!recent.length) {
              const data=await fetchData(link.uri+'/library/sections',link,{group,timeout});
              if(!list(data.MediaContainer.Directory).some(d=>['movie','show'].includes(d.type))) continue;
            }
            if(run===session) finish({link,recent});
          } catch(err) {
            if(err.denied) denied=true;
            if(err.transient) temporary=true;
          }
        }
        if(--workers===0) finish();
      }
      if(!workers) finish();
      for(let i=0;i<workers;i++) worker(i);
    });
  }
  async function findServer(saved,run,status=()=>{},partial) {
    const resources=await fetchData(API+'resources?includeHttps=1&includeRelay=1',saved,{timeout:5500});
    if(run!==session) return null;
    const routes=await candidates(resources,saved);
    if(run!==session) return null;
    const {link,recent}=await discover(routes,run);
    if(run!==session) return null;
    status('Loading your Plex titles…');
    if(run!==session) return null;
    if(partial && recent.length) partial(link,{
      recent,movies:recent.filter(t=>t.kind==='movie'),shows:recent.filter(t=>t.kind==='show')
    });
    const route=await fingerprint(link);
    if(run!==session) return null;
    if(route && saved.route!==route) {
      saved.route=route;
      const written=await remember(profile,saved,run).catch(()=>false);
      if(run!==session) return null;
      if(written) persisted=true;
    }
    const rows=await browse(link,run,recent,partial);
    return run===session?{rows,link}:null;
  }

  // ServiceData.java and Discover.java use GB listings and UK or worldwide
  // streamers. A channel in the schedule does not imply a subscription.
  const services=[
    ['bbc',/^BBC(?: |$)/i],['itvx',/^ITV(?: |[1-4]$|Be$|X$|$)/i],
    ['channel4',/^(Channel 4|More4|E4|Film4|4seven)$/i],
    ['channel5',/^(Channel 5|5|5USA|5Star|5Action)$/i],
    ['netflix',/^Netflix$/i],['prime',/^(Amazon )?Prime Video$/i],
    ['disney',/^Disney\+$/i],['appletv',/^Apple TV\+?$/i],['paramount',/^Paramount\+$/i],
    ['now',/^NOW$/i],['tubi',/^Tubi$/i],['crunchyroll',/^Crunchyroll$/i]
  ];
  function service(name) {
    const pair=services.find(pair=>pair[1].test(name));
    return pair?pair[0]:'';
  }
  function plain(value) {
    const entity={quot:'"',apos:"'",'#39':"'",nbsp:' ',amp:'&',lt:'<',gt:'>'};
    return text(text(value).replace(/<[^>]*>/g,' ').replace(/&(quot|apos|#39|nbsp|amp|lt|gt);/g,(_,key)=>entity[key]));
  }
  function programme(ep,web,lookup=false) {
    const show=web?ep._embedded && ep._embedded.show:ep.show;
    if(!show || !(show.id>0) || !digits(show.id) || !text(show.name)) return null;
    const station=web?show.webChannel:show.network;
    if(!station || (station.country && station.country.code!=='GB')) return null;
    const name=text(station.name), app=service(name);
    const air=lookup?0:Date.parse(ep.airstamp);
    if((!air && !lookup) || ((web || lookup) && !app)) return null;
    const id=String(show.id), image=ep.image||{}, poster=show.image||{};
    const t={origin:2,server:'',id,key:'2::'+id,kind:'show',name:text(show.name),feed:'TVmaze',
      source:name,provider:name,app:web||lookup?app:'live',progress:0,genre:list(show.genres).join(', '),
      year:text(show.premiered).slice(0,4),air,runtime:Number(ep.runtime||0),season:text(ep.airtime),
      summary:plain(ep.summary||show.summary),art:publicImage(image.original)||publicImage(image.medium),
      smallArt:publicImage(image.medium),
      thumb:publicImage(poster.medium)||publicImage(poster.original),logo:'',rating:''};
    const match=app==='netflix' && /^https:\/\/(?:www\.)?netflix\.com\/(?:[a-z]{2}(?:-[a-z]{2})?\/)?title\/(\d{5,12})\/?(?:[?#].*)?$/i.exec(show.officialSite);
    if(match) t.streamId=match[1];
    if(id==='53870'&&!t.art) t.art='https://static.tvmaze.com/uploads/images/original_untouched/333/834812.jpg';
    t.sub=words(lookup?t.year:t.season,name,t.genre);
    t.line=blurb(t);
    return t;
  }

  // Pace schedule and image lookups together. Prefer the active screen when
  // many cards have just been removed and a fresh listing request arrives.
  const schedules=new Map(), mazeQueue=[];
  let mazeTimer;
  function advanceMaze() {
    mazeTimer=undefined;
    while(mazeQueue.length) {
      const job=mazeQueue.shift();
      if(job.run!==session || job.skip()) {job.resolve([]);continue;}
      fetchData(MAZE+job.route,null,{timeout:5000,group:job.group}).then(list).then(job.resolve,job.reject);
      mazeTimer=setTimeout(advanceMaze,620);
      break;
    }
  }
  function maze(route,run,skip=always,priority=false,group) {
    return new Promise((resolve,reject)=>{
      const job={route,resolve,reject,skip,run,group};
      if(priority==='listing') {
        // Keep today's schedule ahead of yesterday's catch-up and artwork.
        let i=0;
        while(i<mazeQueue.length && mazeQueue[i].route.startsWith('schedule')) i++;
        mazeQueue.splice(i,0,job);
      } else mazeQueue[priority?'unshift':'push'](job);
      if(!mazeTimer) mazeTimer=setTimeout(advanceMaze,0);
    });
  }
  async function listings(date,web,run) {
    const route='schedule'+(web?'/web?date=':'?country=GB&date=')+date;
    const cached=schedules.get(route);
    if(cached && Date.now()-cached.saved<30*60000) return cached.items;
    try {
      const data=await maze(route,run,undefined,'listing');
      if(run!==session) return [];
      const items=data.map(ep=>programme(ep,web)).filter(Boolean);
      if(run===session) {
        if(schedules.size>=12) schedules.delete(schedules.keys().next().value);
        schedules.set(route,{items,saved:Date.now()});
      }
      return items;
    } catch(_) {return cached?cached.items:[];}
  }
  async function schedule(options,run,partial) {
    const today=new Date().toLocaleDateString('en-GB',{timeZone:'Europe/London'}).split('/').reverse().join('-');
    const previous=new Date(Date.parse(today)-86400000).toISOString().slice(0,10);
    const enabled=app=>options.services!==false && (!Array.isArray(options.apps)||options.apps.includes(app));
    const catchUp=services.slice(0,4).some(pair=>enabled(pair[0]));
    const streaming=services.slice(4).some(pair=>enabled(pair[0]));
    const dates=new Intl.DateTimeFormat('en-GB',{timeZone:'Europe/London',day:'numeric',month:'short'});
    const pages=[[],[],[],[]];
    const jobs=[];
    function add(i,date,web) {
      jobs.push(listings(date,web,run).then(items=>{
        pages[i]=items;
        if(partial && items.length && run===session) partial(()=>scheduleRows(pages,options,enabled,dates));
      }));
    }
    if(options.guide!==false||catchUp) add(0,today,false);
    if(streaming) add(1,today,true);
    if(catchUp) add(2,previous,false);
    if(streaming) add(3,previous,true);
    await Promise.all(jobs);
    return scheduleRows(pages,options,enabled,dates);
  }
  function scheduleRows([tv,web,tvPast,webPast],options,enabled,dates) {
    const now=Date.now(), providers={};
    const order=t=>t.air+(t.air+Math.max(30,t.runtime)*60000<now?86400000:0);
    const guide=options.guide===false?[]:distinct(tv.slice().sort((a,b)=>order(a)-order(b)),32);
    for(const t of web.concat(webPast,tv,tvPast).sort((a,b)=>b.air-a.air)) {
      const app=t.app==='live'?service(t.provider):t.app;
      if(!app||!enabled(app)||t.air>now) continue;
      const row=providers[app]||(providers[app]=[]);
      if(row.length>=14 || row.some(other=>other.key===t.key)) continue;
      const season=dates.format(t.air);
      row.push(Object.assign({},t,{app,season,sub:words(season,t.provider,t.genre)}));
    }
    return {guide,providers};
  }

  // GuideSearch only sends a title to TVmaze on an explicit opt-in submit.
  async function search(query,options={}) {
    const term=text(query).slice(0,160), link=server, run=session;
    if(!term) return [];
    const encoded=new URLSearchParams({q:term}).toString().slice(2);
    const privateTitles=link && options.plex!==false?
      fetchData(link.uri+'/search?query='+encoded+'&X-Plex-Container-Size=40',link)
        .then(response=>list(response.MediaContainer.Metadata).map(m=>plexTitle(m,link.id))).catch(()=>[]):[];
    const publicShows=options.guide===true && term.length>=2?
      maze('search/shows?q='+encoded,run,undefined,true).then(result=>{
        const normalize=s=>text(s).toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'')
          .replace(/&/g,' and ').replace(/[^a-z0-9]+/g,' ').trim();
        const needle=normalize(term);
        return result.slice(0,15).map(({show})=>{
          const name=normalize(show && show.name);
          if(!name || !needle || (!name.includes(needle) &&
            !needle.split(' ').every(word=>name.split(' ').includes(word)))) return null;
          const t=show.webChannel?programme({_embedded:{show}},true,true):programme({show},false,true);
          return t && (!Array.isArray(options.apps) || options.apps.includes(t.app))?t:null;
        });
      }).catch(()=>[]):[];
    const [local,online]=await Promise.all([privateTitles,publicShows]);
    return run===session?distinct(local.concat(online)):[];
  }
  async function details(item) {
    const link=server, run=session;
    if(!item || !link || item.app!=='plex' || item.server!==link.id || !digits(item.id)) return item;
    try {
      const data=await fetchData(link.uri+'/library/metadata/'+item.id+'?includeRelated=1',link);
      if(run!==session || link!==server) return item;
      const meta=list(data.MediaContainer.Metadata).find(m=>String(m.ratingKey)===String(item.id));
      const full=plexTitle(meta,link.id);
      if(!full) return item;
      const related=[];
      for(const hub of list(meta.Related && meta.Related.Hub)) {
        for(const m of list(hub.Metadata)) related.push(plexTitle(m,link.id));
      }
      full.related=distinct(related.filter(t=>t && t.key!==full.key),20);
      return full;
    } catch(_) {return item;}
  }

  function background(images,logo) {
    let best='', quality=-Infinity;
    for(const image of images) {
      if(logo?image.type!=='typography':!['background','banner'].includes(image.type)) continue;
      const file=image.resolutions && image.resolutions.original;
      if(!file || !publicImage(file.url) || (logo?!/\.(png|webp)$/i.test(file.url):file.width<360)) continue;
      const ratio=file.width/file.height;
      if(ratio<1.3 || ratio>2.85) continue;
      const score=Math.min(file.width,1920)-800*Math.abs(ratio-16/9)-(file.width>2800?350:0)
        +(image.main?25:0)-(image.type==='banner'?2100:0);
      if(score>quality) {quality=score;best=file.url;}
    }
    return best;
  }
  async function guideArt(t,large,skip) {
    const current=(!large && publicImage(t.smallArt)) || publicImage(t.art);
    if(!digits(t.id) || (current&&!large)) return current||publicImage(t.thumb);
    if(skip()) return '';
    const run=session;
    const route='shows/'+t.id+'/images';
    let task=artCache.get(t.id);
    if(!task) {
      task={consumers:new Set([skip]),group:new Set()};
      task.promise=maze(route,run,()=>!inUse(task),large,task.group).catch(()=>[]).then(data=>{
        task.consumers.clear();
        task.done=true;
        if(!data.length && artCache.get(t.id)===task) artCache.delete(t.id);
        return {art:background(data,false),logo:background(data,true)};
      });
      if(artCache.size>=160) artCache.delete(artCache.keys().next().value);
      artCache.set(t.id,task);
    } else if(!task.done) {
      task.consumers.add(skip);
      const position=mazeQueue.findIndex(job=>job.route===route);
      if(large && position>0) mazeQueue.unshift(mazeQueue.splice(position,1)[0]);
    }
    const extra=await task.promise;
    if(run!==session || skip()) return '';
    if(extra.logo) t.logo=extra.logo;
    return extra.art||current||publicImage(t.thumb);
  }

  // Fetch Plex artwork as authenticated blobs. Only Plex-supplied HTTPS
  // connections and paths belonging to the linked server are acceptable.
  // Evict reusable artwork first. A URL still assigned to a live card or
  // logo stays pinned until its final consumer has gone away.
  function trimImages(protect) {
    let bytes=0, heroes=0;
    for(const entry of images.values()) {
      bytes+=entry.bytes;
      if(entry.hero) heroes++;
    }
    for(const [url,entry] of images) {
      const overBudget=images.size>72 || bytes>16*1024*1024;
      if(!overBudget && heroes<=4) break;
      if(entry===protect || (!overBudget && !entry.hero) || inUse(entry)) continue;
      images.delete(url);
      bytes-=entry.bytes;
      if(entry.hero) heroes--;
      revoke(entry.src);
    }
  }
  function pruneImages() {
    for(const el of artTargets) if(!el.isConnected) releaseCard(el);
    for(const [url,task] of requests) if(!inUse(task)) {
      requests.delete(url);
      task.group.forEach(controller=>controller.abort());
      task.resolve('');
    }
    for(const [id,task] of artCache) if(!task.done && !inUse(task)) {
      artCache.delete(id);
      task.group.forEach(controller=>controller.abort());
    }
    for(let i=imageQueue.length-1;i>=0;i--) {
      if(!imageQueue[i].consumers.size) imageQueue.splice(i,1);
    }
    for(let i=mazeQueue.length-1;i>=0;i--) {
      if(mazeQueue[i].group && mazeQueue[i].skip()) mazeQueue.splice(i,1)[0].resolve([]);
    }
    for(const entry of images.values()) inUse(entry);
    trimImages();
  }
  function drainImages() {
    while(pending<4 && imageQueue.length) {
      const task=imageQueue.shift();
      if(task.run!==session || task.link!==server || !inUse(task)) {task.resolve('');continue;}
      pending++;
      fetchData(task.url,task.link,{image:true,group:task.group}).catch(()=>null).then(blob=>{
        pending--;
        task.resolve(blob);
        drainImages();
      });
    }
  }
  function privateArt(t,large,logo,skip) {
    if(!server || t.server!==server.id || skip()) return '';
    const file=logo?path(t.logo):path(t.art)||path(t.thumb);
    if(!file) return '';
    const size=logo?'width=650&height=250':large?'width=1920&height=1080':'width=480&height=270';
    const url=server.uri+'/photo/:/transcode?'+size+'&minSize='+(logo?0:1)+'&url='+encodeURIComponent(file);
    if(images.has(url)) {
      const entry=images.get(url);
      if(skip!==always) entry.consumers.add(skip);
      images.delete(url);
      images.set(url,entry);
      return entry.src;
    }
    if(requests.has(url)) {
      const task=requests.get(url);
      task.consumers.add(skip);
      return task.promise.then(src=>skip()?'':src);
    }
    const task={url,link:server,run:session,consumers:new Set([skip]),group:new Set()};
    task.promise=new Promise(resolve=>{task.resolve=resolve;}).then(blob=>{
      if(requests.get(url)===task) requests.delete(url);
      if(!blob || task.run!==session || task.link!==server || !inUse(task)) return '';
      task.consumers.delete(always);
      const src=URL.createObjectURL(blob);
      const entry={src,bytes:blob.size,hero:large&&!logo,consumers:task.consumers};
      images.set(url,entry);
      trimImages(entry);
      return src;
    });
    requests.set(url,task);
    imageQueue[large&&!logo?'unshift':'push'](task);
    Promise.resolve().then(drainImages);
    return task.promise.then(src=>skip()?'':src);
  }
  function revoke(src) {if(src) URL.revokeObjectURL(src);}
  function clearImages() {
    images.forEach(entry=>revoke(entry.src));
    images.clear();
  }
  function photo(src) {
    return typeof src==='string' && src.length<2048 &&
      /^https:\/\/(?:[a-z0-9-]+\.)+(?:ggpht\.com|googleusercontent\.com|ytimg\.com)\/[\w.=/+?&%~-]+$/i.test(src)?src:'';
  }
  function video(t) {return (t.origin===1 || t.app==='youtube') && /^[\w-]{11}$/.test(t.id||'');}
  function params(t) {
    return t && video(t)?{contentTarget:'v='+t.id}:{};
  }
  function preview(t,large) {
    if(!t || t.app==='plex' || t.origin===0) return '';
    if(video(t)) return 'https://i.ytimg.com/vi/'+t.id+'/'+(large?'hqdefault':'mqdefault')+'.jpg';
    return (!large && publicImage(t.smallArt)) || publicImage(t.art)||photo(t.photo)||photo(t.art)||photo(t.thumb)||publicImage(t.thumb);
  }
  async function art(t,large,skip=always) {
    if(!t || skip() || lockedForArt()) return '';
    if(t.origin===0 || t.app==='plex') return privateArt(t,large,false,skip);
    if(t.origin===2 || t.feed==='TVmaze') return guideArt(t,large,skip);
    if(video(t) && large) return 'https://i.ytimg.com/vi/'+t.id+'/maxresdefault.jpg';
    return preview(t,large);
  }
  async function logo(t,skip=always) {
    if(!t || skip() || lockedForArt()) return '';
    if(t.origin===0 || t.app==='plex') return privateArt(t,true,true,skip);
    if(t.origin===2 || t.feed==='TVmaze') {
      if(!t.logo) await guideArt(t,true,skip);
      return skip()?'':publicImage(t.logo);
    }
    return '';
  }
  function arrange() {
    const {picks,watching,recent,movies,shows,rated,guide,providers}=shelves;
    const catalog=guide.concat(...Object.values(providers));
    const library=picks.concat(movies,rated,recent,shows,watching);
    const candidates=library.filter(t=>t.art).concat(library,catalog.filter(t=>t.art),catalog);
    shelves.features=distinct(candidates,5,'name');
    titles=distinct(shelves.features.concat(watching,recent,library,catalog));
    return titles;
  }
  function cancel(refresh=false) {
    ++session;
    fetches.forEach(controller=>controller.abort());
    while(imageQueue.length) imageQueue.shift().resolve('');
    requests.clear();
    while(mazeQueue.length) mazeQueue.shift().resolve([]);
    for(const [id,task] of artCache) if(!task.done) artCache.delete(id);
    if(!refresh) {
      for(const el of artTargets) releaseCard(el);
      clearImages();
    }
  }
  function viewer(id) {
    cancel();
    profile=id?String(id):'guest';
    account=null;server=null;persisted=false;
    shelves=blank();
    titles=[];
  }
  function sameServer(link) {
    return server && server.id===link.id && server.uri===link.uri &&
      server.client===link.client && server.token===link.token;
  }
  function applyPlex(link,rows) {
    // Preserve decoded artwork across a refresh only for the authenticated
    // connection that produced it. Relinking and viewer changes still clear it.
    if(!sameServer(link)) {
      clearImages();
      server=link;
      Object.assign(shelves,emptyPlex());
    }
    Object.assign(shelves,rows);
  }
  // Simple mode only needs the local pairing for Settings and notifications.
  async function restoreAccount() {
    if(account) return;
    const run=session;
    const saved=await recall(profile).catch(()=>null);
    if(run===session && saved && !account) {account=saved;persisted=true;}
  }
  async function restore(options={},onPartial) {
    cancel(true);
    const run=session;
    const progressive=typeof onPartial==='function';
    let timer, shown=false, guidePreview, libraryPreview, found=false;
    // Coalesce quick responses into the final render. If an independent
    // source stalls, paint what is ready without rebuilding the TV's DOM
    // for each section, artwork lookup or schedule page.
    function queuePreview() {
      if(!progressive || timer || run!==session) return;
      timer=setTimeout(()=>{
        timer=null;
        if(run!==session) return;
        if(guidePreview) {
          Object.assign(shelves,guidePreview());
          guidePreview=null;
        }
        if(libraryPreview) {
          applyPlex(libraryPreview.link,libraryPreview.rows);
          libraryPreview=null;
        }
        if(!arrange().length) return;
        shown=true;
        onPartial();
      },shown?750:90);
    }
    function previewLibrary(link,rows) {
      if(run!==session) return;
      found=true;
      if(!progressive) return;
      if(!libraryPreview) libraryPreview={link,rows:{}};
      Object.assign(libraryPreview.rows,rows);
      queuePreview();
    }
    async function restoreLibrary() {
      await restoreAccount();
      const saved=account;
      if(run!==session || !saved) return null;
      for(let attempt=0;attempt<2;attempt++) {
        try {
          const library=await findServer(saved,run,undefined,previewLibrary);
          if(library) previewLibrary(library.link,library.rows);
          return library;
        } catch(err) {
          // The network can still be waking up when webOS restores the app.
          // Retry once, with fresh resources, never on an auth denial.
          if(run!==session || attempt || found || !err.transient) return null;
          await delay(1800);
          if(run!==session) return null;
        }
      }
    }
    const listings=schedule(options,run,progressive?build=>{
      guidePreview=build;
      queuePreview();
    }:null).catch(()=>({guide:[],providers:{}}));
    const [publicRows,library]=await Promise.all([listings,restoreLibrary()]);
    clearTimeout(timer);
    if(run!==session) return titles;
    if(library) applyPlex(library.link,library.rows);
    Object.assign(shelves,publicRows);
    return arrange();
  }
  async function connect(status=()=>{}) {
    cancel(true);
    const run=session, id=profile;
    const client=Array.from(crypto.getRandomValues(new Uint32Array(4))).join('-');
    const pin=await fetchData(API+'pins?strong=false',{client},{method:'POST'});
    if(run!==session) return;
    if(!/^[a-z0-9]{4}$/i.test(pin.code) || !Number.isInteger(pin.id)) throw Error('Invalid Plex code');
    status('Visit plex.tv/link and enter '+pin.code,pin.code,'https://plex.tv/link/?pin='+pin.code);
    const until=Date.now()+Math.min(300,pin.expiresIn||300)*1000;
    while(run===session && Date.now()<until) {
      await delay(2500);
      if(run!==session) return;
      const auth=await fetchData(API+'pins/'+pin.id,{client});
      if(run!==session) return;
      if(!auth.authToken) continue;
      const saved={client,token:auth.authToken};
      const durable=await remember(id,saved,run).catch(()=>false);
      if(run!==session) return;
      clearImages();
      server=null;account=saved;persisted=durable;
      Object.assign(shelves,emptyPlex());
      arrange();
      status('Finding your Plex library…');
      if(run!==session) return;
      const library=await findServer(saved,run,status);
      if(run!==session || !library) return;
      server=library.link;
      Object.assign(shelves,library.rows);
      return arrange();
    }
    if(run===session) throw Error('Plex code expired');
  }
  async function disconnect() {
    const id=profile, durable=persisted;
    cancel();
    account=null;server=null;persisted=false;
    Object.assign(shelves,emptyPlex());
    const visible=arrange();
    try {await storage(id,'delete');}
    catch(_) {if(durable) throw Error('Could not remove the saved Plex account');}
    return visible;
  }
  return {viewer,restoreAccount,restore,connect,cancel,disconnect,art,logo,pruneImages,params,preview,service,photo,search,details,
    linked:()=>!!account,persistent:()=>persisted,rows:()=>shelves,items:()=>titles};
})();

function paintArt(el,item,large) {
  clearArt(el);
  if(lockedForArt()) return;
  artTargets.add(el);
  const generation=el.artGeneration;
  el.artKey=item&&item.key;
  const current=()=>el.isConnected && el.artGeneration===generation && el.artKey===(item&&item.key);
  const preview=Plex.preview(item,large);
  const image=url=>'url("'+url+'")';
  // Cards already have a solid placeholder. The hero can reuse the selected
  // Home background instead of keeping a second full wallpaper decoded.
  const wall=large && document.getElementById('wall');
  if(preview) el.style.backgroundImage=image(preview);
  else if(wall) el.style.backgroundImage=wall.style.backgroundImage;
  // Allow synchronous row construction to attach elements before checking
  // connectivity. A repeated keypress can supersede this paint before I/O.
  Promise.resolve().then(()=>{
    const request=current()?Plex.art(item,large,()=>!current()):'';
    // A horizontal shelf can also replace cards without switching tabs. Sweep
    // once per batch after consumers have registered and before the next frame.
    if(!artPruneQueued) {
      artPruneQueued=true;
      Promise.resolve().then(()=>{artPruneQueued=false;Plex.pruneImages();});
    }
    return request;
  }).then(src=>{
    if(!src || !current() || src===preview) return;
    // Retain the first still for videos that have no HD thumbnail.
    const loader=el.artLoader=new Image();
    loader.onload=()=>{
      if(el.artLoader===loader) el.artLoader=null;
      if(current()) el.style.backgroundImage=image(src);
    };
    loader.onerror=()=>{if(el.artLoader===loader) el.artLoader=null;};
    loader.src=src;
  }).catch(()=>{});
}
