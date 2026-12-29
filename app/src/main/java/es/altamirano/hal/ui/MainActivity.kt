package es.altamirano.hal.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color.Companion.Black
import androidx.core.content.ContextCompat
import es.altamirano.common.ui.AppTheme
import es.altamirano.hal.data.Skills
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

enum class Screen { Home, Apps, Settings }

/**
 * La única pantalla de HAL, que hace de pantalla de inicio (HOME) y de asistente del sistema (ASSIST:
 * la pulsación larga del botón de encendido la abre escuchando). Dentro hay tres vistas: la
 * conversación, el cajón de apps (la salida de emergencia) y los ajustes.
 */
class MainActivity : ComponentActivity() {
    private val scope = MainScope()
    private lateinit var talk: Talk
    private var screen by mutableStateOf(Screen.Home)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // HAL es siempre oscuro, sobre negro: lo pidió Bruno para el halo y así no deslumbra al encender el móvil.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        talk = Talk(applicationContext, scope)
        setContent {
            val context = this
            // Los colores salen del fondo de pantalla (los del tema oscuro), con el fondo en negro puro.
            val colors = dynamicDarkColorScheme(context).copy(surface = Black, background = Black)
            AppTheme(colors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    // Es la pantalla de inicio: «atrás» nunca la cierra; como mucho vuelve a la conversación.
                    BackHandler { screen = Screen.Home }
                    when (screen) {
                        Screen.Home -> HomeScreen(talk, onApps = { screen = Screen.Apps }, onSettings = { screen = Screen.Settings })
                        Screen.Apps -> AppsScreen(onBack = { screen = Screen.Home })
                        Screen.Settings -> SettingsScreen(talk, onBack = { screen = Screen.Home })
                    }
                }
            }
        }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            // El botón de inicio, estando ya en HAL: a la conversación.
            Intent.ACTION_MAIN -> screen = Screen.Home
            Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND -> {
                screen = Screen.Home
                val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (granted) talk.listen()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Skills.visible = true
    }

    override fun onStop() {
        Skills.visible = false
        super.onStop()
    }

    override fun onDestroy() {
        talk.close()
        scope.cancel()
        super.onDestroy()
    }
}
