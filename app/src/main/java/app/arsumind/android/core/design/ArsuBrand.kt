package app.arsumind.android.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Exact geometric A mark from build plan section 02.
 * Canvas 108 x 108 units:
 *  - A legs: M 33 73 L 54 29 L 75 73, stroke 8, round caps & joins
 *  - Crossbar: M 41 57 H 67, stroke 6, round caps
 *  - Junction: center (54, 57), outer knockout circle r=7, inner cyan circle r=4.5
 */
@Composable
fun ArsuMark(
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
    knockoutColor: Color = ArsuTheme.colors.canvas,
    strokeColor: Color = ArsuTheme.colors.primary,
    dotColor: Color = ArsuTheme.colors.cyanFocus
) {
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension / 108f
        val legs = Path().apply {
            moveTo(33f * unit, 73f * unit)
            lineTo(54f * unit, 29f * unit)
            lineTo(75f * unit, 73f * unit)
        }
        drawPath(
            path = legs,
            color = strokeColor,
            style = Stroke(width = 8f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(
            color = strokeColor,
            start = Offset(41f * unit, 57f * unit),
            end = Offset(67f * unit, 57f * unit),
            strokeWidth = 6f * unit,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = knockoutColor,
            radius = 7f * unit,
            center = Offset(54f * unit, 57f * unit)
        )
        drawCircle(
            color = dotColor,
            radius = 4.5f * unit,
            center = Offset(54f * unit, 57f * unit)
        )
    }
}

@Composable
fun ArsuWordmark(
    markSize: Dp = 32.dp,
    fontSize: TextUnit = 22.sp,
    knockoutColor: Color = ArsuTheme.colors.canvas,
    modifier: Modifier = Modifier
) {
    val colors = ArsuTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArsuMark(
            size = markSize,
            knockoutColor = knockoutColor,
            strokeColor = colors.primary,
            dotColor = colors.cyanFocus
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.primaryText, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)) {
                    append("ARSU ")
                }
                withStyle(SpanStyle(color = colors.secondaryText, fontWeight = FontWeight.Medium)) {
                    append("Mind")
                }
            },
            fontSize = fontSize
        )
    }
}
