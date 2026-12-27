@file:OptIn(ExperimentalMaterial3Api::class)

package com.e3.promptlib

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler

@Composable
fun CategoriesScreen(ui: Ui, onOpenCat: (String) -> Unit) {
    val lib by Repo.lib.collectAsState()
    val tree = remember(lib) { Logic.tree(lib) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Text(
                "Categorías", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
            )
            if (tree.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Crea categorías para organizar tus prompts. Pueden tener foto y subcategorías.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(tree, key = { it.cat.id }) { n ->
                        val ids = Logic.descendants(lib, n.cat.id) + n.cat.id
                        val count = lib.prompts.count { !it.purged && !it.trashed && !it.locked && ids.contains(it.categoryId) }
                        ListItem(
                            headlineContent = { Text(n.cat.name) },
                            supportingContent = { Text(if (count == 1) "1 prompt" else "$count prompts") },
                            leadingContent = { CatDot(n.cat, 44.dp) },
                            trailingContent = {
                                IconButton(onClick = { ui.open(Screen.CatEdit(n.cat.id, "")) }) { Icon(Icons.Filled.Edit, "Editar categoría") }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.padding(start = (20 * n.depth).dp).clickable { onOpenCat(n.cat.id) },
                        )
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { ui.open(Screen.CatEdit(null, "")) },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("Nueva categoría") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }
}

@Composable
fun CategoryEditScreen(ui: Ui, id: String?, parent: String, onClose: () -> Unit) {
    val lib by Repo.lib.collectAsState()
    val existing = remember(id) { if (id != null) Repo.lib.value.categories.firstOrNull { it.id == id && !it.purged } else null }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var color by remember { mutableStateOf(existing?.color ?: AccentPresets[0]) }
    var parentId by remember { mutableStateOf(existing?.parentId ?: parent) }
    var img by remember { mutableStateOf(existing?.img ?: "") }
    var menu by remember { mutableStateOf(false) }
    val banned = remember(lib, existing) { if (existing != null) Logic.descendants(lib, existing.id) + existing.id else emptySet() }

    BackHandler { onClose() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (existing != null) "Editar categoría" else "Nueva categoría") },
            navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            actions = {
                Button(onClick = {
                    val n = name.trim()
                    if (n.isEmpty()) { ui.toast("Pon un nombre"); return@Button }
                    val t = Repo.now()
                    if (existing != null) {
                        Repo.saveCategory(existing.copy(name = n, color = color, parentId = parentId, img = img, updatedAt = t))
                    } else {
                        Repo.saveCategory(Category(
                            id = Repo.uid(), name = n, color = color, parentId = parentId, img = img,
                            order = lib.categories.count { !it.purged } * 10L, updatedAt = t,
                        ))
                    }
                    onClose()
                }, modifier = Modifier.padding(end = 8.dp)) { Text("Guardar") }
            },
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        Column(
            Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Box {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Folder, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (parentId.isEmpty()) "Dentro de: (principal)" else "Dentro de: " + Logic.path(lib, parentId),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ExpandMore, null)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("(Principal)") }, onClick = { parentId = ""; menu = false })
                    for (n in Logic.tree(lib)) {
                        if (banned.contains(n.cat.id)) continue
                        DropdownMenuItem(
                            text = { Text("\u2003".repeat(n.depth) + n.cat.name) },
                            leadingIcon = { CatDot(n.cat, 20.dp) },
                            onClick = { parentId = n.cat.id; menu = false },
                        )
                    }
                }
            }

            Text("Color (se usa si no hay foto)", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (c in AccentPresets) {
                    val on = c.equals(color, ignoreCase = true)
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(parseHex(c))
                            .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .clickable { color = c },
                    )
                }
            }

            Text("Foto", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val bmp = rememberImage(img)
                Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(parseHex(color)), contentAlignment = Alignment.Center) {
                    if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Text(name.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.headlineMedium)
                }
                FilledTonalButton(onClick = { ui.pick(1f, 480) { r -> if (r != null) img = r } }) {
                    Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Elegir foto")
                }
                if (img.isNotEmpty()) TextButton(onClick = { img = "" }) { Text("Quitar") }
            }

            if (existing != null) {
                OutlinedButton(
                    onClick = {
                        ui.dialog(Dlg.Confirm(
                            "Eliminar categoría",
                            "«${existing.name}»: sus prompts pasarán a la categoría superior y las subcategorías subirán un nivel.",
                            "Eliminar", true,
                        ) { Repo.deleteCategory(existing.id); onClose() })
                    },
                ) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text("Eliminar categoría", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
