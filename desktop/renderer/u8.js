'use strict';
// Muse 1.9: filtro por fecha de añadida, ventana de información, importar letra desde el menú y diagnóstico de fechas.
const U8 = (() => {
  const p2 = (n) => String(n).padStart(2, '0');
  const fmt = (ms) => { if (!(ms > 0)) return '—'; const d = new Date(ms); return d.toLocaleDateString('es', { day: 'numeric', month: 'long', year: 'numeric' }) + ', ' + p2(d.getHours()) + ':' + p2(d.getMinutes()) + ':' + p2(d.getSeconds()); };
  const ymd = (ms) => { const d = new Date(ms); return d.getFullYear() + '-' + p2(d.getMonth() + 1) + '-' + p2(d.getDate()); };
  const dayStart = (t) => { const d = new Date(t); d.setHours(0, 0, 0, 0); return d.getTime(); };

  // ── filtro por fecha de añadida ──
  const OPTS = ['Todas las fechas', 'Hoy', 'Últimos 7 días', 'Últimos 30 días', 'Este año', 'Rango de fechas…'];
  const cur = () => store.dateFilter || { k: 0 };
  function byDate(list) {
    const f = cur(); if (!f.k) return list;
    const now = Date.now(); let a = 0, b = Infinity;
    if (f.k === 1) a = dayStart(now);
    else if (f.k === 2) a = dayStart(now) - 6 * 864e5;
    else if (f.k === 3) a = dayStart(now) - 29 * 864e5;
    else if (f.k === 4) a = new Date(new Date().getFullYear(), 0, 1).getTime();
    else if (f.k === 5) { a = f.a || 0; b = f.b ? f.b + 864e5 - 1 : Infinity; }
    return list.filter((s) => s.added >= a && s.added <= b);
  }
  function setFilter(i) {
    if (i === 5) { rangeDialog(); return; }
    store.dateFilter = { k: i }; save('dateFilter'); render();
  }
  function rangeDialog() {
    const f = cur();
    const ia = h('input', { type: 'date', value: f.a ? ymd(f.a) : '' }), ib = h('input', { type: 'date', value: f.b ? ymd(f.b) : ymd(Date.now()) });
    const ok = () => {
      const a = ia.value ? new Date(ia.value + 'T00:00:00').getTime() : 0, b = ib.value ? new Date(ib.value + 'T00:00:00').getTime() : 0;
      if (!a && !b) { toast('Elige al menos una fecha'); return; }
      store.dateFilter = { k: 5, a, b }; save('dateFilter'); closeModal(); render();
    };
    modal('Rango de fechas de añadida',
      h('div', { style: 'display:grid;grid-template-columns:auto 1fr;gap:10px 12px;align-items:center' }, h('span', null, 'Desde'), ia, h('span', null, 'Hasta'), ib),
      h('div', { style: 'display:flex;gap:10px;justify-content:flex-end;margin-top:14px' }, h('button', { class: 'btn ghost', onclick: closeModal }, 'Cancelar'), h('button', { class: 'btn', onclick: ok }, 'Aplicar')));
  }
  function dateSelect() {
    const f = cur();
    const opts = OPTS.slice();
    if (f.k === 5) opts[5] = (f.a ? ymd(f.a) : '…') + ' → ' + (f.b ? ymd(f.b) : '…');
    return FX.dropdown(opts, f.k || 0, setFilter, 'Fecha');
  }

  // ── información de la canción ──
  function info(s) {
    const ext = (s.path.match(/\.([^.\\/]+)$/) || [, ''])[1].toUpperCase();
    const mb = s.size ? (s.size / 1048576).toFixed(2) + ' MB' : '—';
    const dur = s.dur ? Math.floor(s.dur / 60) + ':' + p2(Math.floor(s.dur % 60)) : '—';
    const src = { sello: 'del sello (la fecha real del teléfono)', importada: 'importada desde Android', archivo: 'del archivo (aproximada: Windows la cambia al copiar)' }[s.src] || '';
    const plays = (store.plays[s.id] || {}).n || 0;
    const rows = [
      ['Título', s.title], ['Artista', s.artist], ['Álbum', s.album], ['Año', s.year || '—'], ['Duración', dur], ['Formato', ext + ' · ' + mb], ['Ruta', s.path],
      ['Añadida', fmt(s.added) + (src ? ' — ' + src : '')], ['Modificada', fmt(s.mt)], ['Creada (en esta PC)', fmt(s.bn)],
      ['Sello de Muse', s.mid ? 'Sí · ' + s.mid : 'No tiene'], ['Reproducciones', plays]];
    modal('Información', h('div', { class: 'infogrid' }, ...rows.flatMap(([k, v]) => [h('b', null, k), h('span', null, String(v))])),
      h('div', { style: 'display:flex;gap:10px;justify-content:flex-end;margin-top:14px' },
        h('button', { class: 'btn ghost', onclick: () => API.showInFolder(s.path) }, 'Mostrar en el Explorador'), h('button', { class: 'btn', onclick: closeModal }, 'Cerrar')));
  }

  // ── letras desde el menú ──
  async function importLyrics(s) {
    const r = await API.lyricsImport(s.path);
    if (r) { toast('Letra importada'); if (window.U4 && S.lyricsOn) renderPlayer(); }
  }

  // ── diagnóstico de fechas en Ajustes ──
  function datesPanel() {
    const n = { sello: 0, importada: 0, archivo: 0 };
    for (const s of S.songs) n[s.src || 'archivo']++;
    const row = (lbl, sub, ctl) => h('div', { class: 'set' }, h('div', { class: 'lbl' }, lbl, sub ? h('small', null, sub) : null), ctl);
    return h('div', { class: 'panelc' }, h('h3', null, 'Origen de las fechas'),
      row('Con sello (fiables)', 'Traen la fecha real en que llegaron al teléfono', h('b', null, String(n.sello))),
      row('Importadas desde Android', 'Vienen del archivo muse-fechas.json', h('b', null, String(n.importada))),
      row('Solo fecha del archivo (aproximadas)', 'Windows cambia la fecha al copiar. Para arreglarlas: en el teléfono sella las canciones y vuelve a copiarlas aquí, reemplazando las de la PC. Muse leerá su sello.', h('b', null, String(n.archivo))));
  }

  return { byDate, dateSelect, info, importLyrics, datesPanel };
})();
window.U8 = U8;
