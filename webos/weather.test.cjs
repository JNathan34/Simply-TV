// Browser integration test with synthetic locations and no external requests.
const {chromium}=require('playwright');
const path=require('node:path');
const assert=require('node:assert/strict');
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROME_BIN || undefined});
  try {
    const page=await browser.newPage({viewport:{width:1920,height:1080}});
    page.setDefaultTimeout(3500);
    const errors=[];
    page.on('pageerror',error=>errors.push(error.message));
    await page.route('**/*',r=>r.fulfill({contentType:'text/html',body:'<!doctype html><body><main id="screen"><header><nav></nav><time id="mini" hidden></time><button id="settings" class="avatar"></button></header><aside id="veil" hidden></aside><section id="flow" hidden></section></main></body>'}));
    await page.goto('https://simply.invalid/');
    for(const sheet of ['style.css','screens.css','weather.css']) await page.addStyleTag({path:path.join(__dirname,sheet)});
    await page.evaluate(()=>{
      Object.assign(window,{
        byId:id=>document.getElementById(id),menu:'',
        button:(box,name,click)=>{
          const b=document.createElement('button');
          b.textContent=name;b.onclick=click;box.appendChild(b);
          return b;
        },
        focusOn:b=>{if(b) b.focus();},prefs:{},saves:0,backs:0,
        urls:[],areas:0,GoogleTV:{area:async()=>{++window.areas;return {lat:10.244,lon:-10.455};}}
      });
      window.fetch=async(url,options)=>{
        if(options.redirect!=='error'||options.cache!=='no-store'||options.credentials!=='omit') throw Error();
        urls.push(url);
        const response=data=>({ok:true,text:()=>Promise.resolve(JSON.stringify(data))});
        if(url.includes('/search?')) return response({results:[{name:'Example City',country:'UK',id:123}]});
        if(url.includes('/get?id=123')) return response({latitude:50.12,longitude:2.48});
        if(url.includes('/forecast?')) return response({current:{temperature_2m:12.6,weather_code:1,is_day:1}});
        throw Error('Unexpected route');
      };
    });
    for(const src of ['setup.js','weather.js']) await page.addScriptTag({path:path.join(__dirname,src)});
    const open=()=>page.evaluate(()=>WeatherTV.settings(()=>++backs));
    await page.evaluate(async()=>{
      document.addEventListener('keydown',event=>{
        if(event.key==='Escape') flowBack();
        else if(event.keyCode===38||event.keyCode===40) flowMove(event.keyCode);
      });
      await WeatherTV.viewer(prefs,()=>++saves);
    });
    assert.deepEqual(await page.evaluate(()=>[WeatherTV.status(),WeatherTV.ambient(),areas,...urls]),['Off','',0]);
    await open();
    assert.equal(await page.locator(':focus').textContent(),'Off');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('Enter');
    await page.waitForSelector('#localWeather svg');
    const result=await page.evaluate(async()=>{
      await WeatherTV.refresh();
      return [prefs,areas,saves,backs,WeatherTV.ambient(),urls.length,urls[0]];
    });
    assert.deepEqual(result.slice(0,6),[{weatherEnabled:true},1,1,1,'13°C · Sunny',1]);
    assert.match(result[6],/latitude=10.2&longitude=-10.5&/);
    const location=await page.locator('#localWeather').boundingBox();
    assert.ok(location.x+location.width>1650&&location.x+location.width<1710);
    await open();
    await page.getByText('Choose a city',{exact:true}).click();
    await page.keyboard.type('Example');
    assert.equal(await page.evaluate(()=>urls.length),1);
    await page.keyboard.press('Enter');
    await page.getByText('Example City, UK').click();
    await page.waitForSelector('#localWeather svg');
    assert.deepEqual(await page.evaluate(()=>[prefs,areas,saves,backs,WeatherTV.status()]),[
      {weatherEnabled:true,weatherCity:{id:123,name:'Example City'}},1,2,2,'Example City · 13°C']);
    assert.match(await page.evaluate(()=>urls[3]),/latitude=50.1&longitude=2.5&/);
    await open();
    await page.getByText('Off',{exact:true}).click();
    assert.equal(await page.locator('#localWeather').isVisible(),false);
    assert.deepEqual(await page.evaluate(()=>prefs),{weatherEnabled:false});
    const stale=await page.evaluate(async()=>{
      const old={weatherEnabled:true};
      let release;
      GoogleTV.area=()=>new Promise(resolve=>{release=resolve;});
      const pending=WeatherTV.viewer(old,()=>{});
      await WeatherTV.viewer({},()=>{});
      release({lat:4.8,lon:-0.3});
      await pending;
      return [WeatherTV.status(),WeatherTV.ambient(),urls.length];
    });
    assert.deepEqual(stale,['Off','',4]);
    assert.deepEqual(errors,[]);
    console.log('Passed mocked weather opt-in, location rounding, refresh, header geometry, city selection and profile isolation.');
  } finally {await browser.close();}
})().catch(err=>{console.error(err);process.exitCode=1;});
