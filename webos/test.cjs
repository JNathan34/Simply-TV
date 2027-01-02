// Offline integration of the actual staged app, including the LG service boundary.
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
const {pathToFileURL} = require('node:url');
const path = require('node:path');
(async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROME_BIN || undefined});
  try {
    const page = await browser.newPage({viewport:{width:1920,height:1080}});
    const errors = [];
    page.setDefaultTimeout(5000);
    page.on('pageerror', err=>errors.push(err.message));
    await page.route('https://**/*',route=>route.abort());
    await page.route('**/webOSTV.js', route=>route.fulfill({contentType:'application/javascript',body:`
      const tvApps=['netflix','youtube.leanback.v4','cdp-30','com.webos.app.livetv','amazon','com.webos.app.discovery','com.webos.app.hdmi1'];
      window.webOS = {service:{request(uri,req){
        const ok=data=>req.onSuccess({data});
        if(uri.endsWith('simplytv.google')) {
          if(req.method==='start') return ok({code:'DEMO-CODE',url:'https://www.google.com/device',qrUrl:'https://www.google.com/device',wait:520,expiresAt:Date.now()+10000});
          if(req.method==='poll') return ok({user:{id:'a'.repeat(64),name:'Alex',drive:true,youtube:false}});
          if(req.method==='restore') {
            const settings=TVLayout.load('sample');
            Object.assign(settings,{wall:4,clock:true,twelve:false,appsSelected:['youtube','netflix','org.xbmc.kodi'],pins:['netflix','youtube'],size:2,
              tabs:['Search','For you','Movies','Shows','Apps','Library'],guide:false,services:false,navSound:false});
            const layout=TVLayout.encode(settings);
            return ok({layout,library:[{format:1,writer:'b'.repeat(32),account:'_VPkN8s4gKTefA_1b7MAld9W0FTNmjqNOfTKE33mGI4',choices:[
              ['Wl_l64CF8sWp9aN6gdyffzzCzzoy3u3qSyBt26A_4YQQ',1,{p:'YouTube',t:'Postcards',f:'Nature',id:'01234abcdEF',o:1}]
            ]}]});
          }
          if(req.method==='prepareBackup') return ok({saved:1,version:'1'});
          if(req.method==='backupLayout') { window.writes++; return ok({saved:1}); }
          return ok({});
        }
        if(req.method==='launch'){
          window.opened=req.parameters.id;req.onSuccess({returnValue:true});
        } else req.onSuccess({exist:!location.search && tvApps.includes(req.parameters.appId)});
      }}};
      window.writes=0;
    `}));
    const target=pathToFileURL(path.join(process.argv[2],'index.html')).href;
    const keys=async(...seq)=>{for(const k of seq) await page.keyboard.press(k);};
    const focus=async label=>{
      await page.waitForFunction(expected=>document.activeElement.getAttribute('aria-label')===expected,label)
        .catch(async()=>assert.equal(await page.evaluate(()=>document.activeElement.getAttribute('aria-label')),label,JSON.stringify(errors)));
    };
    const state=expression=>page.evaluate(expression);
    await page.goto(target);
    await focus('Sign in with Google');
    await keys('Enter');await page.waitForSelector('.codeBox canvas');
    await keys('Escape');await focus('Sign in with Google');
    await keys('ArrowDown','Enter');await page.waitForSelector('.appStrip .tile');
    await keys('ArrowDown','Enter');await focus('Connect Plex');
    await keys('ArrowDown','Enter');await focus('Start watching');
    await keys('Enter');await focus('For you');
    await keys('ArrowDown');await focus('YouTube');
    await keys('Enter');assert.equal(await state('window.opened'),'youtube.leanback.v4');
    await page.keyboard.down('Enter');await page.waitForTimeout(640);await page.keyboard.up('Enter');
    assert.equal(await state("flow.querySelectorAll('.settingRow > .symbol:first-child').length"),5);
    await focus('Open');await keys('ArrowDown','ArrowDown','Enter','ArrowRight','Enter');
    assert.equal(await state('appList().pins[1].key'),'youtube');
    await keys('Escape','ArrowLeft');await focus('Search');
    await keys('ArrowDown','Enter','y','o','u','ArrowUp');await focus('YouTube');
    await keys('Escape','Escape','ArrowRight','ArrowRight');await focus('Apps');
    await state("document.querySelector('.track .store').click()");
    assert.equal(await state('window.opened'),'com.webos.app.discovery');
    await keys('ArrowRight','ArrowRight','Enter');await focus('Switch profile');
    await keys('ArrowLeft','Enter');await focus('Display & sound');
    await keys('ArrowDown','ArrowDown','ArrowDown','ArrowRight');await focus('Simple mode');
    await keys('Enter','Escape','Escape','Escape','ArrowDown');
    assert.equal(await state("screenEl.classList.contains('simple')"),true);
    const originalPins=await state('prefs.pins.slice()');
    await page.keyboard.down('Enter');await page.waitForTimeout(650);await page.keyboard.up('Enter');
    await focus('Open');
    assert.deepEqual(await state("Array.from(flow.querySelectorAll('.settingRow'),b=>b.getAttribute('aria-label'))"),['Open','Move','Unpin from Simple mode','Choose apps']);
    assert.equal(await state("flow.querySelectorAll('.settingRow > .symbol:first-child').length"),4);
    if(process.env.MENU_PREVIEW)await page.locator('.dialog').screenshot({path:process.env.MENU_PREVIEW});
    await keys('ArrowDown','Enter','ArrowRight');
    assert.equal(await state('moving.key'),'appOrder');
    await keys('Escape');
    await state("prefs.lgHidden.push('live')");
    await page.keyboard.down('Enter');await page.waitForTimeout(650);await page.keyboard.up('Enter');
    await keys('ArrowDown','ArrowDown','ArrowDown','Enter');
    await page.waitForSelector('.appStrip');
    await keys('ArrowRight','Enter');
    await page.evaluate(()=>document.activeElement.dispatchEvent(new KeyboardEvent('keydown',{keyCode:461,bubbles:true})));
    assert.equal(await page.locator('#rails .tile.netflix').count(),0);
    assert(await state('TVLayout.load().simpleHidden.includes("netflix")'));
    assert(await state('prefs.lgHidden.includes("live") && !prefs.simpleHidden.includes("live")'));
    assert.deepEqual(await state('prefs.pins'),originalPins);
    await page.locator('#rails .tile.youtube').first().focus();
    await page.keyboard.down('Enter');await page.waitForTimeout(650);await page.keyboard.up('Enter');
    await keys('ArrowDown','ArrowDown');await focus('Unpin from Simple mode');await keys('Enter');
    assert.equal(await page.locator('#rails .tile.youtube').count(),0);
    assert(await state("document.activeElement.matches('.tile')&&appList().apps.some(a=>a.key==='youtube')"));
    await page.reload();await page.waitForSelector('.simple .tile');
    assert.equal(await page.locator('#rails .tile.youtube').count(),0);
    await page.keyboard.down('Enter');await page.waitForTimeout(650);await page.keyboard.up('Enter');
    await keys('ArrowDown','ArrowDown','ArrowDown','Enter');await focus('YouTube');
    assert.equal(await state("document.activeElement.getAttribute('aria-pressed')"),'false');
    await keys('Enter','ArrowRight','Enter');
    const rowsToContinue=await page.locator('.appStrip button').count();
    await keys(...Array(Math.ceil(rowsToContinue/5)).fill('ArrowDown'));
    await focus('Continue');await keys('Enter');
    await page.waitForSelector('#rails .tile.netflix');
    await page.waitForSelector('#rails .tile.youtube');
    assert.deepEqual(await state('prefs.pins'),originalPins);
    await page.reload();await page.waitForSelector('.simple .tile');
    await keys('ArrowUp','Enter','Enter');await focus('Guest');
    await keys('ArrowRight','Enter');await focus('Sign in with Google');
    await keys('Enter');await page.waitForSelector('canvas');
    await focus('Restore layout');await keys('Enter');await focus('Start watching');await keys('Enter');await focus('For you');
    await page.waitForFunction(()=>media.some(t=>t.name==='Postcards'));
    assert.deepEqual(await state('[prefs.wall,prefs.twelve,prefs.size,prefs.saved.length,appList().pins[0].key,appList().missing.length]'),[4,false,2,1,'netflix',1]);
    assert.equal(await state("appList().apps.some(a=>a.key==='plex')"),true);
    assert.equal(await state("appList().pins.some(a=>a.key==='store')"),true);
    await keys('ArrowRight');await focus('Movies');
    await keys('ArrowRight','ArrowRight','ArrowRight','ArrowDown');await focus('Postcards');
    await keys('Enter');await focus('▶  Watch now');await keys('ArrowRight','ArrowRight','Enter');
    assert.equal(await state('prefs.liked.length'),1);
    await keys('Escape');await focus('Postcards');
    assert.equal(await state('window.writes'),0);
    await page.reload();await focus('For you');
    assert.deepEqual(await state('[!!viewer,prefs.wall,prefs.liked.length,TVLayout.load().simple]'),[true,4,1,true]);
    await state("driveMenu(()=>{dismissFlow();showTab(1);})");
    await focus('Restore layout');await keys('ArrowDown','Enter');await focus('Cancel');
    await keys('Enter');await focus('Restore layout');assert.equal(await state('window.writes'),0);
    await keys('ArrowDown','Enter');await focus('Cancel');await keys('ArrowDown','Enter');
    await focus('Restore layout');assert.equal(await state('window.writes'),1);
    await keys('Escape');await focus('For you');
    await state('activity=Date.now()-240000;ambientTick()');
    assert.equal(await state('ambientActive'),true);
    await keys('ArrowRight','Escape');
    assert.equal(await state('ambientActive'),false);
    await state('localStorage.clear()');
    await page.goto(target+'?noApps');
    await focus('Sign in with Google');
    await keys('ArrowDown','Enter');await page.waitForSelector('.appStrip .tile');
    await keys('ArrowDown','Enter');await focus('Start watching');
    assert.equal(await state("catalogue.some(t=>t.key==='plex' && t.id)"),false);
    await keys('Enter');
    await focus('For you');await keys('ArrowDown');await focus('Appstore');
    await keys('Enter');await focus('Check again');await keys('Escape');await focus('Appstore');
    assert.deepEqual(errors,[]);
    console.log('Pass: guest setup, QR and cancellation, profile isolation, Google restore, Plex prompt, tabs, search, app launch, long press, move, settings, Simple mode, library, persistence, screensaver and missing apps.');
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
