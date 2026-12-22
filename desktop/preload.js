const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('desktop', {
  openWeb: (url) => ipcRenderer.invoke('open-web', url),
  getSites: () => ipcRenderer.invoke('get-sites'),
  removeSite: (url) => ipcRenderer.invoke('remove-site', url),
});
