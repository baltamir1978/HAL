package es.altamirano.hal.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * La cara de HAL: un dibujo propio (no es el de ninguna película) que está vivo y cuenta qué hace.
 * Un cuerpo redondo con dos ojos que parpadean y una corona de rayos alrededor:
 *
 * - en reposo respira y la corona gira despacio;
 * - escuchando abre los ojos y los rayos bailan con la voz ([level], de 0 a 1);
 * - pensando mira de un lado a otro y un destello recorre la corona;
 * - hablando late con la voz.
 *
 * Se pinta con los colores del tema, así que cambia con el fondo de pantalla del móvil.
 */
@Composable
fun Presence(phase: Talk.Phase, level: Float, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val loop = rememberInfiniteTransition(label = "presencia")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(26_000, easing = LinearEasing)), label = "giro")
    val breath by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "respira")
    val sweep by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "barrido")
    val beat by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "late")
    // Los ojos están abiertos casi todo el rato y se cierran un instante cada cuatro segundos y pico.
    val blink by loop.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes { durationMillis = 4300; 1f at 0; 1f at 4000; 0.08f at 4150; 1f at 4300 }),
        label = "parpadeo",
    )
    val heard by animateFloatAsState(level, label = "voz")
    // Lo que cambia entre estados se desliza en vez de saltar.
    val wide by animateFloatAsState(if (phase == Talk.Phase.Listening) 1f else 0f, label = "atento")
    val busy by animateFloatAsState(if (phase == Talk.Phase.Thinking) 1f else 0f, label = "pensando")
    val loud by animateFloatAsState(if (phase == Talk.Phase.Speaking) 1f else 0f, label = "hablando")

    Canvas(modifier) {
        val d = size.minDimension
        val c = Offset(size.width / 2f, size.height / 2f)
        val body = d * 0.25f * (1f + 0.035f * breath + 0.07f * beat * loud)

        // ---- La corona ----
        val inner = body + d * 0.055f
        val stroke = d * 0.032f
        for (i in 0 until RAYS) {
            val degrees = turn + i * 360f / RAYS
            val angle = degrees * PI.toFloat() / 180f
            val idle = 0.5f + 0.5f * sin(breath * PI.toFloat() + i * 0.9f)
            val voice = heard * (0.35f + 0.65f * abs(sin(i * 1.7f + sweep * PI.toFloat() / 90f)))
            val talk = beat * if (i % 2 == 0) 1f else 0.45f
            val length = d * (0.035f + 0.03f * idle + 0.13f * voice * wide + 0.07f * talk * loud)
            // El destello: cuanto más cerca del barrido, más brilla.
            val away = abs(((degrees - sweep) % 360f + 540f) % 360f - 180f)
            val glow = max(0f, 1f - away / 75f) * busy
            val from = Offset(c.x + cos(angle) * inner, c.y + sin(angle) * inner)
            val to = Offset(c.x + cos(angle) * (inner + length), c.y + sin(angle) * (inner + length))
            drawLine(
                color = scheme.tertiary.copy(alpha = 0.35f + 0.25f * idle * (1f - busy) + 0.65f * glow),
                start = from, end = to, strokeWidth = stroke, cap = StrokeCap.Round,
            )
        }

        // ---- El cuerpo ----
        drawCircle(scheme.primary, body, c)

        // ---- Los ojos ----
        val look = sin(sweep * PI.toFloat() / 180f) * body * 0.16f * busy
        val eyeWidth = body * 0.2f
        val eyeHeight = body * (0.42f + 0.14f * wide) * blink
        val eyeY = c.y - body * 0.06f - body * 0.08f * busy
        for (side in listOf(-1f, 1f)) {
            val x = c.x + side * body * 0.36f + look
            drawRoundRect(
                color = scheme.onPrimary,
                topLeft = Offset(x - eyeWidth / 2f, eyeY - eyeHeight / 2f),
                size = Size(eyeWidth, eyeHeight),
                cornerRadius = CornerRadius(eyeWidth / 2f, eyeWidth / 2f),
            )
        }
    }
}

private const val RAYS = 18
