'use strict';
// Generate the parts of the Fire Stick UI that have no Android dependencies.
// This is deliberately a small allowlist of arithmetic methods, not a Java parser.
const fs = require('node:fs');
const path = require('node:path');
const source = name => fs.readFileSync(path.join(__dirname,'..',name+'.java'),'utf8');
function array(file,field) {
  const match=source(file).match(new RegExp('\\b'+field+'=\\{([^}]+)\\}'));
  if(!match) throw Error('Missing '+file+'.'+field);
  return JSON.parse('['+match[1]+']');
}
const nav=source('Navigation');
const methods=['settingsOffset','quick','moveTo','featuredTop','revealLift','columns','gridColumns','windowStart','smooth'];
let output="'use strict';\nconst Fire=(()=>{\n";
for(const name of methods) {
  const def=nav.match(new RegExp('static (?:int|float) '+name+'\\(([^)]*)\\)\\{'));
  if(!def) throw Error('Missing Navigation.'+name);
  let end=def.index+def[0].length, level=1;
  for(;level && end<nav.length;end++) {
    if(nav[end]==='{') level++;
    if(nav[end]==='}') level--;
  }
  // Retain Java integer division and reject unreviewed new divisions.
  const body=nav.slice(def.index+def[0].length,end)
    .replace(/\bint /g,'let ').replace('index/2','Math.floor(index/2)')
    .replace('index/cols','Math.floor(index/cols)').replace('(columns-1)/2','Math.floor((columns-1)/2)')
    .replace('SETTINGS_ROWS/2','Math.floor(SETTINGS_ROWS/2)');
  if(body.replace(/Math.floor\([^/]+\/\w+\)/g,'').includes('/')) throw Error('Check division in Navigation.'+name);
  output+='function '+name+'('+def[1].replace(/\b(?:float|int) /g,'')+'){'+body+'\n';
}
// The Android vector and the webOS path share the same 24-unit view box.
const socket=fs.readFileSync(path.join(__dirname,'../res/drawable/ethernet.xml'),'utf8');
const ethernet=socket.match(/android:pathData="([^"]+)"/);
if(!ethernet) throw Error('Missing Ethernet icon path');
const shared={
  intro:require('./intro-source.cjs')(source('SimplyIntro'),source('Screen')),
  ethernetPath:ethernet[1],
  quickControls:array('QuickLayout','CONTROLS'), quickActions:array('QuickSettings','ACTIONS'),
  quickIcons:array('QuickSettings','ICONS'),
  tabs:array('Navigation','NAMES'), widths:array('Navigation','WIDTH'),
  files:array('Wallpapers','FILES'), titles:array('Wallpapers','TITLES'),
  intervals:array('Wallpapers','INTERVALS'), minutes:array('SessionPolicy','MINUTES'),
  symbols:Object.fromEntries(Array.from(source('Symbols').matchAll(/case "([^"]+)":return "\\u([a-f0-9]+)"/g),m=>[m[1],m[2]]))
};
const sprite=require('./ribbon.json');
const hash=bytes=>require('node:crypto').createHash('sha256').update(bytes).digest('hex');
const ribbon=fs.readFileSync(path.join(__dirname,'ribbon.webp'));
if(sprite.source!==hash(JSON.stringify(shared.intro))||sprite.sha256!==hash(ribbon))
  throw Error('Rebuild the opening mark with node webos/render-ribbon.cjs');
shared.intro.sprite=sprite;
fs.writeFileSync(path.resolve(process.argv[2],'ribbon.webp'),ribbon);
output+='const SETTINGS_ROWS='+nav.match(/SETTINGS_ROWS=(\d+)/)[1]+';\nreturn Object.assign('+JSON.stringify(shared)+',{'+methods.join(',')+'});\n})();\n';
const file=path.resolve(process.argv[2],'fire.js');
fs.writeFileSync(file,output);
require(file);
