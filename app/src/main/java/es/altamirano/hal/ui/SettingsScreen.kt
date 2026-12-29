package es.altamirano.hal.ui

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.altamirano.common.ui.TonalCard
import es.altamirano.hal.data.CLOUD_MODELS
import es.altamirano.hal.local.Nano

/**
 * Los ajustes: lo único de HAL que es una pantalla con botones. Cada cosa enseña cómo está: lo que
 * ya está hecho sale marcado y sin botón que pida hacerlo otra vez; lo que falta, con su botón.
 */
@Composable
fun SettingsScreen(talk: Talk, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = talk.settings
    val scheme = MaterialTheme.colorScheme

    // Permisos y papeles se cambian fuera de HAL (en los ajustes del sistema): se vuelven a mirar al volver.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val isHome = remember(tick) { holdsRole(context, RoleManager.ROLE_HOME) || isDefaultHome(context) }
    val isAssistant = remember(tick) { holdsRole(context, RoleManager.ROLE_ASSISTANT) || isDefaultAssistant(context) }
    val permissions = remember(tick) { PERMISSIONS.map { it to granted(context, it.id) } }
    var saved by remember { mutableStateOf(settings.apiKey) }
    val canThink = saved.isNotBlank() || talk.nanoState == Nano.State.Ready
    val missing = listOf(canThink, isHome, isAssistant).count { !it } + permissions.count { !it.second }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
            Text("Ajustes", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ---- Cómo está todo, de un vistazo ----
            TonalCard(container = if (missing == 0) scheme.primaryContainer else scheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Presence(talk.phase, talk.level, Modifier.size(72.dp))
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text(
                            when (missing) {
                                0 -> "Todo en orden."
                                1 -> "Me falta una cosa."
                                else -> "Me faltan $missing cosas."
                            },
                            fontWeight = FontWeight.Bold,
                            color = if (missing == 0) scheme.onPrimaryContainer else scheme.onSurface,
                        )
                        Text(
                            if (missing == 0) "Ya puedes olvidarte de esta pantalla." else "Lo que está pendiente tiene su botón aquí abajo.",
                            fontSize = 13.sp,
                            color = if (missing == 0) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // ---- El móvil: papeles y permisos ----
            Section("El móvil") {
                StateRow(
                    title = "Pantalla de inicio",
                    done = isHome,
                    state = if (isHome) "HAL es la pantalla de inicio." else "Ahora mismo es otra app.",
                    action = if (isHome) "Cambiar" else "Elegir HAL",
                ) { open(context, android.provider.Settings.ACTION_HOME_SETTINGS) }
                StateRow(
                    title = "Asistente",
                    done = isAssistant,
                    state = if (isAssistant) "El botón de encendido, pulsado un rato, me abre escuchando." else "Ahora mismo es otra app.",
                    action = if (isAssistant) "Cambiar" else "Elegir HAL",
                ) { open(context, android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS) }

                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
                for ((permission, ok) in permissions) {
                    StateRow(
                        title = permission.title,
                        done = ok,
                        state = if (ok) permission.granted else permission.missing,
                        // Concedido no hay nada que pulsar: quitarlo se hace en los ajustes del sistema.
                        action = if (ok) null else "Permitir",
                    ) {
                        // Tras decir que no dos veces Android ya no pregunta: entonces, a la ficha de la app.
                        val activity = context.findActivity()
                        val asked = settings.wasAsked(permission.id)
                        val canAsk = !asked || (activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, permission.id))
                        settings.markAsked(permission.id)
                        if (canAsk) ask.launch(permission.id) else openAppDetails(context)
                    }
                }
            }

            // ---- La nube ----
            Section("La nube (Anthropic)") {
                var typed by remember { mutableStateOf("") }
                var model by remember { mutableStateOf(settings.model) }
                StateRow(
                    title = "Clave de la API",
                    done = saved.isNotBlank(),
                    state = if (saved.isBlank()) "Sin clave sólo puedo usar el modelo del móvil."
                    else "Guardada (acaba en …${saved.takeLast(4)}). Va cifrada y sólo sale hacia Anthropic.",
                    action = if (saved.isBlank()) null else "Quitar",
                ) { settings.apiKey = ""; saved = "" }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (saved.isBlank()) "Pega aquí la clave" else "Cambiar la clave") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                if (typed.isNotBlank()) Button(onClick = { settings.apiKey = typed; saved = settings.apiKey; typed = "" }) { Text("Guardar") }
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
                    StateRow(
                        title = "Estado",
                        done = talk.nanoState == Nano.State.Ready,
                        state = when (talk.nanoState) {
                            Nano.State.Ready -> "Listo."
                            Nano.State.Downloadable -> "Hay que descargarlo (varios GB: mejor con wifi)."
                            Nano.State.Downloading -> "Descargando… ${bytes / 1_000_000} MB"
                            Nano.State.Unavailable -> "No está en este móvil con esta opción. Todo irá por la nube."
                        },
                        action = if (talk.nanoState == Nano.State.Downloadable) "Descargar" else null,
                    ) { talk.downloadNano { bytes = it } }
                    Toggle("Modelo en pruebas de AICore", preview) { preview = it; settings.localPreview = it; talk.refreshNano() }
                    if (talk.nanoState == Nano.State.Unavailable) {
                        talk.nanoWhy?.let { Note(it) }
                        Note(
                            "El modelo no lo baja HAL: lo pone AICore, la app de Google que lo guarda. Tiene que estar instalada y al día; " +
                                "prueba también a cambiar el interruptor de arriba, porque el modelo estable y el de pruebas son distintos. " +
                                "El de pruebas pide además estar apuntado al programa de pruebas de AICore.",
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { openAiCore(context) }) { Text("AICore en Play") }
                            TextButton(onClick = { talk.refreshNano() }) { Text("Volver a mirar") }
                            talk.nanoWhy?.let { why ->
                                TextButton(onClick = {
                                    val clips = context.getSystemService(android.content.ClipboardManager::class.java)
                                    clips.setPrimaryClip(android.content.ClipData.newPlainText("HAL", why))
                                }) { Text("Copiar el error") }
                            }
                        }
                    }
                    Note("Para ejecutar órdenes hace falta Gemini Nano 4. Si este móvil aún no lo trae de serie, sólo está en el programa de pruebas de AICore.")
                }
            }

            // ---- La voz ----
            Section("La voz") {
                var aloud by remember { mutableStateOf(settings.aloud) }
                Toggle("Contestar en voz alta a lo que pido hablando", aloud) { aloud = it; settings.aloud = it }
            }

            // ---- La conversación ----
            Section("La conversación") {
                val empty = talk.lines.isEmpty()
                Note(if (empty) "No hay nada que limpiar." else "${talk.lines.size} renglones guardados en el móvil.")
                OutlinedButton(onClick = { talk.clear() }, enabled = !empty) { Text(if (empty) "Limpia" else "Limpiar la conversación") }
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

/**
 * Una cosa y cómo está: marcada si ya está hecha, con una línea que lo dice en claro. El botón pide
 * hacerla cuando falta (relleno, que se vea); hecha, o no hay botón o es uno discreto para cambiarla.
 */
@Composable
private fun StateRow(title: String, done: Boolean, state: String, action: String?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
            contentDescription = if (done) "Hecho" else "Pendiente",
            tint = if (done) scheme.primary else scheme.outline,
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = scheme.onSurface)
            Text(state, fontSize = 13.sp, color = scheme.onSurfaceVariant)
        }
        if (action != null) {
            if (done) TextButton(onClick = onClick) { Text(action) } else Button(onClick = onClick) { Text(action) }
        }
    }
}

