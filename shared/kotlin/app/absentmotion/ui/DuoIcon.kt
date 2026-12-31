package app.absentmotion.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

private const val Grid = 256f
private const val BaseAlpha = 0.24f

internal fun duoIcon(
    name: String, base: String, line: String, width: Float = 24f, height: Float = 24f, viewHeight: Float = Grid,
    mirror: Boolean = false, ink: Color = Color.Black,
): ImageVector = ImageVector.Builder(name, width.dp, height.dp, Grid, viewHeight, autoMirror = mirror).apply {
    group(translationY = (viewHeight - Grid) / 2f) {
        if (base.isNotEmpty()) addPath(addPathNodes(base), fill = SolidColor(ink), fillAlpha = BaseAlpha)
        addPath(addPathNodes(line), fill = SolidColor(ink))
    }
}.build()
