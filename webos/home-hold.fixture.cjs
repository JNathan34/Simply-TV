// Appended to the upstream controller fixture by home-hold.test.py.
const simply = 'uk.plexpoint.simplytv';
function capture(destination=simply) {
  targetNow.id=destination;
  const calls=[];
  const c=controller({luna(uri,p) {
    if (uri.endsWith('/launch')) calls.push(JSON.parse(JSON.stringify(p)));
  }});
  return {c,calls};
}
test('hold and tap reach the chosen app exactly once with different actions',()=>{
  const {c,calls}=capture();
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
  assert.deepEqual(calls,[{id:simply},{id:simply,params:{simplyTVAction:'quickSettings'}}]);
});
test('watchdog, stop and exited relay each suppress a hold',()=>{
  for(const reason of ['watchdogKill','exited','reason','stop']) {
    const {c,calls}=capture();
    if(reason==='stop') { c.command('stop'); c.advance(1000); }
    else c.workers[0][reason]=1;
    relayLine(c,'HOME_HOLD');
    assert(!calls.some(x=>x.id===simply));
  }
});
test('standby correction uses the fast wake timer and a normal launch',()=>{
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
