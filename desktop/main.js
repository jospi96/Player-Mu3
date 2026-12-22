const { app, BrowserWindow, Menu, shell } = require('electron');
const path = require('path');

function createWindow() {
  const win = new BrowserWindow({
    width: 1200, height: 800, backgroundColor: '#0f1115', title: 'Lettore M3U',
    webPreferences: {
      // L'app carica solo liste e flussi scelti dall'utente (non è un browser): serve per leggere liste e segmenti HLS da altri server.
      webSecurity: false,
      autoplayPolicy: 'no-user-gesture-required',
      contextIsolation: true,
    },
  });
  Menu.setApplicationMenu(null);
  win.loadFile(path.join(__dirname, 'app', 'index.html'));
  // niente navigazioni o finestre fuori dall'app
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:/.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (e) => e.preventDefault());
}
app.whenReady().then(createWindow);
app.on('window-all-closed', () => app.quit());
