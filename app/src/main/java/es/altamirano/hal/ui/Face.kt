package es.altamirano.hal.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import java.io.File

/**
 * La cara de HAL: la imagen que Bruno haya elegido en los ajustes (cualquiera de su móvil) o, si no
 * ha elegido ninguna, el dibujo animado de [Presence]. La imagen también está viva: crece con la
 * voz al escuchar, late al hablar y se atenúa a pulsos mientras piensa.
 */
@Composable
fun HalFace(talk: Talk, modifier: Modifier = Modifier) {
    val picture = talk.face
    if (picture == null) {
        Presence(talk.phase, talk.level, modifier)
        return
    }
    val loop = rememberInfiniteTransition(label = "cara")
    val breath by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "respira")
    val beat by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "late")
    val pulse by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "piensa")
    val heard by animateFloatAsState(talk.level, label = "voz")
    val scale = when (talk.phase) {
        Talk.Phase.Idle -> 1f + 0.015f * breath
        Talk.Phase.Listening -> 1f + 0.10f * heard
        Talk.Phase.Thinking -> 1f
        Talk.Phase.Speaking -> 1f + 0.04f * beat
    }
    val alpha = if (talk.phase == Talk.Phase.Thinking) 0.65f + 0.35f * pulse else 1f
    Image(
        bitmap = picture,
        contentDescription = "HAL",
        contentScale = ContentScale.Fit,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha },
    )
}

/** Dónde se guarda la imagen elegida: una copia dentro de la app, para no depender de que el original siga en su sitio. */
object FaceStore {
    private const val MAX_SIDE = 1024

    private fun file(context: Context) = File(context.filesDir, "cara")

    /** Copia la imagen elegida. Devuelve si se ha podido leer como imagen. */
    fun save(context: Context, uri: Uri): Boolean {
        val tmp = File(context.filesDir, "cara.tmp")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }.isSuccess
        if (!copied || decode(tmp) == null) {
            tmp.delete()
            return false
        }
        return tmp.renameTo(file(context))
    }

    fun clear(context: Context) {
        file(context).delete()
    }

    fun load(context: Context): ImageBitmap? = decode(file(context))

    /** Una foto de la cámara tiene decenas de megapíxeles: se lee ya reducida, que aquí se ve pequeña. */
    private fun decode(file: File): ImageBitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }
}
