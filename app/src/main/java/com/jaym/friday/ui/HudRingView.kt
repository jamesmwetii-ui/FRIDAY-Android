package com.jaym.friday.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.jaym.friday.core.FridayState

@Composable
fun HudRingView(
    state: FridayState,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "hud_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    FridayState.LISTENING -> 650
                    FridayState.THINKING -> 900
                    FridayState.SPEAKING -> 450
                    FridayState.STANDBY -> 1800
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val ringColor = when (state) {
        FridayState.STANDBY -> Color(0xFF00E5FF).copy(alpha = 0.55f)
        FridayState.LISTENING -> Color(0xFF00E5FF)
        FridayState.THINKING -> Color(0xFF80D8FF)
        FridayState.SPEAKING -> Color(0xFF18FFFF)
    }

    Canvas(modifier = modifier.size(72.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.36f
        drawCircle(
            color = ringColor.copy(alpha = 0.16f),
            radius = baseRadius * pulse,
            center = center
        )
        drawArc(
            color = ringColor,
            startAngle = -90f,
            sweepAngle = if (state == FridayState.THINKING) 240f else 360f,
            useCenter = false,
            topLeft = Offset(center.x - baseRadius, center.y - baseRadius),
            size = androidx.compose.ui.geometry.Size(baseRadius * 2f, baseRadius * 2f),
            style = Stroke(width = 6f, cap = StrokeCap.Round)
        )
    }
}
