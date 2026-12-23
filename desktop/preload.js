const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('desktop', {
  openWeb: (url) => ipcRenderer.invoke('open-web', url),
  getSites: () => ipcRenderer.invoke('get-sites'),
  discover: () => ipcRenderer.invoke('dlna-discover'),
  cast: (control, url) => ipcRenderer.invoke('dlna-cast', control, url),
  stopCast: () => ipcRenderer.invoke('dlna-stop'),
  removeSite: (url) => ipcRenderer.invoke('remove-site', url),
});
