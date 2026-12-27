package com.e3.promptlib

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Export {
    fun writeJson(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(Json.libraryToString(Repo.lib.value).toByteArray(Charsets.UTF_8)) }
        true
    } catch (e: Exception) {
        false
    }

    fun readLibrary(ctx: Context, uri: Uri): Library? {
        return try {
            val s = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return null
            Json.libraryFromString(s)
        } catch (e: Exception) {
            null
        }
    }

    private val BAD = Regex("""[\\/:*?"<>|\r\n]+""")
    private fun safe(s: String): String {
        val t = s.replace(BAD, " ").replace(Regex("\\s+"), " ").trim().take(80)
        return if (t.isEmpty()) "Sin título" else t
    }

    /** Notas Markdown (una por prompt) en un .zip, listas para copiar a una bóveda de Obsidian. Los privados no se exportan. */
    fun writeMarkdownZip(ctx: Context, uri: Uri): Int {
        val lib = Repo.lib.value
        var count = 0
        val used = HashSet<String>()
        val root = "Biblioteca de prompts"
        try {
            val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: return 0
            ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                for (p in lib.prompts) {
                    if (p.purged || p.trashed || p.locked) continue
                    val parts = ArrayList<String>()
                    var c = Logic.cat(lib, p.categoryId)
                    var g = 0
                    while (c != null && g++ < 20) {
                        parts.add(0, safe(c.name))
                        c = Logic.cat(lib, c.parentId)
                    }
                    val dir = (listOf(root) + parts).joinToString("/")
                    val base = safe(p.title)
                    var name = base
                    var i = 2
                    while (!used.add("$dir/$name".lowercase())) name = "$base ${i++}"

                    var img = ""
                    if (p.img.startsWith("data:image")) {
                        val comma = p.img.indexOf(',')
                        if (comma > 0) {
                            try {
                                val bytes = Base64.decode(p.img.substring(comma + 1), Base64.DEFAULT)
                                zip.putNextEntry(ZipEntry("$root/_img/${p.id}.jpg"))
                                zip.write(bytes)
                                zip.closeEntry()
                                img = "![[${p.id}.jpg]]\n\n"
                            } catch (_: Exception) {
                            }
                        }
                    }
                    val sb = StringBuilder()
                    sb.append("---\n")
                    sb.append("titulo: \"").append(p.title.replace("\"", "'")).append("\"\n")
                    sb.append("categoria: \"").append(parts.joinToString("/")).append("\"\n")
                    sb.append("etiquetas: [").append(p.tags.joinToString(", ") { "\"" + it.replace("\"", "'") + "\"" }).append("]\n")
                    if (p.model.isNotBlank()) sb.append("modelo: \"").append(p.model.replace("\"", "'")).append("\"\n")
                    if (p.rating > 0) sb.append("valoracion: ").append(p.rating).append("\n")
                    sb.append("favorito: ").append(p.fav).append("\n")
                    sb.append("usos: ").append(p.uses).append("\n---\n")
                    sb.append(img).append(p.text).append("\n")
                    if (p.notes.isNotBlank()) sb.append("\n## Notas\n").append(p.notes).append("\n")
                    if (p.variants.isNotEmpty()) {
                        sb.append("\n## Variantes\n")
                        for (v in p.variants) {
                            sb.append("\n### ").append(v.title.ifBlank { "Variante" }).append("\n").append(v.text).append("\n")
                        }
                    }
                    zip.putNextEntry(ZipEntry("$dir/$name.md"))
                    zip.write(sb.toString().toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                    count++
                }
            }
        } catch (e: Exception) {
            return -1
        }
        return count
    }
}
