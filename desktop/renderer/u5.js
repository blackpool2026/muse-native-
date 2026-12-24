'use strict';
// Muse 1.6: pantalla de Inicio (Descubrir), cabecera de artista con foto y ajustes del sello. Usa las funciones de app.js.
const U5 = (() => {
  const dayNo = () => Math.floor(Date.now() / 864e5);
  function shuffled(arr, seed) {
    const a = arr.slice(); let x = (seed | 0) || 1;
    const rnd = () => { x = (Math.imul(x, 1664525) + 1013904223) | 0; return (x >>> 0) / 4294967296; };
    for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(rnd() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; }
    return a;
  }
  const nPlays = (s) => (store.plays[s.id] || {}).n || 0;

  function card(s, list, label, px = 150) {
    const c = h('div', { class: 'hcard', style: `width:${px}px` }, cov(s, 220), h('div', { class: 't' }, s.title), h('div', { class: 'a' }, s.artist));
    c.addEventListener('click', () => playList(list, s.id, label, false));
    c.addEventListener('contextmenu', (e) => { e.preventDefault(); songMenu(e.clientX, e.clientY, s, list, label); });
    return c;
  }
  function section(title, list, label, more) {
    if (!list.length) return null;
    const row = h('div', { class: 'hrow' });
    list.slice(0, 20).forEach((s) => row.append(card(s, list, label)));
    return h('section', { class: 'hsec' }, h('h3', null, title, more ? h('button', { class: 'chip', onclick: more }, 'Ver todo') : null, arrows(row)), row);
  }
  // Flechas para recorrer una fila de tarjetas (en PC se usa el ratón, no el dedo).
  function arrows(row) {
    const left = icon('back', 18), right = icon('back', 18); right.style.transform = 'rotate(180deg)';
    const go = (d) => row.scrollBy({ left: d * Math.max(200, row.clientWidth * 0.85), behavior: 'smooth' });
    return h('div', { class: 'hnav' }, h('button', { class: 'ibtn', title: 'Anterior', onclick: () => go(-1) }, left), h('button', { class: 'ibtn', title: 'Siguiente', onclick: () => go(1) }, right));
  }
  function quick(label, list, sub, fn) {
    const s = list[0] || S.songs[0];
    const e = h('div', { class: 'hq' }, cov(s, 96), h('div', { class: 'tx' }, h('b', null, label), h('small', null, sub)));
    e.addEventListener('click', fn);
    return e;
  }

  function home(view) {
    const hr = new Date().getHours();
    renderTop(hr < 12 ? 'Buenos días' : hr < 20 ? 'Buenas tardes' : 'Buenas noches');
    if (!S.songs.length) { view.append(emptyState('note', S.scanning ? 'Buscando música…' : 'No se encontraron canciones', 'Añade carpetas en Ajustes.', [h('button', { class: 'btn', onclick: () => nav('settings') }, 'Ir a Ajustes')])); return; }
    const sc = h('div', { class: 'scroll hhome' });
    sc.append(h('div', { class: 'hbar' },
      h('div', { style: 'color:var(--dim)' }, S.songs.length + ' canciones en tu biblioteca'),
      h('div', { class: 'acts' },
        h('button', { class: 'btn', onclick: () => playList(S.songs, null, 'Mezcla inteligente', true) }, icon('play', 18), 'Reproducir algo'),
        h('button', { class: 'btn ghost', onclick: () => playList(S.songs, null, 'Mezcla inteligente', true) }, icon('shuffle', 18), 'Mezcla inteligente'))));
    const now = Date.now();
    const recent = Object.keys(store.plays).map((id) => getSong(id)).filter((s) => s && store.plays[s.id].last)
      .sort((a, b) => store.plays[b.id].last - store.plays[a.id].last).slice(0, 20);
    const top = S.songs.filter((s) => nPlays(s) > 0).sort((a, b) => nPlays(b) - nPlays(a)).slice(0, 20);
    const old = S.songs.filter((s) => { const p = store.plays[s.id]; return !p || !p.n || now - (p.last || 0) > 30 * 864e5; });
    const redis = shuffled(old, dayNo()).slice(0, 20);
    const added = S.songs.slice().sort((a, b) => b.added - a.added).slice(0, 20);
    // Cabecera de escritorio: tarjeta grande para continuar + accesos rápidos.
    const canResume = !!resumeCard();
    const fs0 = recent[0] || top[0] || S.songs[0];
    const favs = S.songs.filter((s) => isFav(s.id));
    const fl = recent.length ? recent : top.length ? top : S.songs;
    const feat = h('div', { class: 'hfeat' }, cov(fs0, 220),
      h('div', { class: 'fi' }, h('small', null, recent.length ? 'CONTINUAR ESCUCHANDO' : 'PARA EMPEZAR'),
        h('h2', null, fs0.title), h('div', { class: 'fa' }, fs0.artist),
        h('div', { class: 'acts' }, h('button', { class: 'btn', onclick: (e) => { e.stopPropagation(); if (canResume) resumeLast(true); else playList(fl, fs0.id, recent.length ? 'Escuchadas recientemente' : 'Biblioteca', false); } }, icon('play', 18), 'Reproducir'))));
    feat.addEventListener('click', () => { if (canResume) resumeLast(true); else playList(fl, fs0.id, recent.length ? 'Escuchadas recientemente' : 'Biblioteca', false); });
    feat.addEventListener('contextmenu', (e) => { e.preventDefault(); songMenu(e.clientX, e.clientY, fs0, fl, 'Biblioteca'); });
    sc.append(h('div', { class: 'hhero' }, feat, h('div', { class: 'hquick' },
      quick('Favoritas', favs, favs.length + ' canciones', () => nav('favs')),
      quick('Más escuchadas', top, top.length + ' con reproducciones', () => go({ name: 'detail', type: 'mix', key: 'top' })),
      quick('Recién añadidas', added, 'Lo último que llegó', () => go({ name: 'detail', type: 'mix', key: 'new' })),
      quick('Redescubre', redis, 'Hace tiempo que no suenan', () => go({ name: 'detail', type: 'mix', key: 'redis' })),
      quick('Aleatorio', S.songs, 'Toda tu biblioteca', () => playList(S.songs, null, 'Aleatorio', true)),
      quick('Mezcla inteligente', S.songs, 'Según lo que escuchas', () => playList(S.songs, null, 'Mezcla inteligente', true)))));
    for (const sec of [
      section('Escuchadas hace poco', recent, 'Escuchadas recientemente'),
      section('Lo más escuchado', top, 'Más escuchadas', () => go({ name: 'detail', type: 'mix', key: 'top' })),
      section('Redescubre', redis, 'Redescubre', () => go({ name: 'detail', type: 'mix', key: 'redis' })),
      section('Añadidas recientemente', added, 'Recién añadidas', () => go({ name: 'detail', type: 'mix', key: 'new' }))]) if (sec) sc.append(sec);
    const arts = S.artists.filter((a) => a.name !== 'Artista desconocido' && a.songs.length >= 3)
      .sort((a, b) => (b.songs.reduce((t, s) => t + nPlays(s), 0) * 1000 + b.songs.length) - (a.songs.reduce((t, s) => t + nPlays(s), 0) * 1000 + a.songs.length)).slice(0, 6);
    if (arts.length) {
      const row = h('div', { class: 'hrow mix' });
      for (const a of arts) {
        const m = h('div', { class: 'hmix' }, cov(a.songs[0], 320), h('div', { class: 'shade' }), h('div', { class: 'tx' }, h('small', null, 'Mezcla de'), h('b', null, a.name)));
        m.addEventListener('click', () => playList(a.songs, null, 'Mezcla de ' + a.name, true));
        row.append(m);
      }
      sc.append(h('section', { class: 'hsec' }, h('h3', null, 'Mezclas para ti', arrows(row)), row));
    }
    view.append(sc);
  }

  function artist(view, a, list, label, acts, sub) {
    const first = list[0] || null;
    const ph = h('div', { class: 'aph' }, cov(first, 190, a.name));
    const bg = h('div', { class: 'abg' });
    const plays = list.reduce((t, s) => t + nPlays(s), 0);
    const head = h('div', { class: 'ahead' }, bg, h('div', { class: 'afg' }, ph,
      h('div', { class: 'ainfo' }, h('h2', null, a.name), h('div', { class: 'sub' }, sub + (plays ? ' · ' + plays + (plays === 1 ? ' reproducción' : ' reproducciones') : '')), h('div', { class: 'acts' }, acts))));
    if (window.muse && store.artistPhotos !== false) {
      API.artistPhoto(a.name).then((d) => {
        if (!d || !head.isConnected) return;
        bg.style.backgroundImage = 'url("' + d + '")'; ph.style.backgroundImage = 'url("' + d + '")'; ph.classList.add('has'); ph.replaceChildren();
      }).catch(() => {});
    }
    const sc = h('div', { class: 'scroll ahome' });
    sc.append(head);
    const pop = list.slice().sort((x, y) => nPlays(y) - nPlays(x)).slice(0, 5);
    if (pop.length) {
      const rf = songRow(pop, label);
      const box = h('div', { class: 'apop' }); pop.forEach((s, i) => box.append(rf(s, i)));
      sc.append(h('section', { class: 'hsec' }, h('h3', null, 'Populares'), box));
    }
    if (a.albums.size > 1) {
      const row = h('div', { class: 'hrow' });
      for (const al of S.albums.filter((x) => a.albums.has(x.name) && x.songs.some((s) => s.artist === a.name))) {
        const c = h('div', { class: 'hcard', style: 'width:140px' }, cov(al.songs[0], 140), h('div', { class: 't' }, al.name), h('div', { class: 'a' }, al.songs.length + (al.songs.length === 1 ? ' canción' : ' canciones')));
        c.addEventListener('click', () => go({ name: 'detail', type: 'album', key: al.key }));
        row.append(c);
      }
      sc.append(h('section', { class: 'hsec' }, h('h3', null, 'Álbumes'), row));
    }
    sc.append(h('section', { class: 'hsec' }, h('h3', null, 'Todas las canciones')));
    sc.append(h('div', { class: 'rowhead' }, h('div', { style: 'text-align:center' }, '#'), h('div'), h('div', null, 'Título'), h('div', null, 'Artista'), h('div', null, 'Álbum'), h('div'), h('div', { style: 'text-align:right' }, 'Dur.')));
    const rf = songRow(list, label), all = h('div', { class: 'aall' });
    list.slice(0, 800).forEach((s, i) => { const r = rf(s, i); r.style.height = '56px'; all.append(r); });
    sc.append(all);
    view.append(sc);
  }

  function settingsPanel() {
    const n = S.songs.filter((s) => s.stamp > 0).length;
    const row = (lbl, sub, ctl) => h('div', { class: 'set' }, h('div', { class: 'lbl' }, lbl, sub ? h('small', null, sub) : null), ctl);
    return h('div', { class: 'panelc' }, h('h3', null, 'Sello y fotos'),
      row('Canciones con sello de Muse', 'Las canciones selladas en el teléfono conservan su fecha de llegada automáticamente, aunque las copies por cable', h('b', null, String(n))),
      row('Fotos de artistas desde internet', 'Busca la foto en Deezer para la pantalla de cada artista. Solo se envía el nombre', h('input', { type: 'checkbox', class: 'chk', checked: store.artistPhotos !== false, onchange: (e) => { store.artistPhotos = e.target.checked; save('artistPhotos'); } })));
  }

  return { home, artist, settingsPanel };
})();
window.U5 = U5;
if (S.view.name === 'home') render();
