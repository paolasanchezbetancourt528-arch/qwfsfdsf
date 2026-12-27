package com.e3.promptlib

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data class Editor(val id: String?, val preset: Prompt?) : Screen
    data class CatEdit(val id: String?, val parent: String) : Screen
    data object Private : Screen
    data object Trash : Screen
    data object Sync : Screen
}

sealed interface Dlg {
    data class Fill(val promptId: String, val text: String) : Dlg
    data class VariantEdit(val promptId: String, val variantId: String?) : Dlg
    data class History(val promptId: String) : Dlg
    data class Move(val ids: List<String>) : Dlg
    data class Tag(val ids: List<String>) : Dlg
    data class Confirm(val title: String, val msg: String, val ok: String, val danger: Boolean, val onOk: () -> Unit) : Dlg
    data class PinCreate(val onOk: (String) -> Unit) : Dlg
    data class PinEnter(val onOk: () -> Unit) : Dlg
    data class PinVerify(val onOk: () -> Unit) : Dlg
}

class CropReq(val bmp: Bitmap, val aspect: Float, val outW: Int, val cb: (String?) -> Unit)
private class PickReq(val aspect: Float, val outW: Int, val cb: (String?) -> Unit)

/** Acciones de interfaz compartidas por todas las pantallas. */
class Ui(
    val activity: MainActivity,
    val open: (Screen?) -> Unit,
    val dialog: (Dlg?) -> Unit,
    val pick: (Float, Int, (String?) -> Unit) -> Unit,
) {
    val ctx: Context get() = activity

    fun toast(msg: String) = Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()

    /** Copia un texto; si tiene {{variables}} abre antes el diálogo para rellenarlas. */
    fun copy(p: Prompt, text: String) {
        if (Vars.of(text).isNotEmpty()) {
            dialog(Dlg.Fill(p.id, text))
        } else {
            Clip.copy(activity, text)
            Repo.incUses(p.id)
            toast("Copiado")
        }
    }

    /** Pide el PIN (o lo crea la primera vez) y ejecuta onOk al acertar. */
    fun requirePin(onOk: () -> Unit) {
        if (!Settings.hasPin) {
            dialog(Dlg.PinCreate { pin -> Settings.setPin(pin); toast("PIN creado"); onOk() })
        } else {
            dialog(Dlg.PinEnter(onOk))
        }
    }
}

