'use strict';
const B = window.bubble;
const $ = (s) => document.querySelector(s);
const ICONS = {
  play: 'M7,4.5L19.5,12L7,19.5Z', pause: 'M7,4.5h3v15H7z M14,4.5h3v15h-3z',
  next: 'M6,5L16,12L6,19Z M19,5L19,19', prev: 'M18,5L8,12L18,19Z M5,5L5,19',
  open: 'M14,3h7v7 M21,3L10,14 M19,14v5a2,2 0 0 1 -2,2H5a2,2 0 0 1 -2,-2V7a2,2 0 0 1 2,-2h5'
};
function ic(name, size) {
  const ns = 'http://www.w3.org/2000/svg';
  const s = document.createElementNS(ns, 'svg'); s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('width', size); s.setAttribute('height', size);
  const p = document.createElementNS(ns, 'path'); p.setAttribute('d', ICONS[name]);
  const f = name !== 'open';
  p.setAttribute('fill', f ? 'currentColor' : 'none'); p.setAttribute('stroke', 'currentColor'); p.setAttribute('stroke-width', f ? '1.6' : '2');
  p.setAttribute('stroke-linecap', 'round'); p.setAttribute('stroke-linejoin', 'round');
  s.append(p); return s;
}
const st = { title: '', artist: '', playing: false, frac: 0, cover: null, accent: '#9d8cff' };
let expanded = false, hideT = null;
const CIRC = 2 * Math.PI * 29;

function mkBtn(cmd, name, size, cls) {
  const b = document.createElement('button'); if (cls) b.className = cls;
  b.append(ic(name, size)); b.dataset.n = name;
  b.addEventListener('click', (e) => { e.stopPropagation(); B.cmd(cmd); arm(); });
  return b;
}
const btns = $('#btns');
const bPrev = mkBtn('prev', 'prev', 18), bPlay = mkBtn('toggle', 'play', 20, 'main'), bNext = mkBtn('next', 'next', 18), bOpen = mkBtn('open', 'open', 17);
btns.append(bPrev, bPlay, bNext, bOpen);
$('#ov').append(ic('play', 22));
$('#meta').addEventListener('click', () => B.cmd('open'));
$('#meta').style.cursor = 'pointer';

function paint(p) {
  Object.assign(st, p || {});
  document.body.classList.toggle('playing', !!st.playing);
  document.documentElement.style.setProperty('--accent', st.accent || '#9d8cff');
  if (p && 'cover' in p) $('#cov').style.backgroundImage = st.cover ? `url(${st.cover})` : '';
  $('#tt').textContent = st.title; $('#ar').textContent = st.artist;
  $('#prg').style.strokeDashoffset = String(CIRC * (1 - Math.max(0, Math.min(1, st.frac || 0))));
  const want = st.playing ? 'pause' : 'play';
  if (bPlay.dataset.n !== want) { bPlay.replaceChildren(ic(want, 20)); bPlay.dataset.n = want; }
}
B.onState(paint);
B.onSide((side) => document.body.classList.toggle('right', side === 'right'));

function arm() { clearTimeout(hideT); if (expanded) hideT = setTimeout(() => setExpanded(false), 4500); }
function setExpanded(on) {
  expanded = on; document.body.classList.toggle('exp', on);
  if (!on) document.body.classList.remove('right');
  B.expand(on); arm();
}

// arrastrar la burbuja; un toque simple la abre o la cierra
const orb = $('#orb');
let drag = null;
orb.addEventListener('pointerdown', (e) => {
  orb.setPointerCapture(e.pointerId);
  const p = B.pos();
  drag = { sx: e.screenX, sy: e.screenY, x: p.x, y: p.y, moved: false };
});
orb.addEventListener('pointermove', (e) => {
  if (!drag || expanded) return;
  const dx = e.screenX - drag.sx, dy = e.screenY - drag.sy;
  if (!drag.moved && Math.abs(dx) + Math.abs(dy) > 5) drag.moved = true;
  if (drag.moved) B.moveTo(drag.x + dx, drag.y + dy);
});
orb.addEventListener('pointerup', () => {
  if (!drag) return;
  const d = drag; drag = null;
  if (d.moved && !expanded) B.drop(); else setExpanded(!expanded);
});
orb.addEventListener('dblclick', () => B.cmd('open'));
