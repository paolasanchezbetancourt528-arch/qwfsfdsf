package com.e3.promptlib

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/* ---------- Ajustes de este dispositivo (no se sincronizan) ---------- */

object Settings {
    private var sp: SharedPreferences? = null

    var theme by mutableStateOf("system")
        private set
    var accent by mutableStateOf("#5B3DF5")
        private set
    var cols by mutableIntStateOf(2)
        private set
    var sort by mutableStateOf("recent")
        private set
    var hasPin by mutableStateOf(false)
        private set

    fun init(c: Context) {
        if (sp != null) return
        val s = c.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        sp = s
        theme = s.getString("theme", "system") ?: "system"
        accent = s.getString("accent", "#5B3DF5") ?: "#5B3DF5"
        cols = s.getInt("cols", 2).coerceIn(1, 4)
        sort = s.getString("sort", "recent") ?: "recent"
        hasPin = !s.getString("pinHash", "").isNullOrEmpty()
    }

    fun changeTheme(v: String) { theme = v; sp?.edit()?.putString("theme", v)?.apply() }
    fun changeAccent(v: String) { accent = v; sp?.edit()?.putString("accent", v)?.apply() }
    fun changeCols(v: Int) { cols = v.coerceIn(1, 4); sp?.edit()?.putInt("cols", cols)?.apply() }
    fun changeSort(v: String) { sort = v; sp?.edit()?.putString("sort", v)?.apply() }

    private fun hash(salt: String, pin: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    fun setPin(pin: String) {
        val salt = UUID.randomUUID().toString()
        sp?.edit()?.putString("pinSalt", salt)?.putString("pinHash", hash(salt, pin))?.apply()
        hasPin = true
    }

    fun checkPin(pin: String): Boolean {
        val s = sp?.getString("pinSalt", "") ?: ""
        val h = sp?.getString("pinHash", "") ?: ""
        return h.isNotEmpty() && MessageDigest.isEqual(hash(s, pin).toByteArray(), h.toByteArray())
    }

    fun clearPin() {
        sp?.edit()?.remove("pinSalt")?.remove("pinHash")?.apply()
        hasPin = false
    }

    /** PIN de 6 dígitos que el PC debe escribir para sincronizar. */
    fun syncPin(): String {
        val cur = sp?.getString("syncPin", null)
        if (cur != null) return cur
        val n = (100000 + SecureRandom().nextInt(900000)).toString()
        sp?.edit()?.putString("syncPin", n)?.apply()
        return n
    }
}

/* ---------- Portapapeles y huella ---------- */

object Clip {
    fun copy(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("prompt", text))
    }
}

object Auth {
    fun canBio(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    fun bio(a: FragmentActivity, onOk: () -> Unit) {
        val cb = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onOk()
            }
        }
        val prompt = BiometricPrompt(a, ContextCompat.getMainExecutor(a), cb)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Prompts privados")
            .setSubtitle("Confirma que eres tú")
            .setNegativeButtonText("Usar PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }
}

/* ---------- Almacén de la biblioteca ---------- */

object Repo {
    private var ctx: Context? = null
    private val _lib = MutableStateFlow(Library())
    val lib: StateFlow<Library> = _lib.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private val lock = Any()
    @Volatile private var dirty = false
    private var lastBackup = 0L

    fun uid(): String = java.lang.Long.toString(System.currentTimeMillis(), 36) + UUID.randomUUID().toString().take(6)
    fun now(): Long = System.currentTimeMillis()

    fun init(c: Context) {
        if (ctx != null) return
        ctx = c.applicationContext
        Settings.init(c)
        val f = File(c.applicationContext.filesDir, "library.json")
        if (f.exists()) {
            try {
                _lib.value = Json.libraryFromString(f.readText())
            } catch (e: Exception) {
                try { f.copyTo(File(c.applicationContext.filesDir, "library-corrupta-" + System.currentTimeMillis() + ".json"), true) } catch (_: Exception) {}
            }
        }
        purgeOldTrash()
    }

    /* --- guardado --- */
    fun update(f: (Library) -> Library) {
        _lib.update(f)
        dirty = true
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(350)
            writeNow()
        }
    }

    fun flush() {
        if (dirty) {
            saveJob?.cancel()
            writeNow()
        }
    }

    private fun writeNow() {
        val c = ctx ?: return
        synchronized(lock) {
            try {
                val text = Json.libraryToString(_lib.value)
                val f = File(c.filesDir, "library.json")
                val tmp = File(c.filesDir, "library.json.tmp")
                tmp.writeText(text)
                tmp.renameTo(f)
                dirty = false
                autoBackup(c, text)
            } catch (_: Exception) {
            }
        }
        try { PromptWidget.refresh(c) } catch (_: Exception) {}
    }

    /* --- copias de seguridad --- */
    private fun backupsDir(c: Context): File = File(c.filesDir, "backups").also { it.mkdirs() }

