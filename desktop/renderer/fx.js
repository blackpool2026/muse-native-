'use strict';
// Muse 1.2: fondo vivo con los colores de la portada, estilos de vista, carrusel del reproductor,
// burbuja flotante, portadas propias e importación de fechas. Usa las funciones de app.js (mismo ámbito global).
const FX = (() => {
  const VIEWS = ['Lista', 'Cuadrícula', 'Mosaico', 'Galería', 'Círculos', 'Compacta', 'Revista', 'Bento'];

  // ───────── efectos ─────────
  function applyFxMode() {
    document.body.classList.toggle('nofx', store.fx === 1);
    const live = document.getElementById('live');
    live.classList.toggle('off', store.fx === 1 || store.liveBg === false);
  }

  // Colores dominantes de la portada (muestra de 24×24, 12 tonos, se prefieren los vivos y claros).
  function dominant(url) {
    return new Promise((res) => {
      const img = new Image();
      img.onload = () => {
        try {
          const c = document.createElement('canvas'); c.width = 24; c.height = 24;
          const g = c.getContext('2d', { willReadFrequently: true }); g.drawImage(img, 0, 0, 24, 24);
          const d = g.getImageData(0, 0, 24, 24).data;
          const bins = Array.from({ length: 12 }, () => ({ w: 0, r: 0, g: 0, b: 0 }));
          for (let i = 0; i < d.length; i += 4) {
            const r = d[i] / 255, gg = d[i + 1] / 255, b = d[i + 2] / 255;
            const mx = Math.max(r, gg, b), mn = Math.min(r, gg, b), v = mx, s = mx ? (mx - mn) / mx : 0;
            if (s < 0.12 || v < 0.12) continue;
            let hh = 0; const df = mx - mn;
            if (df) { if (mx === r) hh = ((gg - b) / df) % 6; else if (mx === gg) hh = (b - r) / df + 2; else hh = (r - gg) / df + 4; }
            hh = (hh * 60 + 360) % 360;
            const k = Math.floor(hh / 30) % 12, w = s * v * v;
            const bn = bins[k]; bn.w += w; bn.r += d[i] * w; bn.g += d[i + 1] * w; bn.b += d[i + 2] * w;
          }
          const order = bins.map((b, k) => ({ b, k })).filter((x) => x.b.w > 0).sort((a, b) => b.b.w - a.b.w);
          const out = [];
          for (const x of order) {
            if (out.every((o) => { const dd = Math.abs(o.k - x.k); return Math.min(dd, 12 - dd) >= 2; })) out.push(x);
            if (out.length === 3) break;
          }
          res(out.map((x) => `rgb(${Math.round(x.b.r / x.b.w)},${Math.round(x.b.g / x.b.w)},${Math.round(x.b.b / x.b.w)})`));
        } catch (_) { res([]); }
      };
      img.onerror = () => res([]);
      img.src = url;
    });
  }

  let curCov = 'none';
  function syncPfull(p) { p.style.setProperty('--barcov', curCov); }
  async function paintCover(song) {
    const url = await getCover(song, 120);
    // La variable solo se pone en la barra y en el reproductor: cambiarla en <html> obligaba a recalcular toda la página.
    curCov = url ? `url(${url})` : 'none';
    const bar = document.getElementById('bar'); if (bar) bar.style.setProperty('--barcov', curCov);
    const pf = document.getElementById('pfull'); if (pf) pf.style.setProperty('--barcov', curCov);
    if (!url) return;
    const cols = await dominant(url);
    const acc = getComputedStyle(document.documentElement).getPropertyValue('--accent').trim() || '#9d8cff';
    const live = document.getElementById('live');
    for (let i = 0; i < 3; i++) live.style.setProperty('--lb' + (i + 1), cols[i] || cols[0] || acc);
  }

  // ───────── burbuja flotante (ventana aparte, la maneja main.js) ─────────
  let lastBubble = 0;
  const accent = () => getComputedStyle(document.documentElement).getPropertyValue('--accent').trim() || '#9d8cff';
  const push = (o) => { try { API.bubble(o); } catch (_) {} };
  async function onTrack(song) {
    paintCover(song);
    push({ title: song.title, artist: song.artist, playing: S.playing, frac: 0, accent: accent() });
    const url = await getCover(song, 120);
    push({ cover: url || null });
  }
  function onBar() {
    document.body.classList.toggle('playing', !!S.playing);
    document.getElementById('live').classList.toggle('run', !!S.playing);
    const s = getSong(S.queue[S.qi]);
    if (s) push({ playing: !!S.playing, accent: accent() });
  }
  function onTime() {
    const now = performance.now(); if (now - lastBubble < 500) return; lastBubble = now;
    const d = audio.duration || 0;
    push({ frac: d ? Math.min(1, audio.currentTime / d) : 0 });
  }
  if (API.onCmd) API.onCmd((c) => {
    if (c === 'toggle') toggle(); else if (c === 'next') next(false); else if (c === 'prev') prev();
  });

  // ───────── estilos de vista ─────────
  // menú desplegable propio (en vez del <select> del sistema), con el estilo de la app
  function dropdown(opts, cur, fn, prefix, wide) {
    const lab = h('span', { class: 'ddl' }, (prefix ? prefix + ': ' : '') + opts[cur]);
    const b = h('button', { class: 'sortsel dd' + (wide ? ' wide' : ''), title: prefix || '' }, lab, icon('down', 14));
    b.onclick = (e) => {
      e.stopPropagation();
      const r = b.getBoundingClientRect();
      showMenu(wide ? r.left : r.right - 220, r.bottom + 6, opts.map((o, i) => ({ label: o, check: i === cur, fn: () => { fn(i); } })));
      $('#menu').style.minWidth = Math.max(r.width, 200) + 'px';
    };
    return b;
  }
  function viewSelect() {
    return dropdown(VIEWS, store.viewMode || 0, (i) => { store.viewMode = i; save('viewMode'); render(); }, 'Vista');
  }
  function covFill(song, size) {
    const alb = song ? song.album : 'x';
    const e = h('div', { class: 'cov fill', style: `--c1:hsl(${hue(alb)} 45% 38%);--c2:hsl(${(hue(alb) + 50) % 360} 50% 18%)` });
    e.append(icon('note', 34));
    if (song) {
      e._load = () => getCover(song, size).then((d) => { if (d) { e.style.backgroundImage = `url(${d})`; e.innerHTML = ''; } });
      io.observe(e);
    }
    return e;
  }

  // ───────── vistas de álbumes, artistas y listas ─────────
  const GV = ['Cuadrícula', 'Lista', 'Mosaico', 'Galería', 'Círculos', 'Compacta', 'Bento'];
  const GCLS = ['m1', 'glist', 'm2', 'm3', 'm4', 'glist compact', 'm7'];
  const gmode = (key) => { const v = store[key]; return Number.isInteger(v) ? v : (key === 'artistView' ? 4 : 0); };
  function groupSelect(key) {
    return dropdown(GV, gmode(key), (i) => { store[key] = i; save(key); render(); }, 'Vista');
  }
  function groupCollection(items, key) {
    const mode = gmode(key);
    const wrap = h('div', { class: 'coll ' + GCLS[mode] });
    items.forEach((it, i) => {
      const el = h('div', { class: 'sc g' },
        covFill(it.song, mode === 2 || mode === 3 || mode === 6 ? 400 : 200),
        h('div', { class: 'ct' }, h('b', null, it.title), h('span', null, it.sub)));
      if (mode === 2) el.style.aspectRatio = ['1', '.82', '.92', '1.12'][i % 4];
      if (mode === 6 && i % 5 === 0) el.classList.add('wide');
      el.addEventListener('click', it.onClick);
      if (it.menu) el.addEventListener('contextmenu', (e) => { e.preventDefault(); it.menu(e.clientX, e.clientY); });
      wrap.append(el);
    });
    return wrap;
  }
  function songCard(list, label, s, i, mode) {
    const el = h('div', { class: 'sc' + (S.queue[S.qi] === s.id ? ' cur' : ''), 'data-id': s.id },
      covFill(s, mode === 1 || mode === 4 ? 200 : 400),
      h('i', { class: 'num' }, String(i + 1).padStart(2, '0')),
      h('div', { class: 'ct' }, h('b', null, s.title), h('span', null, s.artist)),
      h('span', { class: 'dur' }, fmt(s.dur)));
    if (mode === 2) el.style.aspectRatio = ['1', '.82', '.92', '1.12'][i % 4];
    el.addEventListener('click', () => playList(list, s.id, label));
    el.addEventListener('contextmenu', (e) => { e.preventDefault(); songMenu(e.clientX, e.clientY, s, list, label); });
    return el;
  }
  function collection(list, label) {
    const mode = store.viewMode || 0;
    if (mode === 5) { // compacta: la tabla de siempre con filas delgadas
      const frag = songTable(list, label);
      frag.querySelector('.vl').classList.add('compact');
      return frag;
    }
    const wrap = h('div', { class: 'coll m' + mode });
    const MAX = 400; // las vistas con tarjetas se dibujan por tandas para no frenar con bibliotecas enormes
    let shown = 0;
    const more = () => {
      const frag = document.createDocumentFragment();
      for (let i = shown; i < Math.min(list.length, shown + MAX); i++) {
        const c = songCard(list, label, list[i], i, mode);
        if (mode === 7 && i % 5 === 0) c.classList.add('wide');
        if (i - shown < 14) c.style.animationDelay = (i - shown) * 28 + 'ms';
        frag.append(c);
      }
      shown = Math.min(list.length, shown + MAX);
      wrap.append(frag);
    };
    more();
    wrap.addEventListener('scroll', () => {
      if (shown < list.length && wrap.scrollTop + wrap.clientHeight > wrap.scrollHeight - 600) more();
    }, { passive: true });
    return wrap;
  }

  // ───────── carrusel del reproductor completo ─────────
  function carousel(s, big) {
    const side = (off, cls) => {
      const x = getSong(S.queue[S.qi + off]);
      if (!x) return h('div', { class: 'cf s ' + cls + ' empty' });
      const c = cov(x, 200);
      const el = h('div', { class: 'cf s ' + cls, title: x.title }, c);
      el.addEventListener('click', () => (off < 0 ? prev() : next(false)));
      return el;
    };
    return h('div', { class: 'carousel' }, side(-1, 'l'), h('div', { class: 'cf c' }, big), side(1, 'r'));
  }

  // ───────── portadas propias ─────────
  function dropCover(s) { for (const k of [...coverCache.keys()]) if (k.startsWith(s.path + '|')) coverCache.delete(k); }
  function coverItems(s) {
    return [
      '-',
      { label: 'Cambiar portada…', fn: async () => { if (await API.setCover(s.path)) { dropCover(s); toast('Portada cambiada'); render(true); updateBar(); paintCover(s); } } },
      { label: 'Quitar portada propia', fn: async () => { if (await API.clearCover(s.path)) { dropCover(s); toast('Portada restaurada'); render(true); updateBar(); } else toast('Esta canción no tiene portada propia'); } },
      '-'
    ];
  }

  // ───────── ajustes ─────────
  function settingsPanel() {
    const sel = (opts, cur, fn) => { const d = dropdown(opts, cur, (i) => { fn(i); d.replaceWith(sel(opts, i, fn)); }, '', true); return d; };
    const row = (lbl, sub, ctl) => h('div', { class: 'set' }, h('div', { class: 'lbl' }, lbl, sub ? h('small', null, sub) : null), ctl);
    const p = h('div', { class: 'panelc' }, h('h3', null, 'Efectos y mini reproductor'),
      row('Efectos visuales', 'Animaciones, rebotes y fondo vivo', sel(['Automático', 'Reducidos', 'Completos'], store.fx || 0, (v) => { store.fx = v; save('fx'); applyFxMode(); })),
      row('Letras desde internet', 'Busca letras sincronizadas en LRCLIB cuando la canción no trae. Solo se envían título, artista y duración', h('input', { type: 'checkbox', class: 'chk', checked: store.lyricsOnline !== false, onchange: (e) => { store.lyricsOnline = e.target.checked; save('lyricsOnline'); } })),
      row('Fondo vivo', 'Colores de la portada moviéndose despacio', h('input', { type: 'checkbox', class: 'chk', checked: store.liveBg !== false, onchange: (e) => { store.liveBg = e.target.checked; save('liveBg'); applyFxMode(); } })),
      row('Burbuja flotante', 'Mini reproductor que se queda en una esquina; arrástrala donde quieras', sel(['Apagada', 'Al minimizar Muse', 'Siempre visible'], store.bubble == null ? 1 : store.bubble, (v) => { store.bubble = v; save('bubble'); })));
    const d = h('div', { class: 'panelc' }, h('h3', null, 'Fechas de las canciones'),
      h('div', { style: 'color:var(--dim);margin-bottom:10px;line-height:1.5' }, 'Al copiar música desde el teléfono, Windows cambia su fecha de creación. En Muse para Android entra a Ajustes → «Exportar fechas de las canciones», pasa el archivo muse-fechas.json a la PC e impórtalo aquí: «Añadidas» usará la fecha en que descargaste cada canción.'),
      h('button', { class: 'btn', onclick: async () => {
        const n = await API.importDates();
        if (n === -1) return;
        if (n < 0) { toast('Ese archivo no es válido'); return; }
        toast(n + ' fechas importadas'); scanLibrary();
      } }, icon('add', 18), 'Importar fechas desde Android'));
    const f = document.createDocumentFragment(); f.append(p, d); return f;
  }

  applyFxMode();
  const cur = getSong(S.queue[S.qi]); if (cur) paintCover(cur);
  setTimeout(() => { render(); renderBar(); }, 0);
  return { onTrack, onBar, onTime, viewSelect, dropdown, syncPfull, groupSelect, groupCollection, collection, carousel, coverItems, settingsPanel };
})();
window.FX = FX;
