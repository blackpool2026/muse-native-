'use strict';
// Muse 1.5: letras sincronizadas. Usa las funciones de app.js (mismo ámbito global).
const U4 = (() => {
  // ───────── lector de LRC ─────────
  function parseLrc(text) {
    let offset = 0; const lines = [];
    for (const raw of String(text || '').split(/\r?\n/)) {
      const mo = raw.match(/^\s*\[offset:\s*(-?\d+)\s*\]/i);
      if (mo) { offset = +mo[1] / 1000; continue; }
      if (/^\s*\[(ti|ar|al|by|au|length|re|ve|la|id):/i.test(raw)) continue;
      const re = /\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]/g;
      const times = []; let m;
      while ((m = re.exec(raw))) times.push(+m[1] * 60 + +m[2] + (m[3] ? parseFloat('0.' + m[3]) : 0));
      if (!times.length) continue;
      const tx = raw.replace(/\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?\]/g, '').replace(/<\d+:\d{2}(?:[.:]\d+)?>/g, '').trim();
      for (const t of times) lines.push({ t: Math.max(0, t - offset), text: tx });
    }
    lines.sort((a, b) => a.t - b.t);
    return lines;
  }
  function toData(r) {
    if (!r || r.none) return null;
    if (r.lrc) { const lines = parseLrc(r.lrc); if (lines.length) return { synced: true, lines, source: r.source }; }
    const text = r.text || r.lrc; if (!text) return null;
    return { synced: false, text: text.replace(/\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?\]/g, '').trim(), source: r.source };
  }

  // ───────── estado ─────────
  const L = { path: null, state: 'idle', data: null, idx: -2, info: null, offline: false };
  const SRC = { archivo: 'Archivo .lrc', incrustada: 'Incrustada en la canción', internet: 'LRCLIB (internet)', manual: 'Importada' };
  const offOf = () => ((store.lyricOffsets || {})[L.path]) || 0;
  function setOff(v) {
    store.lyricOffsets = Object.assign({}, store.lyricOffsets); v = Math.round(v * 10) / 10;
    if (v) store.lyricOffsets[L.path] = v; else delete store.lyricOffsets[L.path];
    save('lyricOffsets'); L.idx = -2; tick(true);
    const l = document.querySelector('#pfull .lyoff'); if (l) l.textContent = (v > 0 ? '+' : '') + v.toFixed(1) + ' s';
  }
  function request(song, force) {
    if (!song) return;
    if (!force && L.path === song.path && L.state !== 'idle') return;
    L.path = song.path; L.state = 'loading'; L.data = null; L.idx = -2; L.offline = false;
    L.info = { title: song.title, artist: song.artist, album: song.album, dur: song.dur };
    const mine = song.path;
    Promise.resolve(API.lyricsGet(song.path, L.info, !!force)).then((r) => {
      if (L.path !== mine) return;
      L.data = toData(r); L.offline = !!(r && r.offline); L.state = L.data ? 'ready' : 'none';
      repaint();
    }, () => { if (L.path === mine) { L.state = 'none'; repaint(); } });
  }
  function repaint() { const b = document.querySelector('#pfull .plyr'); if (b) fill(b); }

  // ───────── vista ─────────
  function fill(box) {
    box.replaceChildren();
    const song = getSong(S.queue[S.qi]);
    if (L.state === 'loading' || L.state === 'idle') { box.append(h('div', { class: 'lstate' }, 'Buscando letras…')); return; }
    if (L.state === 'none') {
      box.append(h('div', { class: 'lstate' }, h('b', null, 'No se encontraron letras'),
        h('span', null, L.offline ? 'Sin conexión: no se pudo buscar en internet.' : store.lyricsOnline === false ? 'La búsqueda en internet está desactivada en Ajustes.' : 'Puedes importar un archivo .lrc o .txt de esta canción.'),
        h('div', { class: 'lbtns' },
          h('button', { class: 'btn', onclick: importLrc }, 'Importar .lrc…'),
          h('button', { class: 'btn ghost', onclick: () => { request(song, true); repaint(); } }, 'Reintentar'))));
      return;
    }
    const d = L.data;
    const head = h('div', { class: 'lyhead' }, h('span', { class: 'lysrc' }, SRC[d.source] || ''));
    if (d.synced) {
      const o = offOf();
      head.append(h('span', { class: 'lyadj', title: 'Adelantar o retrasar las letras' },
        h('button', { onclick: () => setOff(offOf() - 0.5) }, '−0.5'), h('span', { class: 'lyoff' }, (o > 0 ? '+' : '') + o.toFixed(1) + ' s'), h('button', { onclick: () => setOff(offOf() + 0.5) }, '+0.5')));
    }
    head.append(h('button', { class: 'lylink', onclick: importLrc }, 'Importar…'), d.source === 'manual' || d.source === 'internet' ? h('button', { class: 'lylink', onclick: clearLy }, 'Quitar') : null);
    box.append(head);
    const sc = h('div', { class: 'lscroll' });
    if (d.synced) {
      d.lines.forEach((ln, i) => {
        const el = h('div', { class: 'll' + (ln.text ? '' : ' gap'), 'data-i': i }, ln.text || '♪');
        el.addEventListener('click', () => seek(Math.max(0, ln.t - offOf() + 0.01)));
        sc.append(el);
      });
      sc.append(h('div', { style: 'height:40%' }));
    } else sc.append(h('div', { class: 'ltxt' }, d.text));
    box.append(sc);
    L.idx = -2; requestAnimationFrame(() => tick(true));
  }
  async function importLrc() {
    const song = getSong(S.queue[S.qi]); if (!song) return;
    const r = await API.lyricsImport(song.path); if (!r) return;
    L.path = song.path; L.data = toData(r); L.state = L.data ? 'ready' : 'none'; repaint();
  }
  async function clearLy() {
    const song = getSong(S.queue[S.qi]); if (!song) return;
    await API.lyricsClear(song.path); L.state = 'idle'; request(song, true); repaint();
  }
  function panel(song) {
    request(song, false);
    const box = h('div', { class: 'plyr' }); fill(box); return box;
  }

  // ───────── línea activa (barato: solo toca 2 nodos cuando cambia) ─────────
  function tick(force) {
    if (L.state !== 'ready' || !L.data || !L.data.synced) return;
    const sc = document.querySelector('#pfull .lscroll'); if (!sc) return;
    const t = audio.currentTime + offOf(), ls = L.data.lines;
    let lo = 0, hi = ls.length - 1, idx = -1;
    while (lo <= hi) { const m = (lo + hi) >> 1; if (ls[m].t <= t + 0.05) { idx = m; lo = m + 1; } else hi = m - 1; }
    if (idx === L.idx && !force) return;
    const first = L.idx === -2; L.idx = idx;
    const kids = sc.querySelectorAll('.ll');
    kids.forEach((el, i) => { el.classList.toggle('act', i === idx); el.classList.toggle('past', i < idx); });
    const el = kids[Math.max(0, idx)]; if (!el) return;
    sc.scrollTo({ top: el.offsetTop - sc.clientHeight / 2 + el.clientHeight / 2, behavior: first || force ? 'auto' : 'smooth' });
  }
  return { panel, tick, request };
})();
window.U4 = U4;
