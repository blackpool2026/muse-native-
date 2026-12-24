package com.blackpool2026.muse.data

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Lector y escritor de etiquetas ID3v2 para archivos MP3 (sin librerías externas).
 * Conserva los demás datos de la etiqueta (letras, comentarios...) y no toca el audio.
 * Si la etiqueta es de una versión que no se puede tratar con seguridad, lanza IOException
 * y el archivo original queda intacto.
 */
object Id3 {
    /** Cambios a aplicar. null = no cambiar ese dato; texto vacío = borrarlo. */
    class Edit(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val albumArtist: String? = null,
        val year: String? = null,
        val genre: String? = null,
        val track: String? = null,
        /** Imagen JPEG o PNG para la portada. */
        val cover: ByteArray? = null,
        val removeCover: Boolean = false,
        /** Sello de Muse: identificador único y fecha (segundos) en que la canción entró a la biblioteca. */
        val stampId: String? = null,
        val stampDate: Long = 0L
    )

    class Info(
        val title: String = "", val artist: String = "", val album: String = "", val albumArtist: String = "",
        val year: String = "", val genre: String = "", val track: String = "", val hasCover: Boolean = false
    )

    /** Tamaño de la etiqueta antigua y de la nueva, para comprobar el resultado. */
    class Result(val oldLen: Long, val newLen: Long)

    private class Frame(val id: String, val flags: Int, val body: ByteArray)
    private class Tag(val version: Int, val frames: List<Frame>, val consumed: Long)

    private val V22 = mapOf(
        "TT2" to "TIT2", "TP1" to "TPE1", "TP2" to "TPE2", "TAL" to "TALB", "TYE" to "TYER", "TCO" to "TCON",
        "TRK" to "TRCK", "TCM" to "TCOM", "TPA" to "TPOS", "TBP" to "TBPM", "COM" to "COMM", "ULT" to "USLT"
    )