/** La ficha de AICore en la tienda: desde ahí se instala, se actualiza y se entra en su programa de pruebas. */
private fun openAiCore(context: Context) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.aicore")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.aicore")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(market) }.recoverCatching { context.startActivity(web) }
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

private class Permission(val id: String, val title: String, val granted: String, val missing: String)

private val PERMISSIONS = listOf(
    Permission(Manifest.permission.RECORD_AUDIO, "Micrófono", "Te oigo cuando pulsas el botón de hablar.", "Sin él sólo puedes escribirme."),
    Permission(Manifest.permission.READ_CONTACTS, "Contactos", "Puedo buscar a quien me digas en la agenda.", "Sin él no sé a qué número llamar."),
    Permission(Manifest.permission.CALL_PHONE, "Llamadas", "Puedo llamar sin que toques nada.", "Sin él no puedo llamar por ti."),
)

private fun granted(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private fun holdsRole(context: Context, role: String): Boolean =
    runCatching { context.getSystemService(RoleManager::class.java)?.isRoleHeld(role) == true }.getOrDefault(false)

/** Por si el papel no se deja consultar: quién atiende de verdad el botón de inicio. */
private fun isDefaultHome(context: Context): Boolean {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
}

/** Ídem para el asistente: Android apunta el elegido en los ajustes seguros, como «paquete/actividad». */
private fun isDefaultAssistant(context: Context): Boolean =
    runCatching { android.provider.Settings.Secure.getString(context.contentResolver, "assistant") }.getOrNull()
        ?.startsWith(context.packageName + "/") == true

private fun open(context: Context, action: String) {
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun openAppDetails(context: Context) {
    val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun version(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
