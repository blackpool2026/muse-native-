const { contextBridge, ipcRenderer } = require('electron');
contextBridge.exposeInMainWorld('bubble', {
  onState: (cb) => ipcRenderer.on('bubble:state', (_e, s) => cb(s)),
  onSide: (cb) => ipcRenderer.on('bubble:side', (_e, s) => cb(s)),
  cmd: (c) => ipcRenderer.send('bubble:cmd', c),
  pos: () => ipcRenderer.sendSync('bubble:pos'),
  moveTo: (x, y) => ipcRenderer.send('bubble:moveTo', x, y),
  drop: () => ipcRenderer.send('bubble:drop'),
  expand: (on) => ipcRenderer.send('bubble:expand', on)
});
