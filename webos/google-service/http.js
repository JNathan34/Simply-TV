'use strict';

const fs = require('fs');
const path = require('path');
const {promisify} = require('util');
const https = require('https');
const {URL} = require('url');
const querystring = require('querystring');
const relay = 'simply-tv-signin.jacobnathan1718.workers.dev';
let roots;

async function trust() {
  if (!roots) roots = await promisify(fs.readFile)(path.join(__dirname, 'roots.pem'), 'utf8');
  return roots;
}

// Never forward a bearer, grant or device code across redirects. No caller
// can choose an upstream host. Error bodies never propagate to Luna or logs.
async function request(url, params, bearer, limit, upload) {
  const target = new URL(url);
  const area = target.hostname === relay && target.pathname === '/area';
  const post = target.hostname === relay && !area;
  if (target.protocol !== 'https:' || target.port || target.username || target.password ||
      (area ? bearer || Object.keys(params).length : post ? bearer || !/^\/(start|token|refresh)$/.test(target.pathname) :
        !bearer || !['www.googleapis.com','openidconnect.googleapis.com'].includes(target.hostname))) {
    throw Error('invalid');
  }
  const data = querystring.stringify(params);
  const headers = {Accept:'application/json', 'Cache-Control':'no-store'};
  if (post) {
    headers['Content-Type'] = 'application/x-www-form-urlencoded';
    headers['Content-Length'] = Buffer.byteLength(data);
  } else if (bearer) headers.Authorization = 'Bearer ' + bearer;
  if (upload) {
    headers['Content-Length'] = Buffer.byteLength(upload.body);
    headers['Content-Type'] = upload.id ? 'application/json; charset=UTF-8' :
      'multipart/related; boundary='+upload.boundary;
    if (upload.id) headers['If-Match'] = upload.etag;
  }
  const options = {
    method:upload ? (upload.id ? 'PUT' : 'POST') : post ? 'POST' : 'GET', hostname:target.hostname,
    path:target.pathname + (!post && data ? '?' + data : ''), headers,
    ca:await trust(), rejectUnauthorized:true
  };
  return new Promise((resolve, reject) => {
    let done = false;
    const req = https.request(options, response => {
      const status = response.statusCode;
      response.on('error', () => fail('network'));
      response.on('aborted', () => fail('network'));
      if (status >= 300 && status < 400) return fail('network');
      if (!post && status === 401) return fail('expired');
      if (!post && status === 403) return fail('denied');
      if (!post && status === 404) return fail('missing');
      if (upload && (status === 409 || status === 412)) return fail('conflict');
      if ((!post && status !== 200) || status >= 500) return fail('network');
      if (Number(response.headers['content-length']) > limit) return fail('invalid');
      let size = 0;
      const parts = [];
      response.on('data', chunk => {
        if ((size += chunk.length) > limit) return fail('invalid');
        parts.push(chunk);
      });
      response.on('end', () => {
        if (done) return;
        let result;
        try { result = JSON.parse(Buffer.concat(parts).toString('utf8')); }
        catch (_) { return fail('invalid'); }
        if (!result || typeof result !== 'object' || Array.isArray(result) ||
            (status !== 200 && !result.error)) return fail('invalid');
        done = true;
        clearTimeout(timer);
        resolve(result);
      });
    });
    function fail(code) {
      if (done) return;
      done = true;
      clearTimeout(timer);
      req.abort();
      reject(Error(code));
    }
    const timer = setTimeout(() => fail('network'), 15000);
    req.on('error', () => fail('network'));
    req.end(upload ? upload.body : post ? data : undefined);
  });
}

module.exports = {
  area: () => request('https://' + relay + '/area', {}, null, 1024),
  post: (method, form) => request('https://' + relay + '/' + method, form, null, 65536),
  get: (url, query, access, limit) => request(url, query, access, limit || 65536),
  upload: (file, access) => {
    const path = file.id ? 'v2/files/'+file.id : 'v3/files';
    const query = file.id ? {uploadType:'media',fields:'id,version'} :
      {uploadType:'multipart',ignoreDefaultVisibility:'true',fields:file.fields};
    return request('https://www.googleapis.com/upload/drive/'+path,query,access,65536,file);
  },
  trust
};
