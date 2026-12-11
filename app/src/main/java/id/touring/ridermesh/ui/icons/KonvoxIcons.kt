package id.touring.ridermesh.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.touring.ridermesh.R
import id.touring.ridermesh.ui.theme.LocalRiderPalette

enum class KonvoxIconKind {
    MESH_NODES,
    MOTO_CHEVRON,
    WAIT_CLOCK,
    HAZARD_TRIANGLE,
    FUEL_NOZZLE,
    PULL_OVER,
    TRAFFIC_SIGNAL,
    WRENCH_CHECK,
    REGROUP_FLAG,
    SOS_SHIELD,
    RADAR_COMPASS,
    TACTICAL_MAP,
    HEADSET_GEAR,
    SHIELD_CHECK,
    GOOGLE_G,
    CLOUD_SYNC,
    CLOSE_X
}

/**
 * Custom KONVOX mixed-convoy crest badge sourced from the finalized konVOx artwork.
 */
@Composable
fun KonvoxBrandMark(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val p = LocalRiderPalette.current
    val shape = RoundedCornerShape(size * 0.24f)
    val borderColor = if (p.isDark) Color(0xFF2D3442) else Color(0xFF475163)

    Image(
        painter = painterResource(id = R.drawable.konvox_convoy_mark),
        contentDescription = "konVOx",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(1.dp, borderColor, shape)
    )
}

/**
 * Mixed-case konVO + custom vector y/x diagonal-descender ambigram (reads both konVOx and konVOy).
 */
@Composable
fun KonvoxWordmark(
    fontSize: TextUnit = 21.sp,
    color: Color = LocalRiderPalette.current.textPrimary,
    spurColor: Color = LocalRiderPalette.current.accentSilver,
    modifier: Modifier = Modifier
) {
    val glyphW = (fontSize.value * 0.76f).dp
    val glyphH = (fontSize.value * 1.05f).dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            text = "kon",
            color = color,
            fontSize = (fontSize.value * 0.86f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp
        )
        Text(
            text = "VO",
            color = color,
            fontSize = (fontSize.value * 1.04f).sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp
        )
        Spacer(Modifier.width(0.5.dp))
        Canvas(
            modifier = Modifier
                .size(width = glyphW, height = glyphH)
                .offset(y = (fontSize.value * 0.10f).dp)
        ) {
            val w = size.width
            val h = size.height
            val strokeMain = w * 0.20f
            val strokeSpur = w * 0.19f

            // Upper-left arm forming lowercase y/x intersection
            drawLine(
                color = color,
                start = Offset(w * 0.10f, h * 0.22f),
                end = Offset(w * 0.49f, h * 0.64f),
                strokeWidth = strokeMain,
                cap = StrokeCap.Butt
            )
            // Long diagonal y descender tail (reads konVOy)
            drawLine(
                color = color,
                start = Offset(w * 0.88f, h * 0.22f),
                end = Offset(w * 0.20f, h * 0.96f),
                strokeWidth = strokeMain,
                cap = StrokeCap.Butt
            )
            // Precision-gapped gunmetal lower-right spur (completes konVOx)
            drawLine(
                color = spurColor,
                start = Offset(w * 0.64f, h * 0.68f),
                end = Offset(w * 0.88f, h * 0.84f),
                strokeWidth = strokeSpur,
                cap = StrokeCap.Butt
            )
        }
    }
}

@Composable
fun KonvoxVectorIcon(
    kind: KonvoxIconKind,
    tint: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        drawKonvoxIcon(kind, tint)
    }
}

