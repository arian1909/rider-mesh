package id.touring.ridermesh.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Custom KONVOX hexagonal crest featuring the signature X/Y dual-read ambigram.
 */
@Composable
fun KonvoxBrandMark(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val p = LocalRiderPalette.current
    val primaryArm = if (p.isDark) Color(0xFFEDF1F7) else Color(0xFFF3F6FA)
    val secondarySpur = if (p.isDark) Color(0xFF8C97A8) else Color(0xFFAEB7C4)
    val shieldFillTop = if (p.isDark) Color(0xFF232833) else Color(0xFF282E3A)
    val shieldFillBottom = if (p.isDark) Color(0xFF101319) else Color(0xFF12161D)
    val shieldStroke = if (p.isDark) Color(0xFF6B778A) else Color(0xFF556072)
    val beaconGreen = p.liveTactical

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        val hex = Path().apply {
            moveTo(w * 0.50f, h * 0.05f)
            lineTo(w * 0.91f, h * 0.27f)
            lineTo(w * 0.91f, h * 0.73f)
            lineTo(w * 0.50f, h * 0.95f)
            lineTo(w * 0.09f, h * 0.73f)
            lineTo(w * 0.09f, h * 0.27f)
            close()
        }
        drawPath(
            path = hex,
            brush = Brush.verticalGradient(listOf(shieldFillTop, shieldFillBottom))
        )
        drawPath(
            path = hex,
            color = shieldStroke,
            style = Stroke(width = w * 0.048f, join = StrokeJoin.Miter)
        )

        val strokeMain = w * 0.105f
        val strokeSpur = w * 0.09f

        // Upper converging Y fork -> reads as KONVOY
        drawLine(
            color = primaryArm,
            start = Offset(w * 0.27f, h * 0.28f),
            end = Offset(w * 0.50f, h * 0.52f),
            strokeWidth = strokeMain,
            cap = StrokeCap.Round
        )
        drawLine(
            color = primaryArm,
            start = Offset(w * 0.73f, h * 0.28f),
            end = Offset(w * 0.50f, h * 0.52f),
            strokeWidth = strokeMain,
            cap = StrokeCap.Round
        )
        drawLine(
            color = primaryArm.copy(alpha = 0.92f),
            start = Offset(w * 0.50f, h * 0.52f),
            end = Offset(w * 0.50f, h * 0.80f),
            strokeWidth = strokeMain,
            cap = StrokeCap.Round
        )

        // Precision-gapped lower spurs forming the X dual-ambigram -> reads as KONVOX
        drawLine(
            color = secondarySpur,
            start = Offset(w * 0.58f, h * 0.59f),
            end = Offset(w * 0.73f, h * 0.76f),
            strokeWidth = strokeSpur,
            cap = StrokeCap.Round
        )
        drawLine(
            color = secondarySpur.copy(alpha = 0.65f),
            start = Offset(w * 0.42f, h * 0.59f),
            end = Offset(w * 0.27f, h * 0.76f),
            strokeWidth = strokeSpur * 0.85f,
            cap = StrokeCap.Round
        )

        // Leader telemetry beacon
        drawCircle(
            color = beaconGreen,
            radius = w * 0.055f,
            center = Offset(w * 0.50f, h * 0.23f)
        )
    }
}

/**
 * Geometric KONVO + custom vector X/Y ambigram glyph (reads both KONVOX and KONVOY).
 */
@Composable
fun KonvoxWordmark(
    fontSize: TextUnit = 21.sp,
    color: Color = LocalRiderPalette.current.textPrimary,
    spurColor: Color = LocalRiderPalette.current.accentSilver,
    modifier: Modifier = Modifier
) {
    val glyphDp = (fontSize.value * 0.88f).dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "KONVO",
            color = color,
            fontSize = fontSize,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.6.sp
        )
        Spacer(Modifier.width(1.dp))
        Canvas(modifier = Modifier.size(glyphDp)) {
            val w = size.width
            val h = size.height
            val mainStroke = w * 0.16f
            val spurStroke = w * 0.135f
            // Bold Y silhouette
            drawLine(
                color = color,
                start = Offset(w * 0.14f, h * 0.14f),
                end = Offset(w * 0.50f, h * 0.52f),
                strokeWidth = mainStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(w * 0.86f, h * 0.14f),
                end = Offset(w * 0.50f, h * 0.52f),
                strokeWidth = mainStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(w * 0.50f, h * 0.52f),
                end = Offset(w * 0.50f, h * 0.90f),
                strokeWidth = mainStroke,
                cap = StrokeCap.Round
            )
            // Tactical X lower-diagonal spurs
            drawLine(
                color = spurColor,
                start = Offset(w * 0.62f, h * 0.61f),
                end = Offset(w * 0.86f, h * 0.88f),
                strokeWidth = spurStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = spurColor.copy(alpha = 0.55f),
                start = Offset(w * 0.38f, h * 0.61f),
                end = Offset(w * 0.14f, h * 0.88f),
                strokeWidth = spurStroke * 0.8f,
                cap = StrokeCap.Round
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
