'use strict';
// Older TVs ship a Node trust store predating several current Google roots.
// Use only the build runtime's bundled CA set, never local / corporate roots.
const fs = require('node:fs');
const path = require('node:path');
const {rootCertificates} = require('node:tls');
if (!process.argv[2] || !rootCertificates.length) throw new Error('Missing service path or TLS roots.');
fs.writeFileSync(path.join(process.argv[2], 'roots.pem'), rootCertificates.join('\n') + '\n');
