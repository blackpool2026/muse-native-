const { screen, app, BrowserWindow, ipcMain, dialog, shell, nativeImage, Menu, protocol, net, nativeTheme } = require('electron');
const path = require('path');
const fs = require('fs');
const fsp = fs.promises;
const { pathToFileURL } = require('url');
const crypto = require('crypto');
const { Readable } = require('stream');
const { stampFile } = require('./stamp');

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
ipcMain.on('store:set', (e, key, value) => { store[key] = value; saveStoreSoon(); if (key === 'bubble') refreshBubble(); });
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

// Sello de Muse: cada MP3 sellado en el teléfono lleva MUSE_ADDED (segundos) y MUSE_ID en etiquetas TXXX.
function museStamp(md) {
  let added = 0, mid = '';
  try {
    for (const k of Object.keys(md.native || {})) for (const t of md.native[k] || []) {
      const id = String(t.id || '');
      if (!id.startsWith('TXXX')) continue;
      let desc = id.length > 5 ? id.slice(5) : '', val = t.value;
      if (val && typeof val === 'object' && !Array.isArray(val)) { desc = val.description || desc; val = val.text !== undefined ? val.text : ''; }
      val = Array.isArray(val) ? String(val[0] || '') : String(val == null ? '' : val);
      desc = String(desc).trim();
      if (desc === 'MUSE_ADDED') added = (Number(val.trim()) || 0) * 1000;
      else if (desc === 'MUSE_ID') mid = val.trim();
    }
  } catch (_) {}
  return { stamp: added > 0 ? added : 0, mid };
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
        if (c && c.v === 3 && c.m === st.mtimeMs && c.s === st.size) d = c.d;
        else {
          let title = '', artist = '', album = '', dur = 0, track = 0, year = 0, stamp = 0, mid = '';
          try {
            const md = await meta().parseFile(p, { duration: true, skipCovers: true });
            title = md.common.title || '';
            artist = md.common.artist || md.common.albumartist || '';
            album = md.common.album || '';
            dur = md.format.duration || 0;
            track = (md.common.track && md.common.track.no) || 0;
            year = md.common.year || 0;
            ({ stamp, mid } = museStamp(md));
          } catch (_) {}
          const base = path.basename(p, path.extname(p));
          const clean = base.replace(/_/g, ' ').replace(/^[\s\-–—|.]+/, '').replace(/[\s\-–—|]+$/, '').replace(/\s{2,}/g, ' ').trim() || base;
          if (!title) {
            const m = clean.match(/^(.{2,40}?)\s+-\s+(.+)$/);
            if (m && !artist) { artist = m[1].trim(); title = m[2].trim(); } else title = clean;
          }
          d = {
            title,
            artist: artist || 'Artista desconocido',
            album: album || path.basename(path.dirname(p)) || 'Álbum desconocido',
            dur, track, year, stamp, mid
          };
        }
        next[p] = { v: 3, m: st.mtimeMs, s: st.size, d };
        const born = st.birthtimeMs > 0 ? st.birthtimeMs : st.mtimeMs;
        const ov = store.dates && store.dates[path.basename(p).toLowerCase() + '|' + st.size];
        songs.push({ id: p, path: p, added: d.stamp > 0 ? d.stamp : ov > 0 ? ov : Math.min(st.mtimeMs, born), src: d.stamp > 0 ? 'sello' : ov > 0 ? 'importada' : 'archivo', mt: st.mtimeMs, bn: born, size: st.size, ...d });
      } catch (_) {}
      done++;
      if (done % 25 === 0 || done === total) send();
    }
  }
  await Promise.all(Array.from({ length: 6 }, worker));
  try { await fsp.writeFile(cacheFile(), JSON.stringify(next)); } catch (_) {}
  startStamp(songs).catch(() => {});   // en segundo plano: no hace esperar al escaneo
  return songs;
});

