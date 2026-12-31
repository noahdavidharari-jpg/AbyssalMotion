package app.absentmotion.ui.adaptive

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.absentmotion.ui.editor.LocalWide
import app.absentmotion.ui.theme.windowFadeIn

class AdaptiveSpace(val width: Dp, val height: Dp) {
    val landscape: Boolean get() = width > height
    val wide: Boolean get() = width >= WideFrom
    val columns: Int get() = ((width + Gap) / (ColumnMin + Gap)).toInt().coerceIn(1, 3)
}

val LocalAdaptiveSpace = staticCompositionLocalOf<AdaptiveSpace?> { null }

val WideFrom = 720.dp
private val ColumnMin = 340.dp
private val Gap = 24.dp
private val CardMaxWidth = 1100.dp
private val CardMaxHeight = 800.dp

fun adaptiveWindowSize(width: Dp, height: Dp): DpSize = DpSize(minOf(width, CardMaxWidth), minOf(height, CardMaxHeight))

@Composable
fun AdaptiveWindow(content: @Composable () -> Unit) {
    AdaptiveWindow(CardMaxWidth, CardMaxHeight, content = content)
}

@Composable
internal fun Modifier.scrimTap(onTap: () -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectTapGestures(onLongPress = {}) { if (app.absentmotion.ui.theme.Scrims.closes) tap() } }
}

@Composable
fun AdaptiveWindow(maxCardWidth: Dp, maxCardHeight: Dp, heightRatio: Float? = null, corner: Dp = 16.dp, onDismiss: (() -> Unit)? = null, dim: Float = 0.6f, content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().windowFadeIn().background(Color.Black.copy(alpha = dim))
            .then(if (onDismiss != null) Modifier.scrimTap(onDismiss) else Modifier.pointerInput(Unit) { detectTapGestures { } })
            .systemBarsPadding().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val width = minOf(maxWidth, maxCardWidth)
        val height = minOf(maxHeight, maxCardHeight, heightRatio?.let { width * it } ?: maxCardHeight)
        Box(
            Modifier.size(width, height).shadow(24.dp, RoundedCornerShape(corner)).clip(RoundedCornerShape(corner))
                .then(if (onDismiss != null) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier),
        ) {
            CompositionLocalProvider(LocalWide provides false, LocalAdaptiveSpace provides AdaptiveSpace(width, height)) { content() }
        }
    }
}

private val LogoSea = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF0E5E86), Color(0xFF072E4F), Color(0xFF01060C)))

internal const val LOGO_PEAK = "M34,72 L54,32 L74,72"
internal const val LOGO_WAVE = "M44.5,62 C47.5,57.5 51,57.5 54,61 C57,64.5 60.5,64.5 63.5,60"
internal const val LOGO_LIGHT = "M50.4,75 a3.6,3.6 0 1 0 7.2,0 a3.6,3.6 0 1 0 -7.2,0 z"

internal val LogoMark: ImageVector = ImageVector.Builder("AbyssalMotionLogo", 108.dp, 108.dp, 108f, 108f).apply {
    addPath(addPathNodes(LOGO_PEAK), stroke = SolidColor(Color(0xFFEAF6FB)), strokeLineWidth = 7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round)
    addPath(addPathNodes(LOGO_WAVE), stroke = SolidColor(Color(0xFF2FE0C8)), strokeLineWidth = 5.5f, strokeLineCap = StrokeCap.Round)
    addPath(addPathNodes(LOGO_LIGHT), fill = SolidColor(Color(0xFF9FE8FF)))
}.build()

@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(LogoSea)) {
        Image(LogoMark, null, Modifier.fillMaxSize())
    }
}

@Composable
fun adaptiveWindowIsWide(): Boolean {
    val screen = LocalConfiguration.current
    return screen.screenWidthDp > screen.screenHeightDp && screen.screenWidthDp.dp - 48.dp >= WideFrom
}
