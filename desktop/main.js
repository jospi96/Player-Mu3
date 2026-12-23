const { app, BrowserWindow, BrowserView, Menu, shell, ipcMain, session, webContents } = require('electron');
const path = require('path'), fs = require('fs');

// ---------- collegamenti salvati ----------
const sitesFile = () => path.join(app.getPath('userData'), 'sites.json');
const readSites = () => { try { return JSON.parse(fs.readFileSync(sitesFile(), 'utf8')); } catch { return []; } };
const writeSites = (l) => fs.writeFileSync(sitesFile(), JSON.stringify(l));

// ---------- blocco generico di pubblicità e popup di terze parti ----------
const AD = ['doubleclick.net', 'googlesyndication.com', 'googleadservices.com', 'adservice.google.com', 'adnxs.com', 'taboola.com', 'outbrain.com', 'criteo.com', 'criteo.net', 'adsrvr.org', 'pubmatic.com', 'rubiconproject.com', 'openx.net', 'casalemedia.com', 'amazon-adsystem.com', 'popads.net', 'propellerads.com', 'exoclick.com', 'adsterra.com', 'mgid.com', 'revcontent.com', 'smartadserver.com', 'advertising.com', 'moatads.com', 'scorecardresearch.com', '2mdn.net', 'teads.tv', 'yieldmo.com'];
const GOOGLE = ['google.com', 'youtube.com', 'youtu.be', 'gstatic.com', 'googleusercontent.com', 'googlevideo.com', 'ytimg.com'];
const base = (h) => { const p = h.toLowerCase().split('.'); return (p.length >= 3 && p[p.length - 2].length <= 3 && p[p.length - 1].length === 2) ? p.slice(-3).join('.') : p.slice(-2).join('.'); };
const family = (h) => { const b = base(h); if (GOOGLE.includes(b)) return 'google'; if (b.startsWith('amazon.') || ['primevideo.com', 'media-amazon.com', 'ssl-images-amazon.com'].includes(b)) return 'amazon'; return b; };
const hostOf = (u) => { try { return new URL(u).host; } catch { return ''; } };
const sameSite = (a, b) => { const x = hostOf(a), y = hostOf(b); return !x || !y || family(x) === family(y); };
// su YouTube e Prime Video le pubblicità interne del servizio non si toccano
const exempt = (top) => { const f = family(hostOf(top) || 'x.invalid'); return f === 'google' && /youtube|youtu\.be/.test(hostOf(top)) || f === 'amazon'; };
const isAd = (h) => AD.some((d) => h === d || h.endsWith('.' + d));

const lockScript = (on) => `(function(){
 if(window.__lbInit){window.__lbOn=${on};return;}
 window.__lbInit=true; window.__lbOn=${on};
 var ok='video,audio,select,option,iframe,object,embed,[class*="player" i],[id*="player" i],[class*="video-js" i],[class*="jwplayer" i],[class*="plyr" i]';
 function allowed(t){try{return t&&t.closest&&t.closest(ok);}catch(e){return false;}}
 function stop(e){ if(!window.__lbOn||allowed(e.target)) return; e.preventDefault(); e.stopImmediatePropagation(); }
 ['click','auxclick','dblclick','contextmenu','submit'].forEach(function(n){document.addEventListener(n,stop,true);});
 var wo=window.open; window.open=function(){ return window.__lbOn?null:wo.apply(window,arguments); };
})();`;

let adHooked = false;
function hookAdBlock() {
  if (adHooked) return; adHooked = true;
  session.fromPartition('persist:web').webRequest.onBeforeRequest((d, cb) => {
    let cancel = false;
    try {
      const h = new URL(d.url).host;
      if (isAd(h)) {
        const wc = d.webContentsId ? webContents.fromId(d.webContentsId) : null;
        cancel = !(wc && exempt(wc.getURL()));
      }
    } catch {}
    cb({ cancel });
  });
}

