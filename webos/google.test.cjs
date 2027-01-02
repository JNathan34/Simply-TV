'use strict';

// No Google credentials, TV, network or real Drive is used in these tests.
const assert = require('node:assert/strict');
const {test} = require('node:test');
const vm = require('node:vm');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');
const {execFileSync} = require('node:child_process');
const account = require('./google-service/account');
const vault = require('./google-service/vault');
const drive = require('./google-service/drive');
const app = fs.readFileSync(path.join(__dirname,'google.js'),'utf8');
const service = fs.readFileSync(path.join(__dirname,'google-service/service.js'),'utf8');
const driveScope = 'https://www.googleapis.com/auth/drive.file';
const youtubeScope = 'https://www.googleapis.com/auth/youtube.readonly';
const sha = (s, enc='hex') => crypto.createHash('sha256').update(s).digest(enc);
const id = sha('plexpoint-tv-v1:viewer');
const channel = 'UC' + 'a'.repeat(22);
const owner = sha('Simply TV Library\n'+id, 'base64url');
const writer = 'a'.repeat(32);
const slot = '1'.repeat(64);
const layout = {format:1, saved:1770000000000, layout:{theme:1,clock12:false}};
const library = {format:1, writer, account:owner, choices:[]};
const file = {id:'layout-id', ownedByMe:true, shared:false, trashed:false, mimeType:'application/json',
  version:'1', size:'2048', appProperties:{simplyTvLayout:'1'}};
const lib = {...file, id:'library-id', appProperties:{simplyTvLibrary:'1',simplyTvWriter:writer}};
const code = {verification_url:'https://www.google.com/device', user_code:'ABCD EFGH',
  device_code:'private-device', interval:5, expires_in:900};
const tokens = {refresh_token:'private-refresh', access_token:'private-access',
  scope:driveScope + ' ' + youtubeScope};

function temporary(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(),'simply-google-'));
  t.after(() => fs.rmSync(dir,{recursive:true,force:true}));
  return dir;
}
function google() {
  return {
    subject:'viewer', requests:[],
    async trust(){},
    async post(method,form) {
      this.requests.push(method);
      if (method==='start') return code;
      if (method==='token') {
        assert.deepEqual(form,{device_code:code.device_code});
        return tokens;
      }
      assert.equal(method,'refresh');
      assert.equal(form.refresh_token,tokens.refresh_token);
      return {access_token:tokens.access_token};
    },
    async get(url,query,access) {
      assert.equal(access,tokens.access_token);
      if (url==='https://openidconnect.googleapis.com/v1/userinfo')
        return {name:'  Simply  Viewer ', sub:this.subject, picture:'https://lh3.googleusercontent.com/me'};
      if (url==='https://www.googleapis.com/drive/v3/files') {
        assert.equal(query.spaces,'drive');
        assert.match(query.q,/trashed = false and appProperties has/);
        return {files:[query.q.includes("key='simplyTvLayout'") ? file : lib]};
      }
      if (url.endsWith('/layout-id')) return layout;
      if (url.endsWith('/library-id')) return library;
      if (url.endsWith('/subscriptions')) {
        assert.equal(query.mine,'true');
        return {items:[{snippet:{resourceId:{channelId:channel},title:'Channel'}}]};
      }
      if (url.endsWith('/channels'))
        return {items:[{id:channel,contentDetails:{relatedPlaylists:{uploads:'UU' + 'a'.repeat(22)}}}]};
      assert.ok(url.endsWith('/playlistItems'));
      return {items:[{snippet:{title:'Episode', resourceId:{videoId:'test-video1'}, publishedAt:'2027-01-01T12:00:00Z'}},
        {snippet:{title:'Private video',resourceId:{videoId:'test-video2'}}}]};
    }
  };
}
function bridge(api,store,local = new Map()) {
  // Start a fresh Node service each time to model the LG idle timeout.
  const replies = [];
  function send(method,parameters,sender = 'uk.plexpoint.simplytv') {
    const methods = {};
    class Service { register(name,fn) { methods[name]=fn; } }
    vm.runInNewContext(service,{require:name => ({
      'webos-service':Service,'./package.json':{name:'uk.plexpoint.simplytv.google'},
      './account':account, './vault':() => store, './http':api
    })[name]});
    return new Promise((resolve,reject) => {
      methods[method]({sender,payload:parameters,respond(result) {
        replies.push(JSON.stringify(result)); resolve(result);
      }}).catch(reject);
    });
  }
  const window = {
    localStorage:{getItem:k=>local.get(k),setItem:(k,v)=>local.set(k,v)},
    crypto:crypto.webcrypto,
    webOS:{service:{request(url,options) {
      assert.equal(url,'luna://uk.plexpoint.simplytv.google');
      send(options.method,options.parameters).then(options.onSuccess,options.onFailure);
    }}}
  };
  vm.runInNewContext(app,{window,Date,setTimeout,clearTimeout});
  return {client:window.GoogleTV,send,replies,local};
}
function clock(t) {
  let time = 1770000000000;
  t.mock.method(Date,'now',()=>time);
  return ms => {time += ms;};
}

