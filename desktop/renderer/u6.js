// Muse 1.7 · Sonido: normalización de volumen, aviso de amplificación y fundido entre canciones.
const U6 = (() => {
  const TARGETS = [-20, -17, -14], TNAMES = ['Suave', 'Estándar', 'Fuerte'];
  let ctx = null, normNode = null, fadeNode = null, cur = null, fading = false;
  let queue = [], running = false, progressEl = null;

  const gainDb = (id) => {
    const g = store.gains[id]; if (!store.normalize || !g || typeof g.rms !== 'number') return 0;
    return Math.max(-12, Math.min(6, TARGETS[store.normTarget] - g.rms));
  };
  function apply(id) {
    if (!normNode) return;
    const lin = Math.pow(10, gainDb(id) / 20);
    normNode.gain.setTargetAtTime(lin, ctx.currentTime, 0.05);
  }
  function ready(c, n, f) { ctx = c; normNode = n; fadeNode = f; if (cur) apply(cur.id); }

  async function analyze(song) {
    const url = API.fileUrl(song.path);
    const mp3 = /\.mp3$/i.test(song.path);
    const res = await fetch(url, mp3 ? { headers: { Range: 'bytes=0-3145727' } } : {});
    const buf = await res.arrayBuffer();
    if (!mp3 && buf.byteLength > 30e6) return null;
    const dc = new OfflineAudioContext(1, 1, 44100);
    const ab = await dc.decodeAudioData(buf);
    let sum = 0, n = 0;
    for (let c = 0; c < ab.numberOfChannels; c++) {
      const d = ab.getChannelData(c);
      for (let i = 0; i < d.length; i += 2) { sum += d[i] * d[i]; n++; }
    }
    if (!n) return null;
    const db = 10 * Math.log10(sum / n + 1e-12);
    return db < -60 ? null : +db.toFixed(1);
  }
  async function one(song) {
    let rms = null;
    try { rms = await analyze(song); } catch (_) { rms = null; }
    store.gains[song.id] = { rms };
  }
  function pending() { return S.songs.filter((s) => !(s.id in store.gains)); }
  function paintProgress() {
    if (!progressEl) return;
    const total = S.songs.length, left = pending().length;
    progressEl.textContent = (total - left) + ' de ' + total + ' analizadas';
  }
  async function loop() {
    if (running) return; running = true;
    let n = 0;
    while (store.normalize) {
      const p = pending(); if (!p.length) break;
      const s = p[0]; await one(s); n++;
      if (cur && cur.id === s.id) apply(s.id);
      paintProgress();
      if (n % 10 === 0) save('gains');
      await new Promise((r) => setTimeout(r, 1500));
    }
    save('gains'); running = false; paintProgress();
  }

  async function onTrack(song) {
    cur = song; fading = false;
    if (fadeNode) {
      const x = store.xfade || 0;
      fadeNode.gain.cancelScheduledValues(0);
      if (x > 0 && S.fadeIn) { fadeNode.gain.setValueAtTime(0, ctx.currentTime); fadeNode.gain.linearRampToValueAtTime(1, ctx.currentTime + x / 2); }
      else fadeNode.gain.setValueAtTime(1, ctx.currentTime);
    }
    S.fadeIn = false;
    if (store.normalize) {
      apply(song.id);
      if (!(song.id in store.gains)) { await one(song); if (cur && cur.id === song.id) { apply(song.id); save('gains'); paintProgress(); } }
      loop();
    } else apply(song.id);
  }
  function tick() {
    const x = store.xfade || 0; if (!x || !fadeNode || fading || audio.paused) return;
    const d = audio.duration, t = audio.currentTime;
    if (!d || !isFinite(d) || store.repeat === 1) return;
    if (S.qi + 1 >= S.queue.length && !store.repeat) return;
    const left = d - t;
    if (left <= x / 2 && left > 0.3) {
      fading = true; S.fadeIn = true;
      fadeNode.gain.cancelScheduledValues(0);
      fadeNode.gain.setValueAtTime(fadeNode.gain.value, ctx.currentTime);
      fadeNode.gain.linearRampToValueAtTime(0, ctx.currentTime + left);
    }
  }

  function warn(go) {
    modal('⚠️ Amplificación extra',
      h('p', { style: 'line-height:1.5;margin:0 0 6px' }, 'Subir el volumen por encima del nivel normal puede distorsionar el sonido y dañar tus oídos o tus altavoces. Muse aplica un limitador para evitar saturación, pero empieza con volumen bajo.'),
      h('div', { style: 'display:flex;gap:10px;justify-content:flex-end;margin-top:14px' },
        h('button', { class: 'btn ghost', onclick: closeModal }, 'Cancelar'),
        h('button', { class: 'btn', onclick: () => { closeModal(); go(); } }, 'Activar de todos modos')));
  }

  function settingsPanel() {
    const row = (lbl, sub, ctl) => h('div', { class: 'set' }, h('div', { class: 'lbl' }, lbl, sub ? h('small', null, sub) : null), ctl);
    progressEl = h('small', null, '');
    const sel = h('div', { class: 'pills' }, TNAMES.map((nm, i) => h('button', { class: 'chip' + (store.normTarget === i ? ' on' : ''), onclick: () => { store.normTarget = i; save('normTarget'); if (cur) apply(cur.id); render(true); } }, nm)));
    const xv = h('b', null, store.xfade ? store.xfade + ' s' : 'Apagado');
    const xs = h('input', { type: 'range', class: 'sl', min: 0, max: 12, step: 1, value: store.xfade || 0, style: '--p:' + ((store.xfade || 0) / 12 * 100) + '%',
      oninput: (e) => { store.xfade = +e.target.value; e.target.style.setProperty('--p', (store.xfade / 12 * 100) + '%'); xv.textContent = store.xfade ? store.xfade + ' s' : 'Apagado'; },
      onchange: () => save('xfade') });
    const box = h('div', { class: 'panelc snd' }, h('h3', null, 'Sonido'),
      row('Normalizar volumen', 'Iguala lo fuerte que suena cada canción. Se analizan en segundo plano, sin modificar tus archivos',
        h('input', { type: 'checkbox', class: 'chk', checked: !!store.normalize, onchange: (e) => { store.normalize = e.target.checked; save('normalize'); if (store.normalize) loop(); if (cur) apply(cur.id); render(true); } })));
    if (store.normalize) {
      box.append(row('Nivel objetivo', null, sel),
        row('Progreso', null, h('span', { style: 'display:flex;align-items:center;gap:10px' }, progressEl,
          h('button', { class: 'btn ghost', onclick: () => { store.gains = {}; save('gains'); loop(); paintProgress(); } }, 'Volver a analizar'))));
      paintProgress();
    }
    box.append(row('Fundido entre canciones', 'La canción baja de volumen al final y la siguiente entra suavemente', h('span', { class: 'rg' }, xs, xv)));
    return box;
  }

  return { ready, onTrack, tick, warn, settingsPanel };
})();
window.U6 = U6;