// ---------- finestra browser ----------
const ctxs = new Map();
function openWeb(url) {
  hookAdBlock();
  const win = new BrowserWindow({
    width: 1200, height: 800, title: 'Web', backgroundColor: '#000',
    webPreferences: { preload: path.join(__dirname, 'toolbar-preload.js') },
  });
  win.setMenu(null);
  win.loadFile(path.join(__dirname, 'toolbar.html'));
  const view = new BrowserView({ webPreferences: { partition: 'persist:web', contextIsolation: true, sandbox: true } });
  win.setBrowserView(view);
  const TB = 52;
  const fit = () => { const [w, h] = win.getContentSize(); view.setBounds({ x: 0, y: TB, width: w, height: h - TB }); };
  fit(); win.on('resize', fit);
  const wc = view.webContents;
  const ctx = { win, view, lock: false, startUrl: url };
  ctxs.set(win.id, ctx);
  win.on('closed', () => ctxs.delete(win.id));

  wc.setWindowOpenHandler(() => ({ action: 'deny' })); // niente popup
  wc.on('will-navigate', (e) => { if (ctx.lock) e.preventDefault(); });
  // redirect verso altri siti ignorati in silenzio (e tutti i redirect con "Blocca link" attivo)
  wc.on('will-redirect', (e, u) => { if (ctx.lock || !sameSite(wc.getURL() || ctx.startUrl, u)) e.preventDefault(); });
  const inject = () => wc.executeJavaScript(lockScript(ctx.lock)).catch(() => {});
  wc.on('dom-ready', inject); wc.on('did-finish-load', inject);
  const send = () => { if (!win.isDestroyed()) win.webContents.send('state', { url: wc.getURL(), title: wc.getTitle(), lock: ctx.lock }); };
  wc.on('page-title-updated', send); wc.on('did-navigate', send); wc.on('did-navigate-in-page', send);
  win.webContents.on('did-finish-load', send);
  wc.loadURL(url);
}

