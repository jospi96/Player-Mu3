const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('webbar', {
  cmd: (c) => ipcRenderer.invoke('web-cmd', c),
  onState: (cb) => ipcRenderer.on('state', (_e, s) => cb(s)),
});
