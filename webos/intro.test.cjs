// Exercise the packaged launcher. Run with a stage directory and, optionally,
// an output folder for deterministic 60 fps frames with a disposable viewer.
const {chromium}=require('playwright');
const fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const dir=path.resolve(process.argv[2]),frames=process.argv[3];
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  const errors=[];
  async function open(options={}){
    const p=await browser.newPage({viewport:{width:1920,height:1080},
      reducedMotion:options.reduce?'reduce':'no-preference'});
    p.setDefaultTimeout(4600);
    p.on('pageerror',e=>errors.push(e.message));
    await p.route('**/*',r=>{
      const u=new URL(r.request().url());
      if(u.host!=='tv.invalid')return r.abort();
      const file=u.pathname.slice(1)||'index.html';
      if(file==='webOSTV.js'||file==='inventory.js')return r.fulfill({contentType:'application/javascript',body:''});
      return r.fulfill({path:path.join(dir,file)});
    });
    await p.addInitScript(options=>{
      localStorage.setItem('simply.tv.webos.v1',JSON.stringify({
        completed:true,simple:!!options.simple,motion:!!options.motion,guide:false,services:false,
        navSound:false,weather:false,pins:['youtube','plex','netflix']}));
      if(options.manual){
        const animate=Element.prototype.animate;
        window.poses=[];
        Element.prototype.animate=function(...args){
          const a=animate.apply(this,args);
          if(this.closest('#startup')){
            a.pause();
            a.currentTime=0;
            poses.push({a,fade:this.id==='startup'});
          }
          return a;
        };
      }
      window.tvInventory=[];
      window.webOSSystem={launchParams:JSON.stringify(options.quick?{simplyTVAction:'quickSettings'}:
        options.wake?{simplyTVAction:'wake',wakeId:'initial'}:{})};
      window.webOS={service:{request(uri,r){
        if(r.method==='getAppLoadStatus')return r.onSuccess({exist:['youtube.leanback.v4','cdp-30','netflix'].includes(r.parameters.appId)});
        if(r.onFailure)r.onFailure({});
      }}};
    },options);
    if(options.manual){
      const time=new Date('2027-01-02T10:00:00Z');
      await p.clock.install({time});
      await p.clock.pauseAt(new Date(+time+2000));
    }
    await p.goto('https://tv.invalid/');
    await p.evaluate(()=>document.fonts.ready.then(()=>true));
    if(options.manual){
      await p.waitForFunction(()=>window.poses.length>=8,null,{polling:20});
      let before=0;
      p.pose=async ms=>{
        if(ms>1120 && before<1120)await p.pose(1120);
        if(ms>1290 && before<1290)await p.pose(1290);
        if(ms>before)await p.clock.runFor(ms-before);
        before=ms;
        await p.evaluate(ms=>{
          for(const {a,fade} of poses) {
            if(a.playState==='idle')continue;
            const end=a.effect.getComputedTiming().endTime;
            const t=fade?Math.max(0,ms-Fire.intro.fade):ms;
            a.currentTime=Math.min(t,end);
            if(t>=end && a.onfinish){const fn=a.onfinish;a.onfinish=null;fn();}
          }
        },ms);
      };
    }
    return p;
  }
  try{
    const p=await open({manual:true,simple:true});
    assert.deepEqual(await p.evaluate(()=>[Fire.intro.fade,Fire.intro.end]),[1280,1510]);
    const current=()=>p.evaluate(()=>{
      const root=byId('startup'),word=root.querySelector('span'),logo=root.querySelector('.markCrop');
      return {hidden:root.hidden,count:root.childElementCount,
        opacity:root.hidden?0:Number(getComputedStyle(root).opacity),title:word&&Number(getComputedStyle(word).opacity),
        x:logo&&logo.getBoundingClientRect().x,width:word&&word.offsetWidth};
    });
    await p.pose(300);
    const dot=await current();
    assert(!dot.hidden&&dot.title===0&&dot.opacity===1);
    assert(await p.evaluate(()=>screenEl.hasAttribute('data-opening')));
    await p.pose(830);
    const mid=await current();
    assert(mid.title>0&&mid.title<1&&mid.x<dot.x);
    await p.pose(1250);
    const full=await current();
    assert(full.x<mid.x&&full.title===1&&full.width>300&&full.width<530);
    assert(full.opacity>.99&&full.opacity<1);
    assert(await p.evaluate(()=>!screenEl.hasAttribute('data-opening')));
    await p.pose(1425);
    const fade=await current();
    assert(fade.opacity>0&&fade.opacity<1);
    await p.pose(1570);
    assert.deepEqual(await current(),{hidden:true,count:0,opacity:0,title:null,x:null,width:null});

    await p.evaluate(()=>document.dispatchEvent(new Event('webOSRelaunch')));
    assert((await current()).hidden);
    await p.close();
    // A stalled Home paint must not spend the fade behind a still logo.
    const slow=await open({simple:true,manual:true});
    await slow.pose(1120);
    await slow.clock.fastForward(1226);
    assert(await slow.evaluate(()=>TVIntro.active && !poses.some(p=>p.fade)));
    await slow.clock.runFor(100);
    assert(await slow.evaluate(()=>TVIntro.active && poses.some(p=>p.fade)));
    await slow.close();
    for(const options of [{motion:true},{reduce:true},{quick:true}]){
      const q=await open(options);
      assert.equal(await q.locator('#startup').isVisible(),false);
      assert.equal(await q.evaluate(()=>performance.getEntriesByName('intro-start').length),0);
      await q.close();
    }
    const r=await open({manual:true});
    await r.clock.runFor(120);
    assert.equal(await r.locator('#startup').isVisible(),true);
    await r.keyboard.press('ArrowRight');
    assert.equal(await r.locator('#startup').isVisible(),false);
    assert.equal(await r.evaluate(()=>screenEl.hasAttribute('data-opening')),false);
    assert.equal(await r.evaluate(()=>document.activeElement.textContent),'Apps');
    await r.close();
    const home=await open({simple:true,manual:true});
    await home.clock.runFor(380);
    await home.evaluate(()=>document.dispatchEvent(new Event('webOSRelaunch')));
    assert.equal(await home.locator('#startup').isVisible(),false);
    assert(await home.evaluate(()=>!screenEl.hasAttribute('data-opening')&&!!document.activeElement.closest('.tile')));
    await home.close();
    const warm=await open({simple:true,manual:true,wake:true});
    const send=(wakeId)=>warm.evaluate(wakeId=>{
      const detail=wakeId?{simplyTVAction:'wake',wakeId}:{};
      document.dispatchEvent(new CustomEvent('webOSRelaunch',{detail}));
    },wakeId);
    const visibility=hidden=>warm.evaluate(hidden=>{
      Object.defineProperty(document,'hidden',{configurable:true,value:hidden});
      document.dispatchEvent(new Event('visibilitychange'));
    },hidden);
    await warm.pose(1660);
    await send('initial');
    assert(await warm.evaluate(()=>TVIntro.stats.reason==='wake'&&!TVIntro.active));
    await visibility(true);
    await send('second');
    assert(await warm.evaluate(()=>!TVIntro.active));
    await visibility(false);
    await warm.waitForFunction(()=>poses.length>=16,null,{polling:20});
    await warm.clock.runFor(500);
    assert(await warm.evaluate(()=>TVIntro.active&&TVIntro.stats.reason==='wake'&&TVIntro.stats.ribbonFrames>10));
    await send('second');
    assert(await warm.evaluate(()=>TVIntro.stats.ribbonFrames>10));
    await warm.keyboard.press('ArrowRight');
    await send('second');
    assert(await warm.evaluate(()=>!TVIntro.active && !screenEl.hasAttribute('data-opening')));
    await visibility(true);
    await visibility(false);
    assert(await warm.evaluate(()=>!TVIntro.active));
    await send('third');
    assert(await warm.evaluate(()=>TVIntro.active));
    await send();
    assert(await warm.evaluate(()=>!TVIntro.active));
    await warm.close();
    const t=await open();
    await t.waitForFunction(()=>performance.getEntriesByName('intro-end').length);
    const ms=await t.evaluate(()=>performance.getEntriesByName('intro-end')[0].startTime-performance.getEntriesByName('intro-start')[0].startTime);
    assert(ms>=1450 && ms<1900,'Unexpected duration '+ms);
    assert(await t.evaluate(()=>TVIntro.stats.result==='finished'&&TVIntro.stats.fadeFrames>4));
    await t.close();
    assert.deepEqual(errors,[]);
    console.log('Passed cold intro, title and ribbon, fade, removal, warm Home, quick panel, reduced motion and immediate remote input.',Math.round(ms)+' ms');
    if(frames){
      fs.mkdirSync(frames,{recursive:true});
      const f=await open({simple:true,manual:true});

      for(let i=0;i<115;i++){
        const ms=Math.round(i*1000/60);
        await f.pose(ms);
        await f.screenshot({path:path.join(frames,'frame'+String(i).padStart(3,'0')+'.png'),timeout:5000});
      }
    }
  }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
