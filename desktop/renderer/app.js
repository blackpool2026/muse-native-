'use strict';
/* Muse para Windows — interfaz y reproductor */
const API = window.muse;
const $ = (s, r = document) => r.querySelector(s);

// ───────────────────────── utilidades ─────────────────────────
function h(tag, attrs, ...kids) {
  const e = document.createElement(tag);
  if (attrs) for (const k in attrs) {
    const v = attrs[k];
    if (v == null || v === false) continue;
    if (k === 'class') e.className = v;
    else if (k === 'style') e.style.cssText = v;
    else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
    else e.setAttribute(k, v === true ? '' : v);
  }
  for (const c of kids.flat(Infinity)) { if (c == null || c === false) continue; e.append(c.nodeType ? c : document.createTextNode(String(c))); }
  return e;
}
const ICONS = {
  home: 'M3,11l9,-8 9,8 M5,10v10h14V10 M10,20v-6h4v6',
  down: 'M6,9L12,15L18,9',
  play: 'M7,4.5L19.5,12L7,19.5Z', pause: 'M7,4.5h3v15H7z M14,4.5h3v15h-3z',
  next: 'M6,5L16,12L6,19Z M19,5L19,19', prev: 'M18,5L8,12L18,19Z M5,5L5,19',
  shuffle: 'M16,3h5v5 M4,20L21,3 M21,16v5h-5 M15,15L21,21 M4,4L9,9',
  repeat: 'M17,1L21,5L17,9 M3,11V9a4,4 0 0 1 4,-4h14 M7,23L3,19L7,15 M21,13v2a4,4 0 0 1 -4,4H3',
  repeat1: 'M17,1L21,5L17,9 M3,11V9a4,4 0 0 1 4,-4h14 M7,23L3,19L7,15 M21,13v2a4,4 0 0 1 -4,4H3 M11,10h1v4',
  heart: 'M20.84,4.61a5.5,5.5 0 0 0 -7.78,0L12,5.67l-1.06,-1.06a5.5,5.5 0 0 0 -7.78,7.78l1.06,1.06L12,21.23l7.78,-7.78 1.06,-1.06a5.5,5.5 0 0 0 0,-7.78z',
  queue: 'M8,6h13 M8,12h13 M8,18h13 M3,6h0.01 M3,12h0.01 M3,18h0.01',
  search: 'M3,11a8,8 0 1 0 16,0a8,8 0 1 0 -16,0 M21,21L16.65,16.65',
  settings: 'M4,21v-7 M4,10V3 M12,21v-9 M12,8V3 M20,21v-5 M20,12V3 M1,14h6 M9,8h6 M17,16h6',
  close: 'M18,6L6,18 M6,6L18,18', back: 'M19,12H5 M12,19L5,12L12,5', add: 'M12,5v14 M5,12h14',
  del: 'M3,6h18 M19,6v14a2,2 0 0 1 -2,2H7a2,2 0 0 1 -2,-2V6 M8,6V4a2,2 0 0 1 2,-2h4a2,2 0 0 1 2,2v2 M10,11v6 M14,11v6',
  refresh: 'M23,4v6h-6 M20.49,15a9,9 0 1 1 -2.12,-9.36L23,10',
  note: 'M9,18V5l12,-2v13 M3,18a3,3 0 1 0 6,0 M15,16a3,3 0 1 0 6,0',
  album: 'M2,12a10,10 0 1 0 20,0a10,10 0 1 0 -20,0 M9,12a3,3 0 1 0 6,0a3,3 0 1 0 -6,0',
  person: 'M20,21v-2a4,4 0 0 0 -4,-4H8a4,4 0 0 0 -4,4v2 M8,7a4,4 0 1 0 8,0a4,4 0 1 0 -8,0',
  lists: 'M21,15V6 M18.5,18a2.5,2.5 0 1 0 0,-5a2.5,2.5 0 0 0 0,5z M12,12H3 M16,6H3 M12,18H3',
  folder: 'M22,19a2,2 0 0 1 -2,2H4a2,2 0 0 1 -2,-2V5a2,2 0 0 1 2,-2h5l2,3h9a2,2 0 0 1 2,2z',
  timer: 'M2,12a10,10 0 1 0 20,0a10,10 0 1 0 -20,0 M12,6v6l4,2',
  lyrics: 'M4,5h16 M4,10h10 M4,15h16 M4,20h8',
  expand: 'M15,3h6v6 M9,21H3v-6 M21,3l-7,7 M3,21l7,-7',
  shrink: 'M4,14h6v6 M20,10h-6V4 M14,10l7,-7 M3,21l7,-7',
  tune: 'M21,4H14 M10,4H3 M21,12h-9 M8,12H3 M21,20h-5 M12,20H3 M14,2v4 M8,10v4 M16,18v4',
  speed: 'M12,14l4,-4 M3.34,19a10,10 0 1 1 17.32,0',
  info: 'M2,12a10,10 0 1 0 20,0a10,10 0 1 0 -20,0 M12,16v-4 M12,8h0.01',
  palette: 'M12,22a1,1 0 0 1 0,-20a10,9 0 0 1 10,9a5,5 0 0 1 -5,5h-2.25a1.75,1.75 0 0 0 -1.4,2.8l0.3,0.4a1.75,1.75 0 0 1 -1.4,2.8z M13.5,6.5h0.01 M17.5,10.5h0.01 M8.5,7.5h0.01 M6.5,12.5h0.01',
  vol: 'M11,5L6,9H2v6h4l5,4z M15.5,8.5a5,5 0 0 1 0,7 M19,5a10,10 0 0 1 0,14',
  mute: 'M11,5L6,9H2v6h4l5,4z M23,9l-6,6 M17,9l6,6'
};
const FILLED = new Set(['play', 'pause', 'next', 'prev']);
function icon(name, size = 22, fill = false) {
  const ns = 'http://www.w3.org/2000/svg';
  const s = document.createElementNS(ns, 'svg');
  s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('width', size); s.setAttribute('height', size);
  const p = document.createElementNS(ns, 'path');
  p.setAttribute('d', ICONS[name] || '');
  const f = fill || FILLED.has(name);
  p.setAttribute('fill', f ? 'currentColor' : 'none');
  p.setAttribute('stroke', 'currentColor'); p.setAttribute('stroke-width', f ? '1.6' : '2');
  p.setAttribute('stroke-linecap', 'round'); p.setAttribute('stroke-linejoin', 'round');
  s.append(p); return s;
}
const coll = new Intl.Collator('es', { sensitivity: 'base', numeric: true });
const norm = (s) => String(s || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');
// Identificador de canción para sincronizar con el teléfono: el sello (uuid) o, sin él, el título normalizado.
const fpOf = (t) => String(t || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/[^\p{L}\p{N}]/gu, '');
const sidOf = (s) => s.mid || (fpOf(s.title) ? 'fp:' + fpOf(s.title) : '');
const fmt = (s) => { s = Math.max(0, Math.floor(s || 0)); const m = Math.floor(s / 60), r = s % 60; return m + ':' + String(r).padStart(2, '0'); };
const fmtH = (sec) => { const hh = sec / 3600; return hh >= 1 ? hh.toFixed(1) + ' h' : Math.round(sec / 60) + ' min'; };
let toastT;
function toast(msg) { const t = $('#toast'); t.textContent = msg; t.classList.remove('hidden'); clearTimeout(toastT); toastT = setTimeout(() => t.classList.add('hidden'), 2200); }

// ───────────────────────── estado ─────────────────────────
const DEF = {
  folders: [], theme: 'obsidiana', sortKey: 'title', sortAsc: true, volume: 0.8, boost: 0, speed: 1,
  shuffle: false, repeat: 0, eq: [0, 0, 0, 0, 0], bass: 0, favorites: {}, playlists: [], plays: {}, last: null,
  normalize: false, normTarget: 1, gains: {}, xfade: 0, viewMode: 0, fx: 0, liveBg: true, bubble: 1, artistPhotos: true, autoStamp: false, artistFix: {}, dateFix: {}
};
const store = Object.assign({}, DEF, API.getStore() || {});
const save = (k) => API.setStore(k, store[k]);

const S = {
  songs: [], byId: new Map(), albums: [], artists: [],
  view: { name: 'home' }, history: [], query: '', scanning: false,
  queue: [], orig: [], qi: -1, label: '', playing: false, counted: false,
  sleepEnd: 0, sleepTrack: false, sleepQueue: false, lyricsOn: false, immersive: false, queueOpen: false, selId: null
};
const getSong = (id) => S.byId.get(id);

function indexLibrary(songs) {
  // Artistas puestos a mano (o recibidos del teléfono): solo sobreescriben el que trae el archivo.
  const fx = store.artistFix;
  if (fx) for (const s of songs) { const k = sidOf(s); if (k && fx[k]) s.artist = fx[k]; }
  // Fecha de añadida puesta a mano: manda sobre cualquier otra.
  const df = store.dateFix;
  if (df) for (const s of songs) { if (df[s.id] > 0) s.added = df[s.id]; }
  S.songs = songs; S.byId = new Map(songs.map((s) => [s.id, s]));
  const al = new Map(), ar = new Map();
  for (const s of songs) {
    const ak = s.album;
    if (!al.has(ak)) al.set(ak, { key: ak, name: s.album, songs: [], artists: new Set() });
    const a = al.get(ak); a.songs.push(s); a.artists.add(s.artist);
    if (!ar.has(s.artist)) ar.set(s.artist, { key: s.artist, name: s.artist, songs: [], albums: new Set() });
    const r = ar.get(s.artist); r.songs.push(s); r.albums.add(s.album);
  }
  S.albums = [...al.values()].map((a) => {
    a.songs.sort((x, y) => (x.track || 999) - (y.track || 999) || coll.compare(x.title, y.title));
    a.artist = a.artists.size > 1 ? 'Varios artistas' : [...a.artists][0];
    return a;
  }).sort((a, b) => coll.compare(a.name, b.name));
  S.artists = [...ar.values()].sort((a, b) => coll.compare(a.name, b.name));
}

// ───────────────────────── temas ─────────────────────────
const lum = (hex) => { const n = parseInt(hex.slice(1), 16); return (0.2126 * ((n >> 16) & 255) + 0.7152 * ((n >> 8) & 255) + 0.0722 * (n & 255)) / 255; };
function applyTheme(id) {
  const th = window.MUSE_THEMES.find((t) => t.id === id) || window.MUSE_THEMES.find((t) => t.id === 'obsidiana') || window.MUSE_THEMES[0];
  const root = document.documentElement.style, body = document.body;
  let dark, bg;
  if (th.img) {
    dark = true; bg = `url(${th.img})`;
    body.classList.add('img'); body.classList.remove('light');
    body.style.background = `${bg} center/cover fixed no-repeat`;
  } else {
    const avg = (lum(th.a) + lum(th.b) + lum(th.d)) / 3;
    dark = avg < 0.40;
    body.classList.remove('img'); body.classList.toggle('light', !dark);
    body.style.background = `linear-gradient(160deg, ${th.a}, ${th.b} 55%, ${th.d})`;
    body.style.backgroundAttachment = 'fixed';
  }
  const text = dark ? '#f4f4f6' : '#16161a';
  const rgb = dark ? '255,255,255' : '0,0,0';
  const set = (k, v) => root.setProperty(k, v);
  set('--text', text); set('--dim', dark ? 'rgba(244,244,246,.68)' : 'rgba(22,22,26,.68)');
  set('--accent', th.accent); set('--onaccent', lum(th.accent) > 0.45 ? '#101010' : '#ffffff');
  set('--card', `rgba(${rgb},${th.img ? .10 : .07})`); set('--stroke', `rgba(${rgb},.14)`); set('--hover', `rgba(${rgb},.09)`);
  set('--panel', dark ? 'rgba(6,6,12,.5)' : 'rgba(255,255,255,.55)');
  set('--bar', dark ? 'rgba(6,6,12,.9)' : 'rgba(250,250,252,.92)');
  store.theme = th.id; save('theme');
}

// ───────────────────────── portadas ─────────────────────────
const coverCache = new Map();
let coverActive = 0; const coverQ = [];
function coverKey(s) { return s.path; }
function pump() {
  while (coverActive < 6 && coverQ.length) {
    const job = coverQ.pop(); // lo último que pidió la pantalla es lo que se está viendo coverActive++;
    API.cover(job.song.path, job.size).then((d) => job.res(d), () => job.res(null)).finally(() => { coverActive--; pump(); });
  }
}
function getCover(song, size) {
  const k = coverKey(song) + '|' + size;
  if (!coverCache.has(k)) coverCache.set(k, new Promise((res) => { coverQ.push({ song, size, res }); pump(); }));
  return coverCache.get(k);
}
function hue(str) { let x = 0; for (let i = 0; i < str.length; i++) x = (x * 31 + str.charCodeAt(i)) % 360; return x; }
function cov(song, px, label) {
  const e = h('div', { class: 'cov', style: `width:${px}px;height:${px}px;--c1:hsl(${hue(song ? song.album : label || 'x')} 45% 38%);--c2:hsl(${(hue(song ? song.album : label || 'x') + 50) % 360} 50% 18%)` });
  e.append(icon('note', Math.round(px * 0.42)));
  if (song) {
    e.dataset.lazy = '1';
    const load = () => getCover(song, px > 500 ? 900 : px > 120 ? 400 : 120).then((d) => { if (d) { e.style.backgroundImage = `url(${d})`; e.innerHTML = ''; } });
    if (px >= 120) load(); else io.observe(Object.assign(e, { _load: load }));
  }
  return e;
}
const io = new IntersectionObserver((ents) => {
  for (const en of ents) if (en.isIntersecting) { io.unobserve(en.target); en.target._load && en.target._load(); }
}, { rootMargin: '200px' });

// ───────────────────────── lista virtual ─────────────────────────
function vlist(items, rowFn, rowH) {
  const wrap = h('div', { class: 'vl' });
  const inner = h('div', { class: 'vl-in', style: `height:${items.length * rowH}px` });
  wrap.append(inner);
  const pool = new Map();
  function paint() {
    const top = wrap.scrollTop, hg = wrap.clientHeight || 700;
    const a = Math.max(0, Math.floor(top / rowH) - 6), b = Math.min(items.length - 1, Math.ceil((top + hg) / rowH) + 6);
    for (const [i, el] of pool) if (i < a || i > b) { el.remove(); pool.delete(i); }
    for (let i = a; i <= b; i++) if (!pool.has(i)) {
      const el = rowFn(items[i], i);
      el.style.position = 'absolute'; el.style.top = i * rowH + 'px'; el.style.left = '0'; el.style.right = '0'; el.style.height = rowH + 'px';
      inner.append(el); pool.set(i, el);
    }
  }
  wrap.addEventListener('scroll', paint, { passive: true });
  new ResizeObserver(paint).observe(wrap);
  wrap.scrollToIndex = (i) => { wrap.scrollTop = Math.max(0, i * rowH - wrap.clientHeight / 2); };
  return wrap;
}

// ───────────────────────── menús y diálogos ─────────────────────────
function showMenu(x, y, items) {
  const m = $('#menu'); m.innerHTML = '';
  for (const it of items) {
    if (it === '-') { m.append(h('hr')); continue; }
    m.append(h('button', { class: (it.danger ? 'danger ' : '') + (it.check ? 'on' : ''), onclick: () => { hideMenu(); it.fn(); } }, it.check != null ? h('i', { class: 'ck' }, it.check ? '✓' : '') : null, h('span', null, it.label)));
  }
  m.classList.remove('hidden');
  const r = m.getBoundingClientRect();
  m.style.left = Math.max(6, Math.min(x, innerWidth - r.width - 8)) + 'px';
  m.style.top = Math.max(6, Math.min(y, innerHeight - r.height - 8)) + 'px';
}
function hideMenu() { $('#menu').classList.add('hidden'); }
document.addEventListener('mousedown', (e) => { if (!e.target.closest('#menu')) hideMenu(); });
function modal(title, ...content) {
  const m = $('#modal'); m.innerHTML = '';
  m.append(h('div', { class: 'box' }, h('h3', null, title), ...content));
  m.classList.remove('hidden');
  m.onmousedown = (e) => { if (e.target === m) closeModal(); };
}
function closeModal() { $('#modal').classList.add('hidden'); }

// ───────────────────────── audio ─────────────────────────
const audio = new Audio();
audio.preload = 'auto';
audio.crossOrigin = 'anonymous';
let ac = null, eqNodes = [], bassNode, boostNode, outGain, normGain, limNode, fadeGain;
async function initAudio() {
  if (ac) return;
  ac = new AudioContext({ latencyHint: 'playback' });
  const src = ac.createMediaElementSource(audio);
  const freqs = [60, 230, 910, 3600, 14000];
  eqNodes = freqs.map((f, i) => { const b = ac.createBiquadFilter(); b.type = 'peaking'; b.frequency.value = f; b.Q.value = 1.0; b.gain.value = store.eq[i] || 0; return b; });
  bassNode = ac.createBiquadFilter(); bassNode.type = 'lowshelf'; bassNode.frequency.value = 90; bassNode.gain.value = store.bass || 0;
  outGain = ac.createGain(); outGain.gain.value = store.volume;
  let last = src; for (const n of [...eqNodes, bassNode]) { last.connect(n); last = n; }
  normGain = ac.createGain(); limNode = ac.createDynamicsCompressor();
  limNode.threshold.value = -2; limNode.knee.value = 0; limNode.ratio.value = 20; limNode.attack.value = 0.003; limNode.release.value = 0.1;
  fadeGain = ac.createGain();
  last.connect(normGain); normGain.connect(limNode); last = limNode;
  try {
    try { await ac.audioWorklet.addModule('boost-worklet.js'); }
    catch (_) {
      const code = await (await fetch('boost-worklet.js')).text();
      await ac.audioWorklet.addModule(URL.createObjectURL(new Blob([code], { type: 'application/javascript' })));
    }
    boostNode = new AudioWorkletNode(ac, 'muse-boost', { numberOfInputs: 1, numberOfOutputs: 1, outputChannelCount: [2], channelCount: 2, channelCountMode: 'explicit' });
    boostNode.port.postMessage({ db: store.boost });
    last.connect(boostNode); boostNode.connect(fadeGain); fadeGain.connect(outGain);
  } catch (e) { console.warn('boost no disponible', e); last.connect(fadeGain); fadeGain.connect(outGain); }
  outGain.connect(ac.destination);
  if (window.U6) U6.ready(ac, normGain, fadeGain);
}
function applyFx() {
  if (!ac) return;
  eqNodes.forEach((n, i) => { n.gain.value = store.eq[i] || 0; });
  bassNode.gain.value = store.bass || 0;
  if (boostNode) boostNode.port.postMessage({ db: store.boost });
}
function applyVolume(frac = 1) { if (outGain) outGain.gain.value = store.volume * frac; }
audio.playbackRate = store.speed; audio.preservesPitch = true;

// ───────────────────────── cola y reproducción ─────────────────────────
function artistOf(id) { const s = getSong(id); return s ? s.artist : ''; }
function smartOrder(ids, firstId) {
  const now = Date.now();
  const keyed = ids.map((id) => {
    const p = store.plays[id]; let w;
    if (!p || !p.n) w = 8; else { const hrs = (now - (p.last || 0)) / 3.6e6; w = 0.15 + Math.min(hrs / 24, 14) * 0.5; }
    return { id, k: Math.pow(Math.random() || 1e-9, 1 / w) };
  });
  keyed.sort((a, b) => b.k - a.k);
  const order = keyed.map((x) => x.id);
  for (let i = 1; i < order.length; i++) {
    if (artistOf(order[i]) === artistOf(order[i - 1])) {
      for (let j = i + 1; j < Math.min(order.length, i + 9); j++) {
        if (artistOf(order[j]) !== artistOf(order[i - 1])) { [order[i], order[j]] = [order[j], order[i]]; break; }
      }
    }
  }
  if (firstId) { const k = order.indexOf(firstId); if (k > 0) { order.splice(k, 1); order.unshift(firstId); } }
  return order;
}
function playList(list, startId, label, forceShuffle) {
  if (!list.length) return;
  const ids = list.map((s) => s.id);
  S.orig = ids; S.label = label || '';
  const sh = forceShuffle != null ? forceShuffle : store.shuffle;
  if (forceShuffle != null && store.shuffle !== forceShuffle) { store.shuffle = forceShuffle; save('shuffle'); }
  if (sh) { S.queue = smartOrder(ids, startId || null); S.qi = 0; }
  else { S.queue = ids.slice(); S.qi = Math.max(0, ids.indexOf(startId)); }
  loadCurrent(true);
}
async function loadCurrent(autoplay, startPos) {
  const id = S.queue[S.qi]; const song = id && getSong(id);
  if (!song) { return; }
  S.counted = false;
  audio.src = API.fileUrl(song.path);
  audio.playbackRate = store.speed;
  if (startPos) audio.addEventListener('loadedmetadata', () => { audio.currentTime = startPos; }, { once: true });
  updateBar(); markPlaying(); renderQueue(); mediaMeta(song);
  if (window.FX) FX.onTrack(song);
  if (window.U6) U6.onTrack(song);
  document.title = 'Muse';
  if (autoplay) await play();
  persistLast();
}
async function play() {
  await initAudio();
  if (ac.state === 'suspended') await ac.resume();
  if (!audio.src) { if (S.queue.length) await loadCurrent(false); else return; }
  try { await audio.play(); } catch (e) { toast('No se pudo reproducir este archivo'); next(true); }
}
function pause() { audio.pause(); }
function toggle() {
  if (!S.queue.length) { resumeLast(true); return; }
  if (audio.paused) play(); else pause();
}
function next(auto) {
  if (!S.queue.length) return;
  if (S.qi + 1 < S.queue.length) { S.qi++; loadCurrent(true); return; }
  if (store.repeat === 2 || (store.repeat === 0 && !auto)) {
    if (store.repeat === 2 || !auto) {
      if (store.shuffle) { const cur = S.queue[S.qi]; let o = smartOrder(S.orig); if (o[0] === cur && o.length > 1) o.push(o.shift()); S.queue = o; }
      S.qi = 0; loadCurrent(true); return;
    }
  }
  if (auto) { audio.pause(); S.qi = 0; loadCurrent(false); }
}
function prev() {
  if (!S.queue.length) return;
  if (audio.currentTime > 3 || S.qi === 0) { audio.currentTime = 0; return; }
  S.qi--; loadCurrent(true);
}
function seek(t) { if (isFinite(t)) audio.currentTime = Math.max(0, Math.min(t, audio.duration || t)); }
function setShuffle(on) {
  store.shuffle = on; save('shuffle');
  if (S.queue.length) {
    const cur = S.queue[S.qi];
    if (on) { S.queue = smartOrder(S.queue.filter((x) => x !== cur)); S.queue.unshift(cur); S.qi = 0; }
    else { const o = S.orig.length ? S.orig : S.queue; S.queue = o.slice(); S.qi = Math.max(0, S.queue.indexOf(cur)); }
    renderQueue();
  }
  updateBar();
}
function cycleRepeat() { store.repeat = (store.repeat + 1) % 3; save('repeat'); updateBar(); toast(['Repetir: apagado', 'Repetir: toda la lista', 'Repetir: una canción'][store.repeat]); }
function setSpeed(v) { store.speed = v; save('speed'); audio.playbackRate = v; audio.preservesPitch = true; }
function setVol(v) { store.volume = Math.min(1, Math.max(0, v)); save('volume'); applyVolume(); updateVolUI(); }

audio.addEventListener('play', () => { S.playing = true; updateBar(); if ('mediaSession' in navigator) navigator.mediaSession.playbackState = 'playing'; });
audio.addEventListener('pause', () => { S.playing = false; updateBar(); persistLast(); if ('mediaSession' in navigator) navigator.mediaSession.playbackState = 'paused'; });
audio.addEventListener('ended', () => {
  if (S.sleepTrack) { S.sleepTrack = false; updateBar(); toast('Música detenida (fin de la canción)'); audio.pause(); if (S.qi + 1 < S.queue.length) { S.qi++; loadCurrent(false); } return; }
  if (S.sleepQueue && S.qi >= S.queue.length - 1) { S.sleepQueue = false; updateBar(); toast('Música detenida (fin de la cola)'); audio.pause(); return; }
  if (store.repeat === 1) { audio.currentTime = 0; play(); } else next(true);
});
audio.addEventListener('error', () => { if (S.queue.length > 1) { toast('Archivo no compatible, se salta'); next(true); } });
let lastSeekPaint = 0;
audio.addEventListener('timeupdate', () => {
  const now = performance.now(); if (now - lastSeekPaint < 200) return; lastSeekPaint = now;
  paintSeek();
  if (window.U6) U6.tick();
  if (window.U4 && S.playerOpen && S.lyricsOn) U4.tick();
  if (window.FX) FX.onTime();
  if (!S.counted && audio.currentTime > 15) {
    S.counted = true; const id = S.queue[S.qi];
    if (id) { const p = store.plays[id] || { n: 0, last: 0 }; p.n++; p.last = Date.now(); store.plays[id] = p; save('plays'); }
  }
});
let saveTick = 0;
setInterval(() => {
  if (S.playing && ++saveTick % 10 === 0) persistLast();
  // temporizador de apagado
  if (S.sleepEnd) {
    const left = S.sleepEnd - Date.now();
    if (left <= 0) { S.sleepEnd = 0; applyVolume(1); audio.pause(); toast('Temporizador: música detenida'); updateBar(); }
    else if (left < 15000) applyVolume(left / 15000);
  }
  updateSleepUI();
}, 1000);
function persistLast() {
  if (!S.queue.length) return;
  store.last = { ids: S.orig.length ? S.orig : S.queue, queue: S.queue, qi: S.qi, pos: audio.currentTime || 0, label: S.label };
  save('last');
}
function resumeLast(autoplay) {
  const l = store.last; if (!l) return;
  const q = (l.queue || l.ids || []).filter((id) => getSong(id));
  if (!q.length) return;
  S.queue = q; S.orig = (l.ids || q).filter((id) => getSong(id)); S.label = l.label || '';
  const cur = (l.queue || [])[l.qi]; S.qi = Math.max(0, q.indexOf(cur));
  loadCurrent(autoplay, l.pos || 0);
}
function mediaMeta(song) {
  if (!('mediaSession' in navigator)) return;
  navigator.mediaSession.metadata = new MediaMetadata({ title: song.title, artist: song.artist, album: song.album });
  getCover(song, 400).then((d) => { if (d && S.queue[S.qi] === song.id) navigator.mediaSession.metadata = new MediaMetadata({ title: song.title, artist: song.artist, album: song.album, artwork: [{ src: d, sizes: '400x400', type: 'image/jpeg' }] }); });
}
if ('mediaSession' in navigator) {
  const set = (a, f) => { try { navigator.mediaSession.setActionHandler(a, f); } catch (_) {} };
  set('play', () => play()); set('pause', () => pause());
  set('previoustrack', () => prev()); set('nexttrack', () => next(false));
  set('seekto', (d) => seek(d.seekTime));
}

// ───────────────────────── favoritos / listas ─────────────────────────
const isFav = (id) => !!store.favorites[id];
function toggleFav(id) { if (store.favorites[id]) delete store.favorites[id]; else store.favorites[id] = 1; save('favorites'); updateBar(); markPlaying(); if (S.view.name === 'favs') render(); }
function newPlaylist(name, ids) {
  const pl = { id: Date.now().toString(36), name: name || 'Nueva lista', ids: ids || [] };
  store.playlists.push(pl); save('playlists'); return pl;
}
function addToPlaylist(pl, ids) {
  for (const id of ids) if (!pl.ids.includes(id)) pl.ids.push(id);
  save('playlists'); toast(`Añadido a «${pl.name}»`);
}
function pickPlaylist(ids) {
  const box = [];
  for (const pl of store.playlists) box.push(h('button', { class: 'opt', onclick: () => { addToPlaylist(pl, ids); closeModal(); } }, pl.name + ` · ${pl.ids.length}`));
  box.push(h('button', { class: 'opt', style: 'color:var(--accent);font-weight:700', onclick: () => askName('Nueva lista', '', (n) => { const pl = newPlaylist(n, []); addToPlaylist(pl, ids); if (S.view.name === 'playlists') render(); }) }, '+ Nueva lista…'));
  modal('Añadir a una lista', ...box);
}
function askName(title, value, cb) {
  const inp = h('input', { value, placeholder: 'Nombre' });
  const go = () => { const v = inp.value.trim(); if (v) { closeModal(); cb(v); } };
  inp.addEventListener('keydown', (e) => { if (e.key === 'Enter') go(); });
  modal(title, inp, h('div', { style: 'display:flex;gap:10px;justify-content:flex-end;margin-top:14px' }, h('button', { class: 'btn ghost', onclick: closeModal }, 'Cancelar'), h('button', { class: 'btn', onclick: go }, 'Aceptar')));
  setTimeout(() => { inp.focus(); inp.select(); }, 30);
}

// ───────────────────────── ordenar / filtrar ─────────────────────────
const SORTS = { title: 'Título', artist: 'Artista', album: 'Álbum', added: 'Añadidas', duration: 'Duración', plays: 'Más escuchadas' };
function sortSongs(list) {
  const k = store.sortKey, dir = store.sortAsc ? 1 : -1;
  const cmp = {
    title: (a, b) => coll.compare(a.title, b.title), artist: (a, b) => coll.compare(a.artist, b.artist) || coll.compare(a.title, b.title),
    album: (a, b) => coll.compare(a.album, b.album) || (a.track - b.track), added: (a, b) => a.added - b.added,
    duration: (a, b) => a.dur - b.dur, plays: (a, b) => ((store.plays[a.id] || {}).n || 0) - ((store.plays[b.id] || {}).n || 0)
  }[k] || (() => 0);
  return list.slice().sort((a, b) => cmp(a, b) * dir);
}
function filterSongs(list) {
  if (window.U8) list = U8.byDate(list);
  const q = norm(S.query).trim(); if (!q) return list;
  const words = q.split(/\s+/);
  return list.filter((s) => { const hay = norm(s.title + ' ' + s.artist + ' ' + s.album); return words.every((w) => hay.includes(w)); });
}

// ───────────────────────── filas ─────────────────────────
function songRow(list, label) {
  return (s, i) => {
    const playing = S.queue[S.qi] === s.id;
    const row = h('div', { class: 'row' + (playing ? ' cur' : ''), 'data-id': s.id },
      h('div', { class: 'n' }, h('span', null, i + 1), h('span', { class: 'pl' }, icon('play', 18))),
      cov(s, 40),
      h('div', { class: 't' }, s.title),
      h('div', { class: 'a' }, s.artist),
      h('div', { class: 'al', title: new Date(s.added).toLocaleString('es') }, S.sortKey === 'added' || store.sortKey === 'added' ? new Date(s.added).toLocaleString('es', { dateStyle: 'medium', timeStyle: 'medium' }) : s.album),
      h('button', { class: 'ibtn heart' + (isFav(s.id) ? ' on' : ''), onclick: (e) => { e.stopPropagation(); toggleFav(s.id); row.querySelector('.heart').classList.toggle('on', isFav(s.id)); row.querySelector('.heart').replaceChildren(icon('heart', 18, isFav(s.id))); } }, icon('heart', 18, isFav(s.id))),
      h('div', { class: 'd' }, fmt(s.dur)));
    row.addEventListener('dblclick', () => playList(list, s.id, label));
    row.querySelector('.n').addEventListener('click', () => playList(list, s.id, label));
    row.addEventListener('contextmenu', (e) => { e.preventDefault(); songMenu(e.clientX, e.clientY, s, list, label); });
    return row;
  };
}
function songMenu(x, y, s, list, label) {
  const items = [
    { label: 'Reproducir', fn: () => playList(list, s.id, label) },
    { label: 'Reproducir a continuación', fn: () => { if (!S.queue.length) playList([s], s.id, ''); else { S.queue.splice(S.qi + 1, 0, s.id); renderQueue(); toast('Se reproducirá a continuación'); } } },
    { label: 'Añadir a la cola', fn: () => { if (!S.queue.length) playList([s], s.id, ''); else { S.queue.push(s.id); renderQueue(); toast('Añadida a la cola'); } } },
    '-',
    { label: isFav(s.id) ? 'Quitar de favoritas' : 'Añadir a favoritas', fn: () => { toggleFav(s.id); render(); } },
    { label: 'Añadir a una lista…', fn: () => pickPlaylist([s.id]) },
    '-',
    { label: 'Ir al álbum', fn: () => go({ name: 'detail', type: 'album', key: s.album }) },
    { label: 'Ir al artista', fn: () => go({ name: 'detail', type: 'artist', key: s.artist }) },
    { label: 'Información', fn: () => window.U8 && U8.info(s) },
    { label: 'Importar letra (.lrc)…', fn: () => window.U8 && U8.importLyrics(s) },
    { label: 'Asignar artista…', fn: () => window.U7 && U7.assignArtist(s) },
    { label: 'Fecha de añadida…', fn: () => window.U7 && U7.setDate(s) },
    ...(window.FX ? FX.coverItems(s) : []),
    { label: 'Mostrar en el Explorador', fn: () => API.showInFolder(s.path) }
  ];
  if (S.view.name === 'detail' && S.view.type === 'playlist') {
    items.push('-', { label: 'Quitar de esta lista', danger: true, fn: () => { const pl = store.playlists.find((p) => p.id === S.view.key); if (pl) { pl.ids = pl.ids.filter((i) => i !== s.id); save('playlists'); render(); } } });
  }
  showMenu(x, y, items);
}
function markPlaying() {
  const cur = S.queue[S.qi];
  document.querySelectorAll('.sc[data-id]').forEach((r) => r.classList.toggle('cur', r.dataset.id === cur));
  document.querySelectorAll('.row[data-id]').forEach((r) => r.classList.toggle('cur', r.dataset.id === cur));
  document.querySelectorAll('.qrow[data-id]').forEach((r) => r.classList.toggle('cur', r.dataset.id === cur));
}

// ───────────────────────── navegación ─────────────────────────
function go(view) { S.history.push(S.view); S.view = view; render(); }
function nav(name) { S.history = []; S.view = { name }; S.query = ''; render(); }
function back() { S.view = S.history.pop() || { name: 'songs' }; render(); }

const NAVS = [['home', 'home', 'Inicio'], ['songs', 'note', 'Canciones'], ['albums', 'album', 'Álbumes'], ['artists', 'person', 'Artistas'], ['playlists', 'lists', 'Listas'], ['favs', 'heart', 'Favoritas']];
const MORE = [['stats', 'info', 'Tu resumen'], ['themes', 'palette', 'Temas'], ['eq', 'tune', 'Ecualizador'], ['settings', 'settings', 'Ajustes']];
function renderSide() {
  const side = $('#side'); side.innerHTML = '';
  side.append(h('div', { class: 'logo' }, h('img', { src: 'img/icon.png', alt: '' }), 'Muse'));
  const base = S.view.name === 'detail' ? (S.history.find((v) => v.name !== 'detail') || { name: '' }).name : S.view.name;
  for (const [n, ic, lb] of NAVS) side.append(h('button', { class: 'nav' + (base === n ? ' sel' : ''), onclick: () => nav(n) }, icon(ic, 21, n === 'favs' && base === n), lb));
  side.append(h('div', { class: 'sec' }, 'MÁS'));
  for (const [n, ic, lb] of MORE) side.append(h('button', { class: 'nav' + (base === n ? ' sel' : ''), onclick: () => nav(n) }, icon(ic, 21), lb));
  side.append(h('div', { class: 'keys' }, h('b', null, 'Atajos'), h('br'), 'Espacio · pausa', h('br'), 'Ctrl + ← / → · anterior / siguiente', h('br'), 'Shift + ← / → · ±10 s', h('br'), 'Ctrl + ↑ / ↓ · volumen', h('br'), 'Ctrl + F · buscar', h('br'), 'Ctrl + S · aleatorio', h('br'), 'M · silenciar'));
}

function renderTop(title, opts = {}) {
  const top = $('#top'); top.innerHTML = '';
  if (opts.back) top.append(h('button', { class: 'ibtn', onclick: back, title: 'Volver' }, icon('back')));
  top.append(h('h1', null, title));
  if (opts.sort) {
    const keys = Object.keys(SORTS);
    const sel = !window.FX ? h('span') : FX.dropdown(keys.map((k) => SORTS[k]), Math.max(0, keys.indexOf(store.sortKey)), (i) => { store.sortKey = keys[i]; save('sortKey'); render(); }, 'Ordenar');
    top.append(sel, h('button', { class: 'ibtn', title: store.sortAsc ? 'Ascendente' : 'Descendente', onclick: () => { store.sortAsc = !store.sortAsc; save('sortAsc'); render(); } }, icon(store.sortAsc ? 'back' : 'back').cloneNode(true)));
    top.lastChild.firstChild.style.transform = store.sortAsc ? 'rotate(90deg)' : 'rotate(-90deg)';
    if (window.U8) top.append(U8.dateSelect());
    if (window.FX) top.append(FX.viewSelect());
  }
  if (opts.gview && window.FX) top.append(FX.groupSelect(opts.gview));
  if (opts.search) {
    const inp = h('input', { id: 'q', placeholder: 'Buscar título, artista o álbum', value: S.query, oninput: (e) => { S.query = e.target.value; clearTimeout(S._qt); S._qt = setTimeout(() => { const pos = e.target.selectionStart; render(true); const q = $('#q'); q.focus(); q.setSelectionRange(pos, pos); }, 160); } });
    top.append(h('div', { class: 'search' }, icon('search', 18), inp));
  }
}

function emptyState(ic, title, text, btns) {
  return h('div', { class: 'empty' }, icon(ic, 54), h('h2', null, title), h('div', null, text), btns ? h('div', { class: 'btns' }, btns) : null);
}

function render(keepTop) {
  renderSide();
  const view = $('#view'); view.innerHTML = '';
  const v = S.view;
  if (!store.folders.length && !S.songs.length && ['home', 'songs', 'albums', 'artists', 'favs'].includes(v.name)) {
    renderTop('Bienvenido a Muse');
    view.append(emptyState('folder', 'Elige dónde está tu música', 'Muse leerá tus archivos MP3, FLAC, OGG, M4A y WAV. No sube nada a internet.', [
      h('button', { class: 'btn', onclick: useMusicFolder }, 'Usar mi carpeta Música'),
      h('button', { class: 'btn ghost', onclick: addFolders }, 'Elegir otra carpeta…')]));
    return;
  }
  switch (v.name) {
    case 'home': return window.U5 ? U5.home(view) : viewSongs(view, keepTop);
    case 'songs': return viewSongs(view, keepTop);
    case 'albums': return viewAlbums(view, keepTop);
    case 'artists': return viewArtists(view, keepTop);
    case 'playlists': return viewPlaylists(view);
    case 'favs': return viewFavs(view, keepTop);
    case 'detail': return viewDetail(view, keepTop);
    case 'stats': return viewStats(view);
    case 'themes': return viewThemes(view);
    case 'eq': return viewEq(view);
    case 'settings': return viewSettings(view);
  }
}

// ───────────────────────── vistas ─────────────────────────
function mixesBar() {
  const mk = (label, fn) => h('button', { class: 'chip', onclick: fn }, label);
  return h('div', { class: 'mixes' },
    mk('🎲 Mezcla inteligente', () => playList(S.songs, null, 'Mezcla inteligente', true)),
    mk('🔥 Más escuchadas', () => go({ name: 'detail', type: 'mix', key: 'top' })),
    mk('💎 Redescubre', () => go({ name: 'detail', type: 'mix', key: 'redis' })),
    mk('🆕 Recién añadidas', () => go({ name: 'detail', type: 'mix', key: 'new' })));
}
function resumeCard() {
  const l = store.last; if (!l || S.playing || S.queue.length) return null;
  const q = (l.queue || []).filter((id) => getSong(id)); if (!q.length) return null;
  const s = getSong((l.queue || [])[l.qi]) || getSong(q[0]);
  return h('div', { class: 'resume', onclick: () => resumeLast(true) }, cov(s, 54), h('div', null, h('small', null, 'CONTINUAR ESCUCHANDO'), h('div', { style: 'font-weight:700' }, s.title), h('div', { style: 'color:var(--dim);font-size:12px' }, (l.label || 'Última lista') + ' · ' + q.length + ' canciones')));
}
function songTable(list, label) {
  const frag = document.createDocumentFragment();
  frag.append(h('div', { class: 'rowhead' }, h('div', { style: 'text-align:center' }, '#'), h('div'), h('div', null, 'Título'), h('div', null, 'Artista'), h('div', null, 'Álbum'), h('div'), h('div', { style: 'text-align:right' }, 'Dur.')));
  frag.append(vlist(list, songRow(list, label), 56));
  return frag;
}
function songCollection(list, label) { return window.FX && store.viewMode > 0 ? FX.collection(list, label) : songTable(list, label); }
function viewSongs(view, keepTop) {
  if (!keepTop) renderTop('Canciones', { sort: true, search: true });
  const list = sortSongs(filterSongs(S.songs));
  if (!S.songs.length) { view.append(emptyState('note', S.scanning ? 'Buscando música…' : 'No se encontraron canciones', 'Añade carpetas en Ajustes.', [h('button', { class: 'btn', onclick: () => nav('settings') }, 'Ir a Ajustes')])); return; }
  if (!S.query) { const rc = resumeCard(); if (rc) view.append(rc); view.append(mixesBar()); }
  view.append(h('div', { class: 'count' }, `${list.length} canciones` + (S.query ? ' encontradas' : '')));
  if (!list.length) { view.append(emptyState('search', 'Sin resultados', 'Prueba con otra búsqueda.')); return; }
  view.append(songCollection(list, 'Canciones'));
}
function viewFavs(view, keepTop) {
  if (!keepTop) renderTop('Favoritas', { sort: true, search: true });
  const list = sortSongs(filterSongs(S.songs.filter((s) => isFav(s.id))));
  if (!list.length) { view.append(emptyState('heart', 'Sin favoritas', 'Pulsa el corazón en una canción para marcarla.')); return; }
  view.append(h('div', { class: 'mixes' }, h('button', { class: 'btn', onclick: () => playList(list, null, 'Favoritas') }, icon('play', 18), 'Reproducir'), h('button', { class: 'btn ghost', onclick: () => playList(list, null, 'Favoritas', true) }, icon('shuffle', 18), 'Aleatorio')));
  view.append(h('div', { class: 'count' }, `${list.length} favoritas`));
  view.append(songCollection(list, 'Favoritas'));
}
function groupMenu(x, y, songs, label, extra) {
  const ids = songs.map((s) => s.id);
  showMenu(x, y, [
    { label: 'Reproducir', fn: () => songs.length && playList(songs, null, label, false) },
    { label: 'Aleatorio', fn: () => songs.length && playList(songs, null, label, true) },
    { label: 'Añadir a la cola', fn: () => { if (!S.queue.length) playList(songs, null, label, false); else { S.queue.push(...ids); renderQueue(); toast('Añadidas a la cola'); } } },
    '-',
    { label: 'Añadir a una lista…', fn: () => pickPlaylist(ids) },
    ...(extra || [])]);
}
function viewAlbums(view, keepTop) {
  if (!keepTop) renderTop('Álbumes', { search: true, gview: 'albumView' });
  const q = norm(S.query).trim();
  const list = S.albums.filter((a) => !q || norm(a.name + ' ' + a.artist).includes(q));
  if (window.FX) { view.append(FX.groupCollection(list.map((a) => ({ title: a.name, sub: a.artist + ' · ' + a.songs.length + (a.songs.length === 1 ? ' canción' : ' canciones'), song: a.songs[0],
    onClick: () => go({ name: 'detail', type: 'album', key: a.key }), menu: (x, y) => groupMenu(x, y, a.songs, a.name) })), 'albumView')); return; }
  view.append(h('div', { class: 'scroll' }, h('div', { class: 'grid' }, list.map((a) =>
    h('div', { class: 'card', onclick: () => go({ name: 'detail', type: 'album', key: a.key }) }, cov(a.songs[0], 160), h('div', { class: 'cn' }, a.name), h('div', { class: 'cs' }, a.artist + ' · ' + a.songs.length))))));
}
function viewArtists(view, keepTop) {
  if (!keepTop) renderTop('Artistas', { search: true, gview: 'artistView' });
  const q = norm(S.query).trim();
  const list = S.artists.filter((a) => !q || norm(a.name).includes(q));
  if (window.FX) { view.append(FX.groupCollection(list.map((a) => ({ title: a.name, sub: a.songs.length + (a.songs.length === 1 ? ' canción' : ' canciones') + ' · ' + a.albums.size + (a.albums.size === 1 ? ' álbum' : ' álbumes'), song: a.songs[0],
    onClick: () => go({ name: 'detail', type: 'artist', key: a.key }), menu: (x, y) => groupMenu(x, y, a.songs, a.name) })), 'artistView')); return; }
  view.append(h('div', { class: 'scroll' }, h('div', { class: 'grid' }, list.map((a) =>
    h('div', { class: 'card round', onclick: () => go({ name: 'detail', type: 'artist', key: a.key }) }, cov(a.songs[0], 160), h('div', { class: 'cn', style: 'text-align:center' }, a.name), h('div', { class: 'cs', style: 'text-align:center' }, a.songs.length + ' canciones'))))));
}
function createPlaylistFlow() { askName('Nueva lista', '', (n) => { const pl = newPlaylist(n, []); go({ name: 'detail', type: 'playlist', key: pl.id }); songPicker(pl); }); }
function viewPlaylists(view) {
  renderTop('Listas', { gview: 'listView' });
  $('#top').append(h('button', { class: 'btn', onclick: createPlaylistFlow }, icon('add', 18), 'Nueva lista'));
  if (!store.playlists.length) { view.append(emptyState('lists', 'Aún no tienes listas', 'Crea una y elige las canciones que quieras, o usa clic derecho → «Añadir a una lista» en canciones, álbumes y artistas.', [h('button', { class: 'btn', onclick: createPlaylistFlow }, icon('add', 18), 'Crear mi primera lista')])); return; }
  const items = store.playlists.map((pl) => {
    const songs = pl.ids.map(getSong).filter(Boolean);
    return { title: pl.name, sub: pl.ids.length + (pl.ids.length === 1 ? ' canción' : ' canciones'), song: songs[0] || null,
      onClick: () => go({ name: 'detail', type: 'playlist', key: pl.id }),
      menu: (x, y) => showMenu(x, y, [
        { label: 'Reproducir', fn: () => songs.length && playList(songs, null, pl.name, false) },
        { label: 'Aleatorio', fn: () => songs.length && playList(songs, null, pl.name, true) },
        '-',
        { label: 'Añadir canciones…', fn: () => songPicker(pl) },
        { label: 'Renombrar', fn: () => askName('Renombrar lista', pl.name, (n) => { pl.name = n; save('playlists'); render(); }) },
        { label: 'Eliminar', danger: true, fn: () => { store.playlists = store.playlists.filter((p) => p.id !== pl.id); save('playlists'); render(); } }]) };
  });
  if (window.FX) { view.append(FX.groupCollection(items, 'listView')); return; }
  view.append(h('div', { class: 'scroll' }, h('div', { class: 'grid' }, store.playlists.map((pl) => {
    const first = getSong(pl.ids.find((i) => getSong(i)));
    return h('div', { class: 'card', onclick: () => go({ name: 'detail', type: 'playlist', key: pl.id }) }, cov(first || null, 160, pl.name), h('div', { class: 'cn' }, pl.name), h('div', { class: 'cs' }, pl.ids.length + ' canciones'));
  }))));
}
// Elegir canciones (con búsqueda) para meterlas en una lista.
function songPicker(pl) {
  const sel = new Set(); let q = '';
  const list = h('div', { class: 'plist' });
  const btn = h('button', { class: 'btn' }, 'Añadir');
  const upd = () => { btn.textContent = sel.size ? `Añadir (${sel.size})` : 'Añadir'; btn.disabled = !sel.size; btn.style.opacity = sel.size ? 1 : .5; };
  const draw = () => {
    list.replaceChildren();
    const n = norm(q).trim();
    const src = S.songs.filter((s) => !pl.ids.includes(s.id) && (!n || norm(s.title + ' ' + s.artist + ' ' + s.album).includes(n))).slice(0, 150);
    if (!src.length) list.append(h('div', { style: 'padding:14px;color:var(--dim)' }, n ? 'Sin resultados.' : 'Ya están todas tus canciones en esta lista.'));
    for (const s of src) {
      const chk = h('input', { type: 'checkbox', class: 'chk' }); chk.checked = sel.has(s.id);
      const row = h('div', { class: 'prow' + (sel.has(s.id) ? ' on' : '') }, chk, cov(s, 38), h('div', { style: 'min-width:0' }, h('div', { class: 't' }, s.title), h('div', { class: 'a' }, s.artist)));
      const tog = () => { if (sel.has(s.id)) sel.delete(s.id); else sel.add(s.id); chk.checked = sel.has(s.id); row.classList.toggle('on', sel.has(s.id)); upd(); };
      row.addEventListener('click', (e) => { if (e.target !== chk) tog(); else { chk.checked ? sel.add(s.id) : sel.delete(s.id); row.classList.toggle('on', chk.checked); upd(); } });
      list.append(row);
    }
  };
  const inp = h('input', { placeholder: 'Buscar para añadir…', oninput: (e) => { q = e.target.value; clearTimeout(songPicker._t); songPicker._t = setTimeout(draw, 120); } });
  btn.onclick = () => { if (!sel.size) return; addToPlaylist(pl, [...sel]); closeModal(); render(); };
  upd(); draw();
  modal('Añadir canciones a «' + pl.name + '»', h('div', { class: 'picker' }, inp, list,
    h('div', { class: 'pfoot' }, h('button', { class: 'btn ghost', onclick: closeModal }, 'Cancelar'), btn)));
  setTimeout(() => inp.focus(), 30);
}
function mixList(key) {
  const now = Date.now();
  if (key === 'top') return { title: 'Más escuchadas', list: S.songs.filter((s) => (store.plays[s.id] || {}).n).sort((a, b) => store.plays[b.id].n - store.plays[a.id].n).slice(0, 100) };
  if (key === 'new') return { title: 'Recién añadidas', list: S.songs.slice().sort((a, b) => b.added - a.added).slice(0, 100) };
  const old = S.songs.filter((s) => { const p = store.plays[s.id]; return !p || (now - (p.last || 0)) > 30 * 864e5; });
  return { title: 'Redescubre', list: smartOrder(old.map((s) => s.id)).slice(0, 100).map(getSong) };
}
function viewDetail(view, keepTop) {
  const v = S.view; let title = '', sub = '', list = [], first = null, ordered = true, label = '';
  if (v.type === 'album') { const a = S.albums.find((x) => x.key === v.key); if (!a) return back(); title = a.name; sub = a.artist + ' · ' + a.songs.length + ' canciones · ' + fmtH(a.songs.reduce((t, s) => t + s.dur, 0)); list = a.songs; }
  else if (v.type === 'artist') { const a = S.artists.find((x) => x.key === v.key); if (!a) return back(); title = a.name; sub = a.songs.length + ' canciones · ' + a.albums.size + ' álbumes'; list = sortSongs(a.songs); }
  else if (v.type === 'playlist') { const pl = store.playlists.find((p) => p.id === v.key); if (!pl) return back(); title = pl.name; list = pl.ids.map(getSong).filter(Boolean); sub = list.length + ' canciones'; }
  else { const m = mixList(v.key); title = m.title; list = m.list; sub = list.length + ' canciones'; }
  label = title; first = list[0] || null;
  if (!keepTop) renderTop(title, { back: true, search: false });
  const acts = [
    h('button', { class: 'btn', onclick: () => list.length && playList(list, null, label, false) }, icon('play', 18), 'Reproducir'),
    h('button', { class: 'btn ghost', onclick: () => list.length && playList(list, null, label, true) }, icon('shuffle', 18), 'Aleatorio')];
  if (v.type === 'album' || v.type === 'artist') acts.push(h('button', { class: 'btn ghost', onclick: () => list.length && pickPlaylist(list.map((s) => s.id)) }, icon('lists', 18), 'Añadir a una lista'));
  if (v.type === 'playlist') {
    acts.push(h('button', { class: 'btn ghost', onclick: () => songPicker(store.playlists.find((p) => p.id === v.key)) }, icon('add', 18), 'Añadir canciones'));
    acts.push(h('button', { class: 'btn ghost', onclick: () => { const pl = store.playlists.find((p) => p.id === v.key); askName('Renombrar lista', pl.name, (n) => { pl.name = n; save('playlists'); render(); }); } }, 'Renombrar'));
    acts.push(h('button', { class: 'btn ghost', onclick: () => { store.playlists = store.playlists.filter((p) => p.id !== v.key); save('playlists'); back(); } }, icon('del', 18), 'Eliminar'));
  }
  if (v.type === 'artist' && window.U5) { U5.artist(view, S.artists.find((x) => x.key === v.key), list, label, acts, sub); return; }
  view.append(h('div', { class: 'head' }, cov(first, 190, title), h('div', null, h('h2', null, title), h('div', { class: 'sub' }, sub), h('div', { class: 'acts' }, acts))));
  if (!list.length) { view.append(emptyState('note', 'Vacío', 'No hay canciones aquí todavía.', v.type === 'playlist' ? [h('button', { class: 'btn', onclick: () => songPicker(store.playlists.find((p) => p.id === v.key)) }, icon('add', 18), 'Añadir canciones')] : null)); return; }
  view.append(songTable(list, label));
}
function viewStats(view) {
  renderTop('Tu resumen');
  const plays = store.plays; let total = 0, listened = 0, never = 0;
  const bySong = [], byArtist = new Map(), byAlbum = new Map();
  for (const s of S.songs) {
    const n = (plays[s.id] || {}).n || 0; total += n; listened += n * s.dur; if (!n) never++;
    if (n) { bySong.push([s, n]); byArtist.set(s.artist, (byArtist.get(s.artist) || 0) + n); byAlbum.set(s.album, (byAlbum.get(s.album) || 0) + n); }
  }
  bySong.sort((a, b) => b[1] - a[1]);
  const top = (m) => [...m.entries()].sort((a, b) => b[1] - a[1]).slice(0, 8);
  const stat = (b, s) => h('div', { class: 'stat' }, h('b', null, b), h('span', null, s));
  const rank = (pos, name, n) => h('div', { class: 'rank' }, h('div', { class: 'pos' + (pos === 1 ? ' f' : '') }, pos), h('div', { class: 'nm' }, name), h('div', { class: 'ct' }, n + (n === 1 ? ' vez' : ' veces')));
  const sc = h('div', { class: 'scroll' },
    h('div', { class: 'stats' },
      stat(S.songs.length, 'canciones en tu biblioteca'), stat(fmtH(S.songs.reduce((t, s) => t + s.dur, 0)), 'de música guardada'),
      stat(total, 'reproducciones en total'), stat(fmtH(listened), 'escuchadas en Muse'),
      stat(Object.keys(store.favorites).length, 'favoritas'), stat(never, 'aún sin escuchar')));
  if (!bySong.length) sc.append(h('div', { class: 'panelc' }, 'Todavía no hay datos. Escucha música (más de 15 segundos por canción) y aquí verás tus favoritas del momento.'));
  else {
    sc.append(h('div', { class: 'panelc' }, h('h3', null, 'Canciones más escuchadas'), bySong.slice(0, 10).map(([s, n], i) => rank(i + 1, s.title + ' — ' + s.artist, n))));
    sc.append(h('div', { class: 'panelc' }, h('h3', null, 'Artistas favoritos'), top(byArtist).map(([a, n], i) => rank(i + 1, a, n))));
    sc.append(h('div', { class: 'panelc' }, h('h3', null, 'Álbumes más escuchados'), top(byAlbum).map(([a, n], i) => rank(i + 1, a, n))));
  }
  view.append(sc);
}
function viewThemes(view) {
  renderTop('Temas');
  const groups = [...new Set(window.MUSE_THEMES.map((t) => t.group))];
  const cur = window.MUSE_THEMES.find((t) => t.id === store.theme) || {};
  const sc = h('div', { class: 'scroll' });
  for (const g of groups) {
    sc.append(h('div', { class: 'sec', style: 'padding-left:0' }, g.toUpperCase()));
    sc.append(h('div', { class: 'themegrid' }, window.MUSE_THEMES.filter((t) => t.group === g).map((t) =>
      h('div', { class: 'tm' + (t.id === store.theme ? ' on' : ''), onclick: () => { applyTheme(t.id); render(); } },
        h('div', { class: 'sw', style: t.img ? `background-image:url(${t.img})` : `background:linear-gradient(160deg,${t.a},${t.b} 55%,${t.d})` }, h('i', { style: `background:${t.accent}` })),
        h('div', { class: 'nm' }, t.name)))));
  }
  view.append(sc);
  setTimeout(() => { const on = sc.querySelector('.tm.on'); if (on) on.scrollIntoView({ block: 'center' }); }, 0);
  void cur;
}
const PRESETS = { 'Plano': [0, 0, 0, 0, 0], 'Graves+': [6, 4, 0, 0, 0], 'Pop': [-1, 2, 4, 2, -1], 'Rock': [5, 3, -1, 3, 5], 'Vocal': [-2, 0, 4, 3, 0], 'Electrónica': [5, 2, 0, 2, 4], 'Jazz': [3, 2, -2, 2, 4] };
function viewEq(view) {
  renderTop('Ecualizador y volumen');
  const sc = h('div', { class: 'scroll' });
  const slider = (label, min, max, step, val, fmtv, onin) => {
    const out = h('output', null, fmtv(val));
    const inp = h('input', { type: 'range', class: 'sl', min, max, step, value: val });
    const paint = () => inp.style.setProperty('--p', ((inp.value - min) / (max - min) * 100) + '%');
    inp.addEventListener('input', () => { out.textContent = fmtv(+inp.value); paint(); onin(+inp.value); });
    paint(); return h('div', { class: 'eqrow' }, h('span', null, label), inp, out);
  };
  const boostPills = h('div', { class: 'pills' }, [0, 10, 20, 30].map((db) => h('button', { class: 'chip' + (store.boost === db ? ' on' : ''), onclick: () => { const go = () => { store.boost = db; save('boost'); applyFx(); render(true); }; if (db > 0 && !store.boost && window.U6) U6.warn(go); else go(); } }, db ? '+' + db + ' dB' : 'Normal')));
  sc.append(h('div', { class: 'panelc' }, h('h3', null, 'Amplificación'), boostPills,
    h('div', { style: 'color:var(--dim);font-size:12px;margin-top:10px' }, 'Cada nivel (+10, +20, +30) usa un compresor distinto: sube las partes suaves y densifica el sonido, así que cada escalón se nota más fuerte que el anterior sin recortarse. Cuida tus oídos y tus parlantes.')));
  const eqPanel = h('div', { class: 'panelc' }, h('h3', null, 'Ecualizador'));
  const names = ['60 Hz', '230 Hz', '910 Hz', '3.6 kHz', '14 kHz'];
  const pills = h('div', { class: 'pills', style: 'margin-bottom:10px' }, Object.entries(PRESETS).map(([n, v]) => h('button', { class: 'chip', onclick: () => { store.eq = v.slice(); save('eq'); applyFx(); render(true); } }, n)));
  eqPanel.append(pills);
  names.forEach((n, i) => eqPanel.append(slider(n, -12, 12, 1, store.eq[i] || 0, (v) => (v > 0 ? '+' : '') + v + ' dB', (v) => { store.eq[i] = v; save('eq'); applyFx(); })));
  eqPanel.append(slider('Graves potentes', 0, 12, 1, store.bass || 0, (v) => '+' + v + ' dB', (v) => { store.bass = v; save('bass'); applyFx(); }));
  sc.append(eqPanel);
  const sp = h('div', { class: 'panelc' }, h('h3', null, 'Velocidad'), h('div', { class: 'pills' }, [0.75, 0.9, 1, 1.1, 1.25, 1.5, 2].map((v) => h('button', { class: 'chip' + (store.speed === v ? ' on' : ''), onclick: () => { setSpeed(v); render(true); } }, v + '×'))));
  sc.append(sp);
  view.append(sc);
}
const plural0 = (n) => n + (n === 1 ? ' canción' : ' canciones');
function viewSettings(view) {
  renderTop('Ajustes');
  const sc = h('div', { class: 'scroll' });
  const fl = h('div', { class: 'panelc' }, h('h3', null, 'Carpetas de música'));
  if (!store.folders.length) fl.append(h('div', { style: 'color:var(--dim)' }, 'Aún no hay carpetas.'));
  const cnt = store.folders.map(() => 0), low = store.folders.map((f) => f.replace(/[\\/]+$/, '').toLowerCase());
  for (const sg of S.songs) { const sp = sg.path.toLowerCase(); for (let k = 0; k < low.length; k++) if (sp.startsWith(low[k]) && /[\\/]/.test(sp[low[k].length] || '/')) { cnt[k]++; break; } }
  store.folders.forEach((f, i) => fl.append(h('div', { class: 'set' }, icon('folder', 20), h('div', { class: 'lbl' }, f, h('small', null, S.scanning ? '' : plural0(cnt[i]))), h('button', { class: 'ibtn', title: 'Quitar', onclick: () => { store.folders.splice(i, 1); save('folders'); scanLibrary(); render(); } }, icon('close', 18)))));
  fl.append(h('div', { style: 'display:flex;gap:10px;margin-top:12px;flex-wrap:wrap' },
    h('button', { class: 'btn', onclick: addFolders }, icon('add', 18), 'Añadir carpeta'),
    h('button', { class: 'btn ghost', onclick: () => scanLibrary() }, icon('refresh', 18), 'Buscar música nueva')));
  sc.append(fl);
  const ap = h('div', { class: 'panelc' }, h('h3', null, 'Apariencia'), h('div', { class: 'set' }, icon('palette', 20), h('div', { class: 'lbl' }, 'Tema', h('small', null, (window.MUSE_THEMES.find((t) => t.id === store.theme) || {}).name || '')), h('button', { class: 'btn ghost', onclick: () => nav('themes') }, 'Cambiar')));
  sc.append(ap);
  if (window.FX) sc.append(FX.settingsPanel());
  if (window.U5) sc.append(U5.settingsPanel());
  if (window.U6) sc.append(U6.settingsPanel());
  if (window.U7) sc.append(U7.settingsPanel());
  if (window.U8) sc.append(U8.datesPanel());
  const inf = h('div', { class: 'panelc' }, h('h3', null, 'Acerca de'), h('div', { id: 'about', style: 'color:var(--dim)' }, 'Muse para Windows'));
  sc.append(inf);
  API.info().then((i) => { const a = $('#about'); if (a) a.textContent = 'Muse para Windows · versión ' + i.version + ' · tu música se queda en tu PC.'; });
  view.append(sc);
}

// ───────────────────────── barra del reproductor ─────────────────────────
function renderBar() {
  const bar = $('#bar'); bar.innerHTML = '';
  const np = h('div', { class: 'np', id: 'np' });
  const ctl = h('div', { class: 'ctl' },
    h('div', { class: 'btns' },
      h('button', { class: 'ibtn', id: 'b-shuf', title: 'Aleatorio (Ctrl+S)', onclick: () => setShuffle(!store.shuffle) }, icon('shuffle', 20)),
      h('button', { class: 'ibtn', title: 'Anterior', onclick: prev }, icon('prev', 24)),
      h('button', { class: 'play', id: 'b-play', title: 'Reproducir / pausa (Espacio)', onclick: toggle }),
      h('button', { class: 'ibtn', title: 'Siguiente', onclick: () => next(false) }, icon('next', 24)),
      h('button', { class: 'ibtn', id: 'b-rep', title: 'Repetir', onclick: cycleRepeat })),
    h('div', { class: 'seek' }, h('span', { id: 't-cur' }, '0:00'),
      h('input', { type: 'range', class: 'sl', id: 'seek', min: 0, max: 1000, value: 0, oninput: (e) => { seeking = true; e.target.style.setProperty('--p', e.target.value / 10 + '%'); $('#t-cur').textContent = fmt((e.target.value / 1000) * (audio.duration || 0)); }, onchange: (e) => { seek((e.target.value / 1000) * (audio.duration || 0)); seeking = false; } }),
      h('span', { id: 't-dur' }, '0:00')));
  const right = h('div', { class: 'right' },
    h('span', { class: 'tag', id: 'b-boost', style: 'margin-right:6px', title: 'Amplificación' }),
    h('span', { class: 'tag sleepchip', id: 'b-sleep', style: 'display:none', title: 'Tiempo para que se detenga la música' }),
    h('button', { class: 'ibtn', id: 'b-timer', title: 'Temporizador de apagado', onclick: (e) => sleepMenu(e) }, icon('timer', 20)),
    h('button', { class: 'ibtn', id: 'b-mute', title: 'Silenciar (M)', onclick: toggleMute }, icon('vol', 20)),
    h('input', { type: 'range', class: 'sl vol', id: 'vol', min: 0, max: 100, value: store.volume * 100, oninput: (e) => setVol(e.target.value / 100) }),
    h('button', { class: 'ibtn', id: 'b-queue', title: 'Cola de reproducción', onclick: toggleQueue }, icon('queue', 22)));
  bar.append(np, ctl, right);
  updateBar(); updateVolUI();
}
let seeking = false, muted = false;
function toggleMute() { muted = !muted; if (outGain) outGain.gain.value = muted ? 0 : store.volume; updateVolUI(); }
function updateVolUI() {
  const v = $('#vol'); if (!v) return;
  v.value = store.volume * 100; v.style.setProperty('--p', store.volume * 100 + '%');
  const m = $('#b-mute'); if (m) m.replaceChildren(icon(muted || store.volume === 0 ? 'mute' : 'vol', 20));
  const pv = $('#pvol'); if (pv) { pv.value = store.volume * 100; pv.style.setProperty('--p', store.volume * 100 + '%'); $('#pvolv').textContent = Math.round(store.volume * 100) + '%'; const pm = $('#pmute'); if (pm) pm.replaceChildren(icon(muted || store.volume === 0 ? 'mute' : 'vol', 22)); }
}
const sleepActive = () => !!(S.sleepEnd || S.sleepTrack || S.sleepQueue);
function sleepText() {
  if (S.sleepEnd) return fmt(Math.max(0, S.sleepEnd - Date.now()) / 1000);
  if (S.sleepTrack) return 'fin de canción';
  if (S.sleepQueue) return 'fin de cola';
  return '';
}
function updateSleepUI() {
  const t = sleepText(), on = sleepActive();
  const c = $('#b-sleep'); if (c) { c.textContent = t; c.style.display = on ? '' : 'none'; }
  const p = $('#psleep'); if (p) { p.textContent = on ? (S.sleepEnd ? 'Se detendrá en ' + t : 'Se detendrá al terminar ' + (S.sleepTrack ? 'la canción' : 'la cola')) : ''; p.style.display = on ? '' : 'none'; }
}
function setSleep(min) {
  S.sleepTrack = false; S.sleepQueue = false; S.sleepSet = min; S.sleepEnd = min ? Date.now() + min * 60000 : 0;
  applyVolume(1); updateBar(); toast(min ? `Se detendrá en ${min} min` : 'Temporizador apagado');
}
function sleepCustom() {
  const inp = h('input', { type: 'number', min: 1, max: 600, value: 20, placeholder: 'Minutos' });
  const go = () => { const v = Math.round(+inp.value); if (v >= 1 && v <= 600) { closeModal(); setSleep(v); } else toast('Escribe entre 1 y 600 minutos'); };
  inp.addEventListener('keydown', (e) => { if (e.key === 'Enter') go(); });
  modal('Detener la música en…', h('div', { style: 'display:flex;align-items:center;gap:10px' }, inp, h('span', { style: 'color:var(--dim)' }, 'minutos')),
    h('div', { style: 'display:flex;gap:10px;justify-content:flex-end;margin-top:14px' }, h('button', { class: 'btn ghost', onclick: closeModal }, 'Cancelar'), h('button', { class: 'btn', onclick: go }, 'Aceptar')));
  setTimeout(() => { inp.focus(); inp.select(); }, 30);
}
function sleepMenu(e) {
  const r = e.currentTarget.getBoundingClientRect();
  const fixed = [15, 30, 45, 60, 90];
  const items = [
    { label: 'Apagado', check: !sleepActive(), fn: () => setSleep(0) },
    { label: 'Al terminar la canción', check: S.sleepTrack, fn: () => { S.sleepEnd = 0; S.sleepQueue = false; S.sleepTrack = true; applyVolume(1); updateBar(); toast('Se detendrá al terminar la canción'); } },
    { label: 'Al terminar la cola', check: S.sleepQueue, fn: () => { S.sleepEnd = 0; S.sleepTrack = false; S.sleepQueue = true; applyVolume(1); updateBar(); toast('Se detendrá al terminar la cola'); } },
    '-', ...fixed.map((m) => ({ label: m + ' minutos', check: !!S.sleepEnd && S.sleepSet === m, fn: () => setSleep(m) })),
    { label: 'Personalizado…', check: !!S.sleepEnd && !fixed.includes(S.sleepSet), fn: sleepCustom }];
  if (S.sleepEnd) items.push('-', { label: '+15 minutos más', check: false, fn: () => { S.sleepEnd += 15 * 60000; S.sleepSet = 0; updateSleepUI(); toast('Se añadieron 15 minutos'); } });
  showMenu(r.left - 120, Math.max(6, r.top - (items.length * 38 + 20)), items);
}
function updateBar() {
  const np = $('#np'); if (!np) return;
  const id = S.queue[S.qi], s = id && getSong(id);
  np.replaceChildren();
  if (s) {
    const c = cov(s, 62); c.addEventListener('click', openPlayer);
    np.append(c, h('div', { class: 'meta', style: 'cursor:pointer', onclick: openPlayer }, h('div', { class: 'tt' }, s.title), h('div', { class: 'ar' }, s.artist)),
      h('button', { class: 'ibtn' + (isFav(s.id) ? ' on' : ''), title: 'Favorita', onclick: () => toggleFav(s.id) }, icon('heart', 20, isFav(s.id))));
  } else np.append(h('div', { class: 'ar' }, 'Elige una canción para empezar'));
  const pl = $('#b-play'); if (pl) pl.replaceChildren(icon(S.playing ? 'pause' : 'play', 24));
  const sh = $('#b-shuf'); if (sh) sh.classList.toggle('on', store.shuffle);
  const rp = $('#b-rep'); if (rp) { rp.classList.toggle('on', store.repeat > 0); rp.replaceChildren(icon(store.repeat === 1 ? 'repeat1' : 'repeat', 20)); }
  const bt = $('#b-boost'); if (bt) { bt.textContent = store.boost ? '+' + store.boost + ' dB' : ''; bt.style.display = store.boost ? '' : 'none'; }
  const tm = $('#b-timer'); if (tm) tm.classList.toggle('on', sleepActive()); updateSleepUI();
  const q = $('#b-queue'); if (q) q.classList.toggle('on', S.queueOpen);
  paintSeek(); if (S.playerOpen) renderPlayer();
  if (window.FX) FX.onBar();
}
function paintSeek() {
  if (seeking) return;
  const sk = $('#seek'); if (!sk) return;
  const d = audio.duration || (getSong(S.queue[S.qi]) || {}).dur || 0, t = audio.currentTime || 0;
  const f = d ? Math.min(1, t / d) : 0;
  sk.value = f * 1000; sk.style.setProperty('--p', f * 100 + '%');
  $('#t-cur').textContent = fmt(t); $('#t-dur').textContent = fmt(d);
  const ps = $('#pseek');
  if (ps && !pseeking) { ps.value = f * 1000; ps.style.setProperty('--p', f * 100 + '%'); $('#pt-cur').textContent = fmt(t); $('#pt-dur').textContent = fmt(d); }
}

// ───────────────────────── pantalla «Reproduciendo» ─────────────────────────
let pseeking = false;
function openPlayer() { if (!S.queue.length) return; S.playerOpen = true; renderPlayer(); }
function setImmersive(on) {
  S.immersive = on; API.fullscreen(on);
  if (on && !S.playerOpen) { if (!S.queue.length) { S.immersive = false; API.fullscreen(false); return; } S.playerOpen = true; }
  renderPlayer();
}
API.onFullscreenLeft && API.onFullscreenLeft(() => { if (S.immersive) { S.immersive = false; if (S.playerOpen) renderPlayer(); } });
function closePlayer() { if (S.immersive) { S.immersive = false; API.fullscreen(false); } S.playerOpen = false; const p = $('#pfull'); if (p) p.remove(); }
function renderPlayer() {
  const s = getSong(S.queue[S.qi]); if (!s) { closePlayer(); return; }
  let p = $('#pfull');
  if (!p) { p = h('div', { id: 'pfull' }); p.addEventListener('mousedown', (e) => { if (e.target === p) closePlayer(); }); document.body.append(p); if (window.FX) FX.syncPfull(p); }
  p.replaceChildren();
  p.classList.toggle('immersive', S.immersive); p.classList.toggle('playing', S.playing); p.classList.toggle('lyon', S.lyricsOn);
  const big = cov(s, S.immersive ? 900 : 340);
  const dur = audio.duration || s.dur || 0;
  const card = h('div', { class: 'pcard' },
    h('div', { class: 'phead' }, h('button', { class: 'ibtn', title: 'Cerrar (Esc)', onclick: closePlayer }, icon('close', 22)), h('span', null, 'REPRODUCIENDO'), h('button', { class: 'ibtn', title: S.immersive ? 'Salir de pantalla completa (F)' : 'Pantalla completa (F)', onclick: () => setImmersive(!S.immersive) }, icon(S.immersive ? 'shrink' : 'expand', 22))),
    h('div', { class: 'pcov' }, window.FX && !S.immersive ? FX.carousel(s, big) : big),
    window.U4 && S.lyricsOn ? U4.panel(s) : null,
    h('div', { class: 'pinfo' }, h('div', { style: 'min-width:0' }, h('div', { class: 'pt' }, s.title), h('div', { class: 'pa' }, s.artist)),
      h('button', { class: 'ibtn' + (isFav(s.id) ? ' on' : ''), title: 'Favorita', onclick: () => toggleFav(s.id) }, icon('heart', 28, isFav(s.id)))),
    h('input', { type: 'range', class: 'sl', id: 'pseek', min: 0, max: 1000, value: 0,
      oninput: (e) => { pseeking = true; e.target.style.setProperty('--p', e.target.value / 10 + '%'); $('#pt-cur').textContent = fmt((e.target.value / 1000) * (audio.duration || 0)); },
      onchange: (e) => { seek((e.target.value / 1000) * (audio.duration || 0)); pseeking = false; } }),
    h('div', { class: 'ptimes' }, h('span', { id: 'pt-cur' }, '0:00'),
      h('span', { class: 'skips' }, h('button', { onclick: () => seek(audio.currentTime - 10) }, '−10 s'), h('button', { onclick: () => seek(audio.currentTime + 10) }, '+10 s')),
      h('span', { id: 'pt-dur' }, fmt(dur))),
    h('div', { class: 'pctl' },
      h('button', { class: 'ibtn' + (store.shuffle ? ' on' : ''), onclick: () => setShuffle(!store.shuffle) }, icon('shuffle', 26)),
      h('button', { class: 'ibtn', onclick: prev }, icon('prev', 34)),
      h('button', { class: 'play big', onclick: toggle }, icon(S.playing ? 'pause' : 'play', 34)),
      h('button', { class: 'ibtn', onclick: () => next(false) }, icon('next', 34)),
      h('button', { class: 'ibtn' + (store.repeat > 0 ? ' on' : ''), onclick: cycleRepeat }, icon(store.repeat === 1 ? 'repeat1' : 'repeat', 26))),
    h('div', { class: 'pvolrow' },
      h('button', { class: 'ibtn', id: 'pmute', title: 'Silenciar (M)', onclick: toggleMute }, icon(muted || store.volume === 0 ? 'mute' : 'vol', 22)),
      h('input', { type: 'range', class: 'sl', id: 'pvol', min: 0, max: 100, value: store.volume * 100, style: `--p:${store.volume * 100}%`, oninput: (e) => setVol(e.target.value / 100) }),
      h('span', { id: 'pvolv', class: 'pvolv' }, Math.round(store.volume * 100) + '%')),
    h('div', { class: 'pbot' },
      h('button', { class: 'ibtn', title: 'Cola', onclick: () => { closePlayer(); if (!S.queueOpen) toggleQueue(); } }, icon('queue', 24)),
      h('button', { class: 'ibtn' + (S.lyricsOn ? ' on' : ''), title: 'Letras (L)', onclick: () => { S.lyricsOn = !S.lyricsOn; renderPlayer(); } }, icon('lyrics', 24)),
      h('button', { class: 'ibtn' + (sleepActive() ? ' on' : ''), title: 'Temporizador', onclick: (e) => sleepMenu(e) }, icon('timer', 24)),
      h('button', { class: 'ibtn', title: 'Velocidad ' + store.speed + '×', onclick: (e) => { const r = e.currentTarget.getBoundingClientRect(); showMenu(r.left - 20, r.top - 250, [0.75, 0.9, 1, 1.1, 1.25, 1.5, 2].map((v) => ({ label: v + '×' + (store.speed === v ? '  ✓' : ''), fn: () => { setSpeed(v); renderPlayer(); } }))); } }, icon('speed', 24)),
      h('button', { class: 'ibtn', title: 'Ecualizador', onclick: () => { closePlayer(); nav('eq'); } }, icon('tune', 24)),
      h('button', { class: 'ibtn', title: 'Añadir a una lista', onclick: () => pickPlaylist([s.id]) }, icon('lists', 24))));
  card.append(h('div', { class: 'psleep', id: 'psleep', style: 'display:none' }));
  p.append(card);
  paintSeek(); updateSleepUI();
}

// ───────────────────────── cola ─────────────────────────
function toggleQueue() { S.queueOpen = !S.queueOpen; $('#queue').classList.toggle('hidden', !S.queueOpen); $('#app').classList.toggle('qdock', S.queueOpen); renderQueue(); updateBar(); }
let qMore = 0;
function renderQueue() {
  const q = $('#queue'); if (!S.queueOpen) return;
  q.innerHTML = '';
  const tot = S.queue.reduce((a, id) => a + ((getSong(id) || {}).dur || 0), 0);
  const clear = () => { audio.pause(); audio.removeAttribute('src'); S.queue = []; S.orig = []; S.qi = -1; updateBar(); markPlaying(); renderQueue(); };
  const saveList = () => { if (!S.queue.length) return; askName('Guardar cola como lista', 'Mi cola', (n) => { newPlaylist(n, S.queue.slice()); toast('Lista «' + n + '» guardada'); if (S.view.name === 'playlists') render(); }); };
  q.append(h('h3', null, h('span', null, 'En cola'), h('span', null, h('button', { class: 'ibtn', onclick: toggleQueue, title: 'Cerrar (Ctrl+Q)' }, icon('close', 18)))));
  q.append(h('div', { class: 'qsub' }, S.queue.length + (S.queue.length === 1 ? ' canción' : ' canciones') + (tot ? ' · ' + fmtH(tot) : ''),
    h('span', null, h('button', { class: 'chip', onclick: saveList }, 'Guardar como lista'), h('button', { class: 'chip', onclick: clear }, 'Vaciar'))));
  if (!S.queue.length) { q.append(h('div', { class: 'empty' }, 'La cola está vacía.')); return; }
  const list = h('div', { class: 'qlist' });
  const cap = Math.max(300, qMore);
  const start = S.qi > cap - 20 ? Math.max(0, S.qi - 100) : 0, end = Math.min(S.queue.length, Math.max(cap, start + 300));
  if (start > 0) list.append(h('div', { class: 'qhd' }, '… ' + start + ' anteriores'));
  let drag = -1;
  for (let i = start; i < end; i++) {
    const id = S.queue[i];
    const s = getSong(id) || { title: '?', artist: '', album: '', path: '' };
    const r = h('div', { class: 'qrow' + (i === S.qi ? ' cur' : ''), draggable: 'true', 'data-id': id }, cov(getSong(id) ? s : null, 36), h('div', { style: 'min-width:0' }, h('div', { class: 't' }, s.title), h('div', { class: 'a' }, (i === S.qi ? 'Sonando ahora · ' : '') + s.artist)),
      h('button', { class: 'ibtn', style: 'width:30px;height:30px', title: 'Quitar', onclick: (e) => { e.stopPropagation(); S.queue.splice(i, 1); if (i < S.qi) S.qi--; else if (i === S.qi) { S.qi = Math.min(S.qi, S.queue.length - 1); if (S.qi >= 0) loadCurrent(!audio.paused); } renderQueue(); } }, icon('close', 15)));
    r.addEventListener('click', () => { if (i !== S.qi) { S.qi = i; loadCurrent(true); } });
    r.addEventListener('dragstart', (e) => { drag = i; e.dataTransfer.effectAllowed = 'move'; r.classList.add('drag'); });
    r.addEventListener('dragend', () => r.classList.remove('drag'));
    r.addEventListener('dragover', (e) => { e.preventDefault(); list.querySelectorAll('.over').forEach((x) => x.classList.remove('over')); r.classList.add('over'); });
    r.addEventListener('drop', (e) => {
      e.preventDefault(); if (drag < 0 || drag === i) return;
      const cur = S.queue[S.qi]; const [m] = S.queue.splice(drag, 1); S.queue.splice(i, 0, m);
      S.qi = S.queue.indexOf(cur); S.orig = S.queue.slice(); persistLast(); renderQueue();
    });
    list.append(r);
  }
  if (end < S.queue.length) list.append(h('button', { class: 'btn ghost', style: 'margin:8px auto', onclick: () => { qMore = end + 300; renderQueue(); } }, 'Mostrar más (' + (S.queue.length - end) + ')'));
  q.append(list);
  const c = list.querySelector('.cur'); if (c) setTimeout(() => c.scrollIntoView({ block: 'center' }), 0);
}

// ───────────────────────── biblioteca ─────────────────────────
async function scanLibrary() {
  if (!store.folders.length) { indexLibrary([]); render(); return; }
  S.scanning = true;
  const pr = $('#progress'); pr.classList.remove('hidden'); pr.querySelector('span').textContent = 'Buscando música…';
  try {
    const songs = await API.scan(store.folders);
    indexLibrary(songs);
  } catch (e) { toast('Error al leer la biblioteca'); }
  S.scanning = false; pr.classList.add('hidden');
  if (!S.queue.length && store.last && !audio.src) resumeLast(false);
  render();
}
API.onProgress((p) => {
  const pr = $('#progress'); if (!pr) return;
  pr.querySelector('div').style.width = (p.total ? (p.done / p.total) * 100 : 0) + '%';
  pr.querySelector('span').textContent = `Leyendo tu música… ${p.done} / ${p.total}`;
});
function addFolderPaths(f) {
  const fresh = f.filter((x) => x && !store.folders.includes(x));
  if (!fresh.length) { toast('Esa carpeta ya estaba añadida'); return; }
  store.folders.push(...fresh);
  save('folders'); scanLibrary(); toast(fresh.length === 1 ? 'Carpeta añadida: ' + fresh[0].split(/[\\/]/).pop() : fresh.length + ' carpetas añadidas');
  if (S.view.name === 'settings') render(true);
}
async function addFolders() {
  const f = await API.pickFolders(); if (!f.length) return;
  addFolderPaths(f);
}
// arrastrar y soltar carpetas sobre la ventana
let dragDepth = 0;
const hasFiles = (e) => e.dataTransfer && [...e.dataTransfer.types].includes('Files');
document.addEventListener('dragenter', (e) => { if (hasFiles(e)) { dragDepth++; document.body.classList.add('dropping'); } });
document.addEventListener('dragleave', (e) => { if (hasFiles(e) && --dragDepth <= 0) { dragDepth = 0; document.body.classList.remove('dropping'); } });
document.addEventListener('dragover', (e) => { if (hasFiles(e)) e.preventDefault(); });
document.addEventListener('drop', async (e) => {
  if (!hasFiles(e)) return;
  e.preventDefault(); dragDepth = 0; document.body.classList.remove('dropping');
  const dirs = [];
  for (const f of e.dataTransfer.files) { const p = API.pathOf(f); if (p && await API.isDir(p)) dirs.push(p); }
  if (dirs.length) addFolderPaths(dirs); else toast('Suelta una carpeta para añadirla a tu biblioteca');
});
async function useMusicFolder() { const i = await API.info(); store.folders = [i.music]; save('folders'); scanLibrary(); }

// ───────────────────────── teclado ─────────────────────────
document.addEventListener('keydown', (e) => {
  const tag = (e.target.tagName || '').toLowerCase();
  const typing = tag === 'input' && e.target.type !== 'range' || tag === 'textarea';
  if (e.key === 'Escape') { hideMenu(); closeModal(); if (S.playerOpen) { if (S.immersive) setImmersive(false); else closePlayer(); return; } if (S.queueOpen) toggleQueue(); else if (!typing && S.view.name === 'detail') back(); if (typing) e.target.blur(); return; }
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'q') { e.preventDefault(); toggleQueue(); return; }
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f') { e.preventDefault(); if (!['songs', 'albums', 'artists', 'favs'].includes(S.view.name)) nav('songs'); const q = $('#q'); if (q) { q.focus(); q.select(); } return; }
  if (typing) return;
  if (e.key === 'F11') { e.preventDefault(); setImmersive(!S.immersive); return; }
  if (S.playerOpen && !e.ctrlKey && !e.metaKey && !e.altKey) {
    if (e.key.toLowerCase() === 'f') { e.preventDefault(); setImmersive(!S.immersive); return; }
    if (e.key.toLowerCase() === 'l') { e.preventDefault(); S.lyricsOn = !S.lyricsOn; renderPlayer(); return; }
  }
  const ctrl = e.ctrlKey || e.metaKey;
  if (e.code === 'Space') { e.preventDefault(); toggle(); }
  else if (ctrl && e.key === 'ArrowRight') { e.preventDefault(); next(false); }
  else if (ctrl && e.key === 'ArrowLeft') { e.preventDefault(); prev(); }
  else if (e.shiftKey && e.key === 'ArrowRight') { e.preventDefault(); seek(audio.currentTime + 10); }
  else if (e.shiftKey && e.key === 'ArrowLeft') { e.preventDefault(); seek(audio.currentTime - 10); }
  else if (ctrl && e.key === 'ArrowUp') { e.preventDefault(); setVol(store.volume + 0.05); }
  else if (ctrl && e.key === 'ArrowDown') { e.preventDefault(); setVol(store.volume - 0.05); }
  else if (ctrl && e.key.toLowerCase() === 's') { e.preventDefault(); setShuffle(!store.shuffle); }
  else if (e.key.toLowerCase() === 'm' && !ctrl) toggleMute();
});

// ───────────────────────── arranque ─────────────────────────
applyTheme(store.theme);
renderBar();
render();
scanLibrary();
window.addEventListener('beforeunload', persistLast);
window.__muse = { S, store, playList, indexLibrary, render, nav, go, applyTheme, toggle, next, prev, setShuffle, setVol }; // útil para pruebas
