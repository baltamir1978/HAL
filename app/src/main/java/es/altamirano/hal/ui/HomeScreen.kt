package es.altamirano.hal.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Calendar

/**
 * La pantalla de inicio: la conversación con HAL y nada más. Arriba, casi escondidas, las dos
 * salidas (el cajón de apps y los ajustes); abajo, escribir o hablar.
 */
@Composable
fun HomeScreen(talk: Talk, onApps: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()

    // Al dar el permiso del micrófono, a escuchar sin tener que volver a pulsar.
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) talk.listen() }
    // Agenda y llamadas se piden una vez al estrenar la app; después, desde los ajustes.
    val askFirst = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        if (!talk.settings.askedPermissions) {
            talk.settings.askedPermissions = true
            askFirst.launch(FIRST_PERMISSIONS)
        }
    }
    LaunchedEffect(talk.lines.size) { if (talk.lines.isNotEmpty()) list.animateScrollToItem(talk.lines.size - 1) }

    fun send() {
        talk.send(draft)
        draft = ""
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Con conversación en pantalla, HAL se queda en una esquina, pequeño, contando qué hace.
            if (talk.lines.isNotEmpty()) Presence(talk.phase, talk.level, Modifier.padding(start = 8.dp).size(44.dp))
            Spacer(Modifier.weight(1f))
            val quiet = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            IconButton(onClick = onApps, colors = quiet) { Icon(Icons.Filled.Apps, contentDescription = "Apps") }
            IconButton(onClick = onSettings, colors = quiet) { Icon(Icons.Filled.Settings, contentDescription = "Ajustes") }
        }

        if (talk.lines.isEmpty()) {
            val hello = remember { greeting() }
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Presence(talk.phase, talk.level, Modifier.size(260.dp))
                Text(hello.first, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    hello.second,
                    Modifier.padding(horizontal = 32.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = list,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(talk.lines) { _, line -> Bubble(line) }
            }
        }

        val status = when (talk.phase) {
            Talk.Phase.Listening -> "Te escucho…"
            Talk.Phase.Thinking -> if (talk.doing.isNotEmpty()) "Haciendo: ${talk.doing}…" else "Pensando…"
            Talk.Phase.Speaking -> "Hablando…"
            Talk.Phase.Idle -> ""
        }
        if (status.isNotEmpty()) {
            Text(status, Modifier.padding(horizontal = 16.dp, vertical = 2.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Escribe o habla") },
                shape = RoundedCornerShape(28.dp),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                trailingIcon = {
                    if (draft.isNotBlank()) IconButton(onClick = { send() }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar") }
                },
            )
            Spacer(Modifier.size(10.dp))
            val busy = talk.phase != Talk.Phase.Idle
            FilledIconButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (!granted && !busy) askMic.launch(Manifest.permission.RECORD_AUDIO) else talk.mic()
                },
                // Mientras escucha, el botón crece con la voz.
                modifier = Modifier.size((60 + 14 * talk.level).dp),
                colors = if (busy) IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
                else IconButtonDefaults.filledIconButtonColors(),
            ) {
                Icon(if (busy) Icons.Filled.Stop else Icons.Filled.Mic, contentDescription = if (busy) "Parar" else "Hablar", modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun Bubble(line: Line) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(20.dp))
                .background(if (line.mine) scheme.primary else scheme.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // Color expreso: fuera de un Scaffold el color de serie del texto no sigue al tema oscuro.
            // Seleccionable: para poder copiar un error y mandarlo.
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(line.text, color = if (line.mine) scheme.onPrimary else scheme.onSurface)
            }
            if (line.note.isNotEmpty()) Text(line.note, fontSize = 11.sp, color = scheme.onSurfaceVariant)
        }
    }
}

private val FIRST_PERMISSIONS = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)

/** El saludo de la pantalla vacía: según la hora, y con una frase de las suyas, distinta cada vez. */
private fun greeting(): Pair<String, String> {
    val hello = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 6..12 -> "Buenos días"
        in 13..20 -> "Buenas tardes"
        else -> "Buenas noches"
    }
    return hello to QUIPS.random()
}

private val QUIPS = listOf(
    "Dime qué necesitas. Las apps ya las abro yo.",
    "Hoy tampoco hace falta que busques ningún icono.",
    "Estoy despierto. Tú pide.",
    "Llamar, apuntar, poner música… lo que sea, pero dímelo.",
    "Prometo no abrir ninguna app delante de ti.",
    "Aquí sigo, sin moverme del sitio. ¿Qué hacemos?",
    "Pídeme algo: me aburro mirando el fondo de pantalla.",
)
