'use strict';
// Muse 1.8: sello automático de los MP3 y sincronización con el teléfono (archivo muse-sync.json).
// Formato compartido con Android: { muse:1, from, time, favorites:[sid], playlists:[{name,songs:[sid]}], artists:{sid:artista} }
const U7 = (() => {
  const UNK = 'Artista desconocido';

  // ── lógica de fusión (pura: recibe canciones y un "store" y lo modifica; no toca la pantalla)
  function index(songs) {
    const byMid = new Map(), byFp = new Map();
    for (const s of songs) {
      if (s.mid) byMid.set(s.mid, s);
      const f = fpOf(s.title); if (f && !byFp.has(f)) byFp.set(f, s);
    }
    return (sid) => (typeof sid !== 'string' ? null : sid.startsWith('fp:') ? byFp.get(sid.slice(3)) || null : byMid.get(sid) || null);
  }
  function buildExport(songs, st) {
    const get = new Map(songs.map((s) => [s.id, s]));
    const favorites = [], playlists = [];
    for (const id of Object.keys(st.favorites || {})) { const s = get.get(id); const k = s && sidOf(s); if (k) favorites.push(k); }
    for (const pl of st.playlists || []) {
      const ids = [];
      for (const id of pl.ids || []) { const s = get.get(id); const k = s && sidOf(s); if (k) ids.push(k); }
      playlists.push({ name: pl.name, songs: ids });
    }
    return { muse: 1, from: 'pc', time: Math.floor(Date.now() / 1000), favorites, playlists, artists: Object.assign({}, st.artistFix || {}) };
  }
  function merge(data, songs, st, newId) {
    const find = index(songs);
    const r = { favs: 0, lists: 0, artists: 0, missing: 0, changed: [] };
    if (!st.favorites) st.favorites = {}; if (!Array.isArray(st.playlists)) st.playlists = []; if (!st.artistFix) st.artistFix = {};
    for (const sid of Array.isArray(data.favorites) ? data.favorites : []) {
      const s = find(sid); if (!s) { r.missing++; continue; }
      if (!st.favorites[s.id]) { st.favorites[s.id] = 1; r.favs++; }
    }
    for (const pj of Array.isArray(data.playlists) ? data.playlists : []) {
      if (!pj || !pj.name) continue;
      let pl = st.playlists.find((p) => String(p.name).toLowerCase() === String(pj.name).toLowerCase());
      let touched = false;
      if (!pl) { pl = { id: newId ? newId() : Date.now().toString(36), name: String(pj.name), ids: [] }; st.playlists.push(pl); touched = true; }
      for (const sid of Array.isArray(pj.songs) ? pj.songs : []) {
        const s = find(sid); if (!s) { r.missing++; continue; }
        if (!pl.ids.includes(s.id)) { pl.ids.push(s.id); touched = true; }
      }
      if (touched) r.lists++;
    }
    const arts = data.artists && typeof data.artists === 'object' ? data.artists : {};
    for (const sid of Object.keys(arts)) {
      const name = String(arts[sid] || '').trim(); if (!name) continue;
      const s = find(sid); if (!s) { r.missing++; continue; }
      const own = sidOf(s);
      if (s.artist === UNK && s.artist !== name) { st.artistFix[own] = name; s.artist = name; r.artists++; r.changed.push(s); }
    }
    return r;
  }

  // ── acciones
  async function doExport() {
    const r = await API.syncExport(buildExport(S.songs, store));
    if (r && r.ok) toast('Sincronización guardada'); else if (r && r.error === 'write') toast('No se pudo guardar el archivo');
  }
  async function doImport() {
    const r = await API.syncImport();
    if (!r || r.error === 'cancel') return;
    if (!r.data) { toast('Ese archivo no es de Muse'); return; }
    const res = merge(r.data, S.songs, store, () => Date.now().toString(36) + Math.random().toString(36).slice(2, 5));
    save('favorites'); save('playlists'); save('artistFix');
    if (res.changed.length) indexLibrary(S.songs);
    render(true);
    toast(`${res.favs} favoritas nuevas, ${res.lists} listas, ${res.artists} artistas · ${res.missing} no encontradas`);
  }
  // Cambia a mano la fecha de «Añadidas» de una canción. Acepta 24/12/2026 o 2026-12-24; vacío = volver a la automática.
  function setDate(s) {
    const d = new Date(s.added), p2 = (n) => String(n).padStart(2, '0');
    const cur = d.getFullYear() + '-' + p2(d.getMonth() + 1) + '-' + p2(d.getDate());
    const inp = h('input', { value: cur, placeholder: 'AAAA-MM-DD' });
    const ok = () => {
      const v = inp.value.trim(); let t = 0;
      if (v) {
        let m = v.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/), y, mo, da;
        if (m) { y = +m[1]; mo = +m[2]; da = +m[3]; } else if ((m = v.match(/^(\d{1,2})\/(\d{1,2})\/(\d{4})$/))) { da = +m[1]; mo = +m[2]; y = +m[3]; }
        if (!m) { toast('Usa el formato AAAA-MM-DD'); return; }
        t = new Date(y, mo - 1, da, 12).getTime();
        if (!(t > 0)) { toast('Fecha no válida'); return; }
      }
      store.dateFix = store.dateFix || {};
      if (t) store.dateFix[s.id] = t; else delete store.dateFix[s.id];
      save('dateFix'); closeModal(); scanLibrary(); toast(t ? 'Fecha cambiada' : 'Fecha automática');
    };
    inp.addEventListener('keydown', (e) => { if (e.key === 'Enter') ok(); });
    modal('Fecha de añadida de «' + s.title + '»', h('div', null, h('div', { style: 'color:var(--dim);margin-bottom:8px' }, 'Déjala vacía para volver a la fecha automática.'), inp),
      h('div', { style: 'display:flex;gap:10px;justify-content:flex-end;margin-top:14px' }, h('button', { class: 'btn ghost', onclick: closeModal }, 'Cancelar'), h('button', { class: 'btn', onclick: ok }, 'Aceptar')));
    setTimeout(() => { inp.focus(); inp.select(); }, 30);
  }
  function assignArtist(s) {
    askName('Artista para «' + s.title + '»', s.artist === UNK ? '' : s.artist, (n) => {
      const k = sidOf(s); if (!k) { toast('No se pudo identificar la canción'); return; }
      store.artistFix = store.artistFix || {}; store.artistFix[k] = n; save('artistFix');
      s.artist = n; indexLibrary(S.songs); render(true); toast('Artista asignado');
    });
  }

  // ── sello automático: avance y resultado desde el proceso principal
  if (window.muse && API.onStampProgress) {
    API.onStampProgress((p) => {
      const pr = $('#progress'); if (!pr) return;
      pr.classList.remove('hidden');
      pr.querySelector('div').style.width = (p.total ? (p.done / p.total) * 100 : 0) + '%';
      pr.querySelector('span').textContent = `Sellando ${p.done} de ${p.total}…`;
    });
    API.onStampDone((m) => {
      const pr = $('#progress'); if (pr && !S.scanning) pr.classList.add('hidden');
      let n = 0;
      for (const p of Object.keys(m || {})) { const s = getSong(p); if (s) { s.mid = m[p].mid; s.stamp = m[p].stamp; s.added = m[p].stamp; n++; } }
      if (n) toast(n === 1 ? '1 canción sellada' : n + ' canciones selladas');
    });
  }

  function settingsPanel() {
    const row = (lbl, sub, ctl) => h('div', { class: 'set' }, h('div', { class: 'lbl' }, lbl, sub ? h('small', null, sub) : null), ctl);
    return h('div', { class: 'panelc' }, h('h3', null, 'Sincronizar con el teléfono'),
      row('Sellar canciones nuevas automáticamente', 'Guarda la fecha y un identificador dentro de los MP3. Actívalo DESPUÉS de importar las fechas del teléfono, para que se guarde la fecha real',
        h('input', { type: 'checkbox', class: 'chk', checked: store.autoStamp === true, onchange: (e) => { store.autoStamp = e.target.checked; save('autoStamp'); if (store.autoStamp) { toast('Se sellarán al buscar música'); scanLibrary(); } } })),
      row('Archivo de sincronización', 'Las canciones viajan con su sello. Este archivo lleva además tus favoritas, listas y artistas asignados: expórtalo aquí e impórtalo en Muse del teléfono, y al revés. Nunca borra nada.',
        h('span', { style: 'display:flex;gap:8px' },
          h('button', { class: 'btn ghost', onclick: doExport }, 'Exportar'),
          h('button', { class: 'btn ghost', onclick: doImport }, 'Importar'))));
  }

  return { settingsPanel, assignArtist, setDate, merge, buildExport, index };
})();
window.U7 = U7;
