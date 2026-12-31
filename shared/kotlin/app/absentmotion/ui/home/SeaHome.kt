package app.absentmotion.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.library.ProjectInfo
import app.absentmotion.ui.editor.ChromeIcons
import app.absentmotion.ui.theme.Am
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun SeaBackdrop() {
    val base = Am.HomeBg
    val near = Am.HomeAccent
    val far = Am.Cool
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val reach = 300.dp.toPx().coerceAtMost(size.height * 0.5f)
        val glow = Brush.verticalGradient(listOf(near.copy(alpha = 0.30f), far.copy(alpha = 0.14f), base.copy(alpha = 0f)), 0f, reach)
        val waves = List(3) { layer ->
            Path().apply {
                val top = 86.dp.toPx() + layer * 40.dp.toPx()
                val high = (15f - layer * 2f).dp.toPx()
                val turns = 1.1f + layer * 0.45f
                moveTo(0f, 0f)
                for (i in 0..48) {
                    val x = i / 48f
                    lineTo(x * size.width, top + high * (sin((x * turns + layer * 0.37f) * 2f * PI.toFloat()) + 0.35f * sin((x * turns * 2.3f + layer) * 2f * PI.toFloat())))
                }
                lineTo(size.width, 0f)
                close()
            }
        }
        onDrawBehind {
            drawRect(glow)
            waves.forEachIndexed { layer, wave -> drawPath(wave, (if (layer % 2 == 0) near else far).copy(alpha = 0.075f)) }
        }
    })
}

@Composable
internal fun ContinueCard(info: ProjectInfo, picture: ImageBitmap?, modifier: Modifier, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier.fillMaxWidth().aspectRatio(2.1f).clip(shape)
            .background(Brush.linearGradient(listOf(Am.CoolDeep, Am.AccentDeep), Offset.Zero, Offset.Infinite))
            .border(1.dp, Am.HomeLine, shape)
            .clickable(role = Role.Button, onClick = onOpen),
    ) {
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x1A020A12), Color(0xE6020A12)))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 86.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.home_continue), color = Am.AccentLit, fontSize = 12.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(info.title, color = Color.White, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${duration(info.durationMs)} · ${info.width} × ${info.height} · ${info.fps} fps",
                color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp).background(Am.Accent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(ChromeIcons.Play, null, Modifier.size(24.dp), tint = Am.OnAccent)
        }
    }
}
