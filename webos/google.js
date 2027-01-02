'use strict';

// The web app sees profile details and backup results. The installed LG
// service owns device codes, Google grants, HTTPS requests and backup checks.
(function (host) {
  const service = 'luna://uk.plexpoint.simplytv.google';
  const key = 'simply.tv.google.profiles.v1';
  const messages = {
    unavailable:'Google sign-in needs the Simply TV service installed on your LG TV.',
    network:'Couldn’t reach Google. Check your TV’s internet connection and try again.',
    start:'Google couldn’t start sign-in. Try again in a moment.',
    timeout:'The code expired. Try again to get a new code.',
    declined:'Access was declined. You can try again or continue without signing in.',
    storage:'Your TV couldn’t save this profile. Check available storage and try again.',
    expired:'Please sign in to Google again to reconnect this profile.',
    different:'Choose the same Google account as your TV profile. No changes were saved.',
    denied:'Check Google permissions for your Simply TV profile.',
    invalid:'Simply TV couldn’t read this backup.',
    private:'Keep Simply TV backups private in My Drive. Check file sharing and try again.',
    duplicates:'Check My Drive for duplicate Simply TV backups.',
    size:'This backup is too large for the TV.',
    conflict:'The backup changed or confirmation expired. Check Drive again before saving.',
    missing:'Your backup changed. Check Drive again.',
    cancelled:'Sign-in cancelled.'
  };
  function failure(code) {
    if (!Object.prototype.hasOwnProperty.call(messages,code)) code = 'unavailable';
    const error = Error(messages[code]);
    error.code = code;
    return error;
  }
  function freshSlot() {
    const bytes = new Uint8Array(32);
    host.crypto.getRandomValues(bytes);
    return Array.from(bytes, v => v.toString(16).padStart(2,'0')).join('');
  }

  let state = {active:'', accounts:[]};
  try {
    const saved = JSON.parse(host.localStorage.getItem(key));
    const valid = value => typeof value === 'string' && /^[a-f0-9]{64}$/.test(value);
    if (saved && Array.isArray(saved.accounts) &&
        saved.accounts.every(a => valid(a.slot) && a.user && valid(a.user.id))) state = saved;
  } catch (_) {}

  function commit(active,accounts) {
    const next = {active,accounts};
    try { host.localStorage.setItem(key, JSON.stringify(next)); }
    catch (_) { throw failure('storage'); }
    state = next;
  }
  const find = id => state.accounts.find(a => a.user.id === id);
  const current = () => {
    const entry = find(state.active);
    return entry ? Object.assign({},entry.user) : null;
  };
  const profiles = () => state.accounts.map(a => Object.assign({},a.user));

  let generation = 0, prepared = null;
  const pending = new Set();
  function cancel() {
    prepared = null;
    ++generation;
    for (const abort of Array.from(pending)) abort();
  }
  function perform(executor, cancellable = true) {
    return new Promise((resolve,reject) => {
      let stop;
      function finish(result,error) {
        pending.delete(abort);
        if (error) reject(error);
        else resolve(result);
      }
      function abort() {
        finish(null,failure('cancelled'));
        if (stop) stop();
      }
      if (cancellable) pending.add(abort);
      try { stop = executor(finish); }
      catch (_) { finish(null,failure('unavailable')); }
    });
  }
  function call(method,parameters) {
    return perform(finish => {
      const timer = setTimeout(() => finish(null,failure('network')),
        ['restore','uploads','subscriptions','prepareBackup','backupLayout'].includes(method) ? 120000 : 40000);
      const done = (result,error) => { clearTimeout(timer); finish(result,error); };
      try {
        const request = host.webOS.service.request(service, {
          method, parameters,
          onSuccess:reply => done(reply.data, reply.error && failure(reply.error)),
          onFailure:() => done(null,failure('unavailable'))
        });
        return () => {
          clearTimeout(timer);
          if (request && request.cancel) request.cancel();
        };
      } catch (_) { done(null,failure('unavailable')); }
    }, method !== 'remove');
  }
  function wait(ms) {
    return perform(done => {
      const timer = setTimeout(done,ms);
      return () => clearTimeout(timer);
    });
  }
  function remove(slot) {
    // Forget the key locally even if a disconnected service cannot clean up.
    return call('remove',{slot}).catch(() => {});
  }
  function switchTo(id) {
    if (id && !find(id)) throw failure('expired');
    cancel();
    commit(id || '',state.accounts);
    return current();
  }
  function signOut(id = state.active) {
    const entry = find(id);
    if (!entry) return Promise.resolve();
    cancel();
    commit(state.active === id ? '' : state.active,state.accounts.filter(a => a !== entry));
    return remove(entry.slot);
  }
  async function query(method,entry,extra) {
    if (!entry || entry.user.expired) throw failure('expired');
    const run = generation;
    try {
      const result = await call(method,Object.assign({slot:entry.slot,id:entry.user.id},extra));
      if (run !== generation) throw failure('cancelled');
      return result;
    } catch (e) {
      if (e.code === 'expired' && state.accounts.includes(entry)) {
        entry.user.expired = true;
        commit(state.active,state.accounts);
      }
      throw e;
    }
  }
  async function backup(entry) {
    if (!entry) throw failure('expired');
    const user = entry.user;
    const result = {user:Object.assign({},user),drive:user.drive,layout:null,library:[],error:'',libraryError:''};
    if (!user.drive) return result;
    const data = await query('restore',entry);
    result.layout = data.layout;
    result.library = data.library;
    if (data.issue) result.error = failure(data.issue).message;
    if (data.libraryIssue) result.libraryError = failure(data.libraryIssue).message;
    return result;
  }
  async function signIn(onStatus,options = {}) {
    cancel();
    const run = generation;
    const slot = freshSlot();
    let accepted = false;
    function check() { if (run !== generation) throw failure('cancelled'); }
    function status(event) { if (onStatus) onStatus(event); check(); }
    try {
      status({step:'loading'});
      const start = await call('start',{slot,youtube:!!options.youtube,id:options.id || ''});
      check();
      status({step:'scan',url:start.url,code:start.code,qrUrl:start.qrUrl,expiresAt:start.expiresAt});
      let delay = start.wait, user;
      while (!user) {
        await wait(Math.min(delay,Math.max(0,start.expiresAt - Date.now())));
        check();
        if (Date.now() >= start.expiresAt) throw failure('timeout');
        const result = await call('poll',{slot});
        check();
        user = result.user;
        delay = result.wait;
      }
      const entry = {slot,user};
      status({step:'checking'});
      let result;
      try { result = await backup(entry); }
      catch (e) {
        if (e.code === 'expired' || e.code === 'cancelled') throw e;
        // Google authenticated the account even if Drive is temporarily down.
        result = {user, drive:user.drive,layout:null,library:[],error:e.message};
      }
      check();
      const previous = find(user.id);
      const accounts = state.accounts.filter(a => a !== previous);
      accounts.push(entry);
      commit(user.id,accounts);
      accepted = true;
      if (previous) remove(previous.slot);
      return result;
    } finally {
      if (!accepted) remove(slot);
    }
  }

  async function prepareBackup() {
    prepared = null;
    const entry = find(state.active);
    const result = await query('prepareBackup',entry);
    prepared = {entry,version:result.version,expires:Date.now()+120000};
    return result;
  }
  // Only the explicit confirmation button calls this. A profile change,
  // cancellation, timeout or failed upload requires a new Drive check.
  async function backupLayout(layout,version) {
    const review = prepared;
    prepared = null;
    if (!review || review.entry!==find(state.active) || review.version!==version ||
        Date.now()>=review.expires) throw failure('conflict');
    return query('backupLayout',review.entry,{layout,version,confirmed:true});
  }

  host.GoogleTV = {
    signIn, signOut, cancel, switchTo, current, profiles, prepareBackup, backupLayout,
    ping:() => call('ping',{}),
    area:() => call('area',{}),
    restore:() => backup(find(state.active)),
    subscriptions:() => query('subscriptions',find(state.active)),
    uploads:channels => query('uploads',find(state.active),{channels:channels.slice(0,10).map(c => ({id:c.id,name:c.name}))})
  };
})(window);