// ---------- sello automático ----------
// Cada MP3 sin sello recibe MUSE_ID y MUSE_ADDED dentro de su etiqueta ID3, para que viaje con la canción al teléfono.
let stamping = false;
async function startStamp(songs) {
  if (store.autoStamp !== true || stamping) return;
  const todo = songs.filter((s) => /\.mp3$/i.test(s.path) && !s.mid);
  if (!todo.length) return;
  stamping = true;
  const total = todo.length;
  const send = (ch, d) => { try { win && !win.isDestroyed() && win.webContents.send(ch, d); } catch (_) {} };
  const out = {};
  let done = 0, idx = 0;
  send('stamp:progress', { done, total });
  async function worker() {
    while (idx < todo.length) {
      if (store.autoStamp !== true) { idx = todo.length; break; }
      const s = todo[idx++];
      try {
        const st = await fsp.stat(s.path);
        const born = st.birthtimeMs > 0 ? st.birthtimeMs : st.mtimeMs;
        const now = Date.now() / 1000;
        let sec = s.stamp > 0 ? Math.floor(s.stamp / 1000) : s.added > 0 ? Math.floor(s.added / 1000) : Math.floor(Math.min(st.mtimeMs, born) / 1000);
        if (!(sec > 0 && sec <= now)) sec = Math.floor(now);
        const mid = crypto.randomUUID();
        const r = await stampFile(s.path, mid, sec);
        if (r === 'ok') out[s.path] = { mid, stamp: sec * 1000, song: s };
      } catch (_) {}
      done++;
      if (done % 10 === 0 || done === total) send('stamp:progress', { done, total });
    }
  }
  try { await Promise.all([worker(), worker()]); } catch (_) {}
  // Pone al día la caché del escaneo con el nuevo tamaño y fecha de cada archivo, para no releerlos.
  const result = {};
  try {
    let cache = {};
    try { cache = JSON.parse(await fsp.readFile(cacheFile(), 'utf8')); } catch (_) {}
    for (const p of Object.keys(out)) {
      const o = out[p], s = o.song;
      result[p] = { mid: o.mid, stamp: o.stamp };
      try {
        const st = await fsp.stat(p);
        cache[p] = { v: 3, m: st.mtimeMs, s: st.size, d: { title: s.title, artist: s.artist, album: s.album, dur: s.dur, track: s.track, year: s.year, stamp: o.stamp, mid: o.mid } };
      } catch (_) {}
    }
    if (Object.keys(result).length) await fsp.writeFile(cacheFile(), JSON.stringify(cache));
  } catch (_) {}
  stamping = false;
  send('stamp:done', result);
}

// ---------- sincronización con el teléfono (muse-sync.json) ----------
ipcMain.handle('sync:export', async (e, obj) => {
  try {
    const r = await dialog.showSaveDialog(win, { defaultPath: path.join(app.getPath('downloads'), 'muse-sync-pc.json'), filters: [{ name: 'Sincronización de Muse', extensions: ['json'] }] });
    if (r.canceled || !r.filePath) return { error: 'cancel' };
    await fsp.writeFile(r.filePath, JSON.stringify(obj));
    return { ok: true, path: r.filePath };
  } catch (_) { return { error: 'write' }; }
});
ipcMain.handle('sync:import', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Sincronización de Muse', extensions: ['json'] }] });
  if (r.canceled || !r.filePaths[0]) return { error: 'cancel' };
  try {
    const j = JSON.parse((await fsp.readFile(r.filePaths[0], 'utf8')).replace(/^\uFEFF/, ''));
    if (!j || j.muse !== 1) return { error: 'invalid' };
    return { data: j };
  } catch (_) { return { error: 'invalid' }; }
});

