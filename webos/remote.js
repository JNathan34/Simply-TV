'use strict';

// Home.dispatchKeyEvent and QuickSettings translated to app-visible LG keys.
// Home Helper signals Home through launch events. The page does not see the key.
window.TVRemote=(()=>{
  const RED=403, GREEN=404, YELLOW=405, BLUE=406, PLAY=415, OK=13;
  const options=Fire.quickActions.map((name,i)=>[name,Fire.quickIcons[i]]);
  const inApp=()=>typeof ready!=='undefined' && ready && !document.hidden && !ambientActive && !TVLock.locked();
  const symbol=(root,name)=>glyph(root,Fire.symbols[name]);
  let press=null, lastLaunch=null, suppressClick=0;

  function side(title,description,close,mode) {
    openFlow('remote '+mode,close,k=>{
      if(k===37) return close();
      if(k===39) return document.activeElement.click();
      vertical(flow,k);
    });
    const box=el(flow,'section','remotePane');
    el(box,'h2','',title);
    if(description) el(box,'p','',description);
    return box;
  }
  function action(box,label,run,icon) {
    const b=button(box,label,()=>run());
    if(icon) b.prepend(symbol(b,icon));
    return b;
  }
  function help(done=returnToPage) {
    const box=side('Remote shortcuts',[
      'Quick settings · Press Green or hold Red. With the optional panel and Home Helper update, hold Home over another app.',
      'Hold OK or press Red for actions or to edit a shortcut. Press Back to return.',
      'Yellow opens Search. Blue opens this guide. Play opens a title or submits a search.',
      'Hold 1–8 for LG Quick Access. Hold 0 to edit.'
    ].join('\n\n'),done,'remoteHelp');
    focusOn(action(box,'Done',done));
    const helper='io.github.theogal.homehelper';
    request('getAppLoadStatus',{appId:helper}).then(result=>{
      if(!result.exist || !box.isConnected) return;
      box.querySelector('p').textContent+='\n\nWith Home Helper on, press Home three times in two seconds to stop it.';
      action(box,'Open LG Home',async()=>{
        const answer=await request('launch',{id:helper,params:{nativeHomeVisitLG:true}});
        if(!answer.returnValue && box.isConnected) notify('Couldn’t open LG Home.');
      });
      action(box,'Home Helper settings',()=>launch({name:'Home Helper settings',id:helper+'.settings'}));
    });
  }
  function controls() {
    const clock=()=>dialog('Clock format',[
      ['12-hour clock',()=>setClock(true),prefs.twelve?'Selected':''],
      ['24-hour clock',()=>setClock(false),!prefs.twelve?'Selected':'']
    ],openSettings,prefs.twelve?0:1);
    function setClock(twelve) {prefs.twelve=twelve;save();applyPrefs();openSettings();}
    return [
      ['bluetooth','Bluetooth','bluetooth',()=>quickDevice('Bluetooth','Choose Sound, then Sound Out to connect a Bluetooth speaker or headphones.'),'LG Settings'],
      ['sound','Audio output','display',()=>quickDevice('Audio output','Choose Sound, then Sound Out to select your speakers.'),'LG Settings'],
      ['display','Display','display',()=>quickDevice('Display','Choose Picture to adjust this TV’s display.')],
      ['remotes','Remotes','remote',()=>help(openSettings)],
      ['updates','Updates','download',()=>about(openSettings)],
      ['space','Storage','storage',()=>quickDevice('Storage','Manage installed apps from the LG Apps menu. For TV storage details, open TV Information in LG Settings.')],
      ['apps','Your apps','dots',()=>settingsPage(4,'',1)],
      ['pins','Favourites','pin',()=>editPins(openSettings)],
      ['clock','Clock format','clock',clock,prefs.twelve?'12-hour':'24-hour'],
      ['about','About','info',()=>about(openSettings)],
      ['shortcuts','Remote help','help',()=>help(openSettings)],
      ['lock','Lock now','privacy',TVLock.lock]
    ];
  }

  // The editor keeps the six slots in the same order and position as the
  // dashboard. Dragging with arrows is provisional until OK commits the move.
  function edit(cancel=openSettings,index=0) {
    const choices=quickChoices();
    let slots=quickKeys(choices), pos=index, start=-1, selected=-1;
    const row=key=>choices.find(option=>option[0]===key);
    const commit=()=>{prefs.quick=slots.slice();save();};
    function leave() {
      if(start>=0) {slots=quickKeys();pos=start;start=-1;draw();return;}
      if(selected>=0) {selected=-1;draw();return;}
      cancel();
      const cells=byId('cells');
      if(flow.hidden && menu && cells) focusOn(cells.children[pos]);
    }
    function replace(apps) {
      const list=choices.filter(option=>(typeof option[2]==='object')===apps);
      if(!list.length) return notify('No apps available.');
      if(apps) list.sort((a,b)=>a[1].localeCompare(b[1]));
      const items=list.map(([key,name])=>{
        const other=slots.indexOf(key);
        return [name,()=>{
          if(other>=0) slots[other]=slots[pos];
          slots[pos]=key;commit();selected=-1;draw();
        },other===pos?'Selected':other>=0?'Swap':''];
      });
      dialog(apps?'Pin an app':'Choose a control',items,draw,Math.max(0,list.findIndex(o=>o[0]===slots[pos])));
    }
    function choose(i) {
      if(i===0) {start=pos;selected=-1;draw();}
      else replace(i===1);
    }
    function tile(i) {
      if(start>=0) {
        if(i!==pos) slots.splice(i,0,slots.splice(pos,1)[0]);
        pos=i;commit();start=-1;
      }
      else {pos=i;selected=0;}
      draw();
    }
    function keys(k) {
      if(selected>=0) {
        if(k===37 || (k===38&&!selected)) return leave();
        if(k===38||k===40) vertical(flow.querySelector('.remoteActions'),k);
        return;
      }
      const next=Fire.moveTo(pos,slots.length,2,k===37?-1:k===39?1:0,k===38?-1:k===40?1:0);
      if(next===pos) return;
      if(start>=0) slots.splice(next,0,slots.splice(pos,1)[0]);
      pos=next;draw();
    }
    function draw() {
      openFlow('remote remoteEdit',leave,keys);
      const box=el(flow,'section',start>=0?'remotePane isMoving':'remotePane');
      el(box,'h2','',start>=0?'Move shortcut':'Edit quick settings');
      el(box,'p','',start>=0?'Choose a new position':selected>=0?'Choose an action':'Select a shortcut to change it');
      const grid=el(box,'div','remoteGrid');
      const actions=el(box,'div','remoteActions');
      function label() {actions.querySelector('h3').textContent=row(slots[pos])[1];}
      el(actions,'h3','',row(slots[pos])[1]);
      slots.forEach((key,i)=>{
        const [,name]=row(key);
        const b=button(grid,name,()=>tile(i));
        quickFace(b,row(key));
        if(i===pos) b.classList.add(start>=0?'remoteMoving':'remoteSelected');
        b.onfocus=()=>{
          if(start>=0) return;
          pos=i;selected=-1;label();
          Array.from(grid.children).forEach(child=>child.classList.toggle('remoteSelected',child===b));
        };
      });
      if(start>=0) {
        for(const [icon,name] of [['reorder','Move with the arrows'],['check','Select to save'],['undo','Back to cancel']]) {
          const hint=el(actions,'div','moveHint');
          symbol(hint,icon);el(hint,'span','',name);
        }
      } else options.forEach(([name,icon],i)=>{
        const b=action(actions,name,()=>choose(i),icon);
        b.onfocus=()=>{selected=i;};
      });
      focusOn(selected>=0?actions.children[selected+1]:grid.children[pos]);
    }
    draw();
    // The editor can be opened directly, before the dashboard has checked
    // which network is in use. Refresh the tile without moving focus.
    const editor=flow.firstElementChild;
    readConnection(()=>{
      if(!editor.isConnected) return;
      const network=quickChoices().find(item=>item[0]==='network');
      choices[choices.findIndex(item=>item[0]==='network')]=network;
      const i=slots.indexOf('network');
      if(i<0) return;
      quickFace(editor.querySelector('.remoteGrid').children[i],network);
      if(pos===i) editor.querySelector('h3').textContent=network[1];
    });
  }

  // Only display metadata is portable between views. Do not copy endpoint
  // URLs, credentials or transient server objects into profile preferences.
  function snapshot(t) {
    const copy={};
    for(const field of ['name','app','key','origin','source','provider','kind','server','genre','rating',
      'id','year','line','summary','sub','runtime','feed','channel','channelId','season','episode','air',
      'art','thumb','photo','logo','cast','score']) {
      const value=t[field];
      if(typeof value==='string' && !/[?&]X-Plex-Token=/i.test(value)) copy[field]=value;
      else if(typeof value==='boolean'||Number.isFinite(value)) copy[field]=value;
    }
    return copy;
  }
  function remember(t) {
    const kept=new Set(prefs.saved.concat(prefs.liked));
    prefs.libraryTitles=(prefs.libraryTitles||[]).filter(m=>kept.has(m.key) && m.key!==t.key);
    if(kept.has(t.key)) {
      prefs.libraryTitles.push(snapshot(t));
      if(!media.some(m=>m.key===t.key)) media.push(t);
    }
    save();
  }
  function toggle(t,list) {
    if(!t || !t.key || !['saved','liked'].includes(list)) return;
    const index=prefs[list].indexOf(t.key);
    if(index!==-1) prefs[list].splice(index,1);
    else {
      prefs[list].unshift(t.key);
      prefs.hiddenTitles=(prefs.hiddenTitles||[]).filter(key=>key!==t.key);
    }
    remember(t);
    notify(list==='saved'?(index===-1?'Added to your watchlist':'Removed from your watchlist'):
      (index===-1?'More like this':'Like removed'));
  }
  function hide(t) {
    const keys=prefs.hiddenTitles||[];
    if(keys.includes(t.key)) {
      prefs.hiddenTitles=keys.filter(key=>key!==t.key);
      notify('Shown in recommendations');
    } else {
      prefs.hiddenTitles=[t.key].concat(keys);
      prefs.liked=prefs.liked.filter(key=>key!==t.key);
      notify('Hidden from recommendations');
    }
    remember(t);
  }
  function hidden(done) {
    const keys=prefs.hiddenTitles||[];
    const options=keys.map(key=>{
      const item=media.find(t=>t.key===key);
      return [item?item.name:'Unavailable title',()=>{
        prefs.hiddenTitles=keys.filter(k=>k!==key);
        save();hidden(done);
      },'Show'];
    });
    if(options.length) options.push(['Show all',()=>{prefs.hiddenTitles=[];save();done();}]);
    else options.push(['Done',done]);
    dialog('Hidden titles',options,done,0,keys.length?'Select a title to see it in recommendations again.':'No hidden titles.');
  }
  function recommend(items) {
    const hidden=new Set(prefs.hiddenTitles||[]);
    const kept=items.filter(t=>!hidden.has(t.key));
    if(!prefs.saved.length&&!prefs.liked.length) return kept;
    const liked=new Set(prefs.liked),saved=new Set(prefs.saved);
    const interest=new Map();
    const tags=t=>t.origin===1?[t.channelId||t.feed].filter(Boolean):(t.genre||'').split(', ').filter(Boolean);
    for(const t of media) {
      const weight=(saved.has(t.key)?0.9:0)+(liked.has(t.key)?0.4:0);
      if(weight) for(const tag of tags(t)) interest.set(tag,(interest.get(tag)||0)+weight);
    }
    function score(t) {
      let value=t.score>0?t.score:6;
      for(const tag of tags(t)) value+=Math.min(2.5,interest.get(tag)||0);
      if(!t.art&&!t.photo) value-=3;
      if(t.logo) value+=0.3;
      if(t.episode) value-=1.4;
      if(saved.has(t.key)) value+=0.9;
      if(liked.has(t.key)) value+=0.4;
      return value;
    }
    return kept.map(item=>({item,score:score(item)})).sort((a,b)=>b.score-a.score).map(pair=>pair.item);
  }

  function current() {
    const [r,c]=position();
    return rows[r] && rows[r].items[c];
  }
  function provider(t) {
    return appList().apps.find(a=>a.key===t.app);
  }
  function titleMenu(t=detail||current()) {
    if(!t || !t.key || !t.app) return;
    const previous=position();
    function restore(redraw=false) {
      dismissFlow();
      if(redraw) render();
      select(Math.min(previous[0],rows.length-1),previous[1]);
    }
    const app=provider(t),saved=prefs.saved.includes(t.key),liked=prefs.liked.includes(t.key);
    const isHidden=(prefs.hiddenTitles||[]).includes(t.key);
    const progress=t.progress>0 && t.progress<1?Math.round(t.progress*100)+'% watched':'';
    const description=[t.sub||t.genre,progress].filter(Boolean).join('   •   ');
    const box=side(t.name,description,()=>restore(),'remoteTitles');
    if(app) {
      const video=t.app==='youtube' && t.origin===1;
      action(box,video?'Watch now':'Open '+app.name,()=>{restore();launch(app,t);},'play');
      if(video) {
        action(box,'Open YouTube Home',()=>{restore();launch(app);},'home');
        if((prefs.videoHistory||[]).some(v=>v.key===t.key)) action(box,'Remove from recently opened',()=>{
          prefs.videoHistory=prefs.videoHistory.filter(v=>v.key!==t.key);
          save();restore(true);
        },'history');
      }
    }
    action(box,saved?'Remove from watchlist':'Add to watchlist',()=>{toggle(t,'saved');restore(true);},saved?'check':'add');
    action(box,liked?'Remove like':'More like this',()=>{toggle(t,'liked');restore(true);},'like');
    action(box,isHidden?'Show in recommendations':'Not for me',()=>{
      hide(t);
      if(!isHidden && detail && detail.key===t.key) {dismissFlow();back();}
      else restore(true);
    },isHidden?'visible':'hide');
    focusOn(box.querySelector('button'));
  }
  function context() {
    const b=document.activeElement, index=slot(b);
    if(index>=0) return edit(openSettings,index);
    if(menu) return closeSettings();
    if(moving) return dropItem(false);
    if(b.matches('.tile')) return itemMenu();
    if(b.matches('.card:not(.genre)')) return titleMenu(current());
    if(detail) return titleMenu(detail);
    if(!prefs.simple && tabs[page]==='Library') {
      rememberPage();
      return editShelves(true,returnToPage);
    }
    if(!prefs.simple && tabs[page]==='Search') {
      rememberPage();
      return settingsPage(2,'services',0);
    }
    openSettings();
  }
  function dashboard() {
    if(menu) return closeSettings();
    if(!moving) openSettings();
  }
  function playSelection() {
    if(menu || moving) return;
    const b=document.activeElement;
    const submit=rails.querySelector('.find-submit');
    if(submit) return submit.click();
    if(b.matches('.find-box,.tile,.genre')) return activate();
    const t=b.matches('.card')?current():detail;
    if(!t) return;
    const app=provider(t);
    if(app) launch(app,t);
    else notify('Choose an available app for this profile.');
  }
  function slot(b) {
    const cells=menu && byId('cells');
    return cells?Array.from(cells.children).indexOf(b):-1;
  }
  function selectable(b) {
    return !moving && (menu?slot(b)>=0:
      nav.contains(b)||b.id==='settings'||b.matches('.tile,.card:not(.genre),.find-box')||(detail&&b.matches('.action')));
  }

  // Tap and hold share a single commit. Navigation, focus loss, opening a
  // different flow or switching accounts invalidates both the tap and hold.
  function cancelPress() {
    if(press) clearTimeout(press.timer);
    press=null;
  }
  function valid(p) {
    return p && inApp() && flow.hidden && owner===p.owner && p.target.isConnected &&
      document.activeElement===p.target && !moving;
  }
  function commitHold(p) {
    if(p!==press||p.held||!valid(p)) return;
    p.held=true;
    if(p.code===RED) dashboard();else context();
  }
  function begin(code,target,pointer) {
    if(press) return;
    activity=Date.now();exitUntil=0;
    const p=press={code,target,owner,pointer,held:false,time:performance.now()};
    p.timer=setTimeout(()=>commitHold(p),500);
  }
  function release(code) {
    const p=press;
    if(!p || p.code!==code) return;
    if(performance.now()-p.time>=500) commitHold(p);
    cancelPress();
    if(p.pointer) {
      if(p.held) suppressClick=performance.now()+300;
    } else if(!p.held&&valid(p)) {
      if(code===RED) context();
      else activate();
    }
  }
  function keydown(event) {
    const code=event.keyCode;
    if(press && press.code!==code) cancelPress();
    if(event.defaultPrevented || !inApp() || event.altKey || event.ctrlKey || event.metaKey) return;
    const b=document.activeElement;
    if(!flow.hidden) {
      if(code===RED && flow.classList.contains('remote')) {
        event.preventDefault();
        if(!event.repeat) flowBack();
      } else if(code===RED && flow.classList.contains('fullSettings')) {
        event.preventDefault();
        if(!event.repeat) returnToPage();
      }
      return;
    }
    if(![OK,RED,GREEN,YELLOW,BLUE,PLAY].includes(code)) {
      if([461,27,8].includes(code) && prefs.simple && !menu && !detail && !moving && rows.length) {
        const [r,c]=position();
        if(r!==0||c!==0) {
          event.preventDefault();
          if(!event.repeat) {activity=Date.now();play('back');select(0);}
        }
      }
      return;
    }
    if(code===OK && !selectable(b)) return;
    event.preventDefault();
    if(event.repeat || press) return;
    activity=Date.now();
    exitUntil=0;
    if(moving) {if(code===RED) dropItem(false);return;}
    play('select');
    if(code===OK||code===RED) begin(code,b,false);
    else if(code===GREEN) dashboard();
    else if(code===BLUE) {
      if(!menu) rememberPage();
      help(menu?openSettings:returnToPage);
    } else if(code===YELLOW) {
      if(prefs.simple||!prefs.tabs.includes('Search')) return notify('Search is hidden in this layout.');
      if(menu) closeSettings();
      showTab(tabs.indexOf('Search'));select(0);
    } else playSelection();
  }
  document.addEventListener('keydown',keydown);
  document.addEventListener('keyup',e=>{
    if(press && !press.pointer && e.keyCode===press.code) {
      e.preventDefault();
      release(e.keyCode);
    }
  });
  document.addEventListener('mousedown',e=>{
    if(!inApp()||!flow.hidden||e.button!==0||press) return;
    const b=e.target.closest('button');
    if(!b||!selectable(b)) return;
    focusOn(b);
    begin(OK,b,true);
  });
  document.addEventListener('mouseup',()=>{if(press&&press.pointer) release(OK);});
  document.addEventListener('click',e=>{
    if(e.detail && performance.now()<suppressClick) {
      suppressClick=0;e.preventDefault();e.stopImmediatePropagation();
    }
  },true);
  window.addEventListener('blur',cancelPress);
  document.addEventListener('visibilitychange',cancelPress);

  function launching(item) {
    cancelPress();
    if(menu && slot(document.activeElement)>=0) closeSettings();
    lastLaunch=null;
    if(!item || !flow.hidden || menu || detail || moving || !prefs.recentApps) return;
    const [r,c]=position();
    const focused=r>=0 && rows[r].items[c];
    if(focused && focused.key) lastLaunch={owner,page,key:focused.key,button:rows[r].buttons[c]};
  }
  function resume() {
    const mark=lastLaunch;
    lastLaunch=null;
    if(!mark || !inApp() || !flow.hidden || detail || menu || moving || mark.owner!==owner || mark.page!==page ||
       !prefs.recentApps || lastFocus!==mark.button || !mark.button.isConnected) return false;
    render();
    for(let r=0;r<rows.length;r++) {
      const c=rows[r].items.findIndex(item=>item.key===mark.key);
      if(c>=0) {select(r,c);return true;}
    }
    select(prefs.simple?0:-1);
    return true;
  }
  function cancel() {cancelPress();lastLaunch=null;}
  return {help,edit,controls,titleMenu,toggle,recommend,hidden,launching,resume,cancel};
})();
