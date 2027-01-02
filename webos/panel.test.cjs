'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path');
const dir=path.resolve(process.argv[2]);
const info=JSON.parse(fs.readFileSync(path.join(dir,'appinfo.json')));
assert.equal(info.defaultWindowType,'overlay');
assert.equal(info.transparent,true);
assert.equal(info.visible,false);
const launcher='uk.plexpoint.simplytv';
const tiles=[['network','Network','wifi','',false],['screen','Screensaver','ambient'],
  ['youtube','YouTube','app'],['bluetooth','Bluetooth','bluetooth','LG Settings'],
  ['sound','Audio output','display','LG Settings'],['access','Accessibility','access']];
for(const t of tiles){if(t.length===3)t.push('');if(t.length===4)t.push(false);}
const data={tiles,theme:2,contrast:false,motion:true,twelve:true};
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  const errors=[];
  async function open(custom=false,offline=false){
    const page=await browser.newPage({viewport:{width:1920,height:1080}});
    page.setDefaultTimeout(3500);
    page.on('pageerror',e=>errors.push(e.message));
    await page.route('**/*',r=>{
      const u=new URL(r.request().url());
      if(u.host!=='panel.invalid')return r.abort();
      const file=u.pathname.slice(1)||'index.html';
      if(file==='webOSTV.js')return r.fulfill({body:''});
      return r.fulfill({path:path.join(dir,file)});
    });
    await page.addInitScript(({custom,data,offline})=>{
      window.webOSSystem={launchParams:JSON.stringify(custom&&!localStorage.getItem('simply.tv.panel.view.v1')?{simplyTVAction:'storeLayout',layout:{...data,token:'omitted'}}:{})};
      window.closedCount=0;window.close=()=>closedCount++;window.launches=[];
      window.webOS={service:{request(uri,o){

        if(o.method==='getStatus')return o.onSuccess({returnValue:true,isInternetConnectionAvailable:!offline,wired:{state:'connected'}});
        if(o.method==='launch'){launches.push(o.parameters);o.onSuccess({returnValue:true});return;}
        throw Error('unexpected method');
      }}};
    },{custom,data,offline});
    await page.goto('https://panel.invalid/');
    if(custom){
      await page.waitForFunction(()=>closedCount===1);
      assert.equal(await page.evaluate(()=>rendered),false);
      assert.equal(await page.evaluate(()=>localStorage.getItem('simply.tv.panel.view.v1').includes('omitted')),false);
      await page.reload();
    }
    await page.waitForSelector('#cells svg.ethernet');
    return page;
  }
  try {
    const p=await open();
    const current=page=>page.locator(':focus').getAttribute('aria-label');
    const press=async(page,...keys)=>{for(const k of keys)await page.keyboard.press(k);};
    assert.equal(await current(p),'Settings');
    assert.equal(await p.evaluate(()=>getComputedStyle(document.body).backgroundColor),'rgba(0, 0, 0, 0)');
    await press(p,'ArrowDown','ArrowRight');
    assert.equal(await current(p),'Ethernet');
    await p.waitForTimeout(300);
    await p.screenshot({path:path.join(dir,'..','panel-preview.png'),omitBackground:true});
    await press(p,'ArrowDown','ArrowDown','ArrowDown');
    assert.equal(await current(p),'Remote shortcuts');
    await press(p,'Escape');
    await p.waitForFunction(()=>closedCount===1);
    assert.deepEqual(await p.evaluate(()=>launches),[]);
    const q=await open(true);
    await press(q,'ArrowDown');
    assert.equal(await current(q),'Ethernet');
    await press(q,'ArrowDown');
    assert.equal(await current(q),'YouTube');
    await press(q,'Enter');
    assert.deepEqual(await q.evaluate(()=>launches),[{id:launcher,params:{simplyTVAction:'quickSettings',panelDestination:'youtube'}}]);
    assert.equal(await q.evaluate(()=>closedCount),1);
    const r=await open(false,true);
    assert.equal(await r.locator('.notification').count(),1);
    await press(r,'ArrowRight','ArrowDown','Enter');
    assert.deepEqual(await r.evaluate(()=>launches),[{id:'com.palm.app.settings'}]);
    const t=await open();
    await press(t,'ArrowDown');
    await t.keyboard.down('Enter');await t.waitForTimeout(570);await t.keyboard.up('Enter');
    assert.equal(await t.evaluate(()=>launches.length),1);
    assert.equal(await t.evaluate(()=>launches[0].params.panelDestination),'edit:0');
    assert.deepEqual(errors,[]);
    console.log('PASS: transparent window, shared grid, layout handoff, saved layout, D-pad, notices, LG settings, Back and held OK.');
  }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
