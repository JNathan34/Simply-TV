// Synthetic LG remote events and app manager in a disposable browser context.
// Run "node webos/remote.test.cjs build/webos/stage-..." after packaging.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  const stage=path.resolve(process.argv[2]);
  try {
    const page=await browser.newPage({viewport:{width:1920,height:1080}});
    const errors=[];
    page.setDefaultTimeout(4000);
    page.on('pageerror',e=>errors.push(e.message));
    await page.route('**/*',r=>{
      const url=new URL(r.request().url());
      if(url.origin!=='https://simply.invalid') return r.abort();
      const name=url.pathname.slice(1)||'index.html';
      if(name==='inventory.js') return r.fulfill({contentType:'application/javascript',body:'window.tvInventory=[];'});
      if(name==='webOSTV.js') return r.fulfill({contentType:'application/javascript',body:[
        "localStorage.setItem('simply.tv.webos.v1',JSON.stringify({completed:true,navSound:false,guide:false,services:false,pins:['youtube','plex','netflix'],quick:['plex','youtube','live','inputs','simple','access']}));",
        "window.opened=[];window.webOS={service:{request(uri,req){",
        "if(req.method==='launch' && req.parameters.id==='uk.plexpoint.simplytv.panel'){window.shared=req.parameters.params.layout;return req.onSuccess({returnValue:true});}",
        "if(req.method==='launch'){opened.push(req.parameters.id);return req.onSuccess({returnValue:true});}",
        "req.onSuccess({exist:['cdp-30','netflix','youtube.leanback.v4','com.webos.app.livetv','io.github.theogal.homehelper','uk.plexpoint.simplytv.panel'].includes(req.parameters.appId)});}}};"
      ].join('\n')});
      const src=path.join(__dirname,name);
      const file=fs.existsSync(src)?src:path.join(stage,name);
      return fs.existsSync(file)?r.fulfill({path:file}):r.abort();
    });
    const remote=async(code,up=true)=>page.evaluate(([code,up])=>{
      const dispatch=name=>document.activeElement.dispatchEvent(new KeyboardEvent(name,{keyCode:code,bubbles:true,cancelable:true}));
      const handled=!dispatch('keydown');
      if(up) dispatch('keyup');
      return handled;
    },[code,up]);
    const keys=async(...list)=>{for(const key of list) await page.keyboard.press(key);};
    const focus=async label=>assert.equal(await page.locator(':focus').getAttribute('aria-label'),label);
    await page.goto('https://simply.invalid/');
    await page.waitForFunction(()=>ready && document.activeElement.getAttribute('aria-label')==='For you');
    for(const key of [36,175,174,173,427,428,49,48]) assert.equal(await remote(key),false);
    await remote(406);
    await focus('Done');
    await page.getByRole('button',{name:'Home Helper settings'}).waitFor();
    assert.equal(await page.locator('.remotePane').evaluate(b=>b.scrollHeight<=b.clientHeight),true);
    const help=await page.locator('.remotePane').boundingBox();
    assert.equal(help.width,708);
    assert.equal((await page.locator('.remotePane button').last().boundingBox()).y<940,true);
    await remote(461);
    await focus('For you');
    await remote(403,false);
    await page.waitForSelector('#cells');
    await page.evaluate(()=>document.dispatchEvent(new KeyboardEvent('keyup',{keyCode:403,bubbles:true,cancelable:true})));
    await keys('ArrowDown');await focus('Plex');
    await page.keyboard.down('Enter');
    await page.waitForSelector('.remoteEdit');
    await page.keyboard.up('Enter');await focus('Plex');
    assert.deepEqual(await page.evaluate(()=>opened),[]);
    await keys('Enter');await focus('Move');
    await keys('Enter','ArrowRight','Escape');
    assert.deepEqual(await page.evaluate(()=>quickKeys().slice(0,2)),['plex','youtube']);
    await keys('Enter','Enter','ArrowRight','Enter');
    assert.deepEqual(await page.evaluate(()=>quickKeys().slice(0,2)),['youtube','plex']);
    await keys('Enter','ArrowDown','Enter');await focus('Plex');
    await keys('Escape','Escape','Escape');await focus('Plex');
    await keys('Escape');await focus('For you');
    await remote(405);await focus('Search titles and apps');
    await keys('Enter','y','o','u');
    await remote(415);await focus('YouTube');
    await keys('Escape','Escape','ArrowRight','ArrowRight','ArrowRight');await focus('Library');
    await remote(403);
    await page.getByRole('heading',{name:'Customise Library'}).waitFor();
    await keys('Escape');
    await page.evaluate(()=>{
      const t={key:'1::012345abcde',id:'012345abcde',app:'youtube',origin:1,source:'YouTube',name:'Example'};
      media=[t];videos=[t];showTab(5);select(0);
    });
    await focus('Example');
    await remote(403);await focus('Watch now');
    await page.getByRole('button',{name:'Add to watchlist'}).click();
    assert.equal(await page.evaluate(()=>prefs.saved.length),1);
    await remote(403);await page.getByRole('button',{name:'More like this'}).click();
    assert.equal(await page.evaluate(()=>prefs.liked.length),1);
    await remote(403);await page.getByRole('button',{name:'Not for me'}).click();
    assert.deepEqual(await page.evaluate(()=>[prefs.saved.length,prefs.liked.length,TVRemote.recommend(media).length]),[1,0,0]);
    await page.evaluate(()=>TVRemote.hidden(()=>{dismissFlow();showTab(5);select(0);}));
    await keys('Enter','Enter');
    assert.equal(await page.evaluate(()=>TVRemote.recommend(media).length),1);
    await remote(415);
    assert.deepEqual(await page.evaluate(()=>opened),['youtube.leanback.v4']);
    await page.evaluate(async()=>{
      showTab(4);select(0,1);
      prefs.recentApps=true;window.beforeLaunch=document.activeElement.dataset.key;
      const item=all.find(a=>a.key===beforeLaunch);
      window.beforeButton=document.activeElement;
      await launch(item);
      document.dispatchEvent(new Event('visibilitychange'));
    });
    assert.equal(await page.evaluate(()=>prefs.recentKeys[0]===beforeLaunch && !beforeButton.isConnected &&
      document.activeElement.dataset.key===beforeLaunch),true);
    await page.evaluate(()=>document.dispatchEvent(new Event('webOSRelaunch')));
    await focus('For you');
    await remote(406);
    await page.getByRole('button',{name:'Open LG Home'}).click();
    assert.equal(await page.evaluate(()=>opened.at(-1)),'io.github.theogal.homehelper');
    await page.evaluate(()=>document.dispatchEvent(new Event('webOSRelaunch')));
    await focus('For you');
    await remote(404);
    await page.waitForSelector('#cells');
    await remote(404);
    assert.equal(await page.evaluate(()=>byId('veil').hidden),true);
    const launchQuick=type=>page.evaluate(type=>document.dispatchEvent(
      new CustomEvent(type,{detail:{simplyTVAction:'quickSettings'}})),type);
    await keys('ArrowDown');
    const origin=await page.evaluate(()=>document.activeElement.dataset.key);
    for(const type of ['webOSLaunch','webOSRelaunch']) {
      await launchQuick(type);await focus('Settings');
      await launchQuick(type);await focus('Settings');
      await remote(461);
      assert.equal(await page.evaluate(()=>document.activeElement.dataset.key),origin);
    }
    await page.evaluate(()=>Object.defineProperty(document,'hidden',{configurable:true,value:true}));
    await launchQuick('webOSRelaunch');
    assert.equal(await page.evaluate(()=>byId('veil').hidden),true);
    await page.evaluate(()=>{delete document.hidden;document.dispatchEvent(new Event('visibilitychange'));});
    await focus('Settings');
    await page.evaluate(()=>document.dispatchEvent(new Event('webOSRelaunch')));
    await focus('For you');
    await page.evaluate(()=>{Object.defineProperty(document,'hidden',{configurable:true,value:true});});
    await launchQuick('webOSRelaunch');
    await page.evaluate(()=>{
      document.dispatchEvent(new Event('webOSRelaunch'));
      delete document.hidden;
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await focus('For you');
    const route=panelDestination=>page.evaluate(panelDestination=>document.dispatchEvent(
      new CustomEvent('webOSRelaunch',{detail:{simplyTVAction:'quickSettings',panelDestination}})),panelDestination);
    await page.waitForFunction(()=>window.shared && shared.tiles && shared.tiles.length===6);
    assert.equal(await page.evaluate(()=>shared.tiles.some(t=>t[0]==='youtube')),true);
    await route('settings');
    await page.waitForSelector('#flow.fullSettings');
    await remote(461);await focus('Settings');
    await route('edit:2');
    await page.waitForSelector('#flow.remoteEdit');
    await remote(461);
    await route('screen');
    assert.equal(await page.evaluate(()=>ambientActive),true);
    await remote(461);
    await route('arbitrary.app');
    await focus('Settings');
    await page.evaluate(()=>{TVLock.lock();document.dispatchEvent(new Event('webOSRelaunch'));});
    await page.waitForFunction(()=>window.shared && !shared.tiles);
    await route('screen');
    assert.equal(await page.evaluate(()=>ambientActive),false);
    await launchQuick('webOSRelaunch');
    assert.equal(await page.evaluate(()=>TVLock.locked() && !flow.hidden),true);
    assert.equal(await page.evaluate(()=>byId('veil').hidden),true);
    assert.deepEqual(errors,[]);
    console.log('Passed LG shortcuts, reserved keys, hold and release, quick editor rollback and save, title actions, Play, Search and resume.');
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
