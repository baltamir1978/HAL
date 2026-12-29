package es.altamirano.hal.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.altamirano.common.ui.TonalCard
import es.altamirano.hal.data.CLOUD_MODELS
import es.altamirano.hal.local.Nano

/** Los ajustes: lo único de HAL que es una pantalla con botones. */
@Composable
fun SettingsScreen(talk: Talk, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = talk.settings
    val scheme = MaterialTheme.colorScheme

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
            Text("Ajustes", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---- La nube ----
            Section("La nube (Anthropic)") {
                var saved by remember { mutableStateOf(settings.apiKey) }
                var typed by remember { mutableStateOf("") }
                var model by remember { mutableStateOf(settings.model) }
                Note(
                    if (saved.isBlank()) "Sin clave, HAL sólo puede usar el modelo del móvil."
                    else "Clave guardada (acaba en …${saved.takeLast(4)}). Va cifrada y no sale del móvil más que hacia Anthropic.",
                )
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (saved.isBlank()) "Clave de la API" else "Cambiar la clave") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { settings.apiKey = typed; saved = settings.apiKey; typed = "" }, enabled = typed.isNotBlank()) { Text("Guardar") }
                    if (saved.isNotBlank()) OutlinedButton(onClick = { settings.apiKey = ""; saved = "" }) { Text("Quitar la clave") }
                }
                for ((id, label) in CLOUD_MODELS) {
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = model == id, role = Role.RadioButton) { model = id; settings.model = id },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = model == id, onClick = null)
                        Text(label, Modifier.padding(start = 8.dp), color = scheme.onSurface)
                    }
                }
            }

            // ---- El modelo del móvil ----
            Section("El modelo del móvil (Gemini Nano)") {
                var local by remember { mutableStateOf(settings.local) }
                var preview by remember { mutableStateOf(settings.localPreview) }
                var bytes by remember { mutableLongStateOf(0L) }
                Toggle("Usarlo para lo sencillo y sin red", local) { local = it; settings.local = it; talk.refreshNano() }
                if (local) {
                    Note(
                        when (talk.nanoState) {
                            Nano.State.Ready -> "Listo."
                            Nano.State.Downloadable -> "Hay que descargarlo (varios GB: mejor con wifi)."
                            Nano.State.Downloading -> "Descargando… ${bytes / 1_000_000} MB"
                            Nano.State.Unavailable -> "No disponible en este móvil con esta opción. Todo irá por la nube."
                        },
                    )
                    if (talk.nanoState == Nano.State.Downloadable) Button(onClick = { talk.downloadNano { bytes = it } }) { Text("Descargar") }
                    Toggle("Modelo en pruebas de AICore", preview) { preview = it; settings.localPreview = it; talk.refreshNano() }
                    Note("Para ejecutar órdenes hace falta Gemini Nano 4. Si este móvil aún no lo trae de serie, sólo está en el programa de pruebas de AICore.")
                }
            }

            // ---- La voz ----
            Section("La voz") {
                var aloud by remember { mutableStateOf(settings.aloud) }
                Toggle("Contestar en voz alta a lo que pido hablando", aloud) { aloud = it; settings.aloud = it }
            }

            // ---- El sistema ----
            Section("El móvil") {
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
                OutlinedButton(onClick = { open(context, android.provider.Settings.ACTION_HOME_SETTINGS) }, Modifier.fillMaxWidth()) { Text("Elegir HAL como pantalla de inicio") }
                OutlinedButton(onClick = { open(context, android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS) }, Modifier.fillMaxWidth()) { Text("Elegir HAL como asistente") }
                OutlinedButton(onClick = { ask.launch(ALL_PERMISSIONS) }, Modifier.fillMaxWidth()) { Text("Permisos: micrófono, contactos y llamadas") }
                OutlinedButton(onClick = { talk.clear() }, Modifier.fillMaxWidth()) { Text("Limpiar la conversación") }
            }

            Text("HAL ${version(context)}", fontSize = 12.sp, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    TonalCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), color = MaterialTheme.colorScheme.onSurface)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun open(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun version(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

private val ALL_PERMISSIONS = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
