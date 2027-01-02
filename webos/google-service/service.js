'use strict';

// Keep each Luna call open until its asynchronous work is finished. The LG
// service manager holds an activity per call and can reclaim us between polls.
const Service = require('webos-service');
const service = new Service(require('./package.json').name);
const api = require('./account')(require('./http'), require('./vault')('/media/internal'));
const failures = new Set(['expired','storage','private','duplicates','size','invalid','network',
  'missing','denied','start','timeout','declined','different','conflict']);
function safe(code) { return failures.has(code) ? code : 'network'; }

Object.keys(api).forEach(method => {
  service.register(method, async message => {
    const payload = message.payload || {};
    let result;
    if (!/^uk\.plexpoint\.simplytv(?: [0-9]+)?$/.test(message.sender || '')) {
      result = {error:'caller'};
    } else if (method !== 'ping' && method !== 'area' && !/^[a-f0-9]{64}$/.test(payload.slot || '')) {
      result = {error:'storage'};
    } else {
      try {
        const value = await api[method](payload);
        if (method === 'restore') {
          if (value.issue) value.issue = safe(value.issue);
          if (value.libraryIssue) value.libraryIssue = safe(value.libraryIssue);
        }
        result = {data:value};
      } catch (e) {
        result = {error:safe(e.message)};
      }
    }
    // Error responses expose only a fixed code. Never echo parameters, OAuth
    // responses, upstream URLs, HTTP headers or exception text.
    message.respond(Object.assign({returnValue:true},result));
  });
});
