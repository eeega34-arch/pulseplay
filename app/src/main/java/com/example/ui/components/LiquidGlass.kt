package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = Color.Unspecified,
    elevation: Dp = 14.dp,
    borderAlpha: Float = 0.28f
): Modifier {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val baseBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF2C2C35).copy(alpha = 0.78f),
                Color(0xFF17171D).copy(alpha = 0.88f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.88f),
                Color(0xFFF2F2F7).copy(alpha = 0.78f)
            )
        )
    }

    val specularBorder = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = borderAlpha),
                Color.White.copy(alpha = 0.07f),
                Color.White.copy(alpha = 0.16f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.95f),
                Color.Black.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.65f)
            )
        )
    }

    val withShadow = if (elevation > 0.dp) {
        this.shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.16f),
            spotColor = Color.Black.copy(alpha = if (isDark) 0.55f else 0.16f)
        )
    } else {
        this
    }

    return withShadow
        .clip(shape)
        .background(baseBrush)
        .then(
            if (tint != Color.Unspecified) {
                Modifier.background(tint)
            } else {
                Modifier
            }
        )
        .border(width = 0.75.dp, brush = specularBorder, shape = shape)
}

@Composable
fun LiquidGlassPill(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    tint: Color = Color.Unspecified,
    elevation: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.liquidGlass(
            shape = shape,
            tint = tint,
            elevation = elevation
        ),
        content = content
    )
}
