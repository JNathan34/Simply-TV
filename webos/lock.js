'use strict';

// A lock for the Simply TV profile on this TV. No PIN material or idle
// preference is included in a portable layout, a Drive file or an API call.
window.TVLock=(()=>{
  const base='simply.tv.lock.v1.', guestKey=base+'hideGuest';
  const delays=[0,1,3,5,10,15,30,60];
  const retries=new Map();
  let entry=null, blocked=false;
  const key=account=>base+'profile.'+(account?account.id:'guest');
  const label=n=>n===60?'1 hour':n?n+' min':'Off';
  function read(account) {
    let stored;
    try {stored=localStorage.getItem(key(account));}
    catch(_) {return {};}
    try {return JSON.parse(stored)||{};}
    catch(_) {return {invalid:true};}
  }
  function write(account,value) {
    localStorage.setItem(key(account),JSON.stringify(value));
    if(typeof sharePanel==='function') sharePanel();
  }
  function erase(account) {
    localStorage.removeItem(key(account));
    retries.delete(key(account));
  }
  function pinned(account) {
    if(!account) return false;
    const item=read(account);
    return !!(item.invalid||item.hash);
  }
  function showGuest() {
    try {return !GoogleTV.profiles().length || localStorage.getItem(guestKey)!=='1';}
    catch(_) {return true;}
  }
  function delay() {
    const value=read(viewer).after;
    return delays.includes(value)?value:0;
  }
  function remaining(account,record) {
    const elapsed=(retries.get(key(account))||0)-performance.now();
    return Math.ceil(Math.max(0,elapsed,Math.min(300000,(record.until||0)-Date.now()))/1000);
  }
  async function derive(digits,salt) {
    const secret=await crypto.subtle.importKey('raw',digits,'PBKDF2',false,['deriveBits']);
    const result=await crypto.subtle.deriveBits({name:'PBKDF2',salt,iterations:600000,hash:'SHA-256'},secret,256);
    return new Uint8Array(result);
  }
  function equal(a,b) {
    if(!a||!b||a.length!==32||b.length!==32) return false;
    let diff=0;
    for(let i=0;i<32;i++) diff|=a[i]^b[i];
    return diff===0;
  }
  function prompt(account,task,success,cancel) {
    if(entry) entry.stop();
    const digits=new Uint8Array(4), record=read(account);
    let used=0,busy=false,first,salt,error='';
    const gate=entry={stop,cancel:()=>finish(cancel),press,update};
    function stop() {
      if(gate!==entry) return;
      digits.fill(0);
      if(first) first.fill(0);
      entry=null;
    }
    function finish(next) {
      if(entry!==gate) return;
      stop();
      // A PIN can interrupt a Google restore. Completing that challenge must
      // preserve the setup request number until the original callback runs.
      if(task==='open' && next===success) {
        flow.hidden=true;flow.textContent='';flowBack=flowMove=null;
      } else dismissFlow();
      next();
    }
    openFlow('pinPrompt',gate.cancel,move);
    const pane=el(flow,'div','pinPane');
    const photo=el(pane,'div','avatar');
    avatar(photo,account);
    el(pane,'div','pinName',account.name);
    const heading=el(pane,'h1');
    const dots=el(pane,'div','pinDots');
    for(let i=0;i<4;i++) el(dots,'i');
    const note=el(pane,'div','pinNote');
    note.setAttribute('role','status');
    const keys=el(pane,'div','pinKeys');
    const buttons=['1','2','3','4','5','6','7','8','9','Delete','0','Confirm'].map((label,i)=>{
      const b=button(keys,label,()=>press(i));
      if(i===9||i===11) {b.textContent='';glyph(b,i===9?'e14a':'e668');}
      return b;
    });
    el(pane,'small','pinBack','Back to cancel');
    function move(k) {
      const index=buttons.indexOf(document.activeElement);
      const x=index%3, y=Math.floor(index/3);
      const col=x+(k===37?-1:k===39?1:0),row=y+(k===38?-1:k===40?1:0);
      if(row>=0&&row<4&&col>=0&&col<3) focusOn(buttons[row*3+col]);
    }
    function update() {
      const wait=remaining(account,record);
      const title=task==='new'?'Choose a new PIN':task==='confirm'?'Confirm your PIN':
        task==='open'?'Enter your PIN':'Confirm your current PIN';
      if(title!==heading.textContent) heading.textContent=title;
      Array.from(dots.children).forEach((dot,i)=>dot.classList.toggle('filled',i<used));
      keys.classList.toggle('waiting',busy||!!wait);
      const status=busy?'Checking…':wait?'Try again in '+wait+' sec':error;
      if(note.textContent!==status) note.textContent=status;
    }
    function press(i) {
      if(entry!==gate || busy || remaining(account,record)) return;
      activity=Date.now();
      if(i===9) {if(used) digits[--used]=0;error='';}
      else if(i!==11 && used<4) {digits[used++]=i===10?0:i+1;error='';}
      if(used===4) submit();
      update();
    }
    async function submit() {
      busy=true;
      const input=digits.slice();
      digits.fill(0);used=0;
      let candidate;
      try {
        if(task==='new') salt=crypto.getRandomValues(new Uint8Array(16));
        else if(task!=='confirm') salt=new Uint8Array(record.salt);
        if(salt.length!==16) throw Error();
        candidate=await derive(input,salt);
        if(entry!==gate || !pane.isConnected) return;
        if(task==='new') {
          first=candidate.slice();
          task='confirm';
        } else if(task==='confirm') {
          const match=equal(candidate,first);
          first.fill(0);
          if(!match) {task='new';error='PINs didn’t match. Start again.';}
          else {
            write(account,{hash:Array.from(candidate),salt:Array.from(salt),after:delays.includes(record.after)?record.after:5});
            notify('Profile PIN saved');
            return finish(success);
          }
        } else if(!equal(candidate,record.hash)) {
          record.wrong=Math.min(10,(record.wrong||0)+1);
          const wait=record.wrong<5?0:Math.min(300000,30000*Math.pow(2,record.wrong-5));
          record.until=Date.now()+wait;
          retries.set(key(account),performance.now()+wait);
          write(account,record);
          error='Incorrect PIN';
        } else {
          retries.delete(key(account));
          delete record.wrong;delete record.until;
          if(task==='remove') {
            delete record.hash;delete record.salt;
            write(account,record);
            notify('PIN removed');
            return finish(success);
          }
          write(account,record);
          if(task==='change') task='new';
          else return finish(success);
        }
      } catch(_) {error='Secure storage is unavailable. Try again.';}
      finally {
        input.fill(0);
        if(candidate) candidate.fill(0);
        if(entry===gate) {busy=false;focusOn(buttons[4]);update();}
      }
    }
    focusOn(buttons[4]);
    update();
  }
  function lock() {
    if(typeof invalidateViews==='function') invalidateViews();
    if(typeof clearArt==='function') clearArt(byId('art'));
    if(entry) entry.stop();
    blocked=true;
    if(typeof sharePanel==="function") sharePanel();
    ++setupRun;
    GoogleTV.cancel();
    Plex.cancel();
    if(ambientActive) stopAmbient();
    dismissFlow();
    profiles(()=>{});
  }
  function check(account,allow,cancel=lock) {
    function open() {blocked=false;activity=Date.now();allow();}
    if(!pinned(account)) return open();
    prompt(account,'open',open,()=>blocked?lock():cancel());
  }
  function tick() {
    if(entry) {
      if(Date.now()-activity>=60000) entry.cancel();
      else entry.update();
      return;
    }
    if(blocked || !ready || document.hidden) return;
    const minutes=delay();
    if(minutes && Date.now()-activity>=minutes*60000) lock();
  }
  function settings(back) {
    const account=viewer;
    function list(index=0) {
      const active=pinned(account);
      const actions=[],icons=[];
      function row(icon,...args) {actions.push(args);icons.push(icon);}
      if(account) {
        row('e899',active?'Change profile PIN':'Set profile PIN',()=>prompt(account,active?'change':'new',list,list));
        if(active) row('e5c4','Remove profile PIN',()=>prompt(account,'remove',list,list));
      }
      const position=actions.length;
      row('efd6','Choose after inactivity',()=>interval(position),label(delay()));
      if(GoogleTV.profiles().length) row('f20b','Show Guest',()=>{
        const hide=showGuest();
        try {localStorage.setItem(guestKey,hide?'1':'0');}
        catch(_) {notify('Couldn’t save this setting.');return;}
        if(!account&&hide) lock();else list(position+1);
      },showGuest());
      if(!account) row('e145','Add Google account',()=>welcome(true,list));
      row('e9e0','Lock now',lock);
      dialog('Profiles & PIN',actions,back,index,account?'PIN for '+account.name:'Choose who can use this TV.');
      flow.classList.add('lockSettings');
      flow.querySelectorAll('.settingRow').forEach((button,i)=>{
        const end=button.lastElementChild;
        if(end && end.classList.contains('symbol')) end.remove();
        button.prepend(glyph(button,icons[i]));
      });
      // Keep the icon row intact when moving within this short dialog.
      flowMove=k=>{
        if(k===37) return back();
        if(k===39) return document.activeElement.click();
        vertical(flow,k);
      };
    }
    function interval(position) {
      const done=()=>list(position);
      dialog('Choose after inactivity',delays.map(minutes=>[label(minutes),()=>{
        try {write(account,Object.assign(read(account),{after:minutes}));}
        catch(_) {notify('Couldn’t save this setting.');}
        done();
      },minutes===delay()?'Selected':'']),done,delays.indexOf(delay()),
        'Show the profile picker after this much time away. Your accounts stay signed in.');
    }
    list();
  }
  document.addEventListener('keydown',event=>{
    if(!entry) return;
    const k=event.keyCode;
    const digit=k>=48&&k<=57?k-48:k>=96&&k<=105?k-96:-1;
    if(digit===-1 && k!==8 && k!==46) return;
    event.preventDefault();event.stopImmediatePropagation();
    activity=Date.now();
    if(!event.repeat) entry.press(digit<0?9:digit===0?10:digit-1);
  },true);
  return {check,pinned,showGuest,erase,tick,lock,settings,locked:()=>blocked||!!entry};
})();
