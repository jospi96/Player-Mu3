// Copia la versione web (docs/) dentro l'app desktop.
const fs = require('fs'), path = require('path');
const src = path.join(__dirname, '..', 'docs'), dst = path.join(__dirname, 'app');
fs.rmSync(dst, { recursive: true, force: true });
fs.mkdirSync(dst, { recursive: true });
for (const f of ['index.html', 'manifest.json']) fs.copyFileSync(path.join(src, f), path.join(dst, f));
