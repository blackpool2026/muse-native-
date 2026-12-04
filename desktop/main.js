const { app, BrowserWindow, ipcMain, dialog, shell, nativeImage, Menu, protocol, net } = require('electron');
const path = require('path');
const fs = require('fs');
const fsp = fs.promises;
const { pathToFileURL } = require('url');

let mm = null;
function meta() { if (!mm) mm = require('music-metadata'); return mm; }

const EXTS = new Set(['.mp3', '.flac', '.ogg', '.oga', '.opus', '.m4a', '.aac', '.wav', '.webm', '.mp4']);
const COVER_NAMES = ['cover', 'folder', 'front', 'album', 'artwork'];

// Esquema propio para servir el audio con cabeceras CORS: así el ecualizador y el amplificador
// (Web Audio) pueden procesar los archivos locales sin quedarse en silencio.
protocol.registerSchemesAsPrivileged([
  { scheme: 'muse-file', privileges: { standard: true, secure: true, supportFetchAPI: true, stream: true, corsEnabled: true, bypassCSP: true } }
]);

app.disableHardwareAcceleration();
app.commandLine.appendSwitch('enable-features', 'HardwareMediaKeyHandling,MediaSessionService');
if (!app.requestSingleInstanceLock()) { app.quit(); }

let win = null;
const userDir = () => app.getPath('userData');
const storeFile = () => path.join(userDir(), 'muse-store.json');
const cacheFile = () => path.join(userDir(), 'muse-library-cache.json');

// ---------- almacenamiento ----------
let store = {};
try { store = JSON.parse(fs.readFileSync(storeFile(), 'utf8')); } catch (_) { store = {}; }
let saveTimer = null;
function saveStoreSoon() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(flushStore, 600);
}
function flushStore() {
  try { fs.writeFileSync(storeFile(), JSON.stringify(store)); } catch (_) {}
}

ipcMain.on('store:get', (e) => { e.returnValue = store; });
ipcMain.on('store:set', (e, key, value) => { store[key] = value; saveStoreSoon(); });
ipcMain.handle('app:info', () => ({ version: app.getVersion(), music: app.getPath('music') }));

// ---------- escaneo de biblioteca ----------
async function walk(dir, out, depth = 0) {
  if (depth > 12) return;
  let ents;
  try { ents = await fsp.readdir(dir, { withFileTypes: true }); } catch (_) { return; }
  for (const e of ents) {
    if (e.name.startsWith('.') || e.name === '$RECYCLE.BIN' || e.name === 'System Volume Information') continue;
    const p = path.join(dir, e.name);
    if (e.isDirectory()) await walk(p, out, depth + 1);
    else if (EXTS.has(path.extname(e.name).toLowerCase())) out.push(p);
  }
}

ipcMain.handle('library:scan', async (e, folders) => {
  const files = [];
  for (const f of folders || []) await walk(f, files);
  let cache = {};
  try { cache = JSON.parse(await fsp.readFile(cacheFile(), 'utf8')); } catch (_) {}
  const next = {};
  const songs = [];
  let done = 0;
  const total = files.length;
  const send = () => { try { win && win.webContents.send('library:progress', { done, total }); } catch (_) {} };
  let idx = 0;
  async function worker() {
    while (idx < files.length) {
      const p = files[idx++];
      try {
        const st = await fsp.stat(p);
        const c = cache[p];
        let d;
        if (c && c.m === st.mtimeMs && c.s === st.size) d = c.d;
        else {
          let title = '', artist = '', album = '', dur = 0, track = 0, year = 0;
          try {
            const md = await meta().parseFile(p, { duration: true, skipCovers: true });
            title = md.common.title || '';
            artist = md.common.artist || md.common.albumartist || '';
            album = md.common.album || '';
            dur = md.format.duration || 0;
            track = (md.common.track && md.common.track.no) || 0;
            year = md.common.year || 0;
          } catch (_) {}
          d = {
            title: title || path.basename(p, path.extname(p)),
            artist: artist || 'Artista desconocido',
            album: album || 'Álbum desconocido',
            dur, track, year
          };
        }
        next[p] = { m: st.mtimeMs, s: st.size, d };
        songs.push({ id: p, path: p, added: st.mtimeMs, ...d });
      } catch (_) {}
      done++;
      if (done % 25 === 0 || done === total) send();
    }
  }
  await Promise.all(Array.from({ length: 6 }, worker));
  try { await fsp.writeFile(cacheFile(), JSON.stringify(next)); } catch (_) {}
  return songs;
});