@Composable
fun App(act: MainActivity) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var catFilter by rememberSaveable { mutableStateOf("") }
    var sub by remember { mutableStateOf<Screen?>(null) }
    var dlg by remember { mutableStateOf<Dlg?>(null) }
    var crop by remember { mutableStateOf<CropReq?>(null) }
    var pickReq by remember { mutableStateOf<PickReq?>(null) }

    val onPicked: (android.net.Uri?) -> Unit = { uri ->
        val req = pickReq
        pickReq = null
        if (uri != null && req != null) {
            scope.launch {
                val bmp = try { withContext(Dispatchers.IO) { Img.load(ctx, uri) } } catch (e: Throwable) { null }
                if (bmp != null) crop = CropReq(bmp, req.aspect, req.outW, req.cb)
                else Toast.makeText(ctx, "No se pudo abrir la foto", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val pickerGet = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), onPicked)
    val pickerDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), onPicked)
    val pickerGallery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        onPicked(if (r.resultCode == android.app.Activity.RESULT_OK) r.data?.data else null)
    }

    val ui = remember {
        Ui(
            activity = act,
            open = { sub = it },
            dialog = { dlg = it },
            pick = { aspect, outW, cb ->
                pickReq = PickReq(aspect, outW, cb)
                // Se prueban tres formas de abrir la galería, de la más a la menos habitual
                val tries = listOf<() -> Unit>(
                    { pickerGet.launch("image/*") },
                    { pickerDoc.launch(arrayOf("image/*")) },
                    {
                        pickerGallery.launch(
                            android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                        )
                    },
                )
                var lastErr: Throwable? = null
                var ok = false
                for (t in tries) {
                    try { t(); ok = true; break } catch (e: Throwable) { lastErr = e }
                }
                if (!ok) {
                    pickReq = null
                    Toast.makeText(act, "No se pudo abrir la galería: " + (lastErr?.javaClass?.simpleName ?: "") + " " + (lastErr?.message ?: "").take(120), Toast.LENGTH_LONG).show()
                }
            },
        )
    }

    // Entradas desde fuera: compartir texto hacia la app y toque en el widget
    val launch = act.launch.value
    LaunchedEffect(launch) {
        when (launch) {
            is Launch.Share -> {
                val title = launch.subject.ifBlank { launch.text.trim().lines().first().take(50) }
                sub = Screen.Editor(null, Prompt(id = "", title = title, text = launch.text))
                act.launch.value = null
            }
            is Launch.Fill -> {
                val p = Repo.lib.value.prompts.firstOrNull { it.id == launch.id && !it.purged }
                if (p != null) dlg = Dlg.Fill(p.id, p.text)
                act.launch.value = null
            }
            null -> {}
        }
    }

    BackHandler(enabled = crop != null || sub != null || tab != 0) {
        if (crop != null) { crop?.cb?.invoke(null); crop = null }
        else if (sub != null) sub = null
        else tab = 0
    }

    Scaffold(
        bottomBar = {
            if (sub == null && crop == null) {
                NavigationBar {
                    NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Filled.Home, null) }, label = { Text("Biblioteca") })
                    NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Filled.Star, null) }, label = { Text("Favoritos") })
                    NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Filled.Category, null) }, label = { Text("Categorías") })
                    NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Ajustes") })
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            val s = sub
            when {
                s is Screen.Editor -> EditorScreen(ui, s.id, s.preset, onClose = { sub = null })
                s is Screen.CatEdit -> CategoryEditScreen(ui, s.id, s.parent, onClose = { sub = null })
                s is Screen.Private -> LibraryScreen(ui, LibView.PRIVATE, "", {}, onBack = { sub = null })
                s is Screen.Trash -> TrashScreen(ui, onBack = { sub = null })
                s is Screen.Sync -> SyncScreen(ui, onBack = { sub = null })
                tab == 0 -> LibraryScreen(ui, LibView.ALL, catFilter, { catFilter = it }, onBack = null)
                tab == 1 -> LibraryScreen(ui, LibView.FAV, "", {}, onBack = null)
                tab == 2 -> CategoriesScreen(ui, onOpenCat = { catFilter = it; tab = 0 })
                else -> PrefsScreen(ui)
            }
            val c = crop
            if (c != null) {
                CropScreen(c.bmp, c.aspect, c.outW, onDone = { r -> crop = null; c.cb(r) })
            }
        }
    }

    DialogHost(ui, dlg, onDismiss = { dlg = null }) { next -> dlg = next }

    var crashText by remember { mutableStateOf(CrashLog.take(ctx)) }
    val ct = crashText
    if (ct != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { crashText = null },
            title = { Text("La app se cerró la última vez") },
            text = {
                Text(
                    ct.take(1500),
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { Clip.copy(ctx, ct); Toast.makeText(ctx, "Error copiado", Toast.LENGTH_SHORT).show(); crashText = null }) { Text("Copiar error") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { crashText = null }) { Text("Cerrar") } },
        )
    }
}

/** Guarda el motivo de un cierre inesperado para mostrarlo al volver a abrir la app. */
object CrashLog {
    private fun file(c: Context) = java.io.File(c.filesDir, "crash.txt")

    fun install(c: Context) {
        val app = c.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { file(app).writeText(android.util.Log.getStackTraceString(e)) } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
    }

    fun take(c: Context): String? {
        val f = file(c)
        if (!f.exists()) return null
        val s = try { f.readText() } catch (_: Throwable) { null }
        f.delete()
        return s
    }
}
