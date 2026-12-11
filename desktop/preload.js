const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('muse', {
  getStore: () => ipcRenderer.sendSync('store:get'),
  setStore: (k, v) => ipcRenderer.send('store:set', k, v),
  info: () => ipcRenderer.invoke('app:info'),
  scan: (folders) => ipcRenderer.invoke('library:scan', folders),
  onProgress: (cb) => ipcRenderer.on('library:progress', (_e, d) => cb(d)),
  cover: (p, size) => ipcRenderer.invoke('library:cover', p, size),
  pickFolders: () => ipcRenderer.invoke('dialog:folder'),
  showInFolder: (p) => ipcRenderer.send('shell:show', p),
  bubble: (s) => ipcRenderer.send('bubble:state', s),
  onCmd: (cb) => ipcRenderer.on('player:cmd', (_e, c) => cb(c)),
  importDates: () => ipcRenderer.invoke('dates:import'),
  setCover: (p) => ipcRenderer.invoke('cover:set', p),
  clearCover: (p) => ipcRenderer.invoke('cover:clear', p),
  fileUrl: (p) => 'muse-file://local/?p=' + encodeURIComponent(p)
});
