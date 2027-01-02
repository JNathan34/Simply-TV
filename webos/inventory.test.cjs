// Test the exact inventory in a staged build. Simulates app changes on return
// from the store, without connecting to the LG or changing any installed apps.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN || undefined});
  try {
    const p=await browser.newPage({viewport:{width:1920,height:1080}});
    const failures=[];
    p.setDefaultTimeout(5000);
    p.on('pageerror',e=>failures.push(e.message));
    await p.route('https://**/*',route=>route.abort());
    await p.route('**/webOSTV.js',route=>route.fulfill({contentType:'application/javascript',body:`
      if(!localStorage.getItem('simply.tv.webos.v1')) localStorage.setItem('simply.tv.webos.v1',JSON.stringify({completed:true,
        motion:true,navSound:false,guide:false,services:false,appsSelected:['youtube','plex'],
        pins:['youtube','plex'],homeUnpinned:[],tabs:['For you','Apps','Library']}));
      // This LG reports all six functions as launchable. Only Live TV
      // belongs in the grid. Simulate the previous build's cached IDs too.
      const oldTools=Object.entries({recordings:'recordings',schedule:'scheduler',
        share:'miracast',camera:'camera',guideLG:'tvuserguide'}).map(([key,id])=>[key,'com.webos.app.'+id,'']);
      const toolIds=oldTools.map(row=>row[1]);
      if(!localStorage.getItem('simply.tv.webos.inventory.v1')) localStorage.setItem('simply.tv.webos.inventory.v1',
        JSON.stringify([['youtube','com.webos.app.settings',''],['injected','uk.plexpoint.simplytv',''],...oldTools]));
      const added=new Set(['com.webos.app.discovery','youtube.leanback.v4','cdp-30','com.webos.app.livetv',...toolIds]),removed=new Set();
      const held=[],checks=[];
      let paused=true,appManagerOffline=false;
      function releaseChecks() {
        paused=false;
        for(const run of held.splice(0)) run();
      }
      window.webOS={service:{request(uri,req){
        const id=req.parameters.appId;
        if(req.method==='launch') {
          window.lastLaunch=req.parameters.id;req.onSuccess({returnValue:true});
        } else if(req.method==='getAppLoadStatus') {
          checks.push(id);
          const answer=()=>appManagerOffline?req.onFailure({}):req.onSuccess({exist:!removed.has(id)&&(added.has(id)||tvInventory.some(a=>a.id===id))});
          if(paused) held.push(answer);else answer();
        } else req.onFailure({});
      }}};
    `}));
    await p.goto(pathToFileURL(path.resolve(process.argv[2],'index.html')).href);
    // Deliberately withhold every app-manager response. Rendering and remote
    // input must already work even on a TV that is slow to wake up.
    await p.waitForFunction(()=>ready && flow.hidden && held.length>0);
    const keys=async(...list)=>{for(const k of list)await p.keyboard.press(k);};
    const first=await p.evaluate(()=>({
      requests:held.length,known:tvInventory.length,
      shown:catalogue.filter(t=>t.verified && t.id===t.verified).length,
      injected:all.some(t=>t.id==='com.webos.app.settings' || t.key==='injected')
    }));
    assert.ok(first.requests<=4);
    assert.equal(first.shown,first.known);
    assert.equal(first.injected,false);
    assert.deepEqual(await p.evaluate(()=>{
      const inventory=toolIds.map(id=>({id,name:'LG '+id}));
      inventory.push({id:'example.camera',name:'Camera'});
      return Store.lineup([],inventory).filter(t=>t.verified).map(t=>t.verified);
    }),['example.camera']);
    assert.equal(await p.evaluate(()=>catalogue.some(t=>t.ids.some(id=>toolIds.includes(id)))),false);
    await keys('ArrowRight','ArrowDown');
    assert.equal(await p.evaluate(()=>position()[0]),0);
    await p.evaluate(async()=>{releaseChecks();await Store.resume();});
    assert.equal(await p.evaluate(()=>appList().apps.some(t=>t.key==='live') &&
      !checks.some(id=>toolIds.includes(id)) && !quickChoices().some(t=>oldTools.some(row=>row[0]===t[0]))),true);
    const summary=await p.evaluate(async()=>{
      await Promise.all(Array.from(document.images).filter(i=>i.closest('#rails')).map(i=>i.decode()));
      const apps=appList().apps;
      const tiles=Array.from(rails.querySelectorAll('.tile'));
      const mismatches=[];
      for(const info of tvInventory.filter(t=>t.icon)) {
        const app=apps.find(item=>item.id===info.id);
        const tile=app && tiles.find(b=>b.dataset.key===app.key);
        const face=tile && tile.querySelector('.face');
        const image=face && face.querySelector('img.tvIcon');
        const fit=info.artwork && ['bbc','iplayerSounds'].includes(app.key)?'cover':'contain';
        const src=info.artwork?'hd/'+info.artwork:'icons/'+info.icon;
        if(!image || !image.naturalWidth || image.getAttribute('src')!==src ||
           face.children.length!==1 || face.textContent!=='' || getComputedStyle(image).objectFit!==fit ||
           (app.key!=='appletv' && getComputedStyle(image).filter!=='none') || getComputedStyle(face).filter!=='none')
          mismatches.push(info.name);
        if(info.artwork && !src.endsWith('.svg') && (!image || image.naturalWidth<240)) mismatches.push(info.id+' resolution');
      }
      return {
        installed:tvInventory.length,tiles:apps.length,buttons:tiles.length,
        originalIcons:tvInventory.filter(t=>t.icon).length,highResolution:tvInventory.filter(t=>t.artwork).length,mismatches,
        missing:tvInventory.filter(info=>!apps.some(app=>app.id===info.id)).length,
        unique:new Set(apps.map(a=>a.id)).size,
        store:apps.filter(a=>a.key==='store').length,storePinned:appList().pins.some(a=>a.key==='store'),
        rows:rows.length
      };
    });
    assert.equal(summary.missing,0);
    assert.equal(summary.buttons,summary.tiles);
    assert.deepEqual(summary.mismatches,[]);
    assert.equal(summary.unique,summary.tiles);
    assert.equal(summary.store,1);assert.equal(summary.storePinned,true);
    const artwork=await p.evaluate(async()=>{
      const host=document.createElement('section');
      host.style.cssText='position:absolute;left:-4000px;visibility:hidden';
      document.body.appendChild(host);
      const failures=[];
      async function check(parent,item,expected) {
        const target=el(parent,'button','tile remoteSelected');
        appFace(target,item);
        const img=target.querySelector('img');
        if(!img) return failures.push(item.key+' missing image');
        await img.decode();
        const style=getComputedStyle(img),face=getComputedStyle(img.parentElement);
        const fit=item.artwork && ['bbc','iplayerSounds'].includes(item.key)?'cover':'contain';
        if(img.getAttribute('src')!==expected || !img.naturalWidth || (item.key!=='appletv' && style.filter!=='none') ||
           face.filter!=='none' || face.mixBlendMode!=='normal' || style.objectFit!==fit ||
           target.textContent || target.querySelector('b,svg')) failures.push(item.key+' '+expected);
      }
      try {
        const quick=el(host,'div');quick.id='cells';
        const chooser=el(el(host,'div','chooser'),'div','appStrip');
        const remote=el(host,'div','remoteGrid');
        for(const key of ['prime','netflix','youtube','plex','appletv','disney','store','bbc','iplayerSounds','lg_amazon_alexa_view']) {
          const app=catalogue.find(t=>t.key===key);
          if(!app || !app.icon) continue;
          for(const parent of [quick,chooser,remote]) await check(parent,app,app.artwork||app.icon);
        }
        const prime=catalogue.find(t=>t.key==='prime');
        await check(chooser,{...prime,icon:''},'setup/prime.webp');
        await check(quick,{...prime,icon:'https://invalid.example/logo.png'},'setup/prime.webp');
        if(prime.icon) {
          const target=el(host,'button','tile');
          appFace(target,prime);
          const original=prime.icon;
          target.querySelector('img').dispatchEvent(new Event('error'));
          if(prime.artwork) {
            const native=target.querySelector('img');
            if(native.getAttribute('src')!==original) failures.push('Missing native fallback');
            native.dispatchEvent(new Event('error'));
          }
          const replacement=target.querySelector('img');
          await replacement.decode();
          if(prime.icon!==original || replacement.getAttribute('src')!=='setup/prime.webp')
            failures.push('A failed icon must fall back without altering the inventory');
        }
        return failures;
      } finally {host.remove();}
    });
    assert.deepEqual(artwork,[]);
    for(let r=0;r<summary.rows;r++){
      if(r) await keys('ArrowDown');
      assert.equal(await p.evaluate(index=>{
        const rect=document.activeElement.getBoundingClientRect();
        return position()[0]===index && rect.y>=250 && rect.bottom<=1060;
      },r),true);
    }
    await p.evaluate(()=>rails.querySelector('.store').click());
    assert.equal(await p.evaluate(()=>window.lastLaunch),'com.webos.app.discovery');
    await p.evaluate(async()=>{
      removed.add('cdp-30');added.add('spotify');
      await Store.resume();
    });
    assert.equal(await p.evaluate(()=>appList().apps.some(a=>a.key==='spotify')&&!appList().apps.some(a=>a.key==='plex')),true);
    await p.evaluate(()=>{prefs.lgHidden=['spotify'];render();});
    assert.equal(await p.evaluate(()=>appList().apps.some(a=>a.key==='spotify')),false);
    await p.reload();
    await p.waitForFunction(()=>ready && flow.hidden && held.length>0);
    assert.equal(await p.evaluate(()=>appList().apps.some(t=>toolIds.includes(t.id))),false);
    // A confirmed removal overrides the old packaged list. A new installation
    // is available from the last successful scan, even if LG now times out.
    assert.equal(await p.evaluate(()=>catalogue.find(t=>t.key==='spotify').id),'spotify');
    assert.equal(await p.evaluate(()=>Boolean(catalogue.find(t=>t.key==='plex').id)),false);
    await p.evaluate(async()=>{
      appManagerOffline=true;
      releaseChecks();
      await Promise.all([Store.resume(),Store.resume()]);
    });
    assert.equal(await p.evaluate(()=>catalogue.find(t=>t.key==='spotify').id),'spotify');
    assert.equal(await p.evaluate(()=>Boolean(catalogue.find(t=>t.key==='plex').id)),false);
    assert.equal(await p.evaluate(()=>checks.length<all.length),true);
    const recovered=await p.evaluate(async()=>{
      appManagerOffline=false;
      added.add('spotify');
      checks.length=0;
      await Promise.all([Store.refresh(),Store.refresh()]);
      return {spotify:checks.filter(id=>id==='spotify'||id==='spotify-beehive'),
        plex:catalogue.find(t=>t.key==='plex').id};
    });
    assert.deepEqual(recovered,{spotify:['spotify'],plex:'cdp-30'});
    const tvArt=new Set(['discovery','pluto','amazonMusic','appleMusic','max','britbox','crunchyroll']);
    for(const mode of ['simple','apps','home']){
      const count=await p.evaluate(mode=>{
        screenEl.className=mode;
        prefs.simple=mode==='simple';
        chooseApps(dismissFlow,dismissFlow,true);
        if(prefs.simple) return flow.querySelectorAll('.appStrip button').length;
        return catalogue.filter(a=>a.key!=='store').length;
      },mode);
      const seen=[];
      for(let i=0;i<count;i++){
        if(i && mode==='simple' && i%5===0) await keys('ArrowLeft','ArrowLeft','ArrowLeft','ArrowLeft','ArrowDown');
        else if(i)await keys('ArrowRight');
        const row=await p.evaluate(async()=>{
          const b=document.activeElement,img=b.querySelector('img');
          if(img)await img.decode();
          const tiles=[...document.querySelectorAll('.appStrip button')];
          const box=b.getBoundingClientRect(),grid=b.parentNode.getBoundingClientRect();
          return {key:b.dataset.key,slot:tiles.indexOf(b),art:!!(img&&img.naturalWidth||b.querySelector('svg')),
            visible:box.top>=grid.top+10 && box.bottom<=grid.bottom-10 && grid.bottom<innerHeight,
            fits:tiles.every(t=>{const r=t.getBoundingClientRect();return r.left>80&&r.right<1840;})};
        });
        assert(row.fits,mode+' clipped '+row.key);
        if(mode==='simple') {assert.equal(row.slot,i);assert(row.visible,'Clipped focus on '+row.key);}
        else if(i===4)assert.equal(row.slot,3);
        if(tvArt.has(row.key))assert(row.art,row.key);
        seen.push(row.key);
      }
      assert.equal(new Set(seen).size,count);
      if(mode==='simple'&&process.env.CHOOSER_PREVIEW)await p.screenshot({path:process.env.CHOOSER_PREVIEW});
      if(mode==='simple'){
        // The final download varies with the inventory bundled at build time.
        // Back from the prompt must restore the picker before Back saves it.
        await keys('Enter');
        assert.equal(await p.evaluate(()=>document.activeElement.getAttribute('aria-label')),'Open Appstore');
        await keys('Escape');
        assert.equal(await p.evaluate(()=>document.activeElement.dataset.key),seen[count-1]);
        await keys('ArrowDown');
        assert.equal(await p.evaluate(()=>document.activeElement.textContent),'Continue');
        await keys('ArrowUp');
        assert.equal(await p.evaluate(()=>document.activeElement.dataset.key),seen[count-1]);
      }
      for(let i=count-2;i>=0;i--){
        if(mode==='simple' && i%5===4) await keys('ArrowUp','ArrowRight','ArrowRight','ArrowRight','ArrowRight');
        else await keys('ArrowLeft');
        assert.equal(await p.evaluate(()=>document.activeElement.dataset.key),seen[i]);
      }
      await keys('Escape');
    }
    assert.deepEqual(failures,[]);
    console.log('Pass: first render and input before LG replies, cached warm start, offline fallback, inventory, icons, grid navigation, Appstore and app changes.',summary);
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
