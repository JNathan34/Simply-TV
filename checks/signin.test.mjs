import test from 'node:test'
import assert from 'node:assert/strict'
import worker from '../signin/worker.mjs'

const limiter = {async limit() {return {success:true}}}
const env = {GOOGLE_TV_ID:'test-id', GOOGLE_TV_SECRET:'local-fake', NEW_CODES:limiter, EXCHANGES:limiter}
const call = (path,body,e=env,extra={})=>worker.fetch(new Request('https://example.test/'+path,{
  method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded','CF-Connecting-IP':'192.0.2.18',...extra},
  body,
}),e)
const code = {verification_url:'https://www.google.com/device',user_code:'CODE-TEST',device_code:'demo-device-code',expires_in:300}

test('public disclosure pages work without credentials and cannot receive sign-in data',async t=>{
  const spy=t.mock.method(globalThis,'fetch',async()=>{throw Error()})
  for (const path of ['/', '/privacy']) {
    const url='https://example.test'+path
    const r=await worker.fetch(new Request(url),{})
    assert.equal(r.status,200)
    const content=await r.text()
    assert.match(content,/Privacy policy/)
    assert.match(content,/Google Drive/)
    assert.match(content,/watchlist and likes/i)
    if(path==='/privacy'){
      assert.match(content,/Simply TV Library/)
      assert.match(content,/Sync watchlist and likes/)
      assert.match(content,/delete .*Simply TV layout\.json/)
    }
    assert.doesNotMatch(content,/<(?:form|input|script)|local-fake|test-id/i)
    assert.equal(await (await worker.fetch(new Request(url,{method:'HEAD'}),env)).text(),'')
    assert.equal((await worker.fetch(new Request(url+'?access_token=discard'),env)).status,404)
    assert.equal((await worker.fetch(new Request(url,{method:'POST'}),env)).status,404)
  }
  assert.equal(spy.mock.callCount(),0)
})

test('add the site-specific ownership meta only to the public home page', async()=>{
  const get=async (path,tag)=>(await worker.fetch(new Request('https://example.test/'+path),{...env,GOOGLE_SITE_VERIFICATION:tag})).text()
  const tag='v'.repeat(43)
  assert.ok((await get('',tag)).includes('name="google-site-verification" content="'+tag+'"'))
  assert.ok(!(await get('privacy', tag)).includes(tag))
  assert.ok(!(await get('',tag+'"><script>')).includes('<script>'))
})

test('weather accepts no parameters, rounds the local cell and never contacts Google',async t=>{
  const upstream=t.mock.method(globalThis,'fetch',async()=>{throw Error()})
  const area=(location,options={},suffix='')=>{
    const r=new Request('https://example.test/area'+suffix,options)
    Object.defineProperty(r,'cf',{value:location})
    return worker.fetch(r,{})
  }
  const geo={latitude:'48.1366',longitude:'-2.2171',city:'Example'}
  const ok=await area(geo)
  assert.match(ok.headers.get('cache-control'),/no-store/)
  assert.deepEqual(await ok.json(),{lat:48.1,lon:-2.2})
  for(const input of [{},undefined,{latitude:'bad',longitude:'33'},{latitude:'95',longitude:'3'}])
    assert.equal((await area(input)).status,404)
  assert.equal((await area(geo,{},'?ip=test')).status,404)
  assert.equal((await area(geo,{headers:{Authorization:'test'}})).status,400)
  assert.equal((await area(geo,{headers:{Origin:'https://example.org'}})).status,400)
  assert.equal(upstream.mock.callCount(),0)
})

test('four fixed scope sets and no secret on the verification request',async t=>{
  const seen=[]
  t.mock.method(globalThis,'fetch',async (url,init)=>{
    assert.equal(url,'https://oauth2.googleapis.com/device/code')
    assert.equal(init.redirect,'manual')
    assert.deepEqual([...init.body.keys()],['client_id','scope'])
    seen.push(init.body.get('scope'))
    return Response.json({...code, surprise:'never exposed'})
  })
  for(const feature of ['profile','layout','youtube','home']){
    const r=await call('start','feature='+feature)
    assert.match(r.headers.get('cache-control'),/no-store/)
    assert.deepEqual(await r.json(),{...code,interval:5})
  }
  assert.deepEqual(seen,['openid profile','openid profile https://www.googleapis.com/auth/drive.file','openid https://www.googleapis.com/auth/youtube.readonly',
    'openid profile https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/youtube.readonly'])
})

test('no open proxy, client override, browser requests or excessive post bodies',async t=>{
  const spy=t.mock.method(globalThis,'fetch',async()=>{throw Error()})
  for(const [path,body] of [['start','feature=music'],['start','feature=profile&scope=all'],['token','url=https://example.com'],
    ['token','device_code=12345678&device_code=abcdefgh'],['token','device_code=12345678&client_id=test'],
    ['start?secret=foo','feature=layout'],['start','a'.repeat(8193)],['refresh','refresh_token=secret%0Avalue'],
    ['other','feature=layout']])assert.ok((await call(path,body)).status>=400)
  assert.equal((await call('start','feature=layout',env,{Origin:'https://example.org'})).status,400)
  assert.equal((await call('start','feature=layout',{...env,GOOGLE_TV_ID:''})).status,503)
  assert.equal((await call('start','feature=layout',{...env,NEW_CODES:{limit:async()=>({success:false})}})).status,429)
  assert.equal(spy.mock.callCount(),0)
})

test('never follows an upstream redirect or reads tokens from it',async t=>{
  const spy=t.mock.method(globalThis,'fetch',async (url,init)=>{
    assert.equal(init.redirect,'manual')
    return Response.json({access_token:'discard'}, {status:307,headers:{Location:'https://example.org'}})
  })
  const r=await call('token','device_code=demo-device-code')
  assert.equal(r.status,502)
  assert.deepEqual(await r.json(),{error:'temporarily_unavailable'})
  assert.equal(spy.mock.callCount(),1)
})

test('device approval and refresh use the configured client and redact all other fields',async t=>{
  t.mock.method(globalThis,'fetch',async(url,{body})=>{
    assert.equal(url,'https://oauth2.googleapis.com/token')
    assert.equal(body.get('client_secret'),env.GOOGLE_TV_SECRET)
    assert.equal(body.get('client_id'),env.GOOGLE_TV_ID)
    assert.equal(body.get('grant_type'),body.has('device_code')?'urn:ietf:params:oauth:grant-type:device_code':'refresh_token')
    return Response.json({access_token:'access',expires_in:300,refresh_token:'demo-refresh',id_token:'discard',email:'discard'})
  })
  const approved=await call('token','device_code=demo-device-code')
  assert.deepEqual(await approved.json(),{access_token:'access',expires_in:300,refresh_token:'demo-refresh'})
  const refreshed=await call('refresh','refresh_token=demo-refresh')
  assert.deepEqual(await refreshed.json(),{access_token:'access',expires_in:300})
})

test('sanitises errors, rejects unrelated QR destinations, never leaks upstream bodies',async t=>{
  const queue=[{...code,verification_url:'https://google.com.example.test/'},{error:'authorization_pending',error_description:'secret'},
    {error:'secret'},null]
  t.mock.method(globalThis,'fetch',async()=>Response.json(queue.shift()))
  assert.equal((await call('start','feature=layout')).status,502)
  for(const error of ['authorization_pending','temporarily_unavailable','temporarily_unavailable']){
    assert.deepEqual(await (await call('token','device_code=demo-token')).json(),{error})
  }
})
