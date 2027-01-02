'use strict';
// A short-lived transparent webOS window. The underlying application owns
// playback. Never capture its image, read its identity or send it key events.
const byId=id=>document.getElementById(id);
const panel=byId('panel'),veil=byId('veil');
const defaults=[
  ['screen','Screensaver','ambient'],['network','Network','wifi'],
  ['live','Live TV','guide'],['bluetooth','Bluetooth','bluetooth','LG Settings'],
  ['sound','Audio output','display','LG Settings'],['access','Accessibility','access']
];
let selectedColumn=0,layout={},closing=false,busy=false,idle,rendered=false;
let hold=null;
function fit(){byId('screen').style.transform='scale('+Math.min(innerWidth/1920,innerHeight/1080)+')';}
function clock(){
  const t=byId('quickTime');
  if(!t) return;
  const now=new Date(),h=now.getHours(),m=String(now.getMinutes()).padStart(2,'0');
  t.textContent=(layout.twelve?h%12||12:String(h).padStart(2,'0'))+':'+m+(layout.twelve?(h<12?' AM':' PM'):'');
}
function button(root,label,fn){
  const b=el(root,'button','',label);
  b.setAttribute('aria-label',label);
  b.onclick=fn;
  b.onmousemove=()=>focusOn(b);
  return b;
}
function focusOn(b){if(b&&!closing&&b!==document.activeElement) b.focus({preventScroll:true});}
function appFace(b,item){
  b.textContent='';b.dataset.key=item.key;
  Store.title(el(b,'div','face'),item);
}
function resetIdle(){
  if(closing)return;
  clearTimeout(idle);
  idle=setTimeout(()=>dismiss(),45000);
}
function cancelHold(){if(hold)clearTimeout(hold.timer);hold=null;}
function dismiss(immediate=false){
  if(closing)return;
  closing=true;clearTimeout(idle);cancelHold();
  if(immediate||layout.motion||matchMedia('(prefers-reduced-motion: reduce)').matches) {
    veil.hidden=true;window.close();return;
  }
  veil.classList.add('quickLeaving');
  setTimeout(()=>{veil.hidden=true;window.close();},quickExitMs);
}
function launchDestination(action){
  if(busy||closing)return;
  busy=true;
  const device=['network','bluetooth','display','sound','space'].includes(action);
  const parameters=device?{id:'com.palm.app.settings'}:action==='live'?{id:'com.webos.app.livetv'}:
    {id:'uk.plexpoint.simplytv',params:{simplyTVAction:'quickSettings',panelDestination:action}};
  function failed(){
    if(!busy||closing)return;
    busy=false;
    const toast=byId('toast');toast.hidden=false;
    toast.textContent=device?'Use the LG Settings button on the remote.':'Couldn’t open this shortcut. Press Back to return.';
    setTimeout(()=>{toast.hidden=true;},3000);
  }
  const timeout=setTimeout(failed,3000);
  try {
    webOS.service.request('luna://com.webos.applicationManager',{
      method:'launch',parameters,onSuccess:()=>{clearTimeout(timeout);dismiss(true);},
      onFailure:()=>{clearTimeout(timeout);failed();}
    });
  }catch(_){clearTimeout(timeout);failed();}
}
function networkTile(){
  const net=connection();
  return ['network',net.name,net.icon,()=>launchDestination('network'),net.online?'Connected':'Offline',net.online];
}
function notices(box){
  const items=[];
  if(!connection().online&&!clearedNotices.has('offline')) items.push({
    key:'offline',title:'No connection',description:'Open network settings',icon:'wifi_off',
    fn:()=>launchDestination('network')
  });
  renderNotices(box,items,()=>notices(box));
}
function draw(data){
  if(closing||rendered)return;
  rendered=true;
  layout=data||{};
  document.body.classList.toggle('still',!!layout.motion);
  document.body.classList.toggle('contrast',!!layout.contrast);
  document.body.dataset.theme=layout.theme||0;
  const tiles=Array.isArray(layout.tiles)&&layout.tiles.length===6?layout.tiles:defaults;
  const entries=tiles.map(([key,name,icon,note,on])=>key==='network'?networkTile():
    [key,name,icon==='app'?{key,name}:icon,()=>launchDestination(key),note,on]);
  veil.hidden=false;
  const view=drawQuickPanel(false,entries,{
    settings:()=>launchDestination('settings'),profiles:()=>launchDestination('profile'),
    avatar:b=>{b.textContent='';el(b,'i');},notices,
    about:()=>launchDestination('about'),remote:()=>launchDestination('remote')
  });
  const online=connection().online;
  readConnection(()=>{
    if(closing)return;
    if(view.netButton) quickFace(view.netButton,networkTile());
    if(online!==connection().online) notices(view.notices);
  });
  resetIdle();
}
function edit(){
  const slot=Array.from(byId('cells').children).indexOf(document.activeElement);
  if(slot>=0) launchDestination('edit:'+slot);
}
document.addEventListener('keydown',e=>{
  const k=e.keyCode;
  if(![8,27,461,13,37,38,39,40,403,404,406].includes(k))return;
  e.preventDefault();e.stopPropagation();resetIdle();
  if(closing)return;
  if([8,27,461,404].includes(k))return dismiss();
  if(!rendered||busy)return;
  if(k>=37&&k<=40){cancelHold();moveQuickPanel(k);return;}
  if(e.repeat)return;
  if(k===403)return edit();
  if(k===406)return launchDestination('remote');
  if(k===13&&!hold){
    const target=document.activeElement;
    const press=hold={target};
    press.timer=setTimeout(()=>{
      if(hold===press&&target===document.activeElement&&target.parentElement===byId('cells')){
        cancelHold();edit();
      }
    },500);
  }
});
document.addEventListener('keyup',e=>{
  if(e.keyCode!==13)return;
  e.preventDefault();
  const press=hold;cancelHold();
  if(press&&press.target===document.activeElement)press.target.click();
});
veil.onclick=e=>{if(e.target===veil)dismiss();};
document.addEventListener('visibilitychange',()=>{if(document.hidden)dismiss(true);});
document.addEventListener('webOSRelaunch',event=>{storeLayout(event.detail);dismiss();});
window.addEventListener('blur',()=>{if(rendered)dismiss(true);});
window.addEventListener('focus',()=>{if(rendered)focusOn(quickButtons()[quickIndex]);});
window.addEventListener('mousemove',resetIdle);
window.addEventListener('resize',fit);
fit();setInterval(clock,10000);
// Accept display-only data. No command, app ID, account or URL from a
// launch request is executed. A real shortcut is resolved by the launcher.
const cacheKey='simply.tv.panel.view.v1';
function cleanLayout(data) {
  if(!data || typeof data!=='object')return {twelve:true};
  const result={motion:data.motion===true,contrast:data.contrast===true,
    twelve:data.twelve!==false,theme:[1,2,3].includes(data.theme)?data.theme:0};
  if(Array.isArray(data.tiles) && data.tiles.length===6 && data.tiles.every(t=>
    Array.isArray(t) && t.length===5 && t.slice(0,4).every(v=>typeof v==='string' && v.length<=128) &&
    /^[a-zA-Z0-9_:.-]+$/.test(t[0]) && t[1].length &&
    (t[2]==='app'||t[2]==='ethernet'||t[0]==='screen'||Object.prototype.hasOwnProperty.call(Fire.symbols,t[2]))))
    result.tiles=data.tiles.map(t=>[t[0],t[1],t[2],t[3],t[4]===true]);
  return result;
}
function storeLayout(params) {
  if(!params || params.simplyTVAction!=='storeLayout' || !params.layout)return false;
  try {localStorage.setItem(cacheKey,JSON.stringify(cleanLayout(params.layout)));} catch(_) {}
  return true;
}
function start(params) {
  if(storeLayout(params))return dismiss(true);
  let saved;
  try {saved=JSON.parse(localStorage.getItem(cacheKey));} catch(_) {}
  draw(cleanLayout(saved));
}
let params;
try {params=JSON.parse((window.webOSSystem||window.PalmSystem).launchParams);} catch(_) {}
if(params)start(params);
else {
  document.addEventListener('webOSLaunch',event=>start(event.detail),{once:true});
  setTimeout(()=>{if(!rendered&&!closing)start();},100);
}
