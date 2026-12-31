package app.absentmotion.ui.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.absentmotion.ui.theme.Am

internal object TimelineIcons {
    private val made = HashMap<Pair<String, Color>, ImageVector>()

    val Eye: ImageVector get() = Am.OnDark.let { c -> made.getOrPut("Eye" to c) { duo("Eye", c, "M128,56C48,56,16,128,16,128s32,72,112,72,112-72,112-72S208,56,128,56Zm0,112a40,40,0,1,1,40-40A40,40,0,0,1,128,168Z", "M247.31,124.76c-.35-.79-8.82-19.58-27.65-38.41C194.57,61.26,162.88,48,128,48S61.43,61.26,36.34,86.35C17.51,105.18,9,124,8.69,124.76a8,8,0,0,0,0,6.5c.35.79,8.82,19.57,27.65,38.4C61.43,194.74,93.12,208,128,208s66.57-13.26,91.66-38.34c18.83-18.83,27.3-37.61,27.65-38.4A8,8,0,0,0,247.31,124.76ZM128,192c-30.78,0-57.67-11.19-79.93-33.25A133.47,133.47,0,0,1,25,128,133.33,133.33,0,0,1,48.07,97.25C70.33,75.19,97.22,64,128,64s57.67,11.19,79.93,33.25A133.46,133.46,0,0,1,231.05,128C223.84,141.46,192.43,192,128,192Zm0-112a48,48,0,1,0,48,48A48.05,48.05,0,0,0,128,80Zm0,80a32,32,0,1,1,32-32A32,32,0,0,1,128,160Z") } }

    val EyeOff: ImageVector get() = Am.OnDarkDim.let { c -> made.getOrPut("EyeOff" to c) { duo("EyeOff", c, "M128,56C48,56,16,128,16,128s32,72,112,72,112-72,112-72S208,56,128,56Zm0,112a40,40,0,1,1,40-40A40,40,0,0,1,128,168Z", "M53.92,34.62A8,8,0,1,0,42.08,45.38L61.32,66.55C25,88.84,9.38,123.2,8.69,124.76a8,8,0,0,0,0,6.5c.35.79,8.82,19.57,27.65,38.4C61.43,194.74,93.12,208,128,208a127.11,127.11,0,0,0,52.07-10.83l22,24.21a8,8,0,1,0,11.84-10.76Zm47.33,75.84,41.67,45.85a32,32,0,0,1-41.67-45.85ZM128,192c-30.78,0-57.67-11.19-79.93-33.25A133.16,133.16,0,0,1,25,128c4.69-8.79,19.66-33.39,47.35-49.38l18,19.75a48,48,0,0,0,63.66,70l14.73,16.2A112,112,0,0,1,128,192Zm6-95.43a8,8,0,0,1,3-15.72,48.16,48.16,0,0,1,38.77,42.64,8,8,0,0,1-7.22,8.71,6.39,6.39,0,0,1-.75,0,8,8,0,0,1-8-7.26A32.09,32.09,0,0,0,134,96.57Zm113.28,34.69c-.42.94-10.55,23.37-33.36,43.8a8,8,0,1,1-10.67-11.92A132.77,132.77,0,0,0,231.05,128a133.15,133.15,0,0,0-23.12-30.77C185.67,75.19,158.78,64,128,64a118.37,118.37,0,0,0-19.36,1.57A8,8,0,1,1,106,49.79,134,134,0,0,1,128,48c34.88,0,66.57,13.26,91.66,38.35,18.83,18.83,27.3,37.62,27.65,38.41A8,8,0,0,1,247.31,131.26Z") } }

    private val timingLockPath = "M4.3 11.5L11.7 11.5A1.3 1.3 0 0 1 13 12.8L13 18.7A1.3 1.3 0 0 1 11.7 20L4.3 20A1.3 1.3 0 0 1 3 18.7L3 12.8A1.3 1.3 0 0 1 4.3 11.5Z" +
            "M5.5 11.5L5.5 8.5A2.5 2.5 0 0 1 10.5 8.5L10.5 11.5M14.6 16.5A4.2 4.2 0 1 0 23 16.5A4.2 4.2 0 1 0 14.6 16.5ZM18.8 14.4L18.8 16.5L20.2 17.4"

    val LockOpen: ImageVector get() = Am.OnDarkDim.copy(alpha = 0.45f).let { c -> made.getOrPut("LockOpen" to c) { app.absentmotion.ui.duoIcon("LockOpen", "M216,96V208a8,8,0,0,1-8,8H48a8,8,0,0,1-8-8V96a8,8,0,0,1,8-8H208A8,8,0,0,1,216,96Z", "M208,80H96V56a32,32,0,0,1,32-32c15.37,0,29.2,11,32.16,25.59a8,8,0,0,0,15.68-3.18C171.32,24.15,151.2,8,128,8A48.05,48.05,0,0,0,80,56V80H48A16,16,0,0,0,32,96V208a16,16,0,0,0,16,16H208a16,16,0,0,0,16-16V96A16,16,0,0,0,208,80Zm0,128H48V96H208V208Z", width = 18f, height = 18f, ink = c) } }

    val Lock: ImageVector get() = Am.OnDark.let { c -> made.getOrPut("Lock" to c) { app.absentmotion.ui.duoIcon("Lock", "M216,96V208a8,8,0,0,1-8,8H48a8,8,0,0,1-8-8V96a8,8,0,0,1,8-8H208A8,8,0,0,1,216,96Z", "M208,80H176V56a48,48,0,0,0-96,0V80H48A16,16,0,0,0,32,96V208a16,16,0,0,0,16,16H208a16,16,0,0,0,16-16V96A16,16,0,0,0,208,80ZM96,56a32,32,0,0,1,64,0V80H96ZM208,208H48V96H208V208Z", width = 18f, height = 18f, ink = c) } }

    val LockTiming: ImageVector get() = Am.OnDark.let { c -> made.getOrPut("LockTiming" to c) { padlock("LockTiming", c, timingLockPath) } }
}

private fun padlock(name: String, color: Color, path: String): ImageVector =
    ImageVector.Builder(name, 18.dp, 18.dp, 24f, 24f).apply {
        addPath(
            addPathNodes(path), stroke = SolidColor(color), strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        )
    }.build()

private fun duo(name: String, color: Color, base: String, line: String): ImageVector =
    app.absentmotion.ui.duoIcon(name, base, line, width = 20f, height = 15f, viewHeight = 192f, ink = color)
