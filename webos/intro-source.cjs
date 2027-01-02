'use strict';
// Read only the drawing constants in SimplyIntro. Keep the Android source
// authoritative, and fail the package build if a gradient or path changes shape.
module.exports=function introSource(java,screen) {
  function match(pattern,src=java) {
    const found=src.match(pattern);
    if(!found) throw Error('Check Fire TV opening animation near '+pattern);
    return found.slice(1);
  }
  const [fade,end]=match(/FADE=(\d+),END=(\d+)/).map(Number);
  const [weight,opsz]=match(/medium=font\((\d+),(\d+)\)/,screen).map(Number);
  const [size,spacing]=match(/setTextSize\((\d+)\);ink.setLetterSpacing\(([-.\d]+)f\)/).map(Number);
  const [brand]=match(/BRAND="([^"]+)"/);
  const [background]=match(/drawColor\(0xff([a-f0-9]{6})\)/);
  const [color]=match(/ink.setColor\(0xff([a-f0-9]{6})\)/);
  const [stroke]=match(/setStrokeWidth\(([\d.]+)f\)/).map(Number);
  const timers={};
  for(const name of ['appear','write','open','flap','sweep','title','halo','energy']) {
    timers[name]=match(new RegExp('\\b'+name+'=[^;]*?ramp\\(t,(\\d+),(\\d+)\\)')).map(Number);
  }
  function path(name) {
    const commands={moveTo:'M',lineTo:'L',quadTo:'Q',close:'Z'};
    const parts=Array.from(java.matchAll(new RegExp(name+'\\.(moveTo|lineTo|quadTo|close)\\(([0-9.,f]*)\\)','g')),
      m=>commands[m[1]]+m[2].replace(/f/g,''));
    if(parts[0]?.[0]!=='M'||parts.at(-1)!=='Z') throw Error('Check '+name);
    return parts.join(' ');
  }
  const brushes={};
  for(const name of ['violet','sea','light','cyan','ribbon','top','tail','sheen']) {
    const [kind,params]=match(new RegExp('\\b'+name+'=new (Linear|Radial)Gradient\\(([^;]+),CLAMP\\)'));
    const coords=params.split(',').slice(0,kind==='Linear'?4:3).map(Number);
    const colors=Array.from(params.matchAll(/0x([\da-f]{2})([\da-f]{6})/g),m=>'#'+m[2]+m[1]);
    const stops=colors.length===2?[0,1]:match(/new float\[\]\{([^}]+)\}/,params)[0].replace(/f/g,'').split(',').map(Number);
    if(coords.some(isNaN)||colors.length!==stops.length)throw Error('Check '+name+' gradient');
    brushes[name]={coords,colors,stops};
  }
  return {fade,end,weight,opsz,size,spacing,brand,background:'#'+background,color:'#'+color,stroke,
    timers,fold:path('fold'),tip:path('tip'),brushes};
};
