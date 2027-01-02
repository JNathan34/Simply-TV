'use strict';
// The TV and the phone share no cookies. Only the on-TV service handles grants.
const flow=document.getElementById('flow');
let flowBack, flowMove, flowCancel, setupRun=0, pickRefresh, activity=Date.now();
function el(root,tag,cls,text) {
  const e=document.createElement(tag);
  if(cls) e.className=cls;
  if(text!==undefined) e.textContent=text;
  root.appendChild(e);return e;
}
function glyph(root,code) {
  const e=el(root,'span','symbol',String.fromCodePoint(parseInt(code,16)));
  e.setAttribute('aria-hidden','true');return e;
}
function vertical(box,key,horizontal=false) {
  const list=Array.from(box.querySelectorAll('button'));
  const step=key===37||key===38?-1:1;
  if(horizontal || key===38 || key===40) focusOn(list[list.indexOf(document.activeElement)+step]);
}
function openFlow(cls,backFn,moveFn) {
  pickRefresh=null;
  byId('veil').hidden=true;menu='';
  flow.className=cls;flow.textContent='';flow.hidden=false;
  flowBack=backFn;flowMove=moveFn || (key=>vertical(flow,key));
}
function dismissFlow() {
  ++setupRun;pickRefresh=null;
  flow.hidden=true;flow.textContent='';flowBack=flowMove=null;
  activity=Date.now();
}
function setupPage(step,title,body,backFn,cls='') {
  openFlow('setup '+cls,backFn);
  const brand=el(flow,'div','brand','Simply TV');
  if(step) for(let n=1;n<=3;n++) el(brand,'i',step===n?'lit':'');
  const page=el(flow,'section','intro');
  el(page,'h1','',title);
  if(body) el(page,'p','',body);
  return el(page,'div','choices');
}
function choice(box,name,fn,code) {
  const b=button(box,name,fn);b.className='pill';
  if(code) b.prepend(glyph(b,code));
  if(b===box.firstChild) focusOn(b);
  return b;
}
function welcome(adding=false,cancel=leave) {
  ++setupRun;
  let youtube=true;
  const box=setupPage(1,adding?'Add your account':'Welcome to Simply TV',
    adding?'Your watchlist and Plex library stay with your profile. Include YouTube to see your subscriptions.':'',
    cancel,adding?'':'welcome');
  const google=choice(box,'Sign in with Google',()=>googleLogin({youtube},()=>welcome(adding,cancel)));
  google.classList.add('google');
  if(adding) {
    const toggle=choice(box,'Include YouTube',()=>{
      youtube=!youtube;toggle.setAttribute('aria-pressed',String(youtube));
    });
    toggle.setAttribute('aria-pressed','true');el(toggle,'span','switch');
  }
  choice(box,adding?'Cancel':'Continue as guest',adding?cancel:()=>{
    chooseApps(()=>offerPlex(false),()=>welcome(false,cancel));
  });
  el(flow,'small','footnote','With Drive access, restore your layout, watchlist and likes on this TV.');
}
function codePage(title,address,code,url,cancel) {
  openFlow('pairing',cancel);
  const pane=el(flow,'div','codeBox');
  el(pane,'h1','',title);
  el(pane,'p','',address);
  el(pane,'strong','',code||'');
  if(!url) return;
  const qr=qrcode(0,'M');qr.addData(url);qr.make();
  const count=qr.getModuleCount(), size=count+10;
  const canvas=el(pane,'canvas');canvas.width=canvas.height=size*10;
  const ctx=canvas.getContext('2d');
  ctx.fillStyle='#fff';ctx.fillRect(0,0,canvas.width,canvas.height);
  ctx.fillStyle='#080e13';
  for(let y=0;y<count;y++) for(let x=0;x<count;x++)
    if(qr.isDark(y,x)) ctx.fillRect((5+x)*10,(5+y)*10,10,10);
}
function offline(title,reason,retry,cancel,skipLabel='Cancel') {
  const box=setupPage(1,title,reason,cancel);
  choice(box,'Try again',retry,'e5d5');
  choice(box,skipLabel,cancel);
}
async function googleLogin(options,cancel,restoreOnly=false) {
  const run=++setupRun;
  const stop=()=>{++setupRun;GoogleTV.cancel();cancel();};
  function status(s) {
    if(run!==setupRun) return;
    if(s.step==='scan') return codePage('Sign in with Google',
      s.url.replace(/^https?:\/\//,''),s.code,s.qrUrl,stop);
    if(s.step==='checking') setupPage(1,'Finding your layout','Checking Google Drive for a saved Home screen…',stop);
    else codePage('Sign in with Google','Getting your code…','','',stop);
  }
  status({step:restoreOnly?'checking':'loading'});
  let result;
  try {
    result=restoreOnly?await GoogleTV.restore():await GoogleTV.signIn(status,options);
  } catch(error) {
    if(run!==setupRun) return;
    return offline(restoreOnly?'Layout unavailable':'Couldn’t sign in',error.message,
      ()=>googleLogin(options,cancel,restoreOnly && error.code!=='expired'),cancel);
  }
  if(run!==setupRun) return;
  const account=result.user;
  TVLock.check(account,()=>applyAccount(result,run,restoreOnly),TVLock.lock);
}
async function applyAccount(result,run,restoreOnly) {
  const account=result.user;
  const priorOwner=owner;
  if(priorOwner!==account.id) setViewer(account);
  else {viewer=account;avatar(byId('settings'),viewer);}
  if(result.libraryError) notify('Couldn’t load your watchlist and likes.');
  const next=restored=>restored?offerPlex(true):prefs.completed?finishSetup():
    chooseApps(()=>offerPlex(false),()=>finishSetup());
  const skip=()=>next(false);
  let problem=result.error;
  if(result.library && result.library.length) {
    try {
      const updated=await TVLayout.library(result.library,account.id,prefs);
      if(run!==setupRun) return;
      prefs=updated;save();
    } catch(_) {notify('Couldn’t restore all of your library.');}
  }
  if(run!==setupRun) return;
  const retry=()=>googleLogin({id:account.id,youtube:!!account.youtube},skip,!!result.drive);
  if(result.layout) {
    try {
      const restored=TVLayout.decode(result.layout,prefs);
      const date=new Date(result.layout.saved).toLocaleDateString('en-GB',{day:'numeric',month:'short',year:'numeric'});
      const missing=TVLayout.apps(restored,all).missing.length;
      const box=setupPage(1,'Welcome back','A layout from '+date+' is ready. Restore your pinned apps, rows and appearance on this TV.',skip);
      choice(box,'Restore layout',()=>{prefs=restored;save();applyPrefs();next(true);},'e8b3');
      choice(box,prefs.completed?'Keep current layout':'Continue without it',skip);
      if(missing) el(flow,'small','footnote',missing+' '+(missing===1?'app is':'apps are')+' unavailable on this LG. Your Fire TV backup will stay unchanged.');
      return;
    } catch(_) {problem='This layout uses a format this TV can’t read.';}
  }
  if(!result.drive || problem) return offline('Layout unavailable',problem||'Allow Drive access to restore your saved Home screen.',
    retry,skip,prefs.completed?'Keep current layout':'Continue without it');
  if(restoreOnly) notify('No Simply TV layout found for this account.');
  skip();
}
function chooseApps(done,cancel,only=false) {
  const simple=only&&prefs.simple;
  const hidden=new Set(prefs.lgHidden.concat(simple?prefs.simpleHidden:[]));
  const installed=a=>!!a.id||a.key==='store';
  let start=0,col=0;
  const order=['youtube','netflix','plex','disney','prime'];
  const rank=a=>order.includes(a.key)?order.indexOf(a.key):10+Number(!a.id);
  const available=(simple?catalogue.concat(inputs.filter(a=>prefs.pins.includes(a.key))):catalogue.filter(a=>a.key!=='store')).sort((a,b)=>rank(a)-rank(b));
  const chosen=new Set(available.filter(a=>!hidden.has(a.key)).map(a=>a.key));
  const mode=simple?'chooser simplePicker':'chooser';
  const back=simple?apply:cancel;
  const box=setupPage(only?0:2,'Choose your apps',simple?'Press OK to select or remove apps. Press Back or choose Continue to save.':'Choose apps for this profile. Confirm any downloads in the LG Appstore.',back,mode);
  const strip=el(box,'div','appStrip');
  const caption=simple?el(box,'div','pickerCaption'):null;
  const next=choice(box,'Continue',apply);
  function apply() {
    const exclusions=new Set(simple?prefs.simpleHidden:prefs.lgHidden);
    for(const app of available) if(installed(app)) {
      if(chosen.has(app.key)) exclusions.delete(app.key);
      else exclusions.add(app.key);
    }
    if(simple){
      // An app hidden for the whole profile already stays off this grid.
      // Reserve Simple mode exclusions for apps hidden only in this mode.
      prefs.simpleHidden=Array.from(exclusions).filter(key=>!prefs.lgHidden.includes(key));
      prefs.lgHidden=prefs.lgHidden.filter(key=>!chosen.has(key));
    } else prefs.lgHidden=Array.from(exclusions);
    save();done();
  }
  function updateBadge(b,item) {
    const active=installed(item)&&chosen.has(item.key);
    b.setAttribute('aria-pressed',String(active));
    const code=!installed(item)?'f090':active?'e668':'e145';
    if(b.lastChild.classList.contains('symbol')) b.lastChild.textContent=String.fromCodePoint(parseInt(code,16));
    else glyph(b,code);
  }
  function addTile(item,index) {
    const b=button(strip,item.name,()=>{
      if(!installed(item)) return install(item,index);
      if(chosen.has(item.key)) chosen.delete(item.key);else chosen.add(item.key);
      updateBadge(b,item);
    });
    b.className='tile';appFace(b,item);
    updateBadge(b,item);
    b.onfocus=()=>{
      col=index;
      if(!simple) return;
      caption.textContent=item.name+'  ·  '+(index+1)+' of '+available.length;
      // Scroll by complete rows, with room for the focus ring on both sides.
      const top=b.offsetTop-strip.firstChild.offsetTop;
      const bottom=top+b.offsetHeight+2*strip.firstChild.offsetTop;
      if(top<strip.scrollTop) strip.scrollTop=top;
      else if(bottom>strip.scrollTop+strip.clientHeight) strip.scrollTop=bottom-strip.clientHeight;
    };
  }
  function show(idx) {
    if(simple) {
      if(!strip.firstChild) available.forEach(addTile);
      const b=strip.children[idx];
      if(b) focusOn(b);
      return;
    }
    const previous=col;
    col=Math.min(Math.max(idx,0),available.length-1);
    // Keep one neighbour ahead of the focus until the last window.
    if(col>previous) start=Math.min(Math.max(0,available.length-5),Math.max(start,col-3));
    if(col<previous) start=Math.max(0,Math.min(start,col-1));
    strip.textContent='';
    if(start) glyph(strip,'e314').className+=' prev';
    available.slice(start,start+5).forEach((item,i)=>addTile(item,start+i));
    if(start+5<available.length) glyph(strip,'e315').className+=' next';
    focusOn(strip.querySelectorAll('button')[col-start]);
  }
  function install(item,index) {
    const resumePicker=()=>{flow.hidden=false;flow.textContent='';flow.appendChild(old);};
    const old=document.createDocumentFragment();
    while(flow.firstChild) old.appendChild(flow.firstChild);
    const backToList=()=>{
      openFlow('setup '+mode,back,keys);resumePicker();
      if(simple) updateBadge(strip.children[index],item);
      show(index);
    };
    const card=setupPage(2,'Get '+item.name,'Find this app in LG Apps. If it’s available, install it and come back to Simply TV.',backToList);
    choice(card,'Open Appstore',()=>{
      const store=all.find(a=>a.key==='store');
      pickRefresh=async()=>{
        await detect(item);
        if(!card.isConnected) return;
        if(item.id){chosen.add(item.key);backToList();}
      };
      launch(store);
    },'f090');
    choice(card,'Skip this app',backToList);
    const face=el(flow,'div','installApp tile');appFace(face,item);
  }
  function keys(k) {
    if(simple) {
      if(document.activeElement===next) {
        if(k===38) show(col);
        return;
      }
      const column=col%5;
      if(k===37 && column>0) show(col-1);
      if(k===39 && column<4) show(col+1);
      if(k===38 && col>=5) show(col-5);
      if(k===40) {
        if(col-column+5>=available.length) focusOn(next);
        else show(Math.min(col+5,available.length-1));
      }
      return;
    }
    if(k===40) focusOn(next);
    else if(k===38) show(col);
    else if(document.activeElement!==next) show(col+(k===37?-1:1));
  }
  flowMove=keys;show(0);
}
function offerPlex(restored) {
  const done=()=>readyPage(restored);
  if(Plex.linked() || (restored && prefs.appsSelected && !prefs.appsSelected.includes('plex')) || !TVLayout.apps(prefs,all).apps.some(a=>a.key==='plex')) return done();
  const box=setupPage(2,'Connect your Plex','Link your Plex library to this profile for Continue watching and recommendations. The Plex app keeps its own sign-in.',done);
  choice(box,'Connect Plex',()=>openPlex(done,()=>offerPlex(restored)),'e04a');
  choice(box,'Maybe later',done);
  el(flow,'small','footnote','You can link Plex later in Settings.');
}
async function openPlex(done,cancel) {
  const run=++setupRun;
  let linked=false;
  const stop=()=>{
    ++setupRun;Plex.cancel();
    if(linked) done();else cancel();
  };
  codePage('Connect Plex','Getting your code…','','',stop);
  try {
    ++generation;
    const items=await Plex.connect((text,code,url)=>{
      if(run!==setupRun) return;
      linked=Plex.linked();
      codePage('Connect Plex',code?'plex.tv/link':text,code,url,stop);
      if(linked) {
        const pane=flow.querySelector('.codeBox');
        pane.classList.add('loading');
        choice(pane,'Continue',stop);
        focusOn(pane.querySelector('button'));
        el(pane,'small','', 'Your account is linked. You can keep setting up Simply TV while your library loads.');
      }
    });
    if(run!==setupRun||!items) return;
    if(!Plex.persistent()) notify('Plex is connected for this session.');
    done();
  } catch(_) {
    if(run!==setupRun) return;
    if(Plex.linked()) {
      notify('Plex signed in. Simply TV will retry loading your library on Home.');
      return done();
    }
    if(run===setupRun) offline('Couldn’t connect Plex','Check your connection and that your server is available.',()=>openPlex(done,cancel),stop);
  }
}
function readyPage(restored) {
  const box=setupPage(3,restored?'Your layout is ready':'You’re all set',restored?
    'Your Home screen, wallpaper and favourites are ready on this TV.':'Your apps are ready. You can change them in Settings under Apps on this profile.',finishSetup);
  choice(box,'Start watching',finishSetup,'e037').style.cssText='width:385.5px;top:10px';
  const panel=el(flow,'div','tips');
  for(const [icon,name,description] of [['e8c7','Select','Open an app or a title'],['e89f','Hold OK','Reorder rows and pin apps'],['e8b8','Quick settings','Select the profile picture']]) {
    const line=el(panel,'div');glyph(line,icon);const label=el(line,'div','',name);el(label,'small','',description);
  }
}
function finishSetup() {
  prefs.completed=true;save();dismissFlow();goHome();
}