    private fun autoBackup(c: Context, text: String) {
        if (System.currentTimeMillis() - lastBackup < 3600_000L) return
        if (_lib.value.prompts.isEmpty()) return
        lastBackup = System.currentTimeMillis()
        writeBackup(c, text, "auto")
    }

    private fun writeBackup(c: Context, text: String, tag: String) {
        val name = "lib-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + "-" + tag + ".json"
        File(backupsDir(c), name).writeText(text)
        val all = backupsDir(c).listFiles()?.sortedBy { it.name } ?: emptyList()
        for (f in all.dropLast(15)) f.delete()
    }

    fun backupNow(tag: String) {
        val c = ctx ?: return
        try { writeBackup(c, Json.libraryToString(_lib.value), tag) } catch (_: Exception) {}
    }

    fun backups(): List<File> {
        val c = ctx ?: return emptyList()
        return (backupsDir(c).listFiles()?.toList() ?: emptyList()).sortedByDescending { it.name }
    }

    fun restoreBackup(f: File): Boolean = try {
        val l = Json.libraryFromString(f.readText())
        backupNow("antes-de-restaurar")
        update { l }
        true
    } catch (e: Exception) {
        false
    }

    /* --- operaciones --- */
    fun replace(l: Library) = update { l }

    fun importMerge(incoming: Library): Int {
        backupNow("antes-de-importar")
        val before = _lib.value
        val merged = Merge.merge(before, incoming)
        update { merged }
        return Merge.changes(before, merged)
    }

    fun upsert(p: Prompt) = update { l ->
        if (l.prompts.any { it.id == p.id }) l.copy(prompts = l.prompts.map { if (it.id == p.id) p else it })
        else l.copy(prompts = l.prompts + p)
    }

    fun nextOrder(): Long = (_lib.value.prompts.filter { !it.purged }.maxOfOrNull { it.order } ?: 0L) + 10L

    fun edit(ids: Collection<String>, f: (Prompt) -> Prompt) = update { l ->
        l.copy(prompts = l.prompts.map { if (ids.contains(it.id) && !it.purged) f(it).copy(updatedAt = now()) else it })
    }

    fun incUses(id: String) = update { l ->
        l.copy(prompts = l.prompts.map { if (it.id == id) it.copy(uses = it.uses + 1) else it }) // no cambia updatedAt
    }

    fun trash(ids: Collection<String>) = edit(ids) { it.copy(trashed = true, trashedAt = now()) }
    fun restore(ids: Collection<String>) = edit(ids) { it.copy(trashed = false, trashedAt = 0L) }

    fun purge(ids: Collection<String>) = update { l ->
        l.copy(prompts = l.prompts.map { if (ids.contains(it.id)) Prompt(id = it.id, purged = true, updatedAt = now()) else it })
    }

    fun emptyTrash() {
        purge(_lib.value.prompts.filter { !it.purged && it.trashed }.map { it.id })
    }

    fun purgeOldTrash() {
        val lim = now() - 30L * 86_400_000L
        val old = _lib.value.prompts.filter { !it.purged && it.trashed && it.trashedAt in 1 until lim }.map { it.id }
        if (old.isNotEmpty()) purge(old)
    }

    fun duplicate(p: Prompt) {
        val t = now()
        upsert(p.copy(
            id = uid(), title = p.title + " (copia)", uses = 0, fav = false, createdAt = t, updatedAt = t,
            history = emptyList(), order = nextOrder(), variants = p.variants.map { it.copy(id = uid()) },
        ))
    }

    fun saveCategory(c: Category) = update { l ->
        if (l.categories.any { it.id == c.id }) l.copy(categories = l.categories.map { if (it.id == c.id) c else it })
        else l.copy(categories = l.categories + c)
    }

    fun deleteCategory(id: String) = update { l ->
        val parent = l.categories.firstOrNull { it.id == id }?.parentId ?: ""
        val t = now()
        l.copy(
            prompts = l.prompts.map { if (!it.purged && it.categoryId == id) it.copy(categoryId = parent, updatedAt = t) else it },
            categories = l.categories.map {
                when {
                    it.id == id -> Category(id = id, purged = true, updatedAt = t)
                    !it.purged && it.parentId == id -> it.copy(parentId = parent, updatedAt = t)
                    else -> it
                }
            },
        )
    }

    /** Intercambia el orden manual de dos prompts vecinos. */
    fun swapOrder(a: String, b: String) = update { l ->
        val pa = l.prompts.firstOrNull { it.id == a }
        val pb = l.prompts.firstOrNull { it.id == b }
        if (pa == null || pb == null) l else {
            val t = now()
            val oa = pa.order
            var ob = pb.order
            if (oa == ob) ob += 1
            l.copy(prompts = l.prompts.map {
                when (it.id) {
                    a -> it.copy(order = ob, updatedAt = t)
                    b -> it.copy(order = oa, updatedAt = t)
                    else -> it
                }
            })
        }
    }
}
