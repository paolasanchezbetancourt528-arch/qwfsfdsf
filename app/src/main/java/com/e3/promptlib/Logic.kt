package com.e3.promptlib

enum class LibView { ALL, FAV, PRIVATE }

data class CatNode(val cat: Category, val depth: Int)

object Vars {
    private val RE = Regex("""\{\{\s*([^{}=]+?)\s*(?:=\s*([^{}]*?)\s*)?\}\}""")

    /** Variables de un texto en orden de aparición, con su valor por defecto (o vacío). */
    fun of(text: String): LinkedHashMap<String, String> {
        val m = LinkedHashMap<String, String>()
        for (x in RE.findAll(text)) {
            val k = x.groupValues[1]
            if (!m.containsKey(k)) m[k] = x.groupValues[2]
        }
        return m
    }

    fun fill(text: String, values: Map<String, String>): String =
        RE.replace(text) { m ->
            val k = m.groupValues[1]
            val d = m.groupValues[2]
            val v = values[k] ?: ""
            if (v.isNotEmpty()) v else if (d.isNotEmpty()) d else m.value
        }
}

object Logic {
    fun liveCats(l: Library): List<Category> =
        l.categories.filter { !it.purged }.sortedWith(compareBy<Category>({ it.order }, { it.name }))

    fun tree(l: Library): List<CatNode> {
        val cs = liveCats(l)
        val ids = cs.map { it.id }.toSet()
        val out = ArrayList<CatNode>()
        val seen = HashSet<String>()
        fun walk(pid: String, d: Int) {
            for (c in cs) {
                if (c.parentId == pid && seen.add(c.id)) {
                    out.add(CatNode(c, d))
                    walk(c.id, d + 1)
                }
            }
        }
        walk("", 0)
        for (c in cs) {
            if (!seen.contains(c.id) && (c.parentId.isEmpty() || !ids.contains(c.parentId))) {
                seen.add(c.id)
                out.add(CatNode(c, 0))
                walk(c.id, 1)
            }
        }
        return out
    }

    fun descendants(l: Library, id: String): Set<String> {
        val cs = liveCats(l)
        val out = LinkedHashSet<String>()
        val q = ArrayDeque<String>()
        q.add(id)
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            for (c in cs) if (c.parentId == cur && out.add(c.id)) q.add(c.id)
        }
        return out
    }

    fun cat(l: Library, id: String): Category? =
        if (id.isEmpty()) null else l.categories.firstOrNull { it.id == id && !it.purged }

    fun path(l: Library, id: String): String {
        val parts = ArrayList<String>()
        var c = cat(l, id)
        var g = 0
        while (c != null && g++ < 20) {
            parts.add(0, c.name)
            c = cat(l, c.parentId)
        }
        return parts.joinToString(" / ")
    }

    fun visible(l: Library, view: LibView, catId: String, q: String, sort: String): List<Prompt> {
        var s = l.prompts.filter { !it.purged && !it.trashed }
        s = if (view == LibView.PRIVATE) s.filter { it.locked } else s.filter { !it.locked }
        if (view == LibView.FAV) s = s.filter { it.fav }
        if (catId.isNotEmpty()) {
            val ids = descendants(l, catId) + catId
            s = s.filter { ids.contains(it.categoryId) }
        }
        val toks = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (toks.isNotEmpty()) {
            s = s.filter { p ->
                val hay = (p.title + " " + p.text + " " + p.tags.joinToString(" ") + " " + p.model + " " + p.notes + " " +
                    p.variants.joinToString(" ") { it.title + " " + it.text }).lowercase()
                toks.all { hay.contains(it) }
            }
        }
        if (sort == "manual") {
            return s.sortedWith(compareBy<Prompt>({ it.order }, { it.createdAt }))
        }
        val base: Comparator<Prompt> = when (sort) {
            "az" -> compareBy<Prompt> { it.title.lowercase() }
            "uses" -> compareByDescending<Prompt> { it.uses }
            "rating" -> compareByDescending<Prompt> { it.rating }.thenByDescending { it.createdAt }
            "edited" -> compareByDescending<Prompt> { it.updatedAt }
            else -> compareByDescending<Prompt> { it.createdAt }
        }
        return s.sortedWith(compareByDescending<Prompt> { it.fav }.then(base))
    }

    fun tokens(text: String): Int = (text.length + 3) / 4
}