private fun DrawScope.drawKonvoxIcon(kind: KonvoxIconKind, tint: Color) {
    val w = size.width
    val h = size.height
    val stroke = (w * 0.11f).coerceAtLeast(1.6f)

    when (kind) {
        KonvoxIconKind.MESH_NODES -> {
            val top = Offset(w * 0.50f, h * 0.20f)
            val left = Offset(w * 0.20f, h * 0.76f)
            val right = Offset(w * 0.80f, h * 0.76f)
            drawLine(tint.copy(alpha = 0.75f), top, left, strokeWidth = stroke * 0.85f)
            drawLine(tint.copy(alpha = 0.75f), top, right, strokeWidth = stroke * 0.85f)
            drawLine(tint.copy(alpha = 0.75f), left, right, strokeWidth = stroke * 0.85f)
            drawCircle(tint, radius = w * 0.12f, center = top)
            drawCircle(tint, radius = w * 0.12f, center = left)
            drawCircle(tint, radius = w * 0.12f, center = right)
        }

        KonvoxIconKind.MOTO_CHEVRON -> {
            val chevron = Path().apply {
                moveTo(w * 0.50f, h * 0.12f)
                lineTo(w * 0.84f, h * 0.84f)
                lineTo(w * 0.50f, h * 0.66f)
                lineTo(w * 0.16f, h * 0.84f)
                close()
            }
            drawPath(chevron, color = tint)
        }

        KonvoxIconKind.WAIT_CLOCK -> {
            drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.52f), style = Stroke(stroke))
            drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.50f, h * 0.30f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.68f, h * 0.60f), strokeWidth = stroke, cap = StrokeCap.Round)
        }

        KonvoxIconKind.HAZARD_TRIANGLE -> {
            val tri = Path().apply {
                moveTo(w * 0.50f, h * 0.14f)
                lineTo(w * 0.88f, h * 0.84f)
                lineTo(w * 0.12f, h * 0.84f)
                close()
            }
            drawPath(tri, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
            drawLine(tint, Offset(w * 0.50f, h * 0.39f), Offset(w * 0.50f, h * 0.61f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawCircle(tint, radius = stroke * 0.58f, center = Offset(w * 0.50f, h * 0.73f))
        }

        KonvoxIconKind.FUEL_NOZZLE -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.20f, h * 0.22f),
                size = Size(w * 0.42f, h * 0.62f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = Stroke(stroke)
            )
            drawRect(tint, topLeft = Offset(w * 0.28f, h * 0.32f), size = Size(w * 0.26f, h * 0.16f))
            val hose = Path().apply {
                moveTo(w * 0.62f, h * 0.36f)
                lineTo(w * 0.78f, h * 0.42f)
                lineTo(w * 0.78f, h * 0.76f)
                lineTo(w * 0.68f, h * 0.76f)
            }
            drawPath(hose, color = tint, style = Stroke(width = stroke * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        KonvoxIconKind.PULL_OVER -> {
            val oct = Path().apply {
                moveTo(w * 0.34f, h * 0.14f)
                lineTo(w * 0.66f, h * 0.14f)
                lineTo(w * 0.86f, h * 0.34f)
                lineTo(w * 0.86f, h * 0.66f)
                lineTo(w * 0.66f, h * 0.86f)
                lineTo(w * 0.34f, h * 0.86f)
                lineTo(w * 0.14f, h * 0.66f)
                lineTo(w * 0.14f, h * 0.34f)
                close()
            }
            drawPath(oct, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Miter))
            drawLine(tint, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.64f, h * 0.50f), strokeWidth = stroke * 1.1f, cap = StrokeCap.Round)
        }

        KonvoxIconKind.TRAFFIC_SIGNAL -> {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.33f, h * 0.12f),
                size = Size(w * 0.34f, h * 0.76f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                style = Stroke(stroke)
            )
            drawCircle(tint, radius = w * 0.065f, center = Offset(w * 0.50f, h * 0.30f))
            drawCircle(tint.copy(alpha = 0.5f), radius = w * 0.065f, center = Offset(w * 0.50f, h * 0.50f))
            drawCircle(tint.copy(alpha = 0.35f), radius = w * 0.065f, center = Offset(w * 0.50f, h * 0.70f))
        }

        KonvoxIconKind.WRENCH_CHECK -> {
            drawLine(tint, Offset(w * 0.24f, h * 0.76f), Offset(w * 0.66f, h * 0.34f), strokeWidth = stroke * 1.15f, cap = StrokeCap.Round)
            drawCircle(tint, radius = w * 0.17f, center = Offset(w * 0.70f, h * 0.30f), style = Stroke(stroke))
        }

        KonvoxIconKind.REGROUP_FLAG -> {
            drawLine(tint, Offset(w * 0.28f, h * 0.16f), Offset(w * 0.28f, h * 0.86f), strokeWidth = stroke, cap = StrokeCap.Round)
            val flag = Path().apply {
                moveTo(w * 0.28f, h * 0.18f)
                lineTo(w * 0.80f, h * 0.32f)
                lineTo(w * 0.28f, h * 0.50f)
                close()
            }
            drawPath(flag, color = tint)
        }

        KonvoxIconKind.SOS_SHIELD -> {
            val shield = Path().apply {
                moveTo(w * 0.50f, h * 0.12f)
                lineTo(w * 0.84f, h * 0.26f)
                lineTo(w * 0.80f, h * 0.62f)
                lineTo(w * 0.50f, h * 0.88f)
                lineTo(w * 0.20f, h * 0.62f)
                lineTo(w * 0.16f, h * 0.26f)
                close()
            }
            drawPath(shield, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
            drawLine(tint, Offset(w * 0.50f, h * 0.34f), Offset(w * 0.50f, h * 0.62f), strokeWidth = stroke * 1.05f, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.36f, h * 0.48f), Offset(w * 0.64f, h * 0.48f), strokeWidth = stroke * 1.05f, cap = StrokeCap.Round)
        }

        KonvoxIconKind.RADAR_COMPASS -> {
            drawCircle(tint.copy(alpha = 0.45f), radius = w * 0.40f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(stroke * 0.85f))
            drawCircle(tint.copy(alpha = 0.7f), radius = w * 0.22f, center = Offset(w * 0.50f, h * 0.50f), style = Stroke(stroke * 0.75f))
            drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.50f, h * 0.50f))
            drawLine(tint, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.76f, h * 0.24f), strokeWidth = stroke, cap = StrokeCap.Round)
        }

        KonvoxIconKind.TACTICAL_MAP -> {
            val map = Path().apply {
                moveTo(w * 0.14f, h * 0.24f)
                lineTo(w * 0.38f, h * 0.16f)
                lineTo(w * 0.62f, h * 0.28f)
                lineTo(w * 0.86f, h * 0.20f)
                lineTo(w * 0.86f, h * 0.76f)
                lineTo(w * 0.62f, h * 0.84f)
                lineTo(w * 0.38f, h * 0.72f)
                lineTo(w * 0.14f, h * 0.80f)
                close()
            }
            drawPath(map, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
            drawLine(tint.copy(alpha = 0.65f), Offset(w * 0.38f, h * 0.18f), Offset(w * 0.38f, h * 0.70f), strokeWidth = stroke * 0.8f)
            drawLine(tint.copy(alpha = 0.65f), Offset(w * 0.62f, h * 0.30f), Offset(w * 0.62f, h * 0.82f), strokeWidth = stroke * 0.8f)
        }

        KonvoxIconKind.HEADSET_GEAR -> {
            drawArc(
                color = tint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.60f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawRoundRect(tint, Offset(w * 0.14f, h * 0.46f), Size(w * 0.16f, h * 0.30f), CornerRadius(w * 0.06f, w * 0.06f))
            drawRoundRect(tint, Offset(w * 0.70f, h * 0.46f), Size(w * 0.16f, h * 0.30f), CornerRadius(w * 0.06f, w * 0.06f))
        }

        KonvoxIconKind.SHIELD_CHECK -> {
            val shield = Path().apply {
                moveTo(w * 0.50f, h * 0.12f)
                lineTo(w * 0.84f, h * 0.25f)
                lineTo(w * 0.78f, h * 0.64f)
                lineTo(w * 0.50f, h * 0.88f)
                lineTo(w * 0.22f, h * 0.64f)
                lineTo(w * 0.16f, h * 0.25f)
                close()
            }
            drawPath(shield, color = tint, style = Stroke(width = stroke, join = StrokeJoin.Round))
            val check = Path().apply {
                moveTo(w * 0.34f, h * 0.50f)
                lineTo(w * 0.46f, h * 0.62f)
                lineTo(w * 0.68f, h * 0.38f)
            }
            drawPath(check, color = tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        KonvoxIconKind.GOOGLE_G -> {
            drawArc(
                color = tint,
                startAngle = 35f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(w * 0.18f, h * 0.18f),
                size = Size(w * 0.64f, h * 0.64f),
                style = Stroke(width = stroke * 1.15f, cap = StrokeCap.Round)
            )
            drawLine(tint, Offset(w * 0.52f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), strokeWidth = stroke * 1.15f, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.82f, h * 0.50f), Offset(w * 0.82f, h * 0.66f), strokeWidth = stroke * 1.15f, cap = StrokeCap.Round)
        }

        KonvoxIconKind.CLOUD_SYNC -> {
            drawArc(
                color = tint,
                startAngle = 175f,
                sweepAngle = 190f,
                useCenter = false,
                topLeft = Offset(w * 0.20f, h * 0.24f),
                size = Size(w * 0.56f, h * 0.44f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawLine(tint, Offset(w * 0.22f, h * 0.68f), Offset(w * 0.78f, h * 0.68f), strokeWidth = stroke, cap = StrokeCap.Round)
        }

        KonvoxIconKind.CLOSE_X -> {
            drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}