// ---------- portadas ----------
ipcMain.handle('library:cover', async (e, p, size) => {
  try {
    let buf = null;
    try {
      const md = await meta().parseFile(p, { duration: false, skipPostHeaders: true });
      const pic = meta().selectCover(md.common.picture);
      if (pic) buf = Buffer.from(pic.data);
    } catch (_) {}
    if (!buf) {
      const dir = path.dirname(p);
      const ents = await fsp.readdir(dir).catch(() => []);
      const hit = ents.find((n) => /\.(jpe?g|png)$/i.test(n) && COVER_NAMES.some((c) => n.toLowerCase().startsWith(c)));
      if (hit) buf = await fsp.readFile(path.join(dir, hit));
    }
    if (!buf) return null;
    let img = nativeImage.createFromBuffer(buf);
    if (img.isEmpty()) return null;
    const s = img.getSize();
    if (size && s.width > size) img = img.resize({ width: size, quality: 'good' });
    return 'data:image/jpeg;base64,' + img.toJPEG(82).toString('base64');
  } catch (_) { return null; }
});

ipcMain.handle('dialog:folder', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openDirectory', 'multiSelections'] });
  return r.canceled ? [] : r.filePaths;
});
ipcMain.on('shell:show', (e, p) => { try { shell.showItemInFolder(p); } catch (_) {} });

// ---------- ventana ----------
function createWindow() {
  const b = store.bounds || {};
  win = new BrowserWindow({
    width: b.width || 1280, height: b.height || 800, x: b.x, y: b.y,
    minWidth: 900, minHeight: 600,
    backgroundColor: '#0b0b12',
    title: 'Muse',
    icon: path.join(__dirname, 'renderer', 'img', 'icon.png'),
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      autoplayPolicy: 'no-user-gesture-required',
      backgroundThrottling: false
    }
  });
  if (b.max) win.maximize();
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.webContents.on('before-input-event', (e, i) => { if (i.type === 'keyDown' && (i.key === 'F12' || (i.control && i.shift && i.key.toLowerCase() === 'i'))) win.webContents.toggleDevTools(); });
  win.webContents.on('render-process-gone', () => { try { win.reload(); } catch (_) {} });
  const keep = () => {
    if (!win) return;
    store.bounds = { ...win.getNormalBounds(), max: win.isMaximized() };
    saveStoreSoon();
  };
  win.on('resize', keep); win.on('move', keep);
  win.on('closed', () => { win = null; });
}

app.whenReady().then(() => {
  protocol.handle('muse-file', async (req) => {
    try {
      const p = new URL(req.url).searchParams.get('p') || '';
      if (!EXTS.has(path.extname(p).toLowerCase())) return new Response('forbidden', { status: 403 });
      const r = await net.fetch(pathToFileURL(p).href, { headers: req.headers });
      const headers = new Headers(r.headers);
      headers.set('Access-Control-Allow-Origin', '*');
      return new Response(r.body, { status: r.status, statusText: r.statusText, headers });
    } catch (_) { return new Response('not found', { status: 404 }); }
  });
  Menu.setApplicationMenu(null);
  createWindow();
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});
app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
app.on('before-quit', flushStore);
app.on('window-all-closed', () => { flushStore(); app.quit(); });
