package app.absentmotion.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object AudioIcons {
    val Speaker = app.absentmotion.ui.duoIcon("Speaker", "M80,88v80H32a8,8,0,0,1-8-8V96a8,8,0,0,1,8-8Z", "M155.51,24.81a8,8,0,0,0-8.42.88L77.25,80H32A16,16,0,0,0,16,96v64a16,16,0,0,0,16,16H77.25l69.84,54.31A8,8,0,0,0,160,224V32A8,8,0,0,0,155.51,24.81ZM32,96H72v64H32ZM144,207.64,88,164.09V91.91l56-43.55Zm54-106.08a40,40,0,0,1,0,52.88,8,8,0,0,1-12-10.58,24,24,0,0,0,0-31.72,8,8,0,0,1,12-10.58ZM248,128a79.9,79.9,0,0,1-20.37,53.34,8,8,0,0,1-11.92-10.67,64,64,0,0,0,0-85.33,8,8,0,1,1,11.92-10.67A79.83,79.83,0,0,1,248,128Z", width = 32f, height = 32f)

    val Note = icon("Note", 16.dp, 16.dp * 40f / 36f, 24f, 24f * 40f / 36f, 2f, "M21 17.333L21 4.333A1 1 0 0 0 19.72 3.373L9.72 6.29A1 1 0 0 0 9 7.25L9 20.333M15 17.333A3 3 0 1 0 21 17.333A3 3 0 1 0 15 17.333ZM3 20.333" +
            "A3 3 0 1 0 9 20.333A3 3 0 1 0 3 20.333Z")

    val Level = icon("Level", 15.dp, 12.dp, 24f, 19.2f, 2f, "M11 2.302A0.705 0.705 0 0 0 9.797 1.804L6.413 5.187A1.4 1.4 0 0 1 5.416 5.6L3 5.6A1 1 0 0 0 2 6.6L2 12.6A1 1 0 0 0 3 13.6L5.416 13.6" +
            "A1.4 1.4 0 0 1 6.413 14.013L9.796 17.397A0.705 0.705 0 0 0 11 16.898ZM16 6.6A5 5 0 0 1 16 12.6M19.364 15.964A9 9 0 0 0 19.364 3.236")

    val Beat = app.absentmotion.ui.duoIcon("Beat", "M232,64V192H24V80A16,16,0,0,1,40,64Z", "M80,96a8,8,0,0,1-8,8H24a8,8,0,0,1,0-16H72A8,8,0,0,1,80,96Zm-8,24H24a8,8,0,0,0,0,16H72a8,8,0,0,0,0-16Zm0,32H24a8,8,0,0,0,0,16H72a8,8,0,0,0,0-16Zm0,32H24a8,8,0,0,0,0,16H72a8,8,0,0,0,0-16Zm80-64H104a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16Zm0,32H104a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16Zm0,32H104a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16Zm80-96H184a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16ZM184,72h48a8,8,0,0,0,0-16H184a8,8,0,0,0,0,16Zm48,48H184a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16Zm0,32H184a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16Zm0,32H184a8,8,0,0,0,0,16h48a8,8,0,0,0,0-16Z", width = 16f, height = 16f)
    val BeatMarker = app.absentmotion.ui.duoIcon("BeatMarker", "M192,48V224l-64-40L64,224V48a8,8,0,0,1,8-8H184A8,8,0,0,1,192,48Z", "M184,32H72A16,16,0,0,0,56,48V224a8,8,0,0,0,12.24,6.78L128,193.43l59.77,37.35A8,8,0,0,0,200,224V48A16,16,0,0,0,184,32Zm0,177.57-51.77-32.35a8,8,0,0,0-8.48,0L72,209.57V48H184Z", width = 16f, height = 16f)

    private fun icon(name: String, width: Dp, height: Dp, vw: Float, vh: Float, stroke: Float, path: String): ImageVector =
        ImageVector.Builder(name, width, height, vw, vh).apply {
            addPath(
                addPathNodes(path), pathFillType = PathFillType.EvenOdd, stroke = SolidColor(Color.Black), strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
}
