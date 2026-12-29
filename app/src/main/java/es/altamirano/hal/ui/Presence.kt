package es.altamirano.hal.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/**
 * La cara de HAL: un halo, un aro de luz sobre negro, que está vivo y cuenta qué hace. Lo eligió
 * Bruno el 29-dic-2026 entre cuatro bocetos (la primera versión, un muñeco con ojos, no le gustó).
 * Es un dibujo propio: no reproduce el aspecto del ordenador de la película.
 *
 * - en reposo respira: el resplandor sube y baja despacio;
 * - escuchando se ensancha y brilla con la voz ([level], de 0 a 1);
 * - pensando, un trazo blanco recorre el aro;
 * - hablando late.
 *
 * Por dentro lleva siempre un arco fino que gira despacio, para que nunca esté quieto del todo.
 * El color es el primario del tema, así que cambia con el fondo de pantalla del móvil.
 */
@Composable
fun Presence(phase: Talk.Phase, level: Float, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val loop = rememberInfiniteTransition(label = "halo")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(22_000, easing = LinearEasing)), label = "giro")
    val breath by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "respira")
    val sweep by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "barrido")
    val beat by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(380), RepeatMode.Reverse), label = "late")
    val heard by animateFloatAsState(level, label = "voz")
    // Lo que cambia entre estados se desliza en vez de saltar.
    val wide by animateFloatAsState(if (phase == Talk.Phase.Listening) 1f else 0f, label = "atento")
    val busy by animateFloatAsState(if (phase == Talk.Phase.Thinking) 1f else 0f, label = "pensando")
    val loud by animateFloatAsState(if (phase == Talk.Phase.Speaking) 1f else 0f, label = "hablando")

    Canvas(modifier) {
        val d = size.minDimension
        val c = Offset(size.width / 2f, size.height / 2f)
        val reach = d / 2f
        val r = d * 0.33f * (1f + 0.02f * breath + 0.08f * heard * wide + 0.035f * beat * loud)
        val power = (0.38f + 0.17f * breath + wide * (0.12f + 0.5f * heard) + loud * (0.12f + 0.38f * beat) + busy * 0.1f).coerceAtMost(1f)

        // El resplandor: un degradado que es transparente en el centro, sube hasta el aro y se apaga hacia fuera.
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.Transparent,
                ((r - d * 0.11f) / reach) to Color.Transparent,
                (r / reach) to accent.copy(alpha = 0.6f * power),
                1f to Color.Transparent,
                center = c,
                radius = reach,
            ),
            radius = reach,
            center = c,
        )

        // El aro, nítido y casi blanco.
        drawCircle(lerp(accent, Color.White, 0.72f), r, c, style = Stroke(d * 0.013f))

        // El arco de dentro, que gira despacio.
        val ri = r * 0.8f
        drawArc(
            color = accent.copy(alpha = 0.6f),
            startAngle = turn, sweepAngle = 125f, useCenter = false,
            topLeft = Offset(c.x - ri, c.y - ri), size = Size(ri * 2f, ri * 2f),
            style = Stroke(d * 0.008f, cap = StrokeCap.Round),
        )

        // Pensando: un trazo blanco da vueltas por el aro.
        if (busy > 0.01f) {
            drawArc(
                color = Color.White.copy(alpha = busy),
                startAngle = sweep, sweepAngle = 70f, useCenter = false,
                topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f),
                style = Stroke(d * 0.022f, cap = StrokeCap.Round),
            )
        }
    }
}
