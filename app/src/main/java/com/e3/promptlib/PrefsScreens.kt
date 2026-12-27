@file:OptIn(ExperimentalMaterial3Api::class)

package com.e3.promptlib

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

@Composable
private fun Section(title: String) {
    Text(
        title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun Item(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (sub != null) ({ Text(sub) }) else null,
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun PrefsScreen(ui: Ui) {
    val ctx = ui.ctx
    val lib by Repo.lib.collectAsState()
    var showBackups by remember { mutableStateOf(false) }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) ui.toast(if (Export.writeJson(ctx, uri)) "Copia guardada" else "No se pudo guardar")
    }
    val exportMd = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val n = Export.writeMarkdownZip(ctx, uri)
            ui.toast(if (n < 0) "No se pudo exportar" else "$n notas exportadas")
        }
    }
    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val l = Export.readLibrary(ctx, uri)
            if (l == null) {
                ui.toast("Ese archivo no es una biblioteca válida")
            } else {
                val n = Repo.importMerge(l)
                ui.toast(if (n == 1) "1 cambio importado" else "$n cambios importados")
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            "Ajustes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp),
        )

        Section("Apariencia")
        val themes = listOf("system" to "Sistema", "light" to "Claro", "dark" to "Oscuro", "amoled" to "AMOLED")
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((k, label) in themes) {
                FilterChip(selected = Settings.theme == k, onClick = { Settings.changeTheme(k) }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.padding(horizontal = 16.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (c in AccentPresets) {
                val on = c.equals(Settings.accent, ignoreCase = true)
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(parseHex(c))
                        .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                        .clickable { Settings.changeAccent(c) },
                )
            }
        }
        Text(
            "Pellizca en la biblioteca para cambiar las columnas.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        Section("Privacidad")
        Item(Icons.Filled.Lock, "Prompts privados", "Abre los prompts protegidos con PIN o huella") {
            ui.requirePin { ui.open(Screen.Private) }
        }
        if (!Settings.hasPin) {
            Item(Icons.Filled.Pin, "Crear PIN", "Protege los prompts privados") {
                ui.dialog(Dlg.PinCreate { pin -> Settings.setPin(pin); ui.toast("PIN creado") })
            }
        } else {
            Item(Icons.Filled.Pin, "Cambiar PIN") {
                ui.dialog(Dlg.PinVerify {
                    ui.dialog(Dlg.PinCreate { pin -> Settings.setPin(pin); ui.toast("PIN cambiado") })
                })
            }
            Item(Icons.Filled.LockOpen, "Quitar PIN", "Los prompts privados dejarán de pedirlo") {
                ui.dialog(Dlg.PinVerify { Settings.clearPin(); ui.toast("PIN eliminado") })
            }
        }

        Section("Datos")
        val trashCount = lib.prompts.count { it.trashed && !it.purged }
        Item(Icons.Filled.Delete, "Papelera", if (trashCount == 0) "Vacía · se vacía sola a los 30 días" else "$trashCount en la papelera") {
            ui.open(Screen.Trash)
        }
        Item(Icons.Filled.Usb, "Sincronizar por cable", "Con la app de PC, vía USB") { ui.open(Screen.Sync) }
        Item(Icons.Filled.Upload, "Exportar copia (JSON)") { exportJson.launch("biblioteca-de-prompts.json") }
        Item(Icons.Filled.Download, "Importar copia (JSON)", "También acepta la versión web. Se combina sin borrar nada.") {
            importJson.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
        }
        Item(Icons.Filled.Description, "Exportar a Markdown (Obsidian)", "Un .zip con una nota por prompt; los privados no se incluyen") {
            exportMd.launch("Biblioteca de prompts.zip")
        }
        Item(Icons.Filled.History, "Copias automáticas", "Restaurar una copia anterior") { showBackups = true }

        Section("Acerca de")
        Text(
            "Biblioteca de prompts · todo se guarda solo en este teléfono y funciona sin conexión.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(24.dp))
    }

    if (showBackups) {
        val files = remember { Repo.backups() }
        AlertDialog(
            onDismissRequest = { showBackups = false },
            title = { Text("Copias automáticas") },
            text = {
                if (files.isEmpty()) {
                    Text("Todavía no hay copias.")
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (f in files) {
                            val label = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(f.lastModified()))
                            ListItem(
                                headlineContent = { Text(label) },
                                supportingContent = { Text(f.name.removeSuffix(".json").substringAfterLast('-')) },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable {
                                    showBackups = false
                                    ui.dialog(Dlg.Confirm("Restaurar copia", "Se reemplazará la biblioteca actual por la del $label. Antes se guarda una copia de la actual.", "Restaurar", false) {
                                        ui.toast(if (Repo.restoreBackup(f)) "Copia restaurada" else "No se pudo restaurar")
                                    })
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBackups = false }) { Text("Cerrar") } },
        )
    }
}

@Composable
fun TrashScreen(ui: Ui, onBack: () -> Unit) {
    val lib by Repo.lib.collectAsState()
    val items = remember(lib) { lib.prompts.filter { it.trashed && !it.purged }.sortedByDescending { it.trashedAt } }
    BackHandler { onBack() }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Papelera") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            actions = {
                if (items.isNotEmpty()) {
                    TextButton(onClick = {
                        ui.dialog(Dlg.Confirm("Vaciar papelera", "Se eliminarán ${items.size} prompts para siempre.", "Vaciar", true) { Repo.emptyTrash() })
                    }) { Text("Vaciar", color = MaterialTheme.colorScheme.error) }
                }
            },
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("La papelera está vacía. Lo que borres se guarda aquí 30 días.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn {
                items(items, key = { it.id }) { p ->
                    ListItem(
                        headlineContent = { Text(p.title, maxLines = 1) },
                        supportingContent = { Text(p.text.replace("\n", " "), maxLines = 1) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { Repo.restore(listOf(p.id)); ui.toast("Restaurado") }) { Icon(Icons.Filled.Restore, "Restaurar") }
                                IconButton(onClick = {
                                    ui.dialog(Dlg.Confirm("Eliminar para siempre", "«${p.title}» no se podrá recuperar.", "Eliminar", true) { Repo.purge(listOf(p.id)) })
                                }) { Icon(Icons.Filled.DeleteForever, "Eliminar para siempre", tint = MaterialTheme.colorScheme.error) }
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
        }
    }
}

@Composable
fun SyncScreen(ui: Ui, onBack: () -> Unit) {
    val status by SyncServer.status.collectAsState()
    val pin = remember { Settings.syncPin() }
    BackHandler { onBack() }

    DisposableEffect(Unit) {
        SyncServer.start()
        ui.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            SyncServer.stop()
            ui.activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Sincronizar por cable") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") } },
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("PIN de sincronización", style = MaterialTheme.typography.labelLarge)
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(
                    pin.chunked(3).joinToString(" "), fontSize = 40.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.fillMaxWidth().padding(20.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Usb, null)
                    Spacer(Modifier.width(12.dp))
                    Text(status)
                }
            }
            Text("Cómo hacerlo", style = MaterialTheme.typography.titleSmall)
            Text(
                "1. Activa la depuración USB en el teléfono (Ajustes → Opciones de desarrollador).\n" +
                    "2. Conecta el teléfono al PC con el cable y acepta la autorización.\n" +
                    "3. Deja esta pantalla abierta.\n" +
                    "4. En la app de PC pulsa «Sincronizar por cable» y escribe este PIN.\n" +
                    "5. Revisa el resumen de cambios y pulsa «Aplicar».\n\n" +
                    "Se combinan los cambios de ambos lados: gana la versión más reciente de cada prompt y nada se borra sin pasar por la papelera. " +
                    "Los datos solo viajan por el cable; el permiso de Internet se usa únicamente para el puerto local de este teléfono.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
