// Inserted into the local Home Helper controller. The 2021 OLED reports
// Active Standby / Prepare Power On / on before it turns on the panel.
// A normal Screen On, network reconnect or boot-time Active is not a wake.
var simplyCycle = null;
function simplyPower(p, power, wakingInput) {
  if (!p || stopping || stopRequested) return;
  if (p.onOff === 'off' || (p.onOff !== 'on' &&
      (p.state === 'Active Standby' || p.state === 'Suspend'))) {
    simplyCycle = {id:String(Date.now()), asleep:true, sent:false, retry:false};
    return;
  }
  var early = p.state === 'Active Standby' && p.onOff === 'on' &&
    p.processing === 'Prepare Power On';
  var active = power.settledActive && (power.resumed || wakingInput);
  if (!early && !active) return;
  if (!simplyCycle) {
    if (!active) return;
    simplyCycle = {id:String(Date.now()), asleep:true, sent:false, retry:false};
  }
  var cycle = simplyCycle;
  if (!cycle.asleep) return;
  if (active) cycle.asleep = false;
  if (cycle.sent && !(active && cycle.retry)) return;
  if (target() !== 'uk.plexpoint.simplytv' || !homeControl.enabled() ||
      (!ready && !waitingForPower) || visitingLG || launching ||
      liveStop(false)) return;
  cycle.sent = true;
  cycle.retry = false;
  launching = true;
  log({event:'simply-wake', phase:early ? 'preparing' : 'active'});
  launchHome('simply-wake', function (ok) {
    launching = false;
    // Only a definite rejection during Prepare permits one Active retry.
    // Never race an unacknowledged launch or repeat a successful opening.
    cycle.retry = early && !ok && !homeLaunchUnknown;
    log({event:'simply-wake-result', ok:ok});
  }, false, cycle);
}
