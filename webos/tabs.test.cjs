// Exercise the packaged launcher with a TV-sized library and no network.
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
const path=require('node:path');

(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  try {
    const p=await browser.newPage({viewport:{width:1920,height:1080}});
    const errors=[];
    p.on('pageerror',e=>errors.push(e.message));
    await p.route('https://**/*',r=>r.abort());
    await p.route('**/webOSTV.js',r=>r.fulfill({contentType:'application/javascript',body:`
      localStorage.setItem('simply.tv.webos.v1',JSON.stringify({completed:true,guide:false,services:false,
        navSound:false,motion:true,tabs:['Search','For you','Apps','Library']}));
      window.webOS={service:{request(uri,req){
        req.onSuccess({exist:tvInventory.some(t=>t.id===req.parameters.appId)});
      }}};
    `}));
    await p.goto(pathToFileURL(path.resolve(process.argv[2],'index.html')).href);
    await p.waitForFunction(()=>ready && flow.hidden && performance.getEntriesByName('library-complete').length);
    await p.evaluate(()=>{
      const fake=Array.from({length:950},(_,i)=>({key:'local-'+i,name:'Example '+i,app:'test',source:'Demo'}));
      Object.assign(Plex.rows(),{movies:fake,shows:fake.slice(0,38),watching:fake.slice(0,5),guide:fake.slice(20)});
      updateMedia();
    });
    const keys=async(...list)=>{for(const k of list) await p.keyboard.press(k);};
    const focus=async()=>p.evaluate(()=>document.activeElement.getAttribute('aria-label'));
    await keys('ArrowLeft','ArrowRight','ArrowRight','ArrowRight');
    assert.equal(await focus(),'Library');
    const count=await p.evaluate(()=>{window.initial=rails;return [rails.querySelectorAll('.card').length,rows.map(x=>x.items.length)]});
    assert(count[0]<=18 && count[1].includes(950),'Bound the first render without dropping titles');
    await keys('ArrowLeft','ArrowLeft','ArrowLeft','ArrowRight','ArrowRight','ArrowRight');
    assert.equal(await p.evaluate(()=>initial===rails),true);
    await p.evaluate(()=>select(rows.findIndex(r=>r.items.length===950),941));
    assert.equal(await focus(),'Example 941');
    await keys(...Array(15).fill('ArrowRight'));
    assert.equal(await focus(),'Example 949');
    const bounds=await p.locator(':focus').boundingBox();
    assert(bounds.x>50 && bounds.x+bounds.width<1880 && bounds.y>80 && bounds.y+bounds.height<1080,JSON.stringify(bounds));
    await keys('Enter','Escape');
    assert.equal(await focus(),'Example 949');
    await keys(...Array(23).fill('ArrowLeft'));
    assert.equal(await focus(),'Example 926');
    assert((await p.evaluate(()=>rows[position()[0]].track.children.length))<=8);
    await keys('Escape');
    assert.equal(await focus(),'Library');
    await keys('ArrowLeft','ArrowLeft','ArrowLeft');
    assert.equal(await focus(),'Search');
    await keys('ArrowDown','Enter','a','Escape','Escape');
    await p.evaluate(()=>{setViewer(null);goHome()});
    assert.equal(await p.evaluate(()=>[...tabViews.values()].some(t=>t.rails===initial)),false);
    assert.deepEqual(errors,[]);
    console.log('Passed tab reuse, 950-item shelves, offscreen selection, scrolling bounds, Back and profile reset.');
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
