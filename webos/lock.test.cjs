// Synthetic account in an isolated context. No access to stored user profiles.
const {chromium}=require('playwright');
const path=require('node:path');
const assert=require('node:assert/strict');
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN||undefined});
  try {
    const page=await browser.newPage({viewport:{width:1920,height:1080}});
    page.setDefaultTimeout(6000);
    const errors=[];
    page.on('pageerror',err=>errors.push(err.message));
    await page.route('**/*',r=>r.fulfill({contentType:'text/html',body:'<!doctype html><main id="screen"><aside id="veil"></aside><section id="flow" hidden></section></main>'}));
    await page.goto('https://simply.invalid/');
    for(const sheet of ['style.css','screens.css','lock.css']) await page.addStyleTag({path:path.join(__dirname,sheet)});
    await page.evaluate(()=>{
      Object.assign(window,{
        viewer:{id:'test',name:'Example'},owner:'test',allowed:0,ready:true,ambientActive:false,
        menu:'',byId:id=>document.getElementById(id),notify:()=>{},
        Fire:{settingsOffset:()=>0},GoogleTV:{profiles:()=>[viewer],cancel:()=>{}},Plex:{cancel:()=>{}},
        avatar:(b,a)=>{b.textContent=a.name[0];},focusOn:b=>b&&b.focus(),
        button:(root,name,fn)=>{
          const b=document.createElement('button');b.onclick=fn;b.textContent=name;
          b.setAttribute('aria-label',name);root.appendChild(b);return b;
        }
      });
    });
    for(const name of ['setup.js','settings.js','lock.js']) await page.addScriptTag({path:path.join(__dirname,name)});
    await page.evaluate(()=>{
      document.addEventListener('keydown',event=>{
        if(event.key==='Escape') flowBack();
        else if([37,38,39,40].includes(event.keyCode)) flowMove(event.keyCode);
      });
      window.openSettingsTest=()=>TVLock.settings(dismissFlow);
      window.tryEnter=()=>TVLock.check(viewer,()=>++allowed,dismissFlow);
      tryEnter();
      openSettingsTest();
    });
    const click=name=>page.getByRole('button',{name,exact:true}).click();
    const heading=name=>page.getByRole('heading',{name,exact:true}).waitFor();
    const code=async sample=>{
      for(const c of sample) await page.keyboard.press(c);
      await page.locator('.pinKeys.waiting').waitFor({state:'hidden'});
    };
    assert.deepEqual(await page.evaluate(()=>[allowed,TVLock.pinned(viewer),TVLock.pinned(null)]),[1,false,false]);
    await click('Set profile PIN');
    await heading('Choose a new PIN');
    await page.locator('.pinPane').evaluate(el=>Promise.all(el.getAnimations().map(a=>a.finished)));
    const bounds=await page.locator('.pinPane').boundingBox();
    assert.deepEqual(bounds,{x:633,y:51,width:654,height:975});
    await page.keyboard.press('ArrowLeft');
    await page.keyboard.press('Enter');
    assert.equal(await page.locator('.pinDots .filled').count(),1);
    await page.keyboard.press('Backspace');
    await code('7194');
    await heading('Confirm your PIN');
    await code('1236');
    await heading('Choose a new PIN');
    assert.equal(await page.evaluate(()=>TVLock.pinned(viewer)),false);
    await code('7194');
    await code('7194');
    await heading('Profiles & PIN');
    assert.deepEqual(await page.evaluate(()=>{
      const record=JSON.parse(localStorage.getItem('simply.tv.lock.v1.profile.test'));
      return [TVLock.pinned(viewer),TVLock.pinned({id:'other'}),record.salt.length,record.hash.length,record.after,
        Object.keys(record).sort()];
    }),[true,false,16,32,5,['after','hash','salt']]);
    await page.evaluate(()=>{dismissFlow();window.priorSetup=setupRun;tryEnter();});
    await code('0221');
    assert.equal(await page.locator('.pinNote').innerText(),'Incorrect PIN');
    await code('7194');
    assert.equal(await page.evaluate(()=>allowed),2);
    assert.equal(await page.evaluate(()=>priorSetup===setupRun),true);
    await page.evaluate(()=>{activity=Date.now()-310000;TVLock.tick();});
    await heading('Who’s watching?');
    await page.evaluate(()=>tryEnter());
    await code('7194');
    await page.evaluate(()=>openSettingsTest());
    await click('Remove profile PIN');
    await code('7194');
    assert.equal(await page.evaluate(()=>TVLock.pinned(viewer)),false);
    await click('Set profile PIN');
    await code('7194');
    await code('7194');
    await page.evaluate(()=>{dismissFlow();tryEnter();});
    for(let i=0;i<5;i++) {
      for(const c of '1337') await page.keyboard.press(c);
      if(i<4) await page.locator('.pinKeys.waiting').waitFor({state:'hidden'});
    }
    await page.getByText(/Try again in [0-9]+ sec/).waitFor();
    assert.equal(await page.evaluate(()=>allowed),3);
    assert.deepEqual(errors,[]);
    console.log('Passed opt-in PIN, keypad, confirmation, multiple viewers, idle lock, removal and retry delay.');
  } finally {await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
