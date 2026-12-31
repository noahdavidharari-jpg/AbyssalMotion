package app.absentmotion.ui.editor

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object SelectionIcons {
    val Cancel = app.absentmotion.ui.duoIcon("Cancel selection", "", "M205.66,194.34a8,8,0,0,1-11.32,11.32L128,139.31,61.66,205.66a8,8,0,0,1-11.32-11.32L116.69,128,50.34,61.66A8,8,0,0,1,61.66,50.34L128,116.69l66.34-66.35a8,8,0,0,1,11.32,11.32L139.31,128Z", ink = Color.White)
    val Next = app.absentmotion.ui.duoIcon("Alignment options", "", "M181.66,133.66l-80,80a8,8,0,0,1-11.32-11.32L164.69,128,90.34,53.66a8,8,0,0,1,11.32-11.32l80,80A8,8,0,0,1,181.66,133.66Z", ink = Color.White)
    val Previous = app.absentmotion.ui.duoIcon("Group options", "", "M165.66,202.34a8,8,0,0,1-11.32,11.32l-80-80a8,8,0,0,1,0-11.32l80-80a8,8,0,0,1,11.32,11.32L91.31,128Z", ink = Color.White)
    val Group = app.absentmotion.ui.duoIcon("Group", "M216,48V80a8,8,0,0,1-8,8H176a8,8,0,0,1-8-8V48a8,8,0,0,1,8-8h32A8,8,0,0,1,216,48ZM80,40H48a8,8,0,0,0-8,8V80a8,8,0,0,0,8,8H80a8,8,0,0,0,8-8V48A8,8,0,0,0,80,40ZM208,168H176a8,8,0,0,0-8,8v32a8,8,0,0,0,8,8h32a8,8,0,0,0,8-8V176A8,8,0,0,0,208,168ZM80,168H48a8,8,0,0,0-8,8v32a8,8,0,0,0,8,8H80a8,8,0,0,0,8-8V176A8,8,0,0,0,80,168Z", "M208,96a16,16,0,0,0,16-16V48a16,16,0,0,0-16-16H176a16,16,0,0,0-16,16v8H96V48A16,16,0,0,0,80,32H48A16,16,0,0,0,32,48V80A16,16,0,0,0,48,96h8v64H48a16,16,0,0,0-16,16v32a16,16,0,0,0,16,16H80a16,16,0,0,0,16-16v-8h64v8a16,16,0,0,0,16,16h32a16,16,0,0,0,16-16V176a16,16,0,0,0-16-16h-8V96ZM176,48h32V80H176ZM48,48H80V63.9a.51.51,0,0,0,0,.2V80H48ZM80,208H48V176H80v15.9a.51.51,0,0,0,0,.2V208Zm128,0H176V176h32Zm-24-48h-8a16,16,0,0,0-16,16v8H96v-8a16,16,0,0,0-16-16H72V96h8A16,16,0,0,0,96,80V72h64v8a16,16,0,0,0,16,16h8Z", ink = Color.White)
    val Mask = app.absentmotion.ui.duoIcon("Group and mask", "M232,160a72,72,0,0,1-143.6,7.6h0a73.37,73.37,0,0,0,7.6.4,72,72,0,0,0,72-72,73.37,73.37,0,0,0-.4-7.6h0A72,72,0,0,1,232,160Z", "M174.63,81.35a80,80,0,1,0-93.28,93.28,80,80,0,1,0,93.28-93.28ZM32,96a64,64,0,1,1,64,64A64.07,64.07,0,0,1,32,96ZM160,224A63.81,63.81,0,0,1,98,176,80.07,80.07,0,0,0,176,98,64,64,0,0,1,160,224Z", ink = Color.White)
    val Exclude = app.absentmotion.ui.duoIcon("Group and exclude", "M88,160a73.37,73.37,0,0,0,.4,7.6,72,72,0,1,1,79.2-79.2A73.37,73.37,0,0,0,160,88,72,72,0,0,0,88,160Zm79.6-71.6A73.37,73.37,0,0,1,168,96a72,72,0,0,1-72,72,73.37,73.37,0,0,1-7.6-.4,72,72,0,1,0,79.2-79.2Z", "M174.63,81.37a80,80,0,1,0-93.26,93.26,80,80,0,1,0,93.26-93.26ZM32,96a64,64,0,0,1,126-16A80.08,80.08,0,0,0,80.05,158,64.11,64.11,0,0,1,32,96Zm128,0a64.07,64.07,0,0,1-64,64A64.07,64.07,0,0,1,160,96Zm0,128A64.11,64.11,0,0,1,98,176,80.08,80.08,0,0,0,176,98,64,64,0,0,1,160,224Z", ink = Color.White)
    val ToProject = app.absentmotion.ui.duoIcon("Back to the project", "", "M205.66,202.34a8,8,0,0,1-11.32,11.32l-80-80a8,8,0,0,1,0-11.32l80-80a8,8,0,0,1,11.32,11.32L131.31,128ZM51.31,128l74.35-74.34a8,8,0,0,0-11.32-11.32l-80,80a8,8,0,0,0,0,11.32l80,80a8,8,0,0,0,11.32-11.32Z", ink = Color.White)
    val EnterGroup = app.absentmotion.ui.duoIcon("Edit group", "M200,40V216H40a16,16,0,0,1-16-16V56A16,16,0,0,1,40,40Z", "M141.66,133.66l-40,40a8,8,0,0,1-11.32-11.32L116.69,136H24a8,8,0,0,1,0-16h92.69L90.34,93.66a8,8,0,0,1,11.32-11.32l40,40A8,8,0,0,1,141.66,133.66ZM200,32H136a8,8,0,0,0,0,16h56V208H136a8,8,0,0,0,0,16h64a8,8,0,0,0,8-8V40A8,8,0,0,0,200,32Z", ink = Color.White)
    val Align = listOf(
        line("Align left", "M8 14L13 14A2 2 0 0 1 15 16L15 18A2 2 0 0 1 13 20L8 20A2 2 0 0 1 6 18L6 16A2 2 0 0 1 8 14ZM8 4L20 4A2 2 0 0 1 22 6L22 8A2 2 0 0 1 20 10L8 10" +
            "A2 2 0 0 1 6 8L6 6A2 2 0 0 1 8 4ZM2 2L2 22"),
        line("Align centre", "M12 2L12 22M8 10L4 10A2 2 0 0 1 2 8L2 6C2 4.9 2.9 4 4 4L8 4M16 10L20 10A2 2 0 0 0 22 8L22 6A2 2 0 0 0 20 4L16 4M8 20L7 20A2 2 0 0 1 5 18L5 16" +
            "C5 14.9 5.9 14 7 14L8 14M16 14L17 14A2 2 0 0 1 19 16L19 18A2 2 0 0 1 17 20L16 20"),
        line("Align right", "M4 4L16 4A2 2 0 0 1 18 6L18 8A2 2 0 0 1 16 10L4 10A2 2 0 0 1 2 8L2 6A2 2 0 0 1 4 4ZM11 14L16 14A2 2 0 0 1 18 16L18 18A2 2 0 0 1 16 20L11 20" +
            "A2 2 0 0 1 9 18L9 16A2 2 0 0 1 11 14ZM22 22L22 2"),
        line("Align top", "M6 6L8 6A2 2 0 0 1 10 8L10 20A2 2 0 0 1 8 22L6 22A2 2 0 0 1 4 20L4 8A2 2 0 0 1 6 6ZM16 6L18 6A2 2 0 0 1 20 8L20 13A2 2 0 0 1 18 15L16 15" +
            "A2 2 0 0 1 14 13L14 8A2 2 0 0 1 16 6ZM22 2L2 2"),
        line("Align middle", "M2 12L22 12M10 16L10 20A2 2 0 0 1 8 22L6 22A2 2 0 0 1 4 20L4 16M10 8L10 4A2 2 0 0 0 8 2L6 2A2 2 0 0 0 4 4L4 8M20 16L20 17A2 2 0 0 1 18 19L16 19" +
            "A2 2 0 0 1 14 17L14 16M14 8L14 7C14 5.9 14.9 5 16 5L18 5A2 2 0 0 1 20 7L20 8"),
        line("Align bottom", "M6 2L8 2A2 2 0 0 1 10 4L10 16A2 2 0 0 1 8 18L6 18A2 2 0 0 1 4 16L4 4A2 2 0 0 1 6 2ZM16 9L18 9A2 2 0 0 1 20 11L20 16A2 2 0 0 1 18 18L16 18" +
            "A2 2 0 0 1 14 16L14 11A2 2 0 0 1 16 9ZM22 22L2 22"),
    )
    val DistributeHorizontal = line("Distribute horizontally", "M5 5L7 5A2 2 0 0 1 9 7L9 17A2 2 0 0 1 7 19L5 19A2 2 0 0 1 3 17L3 7A2 2 0 0 1 5 5ZM17 7L19 7A2 2 0 0 1 21 9L21 15A2 2 0 0 1 19 17L17 17A2 2 0 0 1 15 15" +
            "L15 9A2 2 0 0 1 17 7ZM3 2L3 22M21 2L21 22")
    val DistributeVertical = line("Distribute vertically", "M7 15L17 15A2 2 0 0 1 19 17L19 19A2 2 0 0 1 17 21L7 21A2 2 0 0 1 5 19L5 17A2 2 0 0 1 7 15ZM9 3L15 3A2 2 0 0 1 17 5L17 7A2 2 0 0 1 15 9L9 9" +
            "A2 2 0 0 1 7 7L7 5A2 2 0 0 1 9 3ZM2 21L22 21M2 3L22 3")
    val SameTime = line("At the same time", "M4.3 3.5L19.7 3.5A1.3 1.3 0 0 1 21 4.8L21 6.2A1.3 1.3 0 0 1 19.7 7.5L4.3 7.5A1.3 1.3 0 0 1 3 6.2L3 4.8A1.3 1.3 0 0 1 4.3 3.5Z" +
            "M4.3 10L13.7 10A1.3 1.3 0 0 1 15 11.3L15 12.7A1.3 1.3 0 0 1 13.7 14L4.3 14A1.3 1.3 0 0 1 3 12.7L3 11.3A1.3 1.3 0 0 1 4.3 10Z" +
            "M4.3 16.5L8.7 16.5A1.3 1.3 0 0 1 10 17.8L10 19.2A1.3 1.3 0 0 1 8.7 20.5L4.3 20.5A1.3 1.3 0 0 1 3 19.2L3 17.8A1.3 1.3 0 0 1 4.3 16.5Z")
    val InARow = line("One after another", "M3.3 16.5L7.4 16.5A1.3 1.3 0 0 1 8.7 17.8L8.7 19.2A1.3 1.3 0 0 1 7.4 20.5L3.3 20.5A1.3 1.3 0 0 1 2 19.2L2 17.8A1.3 1.3 0 0 1 3.3 16.5Z" +
            "M10 10L14 10A1.3 1.3 0 0 1 15.3 11.3L15.3 12.7A1.3 1.3 0 0 1 14 14L10 14A1.3 1.3 0 0 1 8.7 12.7L8.7 11.3A1.3 1.3 0 0 1 10 10Z" +
            "M16.6 3.5L20.7 3.5A1.3 1.3 0 0 1 22 4.8L22 6.2A1.3 1.3 0 0 1 20.7 7.5L16.6 7.5A1.3 1.3 0 0 1 15.3 6.2L15.3 4.8A1.3 1.3 0 0 1 16.6 3.5Z")
}

private fun line(name: String, path: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    addPath(addPathNodes(path), stroke = SolidColor(Color.White), strokeLineWidth = 1.3f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
}.build()
