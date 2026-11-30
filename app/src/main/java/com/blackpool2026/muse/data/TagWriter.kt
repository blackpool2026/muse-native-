package com.blackpool2026.muse.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.CRC32

/**
 * Modifica las etiquetas de un MP3 con red de seguridad:
 *  1. copia el original a una carpeta temporal,
 *  2. crea la versión nueva y comprueba tamaño y audio,
 *  3. la escribe sobre el archivo y vuelve a leerlo para confirmar,
 *  4. si algo falla en cualquier punto, restaura el original.
 */
object TagWriter {
    fun isMp3(s: Song): Boolean = s.mime.equals("audio/mpeg", true) || s.path.endsWith(".mp3", true)

    private fun crc(f: File): Long {
        val c = CRC32()
        f.inputStream().use { i ->
            val buf = ByteArray(65536)
            while (true) { val n = i.read(buf); if (n < 0) break; c.update(buf, 0, n) }
        }
        return c.value
    }

    private fun crcOf(cr: ContentResolver, uri: Uri): Long {
        val c = CRC32()
        (cr.openInputStream(uri) ?: throw IOException("no se pudo releer")).use { i ->
            val buf = ByteArray(65536)
            while (true) { val n = i.read(buf); if (n < 0) break; c.update(buf, 0, n) }
        }
        return c.value
    }

    private fun write(cr: ContentResolver, uri: Uri, f: File) {
        (cr.openOutputStream(uri, "wt") ?: throw IOException("no se pudo abrir para escribir")).use { o ->
            f.inputStream().use { it.copyTo(o) }
            o.flush()
        }
    }

    /** El audio (todo lo que va después de la etiqueta) debe ser idéntico en ambos archivos. */
    private fun sameAudio(orig: File, fresh: File, oldLen: Long, newLen: Long): Boolean {
        val n = orig.length() - oldLen
        if (n <= 0 || fresh.length() - newLen != n) return n == fresh.length() - newLen
        val chunk = minOf(n, 262144L).toInt()
        RandomAccessFile(orig, "r").use { a ->
            RandomAccessFile(fresh, "r").use { b ->
                for (start in listOf(0L, n - chunk)) {
                    val x = ByteArray(chunk); val y = ByteArray(chunk)
                    a.seek(oldLen + start); a.readFully(x)
                    b.seek(newLen + start); b.readFully(y)
                    if (!x.contentEquals(y)) return false
                }
            }
        }
        return true
    }

    /** Devuelve null si todo salió bien, o un texto con el motivo del fallo. */
    fun apply(ctx: Context, uri: Uri, edit: Id3.Edit): String? {
        val cr = ctx.contentResolver
        val orig = try { File.createTempFile("tag_orig", ".mp3", ctx.cacheDir) } catch (_: Throwable) { return "No hay espacio temporal" }
        val fresh = try { File.createTempFile("tag_new", ".mp3", ctx.cacheDir) } catch (_: Throwable) { orig.delete(); return "No hay espacio temporal" }
        try {
            (cr.openInputStream(uri) ?: return "No se pudo leer el archivo").use { i ->
                orig.outputStream().use { o -> i.copyTo(o) }
            }
            val res = try {
                orig.inputStream().use { i -> fresh.outputStream().buffered().use { o -> Id3.rewrite(i, o, edit) } }
            } catch (e: IOException) {
                return "Sus etiquetas tienen un formato no compatible"
            }
            if (fresh.length() != orig.length() - res.oldLen + res.newLen) return "La comprobación previa falló"
            if (!sameAudio(orig, fresh, res.oldLen, res.newLen)) return "La comprobación previa falló"
            val expected = crc(fresh)
            try {
                write(cr, uri, fresh)
                if (crcOf(cr, uri) != expected) throw IOException("la relectura no coincide")
            } catch (e: Throwable) {
                try { write(cr, uri, orig) } catch (_: Throwable) {}
                return if (e is SecurityException) "Android no dio permiso para modificar el archivo"
                else "No se pudo escribir el archivo (se restauró el original)"
            }
            return null
        } catch (e: SecurityException) {
            return "Android no dio permiso para modificar el archivo"
        } catch (e: Throwable) {
            return "Error inesperado: ${e.javaClass.simpleName}"
        } finally {
            try { orig.delete() } catch (_: Throwable) {}
            try { fresh.delete() } catch (_: Throwable) {}
        }
    }

    /** Lee las etiquetas del archivo (para rellenar el editor). */
    fun read(ctx: Context, uri: Uri): Id3.Info = try {
        ctx.contentResolver.openInputStream(uri)?.use { Id3.readInfo(it) } ?: Id3.Info()
    } catch (_: Throwable) { Id3.Info() }
}
