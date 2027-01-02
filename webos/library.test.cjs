// Run with Node and Playwright. All media and PIN traffic is mocked, and
// Web Crypto and IndexedDB run in an isolated Chromium browser context.
const {chromium} = require('playwright');
const path = require('node:path');
const assert = require('node:assert/strict');

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  try {
    const page=await browser.newPage();
    const errors=[];
    page.on('pageerror',err=>errors.push(err.message));
    await page.route('**/*',route=>route.fulfill({contentType:'text/html',body:'<!doctype html><body></body>'}));
    const open=async()=>{
      await page.goto('https://simply.invalid/');
      await page.addScriptTag({path:path.join(__dirname,'library.js')});
      await page.evaluate(()=>{
        const nativeTimeout=window.setTimeout.bind(window);
        window.setTimeout=(cb,ms,...args)=>nativeTimeout(cb,[620,2500].includes(ms)?5:ms,...args);
        const movie={ratingKey:'4',title:'Movie',year:1999,type:'movie',art:'/library/metadata/4/art/1',
          Genre:[{tag:'Adventure'}],duration:7500000,librarySectionID:3,
          Image:[{type:'clearLogo',url:'/library/metadata/4/clearLogo/1'}]};
        const series={ratingKey:'8',title:'Show',type:'show',art:'/library/metadata/8/art/1'};
        const episode={ratingKey:'9',title:'Pilot',type:'episode',grandparentTitle:'Show',parentIndex:1,index:3,
          grandparentArt:series.art,duration:1800000,viewOffset:900000};
        const slot={runtime:30,airtime:'12:00',airstamp:new Date(Date.now()-5000).toISOString(),
          show:{name:'Title',id:5,network:{name:'BBC One'},summary:'<p>Here &amp; now</p>'},
          image:{original:'https://static.tvmaze.com/uploads/images/original_untouched/12/34.jpg',
            medium:'https://static.tvmaze.com/uploads/images/medium_landscape/12/34.jpg'}};
        const web={...slot,_embedded:{show:{name:'Web show',id:6,webChannel:{name:'Netflix'},
          officialSite:'https://www.netflix.com/title/8888888'}}};
        const offMarket={...web,_embedded:{show:{id:7,name:'US only',webChannel:{name:'Netflix',country:{code:'US'}}}}};
        window.calls=[];
        window.fetch=async(url,options)=>{
          const {hostname:r,pathname:p,search:q}=new URL(url);
          const result=data=>({ok:true,json:async()=>data});
          const list=items=>result({MediaContainer:{Metadata:items}});
          calls.push({url,r,p,options});
          if(window.offline) throw Error('Offline');
          if(r==='api.tvmaze.com') {
            if(p==='/schedule') return result([slot]);
            if(p==='/schedule/web') return result([web,offMarket]);
            if(p==='/search/shows') return result([web._embedded,offMarket._embedded]);
            if(p==='/shows/5/images') return result([
              {type:'poster',resolutions:{original:{width:800,height:1100,url:'https://static.tvmaze.com/uploads/images/a.jpg'}}},
              {type:'background',resolutions:{original:{width:1280,height:720,url:'https://static.tvmaze.com/uploads/images/b.jpg'}}}
            ]);
          }
          if(r==='plex.tv') {
            if(p==='/api/v2/pins' && options.method==='POST') return result({id:4,code:'ABCD',expiresIn:15});
            if(p==='/api/v2/pins/4') return result({authToken:'fake-account-token'});
            if(p==='/api/v2/resources' && options.headers['X-Plex-Token']==='fake-account-token')
              return result([{provides:'server',clientIdentifier:'server1',accessToken:'fake-server-token',connections:[
                {uri:'http://plain.plex.direct',local:true},{uri:'https://other.invalid'},
                {uri:'https://local.plex.direct:32400',local:true}
              ]}]);
          }
          if(r==='local.plex.direct' && options.headers['X-Plex-Token']==='fake-server-token') {
            if(p==='/search') return list([series]);
            if(p==='/library/metadata/4') return list([{...movie,summary:'Updated',Related:{Hub:[{Metadata:[series]}]}}]);
            if(p==='/library/recentlyAdded') return list([movie,series,{ratingKey:'7',type:'track',title:'Song'}]);
            if(p==='/hubs/continueWatching/items') return list([episode]);
            if(p==='/library/sections') return result({MediaContainer:{Directory:[
              {key:3,type:'movie',title:'Films'},{key:6,type:'show',title:'Television'}]}});
            if(p==='/library/sections/3/all') return list([movie]);
            if(p==='/library/sections/6/all') return list([series]);
            if(p==='/hubs/sections/3') return result({MediaContainer:{Hub:[{title:'Trending',Metadata:[movie]}]}});
            if(p==='/photo/:/transcode' && q.includes('%2Flibrary%2F'))
              return {ok:true,blob:async()=>new Blob(['test'],{type:'image/jpeg'})};
          }
          throw Error('Unexpected route');
        };
      });
    };
    await open();
    const listings=await page.evaluate(async()=>{
      Plex.viewer('viewerA');
      await Plex.restore({apps:['bbc','netflix']});
      const {guide,providers}=Plex.rows();
      return [guide.length,guide[0].summary,guide[0].key,providers.bbc[0].app,providers.netflix.length,
        providers.netflix[0].streamId,await Plex.art(guide[0],true),Plex.items().length,Plex.linked(),
        Plex.params({app:'youtube',id:'123456789_A'}),Plex.params({app:'youtube',id:'a&b'}),
        Plex.preview({app:'youtube',id:'123456789_A'},false),Plex.photo('https://not-googleusercontent.com/1.jpg'),
        Plex.photo('https://lh3.googleusercontent.com/a/safe=s96-c')];
    });
    assert.deepEqual(listings,[1,'Here & now','2::5','bbc',1,'8888888','https://static.tvmaze.com/uploads/images/b.jpg',
      2,false,{contentTarget:'v=123456789_A'},{},'https://i.ytimg.com/vi/123456789_A/mqdefault.jpg','',
      'https://lh3.googleusercontent.com/a/safe=s96-c']);
    assert.deepEqual(await page.evaluate(async()=>{
      const item=Plex.rows().guide[0];
      return [Plex.preview(item,false),await Plex.art(item,false),Plex.preview(item,true)];
    }),['https://static.tvmaze.com/uploads/images/medium_landscape/12/34.jpg',
      'https://static.tvmaze.com/uploads/images/medium_landscape/12/34.jpg',
      'https://static.tvmaze.com/uploads/images/original_untouched/12/34.jpg']);
    const paired=await page.evaluate(async()=>{
      let displayed=false;
      const result=await Plex.connect((message,code,uri)=>{
        if(code==='ABCD' && uri==='https://plex.tv/link/?pin=ABCD') displayed=true;
      });
      const {watching,recent,movies,shows,rated}=Plex.rows();
      const secure=await new Promise(resolve=>{
        const req=indexedDB.open('simply.plex.v1');
        req.onsuccess=()=>{
          const row=req.result.transaction('links').objectStore('links').get('viewerA');
          row.onsuccess=()=>{
            resolve(row.result.key.extractable===false && row.result.sealed instanceof ArrayBuffer &&
              !JSON.stringify(row.result).includes('fake-'));
            req.result.close();
          };
        };
      });
      return [displayed,Plex.linked(),Plex.persistent(),secure,result[0].key,watching[0].progress,watching[0].season,
        recent.length,movies.length,shows.length,rated.length,!JSON.stringify(result).includes('fake-'),
        (await Plex.art(movies[0],true)).startsWith('blob:'),(await Plex.logo(movies[0])).startsWith('blob:'),
        await Plex.art({...movies[0],server:'unknown'},true),
        await Plex.art({...movies[0],art:'/library/../etc'},true),
        calls.every(c=>!c.url.includes('fake-') && c.options.redirect==='error' && c.options.credentials==='omit' &&
          (c.r==='api.tvmaze.com'?!c.options.headers['X-Plex-Token']:['plex.tv','local.plex.direct'].includes(c.r)))];
    });
    assert.deepEqual(paired,[true,true,true,true,'0:server1:4',0.5,'S1 E3   Pilot',2,1,1,2,true,true,true,'','',true]);
    assert.deepEqual(await page.evaluate(async()=>{
      const privateResults=await Plex.search('Web show');
      const sent=calls.filter(c=>c.p==='/search/shows').length;
      const submitted=await Plex.search('Web show',{apps:['netflix'],guide:true});
      const details=await Plex.details(Plex.rows().movies[0]);
      return [privateResults.length,sent,submitted.map(t=>t.key),details.summary,details.related[0].name];
    }),[1,0,['0:server1:8','2::6'],'Updated','Show']);
    // All four image slots are busy when navigating. Only one image has a
    // remaining consumer. Verify the latest hero is not blocked by stale I/O.
    assert.deepEqual(await page.evaluate(async()=>{
      const get=window.fetch, active=new Map(), aborted=[], seen=[];
      const base=Plex.rows().movies[0];
      const item=n=>({...base,art:'/library/image/'+n,logo:'/library/image/'+n});
      window.fetch=(url,options)=>{
        const file=new URL(url).searchParams.get('url');
        if(!file || !file.startsWith('/library/image/')) return get(url,options);
        const id=Number(file.split('/').pop());
        seen.push(id);
        if(id===8) return get(url,options);
        return new Promise((resolve,reject)=>{
          active.set(id,()=>resolve(get(url,options)));
          options.signal.addEventListener('abort',()=>{
            active.delete(id);
            aborted.push(id);
            reject(Error('Cancelled'));
          });
        });
      };
      let gone=false;
      const kept=Plex.art(item(1),false,()=>false);
      const stale=[Plex.art(item(1),false,()=>gone),Plex.logo(item(2),()=>gone),
        Plex.art(item(3),false,()=>gone),Plex.art(item(4),false,()=>gone),
        Plex.art(item(5),false,()=>gone)];
      await Promise.resolve();
      gone=true;
      Plex.pruneImages();
      const fresh=await Promise.race([Plex.art(item(8),true),new Promise(resolve=>setTimeout(()=>resolve(''),400))]);
      active.get(1)();
      const result=[seen,aborted.sort(),fresh.startsWith('blob:'),(await kept).startsWith('blob:'),await Promise.all(stale)];
      window.fetch=get;
      return result;
    }),[[1,2,3,4,8],[2,3,4],true,true,['','','','','']]);
    // Paint with a controlled image decoder. A removed card and a superseded
    // hero must not be revived by late image callbacks, even after reattach.
    assert.deepEqual(await page.evaluate(async()=>{
      const previous=window.Image, revoked=new Set(), revoke=URL.revokeObjectURL.bind(URL);
      const decoders=[];
      URL.revokeObjectURL=src=>{revoked.add(src);revoke(src);};
      window.Image=class {
        constructor(){decoders.push(this);}
        removeAttribute(name){if(name==='src') this.src='';}
      };
      const attach=()=>document.body.appendChild(document.createElement('div'));
      const hero=attach(), card=attach(), base=Plex.rows().movies[0];
      const item=n=>({...base,key:'test'+n,art:'/library/varied/'+n});
      const settle=()=>new Promise(resolve=>setTimeout(resolve,0));
      paintArt(card,item(10),false);
      const fallback=card.style.backgroundImage;
      await settle();
      const first=decoders[0];
      first.onload();
      paintArt(hero,item(11),true);
      await settle();
      const outgoing=decoders[1], late=outgoing.onload;
      paintArt(hero,item(12),true);
      await settle();
      const winner=decoders[2];
      winner.onload();
      late();
      const latest=hero.style.backgroundImage.includes(winner.src);
      // Exercise both the full-size and shared LRU limits. A displayed
      // thumbnail and hero remain valid even when old cache entries go.
      for(let n=13;n<100;n++) await Plex.art(item(n),n<30);
      const protectedArt=!revoked.has(winner.src)&&!revoked.has(first.src)&&revoked.size>0;
      card.remove();
      clearArt(hero);
      Plex.pruneImages();
      for(let n=100;n<110;n++) await Plex.art(item(n),true);
      const released=revoked.has(winner.src)&&revoked.has(first.src)&&!card.style.backgroundImage;
      document.body.appendChild(card);
      paintArt(card,item(10),false);
      await settle();
      const refreshed=decoders[3];
      refreshed.onload();
      const valid=!!refreshed.src && !revoked.has(refreshed.src) && card.style.backgroundImage.includes(refreshed.src);
      Plex.cancel();
      const cleared=!card.style.backgroundImage && revoked.has(refreshed.src);
      window.TVLock={locked:()=>true};
      const before=calls.length;
      paintArt(card,item(10),false);
      const lockedLogo=await Plex.logo(item(10));
      await settle();
      const locked=!card.style.backgroundImage && !lockedLogo && calls.length===before;
      delete window.TVLock;
      window.Image=previous;
      URL.revokeObjectURL=revoke;
      return [fallback,outgoing.src,latest,protectedArt,released,valid,cleared,locked];
    }),['','',true,true,true,true,true,true]);
    await open();
    assert.deepEqual(await page.evaluate(async()=>{
      const observed=[];
      for(const id of ['viewerB','viewerA']) {
        Plex.viewer(id);
        await Plex.restore({guide:false,services:false});
        observed.push([Plex.linked(),Plex.items().length]);
      }
      const previous=Plex.items()[0];
      Plex.viewer('viewerB');
      observed.push(await Plex.art(previous,true));
      const cancelled=Plex.connect(()=>Plex.viewer('viewerA'));
      await cancelled;
      observed.push(Plex.linked());
      await Plex.restore({guide:false,services:false});
      observed.push(Plex.linked());
      await Plex.disconnect();
      Plex.viewer('viewerA');
      await Plex.restore({guide:false,services:false});
      observed.push(Plex.linked(),Plex.items().length);
      window.offline=true;
      observed.push((await Plex.restore()).length);
      return observed;
    }),[[false,0],[true,3],'',false,true,false,0,0]);
    // A successful PIN must survive a server timeout, including a page reload
    // before any last-known route has been recorded.
    await open();
    assert.deepEqual(await page.evaluate(async()=>{
      Plex.viewer('viewerC');
      const get=window.fetch, timer=window.setTimeout;
      window.setTimeout=(fn,ms,...args)=>timer(fn,ms===9000?80:ms,...args);
      let savedBeforeDiscovery=false, aborted=false, failed=false;
      window.fetch=(url,options)=>{
        if(new URL(url).hostname!=='local.plex.direct') return get(url,options);
        savedBeforeDiscovery=Plex.linked() && Plex.persistent();
        return new Promise((_,reject)=>options.signal.addEventListener('abort',()=>{
          aborted=true;reject(Error('Cancelled'));
        }));
      };
      try {await Plex.connect();} catch(_) {failed=true;}
      return [failed,aborted,savedBeforeDiscovery,Plex.linked(),Plex.persistent()];
    }),[true,true,true,true,true]);
    await open();
    assert.deepEqual(await page.evaluate(async()=>{
      const get=window.fetch, options={guide:false,services:false};
      const local='192-168-1-4.test.plex.direct', remote='public.test.plex.direct', relay='relay.test.plex.direct';
      const uri=host=>'https://'+host+':32400';
      let winner=relay, active=0, peak=0, tries=[], sent=0;
      let routes=Array.from({length:32},(_,i)=>({local:true,uri:uri('172-19-0-'+(i+1)+'.test.plex.direct')}));
      routes.push({uri:'https://bad.plex.direct/?token=not-allowed',local:true},{uri:'http://bad.plex.direct'},
        {uri:uri(remote),local:false},{uri:uri(relay),relay:true},{uri:uri(local),local:true});
      window.fetch=async(url,opts)=>{
        const parsed=new URL(url), host=parsed.hostname;
        if(host==='plex.tv') {
          if(parsed.pathname.indexOf('/pins')!==-1) sent++;
          const response=await get(url,opts);
          if(parsed.pathname==='/api/v2/resources') {
            const pool=await response.json();
            pool[0].connections=routes;
          }
          return response;
        }
        if(parsed.pathname==='/library/recentlyAdded') tries.push(host);
        if(host===winner) return get(url.replace(host,'local.plex.direct'),opts);
        ++active;peak=Math.max(peak,active);
        return new Promise((_,reject)=>opts.signal.addEventListener('abort',()=>{
          active--;reject(Error('Cancelled'));
        }));
      };
      Plex.viewer('viewerC');
      await Plex.restore(options);
      const result=[tries,peak,active,Plex.items().length];
      tries=[];
      Plex.viewer('viewerC');
      await Plex.restore(options);
      result.push(tries);
      // A stale route must never be used when no longer in the resource list.
      winner=local;routes=[{uri:uri(local),local:true}];tries=[];
      Plex.viewer('viewerC');
      await Plex.restore(options);
      result.push(tries,sent);
      return result;
    }),[['192-168-1-4.test.plex.direct','public.test.plex.direct','relay.test.plex.direct'],2,0,3,
      ['relay.test.plex.direct'],['192-168-1-4.test.plex.direct'],0]);

    // A slow streaming schedule and one outstanding Plex rating page must
    // not hold the current UK listings, recent titles or Continue watching.
    await open();
    assert.deepEqual(await page.evaluate(async()=>{
      Plex.viewer('viewerC');
      const get=window.fetch;
      let unblock,paint;
      const slow=new Promise(resolve=>{unblock=resolve;});
      const painted=new Promise(resolve=>{paint=resolve;});
      const scheduled=[];
      window.fetch=async(url,options)=>{
        const route=new URL(url);
        if(route.pathname.startsWith('/schedule')) scheduled.push(route.pathname);
        if(route.pathname==='/schedule/web'||(route.pathname==='/library/sections/6/all' &&
          route.searchParams.get('sort')==='rating:desc')) await slow;
        return get(url,options);
      };
      let pending=true, paints=0;
      const loading=Plex.restore({apps:['bbc','netflix']},()=>{
        paints++;
        const rows=Plex.rows();
        if(rows.guide.length && rows.watching.length) paint([pending,rows.recent.length,rows.movies.length,
          !!rows.providers.bbc,!!rows.providers.netflix,Plex.items().some(t=>t.server)]);
      }).then(()=>{pending=false;});
      const first=await Promise.race([painted,new Promise(resolve=>setTimeout(resolve,1300))]);
      const art=await Plex.art(Plex.rows().movies[0],true);
      unblock();
      await loading;
      const same=await Plex.art(Plex.rows().movies[0],true);
      await Plex.restore({apps:['bbc','netflix']},()=>{paints++;});
      const again=await Plex.art(Plex.rows().movies[0],true);
      await new Promise(resolve=>setTimeout(resolve,150));
      return [first,scheduled[0],scheduled.length,Plex.rows().providers.netflix.length,
        art.startsWith('blob:') && same===art && again===art,paints];
    }),[[true,2,1,true,false,true],'/schedule',4,1,true,1]);

    // Wake-up can race network initialization. Show public listings while a
    // single retry is pending. Never retry a revoked account or a denied route.
    await open();
    assert.deepEqual(await page.evaluate(async()=>{
      const get=window.fetch,timer=window.setTimeout;
      let mode,requests,attempts,paints;
      window.setTimeout=(fn,ms,...args)=>timer(fn,ms===1800?(mode==='wake'?260:10):ms,...args);
      window.fetch=async(url,options)=>{
        const route=new URL(url);
        if(route.pathname==='/api/v2/resources') {
          requests++;
          if(mode==='wake' && requests===1) throw Error('Network not ready');
          if(mode==='offline') return {ok:false,status:503};
          if(mode==='revoked') return {ok:false,status:401};
        }
        if(route.pathname==='/library/recentlyAdded') {
          attempts++;
          if(mode==='denied') return {ok:false,status:403};
          if(mode==='timeout' && attempts===1) throw Error('No connection');
        }
        return get(url,options);
      };
      const result=[];
      for(mode of ['wake','offline','revoked','denied','timeout']) {
        Plex.viewer('viewerC');
        requests=attempts=0;paints=[];
        await Plex.restore({guide:mode==='wake',services:false},()=>{
          paints.push([Plex.rows().guide.length,Plex.rows().movies.length]);
        });
        result.push([requests,attempts,Plex.rows().movies.length,paints]);
      }
      return result;
    }),[[2,1,1,[[1,0]]],[2,0,0,[]],[1,0,0,[]],[1,1,0,[]],[2,2,1,[]]]);

    // A profile change invalidates a pending retry and any queued render.
    await open();
    assert.deepEqual(await page.evaluate(async()=>{
      const get=window.fetch,timer=window.setTimeout;
      let requests=0,paints=0;
      window.setTimeout=(fn,ms,...args)=>{
        if(ms===1800) {
          timer(()=>Plex.viewer('viewerB'),20);
          return timer(fn,170,...args);
        }
        return timer(fn,ms,...args);
      };
      window.fetch=async(url,options)=>{
        if(new URL(url).pathname==='/api/v2/resources') {requests++;throw Error('Offline');}
        return get(url,options);
      };
      Plex.viewer('viewerC');
      await Plex.restore({services:false},()=>paints++);
      return [requests,paints,Plex.linked(),Plex.items().length];
    }),[1,0,false,0]);
    assert.deepEqual(errors,[]);
    console.log('Passed mocked Plex pairing, encrypted restore, profile isolation, metadata, artwork cancellation and cache pressure, UK listings, partial loads and bounded wake retries.');
  } finally {await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});