test('fresh service per request, TV sign-in, restore, YouTube, account switching and guest', async t => {
  const advance = clock(t);
  const storage = vault(temporary(t)), api = google();
  const {client,replies,local,send} = bridge(api,storage);
  assert.equal((await client.ping()).ready,true);
  assert.equal((await send('ping',{},'other.tv.app')).error,'caller');
  assert.equal((await send('ping',{},'uk.plexpoint.simplytv 123')).data.ready,true);
  const statuses = [];
  // Fast-forward each polling timer while keeping RPC timeouts real.
  const realSetTimeout = global.setTimeout;
  t.mock.method(global,'setTimeout',(cb,delay) => {
    if (delay < 40000) {advance(delay);return realSetTimeout(cb,0);}
    return realSetTimeout(cb,delay);
  });
  const browser = bridge(api,storage,local);
  const result = await browser.client.signIn(s=>statuses.push(s),{youtube:true});
  assert.deepEqual(statuses.map(s=>s.step),['loading','scan','checking']);
  assert.equal(statuses[1].qrUrl,code.verification_url);
  assert.equal(statuses[1].code,code.user_code);
  assert.equal(result.user.id,id);
  assert.equal(result.user.name,'Simply Viewer');
  assert.deepEqual(result.layout,layout);
  assert.deepEqual(result.library,[library]);
  const channels = await browser.client.subscriptions();
  assert.equal(channels[0].id,channel);
  const uploads = await browser.client.uploads(channels);
  assert.equal(uploads.length,1);
  assert.equal(uploads[0].name,'Episode');
  assert.deepEqual(api.requests,['start','token','refresh','refresh','refresh']);
  assert.doesNotMatch(JSON.stringify([replies,browser.replies,Array.from(local),statuses]),/private-|access_token|refresh_token|device_code/);
  const reloaded = bridge(api,storage,local).client;
  assert.equal(reloaded.current().id,id);
  api.subject = 'second';
  await assert.rejects(reloaded.signIn(null,{id}),{code:'different'});
  assert.equal(reloaded.current().id,id);
  const other = (await reloaded.signIn(null,{youtube:true})).user;
  assert.notEqual(other.id,id);
  assert.equal(reloaded.profiles().length,2);
  assert.equal(reloaded.switchTo(''),null);
  assert.equal(reloaded.switchTo(id).id,id);
  await reloaded.signOut();
  assert.equal(reloaded.current(),null);
  assert.equal(reloaded.profiles().length,1);
  reloaded.switchTo(other.id);
  api.post = async () => ({error:'invalid_grant'});
  await assert.rejects(reloaded.restore(),{code:'expired'});
  assert.equal(reloaded.current().expired,true);
});

test('OAuth polling waits, slows down, expires and declines',async t=>{
  const advance = clock(t);
  const store = vault(temporary(t));
  const responses = ['authorization_pending','slow_down','access_denied'];
  const connection = account({async post(method,params) {
    if (method==='start') return params.feature==='home' ? {error:'invalid_scope'} : code;
    return {error:responses.shift()};
  }},store);
  await connection.start({slot,youtube:true});
  assert.equal((await store.load(slot)).feature,'layout');
  assert.equal((await connection.poll({slot})).wait,5000);
  advance(5000);
  assert.equal((await connection.poll({slot})).wait,5000);
  advance(5000);
  assert.equal((await connection.poll({slot})).wait,10000);
  advance(10000);
  await assert.rejects(connection.poll({slot}),/declined/);
  advance(900000);
  await assert.rejects(connection.poll({slot}),/timeout/);
});

test('cancelling a QR prompt neither polls nor changes the active viewer',async t=>{
  const api = google();
  const {client} = bridge(api,vault(temporary(t)));
  await assert.rejects(client.signIn(s=>{if (s.step==='scan') client.cancel();}),{code:'cancelled'});
  assert.deepEqual(api.requests,['start']);
  assert.equal(client.current(),null);
});

