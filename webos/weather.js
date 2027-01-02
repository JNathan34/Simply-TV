'use strict';

// Weather.java: opt in per viewer, round both coordinates to one decimal,
// refresh hourly and retain a reading for at most three hours during outages.
window.WeatherTV=(()=>{
  const HOUR=3600000;
  const geo='https://geocoding-api.open-meteo.com/v1/';
  let prefs={}, save=()=>{}, generation=0, loading=false, next=0, reading;
  let forecastRequest, searchRequest, header;
  const enabled=()=>prefs.weatherEnabled===true;
  const ready=()=>enabled() && reading && performance.now()-reading.measured<3*HOUR;
  const snow=code=>code>=71&&code<=77||code===85||code===86;

  function conditions(code,day) {
    if(code<=1) return day?'Sunny':'Clear';
    if(code===2) return 'Partly cloudy';
    if(code===3) return 'Overcast';
    if(code>=95) return 'Thunderstorms';
    if(snow(code)) return 'Snow';
    if(code>=80) return 'Showers';
    if(code>=61) return 'Rain';
    if(code>=51) return 'Drizzle';
    return 'Fog';
  }
  function ambient() {
    return ready()?reading.temperature+' · '+conditions(reading.code,reading.day):'';
  }
  function status() {
    if(!enabled()) return 'Off';
    const place=prefs.weatherCity?prefs.weatherCity.name:'Local weather';
    return place+' · '+(ready()?reading.temperature:loading?'Checking…':'Unavailable');
  }
  // Port of the 28dp white canvas symbols drawn beside the Fire TV clock.
  function icon({code,day}) {
    const dot=(x,y,r)=>'<circle cx="'+x+'" cy="'+y+'" r="'+r+'"/>';
    let shapes='';
    if(code<=1) {
      if(day) {
        shapes=dot(0,0,6.6);
        for(let i=0;i<8;i++) shapes+='<path transform="rotate('+(45*i)+')" d="M0 -9V-12" stroke="currentColor" stroke-width="2"/>';
      } else shapes='<path d="M2 -11C-5 -3 2 6 10 5C4 16 -12 10 -11 -1C-10 -8 -4 -12 2 -11"/>';
    } else {
      const y=code<=3?3:1;
      shapes=dot(-8,y-1,5.5)+dot(-2,y-5,7)+dot(7,y-2,6.5)+'<rect x="-8" y="'+(y-2)+'" width="16" height="6.5" rx="1"/>';
      if(code>=51) for(let i=-6;i<=6;i+=6) {
        shapes+=snow(code)?dot(i,10,1.6):'<path d="M'+(i+1)+' 8l-2 4" stroke="currentColor" stroke-width="2"/>';
      } else if(code>=45) shapes+='<path d="M-8 10H8" stroke="currentColor" stroke-width="2"/>';
    }
    return '<svg aria-hidden="true" viewBox="-15 -15 30 30" fill="currentColor">'+shapes+'</svg>';
  }
  function draw() {
    const clock=document.getElementById('mini');
    if(!clock) return;
    if(!header || !header.isConnected) {
      header=document.createElement('span');
      header.id='localWeather';
      clock.parentNode.insertBefore(header,clock);
    }
    header.hidden=!ready();
    const label=ambient();
    if(header.getAttribute('aria-label')===label) return;
    header.setAttribute('aria-label',label);
    header.innerHTML=label?icon(reading)+reading.temperature:'';
  }
  async function get(url,request) {
    const timer=setTimeout(()=>request.abort(),9000);
    try {
      const response=await fetch(url,{signal:request.signal,cache:'no-store',redirect:'error',
        credentials:'omit',referrerPolicy:'no-referrer'});
      if(!response.ok) throw Error('Unavailable');
      const body=await response.text();
      if(body.length>16384) throw Error('Invalid weather response');
      return JSON.parse(body);
    } finally {clearTimeout(timer);}
  }
  async function location(city,request) {
    if(!city) return GoogleTV.area();
    if(!Number.isSafeInteger(city.id)||city.id<=0) throw Error('Invalid city');
    const area=await get(geo+'get?id='+city.id,request);
    return {lat:area.latitude,lon:area.longitude};
  }
  async function refresh() {
    draw();
    if(!enabled() || document.hidden || loading || performance.now()<next) return;
    const run=generation;
    loading=true;
    const request=forecastRequest=new AbortController();
    try {
      const {lat,lon}=await location(prefs.weatherCity,request);
      if(run!==generation || !enabled()) return;
      if(!Number.isFinite(lat)||!Number.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180) throw Error('Invalid area');
      const data=await get('https://api.open-meteo.com/v1/forecast?latitude='+Math.round(lat*10)/10+
        '&longitude='+Math.round(lon*10)/10+'&current=temperature_2m,weather_code,is_day&forecast_days=1',request);
      if(run!==generation || !enabled()) return;
      const {temperature_2m:temp,weather_code:code,is_day:day}=data.current;
      if(!Number.isFinite(temp)||temp< -100||temp>65||!Number.isInteger(code)||code<0||code>99) throw Error('Invalid reading');
      reading={code,day:day===1,temperature:Math.round(temp)+'°C',measured:performance.now()};
      next=reading.measured+HOUR;
    } catch(_) {
      if(run===generation) next=performance.now()+600000;
    } finally {
      if(run===generation) {loading=false;forecastRequest=null;draw();}
    }
  }
  function stopSearch() {
    if(searchRequest) searchRequest.abort();
    searchRequest=null;
  }
  function viewer(profile,saveFn) {
    if(prefs===profile && save===saveFn) return refresh();
    reset(profile,saveFn);
    return refresh();
  }
  function reset(profile,saveFn) {
    ++generation;
    stopSearch();
    if(forecastRequest) forecastRequest.abort();
    prefs=profile;
    save=saveFn;
    reading=null;
    loading=false;
    next=0;
  }
  function settings(returnFn) {
    const run=generation;
    function back() {stopSearch();dismissFlow();returnFn();}
    function choose(on,city) {
      if(run!==generation) return;
      prefs.weatherEnabled=on;
      if(city) prefs.weatherCity={name:city.name,id:city.id};
      else delete prefs.weatherCity;
      save();
      reset(prefs,save);
      refresh();
      back();
    }
    function panel(name,copy,close) {
      openFlow('weather',close,key=>{
        if(key===37) return close();
        if(key===39) return document.activeElement.click();
        vertical(flow,key);
      });
      const intro=el(flow,'div','weatherIntro');
      el(intro,'h1','',name);
      el(intro,'p','',copy);
      if(ready()) {
        const actual=el(intro,'div','weatherValue');
        actual.innerHTML=icon(reading);
        el(actual,'span','',ambient());
      }
      el(flow,'small','weatherCredit','Weather by Open-Meteo · Locations by GeoNames');
      return el(flow,'div','weatherOptions');
    }
    function option(root,label,selected,action) {
      const b=button(root,label,action);
      b.className='weatherOption';
      if(selected) b.setAttribute('aria-pressed','true');
      return b;
    }
    function menu(focus) {
      stopSearch();
      const box=panel('Show weather','See the temperature beside your profile. Simply TV can use your approximate network location or a city you choose. Your choice stays on this TV.',back);
      const local=option(box,'Use approximate location',enabled()&&!prefs.weatherCity,()=>choose(true));
      const city=option(box,prefs.weatherCity?'Change city · '+prefs.weatherCity.name:'Choose a city',enabled()&&prefs.weatherCity,find);
      const off=option(box,'Off',!enabled(),()=>choose(false));
      focusOn(focus==='city'?city:!enabled()?off:prefs.weatherCity?city:local);
    }
    function find() {
      const box=panel('Choose a city','Enter a town or city to search Open-Meteo. You can add the country after a comma.',()=>menu('city'));
      const input=el(box,'input','weatherCity');
      input.placeholder='Town or city';
      input.setAttribute('aria-label',input.placeholder);
      input.maxLength=80;
      input.autocomplete='off';
      input.spellcheck=false;
      const search=option(box,'Search',false,submit);
      const message=el(box,'p','weatherMessage');
      message.setAttribute('role','status');
      const list=el(box,'div','weatherResults');
      async function submit() {
        const term=input.value.trim();
        if(term.length<2) {message.textContent='Enter at least two letters.';focusOn(input);return;}
        stopSearch();
        const request=searchRequest=new AbortController();
        list.textContent='';
        message.textContent='Searching…';
        focusOn(search);
        try {
          const data=await get(geo+'search?count=5&language=en&name='+encodeURIComponent(term),request);
          if(run!==generation||request!==searchRequest||!list.isConnected) return;
          for(const city of data.results||[]) {
            if(!Number.isSafeInteger(city.id)||city.id<=0||typeof city.name!=='string') continue;
            const label=Array.from(new Set([city.name,city.admin1,city.country].filter(Boolean))).join(', ');
            option(list,label,false,()=>choose(true,city));
          }
          message.textContent=list.childElementCount?'':'No matches. Try adding the country.';
          if(list.firstChild) focusOn(list.firstChild);
        } catch(_) {
          if(request===searchRequest) message.textContent='Couldn’t look up that city. Try again.';
        }
      }
      input.onkeydown=event=>{
        if([461,27,10009].includes(event.keyCode)) return;
        event.stopPropagation();
        if(event.isComposing) return;
        if([13,40].includes(event.keyCode)) {
          event.preventDefault();
          if(event.keyCode===13) submit();else focusOn(search);
        }
      };
      flowMove=key=>{
        if(key===37) return menu('city');
        if(key===39) return document.activeElement.click();
        if(key!==38&&key!==40) return;
        const items=Array.from(box.querySelectorAll('input,button'));
        const target=items[items.indexOf(document.activeElement)+(key===38?-1:1)];
        if(target) focusOn(target);
      };
      focusOn(input);
    }
    menu();
  }
  document.addEventListener('visibilitychange',refresh);
  setInterval(refresh,60000);
  return {viewer,settings,status,ambient,refresh};
})();
