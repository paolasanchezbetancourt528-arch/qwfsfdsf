@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.e3.promptlib

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Pellizco con dos dedos para cambiar el número de columnas (sin impedir el desplazamiento). */
fun Modifier.pinchColumns(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var acc = 1f
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.size >= 2) {
                acc *= ev.calculateZoom()
                if (acc > 1.3f) { onStep(-1); acc = 1f } else if (acc < 0.77f) { onStep(1); acc = 1f }
            }
        } while (ev.changes.any { it.pressed })
    }
}

@Composable
fun CatDot(c: Category, size: Dp) {
    val bmp = rememberImage(c.img)
    Box(Modifier.size(size).clip(CircleShape).background(parseHex(c.color)), contentAlignment = Alignment.Center) {
        if (bmp != null) {
            Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(c.name.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun LibraryScreen(ui: Ui, view: LibView, cat: String, setCat: (String) -> Unit, onBack: (() -> Unit)?) {
    val lib by Repo.lib.collectAsState()
    var q by rememberSaveable { mutableStateOf("") }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var open by remember { mutableStateOf(setOf<String>()) }
    val cols = Settings.cols
    val sort = Settings.sort
    val shown = remember(lib, view, cat, q, sort) { Logic.visible(lib, view, cat, q, sort) }
    val selMode = sel.isNotEmpty()

    BackHandler(enabled = selMode) { sel = emptySet() }

    // Los privados se cierran al salir de la app
    if (view == LibView.PRIVATE && onBack != null) {
        DisposableEffect(Unit) {
            val obs = object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) { onBack() }
            }
            ui.activity.lifecycle.addObserver(obs)
            onDispose { ui.activity.lifecycle.removeObserver(obs) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selMode) {
                SelectionBar(ui, lib, sel, onClear = { sel = emptySet() })
            } else {
                LibraryTopBar(ui, view, q, { q = it }, onBack)
            }
            if (view != LibView.PRIVATE) CategoryChips(lib, cat, setCat)
            if (shown.isEmpty()) {
                EmptyState(
                    if (q.isNotEmpty()) "Ningún prompt coincide con la búsqueda."
                    else if (view == LibView.FAV) "Marca prompts con la estrella y aparecerán aquí."
                    else if (view == LibView.PRIVATE) "No tienes prompts privados. Marca uno como privado al editarlo."
                    else "Aún no hay prompts aquí. Toca «Nuevo prompt» para crear el primero.",
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    modifier = Modifier.fillMaxSize().pinchColumns { d -> Settings.changeCols(Settings.cols + d) },
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(shown, key = { it.id }) { p ->
                        val idx = shown.indexOf(p)
                        PromptCard(
                            ui = ui, lib = lib, p = p, cols = cols,
                            selected = sel.contains(p.id), selMode = selMode,
                            expanded = open.contains(p.id),
                            prevId = if (sort == "manual") shown.getOrNull(idx - 1)?.id else null,
                            nextId = if (sort == "manual") shown.getOrNull(idx + 1)?.id else null,
                            onSel = { sel = if (sel.contains(p.id)) sel - p.id else sel + p.id },
                            onOpen = { open = if (open.contains(p.id)) open - p.id else open + p.id },
                        )
                    }
                }
            }
        }
        if (!selMode) {
            ExtendedFloatingActionButton(
                onClick = { ui.open(Screen.Editor(null, Prompt(id = "", categoryId = cat, locked = view == LibView.PRIVATE))) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Nuevo prompt") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }
}

@Composable
private fun EmptyState(msg: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(msg, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LibraryTopBar(ui: Ui, view: LibView, q: String, onQ: (String) -> Unit, onBack: (() -> Unit)?) {
    var sortMenu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") }
        }
        OutlinedTextField(
            value = q, onValueChange = onQ, modifier = Modifier.weight(1f), singleLine = true,
            shape = RoundedCornerShape(28.dp),
            placeholder = { Text(if (view == LibView.PRIVATE) "Buscar en privados" else "Buscar prompts") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { onQ("") }) { Icon(Icons.Filled.Close, "Borrar") } },
        )
        IconButton(onClick = { Settings.changeCols(if (Settings.cols == 1) 2 else 1) }) {
            Icon(if (Settings.cols == 1) Icons.Filled.GridView else Icons.AutoMirrored.Filled.ViewList, "Cambiar vista")
        }
        Box {
            IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Ordenar") }
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                val opts = listOf(
                    "recent" to "Más recientes", "edited" to "Editados", "uses" to "Más copiados",
                    "rating" to "Mejor valorados", "az" to "A–Z", "manual" to "Orden manual",
                )
                for ((k, label) in opts) {
                    DropdownMenuItem(
                        text = { Text(label) },
                        leadingIcon = { if (Settings.sort == k) Icon(Icons.Filled.Check, null) },
                        onClick = { Settings.changeSort(k); sortMenu = false },
                    )
                }
            }
        }
        if (view == LibView.ALL) {
            IconButton(onClick = { ui.requirePin { ui.open(Screen.Private) } }) { Icon(Icons.Filled.Lock, "Privados") }
        }
    }
}

@Composable
private fun CategoryChips(lib: Library, cat: String, setCat: (String) -> Unit) {
    val cats = Logic.liveCats(lib)
    if (cats.isEmpty()) return
    val chain = ArrayList<Category>()
    var c = Logic.cat(lib, cat)
    var g = 0
    while (c != null && g++ < 20) {
        chain.add(0, c)
        c = Logic.cat(lib, c.parentId)
    }
    val children = cats.filter { it.parentId == cat }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { FilterChip(selected = cat.isEmpty(), onClick = { setCat("") }, label = { Text("Todos") }) }
        items(chain) { x ->
            FilterChip(selected = x.id == cat, onClick = { setCat(x.id) }, label = { Text(x.name) }, leadingIcon = { CatDot(x, 20.dp) })
        }
        items(children) { x ->
            FilterChip(selected = false, onClick = { setCat(x.id) }, label = { Text(x.name) }, leadingIcon = { CatDot(x, 20.dp) })
        }
    }
}

@Composable
private fun SelectionBar(ui: Ui, lib: Library, ids: Set<String>, onClear: () -> Unit) {
    TopAppBar(
        title = { Text(if (ids.size == 1) "1 seleccionado" else "${ids.size} seleccionados") },
        navigationIcon = { IconButton(onClick = onClear) { Icon(Icons.Filled.Close, "Cancelar selección") } },
        actions = {
            IconButton(onClick = { ui.dialog(Dlg.Move(ids.toList())); onClear() }) { Icon(Icons.Filled.Folder, "Mover") }
            IconButton(onClick = { ui.dialog(Dlg.Tag(ids.toList())); onClear() }) { Icon(Icons.AutoMirrored.Filled.Label, "Etiquetar") }
            IconButton(onClick = {
                val all = ids.all { id -> lib.prompts.firstOrNull { it.id == id }?.fav == true }
                Repo.edit(ids) { it.copy(fav = !all) }
                onClear()
            }) { Icon(Icons.Filled.Star, "Favorito") }
            if (ids.size > 1) {
                IconButton(onClick = {
                    val ps = ids.mapNotNull { id -> lib.prompts.firstOrNull { it.id == id } }
                    val title = ("Combinado: " + ps.joinToString(" + ") { it.title }).take(70)
                    ui.open(Screen.Editor(null, Prompt(id = "", title = title, text = ps.joinToString("\n\n") { it.text }, categoryId = ps.first().categoryId)))
                    onClear()
                }) { Icon(Icons.Filled.Layers, "Combinar") }
            }
            IconButton(onClick = { Repo.trash(ids); ui.toast("Movido a la papelera"); onClear() }) { Icon(Icons.Filled.Delete, "A la papelera") }
        },
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    )
}

@Composable
private fun Cover(data: String, accent: Color, modifier: Modifier) {
    val bmp = rememberImage(data)
    Box(modifier) {
        if (bmp != null) {
            Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.3f)))))
        }
    }
}

