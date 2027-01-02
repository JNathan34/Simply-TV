'use strict';

let ambientActive = false;
const Ambient = (() => {
  const root = document.getElementById('ambient');
  const layers = Array.from(root.querySelectorAll('div'));
  function svg(parent,tag) {
    const node = document.createElementNS('http://www.w3.org/2000/svg',tag);
    parent.appendChild(node);
    return node;
  }
  function group(selector) {
    const node = svg(root.querySelector(selector),'svg');
    node.setAttribute('viewBox','0 0 1280 720');
    return svg(node,'g');
  }
  function label(parent,style,x,y,right) {
    const node = svg(parent,'text');
    node.setAttribute('class',style);
    node.setAttribute('x',x);
    node.setAttribute('y',y);
    if (right) node.setAttribute('text-anchor','end');
    return node;
  }
  const left = group('time'), right = group('span');
  const clock = label(left,'paperClock',0,580);
  const date = label(left,'paperDate',5,628);
  const title = label(right,'paperTitle',1201,601,true);
  label(right,'paperCredit',1201,628,true).textContent = 'Romain Guy';

  let progress=0, lastFrame=0, frame=0, minute=-1;
  let selection='', index=0, deadline=0;
  let shown=-1, previous=-1, blendStart=0, duration=0, job=0;
  let requested=-1, pendingDuration=0;
  let homeFade=null;

  // The gallery advances in memory. Rotation on its own never changes the
  // preferred starting photo saved in this viewer's Fire TV layout.
  function schedule() {
    const minutes = Fire.intervals[prefs.paperTime];
    deadline = minutes ? Date.now()+minutes*60000 : Infinity;
  }
  function sync() {
    const next = [owner,prefs.wall,prefs.paperTime,prefs.paperHome].join('/');
    if (selection === next) return;
    selection = next;
    index = Math.max(0,Fire.files.indexOf(walls[prefs.wall]));
    schedule();
  }
  function updateClock() {
    const wall = Date.now(), m = Math.floor(wall/60000);
    if (minute !== m) {
      minute = m;
      const now = new Date(wall), h = now.getHours();
      clock.textContent = (prefs.twelve ? h%12||12 : String(h).padStart(2,'0')) + ':' +
        String(now.getMinutes()).padStart(2,'0') + (prefs.twelve ? h<12?' AM':' PM' : '');
      date.textContent = now.toLocaleDateString('en-GB',{weekday:'long'}) + ', ' +
        now.toLocaleDateString('en-GB',{day:'numeric',month:'long'});
    }
    // Move the text gently each minute, as on the Fire Stick.
    const p = prefs.motion ? 1 : Fire.smooth((wall%60000)/2200);
    const x = 60 + (m-1)*17%47*(1-p) + m*17%47*p;
    const y = -((m-1)*13%43*(1-p) + m*13%43*p);
    left.setAttribute('transform','translate('+x+' '+y+')');
    right.setAttribute('transform','translate(0 '+y+')');
    return p<1;
  }
  function animate() {
    if (!frame) frame=requestAnimationFrame(render);
  }
  function render(now) {
    frame=0;
    const elapsed=Math.max(0,now-lastFrame);
    lastFrame=now;
    // SessionPolicy.SaverFade. Reverse from the current progress, including
    // when a key interrupts entry. Dim the entire surface, including captions.
    progress = prefs.motion ? Number(ambientActive) :
      Math.max(0,Math.min(1,progress + elapsed/(ambientActive?540:-320)));
    root.style.opacity=Fire.smooth(progress);
    if (!ambientActive && progress===0) {
      root.style.display='none';
      for (const layer of layers) layer.textContent='';
      shown=previous=requested=-1;
      duration=0;
      return;
    }
    const drift=updateClock();
    const mix=duration ? Fire.smooth((now-blendStart)/duration) : 1;
    layers[1].style.opacity=mix;
    title.textContent=Fire.titles[mix<0.5 ? previous : shown] || '';
    title.style.opacity=Fire.smooth(Math.abs(mix-0.5)*2.3);
    if (duration && mix>=1) {
      duration=0;
      layers[0].textContent='';
      if (ambientActive && requested!==shown) loadPhoto();
    }
    if (progress!==Number(ambientActive) || duration || drift) animate();
  }
  function loadPhoto() {
    const id=requested, token=++job;
    if (id===shown) return;
    const image=new Image();
    image.alt='';
    image.onload=async () => {
      // Keep the outgoing photo fully opaque until the next local JPEG has
      // decoded. Two layers suffice even under repeated remote input.
      if (image.decode) { try { await image.decode(); } catch (_) {} }
      if (token!==job || !ambientActive) return;
      const now=performance.now();
      previous=shown;
      shown=id;
      duration=previous<0 || prefs.motion ? 0 : pendingDuration;
      blendStart=now;
      if (layers[1].firstChild && duration) layers[0].appendChild(layers[1].firstChild);
      layers[1].textContent='';
      layers[1].appendChild(image);
      layers[1].style.opacity=duration?0:1;
      if (previous<0) {
        lastFrame=now;
        root.style.display='block';
      }
      animate();
    };
    image.onerror=()=>{ if (token===job && shown<0) stop(); };
    image.src='wallpapers/'+Fire.files[id]+'.jpg';
  }
  function photo(ms) {
    requested=index;
    pendingDuration=ms;
    if (!duration) return loadPhoto();
    if (duration>260) {
      const now=performance.now();
      blendStart=now-(now-blendStart)*260/duration;
      duration=260;
    }
  }
  function start() {
    if (ambientActive || document.hidden) return;
    sync();
    schedule();
    ambientActive=true;
    minute=-1;
    lastFrame=performance.now();
    const brightness=Math.max(0,Math.min(10,prefs.paperBrightness));
    root.style.setProperty('--shade',Math.round((10-brightness)*25.5)/255);
    if (shown>=0) animate();
    photo(520);
  }
  function stop() {
    if (!ambientActive) return;
    activity=Date.now();
    ambientActive=false;
    ++job;
    lastFrame=performance.now();
    animate();
  }
  function homePhoto() {
    const art=byId('art');
    const image=new Image();
    const target=selection, id=index;
    image.onload=()=>{
      if (!prefs.paperHome || selection!==target || index!==id || page!==1 || detail) return;
      if (homeFade) homeFade.remove();
      const layer=document.createElement('div');
      layer.className='paperChange';
      layer.style.backgroundImage='url("wallpapers/'+Fire.files[id]+'.jpg")';
      art.appendChild(layer);
      homeFade=layer;
      const finish=()=>{
        if (homeFade!==layer) return;
        if (prefs.paperHome && selection===target && index===id && page===1 && !detail) {
          byId('wall').style.backgroundImage=layer.style.backgroundImage;
          art.style.backgroundImage=layer.style.backgroundImage;
        }
        layer.remove();
        homeFade=null;
      };
      if (prefs.motion) finish();
      else layer.animate([{opacity:0},{opacity:1}],{duration:2000,easing:'cubic-bezier(.33333,0,.66667,1)'}).onfinish=finish;
    };
    image.src='wallpapers/'+Fire.files[id]+'.jpg';
  }
  function advance(step,timed) {
    index=(index+step+Fire.files.length)%Fire.files.length;
    schedule();
    if (ambientActive) photo(timed?2000:840);
    else homePhoto();
  }
  function key(code) {
    if ([175,174,173,447,448,449].includes(code)) return;
    if (code===37 || code===39) return advance(code===37?-1:1,false);
    stop();
    if (code===403 || code===93) settingsPage(0,'screensaver',0);
  }
  function tick() {
    if (!ready || document.hidden) return;
    sync();
    // Overlay the drawer without closing it or losing focus. Keep sign-in,
    // setup and PIN prompts in control of their own timers.
    const homeVisible=flow.hidden && !menu;
    const canStart=!TVLock.locked() && (homeVisible ||
      (flow.hidden ? menu==='settings' : flow.classList.contains('fullSettings')));
    const now=Date.now();
    if (!ambientActive && canStart && prefs.paperDelay>0 && now-activity>=prefs.paperDelay*60000) start();
    if (ambientActive && shown>=0 && minute!==Math.floor(now/60000)) animate();
    if ((ambientActive || (homeVisible && prefs.paperHome && page===1 && !detail)) && now>=deadline) advance(1,true);
  }
  root.addEventListener('click',stop);
  root.addEventListener('wheel',e=>{e.stopPropagation();stop();});
  return {start,stop,tick,key};
})();

function startAmbient() { Ambient.start(); }
function stopAmbient() { Ambient.stop(); }
function ambientTick() { Ambient.tick(); }
function ambientKey(code) { Ambient.key(code); }