    // ───────────────────────── utilidades ─────────────────────────
    private fun readFully(inp: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) {
            val r = inp.read(buf, n, buf.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    private fun synchsafe(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or
            ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun be32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun writeSynchsafe(o: OutputStream, n: Int) {
        o.write((n shr 21) and 0x7F); o.write((n shr 14) and 0x7F); o.write((n shr 7) and 0x7F); o.write(n and 0x7F)
    }

    private fun writeBe32(o: OutputStream, n: Int) {
        o.write((n shr 24) and 0xFF); o.write((n shr 16) and 0xFF); o.write((n shr 8) and 0xFF); o.write(n and 0xFF)
    }

    private fun deunsync(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            val v = b[i].toInt() and 0xFF
            out.write(v)
            if (v == 0xFF && i + 1 < b.size && b[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    // ───────────────────────── lectura ─────────────────────────
    /** Lee la etiqueta ID3v2 del inicio. Devuelve null si no hay (y deja el flujo en su sitio). */
    private fun readTag(inp: BufferedInputStream): Tag? {
        inp.mark(16)
        val h = ByteArray(10)
        val n = readFully(inp, h)
        if (n < 10 || h[0] != 0x49.toByte() || h[1] != 0x44.toByte() || h[2] != 0x33.toByte()) {
            inp.reset()
            return null
        }
        val ver = h[3].toInt() and 0xFF
        val flags = h[5].toInt() and 0xFF
        if (ver !in 2..4) throw IOException("ID3v2.$ver no compatible")
        if (((h[6].toInt() or h[7].toInt() or h[8].toInt() or h[9].toInt()) and 0x80) != 0) throw IOException("tamaño inválido")
        val size = synchsafe(h, 6)
        var body = ByteArray(size)
        if (readFully(inp, body) < size) throw IOException("etiqueta incompleta")
        if ((flags and 0x80) != 0) {
            if (ver == 4) throw IOException("etiqueta con sincronización")
            body = deunsync(body)
        }
        var pos = 0
        if (ver == 2 && (flags and 0x40) != 0) throw IOException("etiqueta comprimida")
        if (ver == 3 && (flags and 0x40) != 0) pos = 4 + be32(body, 0)
        if (ver == 4 && (flags and 0x40) != 0) pos = synchsafe(body, 0)
        if (pos < 0 || pos > body.size) throw IOException("cabecera extendida inválida")

        val frames = ArrayList<Frame>()
        if (ver == 2) {
            while (pos + 6 <= body.size && body[pos].toInt() != 0) {
                val id = String(body, pos, 3, Charsets.ISO_8859_1)
                val len = ((body[pos + 3].toInt() and 0xFF) shl 16) or ((body[pos + 4].toInt() and 0xFF) shl 8) or
                    (body[pos + 5].toInt() and 0xFF)
                if (pos + 6 + len > body.size) break
                val data = body.copyOfRange(pos + 6, pos + 6 + len)
                pos += 6 + len
                val mapped = V22[id]
                if (mapped != null && len > 0) frames.add(Frame(mapped, 0, data))
                else if (id == "PIC" && len > 6) {
                    val fmt = String(data, 1, 3, Charsets.ISO_8859_1)
                    val mime = if (fmt.equals("PNG", true)) "image/png" else "image/jpeg"
                    val o = ByteArrayOutputStream()
                    o.write(data[0].toInt()); o.write(mime.toByteArray(Charsets.ISO_8859_1)); o.write(0)
                    o.write(data[4].toInt()); o.write(data, 5, data.size - 5)
                    frames.add(Frame("APIC", 0, o.toByteArray()))
                }
            }
        } else {
            while (pos + 10 <= body.size) {
                if (body[pos].toInt() == 0) break
                var ok = true
                for (k in 0 until 4) {
                    val c = body[pos + k].toInt()
                    if (!((c in 65..90) || (c in 48..57))) ok = false
                }
                if (!ok) break
                val len = if (ver == 4) synchsafe(body, pos + 4) else be32(body, pos + 4)
                val fl = ((body[pos + 8].toInt() and 0xFF) shl 8) or (body[pos + 9].toInt() and 0xFF)
                if (len < 0 || pos + 10 + len > body.size) break
                frames.add(Frame(String(body, pos, 4, Charsets.ISO_8859_1), fl, body.copyOfRange(pos + 10, pos + 10 + len)))
                pos += 10 + len
            }
        }
        var consumed = 10L + size
        if (ver == 4 && (flags and 0x10) != 0) {
            val foot = ByteArray(10)
            readFully(inp, foot)
            consumed += 10
        }
        return Tag(ver, frames, consumed)
    }

    private fun decodeText(body: ByteArray): String {
        if (body.size < 2) return ""
        val cs = when (body[0].toInt()) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(body, 1, body.size - 1, cs).substringBefore('\u0000').trim()
    }

    private fun cleanGenre(g: String): String {
        val m = Regex("^\\((\\d+)\\)(.*)$").find(g)
        val s = if (m != null) m.groupValues[2] else g
        return if (s.isNotEmpty() && s.all { it.isDigit() }) "" else s.trim()
    }

    /** Datos de la etiqueta de un MP3 (vacío si no tiene o no se puede leer). */
    fun readInfo(src: InputStream): Info {
        val inp = BufferedInputStream(src, 65536)
        val tag = try { readTag(inp) } catch (_: IOException) { null } ?: return Info()
        fun t(id: String): String = tag.frames.firstOrNull { it.id == id }?.let { decodeText(it.body) }.orEmpty()
        val year = t("TYER").ifEmpty { t("TDRC") }.take(4)
        return Info(
            t("TIT2"), t("TPE1"), t("TALB"), t("TPE2"), year, cleanGenre(t("TCON")), t("TRCK"),
            tag.frames.any { it.id == "APIC" }
        )
    }

    /** Frame TXXX (texto personalizado) en ASCII. */
    private fun txxxFrame(desc: String, value: String): Frame {
        val b = ByteArrayOutputStream()
        b.write(0)
        b.write(desc.toByteArray(Charsets.ISO_8859_1)); b.write(0)
        b.write(value.toByteArray(Charsets.ISO_8859_1))
        return Frame("TXXX", 0, b.toByteArray())
    }

    /** Descripción y valor de un frame TXXX. */
    private fun txxx(b: ByteArray): Pair<String, String>? {
        if (b.size < 2) return null
        val enc = b[0].toInt()
        val cs = when (enc) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        val wide = enc == 1 || enc == 2
        var i = 1
        val desc: String
        if (wide) {
            while (i + 1 < b.size && !(b[i].toInt() == 0 && b[i + 1].toInt() == 0)) i += 2
            desc = String(b, 1, minOf(i, b.size) - 1, cs)
            i += 2
        } else {
            while (i < b.size && b[i].toInt() != 0) i++
            desc = String(b, 1, minOf(i, b.size) - 1, cs)
            i += 1
        }
        if (i > b.size) return null
        val v = String(b, i, b.size - i, cs).replace("\u0000", "").trim().trim('\uFEFF')
        return desc.trim().trim('\uFEFF') to v
    }

    /**
     * Lee solo el sello de Muse (fecha en segundos) de un MP3 sin cargar la etiqueta completa
     * (se saltan las portadas). null si no tiene sello o no se puede leer.
     */
    fun readStamp(src: InputStream): Long? = readStampFull(src).first

    /** Fecha (segundos) e identificador del sello de Muse de un MP3. Cada uno es null si no está. */
    fun readStampFull(src: InputStream): Pair<Long?, String?> {
        var date: Long? = null
        var mid: String? = null
        val inp = BufferedInputStream(src, 32768)
        val h = ByteArray(10)
        if (readFully(inp, h) < 10 || h[0] != 0x49.toByte() || h[1] != 0x44.toByte() || h[2] != 0x33.toByte()) return null to null
        val ver = h[3].toInt() and 0xFF
        val flags = h[5].toInt() and 0xFF
        if (ver != 3 && ver != 4) return null to null
        if ((flags and 0x80) != 0) return null to null
        val size = synchsafe(h, 6)
        var read = 0L
        if ((flags and 0x40) != 0) {
            val e = ByteArray(4)
            if (readFully(inp, e) < 4) return null to null
            val len = if (ver == 4) synchsafe(e, 0) - 4 else be32(e, 0)
            if (len < 0 || len > size) return null to null
            skipN(inp, len.toLong()); read += 4 + len
        }
        val fh = ByteArray(10)
        while (read + 10 <= size) {
            if (readFully(inp, fh) < 10) break
            read += 10
            if (fh[0].toInt() == 0) break
            val id = String(fh, 0, 4, Charsets.ISO_8859_1)
            val len = if (ver == 4) synchsafe(fh, 4) else be32(fh, 4)
            if (len < 0 || read + len > size) break
            if (id == "TXXX" && len in 2..512) {
                val body = ByteArray(len)
                if (readFully(inp, body) < len) break
                val t = txxx(body)
                if (t != null && t.first == "MUSE_ADDED") date = t.second.toLongOrNull()?.takeIf { it > 0 }
                else if (t != null && t.first == "MUSE_ID") mid = t.second.trim().ifBlank { null }
                if (date != null && mid != null) break
            } else skipN(inp, len.toLong())
            read += len
        }
        return date to mid
    }

    private fun skipN(inp: InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val s = inp.skip(left)
            if (s <= 0) { if (inp.read() < 0) return; left-- } else left -= s
        }
    }

    /** Letra incrustada (frame USLT) de un MP3, o null si no tiene. */
    fun readLyrics(src: InputStream): String? {
        val inp = BufferedInputStream(src, 65536)
        val tag = try { readTag(inp) } catch (_: IOException) { null } ?: return null
        val b = tag.frames.firstOrNull { it.id == "USLT" }?.body ?: return null
        if (b.size < 5) return null
        val enc = b[0].toInt()
        val cs = when (enc) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        val wide = enc == 1 || enc == 2
        var i = 4 // codificación (1) + idioma (3)
        if (wide) {
            while (i + 1 < b.size && !(b[i].toInt() == 0 && b[i + 1].toInt() == 0)) i += 2
            i += 2
        } else {
            while (i < b.size && b[i].toInt() != 0) i++
            i += 1
        }
        if (i >= b.size) return null
        return String(b, i, b.size - i, cs).replace("\u0000", "").trim().ifBlank { null }
    }

    // ───────────────────────── escritura ─────────────────────────
    private fun textFrame(id: String, v: String): Frame {
        val b = ByteArrayOutputStream()
        if (v.all { it.code <= 0xFF }) {
            b.write(0); b.write(v.toByteArray(Charsets.ISO_8859_1))
        } else {
            b.write(1); b.write(0xFF); b.write(0xFE); b.write(v.toByteArray(Charsets.UTF_16LE))
        }
        return Frame(id, 0, b.toByteArray())
    }

    private fun pictureFrame(img: ByteArray): Frame {
        val png = img.size > 4 && img[0] == 0x89.toByte() && img[1] == 0x50.toByte() && img[2] == 0x4E.toByte() && img[3] == 0x47.toByte()
        val b = ByteArrayOutputStream()
        b.write(0)
        b.write((if (png) "image/png" else "image/jpeg").toByteArray(Charsets.ISO_8859_1))
        b.write(0)
        b.write(3)   // portada frontal
        b.write(0)   // descripción vacía
        b.write(img)
        return Frame("APIC", 0, b.toByteArray())
    }

    /**
     * Copia `src` a `out` cambiando solo la etiqueta ID3v2 del principio según `edit`.
     * El audio se copia tal cual. Lanza IOException si no es seguro modificar este archivo.
     */
    fun rewrite(src: InputStream, out: OutputStream, edit: Edit): Result {
        val inp = if (src is BufferedInputStream) src else BufferedInputStream(src, 65536)
        val old = readTag(inp)
        val ver = if (old != null && old.version == 4) 4 else 3

        val drop = HashSet<String>()
        if (edit.title != null) drop.add("TIT2")
        if (edit.artist != null) drop.add("TPE1")
        if (edit.album != null) drop.add("TALB")
        if (edit.albumArtist != null) drop.add("TPE2")
        if (edit.genre != null) drop.add("TCON")
        if (edit.track != null) drop.add("TRCK")
        if (edit.year != null) drop.addAll(listOf("TYER", "TDAT", "TIME", "TDRC", "TRDA"))
        if (edit.cover != null || edit.removeCover) drop.add("APIC")

        val frames = ArrayList<Frame>()
        old?.frames?.filterTo(frames) { f ->
            f.id !in drop && !(edit.stampId != null && f.id == "TXXX" && txxx(f.body)?.first?.startsWith("MUSE_") == true)
        }
        fun text(id: String, v: String?) { if (!v.isNullOrBlank()) frames.add(textFrame(id, v.trim())) }
        text("TIT2", edit.title); text("TPE1", edit.artist); text("TALB", edit.album)
        text("TPE2", edit.albumArtist); text("TCON", edit.genre); text("TRCK", edit.track)
        text(if (ver == 4) "TDRC" else "TYER", edit.year)
        if (edit.cover != null) frames.add(pictureFrame(edit.cover))
        if (edit.stampId != null) {
            frames.add(txxxFrame("MUSE_ADDED", edit.stampDate.toString()))
            frames.add(txxxFrame("MUSE_ID", edit.stampId))
        }

        val body = ByteArrayOutputStream()
        for (f in frames) {
            body.write(f.id.toByteArray(Charsets.ISO_8859_1))
            if (ver == 4) writeSynchsafe(body, f.body.size) else writeBe32(body, f.body.size)
            body.write((f.flags shr 8) and 0xFF); body.write(f.flags and 0xFF)
            body.write(f.body)
        }
        body.write(ByteArray(256))
        val total = body.size()
        out.write(byteArrayOf(0x49, 0x44, 0x33, ver.toByte(), 0, 0))
        writeSynchsafe(out, total)
        body.writeTo(out)
        val buf = ByteArray(65536)
        while (true) {
            val r = inp.read(buf)
            if (r < 0) break
            out.write(buf, 0, r)
        }
        out.flush()
        return Result(old?.consumed ?: 0L, 10L + total)
    }
}
