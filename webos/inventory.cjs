// Optional, one-time Connect SDK app list for the target TV. No pairing key is saved.
'use strict';
const path=require('node:path'),fs=require('node:fs');
const WebSocket=require('ws');
const host=process.argv[2], out=process.argv[3];
const controls=process.argv.includes('--tv-controls');
const builtIn=new Set(['livetv','recordings','scheduler','miracast','camera','tvuserguide'].map(id=>'com.webos.app.'+id));
if(!host || !out || require('node:net').isIPv4(host)===false || !/^(192\.168\.|10\.|172\.(1[6-9]|2\d|3[01])\.)/.test(host)) throw Error('Specify a local TV IPv4 and a local output directory');
const ws=new WebSocket('ws://'+host+':3000',{handshakeTimeout:5000});
let complete=false;
const deadline=setTimeout(()=>stop('Timed out waiting for TV.'),90000);
function stop(reason) {
  clearTimeout(deadline);complete=true;
  if(reason){console.log(reason);process.exitCode=1;}
  ws.close();
}
ws.on('error',e=>{if(!complete)stop('LG socket unavailable '+(e.code||'connection error'));});
ws.on('close',()=>{if(!complete)stop('The TV closed the connection.');});
ws.on('open',()=>ws.send(JSON.stringify({
  type:'register',id:'pair',payload:{pairingType:'PROMPT',forcePairing:false,manifest:{
    manifestVersion:1,appVersion:'1.0',permissions:['READ_INSTALLED_APPS']
  }}
})));

let apps,points,fetching=false;
const get=(id,method)=>ws.send(JSON.stringify({id,type:'request',uri:'ssap://com.webos.applicationManager/'+method,payload:{}}));
ws.on('message',raw=>{
  const msg=JSON.parse(raw),data=msg.payload||{};
  if(msg.type==='error' && msg.id!=='points') return stop('TV declined '+msg.id+' ('+String(msg.error).split(' ')[0].replace(/[^\d]/g,'')+')');
  if(msg.type==='registered'){
    console.log('TV approved app inventory.');
    get('apps','listApps');get('points','listLaunchPoints');
  }else if(msg.id==='pair') console.log('Confirm the pairing prompt on the TV.');
  else if(msg.id==='apps') apps=data.apps;
  else if(msg.id==='points') points=data.launchPoints||[];
  if(!fetching && Array.isArray(apps) && points) {
    fetching=true;
    collect().then(()=>stop(),()=>stop('Could not build the local icon inventory.'));
  }
});
async function collect(){
  // webOS can omit built-in TV functions from the launcher. Only request
  // artwork for those exact controls, never import the rest of the system list.
  const items=apps.filter(a=>(controls?builtIn.has(a.id):a.visible!==false && a.launchable!==false) && a.title &&
    !a.locked && !a.removableBookmark && !/bookmark|shortcut|^uk\.plexpoint\.simplytv/.test(a.id) &&
    /^[\w.-]{1,128}$/.test(a.id) && !/:\/\//.test(a.title));
  const dest=path.join(out,'icons');fs.mkdirSync(dest,{recursive:true});
  const output=items.map(a=>({id:a.id,name:String(a.title).slice(0,64)}));
  const queue=items.map((_,i)=>i);
  async function worker(){
    while(queue.length) {
      const index=queue.shift(),a=items[index],row=output[index];
      const choices=[...points.filter(p=>p.id===a.id),a];
      const urls=new Set();
      for(const p of choices) {
        if(/^#[0-9a-f]{6}$/i.test(p.iconColor)) row.color=p.iconColor;
        for(const k of ['extraLargeIcon','largeIcon','mediumLargeIcon','icon','miniicon']) {
          const str=p[k];if(!str||typeof str!=='string'||!/^(?:\/|https?:\/\/)/i.test(str))continue;
          try {
            const url=new URL(str,'http://'+host+':3000');
            if(url.hostname!==host || url.username || url.password || !['','80','443','3000','3001'].includes(url.port))continue;
            if(!/\.png$|\.webp$|\.jpe?g$/i.test(url.pathname))continue;
            urls.add('http://'+host+':3000'+url.pathname);
          } catch(_) {}
        }
      }
      for(const url of urls) {
        try {
          const res=await fetch(url,{redirect:'error',signal:AbortSignal.timeout(3200)});
          if(!res.ok || +res.headers.get('content-length')>2000000) continue;
          const bytes=Buffer.from(await res.arrayBuffer());
          const ext=bytes.subarray(0,8).toString('hex')==='89504e470d0a1a0a'?'png':bytes.subarray(0,3).toString('hex')==='ffd8ff'?'jpg':bytes.subarray(8,12).toString()==='WEBP'?'webp':null;
          if(!ext || bytes.length>2000000)continue;
          row.icon=a.id+'.'+ext;
          fs.writeFileSync(path.join(dest,row.icon),bytes);break;
        } catch(_) {}
      }
    }
  }
  await Promise.all(Array.from({length:5},worker));
  fs.writeFileSync(path.join(out,'apps.json'),JSON.stringify(output,null,2));
  console.log('Received '+output.length+(controls?' TV controls':' visible apps')+' and '+output.filter(t=>t.icon).length+' icons.');
}
