'use strict';
// Sello de Muse para MP3: escribe dos frames TXXX (MUSE_ID y MUSE_ADDED) dentro de la etiqueta ID3v2.
// Mismo formato que la app de Android. Nunca deja un archivo a medias: o se escribe en el hueco libre
// de la etiqueta, o se crea un temporal y se renombra; si algo falla, el original queda intacto.
const fs = require('fs');
const fsp = fs.promises;

const PAD = 1024;
const be32 = (b, o) => ((b[o] * 16777216) + (b[o + 1] << 16) + (b[o + 2] << 8) + b[o + 3]);
const ss32 = (b, o) => ((b[o] & 0x7f) << 21) | ((b[o + 1] & 0x7f) << 14) | ((b[o + 2] & 0x7f) << 7) | (b[o + 3] & 0x7f);
function putSS(n) { return Buffer.from([(n >> 21) & 0x7f, (n >> 14) & 0x7f, (n >> 7) & 0x7f, n & 0x7f]); }
function putBE(n) { return Buffer.from([(n >>> 24) & 255, (n >>> 16) & 255, (n >>> 8) & 255, n & 255]); }

function txxxFrame(ver, desc, value) {
  const body = Buffer.concat([Buffer.from([0]), Buffer.from(desc, 'latin1'), Buffer.from([0]), Buffer.from(value, 'latin1')]);
  return Buffer.concat([Buffer.from('TXXX', 'latin1'), ver === 4 ? putSS(body.length) : putBE(body.length), Buffer.from([0, 0]), body]);
}

// Descripción y valor de un TXXX (solo codificaciones que usamos/leemos: Latin-1 y UTF-8; las demás se ignoran).
function txxxRead(body) {
  if (body.length < 2) return null;
  const enc = body[0];
  if (enc === 0 || enc === 3) {
    const cs = enc === 3 ? 'utf8' : 'latin1';
    let i = 1; while (i < body.length && body[i] !== 0) i++;
    return { desc: body.toString(cs, 1, i), value: body.toString(cs, Math.min(i + 1, body.length)).replace(/\0+$/, '') };
  }
  if (enc === 1 || enc === 2) {
    const le = enc === 1 && body.length > 2 && body[1] === 0xff && body[2] === 0xfe;
    const dec = (buf) => { let b = buf; if (enc === 1 && b.length >= 2 && ((b[0] === 0xff && b[1] === 0xfe) || (b[0] === 0xfe && b[1] === 0xff))) { const l = b[0] === 0xff; b = b.slice(2); return l ? b.toString('utf16le') : Buffer.from(b).swap16().toString('utf16le'); } return enc === 2 ? Buffer.from(b).swap16().toString('utf16le') : b.toString('utf16le'); };
    let i = 1; while (i + 1 < body.length && !(body[i] === 0 && body[i + 1] === 0)) i += 2;
    return { desc: dec(body.slice(1, i)), value: dec(body.slice(Math.min(i + 2, body.length))).replace(/\0+$/, '') };
  }
  return null;
}

// Analiza la etiqueta de un buffer con el inicio del archivo. Devuelve:
//  { none:true } sin etiqueta; { unsafe:true } etiqueta que no tocamos; o {ver, tagSize, framesEnd, id, added}
function parseTag(buf) {
  if (buf.length < 10 || buf.toString('latin1', 0, 3) !== 'ID3') return { none: true };
  const ver = buf[3], flags = buf[5];
  if (ver !== 3 && ver !== 4) return { unsafe: true };
  if (flags & 0x80 || flags & 0x40 || flags & 0x10) return { unsafe: true }; // unsync, cabecera extendida, pie
  const tagSize = ss32(buf, 6);
  if (buf.length < 10 + tagSize) return { unsafe: true, short: true };
  let p = 10; const end = 10 + tagSize;
  let id = '', added = '';
  while (p + 10 <= end) {
    if (buf[p] === 0) break; // empieza el relleno
    const fid = buf.toString('latin1', p, p + 4);
    if (!/^[A-Z0-9]{4}$/.test(fid)) return { unsafe: true };
    const len = ver === 4 ? ss32(buf, p + 4) : be32(buf, p + 4);
    if (len < 0 || p + 10 + len > end) return { unsafe: true };
    if (fid === 'TXXX' && len > 2 && len < 600) {
      const t = txxxRead(buf.slice(p + 10, p + 10 + len));
      if (t && t.desc === 'MUSE_ID') id = t.value.trim();
      else if (t && t.desc === 'MUSE_ADDED') added = t.value.trim();
    }
    p += 10 + len;
  }
  return { ver, tagSize, framesEnd: p - 10, id, added };
}

