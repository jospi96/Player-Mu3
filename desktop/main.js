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

app.whenReady().then(() => {
  const arg = process.argv.find((a) => a.startsWith('--open-url='));
  if (arg) openWeb(arg.slice('--open-url='.length)); else createMain();
});
app.on('window-all-closed', () => app.quit());
