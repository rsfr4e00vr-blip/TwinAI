package com.twinai.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.twinai.app.R

enum class AvatarMode { IDLE, THINKING, ANSWERING }

/** Shared UI state for the avatar. Animation can be switched off (saves battery). */
object TwinState {
    val mode = mutableStateOf(AvatarMode.IDLE)
    val animations = mutableStateOf(true)
}

@Composable
fun AvatarOrb(avatarSize: Dp = 56.dp) {
    val mode by TwinState.mode
    val animated by TwinState.animations
    val transition = rememberInfiniteTransition(label = "orb")
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            tween(if (mode == AvatarMode.THINKING) 600 else 1800, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    val color = when (mode) {
        AvatarMode.IDLE -> Color(0xFF67DCA3)
        AvatarMode.THINKING -> Color(0xFF79B9FF)
        AvatarMode.ANSWERING -> Color(0xFFE0B86B)
    }
    Box(Modifier.size(avatarSize * 1.4f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val k = if (animated) pulse else 1f
            val r = size.minDimension / 2f
            drawCircle(color.copy(alpha = 0.18f), radius = r * k)
            drawCircle(color.copy(alpha = 0.55f), radius = r * 0.82f, style = Stroke(2.dp.toPx()))
        }
        Image(
            painterResource(R.drawable.twinai_avatar),
            contentDescription = "TwinAI",
            modifier = Modifier.size(avatarSize).clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
    }
}
