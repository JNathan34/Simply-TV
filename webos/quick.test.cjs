// node webos/quick.test.cjs build/webos/stage-...
// Actual staged launcher with disposable storage, a synthetic app inventory
// and no network. The expected paths follow checks/DashboardCheck.java.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('node:path');

(async()=>{
  const stage=path.resolve(process.argv[2]);
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  const errors=[];
  const left='ArrowLeft',right='ArrowRight',down='ArrowDown',up='ArrowUp',ok='Enter';
  const back=461,green=404,red=403;
  const saved=['com.plexapp.android','com.amazon.firetv.youtube','live','inputs','simple','access'];
  const local=['plex','youtube','live','inputs','simple','access'];
  async function open({simple=false,live=true,quick,offline=false,wired=false}={}) {
    const page=await browser.newPage({viewport:{width:1920,height:1080}});
    page.setDefaultTimeout(4000);
    page.on('pageerror',error=>errors.push(error.message));
    await page.route('**/*',route=>{
      const url=new URL(route.request().url());
      if(url.origin!=='https://simply.invalid') return route.abort();
      const file=url.pathname.slice(1)||'index.html';
      if(file==='inventory.js'||file==='webOSTV.js') return route.fulfill({contentType:'application/javascript',body:''});
      return route.fulfill({path:path.join(stage,file)});
    });
    await page.addInitScript(({simple,live,quick,offline,wired})=>{
      const key='simply.tv.webos.v1';
      if(!localStorage.getItem(key)) localStorage.setItem(key,JSON.stringify({simple,quick,
        completed:true,guide:false,services:false,navSound:false,pins:['youtube','netflix','plex']}));
      const ids=['cdp-30','youtube.leanback.v4','netflix','com.webos.app.hdmi1'];
      if(live) ids.push('com.webos.app.livetv');
      window.install=(...apps)=>ids.push(...apps);
      window.opened=[];
      window.tvInventory=[];
      window.wired=wired;
      window.webOS={service:{request(uri,req){
        if(req.method==='getStatus') return req.onSuccess({returnValue:true,isInternetConnectionAvailable:!offline,
          wired:{state:window.wired?'connected':'disconnected'},
          wifi:{state:offline?'disconnected':'connected'}});
        if(req.method==='launch') {opened.push(req.parameters.id);return req.onSuccess({returnValue:true});}
        req.onSuccess({exist:ids.includes(req.parameters.appId)});
      }}};
      window.pressRemote=(keyCode,type)=>document.activeElement.dispatchEvent(
        new KeyboardEvent(type,{keyCode,bubbles:true,cancelable:true}));
    },{simple,live,quick,offline,wired});
    await page.goto('https://simply.invalid/');
    await ready(page);
    return page;
  }
  async function ready(page) {
    await page.waitForFunction(()=>ready && (prefs.simple ? plexChecked : performance.getEntriesByName('library-complete').length) &&
      appList().apps.some(t=>t.key==='youtube') && document.activeElement.matches('button'));
  }
  async function keys(page,...seq) {
    for(const key of seq) {
      if(typeof key==='number') await page.evaluate(k=>{pressRemote(k,'keydown');pressRemote(k,'keyup');},key);
      else await page.keyboard.press(key);
    }
  }
  const focus=async(page,name)=>assert.equal(await page.locator(':focus').getAttribute('aria-label'),name);
  const names=page=>page.locator('#cells button').evaluateAll(buttons=>buttons.map(b=>b.getAttribute('aria-label')));
  const index=page=>page.evaluate(()=>Array.from(panel.querySelectorAll('button:not(:disabled)')).indexOf(document.activeElement));
  async function paths(page) {
    const n=await page.locator('#panel button:enabled').count();
    const alerts=Array.from({length:n-10},(_,i)=>8+i);
    const path=col=>[col,2+col,4+col,6+col,...alerts,n-2+col];
    assert.ok(n>=10);
    await keys(page,left,up,left);
    assert.equal(await index(page),0);
    for(const col of [0,1]) {
      const along=col?left:right;
      for(const expected of path(col).slice(1)) {
        await keys(page,down);
        assert.equal(await index(page),expected,'Down from column '+col);
        if(alerts.includes(expected)) {
          await keys(page,along);
          assert.equal(await index(page),expected,'Notifications stay on one row');
        }
      }
      await keys(page,down,along);
      assert.equal(await index(page),n-2+(1-col));
      // Crossing in the footer changes the remembered column for the way up.
      for(const expected of path(1-col).reverse().slice(1)) {
        await keys(page,up);
        assert.equal(await index(page),expected,'Up from footer column '+(1-col));
      }
      await keys(page,up);
      assert.equal(await index(page),1-col);
    }
  }
  async function defaults(page,third) {
    const labels=await names(page);
    assert.match(labels[1],/^(Wi-Fi|Ethernet|Network)$/);
    assert.deepEqual(labels,['Screensaver',labels[1],third,'Bluetooth','Audio output','Accessibility']);
  }
  async function choose(page,name) {
    for(let i=0;i<25;i++) {
      if(await page.locator(':focus').getAttribute('aria-label')===name) return;
      await keys(page,down);
    }
    assert.fail('Quick editor did not offer '+name);
  }
  try {
    for(const simple of [true,false]) {
      const lan=await open({simple,wired:true});
      await keys(lan,green,down,right);
      await focus(lan,'Ethernet');
      await lan.evaluate(()=>{activity=Date.now()-prefs.paperDelay*60000-100;ambientTick();});
      await lan.waitForFunction(()=>ambientActive && byId('ambient').style.opacity==='1' &&
        byId('ambient').querySelector('img').naturalWidth>0);
      await keys(lan,back);
      await lan.waitForFunction(()=>!ambientActive && byId('ambient').style.display==='none');
      await focus(lan,'Ethernet');
      const socket=lan.locator('#cells :focus svg.ethernet');
      assert.deepEqual(await socket.evaluate(svg=>[svg.clientWidth,svg.clientHeight,
        svg.firstChild.getAttribute('d')===Fire.ethernetPath]),[39,39,true]);
      const ink=await socket.evaluate(svg=>getComputedStyle(svg.firstChild).fill);
      await keys(lan,left);
      assert.notEqual(await lan.locator('#cells svg.ethernet path').evaluate(p=>getComputedStyle(p).fill),ink);
      await keys(lan,right,red);
      await focus(lan,'Ethernet');
      assert.equal(await lan.locator('.remoteGrid :focus svg.ethernet').count(),1);
      await keys(lan,back,back);
      await lan.evaluate(()=>{window.wired=false;});
      await keys(lan,green,down,right);
      await focus(lan,'Wi-Fi');
      assert.equal(await lan.locator('#cells svg.ethernet').count(),0);
      assert.equal(await lan.evaluate(()=>document.activeElement.firstChild.textContent.codePointAt(0)),0xe63e);
      await lan.close();
    }
    // A cold Home hold may reach the drawer before Plex restores its pairing.
    // A changed number of notices must not move focus out of the footer.
    const start=await open();
    await start.evaluate(()=>{plexChecked=false;});
    await keys(start,green);
    assert.equal(await start.locator('.notification').count(),0);
    await keys(start,right,down,down,down,down);
    await focus(start,'Remote shortcuts');
    await start.evaluate(()=>{plexChecked=true;refreshNotices();});
    assert.equal(await start.locator('.notification').count(),1);
    await focus(start,'Remote shortcuts');
    await keys(start,ok,back);await focus(start,'Remote shortcuts');
    await keys(start,up);await focus(start,'Connect Plex');
    await start.evaluate(()=>{plexChecked=false;refreshNotices();});
    await focus(start,'Accessibility');
    await start.close();
    const normal=await open({offline:true});
    await focus(normal,'For you');
    await keys(normal,green,ok);
    await normal.waitForSelector('#flow.fullSettings');
    assert.equal(await normal.evaluate(()=>{
      const savedDelay=prefs.paperDelay;
      prefs.paperDelay=0;activity=Date.now()-3600000;ambientTick();
      prefs.paperDelay=savedDelay;
      return ambientActive;
    }),false);
    await normal.evaluate(()=>ambientTick());
    await normal.waitForFunction(()=>ambientActive && byId('ambient').style.opacity==='1');
    await keys(normal,back);
    assert.equal(await normal.locator('#flow.fullSettings').isVisible(),true);
    await normal.evaluate(()=>{returnToPage();select(-1);});
    await focus(normal,'For you');
    await keys(normal,down,right);await focus(normal,'Netflix');
    await keys(normal,green);await focus(normal,'Settings');
    await defaults(normal,'Live TV');
    assert.deepEqual(await normal.locator('#panel .notification').evaluateAll(list=>list.map(b=>b.getAttribute('aria-label'))),
      ['No connection','Connect Plex']);
    await paths(normal);
    await keys(normal,right,down,down,down,down);
    await focus(normal,'Clear all');
    await keys(normal,ok);await focus(normal,'Accessibility');
    assert.equal(await normal.locator('.quickClear').isDisabled(),true);
    assert.match(await normal.locator('.quickEmpty').textContent(),/No notifications/i);
    await keys(normal,up,up,up);
    await paths(normal);
    await keys(normal,right,down,down,down,down);
    await focus(normal,'Remote shortcuts');
    await keys(normal,ok);await focus(normal,'Done');
    await keys(normal,back);await focus(normal,'Remote shortcuts');
    await keys(normal,back);await focus(normal,'Netflix');
    await keys(normal,up,right,right,right);await focus(normal,'Quick settings');
    await keys(normal,ok);await focus(normal,'Switch profile');
    await keys(normal,ok);await focus(normal,'Guest');
    await keys(normal,back);await focus(normal,'Switch profile');
    await keys(normal,left,ok);await focus(normal,'Display & sound');
    await keys(normal,back);await focus(normal,'Settings');
    await keys(normal,back);await focus(normal,'Quick settings');
    await normal.close();

    const simple=await open({simple:true,live:false});
    await keys(simple,up);await focus(simple,'Quick settings');
    await keys(simple,ok);await focus(simple,'Switch profile');
    await defaults(simple,'Display');
    await keys(simple,down);await focus(simple,'Wi-Fi');
    await keys(simple,ok);await focus(simple,'Open LG Settings');
    await keys(simple,back);await focus(simple,'Wi-Fi');
    await keys(simple,up);await focus(simple,'Switch profile');
    await keys(simple,back);await focus(simple,'Quick settings');
    await keys(simple,down,right);await focus(simple,'Netflix');
    await simple.evaluate(k=>pressRemote(k,'keydown'),red);
    await simple.locator('#veil:not([hidden]) #cells').waitFor();
    await simple.evaluate(k=>pressRemote(k,'keyup'),red);
    await focus(simple,'Settings');
    await keys(simple,back);await focus(simple,'Netflix');
    await simple.close();

    // A Simple profile only recalls the local Plex pairing. Exercise the
    // actual shortcut both ways, including a rapid close/reopen on the grid.
    const modes=await open({simple:true,quick:local});
    assert.deepEqual(await modes.evaluate(async()=>{
      await loadMedia();
      return [!!spotlightTimer,plexChecked,performance.getEntriesByName('library-complete').length];
    }),[false,true,0]);
    await keys(modes,green,back,green);
    await modes.waitForTimeout(210);
    await focus(modes,'Settings');
    assert.equal(await modes.evaluate(()=>getComputedStyle(panel).backdropFilter),'none');
    await keys(modes,down,down,down,ok);
    await modes.waitForFunction(()=>!prefs.simple && spotlightTimer && performance.getEntriesByName('library-complete').length);
    await keys(modes,green,down,down,down,ok);
    await modes.waitForFunction(()=>prefs.simple && !spotlightTimer && !menu);
    await modes.close();

    const originals=['clock','prime','live','sound','network','access'];
    const missing=await open({live:false,quick:originals});
    await keys(missing,green);
    assert.deepEqual(await names(missing),['Clock format','Your apps','Display','Audio output','Wi-Fi','Accessibility']);
    assert.deepEqual(await missing.evaluate(()=>TVLayout.load().quick),originals);
    await keys(missing,back);
    await missing.evaluate(async()=>{
      install('amazon','com.webos.app.livetv');
      await Store.refresh();
    });
    await keys(missing,green);
    assert.deepEqual(await names(missing),['Clock format','Prime Video','Live TV','Audio output','Wi-Fi','Accessibility']);
    assert.deepEqual(await missing.evaluate(()=>quickKeys()),originals);
    await missing.close();

    // Existing LG profiles retain their local choices, including known Fire
    // app aliases. QuickLayout is deliberately excluded from Drive backups.
    const edit=await open({quick:saved});
    await keys(edit,green,down);await focus(edit,'Plex');
    assert.deepEqual(await names(edit),['Plex','YouTube','Live TV','TV inputs','Simple mode','Accessibility']);
    await edit.keyboard.down(ok);await edit.locator('.remoteEdit').waitFor();await edit.keyboard.up(ok);
    await focus(edit,'Plex');
    assert.deepEqual(await edit.evaluate(()=>opened),[]);
    await keys(edit,ok,ok,right,down,back);
    assert.deepEqual(await edit.evaluate(()=>quickKeys()),local);
    await keys(edit,ok,ok,right,ok);
    assert.deepEqual(await edit.evaluate(()=>quickKeys()),['youtube','plex',...local.slice(2)]);
    await keys(edit,ok,down,ok);
    await choose(edit,'YouTube');
    assert.match(await edit.locator(':focus').textContent(),/Swap/);
    await keys(edit,ok);
    assert.deepEqual(await edit.evaluate(()=>quickKeys()),local);
    await keys(edit,ok,down,down,ok);
    await choose(edit,'Clock format');
    await keys(edit,ok,back);await focus(edit,'Clock format');
    const changed=['plex','clock',...local.slice(2)];
    assert.deepEqual(await edit.evaluate(()=>TVLayout.load().quick),changed);
    assert.notDeepEqual(await edit.evaluate(()=>TVLayout.load('other').quick),changed);
    await keys(edit,ok,back);await focus(edit,'Clock format');
    await keys(edit,back);await focus(edit,'For you');
    await edit.reload();await ready(edit);
    await keys(edit,green,down);
    assert.deepEqual(await edit.evaluate(()=>quickKeys()),changed);
    await keys(edit,ok);
    assert.deepEqual(await edit.evaluate(()=>opened),['cdp-30']);
    assert.equal(await edit.evaluate(()=>byId('veil').hidden),true);
    await focus(edit,'For you');
    assert.deepEqual(errors,[]);
    console.log('Passed staged Quick Settings defaults, D-pad paths, notices, Back, Simple mode, editor, saved slots and launch.');
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