// Sella un MP3. Devuelve 'ok' | 'has' (ya tenía sello) | 'skip' (etiqueta que no se toca) | 'fail:<motivo>'.
async function stampFile(file, mid, addedSec) {
  let fd = null, tmp = null;
  try {
    const st = await fsp.stat(file);
    fd = await fsp.open(file, 'r');
    const head = Buffer.alloc(10);
    const { bytesRead } = await fd.read(head, 0, 10, 0);
    let info = { none: true }, tagBuf = Buffer.alloc(0);
    if (bytesRead === 10 && head.toString('latin1', 0, 3) === 'ID3') {
      const total = 10 + ss32(head, 6);
      if (total > 64 * 1024 * 1024 || total > st.size) { await fd.close(); return 'skip'; }
      tagBuf = Buffer.alloc(total);
      await fd.read(tagBuf, 0, total, 0);
      info = parseTag(tagBuf);
      if (info.unsafe) { await fd.close(); return 'skip'; }
    }
    if (info.id) { await fd.close(); return 'has'; }
    const ver = info.none ? 3 : info.ver;
    const frames = [txxxFrame(ver, 'MUSE_ID', mid)];
    if (!info.added) frames.push(txxxFrame(ver, 'MUSE_ADDED', String(Math.floor(addedSec))));
    const nf = Buffer.concat(frames);

    // 1) cabe en el relleno libre de la etiqueta: se escribe en sitio, solo esos bytes
    if (!info.none && info.tagSize - info.framesEnd >= nf.length && tagBuf.slice(10 + info.framesEnd, 10 + info.framesEnd + nf.length).every((b) => b === 0)) {
      await fd.close(); fd = null;
      const w = await fsp.open(file, 'r+');
      try { await w.write(nf, 0, nf.length, 10 + info.framesEnd); } finally { await w.close(); }
      await fsp.utimes(file, st.atime, st.mtime);
      return 'ok';
    }

    // 2) hay que reescribir: etiqueta nueva + audio original, en un temporal que luego reemplaza al archivo
    const oldFrames = info.none ? Buffer.alloc(0) : tagBuf.slice(10, 10 + info.framesEnd);
    const newSize = oldFrames.length + nf.length + PAD;
    const hdr = Buffer.concat([Buffer.from('ID3', 'latin1'), Buffer.from([ver, 0, 0]), putSS(newSize)]);
    const tag = Buffer.concat([hdr, oldFrames, nf, Buffer.alloc(PAD)]);
    const audioStart = info.none ? 0 : 10 + info.tagSize;
    tmp = file + '.muse-tmp';
    const out = await fsp.open(tmp, 'w');
    try {
      await out.write(tag, 0, tag.length, 0);
      const chunk = Buffer.alloc(1 << 20);
      let pos = audioStart, wpos = tag.length;
      for (;;) {
        const r = await fd.read(chunk, 0, chunk.length, pos);
        if (!r.bytesRead) break;
        await out.write(chunk, 0, r.bytesRead, wpos);
        pos += r.bytesRead; wpos += r.bytesRead;
      }
      await out.sync();
    } finally { await out.close(); }
    await fd.close(); fd = null;
    const expect = tag.length + (st.size - audioStart);
    const ts = await fsp.stat(tmp);
    if (ts.size !== expect) throw new Error('tamaño inesperado');
    await fsp.utimes(tmp, st.atime, st.mtime);
    await fsp.rename(tmp, file);
    tmp = null;
    return 'ok';
  } catch (e) {
    return 'fail:' + (e && e.code || e && e.message || 'error');
  } finally {
    if (fd) { try { await fd.close(); } catch (_) {} }
    if (tmp) { try { await fsp.unlink(tmp); } catch (_) {} }
  }
}

module.exports = { stampFile, parseTag, txxxFrame, txxxRead };