test('private storage survives restart, rejects tampering and removes the encrypted record',async t=>{
  const dir = temporary(t);
  const store = vault(dir);
  await store.save(slot,tokens);
  const filename = path.join(dir,fs.readdirSync(dir)[0]);
  const data = fs.readFileSync(filename);
  assert.doesNotMatch(data.toString(),/private-|access_token|refresh_token/);
  assert.deepEqual(await vault(dir).load(slot),tokens);
  data[data.length-1] ^= 1;
  fs.writeFileSync(filename,data);
  await assert.rejects(store.load(slot),/expired/);
  await store.remove(slot);
  assert.deepEqual(fs.readdirSync(dir),[]);
});

test('Drive rejects ambiguous or unsafe files before downloading, validates Library owner',async()=>{
  for (const [files,issue] of [
    [[file,file],'duplicates'], [[{...file,shared:true}],'private'], [[{...file,ownedByMe:false}],'private'],
    [[{...file,size:65537}],'size'], [[{...file,appProperties:{}}],'invalid'],
    [[{...file,appProperties:{...file.appProperties,...lib.appProperties}}],'invalid']
  ]) {
    let downloads=0;
    const result = await drive(async (url,q)=>{
      if (q.alt) downloads++;
      return {files:q.q.includes('simplyTvLayout')?files:[]};
    },{id});
    assert.equal(result.issue,issue);
    assert.equal(downloads,0);
  }
  const api = google();
  const invalid = await drive((url,q)=>api.get(url,q,tokens.access_token),{id:'someone-else'});
  assert.equal(invalid.libraryIssue,'invalid');
  assert.deepEqual(invalid.layout,layout);
  assert.deepEqual(invalid.library,[]);
});

test('invalid QR targets and broad or missing permissions are refused',async t=>{
  const advance = clock(t);
  const store = vault(temporary(t));
  const api = google();
  const service = account(api,store);
  api.post = async()=>({...code,verification_url:'https://google.com.invalid/device'});
  await assert.rejects(service.start({slot}),/invalid/);
  for (const scope of [undefined, youtubeScope+' https://www.googleapis.com/auth/youtube']) {
    api.post = async method=>method==='start'?code:{...tokens,scope};
    await service.start({slot,youtube:true});
    advance(5000);
    const user = (await service.poll({slot})).user;
    assert.equal(user.youtube,false);
    assert.equal(user.drive,false);
    await assert.rejects(service.subscriptions({slot,id}),/denied/);
  }
});

test('build-time trust bundle generated from bundled Node roots', t=>{
  const dir = temporary(t);
  execFileSync(process.execPath,[path.join(__dirname,'google-roots.cjs'),dir]);
  assert.match(fs.readFileSync(path.join(dir,'roots.pem'),'utf8'),/BEGIN CERTIFICATE/);
});

test('only explicit weather requests fetch a coarse grid cell and guest can use it', async t=>{
  const api = google(), dir = temporary(t);
  let lookups = 0;
  api.area = async () => { lookups++; return {lat:43.7,lon:1.2,other:'unused'}; };
  const {client,local} = bridge(api,vault(dir));
  assert.equal(lookups,0);
  assert.deepEqual(await client.area(),{lat:43.7,lon:1.2});
  assert.equal(lookups,1);
  assert.equal(local.size,0);
  assert.deepEqual(fs.readdirSync(dir),[]);
  api.area = async () => ({lat:91,lon:5});
  await assert.rejects(client.area(),{code:'network'});
});