ipcMain.handle('open-web', (_e, url) => { if (/^https?:\/\//.test(url)) openWeb(url); });
ipcMain.handle('get-sites', () => readSites());
ipcMain.handle('remove-site', (_e, url) => { writeSites(readSites().filter((s) => s.url !== url)); });
ipcMain.handle('web-cmd', (e, cmd) => {
  const win = BrowserWindow.fromWebContents(e.sender); const ctx = win && ctxs.get(win.id); if (!ctx) return;
  const wc = ctx.view.webContents; const url = wc.getURL() || ctx.startUrl; const title = wc.getTitle() || hostOf(url);
  switch (cmd) {
    case 'close': win.close(); break;
    case 'back': if (wc.canGoBack()) wc.goBack(); break;
    case 'reload': wc.reload(); break;
    case 'lock': ctx.lock = !ctx.lock; wc.executeJavaScript('window.__lbOn=' + ctx.lock).catch(() => {}); win.webContents.send('state', { url, title, lock: ctx.lock }); break;
    case 'save': writeSites(readSites().filter((s) => s.url !== url).concat({ name: title, url })); break;
    case 'external': shell.openExternal(url); break;
    case 'desktop': {
      // .lnk sul desktop che apre direttamente il sito (funziona anche con l'eseguibile portatile)
      const exe = process.env.PORTABLE_EXECUTABLE_FILE || process.execPath;
      const safe = title.replace(/[\\/:*?"<>|]/g, ' ').trim().slice(0, 40) || 'Sito';
      shell.writeShortcutLink(path.join(app.getPath('desktop'), safe + '.lnk'), 'create', { target: exe, args: '--open-url=' + url, description: title });
      break;
    }
  }
});

// ---------- trasmissione DLNA/UPnP (TV, speaker e ricevitori audio/video sulla rete locale) ----------
const dgram = require('dgram'), http = require('http');
const httpGet = (url) => new Promise((res, rej) => { http.get(url, { timeout: 3000 }, (r) => { let b = ''; r.on('data', (c) => b += c); r.on('end', () => res(b)); }).on('error', rej).on('timeout', function () { this.destroy(); rej(new Error('timeout')); }); });
function discover(ms = 2500) {
  return new Promise((resolve) => {
    const sock = dgram.createSocket({ type: 'udp4', reuseAddr: true }); const locs = new Set();
    const msg = Buffer.from('M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: "ssdp:discover"\r\nMX: 2\r\nST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n');
    sock.on('message', (m) => { const l = /^location:\s*(.+)$/im.exec(m.toString()); if (l) locs.add(l[1].trim()); });
    sock.on('error', () => {});
    sock.bind(0, () => { try { sock.send(msg, 1900, '239.255.255.250'); } catch {} });
    setTimeout(async () => {
      try { sock.close(); } catch {}
      const out = [];
      for (const loc of locs) {
        try {
          const xml = await httpGet(loc);
          const name = (/<friendlyName>([^<]*)/.exec(xml) || [])[1];
          const svc = /<service>(?:(?!<\/service>)[\s\S])*?AVTransport(?:(?!<\/service>)[\s\S])*?<controlURL>([^<]*)<\/controlURL>/.exec(xml);
          if (svc) out.push({ name, control: new URL(svc[1], loc).href });
        } catch {}
      }
      resolve(out);
    }, ms);
  });
}
const xmlEsc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
function soap(control, action, args) {
  const body = `<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:${action} xmlns:u="urn:schemas-upnp-org:service:AVTransport:1"><InstanceID>0</InstanceID>${args}</u:${action}></s:Body></s:Envelope>`;
  return new Promise((res, rej) => {
    const u = new URL(control);
    const rq = http.request({ hostname: u.hostname, port: u.port, path: u.pathname + u.search, method: 'POST', timeout: 5000, headers: { 'Content-Type': 'text/xml; charset="utf-8"', SOAPAction: `"urn:schemas-upnp-org:service:AVTransport:1#${action}"`, 'Content-Length': Buffer.byteLength(body) } }, (r) => { r.resume(); r.on('end', () => (r.statusCode < 300 ? res() : rej(new Error('HTTP ' + r.statusCode)))); });
    rq.on('error', rej).on('timeout', () => { rq.destroy(); rej(new Error('timeout')); }); rq.end(body);
  });
}
let castControl = null;
ipcMain.handle('dlna-discover', () => discover());
ipcMain.handle('dlna-cast', async (_e, control, url) => {
  try {
    await soap(control, 'SetAVTransportURI', `<CurrentURI>${xmlEsc(url)}</CurrentURI><CurrentURIMetaData></CurrentURIMetaData>`);
    await soap(control, 'Play', '<Speed>1</Speed>');
    castControl = control; return { ok: true };
  } catch (err) { return { ok: false, error: String(err) }; }
});
ipcMain.handle('dlna-stop', async () => { if (castControl) { try { await soap(castControl, 'Stop', ''); } catch {} } });

// ---------- finestra principale ----------
function createMain() {
  const win = new BrowserWindow({
    width: 1200, height: 800, backgroundColor: '#0f1115', title: 'Lettore M3U',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      // La finestra principale carica solo l'app locale con le liste e i flussi scelti dall'utente (non è un browser):
      // serve per leggere liste e segmenti HLS da altri server.
      webSecurity: false, autoplayPolicy: 'no-user-gesture-required', contextIsolation: true,
    },
  });
  Menu.setApplicationMenu(null);
  win.loadFile(path.join(__dirname, 'app', 'index.html'));
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (e) => e.preventDefault());
}

// Prova automatica (CI): avvia l'app, controlla che si apra e che il browser carichi, scrive il risultato su file ed esce.
async function smoke(file) {
  const res = { ok: false };
  try {
    const wins = BrowserWindow.getAllWindows(); const win = wins[0];
    await new Promise((r) => (win.webContents.isLoading() ? win.webContents.once('did-finish-load', r) : r()));
    await new Promise((r) => setTimeout(r, 1500));
    res.tabs = await win.webContents.executeJavaScript("[...document.querySelectorAll('#tabs button')].map(b=>b.textContent).join(',')");
    res.desktopApi = await win.webContents.executeJavaScript("typeof window.desktop + ':' + typeof window.desktop.discover");
    res.hasPlayerUi = await win.webContents.executeJavaScript("['blist','bcast','block','mopen','pq'].every(i=>!!document.getElementById(i))");
    openWeb('data:text/html,<title>t</title><a href="https://example.com">x</a>');
    const ctx = [...ctxs.values()][0]; const wc = ctx.view.webContents;
    await new Promise((r) => (wc.isLoading() ? wc.once('did-finish-load', r) : r()));
    await new Promise((r) => setTimeout(r, 1000));
    res.lockInjected = await wc.executeJavaScript('window.__lbInit===true');
    res.webTitle = wc.getTitle();
    res.ok = res.tabs.includes('Web') && res.hasPlayerUi && res.lockInjected === true;
  } catch (e) { res.error = String(e); }
  fs.writeFileSync(file, JSON.stringify(res, null, 1));
  app.exit(res.ok ? 0 : 1);
}

app.whenReady().then(() => {
  if (process.env.M3U_SMOKE) { createMain(); smoke(process.env.M3U_SMOKE); return; }
  const arg = process.argv.find((a) => a.startsWith('--open-url='));
  if (arg) openWeb(arg.slice('--open-url='.length)); else createMain();
});
app.on('window-all-closed', () => app.quit());
