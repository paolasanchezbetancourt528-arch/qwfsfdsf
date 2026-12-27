package com.e3.promptlib

import org.json.JSONArray
import org.json.JSONObject

/* ---------- Modelo de datos (mismo formato v2 que la app de PC) ---------- */

data class Variant(val id: String, val title: String, val text: String)

data class Hist(val ts: Long, val title: String, val text: String)

data class Prompt(
    val id: String,
    val title: String = "",
    val text: String = "",
    val categoryId: String = "",
    val tags: List<String> = emptyList(),
    val img: String = "",
    val fav: Boolean = false,
    val uses: Int = 0,
    val model: String = "",
    val notes: String = "",
    val rating: Int = 0,
    val locked: Boolean = false,
    val order: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val trashed: Boolean = false,
    val trashedAt: Long = 0,
    val purged: Boolean = false,
    val variants: List<Variant> = emptyList(),
    val history: List<Hist> = emptyList(),
)

data class Category(
    val id: String,
    val name: String = "",
    val color: String = "#5b3df5",
    val parentId: String = "",
    val img: String = "",
    val order: Long = 0,
    val updatedAt: Long = 0,
    val purged: Boolean = false,
)

data class Library(
    val categories: List<Category> = emptyList(),
    val prompts: List<Prompt> = emptyList(),
)

/* ---------- JSON ---------- */

object Json {
    private fun JSONObject.str(k: String): String = if (has(k) && !isNull(k)) optString(k, "") else ""

    private fun JSONArray?.strings(): List<String> {
        val out = ArrayList<String>()
        if (this != null) {
            for (i in 0 until length()) {
                val s = optString(i, "")
                if (s.isNotEmpty()) out.add(s)
            }
        }
        return out
    }

    fun promptToJson(p: Prompt): JSONObject {
        val o = JSONObject()
        o.put("id", p.id)
        if (p.purged) {
            o.put("purged", true)
            o.put("updatedAt", p.updatedAt)
            return o
        }
        o.put("title", p.title)
        o.put("text", p.text)
        o.put("categoryId", p.categoryId)
        o.put("tags", JSONArray(p.tags))
        o.put("img", p.img)
        o.put("fav", p.fav)
        o.put("uses", p.uses)
        o.put("model", p.model)
        o.put("notes", p.notes)
        o.put("rating", p.rating)
        o.put("locked", p.locked)
        o.put("order", p.order)
        o.put("createdAt", p.createdAt)
        o.put("updatedAt", p.updatedAt)
        o.put("trashed", p.trashed)
        o.put("trashedAt", p.trashedAt)
        o.put("purged", false)
        val vs = JSONArray()
        for (v in p.variants) vs.put(JSONObject().put("id", v.id).put("title", v.title).put("text", v.text))
        o.put("variants", vs)
        val hs = JSONArray()
        for (h in p.history) hs.put(JSONObject().put("ts", h.ts).put("title", h.title).put("text", h.text))
        o.put("history", hs)
        return o
    }

    fun promptFromJson(o: JSONObject, index: Int): Prompt? {
        val id = o.str("id")
        if (id.isEmpty()) return null
        if (o.optBoolean("purged", false)) return Prompt(id = id, purged = true, updatedAt = o.optLong("updatedAt", 0L))
        val ts = o.optLong("ts", 0L)
        var upd = o.optLong("updatedAt", 0L)
        if (upd == 0L) upd = if (ts != 0L) ts else 1L
        var created = o.optLong("createdAt", 0L)
        if (created == 0L) created = if (ts != 0L) ts else 1L
        val cat = if (o.has("categoryId")) o.str("categoryId") else o.str("cat")
        val variants = ArrayList<Variant>()
        val va = o.optJSONArray("variants")
        if (va != null) {
            for (i in 0 until va.length()) {
                val v = va.optJSONObject(i) ?: continue
                val vid = v.str("id")
                if (vid.isNotEmpty()) variants.add(Variant(vid, v.str("title"), v.str("text")))
            }
        }
        val hist = ArrayList<Hist>()
        val ha = o.optJSONArray("history")
        if (ha != null) {
            for (i in 0 until ha.length()) {
                val h = ha.optJSONObject(i) ?: continue
                hist.add(Hist(h.optLong("ts", 0L), h.str("title"), h.str("text")))
            }
        }
        return Prompt(
            id = id,
            title = o.str("title"),
            text = o.str("text"),
            categoryId = cat,
            tags = o.optJSONArray("tags").strings(),
            img = o.str("img"),
            fav = o.optBoolean("fav", false),
            uses = o.optInt("uses", 0),
            model = o.str("model"),
            notes = o.str("notes"),
            rating = o.optInt("rating", 0).coerceIn(0, 5),
            locked = o.optBoolean("locked", false),
            order = if (o.has("order")) o.optLong("order", 0L) else index * 10L,
            createdAt = created,
            updatedAt = upd,
            trashed = o.optBoolean("trashed", false),
            trashedAt = o.optLong("trashedAt", 0L),
            purged = false,
            variants = variants,
            history = hist,
        )
    }

