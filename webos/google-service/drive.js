'use strict';

const crypto = require('crypto');
const files = 'https://www.googleapis.com/drive/v3/files';
const layoutTag = 'simplyTvLayout', libraryTag = 'simplyTvLibrary';
const MB = 1024 * 1024;
const metadata = 'id,version,size,ownedByMe,shared,appProperties,mimeType,trashed';
const fields = 'nextPageToken,incompleteSearch,files('+metadata+')';

function checkFile(file, library) {
  if (!file || file.ownedByMe !== true || file.shared !== false || file.trashed !== false)
    throw Error('private');
  const tags = file.appProperties;
  if (!tags || tags[library ? libraryTag : layoutTag] !== '1' ||
      (library ? layoutTag : libraryTag) in tags ||
      file.mimeType !== 'application/json' || !/^[A-Za-z0-9_-]{4,256}$/.test(file.id || '') ||
      !/^\d{1,24}$/.test(file.version || '') ||
      (library && !/^[a-f0-9]{32}$/.test(tags.simplyTvWriter || ''))) throw Error('invalid');
  const size = Number(file.size);
  if (!Number.isSafeInteger(size) || size < 1 || size > (library ? MB : 65536)) throw Error('size');
  return {id:file.id, size, writer:tags.simplyTvWriter, version:file.id+'.'+file.version};
}

// Search by the app-private property, not by a user-controlled filename.
async function list(get, library) {
  const tag = library ? libraryTag : layoutTag;
  const query = {spaces:'drive', fields, pageSize:library ? 64 : 2,
    q:"trashed = false and appProperties has { key='" + tag + "' and value='1' }"};
  if (!library) query.orderBy = 'modifiedTime desc';
  const result = await get(files, query);
  if (result.incompleteSearch || !Array.isArray(result.files)) throw Error('network');
  if (result.nextPageToken || result.files.length > (library ? 64 : 1)) throw Error('duplicates');
  return result.files.map(item => checkFile(item, library));
}
function layout(data) {
  if (!data || data.format !== 1 || !Number.isSafeInteger(data.saved) || data.saved < 1 ||
      !data.layout || typeof data.layout !== 'object' || Array.isArray(data.layout)) throw Error('invalid');
  return {format:1, saved:data.saved, layout:data.layout};
}
async function readLayout(get, file) {
  if (!file) return null;
  return layout(await get(files + '/' + file.id, {alt:'media'}, file.size));
}

// Match DriveLayout.java and LibraryChoices.java. Restore uses GET only.
module.exports = async function restore(get, user) {
  async function readLibrary() {
    const docs = await list(get,true);
    const writers = new Set();
    let total = 0;
    for (const file of docs) {
      if (writers.has(file.writer)) throw Error('duplicates');
      if ((total += file.size) > 4 * MB) throw Error('size');
      writers.add(file.writer);
    }
    const account = crypto.createHash('sha256').update('Simply TV Library\n' + user.id)
      .digest('base64').replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
    const library = [];
    for (const file of docs) {
      const doc = await get(files + '/' + file.id, {alt:'media'}, file.size);
      if (doc.format !== 1 || doc.writer !== file.writer || doc.account !== account ||
          !Array.isArray(doc.choices) || doc.choices.length > 6000) throw Error('invalid');
      library.push({format:1, writer:file.writer, account, choices:doc.choices});
    }
    return library;
  }
  // A damaged or shared Library must not prevent restoring a valid layout.
  const backup = {layout:null, library:[], issue:'', libraryIssue:''};
  await Promise.all([
    list(get,false).then(items=>readLayout(get,items[0]))
      .then(doc => { backup.layout = doc; }, e => { backup.issue = e.message; }),
    readLibrary().then(docs => { backup.library = docs; }, e => { backup.libraryIssue = e.message; })
  ]);
  if (backup.issue === 'expired' || backup.libraryIssue === 'expired') throw Error('expired');
  return backup;
};

module.exports.prepare = async get => {
  const file = (await list(get,false))[0];
  const doc = await readLayout(get,file);
  return {saved:doc ? doc.saved : 0, version:file ? file.version : 'new'};
};

// Only TVLayout.encode's portable fields may leave this TV. Explicitly reject
// settings blobs, nested objects, login details, Plex credentials and Library.
function serialize(input) {
  const doc = layout(input);
  const flags = ['contrast','navSound','clock12','badges','showSpotlight','clock','rotate','recent',
    'resume','appsFirst','youtubePicks','motion','paperHome','simpleMode','recentApps'];
  const numbers = ['topTabs','landing','theme','size','spotlight','paper','paperTime','paperDelay','paperBrightness'];
  const lists = ['fav','appOrder','homeUnpinned','appsSelected','compactOrder','compactHidden','libraryOrder','libraryHidden'];
  if (!Object.keys(doc.layout).length) throw Error('invalid');
  for (const key of Object.keys(doc.layout)) {
    const v = doc.layout[key];
    if (flags.includes(key) && typeof v==='boolean') continue;
    if (numbers.includes(key) && Number.isSafeInteger(v) && v>=0 && v<=126) continue;
    if (lists.includes(key) && Array.isArray(v) && v.length<=400 &&
        v.every(s=>typeof s==='string' && s.length>0 && s.length<=180)) continue;
    throw Error('invalid');
  }
  const body = JSON.stringify(doc);
  if (Buffer.byteLength(body)>65536) throw Error('size');
  return body;
}

module.exports.write = async (get, upload, input, version) => {
  const body = serialize(input);
  const file = (await list(get,false))[0];
  if (version !== (file ? file.version : 'new')) throw Error('conflict');
  let written;
  if (file) {
    // File v2 exposes the strong ETag explicitly. A changed version, missing
    // validator or failed If-Match must never fall back to an unguarded write.
    const current = await get('https://www.googleapis.com/drive/v2/files/'+file.id, {fields:'id,version,etag'});
    if (current.id+'.'+current.version !== version || !/^"[^"\r\n]+"$/.test(current.etag || ''))
      throw Error('conflict');
    written = await upload({id:file.id, etag:current.etag, body});
    if (written.id!==file.id) throw Error('conflict');
  } else {
    const meta = {name:'Simply TV layout.json',mimeType:'application/json',appProperties:{simplyTvLayout:'1'}};
    const boundary = 'simplytv'+crypto.randomBytes(16).toString('hex');
    const part = '--'+boundary+'\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n';
    written = await upload({boundary, fields:metadata,
      body:part+JSON.stringify(meta)+'\r\n'+part+body+'\r\n--'+boundary+'--\r\n'});
    checkFile(written,false);
  }
  const verified = checkFile(await get(files+'/'+written.id,{fields:metadata}),false);
  if (verified.version!==written.id+'.'+written.version) throw Error('conflict');
  return {saved:input.saved,version:verified.version};
};