@Composable
private fun PromptCard(
    ui: Ui, lib: Library, p: Prompt, cols: Int, selected: Boolean, selMode: Boolean, expanded: Boolean,
    prevId: String?, nextId: String?, onSel: () -> Unit, onOpen: () -> Unit,
) {
    val cat = Logic.cat(lib, p.categoryId)
    val coverData = if (p.img.isNotEmpty()) p.img else (cat?.img ?: "")
    val accent = if (cat != null) parseHex(cat.color) else MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(18.dp)
    val primary = MaterialTheme.colorScheme.primary
    var menu by remember { mutableStateOf(false) }

    val coverBox: @Composable (Modifier) -> Unit = { mod ->
        Box(mod) {
            Cover(coverData, accent, Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(34.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable { Repo.edit(listOf(p.id)) { it.copy(fav = !it.fav) } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (p.fav) Icons.Filled.Star else Icons.Filled.StarBorder, "Favorito",
                    tint = if (p.fav) Color(0xFFFFC107) else Color.White, modifier = Modifier.size(20.dp),
                )
            }
            if (selMode || selected) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).size(26.dp).clip(CircleShape)
                        .background(if (selected) primary else Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    val details: @Composable ColumnScope.() -> Unit = {
        Text(p.title.ifBlank { "Sin título" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = if (expanded) 5 else 2, overflow = TextOverflow.Ellipsis)
        val meta = buildString {
            append(if (cat != null) Logic.path(lib, cat.id) else "Sin categoría")
            append(" · ")
            append(p.uses)
            append(if (p.uses == 1) " copia" else " copias")
            if (p.model.isNotBlank()) append(" · " + p.model)
        }
        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (p.rating > 0) Text("★".repeat(p.rating), color = Color(0xFFE8A200), style = MaterialTheme.typography.labelMedium)
        Text(
            p.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else if (cols >= 3) 2 else 3, overflow = TextOverflow.Ellipsis,
        )
        if (p.tags.isNotEmpty()) {
            Text(p.tags.joinToString("  ") { "#$it" }, style = MaterialTheme.typography.labelSmall, color = primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (cols >= 3) {
                FilledTonalIconButton(onClick = { ui.copy(p, p.text) }) { Icon(Icons.Filled.ContentCopy, "Copiar") }
            } else {
                FilledTonalButton(onClick = { ui.copy(p, p.text) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copiar")
                }
            }
            Spacer(Modifier.weight(1f))
            if (cols >= 3) {
                IconButton(onClick = onOpen) { Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, "Variantes") }
            } else {
                TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(if (p.variants.isEmpty()) "Variantes" else "Variantes (${p.variants.size})")
                    Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Editar") }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { menu = false; ui.open(Screen.Editor(p.id, null)) })
                    DropdownMenuItem(text = { Text("Duplicar") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) }, onClick = { menu = false; Repo.duplicate(p); ui.toast("Duplicado") })
                    DropdownMenuItem(text = { Text("Historial (${p.history.size})") }, leadingIcon = { Icon(Icons.Filled.History, null) }, onClick = { menu = false; ui.dialog(Dlg.History(p.id)) })
                    if (prevId != null) DropdownMenuItem(text = { Text("Subir") }, leadingIcon = { Icon(Icons.Filled.KeyboardArrowUp, null) }, onClick = { menu = false; Repo.swapOrder(p.id, prevId) })
                    if (nextId != null) DropdownMenuItem(text = { Text("Bajar") }, leadingIcon = { Icon(Icons.Filled.KeyboardArrowDown, null) }, onClick = { menu = false; Repo.swapOrder(p.id, nextId) })
                    DropdownMenuItem(text = { Text("Mover a la papelera") }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; Repo.trash(listOf(p.id)); ui.toast("Movido a la papelera") })
                }
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.notes.isNotBlank()) {
                    Text("Notas: " + p.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                p.variants.forEachIndexed { i, v -> VariantRow(ui, p, v, i, p.variants.size) }
                OutlinedButton(onClick = { ui.dialog(Dlg.VariantEdit(p.id, null)) }) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Añadir variante")
                }
            }
        }
    }

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clip(shape).combinedClickable(
            onClick = { if (selMode) onSel() else onOpen() },
            onLongClick = onSel,
        ),
    ) {
        if (cols == 1) {
            Row {
                coverBox(Modifier.size(112.dp))
                Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = details)
            }
        } else {
            Column {
                coverBox(Modifier.fillMaxWidth().aspectRatio(if (cols >= 3) 1.3f else 1.7f))
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = details)
            }
        }
    }
}