// ---------- portadas ----------
// Portadas propias: se guardan aparte (no se modifican los archivos de música) y mandan sobre las incrustadas.
const customCover = (p) => path.join(userDir(), 'covers', crypto.createHash('sha1').update(p).digest('hex') + '.jpg');
ipcMain.handle('cover:set', async (e, p) => {
  try {
    const r = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Imágenes', extensions: ['jpg', 'jpeg', 'png', 'webp', 'bmp'] }] });
    if (r.canceled || !r.filePaths[0]) return false;
    let img = nativeImage.createFromPath(r.filePaths[0]);
    if (img.isEmpty()) return false;
    const s = img.getSize();
    if (s.width > 700) img = img.resize({ width: 700, quality: 'good' });
    await fsp.mkdir(path.join(userDir(), 'covers'), { recursive: true });
    await fsp.writeFile(customCover(p), img.toJPEG(88));
    return true;
  } catch (_) { return false; }
});
ipcMain.handle('cover:clear', async (e, p) => {
  try { await fsp.unlink(customCover(p)); return true; } catch (_) { return false; }
});
const ccDir = path.join(app.getPath('userData'), 'ccache');
fs.mkdirSync(ccDir, { recursive: true });
async function computeCover(p, size) {
  let buf = null, hasAlbum = false;
  try { buf = await fsp.readFile(customCover(p)); } catch (_) {}
  if (!buf) try {
    const md = await meta().parseFile(p, { duration: false, skipPostHeaders: true });
    hasAlbum = !!md.common.album;
    const pic = meta().selectCover(md.common.picture);
    if (pic) buf = Buffer.from(pic.data);
  } catch (_) {}
  // La imagen de la carpeta solo se usa si la canción pertenece a un álbum real; si no, todas las
  // canciones sueltas de una misma carpeta acababan con la misma portada.
  if (!buf && hasAlbum) {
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
  return img.toJPEG(82);
}
// Las portadas ya procesadas se guardan en disco: abrir una vista grande ya no vuelve a leer cada canción.
ipcMain.handle('library:cover', async (e, p, size) => {
  try {
    let a = 0, b = 0;
    try { a = (await fsp.stat(p)).mtimeMs; } catch (_) {}
    try { b = (await fsp.stat(customCover(p))).mtimeMs; } catch (_) {}
    const key = crypto.createHash('sha1').update(p + '|' + size + '|' + a + '|' + b).digest('hex');
    const cf = path.join(ccDir, key + '.jpg'), nf = path.join(ccDir, key + '.none');
    try { return 'data:image/jpeg;base64,' + (await fsp.readFile(cf)).toString('base64'); } catch (_) {}
    try { await fsp.access(nf); return null; } catch (_) {}
    const out = await computeCover(p, size);
    if (!out) { fsp.writeFile(nf, '').catch(() => {}); return null; }
    fsp.writeFile(cf, out).catch(() => {});
    return 'data:image/jpeg;base64,' + out.toString('base64');
  } catch (_) { return null; }
});

ipcMain.handle('dialog:folder', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openDirectory', 'multiSelections'] });
  return r.canceled ? [] : r.filePaths;
});
ipcMain.handle('dates:import', async () => {
  const r = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Fechas de Muse', extensions: ['json'] }] });
  if (r.canceled || !r.filePaths[0]) return -1;
  try {
    const j = JSON.parse(await fsp.readFile(r.filePaths[0], 'utf8'));
    if (!j || !Array.isArray(j.items)) return -2;
    const m = {};
    for (const it of j.items) if (it && it.n && it.d > 0) m[String(it.n).toLowerCase() + '|' + it.s] = it.d;
    store.dates = m; flushStore();
    return Object.keys(m).length;
  } catch (_) { return -2; }
});