test('HTTPS relay, Google only, no redirects and bounded response bodies', async()=>{
  const calls = [];
  const EventEmitter = require('node:events');
  let status = 200, data = '{}';
  const https = {request(options,callback) {
    const req = new EventEmitter();
    req.abort = () => {};
    req.end = body => {
      calls.push({options,body});
      const response = Object.assign(new EventEmitter(),{statusCode:status,headers:{}});
      callback(response);
      response.emit('data',Buffer.from(data));
      response.emit('end');
    };
    return req;
  }};
  const module = {};
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'google-service/http.js'),'utf8'),{
    require:name => name === 'https' ? https : name === 'fs' ?
      {readFile:(file,enc,done)=>done(null,'test-bundle')} : require(name),
    Buffer,module,__dirname,setTimeout,clearTimeout
  });
  const api = module.exports;
  await api.area();
  await api.post('token',{device_code:'abc+def'});
  await api.get('https://www.googleapis.com/drive/v3/files',{spaces:'drive'},'token');
  assert.equal(calls[0].options.method,'GET');
  assert.equal(calls[0].options.path,'/area');
  assert.equal(calls[0].options.headers.Authorization,undefined);
  assert.equal(calls[0].body,undefined);
  assert.equal(calls[1].options.method,'POST');
  assert.equal(calls[1].options.headers.Authorization,undefined);
  assert.equal(calls[1].body,'device_code=abc%2Bdef');
  assert.equal(calls[2].options.method,'GET');
  assert.equal(calls[2].options.headers.Authorization,'Bearer token');
  assert.ok(calls.every(c=>c.options.rejectUnauthorized && c.options.ca==='test-bundle'));
  await assert.rejects(api.get('https://invalid.example.com',{},'token'), /invalid/);
  assert.equal(calls.length,3);
  status=302;
  await assert.rejects(api.post('token',{}),/network/);
  assert.equal(calls.length,4);
  status=200;data=' '.repeat(65537);
  await assert.rejects(api.post('token',{}),/invalid/);
  status=412;data='{}';
  await assert.rejects(api.upload({id:'layout-id',etag:'"file1"',body:data},'token'),/conflict/);
  assert.equal(calls.at(-1).options.method,'PUT');
  assert.equal(calls.at(-1).options.headers['If-Match'],'"file1"');
  status=200;
  await api.upload({boundary:'test',body:'{}',fields:'id'},'token');
  assert.equal(calls.at(-1).options.method,'POST');
  assert.match(calls.at(-1).options.path,/ignoreDefaultVisibility=true/);
});

test('manual upload only after confirmation, verified create and conditional replacement',async t=>{
  const advance = clock(t), api = google(), storage = vault(temporary(t));
  const user = {id,drive:true};
  await storage.save(slot,{user,refresh:tokens.refresh_token});
  const local = new Map([['simply.tv.google.profiles.v1',JSON.stringify({active:id,accounts:[{user,slot}]})]]);
  const {client} = bridge(api,storage,local);
  const writes=[];
  let remote=[], saved=layout;
  api.get=async (url,q)=>{
    if (url.endsWith('/files')) return {files:remote};
    if (url.includes('/drive/v2/')) return {id:file.id,version:remote[0].version,etag:'"private-file-etag"'};
    if (q.alt) return saved;
    return remote[0];
  };
  api.upload=async item=>{
    writes.push(item);
    remote=[{...file,version:String(writes.length)}];
    return remote[0];
  };
  await assert.rejects(client.backupLayout(layout,'new'),{code:'conflict'});
  const fresh=await client.prepareBackup();
  assert.equal(fresh.saved,0);
  assert.equal(writes.length,0);
  const host={};
  vm.runInNewContext(fs.readFileSync(path.join(__dirname,'layout.js'),'utf8'),{window:host,TextEncoder});
  const portable=host.TVLayout.encode(host.TVLayout.load());
  const created=await client.backupLayout(portable,fresh.version);
  assert.equal(writes.length,1);
  assert.match(writes[0].body,/"simplyTvLayout":"1"/);
  assert.match(writes[0].body,/Simply TV layout.json/);
  assert.ok(writes[0].body.includes(JSON.stringify(portable)));
  await assert.rejects(client.backupLayout(layout,fresh.version),{code:'conflict'});
  const existing=await client.prepareBackup();
  assert.equal(existing.saved,layout.saved);
  assert.equal(existing.version,created.version);
  await client.backupLayout(layout,existing.version);
  assert.equal(writes[1].etag,'"private-file-etag"');
  assert.equal(writes[1].body,JSON.stringify(layout));
  const changed=await client.prepareBackup();
  remote[0].version='3';
  await assert.rejects(client.backupLayout(layout,changed.version),{code:'conflict'});
  const duplicate=await client.prepareBackup();
  remote.push(file);
  await assert.rejects(client.backupLayout(layout,duplicate.version),{code:'duplicates'});
  remote.pop();
  const timed=await client.prepareBackup();
  advance(120001);
  await assert.rejects(client.backupLayout(layout,timed.version),{code:'conflict'});
  const cancelled=await client.prepareBackup();
  client.cancel();
  await assert.rejects(client.backupLayout(layout,cancelled.version),{code:'conflict'});
  const invalid=await client.prepareBackup();
  await assert.rejects(client.backupLayout({...layout,layout:{plexToken:'private'}},invalid.version),{code:'invalid'});
  const shared=await client.prepareBackup();
  remote[0].shared=true;
  await assert.rejects(client.backupLayout(layout,shared.version),{code:'private'});
  assert.equal(writes.length,2);
});