    fun categoryToJson(c: Category): JSONObject {
        val o = JSONObject()
        o.put("id", c.id)
        if (c.purged) {
            o.put("purged", true)
            o.put("updatedAt", c.updatedAt)
            return o
        }
        o.put("name", c.name)
        o.put("color", c.color)
        o.put("parentId", c.parentId)
        o.put("img", c.img)
        o.put("order", c.order)
        o.put("updatedAt", c.updatedAt)
        o.put("purged", false)
        return o
    }

    fun categoryFromJson(o: JSONObject, index: Int): Category? {
        val id = o.str("id")
        if (id.isEmpty()) return null
        if (o.optBoolean("purged", false)) return Category(id = id, purged = true, updatedAt = o.optLong("updatedAt", 0L))
        var upd = o.optLong("updatedAt", 0L)
        if (upd == 0L) upd = 1L
        val color = o.str("color")
        return Category(
            id = id,
            name = o.str("name"),
            color = if (color.isEmpty()) "#5b3df5" else color,
            parentId = o.str("parentId"),
            img = o.str("img"),
            order = if (o.has("order")) o.optLong("order", 0L) else index * 10L,
            updatedAt = upd,
            purged = false,
        )
    }

    fun libraryToJson(l: Library): JSONObject {
        val o = JSONObject()
        o.put("format", "promptlib")
        o.put("version", 2)
        o.put("exportedAt", System.currentTimeMillis())
        val cs = JSONArray()
        for (c in l.categories) cs.put(categoryToJson(c))
        o.put("categories", cs)
        val ps = JSONArray()
        for (p in l.prompts) ps.put(promptToJson(p))
        o.put("prompts", ps)
        return o
    }

    fun libraryToString(l: Library): String = libraryToJson(l).toString()

    /** Acepta el formato v2 y el formato antiguo de la versión web (cats / cat). */
    fun libraryFromString(s: String): Library {
        val o = JSONObject(s)
        val cs = o.optJSONArray("categories") ?: o.optJSONArray("cats") ?: JSONArray()
        val ps = o.optJSONArray("prompts") ?: JSONArray()
        val cats = ArrayList<Category>()
        for (i in 0 until cs.length()) {
            val c = cs.optJSONObject(i) ?: continue
            categoryFromJson(c, i)?.let { cats.add(it) }
        }
        val prompts = ArrayList<Prompt>()
        for (i in 0 until ps.length()) {
            val p = ps.optJSONObject(i) ?: continue
            promptFromJson(p, i)?.let { prompts.add(it) }
        }
        return Library(cats, prompts)
    }
}

/* ---------- Combinar (sincronización) ---------- */

object Merge {
    fun merge(a: Library, b: Library): Library = Library(mergeCats(a.categories, b.categories), mergePrompts(a.prompts, b.prompts))

    private fun mergeCats(a: List<Category>, b: List<Category>): List<Category> {
        val m = LinkedHashMap<String, Category>()
        for (x in a) m[x.id] = x
        for (y in b) {
            val x = m[y.id]
            m[y.id] = if (x == null) y else if (y.updatedAt > x.updatedAt) y else x
        }
        return m.values.toList()
    }

    private fun mergePrompts(a: List<Prompt>, b: List<Prompt>): List<Prompt> {
        val m = LinkedHashMap<String, Prompt>()
        for (x in a) m[x.id] = x
        for (y in b) {
            val x = m[y.id]
            if (x == null) {
                m[y.id] = y
            } else {
                val w = if (y.updatedAt > x.updatedAt) y else x
                val u = maxOf(x.uses, y.uses)
                m[y.id] = if (!w.purged && u != w.uses) w.copy(uses = u) else w
            }
        }
        return m.values.toList()
    }

    /** Cuántos elementos distintos hay en `merged` respecto a `base`. */
    fun changes(base: Library, merged: Library): Int {
        var n = 0
        val bp = base.prompts.associateBy { it.id }
        for (m in merged.prompts) {
            val b = bp[m.id]
            if (b == null) { if (!m.purged) n++ } else if (b.updatedAt != m.updatedAt) n++
        }
        val bc = base.categories.associateBy { it.id }
        for (m in merged.categories) {
            val b = bc[m.id]
            if (b == null) { if (!m.purged) n++ } else if (b.updatedAt != m.updatedAt) n++
        }
        return n
    }
}