@Composable
private fun VariantRow(ui: Ui, p: Prompt, v: Variant, i: Int, n: Int) {
    var menu by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().clickable { full = !full },
    ) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Text(v.title.ifBlank { "Variante ${i + 1}" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                v.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (full) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 8.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = { ui.copy(p, v.text) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                ) {
                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copiar")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { ui.dialog(Dlg.VariantEdit(p.id, v.id)) }) { Icon(Icons.Filled.Edit, "Editar variante") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Hacer principal") }, onClick = {
                            menu = false
                            Repo.edit(listOf(p.id)) { pr ->
                                pr.copy(
                                    text = v.text,
                                    variants = pr.variants.map { if (it.id == v.id) it.copy(text = pr.text) else it },
                                    history = (listOf(Hist(Repo.now(), pr.title, pr.text)) + pr.history).take(20),
                                )
                            }
                            ui.toast("Ahora es el prompt principal")
                        })
                        if (i > 0) DropdownMenuItem(text = { Text("Subir") }, onClick = { menu = false; moveVariant(p, i, i - 1) })
                        if (i < n - 1) DropdownMenuItem(text = { Text("Bajar") }, onClick = { menu = false; moveVariant(p, i, i + 1) })
                        DropdownMenuItem(text = { Text("Eliminar variante") }, onClick = {
                            menu = false
                            Repo.edit(listOf(p.id)) { pr -> pr.copy(variants = pr.variants.filter { it.id != v.id }) }
                        })
                    }
                }
            }
        }
    }
}

private fun moveVariant(p: Prompt, from: Int, to: Int) {
    Repo.edit(listOf(p.id)) { pr ->
        val l = pr.variants.toMutableList()
        if (from in l.indices && to in l.indices) {
            val x = l.removeAt(from)
            l.add(to, x)
        }
        pr.copy(variants = l)
    }
}