// ---------- letras ----------
const sha1 = (t) => crypto.createHash('sha1').update(t).digest('hex');
const lyFile = (p) => path.join(userDir(), 'lyrics', sha1(p) + '.json');
const LY_TTL = 7 * 24 * 3600 * 1000;
const LRC_RE = /\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\]/;
const stripBom = (t) => String(t || '').replace(/^﻿/, '');
const lyPayload = (text, source) => { text = stripBom(text).trim(); return text ? { lrc: LRC_RE.test(text) ? text : null, text: LRC_RE.test(text) ? null : text, source } : null; };
async function lyRead(p) { try { return JSON.parse(await fsp.readFile(lyFile(p), 'utf8')); } catch (_) { return null; } }
async function lyWrite(p, o) { try { await fsp.mkdir(path.join(userDir(), 'lyrics'), { recursive: true }); await fsp.writeFile(lyFile(p), JSON.stringify(o)); } catch (_) {} }
async function lyDecode(file) {
  const buf = await fsp.readFile(file);
  if (buf[0] === 0xFF && buf[1] === 0xFE) return buf.toString('utf16le');
  return buf.toString('utf8');
}
async function lyEmbedded(p) {
  try {
    const m = await meta().parseFile(p, { skipCovers: true, duration: false });
    const ly = m.common && m.common.lyrics;
    if (!ly) return null;
    for (const it of [].concat(ly)) {
      if (!it) continue;
      if (typeof it === 'string') { const r = lyPayload(it, 'incrustada'); if (r) return r; continue; }
      if (Array.isArray(it.syncText) && it.syncText.length) {
        const lrc = it.syncText.filter((x) => x && x.text != null).map((x) => { const t = Math.max(0, (x.timestamp || 0) / 1000); const mm = Math.floor(t / 60), ss = (t % 60).toFixed(2).padStart(5, '0'); return `[${String(mm).padStart(2, '0')}:${ss}]${String(x.text).replace(/\r?\n/g, ' ')}`; }).join('\n');
        const r = lyPayload(lrc, 'incrustada'); if (r) return r;
      }
      if (it.text) { const r = lyPayload(it.text, 'incrustada'); if (r) return r; }
    }
  } catch (_) {}
  return null;
}
async function lyOnline(info) {
  const H = { 'User-Agent': 'Muse/1.5 (reproductor local)' };
  const get = async (u) => { const r = await fetch(u, { headers: H, signal: AbortSignal.timeout(8000) }); if (!r.ok) return null; return r.json(); };
  const q = (o) => Object.entries(o).filter(([, v]) => v !== '' && v != null).map(([k, v]) => k + '=' + encodeURIComponent(v)).join('&');
  const pick = (j) => (j && (j.syncedLyrics || j.plainLyrics)) ? lyPayload(j.syncedLyrics || j.plainLyrics, 'internet') : null;
  try {
    const dur = Math.round(info.dur || 0);
    let j = await get('https://lrclib.net/api/get?' + q({ artist_name: info.artist, track_name: info.title, album_name: info.album, duration: dur || '' }));
    let r = pick(j); if (r) return r;
    const arr = await get('https://lrclib.net/api/search?' + q({ track_name: info.title, artist_name: info.artist }));
    if (Array.isArray(arr) && arr.length) {
      const ok = arr.filter((x) => x && (x.syncedLyrics || x.plainLyrics));
      ok.sort((a, b) => (!!b.syncedLyrics - !!a.syncedLyrics) || (Math.abs((a.duration || 0) - dur) - Math.abs((b.duration || 0) - dur)));
      const best = ok.find((x) => !dur || Math.abs((x.duration || 0) - dur) <= 6) || null;
      if (best) return pick(best);
    }
  } catch (_) { return undefined; } // sin conexión: no se guarda como "no hay"
  return null;
}
ipcMain.handle('lyrics:get', async (e, p, info, force) => {
  try {
    info = info || {};
    const c = await lyRead(p);
    if (c && c.source === 'manual' && !c.none) return c;
    const base = p.slice(0, p.length - path.extname(p).length);
    for (const ext of ['.lrc', '.LRC', '.txt', '.TXT']) {
      try { const r = lyPayload(await lyDecode(base + ext), 'archivo'); if (r) return r; } catch (_) {}
    }
    if (!force && c && (!c.none || Date.now() - (c.ts || 0) < LY_TTL)) return c.none ? { none: true } : c;
    let r = await lyEmbedded(p);
    if (r) { await lyWrite(p, r); return r; }
    if (store.lyricsOnline !== false) {
      const o = await lyOnline(info);
      if (o) { await lyWrite(p, o); return o; }
      if (o === undefined) return { none: true, offline: true };
    }
    await lyWrite(p, { none: true, ts: Date.now() });
    return { none: true, online: store.lyricsOnline !== false };
  } catch (_) { return { none: true }; }
});
// ---------- fotos de artistas (Deezer) ----------
const flatName = (s) => String(s || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim();
ipcMain.handle('artist:photo', async (e, name) => {
  try {
    if (!name || store.artistPhotos === false) return null;
    const dir = path.join(userDir(), 'artists');
    const h = sha1(flatName(name));
    const img = path.join(dir, h + '.jpg'), none = path.join(dir, h + '.none');
    const asData = async (f) => 'data:image/jpeg;base64,' + (await fsp.readFile(f)).toString('base64');
    try { if ((await fsp.stat(img)).size > 0) return await asData(img); } catch (_) {}
    try { if (Date.now() - (await fsp.stat(none)).mtimeMs < 14 * 864e5) return null; } catch (_) {}
    await fsp.mkdir(dir, { recursive: true });
    const r = await fetch('https://api.deezer.com/search/artist?limit=5&q=' + encodeURIComponent(name), { headers: { 'User-Agent': 'Muse/1.6' }, signal: AbortSignal.timeout(8000) });
    if (!r.ok) return null;
    const arr = (await r.json()).data || [];
    const want = flatName(name);
    const ok = arr.filter((o) => (o.picture_xl || o.picture_big) && !String(o.picture_xl || o.picture_big).includes('/images/artist//'));
    const best = ok.find((o) => flatName(o.name) === want) || ok[0];
    if (!best) { await fsp.writeFile(none, '1'); return null; }
    const ir = await fetch(best.picture_xl || best.picture_big, { headers: { 'User-Agent': 'Muse/1.6' }, signal: AbortSignal.timeout(10000) });
    if (!ir.ok) return null;
    await fsp.writeFile(img, Buffer.from(await ir.arrayBuffer()));
    return await asData(img);
  } catch (_) { return null; } // sin conexión: se reintenta la próxima vez
});
ipcMain.handle('lyrics:import', async (e, p) => {
  try {
    const r = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Letras', extensions: ['lrc', 'txt'] }] });
    if (r.canceled || !r.filePaths[0]) return null;
    const o = lyPayload(await lyDecode(r.filePaths[0]), 'manual');
    if (!o) return null;
    await lyWrite(p, o);
    return o;
  } catch (_) { return null; }
});
ipcMain.handle('lyrics:clear', async (e, p) => { try { await fsp.unlink(lyFile(p)); } catch (_) {} return true; });
ipcMain.handle('fs:isDir', async (e, p) => { try { return (await fsp.stat(p)).isDirectory(); } catch (_) { return false; } });
ipcMain.handle('win:fullscreen', (e, on) => { try { if (win) win.setFullScreen(!!on); } catch (_) {} return true; });

ipcMain.on('shell:show', (e, p) => { try { shell.showItemInFolder(p); } catch (_) {} });

// ---------- burbuja flotante ----------
let bubbleWin = null, bubbleBase = null, bubbleExpanded = false, bubbleState = {};
const BW = 76, BWIDE = 340;
function bubblePos() {
  const wa = screen.getPrimaryDisplay().workArea;
  const p = store.bubblePos;
  if (p && Number.isFinite(p.x) && Number.isFinite(p.y) && screen.getAllDisplays().some((d) => p.x >= d.workArea.x - 5 && p.y >= d.workArea.y - 5 && p.x + BW <= d.workArea.x + d.workArea.width + 5 && p.y + BW <= d.workArea.y + d.workArea.height + 5)) return { x: p.x, y: p.y };
  return { x: wa.x + wa.width - BW - 10, y: wa.y + wa.height - BW - 10 };
}
function createBubble() {
  if (bubbleWin) return;
  bubbleBase = bubblePos();
  bubbleWin = new BrowserWindow({
    width: BW, height: BW, x: bubbleBase.x, y: bubbleBase.y,
    frame: false, transparent: true, backgroundColor: '#00000000', resizable: false, maximizable: false, minimizable: false, fullscreenable: false,
    alwaysOnTop: true, skipTaskbar: true, focusable: true, hasShadow: false, acceptFirstMouse: true, show: false,
    webPreferences: { preload: path.join(__dirname, 'preload-bubble.js'), contextIsolation: true, nodeIntegration: false, backgroundThrottling: false }
  });
  bubbleWin.setAlwaysOnTop(true, 'screen-saver');
  bubbleWin.loadFile(path.join(__dirname, 'renderer', 'bubble.html'));
  bubbleWin.webContents.on('did-finish-load', () => { try { bubbleWin.webContents.send('bubble:state', bubbleState); } catch (_) {} });
  bubbleWin.on('closed', () => { bubbleWin = null; bubbleExpanded = false; });
}
function refreshBubble() {
  const mode = store.bubble == null ? 1 : store.bubble;
  const has = !!bubbleState.title;
  const want = has && (mode === 2 || (mode === 1 && win && (win.isMinimized() || !win.isVisible())));
  if (want) { createBubble(); try { bubbleWin.showInactive(); } catch (_) {} }
  else if (bubbleWin) { try { bubbleWin.hide(); } catch (_) {} }
}
function restoreMain() {
  if (!win) return;
  if (win.isMinimized()) win.restore();
  win.show(); win.focus();
}
ipcMain.on('bubble:state', (e, s) => {
  const hadTitle = !!bubbleState.title;
  Object.assign(bubbleState, s);
  if (bubbleWin) { try { bubbleWin.webContents.send('bubble:state', s); } catch (_) {} }
  if ('title' in s && (!!s.title !== hadTitle)) refreshBubble();
});
ipcMain.on('bubble:cmd', (e, c) => {
  if (c === 'open') restoreMain();
  else if (win) win.webContents.send('player:cmd', c);
});
ipcMain.on('bubble:pos', (e) => { e.returnValue = bubbleWin ? bubbleWin.getBounds() : { x: 0, y: 0 }; });
ipcMain.on('bubble:moveTo', (e, x, y) => {
  if (!bubbleWin || bubbleExpanded) return;
  bubbleWin.setPosition(Math.round(x), Math.round(y));
  bubbleBase = { x: Math.round(x), y: Math.round(y) };
});
ipcMain.on('bubble:drop', () => {
  if (!bubbleWin || bubbleExpanded) return;
  const b = bubbleWin.getBounds();
  const d = screen.getDisplayMatching(b).workArea;
  const tx = (b.x + BW / 2 < d.x + d.width / 2) ? d.x + 8 : d.x + d.width - BW - 8;
  const ty = Math.min(Math.max(b.y, d.y + 8), d.y + d.height - BW - 8);
  let k = 0; const sx = b.x, sy = b.y;
  const iv = setInterval(() => {
    k++;
    const t = 1 - Math.pow(1 - k / 12, 3);
    try { if (bubbleWin) bubbleWin.setPosition(Math.round(sx + (tx - sx) * t), Math.round(sy + (ty - sy) * t)); } catch (_) {}
    if (k >= 12) { clearInterval(iv); bubbleBase = { x: tx, y: ty }; store.bubblePos = bubbleBase; saveStoreSoon(); }
  }, 16);
});
ipcMain.on('bubble:expand', (e, on) => {
  if (!bubbleWin) return;
  const d = screen.getDisplayMatching({ x: bubbleBase.x, y: bubbleBase.y, width: BW, height: BW }).workArea;
  bubbleExpanded = !!on;
  if (on) {
    const right = bubbleBase.x + BWIDE > d.x + d.width;
    const nx = right ? bubbleBase.x + BW - BWIDE : bubbleBase.x;
    bubbleWin.setBounds({ x: nx, y: bubbleBase.y, width: BWIDE, height: BW });
    bubbleWin.webContents.send('bubble:side', right ? 'right' : 'left');
  } else {
    bubbleWin.setBounds({ x: bubbleBase.x, y: bubbleBase.y, width: BW, height: BW });
  }
});

// ---------- ventana ----------
function createWindow() {
  const b = store.bounds || {};
  const wa = screen.getPrimaryDisplay().workArea;
  const W = Math.min(b.width || 1280, wa.width), H = Math.min(b.height || 800, wa.height);
  let X = b.x, Y = b.y;
  const okPos = Number.isFinite(X) && Number.isFinite(Y) && screen.getAllDisplays().some((d) => X >= d.workArea.x - 20 && Y >= d.workArea.y - 20 && X + 200 <= d.workArea.x + d.workArea.width && Y + 100 <= d.workArea.y + d.workArea.height);
  if (!okPos) { X = wa.x + Math.round((wa.width - W) / 2); Y = wa.y + Math.round((wa.height - H) / 2); }
  nativeTheme.themeSource = 'dark'; // barra de título oscura, como el resto de la app
  win = new BrowserWindow({
    width: W, height: H, x: X, y: Y,
    minWidth: Math.min(900, wa.width), minHeight: Math.min(600, wa.height),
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
  win.on('leave-full-screen', () => { try { win.webContents.send('win:fs-left'); } catch (_) {} });
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.webContents.on('before-input-event', (e, i) => { if (i.type === 'keyDown' && (i.key === 'F12' || (i.control && i.shift && i.key.toLowerCase() === 'i'))) win.webContents.toggleDevTools(); });
  win.webContents.on('render-process-gone', () => { try { win.reload(); } catch (_) {} });
  const keep = () => {
    if (!win) return;
    store.bounds = { ...win.getNormalBounds(), max: win.isMaximized() };
    saveStoreSoon();
  };
  win.on('resize', keep); win.on('move', keep);
  for (const ev of ['minimize', 'restore', 'show', 'hide', 'focus']) win.on(ev, refreshBubble);
  win.on('closed', () => { win = null; if (bubbleWin) { try { bubbleWin.destroy(); } catch (_) {} bubbleWin = null; } });
}

app.whenReady().then(() => {
  const MIME = { '.mp3': 'audio/mpeg', '.flac': 'audio/flac', '.ogg': 'audio/ogg', '.oga': 'audio/ogg', '.opus': 'audio/ogg', '.m4a': 'audio/mp4', '.aac': 'audio/aac', '.wav': 'audio/wav', '.webm': 'audio/webm', '.mp4': 'video/mp4' };
  // Sirve el archivo con soporte completo de "Range": sin esto, al adelantar la canción
  // el reproductor no puede saltar y vuelve al inicio.
  protocol.handle('muse-file', async (req) => {
    try {
      const p = new URL(req.url).searchParams.get('p') || '';
      const ext = path.extname(p).toLowerCase();
      if (!EXTS.has(ext)) return new Response('forbidden', { status: 403 });
      const st = await fs.promises.stat(p);
      const size = st.size;
      const base = { 'Access-Control-Allow-Origin': '*', 'Accept-Ranges': 'bytes', 'Content-Type': MIME[ext] || 'application/octet-stream', 'Cache-Control': 'no-store' };
      const m = /^bytes=(\d*)-(\d*)$/.exec(req.headers.get('range') || '');
      let start = 0, end = size - 1, status = 200;
      if (m && (m[1] !== '' || m[2] !== '')) {
        if (m[1] === '') { start = Math.max(0, size - parseInt(m[2], 10)); }
        else { start = parseInt(m[1], 10); if (m[2] !== '') end = Math.min(end, parseInt(m[2], 10)); }
        if (!(start <= end) || start >= size) return new Response('range', { status: 416, headers: { ...base, 'Content-Range': 'bytes */' + size } });
        status = 206;
      }
      const len = end - start + 1;
      const headers = { ...base, 'Content-Length': String(len) };
      if (status === 206) headers['Content-Range'] = `bytes ${start}-${end}/${size}`;
      if (req.method === 'HEAD') return new Response(null, { status, headers });
      const body = Readable.toWeb(fs.createReadStream(p, { start, end }));
      return new Response(body, { status, headers });
    } catch (_) { return new Response('not found', { status: 404 }); }
  });
  Menu.setApplicationMenu(null);
  createWindow();
  app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});
app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });
app.on('before-quit', flushStore);
app.on('window-all-closed', () => { flushStore(); app.quit(); });
