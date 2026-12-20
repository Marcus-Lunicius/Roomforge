import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun DottedCubeButton(
    isScanning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 64.dp,
    iconSize: Dp = 32.dp,
    strokeColor: Color = Color.White,
    containerColor: Color = Color(0xFF1C1C1E)
) {
    // Subtle dash animation while scanning is active
    val infiniteTransition = rememberInfiniteTransition()
    val dashPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )

    Box(
        modifier = modifier
            .size(buttonSize)
            .clip(CircleShape)
            .background(if (isScanning) Color(0xFF2C2C2E) else containerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(iconSize)) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f

            // Isometric cube vertices (normalized to 24x24 grid proportions)
            val top = Offset(cx, h * (3f / 24f))
            val topRight = Offset(w * (20f / 24f), h * (7.5f / 24f))
            val bottomRight = Offset(w * (20f / 24f), h * (16.5f / 24f))
            val bottom = Offset(cx, h * (21f / 24f))
            val bottomLeft = Offset(w * (4f / 24f), h * (16.5f / 24f))
            val topLeft = Offset(w * (4f / 24f), h * (7.5f / 24f))
            val center = Offset(cx, cy)

            val dashPattern = floatArrayOf(w * 0.1f, w * 0.1f)
            val activePhase = if (isScanning) dashPhase else 0f

            val outerStroke = Stroke(
                width = w * 0.075f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(dashPattern, activePhase)
            )

            val innerStroke = Stroke(
                width = w * 0.065f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(dashPattern, activePhase)
            )

            // Outer hexagon boundary
            val outerHexPath = Path().apply {
                moveTo(top.x, top.y)
                lineTo(topRight.x, topRight.y)
                lineTo(bottomRight.x, bottomRight.y)
                lineTo(bottom.x, bottom.y)
                lineTo(bottomLeft.x, bottomLeft.y)
                lineTo(topLeft.x, topLeft.y)
                close()
            }

            // Inner Y-edges meeting at the front-center vertex
            val innerEdgesPath = Path().apply {
                moveTo(topLeft.x, topLeft.y)
                lineTo(center.x, center.y)
                lineTo(topRight.x, topRight.y)
                moveTo(center.x, center.y)
                lineTo(bottom.x, bottom.y)
            }

            drawPath(
                path = outerHexPath,
                color = strokeColor,
                style = outerStroke
            )

            drawPath(
                path = innerEdgesPath,
                color = strokeColor.copy(alpha = 0.75f),
                style = innerStroke
            )
        }
    }
}
