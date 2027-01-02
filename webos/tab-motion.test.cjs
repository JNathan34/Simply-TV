// node webos/tab-motion.test.cjs build/webos/stage-...
// Exercise the packaged HTML/CSS/JS with actual Chromium animation timing.
// App inventory, LG service calls and the profile are synthetic and isolated.
const assert=require('node:assert/strict');
const path=require('node:path');
const {chromium}=require('playwright');

(async()=>{
  const stage=path.resolve(process.argv[2]);
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  const errors=[];
  async function open({simple=false,motion=false,reduce=false}={}) {
    const page=await browser.newPage({viewport:{width:1920,height:1080},reducedMotion:reduce?'reduce':'no-preference'});
    page.setDefaultTimeout(4500);
    page.on('pageerror',e=>errors.push(e.message));
    await page.route('**/*',route=>{
      const url=new URL(route.request().url());
      if(url.origin!=='https://simply.invalid') return route.abort();
      const name=url.pathname.slice(1)||'index.html';
      if(name==='inventory.js'||name==='webOSTV.js') return route.fulfill({contentType:'application/javascript',body:''});
      return route.fulfill({path:path.join(stage,name)});
    });
    await page.addInitScript(({simple,motion})=>{
      localStorage.setItem('simply.tv.webos.v1',JSON.stringify({simple,motion,completed:true,
        guide:false,services:false,navSound:false,pins:['youtube','plex','netflix']}));
      window.opened=[];
      window.webOS={service:{request(uri,req){
        if(req.method==='launch') {opened.push(req.parameters.id);return req.onSuccess({returnValue:true});}
        req.onSuccess({exist:['cdp-30','netflix','youtube.leanback.v4'].includes(req.parameters.appId)});
      }}};
      window.tvInventory=[];
      // Record the native animations even on slow machines where a legitimate
      // short transition can finish between two Playwright round trips.
      window.transitions=[];
      const animate=Element.prototype.animate;
      Element.prototype.animate=function(...args) {
        const animation=animate.apply(this,args);
        if(['content','tabPill','stage','hero','appsHeading'].includes(this.id)) {
          const frames=animation.effect.getKeyframes();
          transitions.push({id:this.id,duration:animation.effect.getTiming().duration,
            x:frames.map(f=>new DOMMatrixReadOnly(f.transform||'none').m41),
            alpha:frames.map(f=>Number(f.opacity))});
        }
        return animation;
      };
      window.sendKey=(keyCode,repeat=false)=>{
        for(const type of ['keydown','keyup']) document.activeElement.dispatchEvent(
          new KeyboardEvent(type,{keyCode,repeat:repeat && type==='keydown',bubbles:true,cancelable:true}));
      };
    },{simple,motion});
    await page.goto('https://simply.invalid/');
    await page.waitForFunction(()=>ready && (prefs.simple ? plexChecked : performance.getEntriesByName('library-complete').length) &&
      appList().apps.some(t=>t.key==='youtube') && document.activeElement.matches('button'));
    assert.deepEqual(await page.evaluate(()=>transitions),[],'Startup should not slide in a tab');
    return page;
  }
  const focus=async(page,name)=>assert.equal(await page.locator(':focus').getAttribute('aria-label'),name);
  async function settled(page) {
    await page.waitForFunction(()=>byId('tabPill').hidden &&
      Array.from(document.querySelectorAll('#content,#tabPill,#stage,#hero,#appsHeading,#nav button'))
        .every(node=>!node.getAnimations().length));
    assert.equal(await page.evaluate(()=>{
      const style=getComputedStyle(byId('content'));
      const matrix=new DOMMatrixReadOnly(style.transform);
      return matrix.isIdentity && style.opacity==='1' && style.pointerEvents!=='none' &&
        document.activeElement.isConnected && document.querySelectorAll('#rails').length===1;
    }),true,'Content must finish at rest and remain interactive');
  }
  try {
    const page=await open();
    await focus(page,'For you');
    await page.evaluate(()=>showTab(page));
    assert.deepEqual(await page.evaluate(()=>transitions),[],'Reselecting the current tab should stay still');
    const directions=[];
    for(const [key,expected] of [['ArrowRight','Apps'],['ArrowLeft','For you']]) {
      await page.keyboard.press(key);
      await focus(page,expected);
      await settled(page);
      const events=await page.evaluate(()=>transitions.splice(0));
      const content=events.find(e=>e.id==='content'),pill=events.find(e=>e.id==='tabPill');
      assert.ok(content && content.duration>0 && Math.min(...content.alpha)<Math.max(...content.alpha),
        'Tab content must visibly fade');
      assert.ok(content.x[0] && content.x.at(-1)===0,'Tab content must slide to its rest position');
      assert.ok(pill && pill.duration>0 && pill.x[0]!==pill.x.at(-1),'The tab pill must slide');
      directions.push(Math.sign(content.x[0]));
      await focus(page,expected);
    }
    assert.equal(directions[0],-directions[1],'Content must reverse direction with navigation');

    // Simulate a group of newly intersecting posters. A fast reversal must
    // discard any work for the old screen before the next frame.
    assert.deepEqual(await page.evaluate(async()=>{
      sendKey(39);
      const loaded=[];
      for(let i=0;i<6;i++) {
        const b=document.createElement('div');
        b.loadArt=()=>loaded.push(i);
        rails.appendChild(b);
        pendingCards.add(b);
      }
      loadVisibleCards();
      const first=loaded.slice();
      sendKey(37);
      await new Promise(resolve=>requestAnimationFrame(resolve));
      return [first,loaded,pendingCards.size];
    }),[[0,1],[0,1],0]);
    await settled(page);

    // No artificial pauses between commands. In-flight animations cannot
    // block navigation, consume OK or restore focus from a previous tab.
    const simultaneous=await page.evaluate(()=>{
      for(let i=0;i<8;i++) [39,39,37,37,37,39].forEach((code,j)=>sendKey(code,j===1||j===3||j===4));
      sendKey(39);
      return ['content','tabPill','hero','stage','appsHeading'].map(id=>byId(id).getAnimations().length);
    });
    assert.ok(simultaneous.every(n=>n<=1),'Rapid repeats must cancel displaced animations');
    await focus(page,'Apps');
    await page.evaluate(()=>{sendKey(37);sendKey(40);});
    await focus(page,'YouTube');
    await settled(page);
    await focus(page,'YouTube');
    await page.evaluate(()=>{sendKey(38);sendKey(39);sendKey(13);});
    await focus(page,'YouTube');
    await settled(page);
    await focus(page,'YouTube');
    assert.deepEqual(await page.evaluate(()=>opened),[],'OK from a tab should enter the row exactly once');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('ArrowLeft');
    await page.getByRole('button',{name:'Search',exact:true}).click();
    await focus(page,'Search');
    await settled(page);
    await page.keyboard.press('ArrowDown');
    await focus(page,'Search titles and apps');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('ArrowRight');
    await page.locator('#rails .tile.youtube').first().click();
    assert.deepEqual(await page.evaluate(()=>opened),['youtube.leanback.v4']);
    await settled(page);
    await page.close();

    for(const mode of [{motion:true},{reduce:true},{simple:true}]) {
      const quiet=await open(mode);
      if(mode.simple) {
        await quiet.evaluate(()=>showTab(tabs.indexOf('Apps')));
        assert.equal(await quiet.locator('#screen.simple .tile:focus').count(),1);
      } else {
        await quiet.keyboard.press('ArrowRight');await focus(quiet,'Apps');
        await quiet.keyboard.press('ArrowLeft');await focus(quiet,'For you');
      }
      await settled(quiet);
      assert.deepEqual(await quiet.evaluate(()=>transitions),[],JSON.stringify(mode));
      await quiet.close();
    }
    assert.deepEqual(errors,[]);
    console.log('Passed staged tab motion, reversal, rapid repeats, immediate OK/Down, pointer controls and all reduced-motion cases.');
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
