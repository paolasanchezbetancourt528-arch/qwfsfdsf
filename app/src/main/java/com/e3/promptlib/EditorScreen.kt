@file:OptIn(ExperimentalMaterial3Api::class)

package com.e3.promptlib

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private fun <T> List<T>.swap(i: Int, j: Int): List<T> {
    val l = toMutableList()
    val x = l[i]
    l[i] = l[j]
    l[j] = x
    return l
}

@Composable
fun EditorScreen(ui: Ui, id: String?, preset: Prompt?, onClose: () -> Unit) {
    val existing = remember(id) { if (id != null) Repo.lib.value.prompts.firstOrNull { it.id == id } else null }
    val base = existing ?: preset ?: Prompt(id = "")
    val lib by Repo.lib.collectAsState()

    var title by remember { mutableStateOf(base.title) }
    var text by remember { mutableStateOf(base.text) }
    var categoryId by remember { mutableStateOf(base.categoryId) }
    var tags by remember { mutableStateOf(base.tags.joinToString(", ")) }
    var model by remember { mutableStateOf(base.model) }
    var notes by remember { mutableStateOf(base.notes) }
    var rating by remember { mutableIntStateOf(base.rating) }
    var locked by remember { mutableStateOf(base.locked) }
    var img by remember { mutableStateOf(base.img) }
    var variants by remember { mutableStateOf(base.variants) }
    var catMenu by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }

    val dirty = title != base.title || text != base.text || categoryId != base.categoryId || model != base.model ||
        notes != base.notes || rating != base.rating || locked != base.locked || img != base.img ||
        variants != base.variants || tags != base.tags.joinToString(", ")

    fun close() { if (dirty) askDiscard = true else onClose() }
    BackHandler { close() }

    fun save() {
        var t = title.trim()
        if (t.isEmpty() && text.isBlank()) { ui.toast("Escribe un título o un prompt"); return }
        if (t.isEmpty()) t = text.trim().lines().first().take(50)
        val vs = variants.filter { it.title.isNotBlank() || it.text.isNotBlank() }
        val tg = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val now = Repo.now()
        if (existing != null) {
            val hist = if (existing.title != t || existing.text != text)
                (listOf(Hist(now, existing.title, existing.text)) + existing.history).take(20) else existing.history
            Repo.upsert(existing.copy(
                title = t, text = text, categoryId = categoryId, tags = tg, model = model.trim(), notes = notes,
                rating = rating, locked = locked, img = img, variants = vs, history = hist, updatedAt = now,
            ))
        } else {
            Repo.upsert(Prompt(
                id = Repo.uid(), title = t, text = text, categoryId = categoryId, tags = tg, model = model.trim(),
                notes = notes, rating = rating, locked = locked, img = img, variants = vs,
                order = Repo.nextOrder(), createdAt = now, updatedAt = now,
            ))
        }
        ui.toast("Guardado")
        onClose()
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (existing != null) "Editar prompt" else "Nuevo prompt") },
            navigationIcon = { IconButton(onClick = { close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            actions = { Button(onClick = { save() }, modifier = Modifier.padding(end = 8.dp)) { Text("Guardar") } },
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        Column(
            Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Box {
                OutlinedButton(onClick = { catMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Folder, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(Logic.path(lib, categoryId).ifEmpty { "Sin categoría" }, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ExpandMore, null)
                }
                DropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }) {
                    DropdownMenuItem(text = { Text("Sin categoría") }, onClick = { categoryId = ""; catMenu = false })
                    for (n in Logic.tree(lib)) {
                        DropdownMenuItem(
                            text = { Text("\u2003".repeat(n.depth) + n.cat.name) },
                            leadingIcon = { CatDot(n.cat, 20.dp) },
                            onClick = { categoryId = n.cat.id; catMenu = false },
                        )
                    }
                }
            }

            OutlinedTextField(
                value = text, onValueChange = { text = it }, label = { Text("Prompt principal") }, minLines = 6,
                supportingText = { Text("${text.length} caracteres · ≈ ${Logic.tokens(text)} tokens · usa {{variable}} o {{variable=valor}}") },
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Variantes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            variants.forEachIndexed { i, v ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = v.title, onValueChange = { nv -> variants = variants.map { if (it.id == v.id) it.copy(title = nv) else it } },
                                label = { Text("Nombre de la variante") }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                            if (i > 0) IconButton(onClick = { variants = variants.swap(i, i - 1) }) { Icon(Icons.Filled.KeyboardArrowUp, "Subir") }
                            if (i < variants.size - 1) IconButton(onClick = { variants = variants.swap(i, i + 1) }) { Icon(Icons.Filled.KeyboardArrowDown, "Bajar") }
                            IconButton(onClick = { variants = variants.filter { it.id != v.id } }) { Icon(Icons.Filled.Delete, "Quitar variante") }
                        }
                        OutlinedTextField(
                            value = v.text, onValueChange = { nv -> variants = variants.map { if (it.id == v.id) it.copy(text = nv) else it } },
                            label = { Text("Texto de la variante") }, minLines = 3, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            OutlinedButton(onClick = { variants = variants + Variant(Repo.uid(), "", text) }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Añadir variante")
            }

            OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Modelo o herramienta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = tags, onValueChange = { tags = it }, label = { Text("Etiquetas, separadas por comas") }, singleLine = true,
                keyboardOptions = KeyboardOptions.Default, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notas o ejemplo del resultado") }, minLines = 2, modifier = Modifier.fillMaxWidth())

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Valoración", modifier = Modifier.padding(end = 8.dp))
                for (n in 1..5) {
                    IconButton(onClick = { rating = if (rating == n) 0 else n }) {
                        Icon(
                            if (n <= rating) Icons.Filled.Star else Icons.Filled.StarBorder, "$n estrellas",
                            tint = if (n <= rating) Color(0xFFE8A200) else MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, null, Modifier.padding(end = 10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Privado")
                    Text("Se oculta tras tu PIN o huella", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = locked, onCheckedChange = { want ->
                    if (want && !Settings.hasPin) {
                        ui.requirePin { locked = true }
                    } else {
                        locked = want
                    }
                })
            }

            Text("Foto", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val bmp = rememberImage(img)
                Box(Modifier.width(112.dp).aspectRatio(1.6f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                FilledTonalButton(onClick = { ui.pick(1.6f, 800) { r -> if (r != null) img = r } }) {
                    Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Elegir")
                }
                if (img.isNotEmpty()) TextButton(onClick = { img = "" }) { Text("Quitar") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("¿Descartar los cambios?") },
            text = { Text("Has modificado este prompt y aún no lo has guardado.") },
            confirmButton = { TextButton(onClick = { askDiscard = false; onClose() }) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Seguir editando") } },
        )
    }
}

/** Encuadre de fotos: arrastra para mover y pellizca (o usa la barra) para acercar. */
@Composable
fun CropScreen(bmp: Bitmap, aspect: Float, outW: Int, onDone: (String?) -> Unit) {
    var k by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var vw by remember { mutableIntStateOf(0) }

    fun clampOffsets() {
        if (vw <= 0) return
        val w = vw.toFloat()
        val h = w / aspect
        val s0 = maxOf(w / bmp.width, h / bmp.height)
        val mx = maxOf(0f, (bmp.width * s0 * k - w) / 2f)
        val my = maxOf(0f, (bmp.height * s0 * k - h) / 2f)
        ox = ox.coerceIn(-mx, mx)
        oy = oy.coerceIn(-my, my)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("Encuadra la foto") },
                navigationIcon = { IconButton(onClick = { onDone(null) }) { Icon(Icons.Filled.Close, "Cancelar") } },
                actions = {
                    Button(onClick = {
                        val r = if (vw > 0) outW.toFloat() / vw else 1f
                        val outH = (outW / aspect).toInt()
                        onDone(Img.renderCrop(bmp, outW, outH, k, ox * r, oy * r))
                    }, modifier = Modifier.padding(end = 8.dp)) { Text("Usar foto") }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier.fillMaxWidth().aspectRatio(aspect).onSizeChanged { vw = it.width }.background(Color.Black).clipToBounds()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            k = (k * zoom).coerceIn(1f, 6f)
                            ox += pan.x
                            oy += pan.y
                            clampOffsets()
                        }
                    },
            ) {
                val paint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG) }
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas { c ->
                        val m = Img.cropMatrix(bmp.width, bmp.height, size.width, size.height, k, ox, oy)
                        c.nativeCanvas.drawBitmap(bmp, m, paint)
                    }
                }
            }
            Column(Modifier.padding(16.dp)) {
                Text("Zoom", style = MaterialTheme.typography.labelMedium)
                Slider(value = k, onValueChange = { k = it; clampOffsets() }, valueRange = 1f..6f)
                Text("Arrastra la foto para moverla y pellizca para acercar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
