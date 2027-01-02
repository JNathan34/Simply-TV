'use strict';
// Regenerate this small sheet with Node and @napi-rs/canvas if the Android
// SimplyIntro artwork changes. Every cell is drawn from the original paths.
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto');
const {createCanvas,Path2D}=require('@napi-rs/canvas');
const java=name=>fs.readFileSync(path.join(__dirname,'..',name+'.java'),'utf8');
const design=require('./intro-source.cjs')(java('SimplyIntro'),java('Screen')),brush=design.brushes;
const cols=9,rows=8,w=224,h=248,fps=60,first=7;
const opening=createCanvas(1920,1080),sky=opening.getContext('2d');
function glow(x,y,rx,ry,brush,alpha) {
  sky.save();
  sky.translate(x*1.5,y*1.5);sky.scale(rx*1.5,ry*1.5);
  const paint=sky.createRadialGradient(0,0,0,0,0,1);
  brush.colors.forEach((color,i)=>paint.addColorStop(brush.stops[i],color));
  sky.globalAlpha=alpha;sky.fillStyle=paint;sky.fillRect(-1,-1,2,2);
  sky.restore();
}
const sheet=createCanvas(w*cols,h*rows),dest=sheet.getContext('2d');
const cell=createCanvas(w,h),c=cell.getContext('2d');
const fold=new Path2D(design.fold),tip=new Path2D(design.tip);
function gradient(name) {
  const {coords,colors,stops}=brush[name];
  const g=name==='light'?c.createRadialGradient(0,0,0,...coords):c.createLinearGradient(...coords);
  colors.forEach((color,i)=>g.addColorStop(stops[i],color));
  return g;
}
const cyan=gradient('cyan'),ribbon=gradient('ribbon'),top=gradient('top'),tail=gradient('tail'),light=gradient('light');

function stroke(path,paint) {
  c.strokeStyle=paint;
  c.stroke(path);
}
function drawRibbon(scale,write,flap,sweep,energy) {
  c.clearRect(0,0,w,h);
  if(!scale)return;
  c.save();
  c.translate(w/2,h/2);
  c.scale(scale*1.5,scale*1.5);c.translate(-48,-48);
  c.lineJoin=c.lineCap='round';c.lineWidth=design.stroke;
  if(flap>0){
    c.save();c.translate(11.3,17.4);c.scale(1,flap);c.translate(-11.3,-17.4);
    c.fillStyle=cyan;c.fill(fold);c.restore();
  }
  const a=Math.min(1,write),b=Math.max(0,write-1);
  const px=21.5+53*(a-b),py=17.4+30.6*write;
  const mark=new Path2D();
  mark.moveTo(21.5,17.4);
  if(b>0)mark.lineTo(74.5,48);
  mark.lineTo(px,py);
  if(a<=.001){
    c.fillStyle=top;c.beginPath();c.arc(21.5,17.4,design.stroke/2,0,2*Math.PI);c.fill();
  }else{
    stroke(mark,ribbon);
    const upper=new Path2D();
    upper.moveTo(21.5,17.4);upper.lineTo(21.5+53*a,17.4+30.6*a);
    stroke(upper,top);
    if(b>.58){c.save();c.clip(tip);stroke(mark,tail);c.restore();}
  }
  if(sweep>0&&sweep<1){
    const [x,,u]=brush.sheen.coords,d=-28+184*sweep,angle=Math.PI/10;
    const sheen=c.createLinearGradient(d+x*Math.cos(angle),x*Math.sin(angle),d+u*Math.cos(angle),u*Math.sin(angle));
    brush.sheen.colors.forEach((color,i)=>sheen.addColorStop(brush.sheen.stops[i],color));
    c.globalAlpha=168/255;stroke(mark,sheen);c.globalAlpha=1;
  }
  if(energy>0){
    c.translate(px,py);c.scale(32,32);c.globalAlpha=energy*.49;c.fillStyle=light;
    c.beginPath();c.arc(0,0,1,0,Math.PI*2);c.fill();
  }
  c.restore();
}

for(let i=0;i<cols*rows;i++){
  const ms=i*1000/fps;
  function ramp(name) {
    const [a,b]=design.timers[name],x=Math.max(0,Math.min(1,(ms-a)/(b-a)));
    return x*x*(3-2*x);
  }
  drawRibbon(ramp('appear')*(1.29-.28*ramp('open')),ramp('write')*2,
    ramp('flap'),ramp('sweep'),1-ramp('energy'));
  dest.drawImage(cell,(i%cols)*w,Math.floor(i/cols)*h);
  if(i===first) {
    sky.fillStyle=design.background;sky.fillRect(0,0,1920,1080);
    glow(606,397,378,306,brush.violet,.41);
    glow(688,322,325,270,brush.sea,.35);
    sky.drawImage(cell,960-w/2,540-h/2);
    fs.writeFileSync(path.join(__dirname,'spark.png'),cell.toBuffer('image/png'));
    fs.writeFileSync(path.join(__dirname,'launch.png'),opening.toBuffer('image/png'));
  }
}
const hash=x=>crypto.createHash('sha256').update(x).digest('hex');
const bytes=sheet.toBuffer('image/webp',97);
const meta={cols,rows,w,h,fps,first,source:hash(JSON.stringify(design)),sha256:hash(bytes)};
fs.writeFileSync(path.join(__dirname,'ribbon.webp'),bytes);
fs.writeFileSync(path.join(__dirname,'ribbon.json'),JSON.stringify(meta,null,2)+'\n');
console.log('Built',cols*rows,'ribbon frames in',bytes.length,'bytes');
