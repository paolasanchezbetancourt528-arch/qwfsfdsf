@file:OptIn(ExperimentalMaterial3Api::class)

package com.e3.promptlib

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun DialogHost(ui: Ui, dlg: Dlg?, onDismiss: () -> Unit, setDlg: (Dlg?) -> Unit) {
    val lib by Repo.lib.collectAsState()
    when (dlg) {
        null -> {}
        is Dlg.Fill -> FillDialog(ui, dlg, onDismiss)
        is Dlg.VariantEdit -> {
            val p = lib.prompts.firstOrNull { it.id == dlg.promptId && !it.purged }
            if (p == null) LaunchedEffect(Unit) { onDismiss() } else VariantDialog(p, dlg.variantId, onDismiss)
        }
        is Dlg.History -> {
            val p = lib.prompts.firstOrNull { it.id == dlg.promptId && !it.purged }
            if (p == null) LaunchedEffect(Unit) { onDismiss() } else HistoryDialog(p, onDismiss)
        }
        is Dlg.Move -> MoveDialog(ui, lib, dlg.ids, onDismiss)
        is Dlg.Tag -> TextDialog("Añadir etiqueta", "Etiqueta", "Añadir", onDismiss) { t ->
            Repo.edit(dlg.ids) { if (it.tags.contains(t)) it else it.copy(tags = it.tags + t) }
            ui.toast("Etiqueta añadida")
        }
        is Dlg.Confirm -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(dlg.title) },
            text = { Text(dlg.msg) },
            confirmButton = {
                TextButton(onClick = { onDismiss(); dlg.onOk() }) {
                    Text(dlg.ok, color = if (dlg.danger) MaterialTheme.colorScheme.error else Color.Unspecified)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        )
        is Dlg.PinCreate -> PinDialog("Crea un PIN para tus prompts privados", confirm = true, bio = false, onDismiss = onDismiss, ui = ui) { pin ->
            onDismiss(); dlg.onOk(pin)
        }
        is Dlg.PinEnter -> PinDialog("Introduce tu PIN", confirm = false, bio = true, onDismiss = onDismiss, ui = ui, verify = true) { _ ->
            onDismiss(); dlg.onOk()
        }
        is Dlg.PinVerify -> PinDialog("PIN actual", confirm = false, bio = false, onDismiss = onDismiss, ui = ui, verify = true) { _ ->
            onDismiss(); dlg.onOk()
        }
    }
}

@Composable
private fun FillDialog(ui: Ui, d: Dlg.Fill, onDismiss: () -> Unit) {
    val vars = remember(d.text) { Vars.of(d.text) }
    val values = remember(d.text) { mutableStateMapOf<String, String>().also { it.putAll(vars) } }
    val preview = Vars.fill(d.text, values)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rellenar variables") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in vars.keys) {
                    OutlinedTextField(
                        value = values[k] ?: "", onValueChange = { values[k] = it },
                        label = { Text(k) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text("Vista previa", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(preview, style = MaterialTheme.typography.bodySmall, maxLines = 12)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Clip.copy(ui.activity, preview)
                Repo.incUses(d.promptId)
                ui.toast("Copiado")
                onDismiss()
            }) { Text("Copiar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun VariantDialog(p: Prompt, variantId: String?, onDismiss: () -> Unit) {
    val v = if (variantId != null) p.variants.firstOrNull { it.id == variantId } else null
    var title by remember { mutableStateOf(v?.title ?: "") }
    var text by remember { mutableStateOf(v?.text ?: p.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (v != null) "Editar variante" else "Nueva variante") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nombre (ej.: versión corta)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Texto") }, minLines = 5, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (title.isNotBlank() || text.isNotBlank()) {
                    Repo.edit(listOf(p.id)) { pr ->
                        if (v != null) pr.copy(variants = pr.variants.map { if (it.id == v.id) it.copy(title = title.trim(), text = text) else it })
                        else pr.copy(variants = pr.variants + Variant(Repo.uid(), title.trim(), text))
                    }
                }
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (v != null) {
                    TextButton(onClick = {
                        Repo.edit(listOf(p.id)) { pr -> pr.copy(variants = pr.variants.filter { it.id != v.id }) }
                        onDismiss()
                    }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}

@Composable
private fun HistoryDialog(p: Prompt, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Historial · " + p.title) },
        text = {
            if (p.history.isEmpty()) {
                Text("Aún no hay versiones anteriores. Se guardan cuando cambias el título o el texto.")
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (h in p.history) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Column(Modifier.padding(10.dp)) {
                                Text(h.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(h.ts)),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(h.text, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                                TextButton(onClick = {
                                    Repo.edit(listOf(p.id)) { pr ->
                                        pr.copy(
                                            title = h.title, text = h.text,
                                            history = (listOf(Hist(Repo.now(), pr.title, pr.text)) + pr.history.filter { it !== h }).take(20),
                                        )
                                    }
                                    onDismiss()
                                }) { Text("Restaurar esta versión") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

@Composable
private fun MoveDialog(ui: Ui, lib: Library, ids: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mover a categoría") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val go: (String) -> Unit = { cat ->
                    Repo.edit(ids) { it.copy(categoryId = cat) }
                    ui.toast("Movido")
                    onDismiss()
                }
                Text("Sin categoría", Modifier.fillMaxWidth().clickable { go("") }.padding(vertical = 12.dp))
                for (n in Logic.tree(lib)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { go(n.cat.id) }.padding(start = (16 * n.depth).dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CatDot(n.cat, 24.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(n.cat.name)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun TextDialog(title: String, label: String, ok: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var t by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = t, onValueChange = { t = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { if (t.isNotBlank()) { onOk(t.trim()); onDismiss() } }) { Text(ok) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun PinDialog(
    title: String, confirm: Boolean, bio: Boolean, onDismiss: () -> Unit, ui: Ui, verify: Boolean = false,
    onOk: (String) -> Unit,
) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    val canBio = bio && Auth.canBio(ui.activity)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = a, onValueChange = { if (it.length <= 12) a = it.filter { c -> c.isDigit() } }, label = { Text("PIN (4 a 12 dígitos)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(),
                )
                if (confirm) {
                    OutlinedTextField(
                        value = b, onValueChange = { if (it.length <= 12) b = it.filter { c -> c.isDigit() } }, label = { Text("Repite el PIN") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (canBio) {
                    TextButton(onClick = { Auth.bio(ui.activity) { onOk("") } }) {
                        Icon(Icons.Filled.Fingerprint, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Usar huella")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (a.length < 4) {
                    err = "Usa entre 4 y 12 dígitos."
                } else if (confirm && a != b) {
                    err = "Los PIN no coinciden."
                } else if (verify && !Settings.checkPin(a)) {
                    err = "PIN incorrecto."
                } else {
                    onOk(a)
                }
            }) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
