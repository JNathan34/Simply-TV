'use strict';
// webOS can stop a JS service between any two calls. Each sign-in has a fresh
// random 256-bit key held by the app. Only the jailed service sees credentials.
// Removing a profile discards its key even if the TV cannot unlink its file.
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const {promisify} = require('util');
const read = promisify(fs.readFile), write = promisify(fs.writeFile);
const rename = promisify(fs.rename), unlink = promisify(fs.unlink);

module.exports = function vault(dir) {
  function location(slot) {
    if (typeof slot !== 'string' || !/^[a-f0-9]{64}$/.test(slot)) throw Error('storage');
    const id = crypto.createHash('sha256').update(slot).digest('hex');
    return path.join(dir, 'uk.plexpoint.simplytv.' + id);
  }
  async function remove(slot) {
    try { await unlink(location(slot)); } catch (e) { if (e.code !== 'ENOENT') throw Error('storage'); }
  }
  async function save(slot, record) {
    const file = location(slot);
    const temp = file + '.' + crypto.randomBytes(12).toString('hex');
    try {
      const nonce = crypto.randomBytes(12);
      const aes = crypto.createCipheriv('aes-256-gcm', Buffer.from(slot, 'hex'), nonce);
      const body = Buffer.concat([aes.update(JSON.stringify(record), 'utf8'), aes.final()]);
      await write(temp, Buffer.concat([nonce, aes.getAuthTag(), body]), {flag:'wx', mode:0o600});
      await rename(temp, file);
    } catch (_) {
      await unlink(temp).catch(() => {});
      throw Error('storage');
    }
  }
  async function load(slot) {
    try {
      const data = await read(location(slot));
      if (data.length < 29 || data.length > 65536) throw Error('expired');
      const aes = crypto.createDecipheriv('aes-256-gcm', Buffer.from(slot, 'hex'), data.slice(0, 12));
      aes.setAuthTag(data.slice(12, 28));
      return JSON.parse(Buffer.concat([aes.update(data.slice(28)), aes.final()]).toString('utf8'));
    } catch (_) { throw Error('expired'); }
  }
  async function ping() {
    const slot = crypto.randomBytes(32).toString('hex');
    await save(slot, {ok:true});
    try { if (!(await load(slot)).ok) throw Error('storage'); }
    finally { await remove(slot); }
    return {ready:true};
  }
  return {save, load, remove, ping};
};
