'use strict';

// The TV compositor moves pre-rendered ribbon frames, glows and text. Home
// can initialise on the JS thread without stopping the moving part of the intro.
const TVIntro=(()=>{
  const design=Fire.intro,sheet=design.sprite,root=document.getElementById('startup');
  const reduced=matchMedia('(prefers-reduced-motion: reduce)');
  const interrupts=['keydown','pointerdown','mousedown','touchstart','wheel','click'];
  const ease='cubic-bezier(.333333,0,.666667,1)'; // SimplyIntro.ramp
  let active=null,stats;
  function after(fn) {
    if(active)root.addEventListener('finished',fn,{once:true});
    else fn();
  }
  function stop(why) {
    const s=active;
    if(!s)return;
    active=null;
    clearTimeout(s.deadline);
    cancelAnimationFrame(s.frame);
    for(const anim of s.animations){anim.onfinish=null;anim.cancel();}
    root.parentNode.removeAttribute('data-opening');
    root.classList.remove('playing');
    root.hidden=true;root.textContent='';root.removeAttribute('style');
    for(const event of interrupts)window.removeEventListener(event,stop,true);
    document.removeEventListener('visibilitychange',stop);
    if(reduced.removeListener)reduced.removeListener(stop);
    stats.result=typeof why==='string'?why:'skipped';
    stats.total=Math.round(performance.now()-s.created);
    markFirst('intro-end');
    root.dispatchEvent(new Event('finished'));
  }
  const move=(x,y)=>'translate3d('+x+'px,'+y+'px,0)';
  function animate(s,node,frames,duration,delay=0,easing='linear') {
    const a=node.animate(frames,{duration,delay,easing,fill:'both'});
    s.animations.push(a);
    return a;
  }
  function scene(s) {
    const shade=name=>{
      const glow=el(root,'div','bloom');
      glow.style.background='radial-gradient(ellipse closest-side,'+design.brushes[name].colors.join(',')+')';
      return glow;
    };
    s.violet=shade('violet');s.sea=shade('sea');
    s.mark=el(root,'div','markCrop');
    s.mark.style.width=sheet.w+'px';s.mark.style.height=sheet.h+'px';
    const ink=s.ink=window.simplyRibbon || new Image();
    window.simplyRibbon=null;
    s.mark.appendChild(ink);
    ink.width=sheet.cols*sheet.w;ink.height=sheet.rows*sheet.h;
    ink.alt='';
    if(!ink.src)ink.src='ribbon.webp';
    s.crop=el(root,'div','wordCrop');
    const type=s.type=el(s.crop,'span','',design.brand);
    type.style.fontSize=design.size*1.5+'px';
    type.style.letterSpacing=design.spacing+'em';
    type.style.fontWeight=design.weight;
    type.style.fontVariationSettings='"wght" '+design.weight+', "opsz" '+design.opsz;
    type.style.color=design.color;
    const font=document.fonts && document.fonts.load(design.weight+' '+design.size*1.5+'px TV',design.brand).catch(()=>{});
    return Promise.all([font,ink.decode && ink.decode()]);
  }
  function play(s) {
    if(s!==active)return;
    root.classList.add('playing');
    const width=s.type.offsetWidth;
    const x0=960,x1=960-(width+40.5)/2;
    const t=design.timers;
    const slide=(node,from,to)=>animate(s,node,[{transform:from},{transform:to}],
      t.open[1]-t.open[0],t.open[0],ease);
    function bloom(layer,alpha,from,to) {
      const pose=([x,y,rx,ry])=>move(x*1.5-180,y*1.5-180)+' scale('+rx/120+','+ry/120+')';
      slide(layer,pose(from),pose(to));
      const end=t.halo[1];
      animate(s,layer,[{opacity:alpha,offset:0},{opacity:alpha,offset:t.halo[0]/end,easing:ease},
        {opacity:alpha*.63,offset:1}],end);
    }
    bloom(s.violet,.41,[606,397,378,306],[502,397,468,306]);
    bloom(s.sea,.35,[688,322,325,270],[781,322,443,270]);
    const logo=x=>move(x-sheet.w/2,540-sheet.h/2);
    slide(s.mark,logo(x0),logo(x1));
    // Carry the initial point of light straight through from the system
    // background. The rest of the ribbon uses the original Fire TV timing.
    const cells=Array.from({length:sheet.cols*sheet.rows},(_,frame)=>{
      const i=Math.max(frame,sheet.first);
      return {transform:move(-sheet.w*(i%sheet.cols),-sheet.h*Math.floor(i/sheet.cols)),
        easing:'steps(1,end)'};
    });
    animate(s,s.ink,cells,(cells.length-1)*1000/sheet.fps);
    slide(s.crop,move(x0+81,444),move(x1+81,444));
    const title=animate(s,s.type,[{transform:move(-55.5,0),opacity:0},{transform:move(16.5,0),opacity:1}],
      t.title[1]-t.title[0],t.title[0],ease);
    s.began=performance.now();
    stats.prepare=Math.round(s.began-s.created);
    markFirst('intro-start');
    // Hold the finished mark until the first real Home frame is ready.
    // No clock running behind the wallpaper can consume the fade.
    title.onfinish=()=>{
      if(active!==s)return;
      s.settled=performance.now();
      stats.title=Math.round(s.settled-s.began);
      root.parentNode.removeAttribute('data-opening');
      root.style.opacity=254/255;
      s.paints=0;
    };
    // Observe scheduling gaps for on-device diagnostics. No per-frame drawing,
    // style updates, layout reads or image decoding in this callback.
    let last=s.began;
    function sample() {
      if(active!==s)return;
      const now=performance.now(),gap=Math.round(now-last);
      last=now;
      if(!s.settled){
        stats.maxGap=Math.max(stats.maxGap,gap);
        stats.ribbonFrames++;
      } else if(!s.fading) {
        if(++s.paints>=3 && now-s.began>=design.fade) {
          s.fading=true;
          stats.hold=Math.round(now-s.settled);
          const fade=animate(s,root,[{opacity:254/255},{opacity:0}],design.end-design.fade,0,ease);
          fade.onfinish=()=>{if(active===s)stop('finished');};
        }
      } else stats.fadeFrames++;
      s.frame=requestAnimationFrame(sample);
    }
    s.frame=requestAnimationFrame(sample);
  }
  function start(reason='cold') {
    if(active||document.hidden||prefs.motion||reduced.matches||!prefs.completed||
       menu||!flow.hidden||TVLock.locked()||ambientActive)return;
    const s=active={created:performance.now(),animations:[]};
    stats={reason,ribbonFrames:0,maxGap:0,fadeFrames:0};
    s.deadline=setTimeout(()=>{if(active===s)stop('timeout');},design.end+3400);
    for(const event of interrupts)window.addEventListener(event,stop,true);
    document.addEventListener('visibilitychange',stop);
    if(reduced.addListener)reduced.addListener(stop);
    try {
      root.parentNode.setAttribute('data-opening','');
      root.hidden=false;
      root.style.backgroundColor=design.background;
      scene(s).then(()=>play(s)).catch(()=>{if(active===s)stop('unavailable');});
    } catch(_){stop('unavailable');}
  }
  return {start,stop,after,get active(){return !!active;},get stats(){return stats;}};
})();
