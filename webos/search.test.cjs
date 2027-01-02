// Run with "node webos/search.test.cjs build/webos/stage-..." after packaging.
// This test uses the local app and synthetic data. It never connects to a TV.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  const stage=path.resolve(process.argv[2]);
  try {
    const page=await browser.newPage({viewport:{width:1920,height:1080}});
    page.setDefaultTimeout(4000);
    const errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.route('**/*',route=>{
      const url=new URL(route.request().url());
      if(url.origin!=='https://simply.invalid') return route.abort();
      const filename=url.pathname.slice(1)||'index.html';
      if(filename==='inventory.js') return route.fulfill({contentType:'application/javascript',body:'window.tvInventory=[];'});
      if(filename==='webOSTV.js') return route.fulfill({contentType:'application/javascript',body:`
        localStorage.setItem('simply.tv.webos.v1',JSON.stringify({completed:true,navSound:false,
          guide:false,services:false,pins:['youtube','plex','netflix']}));
        window.webOS={service:{request(uri,req){
          req.onSuccess({exist:['cdp-30','netflix','youtube.leanback.v4','com.webos.app.livetv'].includes(req.parameters.appId)});
        }}};
      `});
      const source=path.join(__dirname,filename);
      const file=fs.existsSync(source)?source:path.join(stage,filename);
      return fs.existsSync(file)?route.fulfill({path:file}):route.abort();
    });
    const keys=async(...seq)=>{for(const k of seq) await page.keyboard.press(k);};
    const focus=async name=>assert.equal(await page.locator(':focus').getAttribute('aria-label'),name);
    const submit=()=>page.evaluate(()=>document.querySelector('.find-submit').click());
    await page.goto('https://simply.invalid/');
    await page.waitForFunction(()=>ready && appList().apps.some(t=>t.key==='plex') &&
      performance.getEntriesByName('library-complete').length>0);
    await page.evaluate(()=>{
      const series=Array.from({length:1200},(_,i)=>({origin:0,app:'plex',source:'Plex',key:'0:server:'+i,
        genre:'Comedy, Genre '+i%15,year:'2020',name:'A Test Film '+i}));
      series.push({...series[0],key:'prefix',name:'Test case'},{...series[0],key:'exact',name:'Test'});
      const s=Plex.rows();
      Object.assign(s,{movies:series,watching:series.slice(0,5),recent:series.slice(10,82)});
      videos=series.slice(0,20).map((t,i)=>({...t,key:'1::'+i,name:'My Test Video '+i,app:'youtube',origin:1}));
      media=series.concat(videos);
      window.requests=[];
      Plex.search=(term,options)=>new Promise(resolve=>requests.push({term,options,resolve}));
      Plex.linked=()=>true;
      window.reads=0;
      const offset=Object.getOwnPropertyDescriptor(HTMLElement.prototype,'offsetLeft');
      Object.defineProperty(HTMLElement.prototype,'offsetLeft',{get(){
        if(this.closest('.find-results')) reads++;
        return offset.get.call(this);
      }});
      showTab(0);
    });
    await focus('Search');
    assert.equal(await page.evaluate(()=>searchCanReuse() && !reads && !requests.length),true);
    assert.ok(await page.locator('.find-results button').count()<=34);
    await page.evaluate(()=>{window.before=rows[0].section;});
    await keys('ArrowRight','ArrowLeft');await focus('Search');
    assert.equal(await page.evaluate(()=>rows[0].section===before && searchCanReuse()),true);
    await keys('ArrowDown','ArrowDown');await focus('Comedy');
    await keys('Enter');await focus('A Test Film 0');
    assert.equal(await page.evaluate(()=>searchCanReuse()),false);
    await keys('ArrowUp');await focus('Comedy');
    await keys('ArrowUp','Enter');await focus('q');
    await page.evaluate(()=>{window.original=Array.from(document.querySelectorAll('.find-keys button'));});
    await keys('t','e','s','t');
    assert.deepEqual(await page.evaluate(()=>[query,original.length,original.every(b=>b.isConnected),
      rows[1].items.map(t=>t.name),searchCanReuse()]),
      ['test',37,true,['Test','Test case','A Test Film 0','A Test Film 1','A Test Film 2'],false]);
    await page.waitForFunction(()=>requests.length===1);
    assert.equal(await page.evaluate(()=>requests[0].options.guide),false);
    await keys('z');
    await page.waitForFunction(()=>requests.length===2);
    await page.evaluate(()=>{
      requests[1].resolve([{name:'Newest',key:'new',app:'plex'}]);
      requests[0].resolve([{name:'Obsolete',key:'old',app:'plex'}]);
    });
    await page.waitForFunction(()=>document.querySelector('.find-preview button[aria-label="Newest"]'));
    await focus('q');
    await keys('Backspace');
    await page.evaluate(()=>{prefs.searchGuide=true;});
    await submit();
    await page.waitForFunction(()=>requests.length===3);
    await focus('Test');
    assert.deepEqual(await page.evaluate(()=>[requests[2].term,requests[2].options.guide,rows[1].items.length,
      rows[1].track.children.length<=7,prefs.queries[0]]),['test',true,1202,true,'test']);
    await keys(...Array(16).fill('ArrowRight'));await focus('A Test Film 14');
    assert.equal(await page.evaluate(()=>rows[1].track.style.transform.includes('translateX(-')),true);
    await page.evaluate(()=>requests[2].resolve([{key:'newer',app:'plex',name:'Test results'}]));
    await focus('A Test Film 14');
    await keys('ArrowDown');await focus('My Test Video 0');
    assert.equal(await page.evaluate(()=>rows[1].track.style.transform),'');
    await keys('Escape');await focus('Search titles and apps');
    await keys('ArrowRight','Enter','Enter');await focus('q');
    await page.keyboard.down('Enter');await page.waitForFunction(()=>query==='1');await page.keyboard.up('Enter');
    await keys('ArrowDown','ArrowDown','Enter','ArrowUp','Enter');
    assert.equal(await page.evaluate(()=>query),'1A');
    await keys('ArrowDown','ArrowLeft');
    await page.keyboard.down('Enter');await page.waitForFunction(()=>query==='');await page.keyboard.up('Enter');
    await keys('ArrowDown','ArrowRight','Enter');
    assert.equal(await page.evaluate(()=>document.querySelector('.find-keys button').getAttribute('aria-label')),'1');
    await keys('b','b');await page.waitForFunction(()=>requests.length===4);
    await page.evaluate(()=>{
      showTab(1);
      requests[3].resolve([{key:'old',app:'plex',name:'Old profile'}]);
    });
    await focus('For you');
    await keys('ArrowLeft');await focus('Search');
    assert.equal(await page.evaluate(()=>query==='' && !rows.some(row=>row.items.some(item=>item.key==='old'))),true);
    await keys('ArrowDown','ArrowDown');await focus('test');
    await keys('Enter');await focus('Test');
    await page.waitForFunction(()=>requests.length===5);
    await page.evaluate(()=>{
      setViewer(null);
      requests[4].resolve([{key:'old',app:'plex',name:'Old profile'}]);
      showTab(0);
    });
    assert.equal(await page.evaluate(()=>query==='' && !rows.some(row=>row.items.some(item=>item.key==='old'))),true);
    assert.deepEqual(errors,[]);
    console.log('Passed Search entry, genre selection, keyboard reuse, ordering, range navigation, stale queries, history and guide privacy.');
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
