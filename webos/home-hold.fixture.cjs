// Appended to the upstream controller fixture by home-hold.test.py.
const simply = 'uk.plexpoint.simplytv';
function capture(destination=simply,rejectPanel=false) {
  targetNow.id=destination;
  const calls=[];
  const c=controller({luna(uri,p,cb) {
    if (uri.endsWith('/launch')) calls.push(JSON.parse(JSON.stringify(p)));
    if (rejectPanel && p.id===simply+'.panel') {cb({payload:{returnValue:false}});return true;}
  }});
  return {c,calls};
}
test('hold and tap reach the chosen app exactly once with different actions',()=>{
  const {c,calls}=capture();
  c.foreground(simply);
  assert(c.workers[0].writes.includes('H'));
  relayLine(c,'HOME_HOLD');
  c.advance(750);
  relayLine(c,'HOME');
  c.advance(1000);
  assert.deepEqual(calls,[
    {id:simply,params:{simplyTVAction:'quickSettings'}},
    {id:simply}
  ]);
});
test('only Simply TV gets the extra action and deferred taps',()=>{
  const {c,calls}=capture('other.app');
  assert(!c.workers[0].writes.includes('H'));
  relayLine(c,'HOME');
  targetNow.id=simply;
  c.advance(1500);
  assert(c.workers[0].writes.includes('H'));
  targetNow.id='other.app';
  c.advance(1500);
  assert(c.workers[0].writes.includes('h'));
  relayLine(c,'HOME_HOLD');
  assert.deepEqual(calls,[{id:'other.app'},{id:'other.app'}]);
  targetNow.id=null;
  c.advance(1500);
  relayLine(c,'HOME_HOLD');
  assert.equal(calls.length,2);
});
test('IR keeps its normal delay and pending IR is cancelled by Magic Home',()=>{
  const {c,calls}=capture();
  relayLine(c,'IRHOME');
  c.advance(699);
  assert.equal(calls.length,0);
  c.advance(1);
  relayLine(c,'IRHOME');
  relayLine(c,'HOME_HOLD');
  c.advance(1000);
  assert.deepEqual(calls,[{id:simply},{id:simply+'.panel'}]);
});
test('watchdog, stop and exited relay each suppress a hold',()=>{
  for(const reason of ['watchdogKill','exited','reason','stop']) {
    const {c,calls}=capture();
    if(reason==='stop') { c.command('stop'); c.advance(1000); }
    else c.workers[0][reason]=1;
    relayLine(c,'HOME_HOLD');
    assert(!calls.some(x=>x.id.startsWith(simply)));
  }
});
if(!wakeIntro) test('standby correction uses the fast wake timer and a normal launch',()=>{
  const {c,calls}=capture();
  c.advance(60000);
  c.foreground(simply);
  c.power({state:'Active Standby'});
  c.advance(2000);
  c.power({state:'Active'});
  c.foreground('com.webos.app.home');
  c.advance(400);
  assert.equal(calls.length,0);
  c.advance(600);
  assert.deepEqual(calls,[{id:simply}]);
});

if(wakeIntro) {
  const prepare={state:'Active Standby',processing:'Prepare Power On',onOff:'on'};
  const asleep={state:'Active Standby'},active={state:'Active'};
  test('2021 OLED requests the intro before Screen On, once per wake',()=>{
    const {c,calls}=capture();
    c.advance(60000);
    c.foreground(simply);
    c.power({state:'Active',processing:'Request Power Off',onOff:'off'});
    c.power(asleep);
    c.advance(12000);
    assert.equal(calls.length,0);
    c.power(prepare);
    assert.equal(calls.length,1);
    assert.equal(calls[0].id,simply);
    assert.equal(calls[0].params.simplyTVAction,'wake');
    assert(calls[0].params.wakeId);
    c.power(prepare);
    c.advance(136);
    c.power({...prepare,processing:'LastInput Ready'});
    c.advance(23);
    c.power({...prepare,processing:'Screen On'});
    c.advance(84);
    c.power(active);
    c.power(active);
    c.foreground(simply);
    c.advance(8000);
    assert.equal(calls.length,1);
    c.power(asleep);c.advance(3000);c.power(active);
    assert.equal(calls.length,2);
    assert.notEqual(calls[0].params.wakeId,calls[1].params.wakeId);
  });
  test('no LG Home required, no launch on screensaver, reconnect or later input change',()=>{
    const {c,calls}=capture();
    c.advance(60000);
    c.foreground('com.webos.app.hdmi1');
    c.power(active);c.power({state:'Screen Saver'});
    c.power({state:'Active',processing:'Screen On'});c.power(active);
    c.reset();c.power(active);c.advance(3500);
    assert.equal(calls.length,0);
    c.power({state:'Suspend'});c.advance(3000);c.power(active);
    assert.equal(calls.length,1);
    assert.equal(calls[0].params.simplyTVAction,'wake');
    c.foreground(simply);c.advance(500);
    c.foreground('com.webos.app.hdmi1');c.advance(8000);
    assert.equal(calls.length,1);
  });
  test('early explicit refusal retries at Active exactly once with the same wake ID',()=>{
    targetNow.id=simply;
    const requests=[];
    const c=controller({luna(uri,p,cb){
      if(!uri.endsWith('/launch'))return;
      requests.push(p.params.wakeId);
      cb({payload:{returnValue:false}});
      return true;
    }});
    c.advance(60000);
    c.power(asleep);c.power(prepare);c.power(prepare);c.power(active);c.power(active);
    c.advance(7000);
    assert.equal(requests.length,2);
    assert.equal(requests[0],requests[1]);
  });
  test('disabled, stopped or switched helpers do not open Simply TV on wake',()=>{
    for(const off of ['disabled','stopped','switched']){
      targetNow.id=simply;
      const c=controller({homeInitiallyOff:off==='disabled'});
      c.advance(10000);
      c.power(asleep);
      if(off==='stopped')c.command('stop');
      if(off==='switched')targetNow.id='other.app';
      c.power(prepare);c.power(active);c.advance(5000);
      assert.equal(c.launches.length,0);
    }
  });
}

test('an external hold opens only the transparent window and a tap still goes home',()=>{
  const {c,calls}=capture();
  c.foreground('netflix');
  relayLine(c,'HOME_HOLD');
  c.advance(750);
  relayLine(c,'HOME');
  assert.deepEqual(calls,[{id:simply+'.panel'},{id:simply}]);
});
test('missing overlay falls back once to the launcher panel',()=>{
  const {c,calls}=capture(simply,true);
  c.foreground('cdp-30');
  relayLine(c,'HOME_HOLD');
  assert.deepEqual(calls,[{id:simply+'.panel'},{id:simply,params:{simplyTVAction:'quickSettings'}}]);
});
