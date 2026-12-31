package app.absentmotion.model

import androidx.annotation.StringRes
import app.absentmotion.R
import app.absentmotion.i18n.UiText
import app.absentmotion.i18n.txt
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class MotionSlot(val xml: String, val attr: String) { In("in", "genIn"), Out("out", "genOut"), Loop("loop", "genLoop") }

data class MotionRecord(val transition: Boolean, val id: String, val ms: Int, val extend: Int = 0, val shift: Int = 0, val partner: Long = 0) {
    override fun toString(): String = if (transition) "t $id $ms $extend $shift $partner" else "a $id $ms"

    companion object {
        fun parse(text: String?): MotionRecord? {
            val p = text?.trim()?.split(Regex("\\s+")) ?: return null
            val ms = p.getOrNull(2)?.toIntOrNull() ?: return null
            return when (p[0]) {
                "a" -> MotionRecord(false, p[1], ms)
                "t" -> MotionRecord(true, p[1], ms, p.getOrNull(3)?.toIntOrNull() ?: 0, p.getOrNull(4)?.toIntOrNull() ?: 0, p.getOrNull(5)?.toLongOrNull() ?: 0)
                else -> null
            }
        }
    }
}

fun Layer.motion(slot: MotionSlot): MotionRecord? = MotionRecord.parse(node[slot.attr])

class Look(val prop: String, val away: (rest: FloatArray, w: Float, h: Float, sign: Float) -> FloatArray)

class Fx(val id: String, val keyed: Map<String, Pair<Float, Float>>, val fixed: Map<String, String> = emptyMap())

enum class MotionCategory(@StringRes val label: Int) {
    Basic(R.string.animation_category_basic),
    Bounce(R.string.animation_category_bounce),
    Shake(R.string.animation_category_shake),
    Aggressive(R.string.animation_category_aggressive),
    Glitch(R.string.animation_category_glitch),
    ThreeD(R.string.animation_category_3d),
    Blur(R.string.animation_category_blur),
    Light(R.string.animation_category_light),
    Warp(R.string.animation_category_warp),
    Reveal(R.string.animation_category_reveal),
}

class Motion(
    val id: String,
    @StringRes val label: Int,
    val ease: Easing,
    val looks: List<Look> = emptyList(),
    val fx: List<Fx> = emptyList(),
    val category: MotionCategory = MotionCategory.Basic,
) {
    fun curve(inSide: Boolean): Easing = if (inSide) ease else ease.reversed() ?: ease
}

enum class Dir(val x: Float, val y: Float) { Left(-1f, 0f), Right(1f, 0f), Up(0f, -1f), Down(0f, 1f) }

private val EaseOut = Easing("cubicBezier", listOf(0.22f, 1f, 0.36f, 1f))
internal val EaseInOut = Easing("cubicBezier", listOf(0.42f, 0f, 0.58f, 1f))
private val Overshoot = Easing("cubicBezier", listOf(0.34f, 1.56f, 0.64f, 1f))
private val Whip = Easing("cubicBezier", listOf(0.8f, 0f, 0.2f, 1f))
private val Snap = Easing("cubicBezier", listOf(0.16f, 1f, 0.3f, 1f))
private val EaseSine = Easing("cubicBezier", listOf(0.39f, 0.575f, 0.565f, 1f))
private val Bouncy = Easing("bounce", listOf(0.4f, 0.5f))
private val Elastic = Easing("elastic", listOf(0.25f, 1f, 0.5f, 1f))

val Fade = Look("opacity") { _, _, _, _ -> floatArrayOf(0f) }
fun slide(dir: Dir) = Look("location") { r, w, h, s -> r.copyOf().also { it[0] += s * dir.x * w; it[1] += s * dir.y * h } }
fun scaled(inK: Float, outK: Float) = Look("scale") { r, _, _, s -> FloatArray(r.size) { r[it] * if (s < 0) inK else outK } }
fun turn(degrees: Float) = Look("rotation") { r, _, _, s -> floatArrayOf(r[0] + s * degrees) }
private val Drop = Look("location") { r, _, h, _ -> r.copyOf().also { it[1] -= 0.6f * h } }

private val Rise = Look("location") { r, _, h, _ -> r.copyOf().also { it[1] += 0.6f * h } }
fun drift(dir: Dir, part: Float) = Look("location") { r, w, h, s -> r.copyOf().also { it[0] += s * dir.x * w * part; it[1] += s * dir.y * h * part } }
fun diagonal(x: Float, y: Float) = Look("location") { r, w, h, s -> r.copyOf().also { it[0] += s * x * w; it[1] += s * y * h } }
fun sized(x: Float, y: Float) = Look("scale") { r, _, _, _ -> floatArrayOf(r[0] * x, r.getOrElse(1) { r[0] } * y) }

private fun number(v: Float) = formatFloats(floatArrayOf(v))
private fun overlay(color: String) = Fx("absent.solid", mapOf("amount" to (0f to 1f)), mapOf("color" to color, "blend" to number(0f)))
private val BlurFx = Fx("absent.blur", mapOf("strength" to (0f to 60f)))
private val ZoomBlurFx = Fx("absent.radialblur", mapOf("zoom" to (0f to 0.375f)))
private val MotionBlurFx = Fx("absent.motionblur", mapOf("tune" to (0f to 1.4f)))
private val SlideBlurFx = Fx("absent.directionalblur", mapOf("blurLength" to (0f to 180f)), mapOf("angle" to number(0f)))
private fun FlipFx(turn: Map<String, Pair<Float, Float>>) = Fx("absent.flip", turn, mapOf("shading" to number(0f), "shine" to number(0f)))
private val MirrorFx = Fx("absent.tiles", emptyMap(), mapOf("mirror" to "true"))
private fun shakeFx(size: Float, frequency: Float, vararg fixed: Pair<String, String>) = Fx("absent.autoshake", mapOf("magnitude" to (0f to size)), mapOf("frequency" to number(frequency)) + fixed)
private val Slam = Look("location") { r, _, h, _ -> r.copyOf().also { it[1] += 0.16f * h } }
private val Wide = Look("scale") { r, _, _, _ -> floatArrayOf(r[0] * 1.9f, r.getOrElse(1) { r[0] }) }
private val Stretch = Look("scale") { r, _, _, _ -> floatArrayOf(r[0] * 2.4f, r.getOrElse(1) { r[0] } * 0.55f) }

object Animations {
    val InOut: List<Motion> = listOf(
        Motion("fade", R.string.motion_fade, EaseOut, listOf(Fade), category = MotionCategory.Basic),
        Motion("slide-left", R.string.motion_slide_left, EaseOut, listOf(slide(Dir.Left)), category = MotionCategory.Basic),
        Motion("slide-right", R.string.motion_slide_right, EaseOut, listOf(slide(Dir.Right)), category = MotionCategory.Basic),
        Motion("slide-up", R.string.motion_slide_up, EaseOut, listOf(slide(Dir.Up)), category = MotionCategory.Basic),
        Motion("slide-down", R.string.motion_slide_down, EaseOut, listOf(slide(Dir.Down)), category = MotionCategory.Basic),
        Motion("zoom-in", R.string.motion_zoom_in, EaseOut, listOf(scaled(0.4f, 1.8f), Fade), category = MotionCategory.Basic),
        Motion("zoom-out", R.string.motion_zoom_out, EaseOut, listOf(scaled(1.8f, 0.4f), Fade), category = MotionCategory.Basic),
        Motion("pop", R.string.motion_pop, Overshoot, listOf(scaled(0.01f, 0.01f)), category = MotionCategory.Basic),
        Motion("bounce", R.string.motion_bounce, Bouncy, listOf(Drop), category = MotionCategory.Bounce),
        Motion("spin", R.string.motion_spin, EaseOut, listOf(turn(360f), scaled(0.3f, 0.3f), Fade), category = MotionCategory.Basic),
        Motion("blur", R.string.motion_blur, EaseOut, listOf(Fade), listOf(BlurFx), MotionCategory.Blur),
        Motion("x-shake", R.string.motion_x_shake, Whip, listOf(slide(Dir.Left)),
            listOf(Fx("absent.autoshake", mapOf("magnitude" to (0f to 42f)), mapOf("frequency" to number(14f), "angle" to number(0f), "slack" to number(0.15f)))), MotionCategory.Shake),
        Motion("y-shake", R.string.motion_y_shake, Whip, listOf(slide(Dir.Up)),
            listOf(Fx("absent.autoshake", mapOf("magnitude" to (0f to 42f)), mapOf("frequency" to number(14f), "angle" to number(90f), "slack" to number(0.15f)))), MotionCategory.Shake),
        Motion("twitch", R.string.motion_twitch, EaseOut, listOf(scaled(0.86f, 1.14f), turn(-6f)),
            listOf(Fx("absent.autoshake", mapOf("magnitude" to (0f to 28f)), mapOf("frequency" to number(16f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.18f)))), MotionCategory.Shake),
        Motion("hard-impact", R.string.motion_hard_impact, Overshoot, listOf(scaled(1.45f, 0.72f)),
            listOf(Fx("absent.autoshake", mapOf("magnitude" to (0f to 36f)), mapOf("frequency" to number(15f))), ZoomBlurFx), MotionCategory.Aggressive),
        Motion("flash-pop", R.string.motion_flash_pop, Overshoot, listOf(scaled(0.55f, 1.45f)),
            listOf(Fx("absent.exposure", mapOf("stops" to (0f to 2.6f)))), MotionCategory.Light),
        Motion("elastic-bounce", R.string.motion_elastic_bounce, Elastic, listOf(scaled(0.35f, 0.35f)), category = MotionCategory.Bounce),
        Motion("skew-bounce", R.string.motion_skew_bounce, Bouncy, listOf(turn(-14f), scaled(0.75f, 1.25f)), category = MotionCategory.Bounce),
        Motion("whip-zoom", R.string.motion_whip_zoom, Whip, listOf(scaled(0.25f, 2.2f)),
            listOf(ZoomBlurFx, Fx("absent.smear", mapOf("length" to (0f to 160f)), mapOf("angle" to number(0f)))), MotionCategory.Blur),
        Motion("impact-flash", R.string.motion_impact_flash, Overshoot, listOf(scaled(1.35f, 0.8f)),
            listOf(
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 40f)), mapOf("frequency" to number(14f), "angle" to number(0f), "slack" to number(0.15f))),
                Fx("absent.exposure", mapOf("stops" to (0f to 0.9f), "offset" to (0f to 0.13f)), mapOf("gamma" to number(1f))),
            ), MotionCategory.Aggressive),
        Motion("gamma-punch", R.string.motion_gamma_punch, EaseOut, listOf(scaled(1.2f, 0.85f)),
            listOf(Fx("absent.exposure", mapOf("gamma" to (1f to 2.2f), "stops" to (0f to 0.4f)), mapOf("offset" to number(0f)))), MotionCategory.Light),
        Motion("blur-zoom", R.string.motion_blur_zoom, EaseOut, listOf(scaled(0.5f, 1.6f), Fade),
            listOf(Fx("absent.blur", mapOf("strength" to (0f to 40f)))), MotionCategory.Blur),
        Motion("focus", R.string.motion_focus, EaseOut, listOf(scaled(1.08f, 1.08f)), listOf(BlurFx), MotionCategory.Blur),
        Motion("blur-slide-left", R.string.motion_blur_slide_left, Whip, listOf(slide(Dir.Left)),
            listOf(SlideBlurFx, MotionBlurFx), MotionCategory.Blur),
        Motion("blur-slide-right", R.string.motion_blur_slide_right, Whip, listOf(slide(Dir.Right)),
            listOf(SlideBlurFx, MotionBlurFx), MotionCategory.Blur),
        Motion("chroma-zoom", R.string.motion_chroma_zoom, Overshoot, listOf(scaled(0.6f, 1.5f)),
            listOf(Fx("absent.chromaticzoomblur", mapOf("amount" to (0f to 0.9f)))), MotionCategory.Blur),
        Motion("bulge-punch", R.string.motion_bulge_punch, Overshoot, listOf(scaled(0.9f, 1.1f)),
            listOf(Fx("absent.bulge", mapOf("amount" to (0f to 0.8f)), mapOf("radius" to number(2.5f)))), MotionCategory.Warp),
        Motion("spin-blur", R.string.motion_spin_blur, EaseOut, listOf(turn(180f), scaled(0.6f, 0.6f), Fade),
            listOf(Fx("absent.spinblur", mapOf("sweep" to (0f to 40f)))), MotionCategory.Blur),
        Motion("glow-burst", R.string.motion_glow_burst, EaseOut, listOf(scaled(0.8f, 1.2f), Fade),
            listOf(Fx("absent.lightglow", mapOf("intensity" to (0f to 5f)), mapOf("threshold" to number(0.3f), "blur" to number(120f)))), MotionCategory.Light),
        Motion("dark-flash", R.string.motion_dark_flash, EaseOut, emptyList(),
            listOf(Fx("absent.exposure", mapOf("stops" to (0f to -3f)), mapOf("offset" to number(0f), "gamma" to number(1f)))), MotionCategory.Light),
        Motion("rgb-shake", R.string.motion_rgb_shake, Whip, emptyList(),
            listOf(
                Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.3f))),
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 36f)), mapOf("frequency" to number(15f), "slack" to number(0.15f))),
            ), MotionCategory.Shake),
        Motion("jitter", R.string.motion_jitter, EaseOut, emptyList(),
            listOf(Fx("absent.randomjitter", mapOf("magnitude" to (0f to 40f)), mapOf("frequency" to number(30f)))), MotionCategory.Shake),
        Motion("wave", R.string.motion_wave, EaseOut, listOf(Fade),
            listOf(Fx("absent.wavewarp", mapOf("magnitude" to (0f to 18f)), mapOf("spacing" to number(40f)))), MotionCategory.Warp),
        Motion("swing", R.string.motion_swing, Elastic, listOf(turn(-18f)), listOf(MotionBlurFx), MotionCategory.Bounce),
        Motion("color-pop", R.string.motion_color_pop, EaseOut, listOf(scaled(1.1f, 0.9f)),
            listOf(Fx("absent.saturationvibrance", mapOf("saturation" to (0f to -1f)), mapOf("vibrance" to number(1f)))), MotionCategory.Light),
        Motion("regular-twitch", R.string.motion_regular_twitch, EaseOut, emptyList(),
            listOf(
                Fx("absent.randomjitter", mapOf("magnitude" to (0f to 260f)), mapOf("frequency" to number(20f), "angle" to number(45f))),
                Fx("absent.motionblur", mapOf("tune" to (0f to 0.9f))),
            ), MotionCategory.Shake),
        Motion("aggressive-twitch", R.string.motion_aggressive_twitch, Easing.Linear, emptyList(),
            listOf(
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 184f), "evolution" to (0f to 0.73f)),
                    mapOf("frequency" to number(0f), "seed" to number(0.09f), "slack" to number(1f), "pattern" to number(1f), "style" to number(1f))),
                Fx("absent.motionblur", mapOf("tune" to (0f to 2f))),
            ), MotionCategory.Aggressive),
        Motion("violent-shake", R.string.motion_violent_shake, Easing.Linear, listOf(scaled(1.25f, 1.25f)),
            listOf(
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 120f)), mapOf("frequency" to number(16f), "slack" to number(0.6f))),
                Fx("absent.motionblur", mapOf("tune" to (0f to 1.6f))),
                ZoomBlurFx,
            ), MotionCategory.Aggressive),
        Motion("glitch", R.string.motion_glitch, EaseOut, emptyList(),
            listOf(Fx("absent.glitch", mapOf("intensity" to (0f to 0.9f)), mapOf("blockHeight" to number(24f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.25f)))),
            MotionCategory.Glitch),
        Motion("rgb-glitch", R.string.motion_rgb_glitch, Whip, emptyList(),
            listOf(Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.5f))), Fx("absent.randomjitter", mapOf("magnitude" to (0f to 30f)), mapOf("frequency" to number(30f)))),
            MotionCategory.Glitch),
        Motion("pixel-glitch", R.string.motion_pixel_glitch, EaseOut, emptyList(),
            listOf(Fx("absent.pixelate", mapOf("blockSize" to (1f to 60f))), Fx("absent.glitch", mapOf("intensity" to (0f to 0.4f)), mapOf("blockHeight" to number(30f)))),
            MotionCategory.Glitch),
        Motion("block-glitch", R.string.motion_block_glitch, EaseOut, emptyList(),
            listOf(Fx("absent.blocknoise", mapOf("strength" to (0f to 0.6f)), mapOf("blockSize" to number(40f)))), MotionCategory.Glitch),
        Motion("vhs-glitch", R.string.motion_vhs_glitch, EaseOut, emptyList(),
            listOf(
                Fx("absent.vhs", mapOf("chroma" to (0f to 20f), "smear" to (0f to 6f), "scanlines" to (0f to 0.5f), "noise" to (0f to 0.6f),
                    "tracking" to (0f to 1f), "wobble" to (0f to 6f)), mapOf("headSwitch" to number(0f), "saturation" to number(1f))),
            ), MotionCategory.Glitch),
        Motion("unblur-zoom", R.string.motion_unblur_zoom, EaseOut, listOf(scaled(1.5f, 0.65f)), listOf(BlurFx), MotionCategory.Blur),
        Motion("stretch-blur", R.string.motion_stretch_blur, Whip, listOf(Stretch, Fade), listOf(SlideBlurFx), MotionCategory.Blur),
        Motion("vertical-blur", R.string.motion_vertical_blur, Whip, listOf(slide(Dir.Up)),
            listOf(Fx("absent.directionalblur", mapOf("blurLength" to (0f to 220f)), mapOf("angle" to number(90f))), MotionBlurFx), MotionCategory.Blur),
        Motion("echo", R.string.motion_echo, EaseOut, listOf(scaled(0.7f, 1.3f)),
            listOf(Fx("absent.echo", mapOf("count" to (0f to 4f)), mapOf("seconds" to number(0.06f), "alpha" to number(0.6f)))), MotionCategory.Blur),
        Motion("twirl", R.string.motion_twirl, EaseOut, listOf(Fade), listOf(Fx("absent.twirl", mapOf("strength" to (0f to 0.5f)), mapOf("radius" to number(1.2f)))),
            MotionCategory.Warp),
        Motion("flip-3d", R.string.motion_flip_3d, EaseOut, emptyList(), listOf(FlipFx(mapOf("rotY" to (0f to 90f)))), MotionCategory.ThreeD),
        Motion("flip-up-3d", R.string.motion_flip_up_3d, EaseOut, emptyList(), listOf(FlipFx(mapOf("rotX" to (0f to 90f)))), MotionCategory.ThreeD),
        Motion("swing-3d", R.string.motion_swing_3d, Overshoot, listOf(Fade), listOf(FlipFx(mapOf("rotY" to (0f to -70f)))), MotionCategory.ThreeD),
        Motion("tumble-3d", R.string.motion_tumble_3d, EaseOut, listOf(scaled(0.6f, 1.4f), Fade),
            listOf(FlipFx(mapOf("rotX" to (0f to 60f), "rotY" to (0f to 120f)))), MotionCategory.ThreeD),
        Motion("shake-3d", R.string.motion_shake_3d, Easing.Linear, emptyList(),
            listOf(
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 70f)), mapOf("frequency" to number(10f))),
                FlipFx(mapOf("rotX" to (0f to 25f), "rotY" to (0f to -35f))),
            ), MotionCategory.Shake),
        Motion("slam-shake", R.string.motion_slam_shake, Elastic, listOf(Slam),
            listOf(shakeFx(70f, 13f, "angle" to number(90f), "slack" to number(0.2f)), MirrorFx, Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.14f)))), MotionCategory.Aggressive),
        Motion("zoom-shake", R.string.motion_zoom_shake, Overshoot, listOf(scaled(1.28f, 1.28f)),
            listOf(shakeFx(16f, 16f), MirrorFx, ZoomBlurFx), MotionCategory.Shake),
        Motion("smooth-shake", R.string.motion_smooth_shake, EaseOut, emptyList(),
            listOf(shakeFx(90f, 3f, "slack" to number(0.8f)), MirrorFx, MotionBlurFx), MotionCategory.Shake),
        Motion("side-shake", R.string.motion_side_shake, EaseOut, emptyList(),
            listOf(shakeFx(150f, 9f, "angle" to number(0f), "slack" to number(0f)), MirrorFx, SlideBlurFx), MotionCategory.Shake),
        Motion("bounce-shake", R.string.motion_bounce_shake, EaseOut, emptyList(),
            listOf(shakeFx(130f, 7f, "angle" to number(90f), "slack" to number(0f)), MirrorFx, Fx("absent.directionalblur", mapOf("blurLength" to (0f to 90f)), mapOf("angle" to number(90f)))), MotionCategory.Shake),
        Motion("depth-shake", R.string.motion_depth_shake, EaseOut, emptyList(),
            listOf(Fx("absent.autoshake", mapOf("magnitude" to (0f to 20f), "zshake" to (0f to 260f)), mapOf("frequency" to number(9f))), MirrorFx, ZoomBlurFx), MotionCategory.Shake),
        Motion("tilt-impact", R.string.motion_tilt_impact, Elastic, listOf(turn(-11f), scaled(1.14f, 1.14f)),
            listOf(MirrorFx, Fx("absent.spinblur", mapOf("sweep" to (0f to 6f)))), MotionCategory.Aggressive),
        Motion("stutter", R.string.motion_stutter, Easing.Linear, listOf(scaled(1.06f, 1.06f)),
            listOf(Fx("absent.randomjitter", mapOf("magnitude" to (0f to 46f)), mapOf("frequency" to number(30f))), MirrorFx, Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.2f))),
                Fx("absent.exposure", mapOf("stops" to (0f to 0.7f)))), MotionCategory.Aggressive),
        Motion("liquid-wobble", R.string.motion_liquid_wobble, EaseOut, emptyList(),
            listOf(MirrorFx, Fx("absent.wavewarp", mapOf("magnitude" to (0f to 9f), "phase" to (0f to 6f)), mapOf("spacing" to number(160f)))), MotionCategory.Warp),
        Motion("pinch-pull", R.string.motion_pinch_pull, Overshoot, listOf(scaled(1.1f, 1.1f)),
            listOf(MirrorFx, Fx("absent.bulge", mapOf("amount" to (0f to 0.8f)), mapOf("radius" to number(1.2f))), Fx("absent.chromaticzoomblur", mapOf("amount" to (0f to 0.5f)))), MotionCategory.Warp),
        Motion("soft-slide-left", R.string.motion_soft_slide_left, EaseOut, listOf(drift(Dir.Left, 0.18f), Fade), category = MotionCategory.Basic),
        Motion("soft-slide-right", R.string.motion_soft_slide_right, EaseOut, listOf(drift(Dir.Right, 0.18f), Fade), category = MotionCategory.Basic),
        Motion("soft-slide-up", R.string.motion_soft_slide_up, EaseOut, listOf(drift(Dir.Up, 0.18f), Fade), category = MotionCategory.Basic),
        Motion("soft-slide-down", R.string.motion_soft_slide_down, EaseOut, listOf(drift(Dir.Down, 0.18f), Fade), category = MotionCategory.Basic),
        Motion("grow-soft", R.string.motion_grow_soft, EaseOut, listOf(scaled(0.85f, 1.15f), Fade), category = MotionCategory.Basic),
        Motion("diagonal-down", R.string.motion_diagonal_down, EaseOut, listOf(diagonal(1f, 1f)), category = MotionCategory.Basic),
        Motion("diagonal-up", R.string.motion_diagonal_up, EaseOut, listOf(diagonal(1f, -1f)), category = MotionCategory.Basic),
        Motion("open-wide", R.string.motion_open_wide, EaseOut, listOf(sized(0.01f, 1f)), category = MotionCategory.Basic),
        Motion("open-tall", R.string.motion_open_tall, EaseOut, listOf(sized(1f, 0.01f)), category = MotionCategory.Basic),
        Motion("roll-in", R.string.motion_roll_in, EaseOut, listOf(slide(Dir.Right), turn(360f)), category = MotionCategory.Basic),
        Motion("quarter-turn", R.string.motion_quarter_turn, EaseOut, listOf(turn(90f), scaled(0.5f, 0.5f), Fade), category = MotionCategory.Basic),
        Motion("pop-elastic", R.string.motion_pop_elastic, Elastic, listOf(scaled(0.05f, 0.05f)), category = MotionCategory.Bounce),
        Motion("rubber", R.string.motion_rubber, Elastic, listOf(sized(1.7f, 0.55f)), category = MotionCategory.Bounce),
        Motion("jelly", R.string.motion_jelly, Elastic, listOf(sized(0.6f, 1.55f)), category = MotionCategory.Bounce),
        Motion("drop-elastic", R.string.motion_drop_elastic, Elastic, listOf(Drop), category = MotionCategory.Bounce),
        Motion("rise-bounce", R.string.motion_rise_bounce, Bouncy, listOf(Rise), category = MotionCategory.Bounce),
        Motion("elastic-left", R.string.motion_elastic_left, Elastic, listOf(drift(Dir.Left, 0.45f)), category = MotionCategory.Bounce),
        Motion("elastic-right", R.string.motion_elastic_right, Elastic, listOf(drift(Dir.Right, 0.45f)), category = MotionCategory.Bounce),
        Motion("twist-bounce", R.string.motion_twist_bounce, Elastic, listOf(turn(45f), scaled(0.55f, 0.55f)), category = MotionCategory.Bounce),
        Motion("spin-3d", R.string.motion_spin_3d, EaseOut, listOf(scaled(0.35f, 0.35f), Fade), listOf(FlipFx(mapOf("rotY" to (0f to 360f)))), MotionCategory.ThreeD),
        Motion("diagonal-3d", R.string.motion_diagonal_3d, EaseOut, listOf(Fade), listOf(FlipFx(mapOf("rotX" to (0f to 65f), "rotY" to (0f to 65f)))), MotionCategory.ThreeD),
        Motion("fold-3d", R.string.motion_fold_3d, EaseOut, listOf(drift(Dir.Down, 0.25f), Fade), listOf(FlipFx(mapOf("rotX" to (0f to -88f)))), MotionCategory.ThreeD),
        Motion("fly-3d", R.string.motion_fly_3d, Snap, listOf(drift(Dir.Up, 0.7f), scaled(0.4f, 1.6f), Fade), listOf(FlipFx(mapOf("rotX" to (0f to 70f)))), MotionCategory.ThreeD),
        Motion("card-3d", R.string.motion_card_3d, Overshoot, listOf(scaled(0.7f, 0.7f), Fade), listOf(FlipFx(mapOf("rotY" to (0f to 180f)))), MotionCategory.ThreeD),
        Motion("screw-3d", R.string.motion_screw_3d, EaseOut, listOf(turn(180f), scaled(0.3f, 0.3f), Fade), listOf(FlipFx(mapOf("rotX" to (0f to 180f)))), MotionCategory.ThreeD),
        Motion("ink", R.string.motion_ink, EaseInOut, emptyList(), listOf(Fx("absent.organicreveal", mapOf("progress" to (0f to 1f)))), MotionCategory.Reveal),
        Motion("burn", R.string.motion_burn, EaseInOut, emptyList(), listOf(Fx("absent.burnreveal", mapOf("progress" to (0f to 1f)))), MotionCategory.Reveal),
        Motion("iris", R.string.motion_iris, EaseInOut, emptyList(), listOf(Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(0f)))), MotionCategory.Reveal),
        Motion("heart", R.string.motion_heart, EaseInOut, emptyList(), listOf(Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(1f)))), MotionCategory.Reveal),
        Motion("star", R.string.motion_star, EaseInOut, emptyList(), listOf(Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(2f), "spin" to number(0.25f)))), MotionCategory.Reveal),
        Motion("diamond", R.string.motion_diamond, EaseInOut, emptyList(), listOf(Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(3f)))), MotionCategory.Reveal),
        Motion("strips", R.string.motion_strips, EaseInOut, emptyList(), listOf(Fx("absent.stripsreveal", mapOf("progress" to (0f to 1f)))), MotionCategory.Reveal),
        Motion("blinds", R.string.motion_blinds, EaseInOut, emptyList(), listOf(Fx("absent.stripsreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(1f), "delay" to number(0.2f)))), MotionCategory.Reveal),
        Motion("strips-cross", R.string.motion_strips_cross, EaseInOut, emptyList(), listOf(Fx("absent.stripsreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(2f), "delay" to number(0.25f), "strips" to number(10f)))), MotionCategory.Reveal),
        Motion("tiles", R.string.motion_tiles, EaseInOut, emptyList(), listOf(Fx("absent.tilesreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(0f), "order" to number(1f)))), MotionCategory.Reveal),
        Motion("tiles-spin", R.string.motion_tiles_spin, EaseInOut, emptyList(), listOf(Fx("absent.tilesreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(1f)))), MotionCategory.Reveal),
        Motion("tiles-fall", R.string.motion_tiles_fall, EaseInOut, emptyList(), listOf(Fx("absent.tilesreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(3f)))), MotionCategory.Reveal),
        Motion("dust", R.string.motion_dust, EaseInOut, emptyList(), listOf(Fx("absent.vaporize", mapOf("progress" to (0f to 1f)), mapOf("colorMode" to number(1f)))), MotionCategory.Reveal),
        Motion("shatter", R.string.motion_shatter, EaseInOut, emptyList(), listOf(Fx("absent.fracture3d", mapOf("progress" to (0f to 1f)))), MotionCategory.Reveal),
        Motion("page-curl", R.string.motion_page_curl, EaseInOut, emptyList(), listOf(Fx("absent.pagecurl", mapOf("progress" to (0f to 1f)))), MotionCategory.Reveal),
        Motion("tv-off", R.string.motion_tv_off, EaseInOut, emptyList(), listOf(Fx("absent.tvoff", mapOf("progress" to (0f to 1f)))), MotionCategory.Reveal),
        Motion("light-leak", R.string.motion_light_leak, EaseOut, listOf(Fade), listOf(Fx("absent.lightleak", mapOf("strength" to (0f to 3f)), mapOf("spread" to number(1.4f), "side" to number(5f), "speed" to number(1.5f)))), MotionCategory.Light),
        Motion("negative", R.string.motion_negative, EaseOut, emptyList(), listOf(Fx("absent.invert", mapOf("amount" to (0f to 1f)))), MotionCategory.Light),
        Motion("hue-spin", R.string.motion_hue_spin, EaseOut, listOf(scaled(1.12f, 1.12f)), listOf(Fx("absent.hueshift", mapOf("hue" to (0f to 360f)))), MotionCategory.Light),
        Motion("star-flash", R.string.motion_star_flash, EaseOut, emptyList(), listOf(Fx("absent.starglints", mapOf("intensity" to (0f to 4f)), mapOf("threshold" to number(0.55f), "reach" to number(220f))), Fx("absent.exposure", mapOf("stops" to (0f to 1.6f)))), MotionCategory.Light),
        Motion("neon-flicker", R.string.motion_neon_flicker, Easing.Linear, listOf(Fade), listOf(Fx("absent.flicker", mapOf("intensity" to (0f to 1f)), mapOf("speed" to number(10f)))), MotionCategory.Light),
        Motion("slice-glitch", R.string.motion_slice_glitch, EaseOut, emptyList(), listOf(Fx("absent.sliceshift", mapOf("amount" to (0f to 0.6f)), mapOf("rate" to number(20f), "split" to number(0.8f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.15f)))), MotionCategory.Glitch),
        Motion("slice-in", R.string.motion_slice_in, Snap, emptyList(), listOf(Fx("absent.sliceshift", mapOf("amount" to (0f to 2f)), mapOf("pattern" to number(1f), "slices" to number(10f), "uneven" to number(0f), "split" to number(0f)))), MotionCategory.Glitch),
        Motion("pixel-stretch", R.string.motion_pixel_stretch, EaseOut, listOf(Fade), listOf(Fx("absent.pixelstretch", mapOf("reach" to (0f to 2f)), mapOf("from" to number(0.02f), "fade" to number(0.1f), "wave" to number(0.6f)))), MotionCategory.Glitch),
        Motion("crt-glitch", R.string.motion_crt_glitch, EaseOut, listOf(scaled(1.12f, 1.12f)), listOf(Fx("absent.crtscreen", mapOf("curve" to (0f to 1.2f), "dots" to (0f to 0.8f), "bleed" to (0f to 3f), "lines" to (0f to 0.7f)), mapOf("roll" to number(0f), "shine" to number(0f), "corners" to number(0f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.2f)))), MotionCategory.Glitch),
        Motion("cyber", R.string.motion_cyber, Whip, emptyList(), listOf(Fx("absent.hueshift", mapOf("hue" to (0f to 180f))), Fx("absent.sliceshift", mapOf("amount" to (0f to 0.4f)), mapOf("rate" to number(30f), "split" to number(1f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.4f)))), MotionCategory.Glitch),
        Motion("vortex-blur", R.string.motion_vortex_blur, EaseOut, listOf(Fade), listOf(Fx("absent.vortexblur", mapOf("strength" to (0f to 0.8f)), mapOf("radius" to number(1.6f)))), MotionCategory.Blur),
        Motion("streak-zoom", R.string.motion_streak_zoom, Snap, listOf(scaled(0.6f, 1.6f)), listOf(Fx("absent.zoomstreaks", mapOf("zoom" to (0f to 0.5f)))), MotionCategory.Blur),
        Motion("streak-left", R.string.motion_streak_left, Whip, listOf(slide(Dir.Left)), listOf(Fx("absent.linearstreaks", mapOf("reach" to (0f to 600f)))), MotionCategory.Blur),
        Motion("streak-right", R.string.motion_streak_right, Whip, listOf(slide(Dir.Right)), listOf(Fx("absent.linearstreaks", mapOf("reach" to (0f to 600f)))), MotionCategory.Blur),
        Motion("dream", R.string.motion_dream, EaseOut, listOf(scaled(1.12f, 1.12f), Fade), listOf(BlurFx, Fx("absent.lightglow", mapOf("intensity" to (0f to 3f)), mapOf("threshold" to number(0.3f), "blur" to number(90f)))), MotionCategory.Blur),
        Motion("blur-rise", R.string.motion_blur_rise, EaseOut, listOf(drift(Dir.Up, 0.12f), Fade), listOf(BlurFx), MotionCategory.Blur),
        Motion("squeeze", R.string.motion_squeeze, Elastic, emptyList(), listOf(MirrorFx, Fx("absent.squeeze", mapOf("amount" to (0f to 1.2f)))), MotionCategory.Warp),
        Motion("water-ripple", R.string.motion_water_ripple, EaseOut, listOf(Fade), listOf(Fx("absent.ripple", mapOf("amplitude" to (0f to 60f)), mapOf("wavelength" to number(70f), "speed" to number(5f)))), MotionCategory.Warp),
        Motion("heat-in", R.string.motion_heat_in, EaseOut, listOf(Fade), listOf(Fx("absent.heathaze", mapOf("strength" to (0f to 4f)), mapOf("speed" to number(3f)))), MotionCategory.Warp),
        Motion("fisheye", R.string.motion_fisheye, Overshoot, listOf(scaled(1.15f, 1.15f)), listOf(Fx("absent.fisheye", mapOf("amount" to (0f to 100f)))), MotionCategory.Warp),
        Motion("melt-noise", R.string.motion_melt_noise, EaseOut, listOf(Fade), listOf(Fx("absent.turbulentdisplace", mapOf("strength" to (0f to 1.4f)), mapOf("scale" to number(1.5f)))), MotionCategory.Warp),
        Motion("flag-in", R.string.motion_flag_in, EaseOut, listOf(Fade), listOf(Fx("absent.flagwave", mapOf("amount" to (0f to 30f)), mapOf("speed" to number(2f), "pin" to number(0f), "shading" to number(0.3f)))), MotionCategory.Warp),
        Motion("punch", R.string.motion_punch, Snap, listOf(scaled(1.7f, 0.6f)), listOf(MirrorFx, ZoomBlurFx, Fx("absent.exposure", mapOf("stops" to (0f to 1.2f)))), MotionCategory.Aggressive),
        Motion("earthquake", R.string.motion_earthquake, EaseOut, listOf(scaled(1.2f, 1.2f)), listOf(shakeFx(190f, 12f, "slack" to number(0.4f)), MirrorFx, MotionBlurFx), MotionCategory.Aggressive),
        Motion("whip-spin", R.string.motion_whip_spin, Snap, listOf(turn(140f), scaled(0.7f, 1.3f)), listOf(MirrorFx, Fx("absent.spinblur", mapOf("sweep" to (0f to 30f)))), MotionCategory.Aggressive),
        Motion("slam-down", R.string.motion_slam_down, Elastic, listOf(drift(Dir.Down, 0.35f)), listOf(shakeFx(50f, 14f, "angle" to number(90f)), MirrorFx, Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.2f)))), MotionCategory.Aggressive),
        Motion("smash", R.string.motion_smash, Snap, listOf(scaled(1.3f, 1.3f)), listOf(Fx("absent.sliceshift", mapOf("amount" to (0f to 0.35f)), mapOf("rate" to number(24f), "split" to number(0.6f))), shakeFx(60f, 15f), Fx("absent.exposure", mapOf("stops" to (0f to 1.5f)))), MotionCategory.Aggressive),
        Motion("micro-shake", R.string.motion_micro_shake, EaseOut, emptyList(), listOf(shakeFx(16f, 16f, "slack" to number(0.2f)), MirrorFx), MotionCategory.Shake),
        Motion("sway-in", R.string.motion_sway_in, EaseSine, listOf(turn(5f), scaled(1.12f, 1.12f)), listOf(shakeFx(60f, 2f, "slack" to number(0.9f)), MirrorFx, MotionBlurFx), MotionCategory.Shake),
    )

    val Loops: List<Pair<String, Int>> = listOf(
        "pulse" to R.string.motion_pulse, "wobble" to R.string.motion_wobble, "float" to R.string.motion_float, "rotate" to R.string.motion_rotate,
        "camera-shake" to R.string.motion_camera_shake, "heartbeat" to R.string.motion_heartbeat,
        "flicker" to R.string.motion_flicker, "jitter" to R.string.motion_jitter, "sway" to R.string.motion_sway,
        "handheld" to R.string.motion_handheld,
        "breathe" to R.string.motion_loop_breathe,
        "hop" to R.string.motion_loop_hop,
        "pendulum" to R.string.motion_loop_pendulum,
        "diagonal" to R.string.motion_loop_diagonal,
        "orbit" to R.string.motion_loop_orbit,
        "depth" to R.string.motion_loop_depth,
        "tremble" to R.string.motion_loop_tremble,
        "spin-back" to R.string.motion_loop_spin_back,
        "blink" to R.string.motion_loop_blink,
        "fade" to R.string.motion_loop_fade,
        "hit" to R.string.motion_loop_hit,
        "shine" to R.string.motion_loop_shine,
        "waves" to R.string.motion_loop_waves,
        "flag" to R.string.motion_loop_flag,
        "heat" to R.string.motion_loop_heat,
        "glitch" to R.string.motion_loop_glitch,
    )

    fun find(id: String?): Motion? = InOut.firstOrNull { it.id == id }

    fun loop(id: String, ms: Int, h: Float): Fx? {
        val hz = 1000f / ms
        return when (id) {
            "pulse" -> Fx("absent.pulsesize", emptyMap(), mapOf("shrink" to number(0.92f), "grow" to number(1.08f), "frequency" to number(hz)))
            "wobble" -> Fx("absent.swing", emptyMap(), mapOf("angle1" to number(-6f), "angle2" to number(6f), "freq" to number(2 * hz)))
            "float" -> Fx("absent.oscillate", emptyMap(), mapOf("angle" to number(90f), "magnitude" to number(0.02f * h), "frequency" to number(hz)))
            "rotate" -> Fx("absent.spin", emptyMap(), mapOf("rpm" to number(60f * hz)))
            "camera-shake" -> Fx("absent.autoshake", emptyMap(), mapOf("magnitude" to number(0.015f * h), "frequency" to number(hz), "slack" to number(0.35f)))
            "handheld" -> Fx("absent.autoshake", emptyMap(), mapOf("magnitude" to number(0.011f * h), "frequency" to number(0.45f * hz), "slack" to number(0.85f), "zshake" to number(0.02f * h)))
            "heartbeat" -> Fx("absent.pulsesize", emptyMap(), mapOf("shrink" to number(0.88f), "grow" to number(1.18f), "frequency" to number(hz)))
            "flicker" -> Fx("absent.flicker", emptyMap(), mapOf("intensity" to number(0.35f), "speed" to number(2 * hz)))
            "jitter" -> Fx("absent.randomjitter", emptyMap(), mapOf("magnitude" to number(0.012f * h), "frequency" to number(12 * hz)))
            "sway" -> Fx("absent.oscillate", emptyMap(), mapOf("angle" to number(0f), "magnitude" to number(0.02f * h), "frequency" to number(hz)))
            "breathe" -> Fx("absent.pulsesize", emptyMap(), mapOf("shrink" to number(0.97f), "grow" to number(1.03f), "frequency" to number(hz)))
            "hop" -> Fx("absent.oscillate", emptyMap(), mapOf("angle" to number(90f), "magnitude" to number(0.05f * h), "frequency" to number(2 * hz)))
            "pendulum" -> Fx("absent.swing", emptyMap(), mapOf("angle1" to number(-20f), "angle2" to number(20f), "freq" to number(hz)))
            "diagonal" -> Fx("absent.oscillate", emptyMap(), mapOf("angle" to number(45f), "magnitude" to number(0.025f * h), "frequency" to number(hz)))
            "orbit" -> Fx("absent.oscillate", emptyMap(), mapOf("direction" to number(2f), "magnitude" to number(0.04f * h), "frequency" to number(hz)))
            "depth" -> Fx("absent.pulsesize", emptyMap(), mapOf("shrink" to number(0.8f), "grow" to number(1.2f), "frequency" to number(hz), "wave" to number(1f)))
            "tremble" -> Fx("absent.autoshake", emptyMap(), mapOf("magnitude" to number(0.004f * h), "frequency" to number((8 * hz).coerceAtMost(16f)), "slack" to number(0.2f)))
            "spin-back" -> Fx("absent.spin", emptyMap(), mapOf("rpm" to number(-60f * hz)))
            "blink" -> Fx("absent.blink", emptyMap(), mapOf("frequency" to number(hz)))
            "fade" -> Fx("absent.pulseopacity", emptyMap(), mapOf("frequency" to number(hz)))
            "hit" -> Fx("absent.impact", emptyMap(), mapOf("mode" to number(1f), "every" to number(ms / 1000f), "duration" to number((ms / 1000f * 0.8f).coerceAtMost(0.6f))))
            "shine" -> Fx("absent.lightsweep", emptyMap(), mapOf("speed" to number((7.27f * hz).coerceAtMost(10f))))
            "waves" -> Fx("absent.wavewarp", emptyMap(), mapOf("magnitude" to number(5f), "spacing" to number(140f), "speed" to number(hz)))
            "flag" -> Fx("absent.flagwave", emptyMap(), mapOf("speed" to number(hz)))
            "heat" -> Fx("absent.heathaze", emptyMap(), mapOf("strength" to number(1.5f), "speed" to number(hz)))
            "glitch" -> Fx("absent.sliceshift", emptyMap(), mapOf("amount" to number(0.12f), "rate" to number((8 * hz).coerceAtMost(30f)), "split" to number(1f)))
            else -> null
        }
    }
}

enum class TransitionCategory(@StringRes val label: Int) {
    Basic(R.string.animation_category_basic),
    Slide(R.string.transition_category_slide),
    Wipe(R.string.transition_category_wipe),
    Zoom(R.string.transition_category_zoom),
    Blur(R.string.animation_category_blur),
    Light(R.string.animation_category_light),
    Shake(R.string.animation_category_shake),
    Glitch(R.string.animation_category_glitch),
    Reveal(R.string.animation_category_reveal),
    ThreeD(R.string.animation_category_3d),
}

enum class TransitionKind(val id: String, @StringRes val label: Int, val overlap: Boolean, val dir: Dir = Dir.Left) {
    CrossDissolve("cross-dissolve", R.string.transition_cross_dissolve, true), DipBlack("dip-black", R.string.transition_dip_black, false),
    DipWhite("dip-white", R.string.transition_dip_white, false),
    SlideLeft("slide-left", R.string.motion_slide_left, true, Dir.Left), SlideRight("slide-right", R.string.motion_slide_right, true, Dir.Right),
    SlideUp("slide-up", R.string.motion_slide_up, true, Dir.Up), SlideDown("slide-down", R.string.motion_slide_down, true, Dir.Down),
    PushLeft("push-left", R.string.transition_push_left, true, Dir.Left), PushRight("push-right", R.string.transition_push_right, true, Dir.Right),
    PushUp("push-up", R.string.transition_push_up, true, Dir.Up), PushDown("push-down", R.string.transition_push_down, true, Dir.Down),
    WipeRight("wipe-right", R.string.transition_wipe_right, true, Dir.Right), WipeLeft("wipe-left", R.string.transition_wipe_left, true, Dir.Left),
    WipeUp("wipe-up", R.string.transition_wipe_up, true, Dir.Up), WipeDown("wipe-down", R.string.transition_wipe_down, true, Dir.Down),
    ClockWipe("clock-wipe", R.string.transition_clock_wipe, true),
    ZoomIn("zoom-in", R.string.motion_zoom_in, true), ZoomOut("zoom-out", R.string.motion_zoom_out, true), Spin("spin", R.string.motion_spin, true),
    Blur("blur", R.string.motion_blur, true), Glow("glow", R.string.transition_glow, true), Swirl("swirl", R.string.transition_swirl, false),
    WhipPan("whip-pan", R.string.transition_whip_pan, true), Glitch("glitch", R.string.transition_glitch, false), Flash("flash", R.string.transition_flash, false),
    Shake("shake", R.string.transition_shake, false), Pixelate("pixelate", R.string.transition_pixelate, false),
    NoiseDissolve("noise-dissolve", R.string.transition_noise_dissolve, true),
    WhipPanShake("whip-pan-shake", R.string.transition_whip_pan_shake, true),
    ZoomPunch("zoom-punch", R.string.transition_zoom_punch, true),
    SpinWhip("spin-whip", R.string.transition_spin_whip, true),
    GlitchSnap("glitch-snap", R.string.transition_glitch_snap, false),
    FlashCut("flash-cut", R.string.transition_flash_cut, false),
    SlideBounce("slide-bounce", R.string.transition_slide_bounce, true, Dir.Left),
    SeamlessLeft("seamless-left", R.string.transition_seamless_left, false, Dir.Left), SeamlessRight("seamless-right", R.string.transition_seamless_right, false, Dir.Right),
    SeamlessUp("seamless-up", R.string.transition_seamless_up, false, Dir.Up), SeamlessDown("seamless-down", R.string.transition_seamless_down, false, Dir.Down),
    SeamlessZoomIn("seamless-zoom-in", R.string.transition_seamless_zoom_in, false), SeamlessZoomOut("seamless-zoom-out", R.string.transition_seamless_zoom_out, false),
    SeamlessSpin("seamless-spin", R.string.transition_seamless_spin, false), CardTurn("card-turn", R.string.transition_card_turn, false),
    PinchCut("pinch-cut", R.string.transition_pinch_cut, false), StretchWhip("stretch-whip", R.string.transition_stretch_whip, false),
    ImpactCut("impact-cut", R.string.transition_impact_cut, false), PeakFlash("peak-flash", R.string.transition_peak_flash, false),
    InkReveal("reveal-ink", R.string.motion_ink, true),
    BurnReveal("reveal-burn", R.string.motion_burn, true),
    IrisReveal("reveal-iris", R.string.motion_iris, true),
    HeartReveal("reveal-heart", R.string.motion_heart, true),
    StarReveal("reveal-star", R.string.motion_star, true),
    DiamondReveal("reveal-diamond", R.string.motion_diamond, true),
    StripsReveal("reveal-strips", R.string.motion_strips, true),
    BlindsReveal("reveal-blinds", R.string.motion_blinds, true),
    StripsCrossReveal("reveal-strips-cross", R.string.motion_strips_cross, true),
    TilesReveal("reveal-tiles", R.string.motion_tiles, true),
    TilesSpinReveal("reveal-tiles-spin", R.string.motion_tiles_spin, true),
    TilesFallReveal("reveal-tiles-fall", R.string.motion_tiles_fall, true),
    DustReveal("reveal-dust", R.string.motion_dust, true),
    ShatterReveal("reveal-shatter", R.string.motion_shatter, true),
    PageCurlReveal("reveal-page-curl", R.string.motion_page_curl, true),
    TvSwitch("tv-switch", R.string.transition_tv_switch, false),
    CubeLeft("cube-left", R.string.transition_cube_left, true, Dir.Left),
    CoverLeft("cover-left", R.string.transition_cover_left, true, Dir.Left),
    CubeRight("cube-right", R.string.transition_cube_right, true, Dir.Right),
    CoverRight("cover-right", R.string.transition_cover_right, true, Dir.Right),
    CubeUp("cube-up", R.string.transition_cube_up, true, Dir.Up),
    CoverUp("cover-up", R.string.transition_cover_up, true, Dir.Up),
    CubeDown("cube-down", R.string.transition_cube_down, true, Dir.Down),
    CoverDown("cover-down", R.string.transition_cover_down, true, Dir.Down),
    FlipOver("flip-over", R.string.transition_flip_over, false),
    Tumble("tumble", R.string.transition_tumble, true),
    SpinThreeD("spin-3d", R.string.motion_spin_3d, false),
    ZoomDepth("fly-through", R.string.transition_fly_through, true),
    LeakCut("light-leak", R.string.motion_light_leak, true),
    NegativeCut("negative", R.string.motion_negative, false),
    HueCut("hue-spin", R.string.motion_hue_spin, false),
    StarCut("star-flash", R.string.motion_star_flash, false),
    DarkCut("dark-blink", R.string.transition_dark_blink, false),
    SliceCut("slice-cut", R.string.motion_slice_glitch, false),
    SliceSwap("slice-swap", R.string.transition_slice_swap, true),
    PixelStretchCut("pixel-stretch", R.string.motion_pixel_stretch, false),
    CrtCut("crt-cut", R.string.motion_crt_glitch, false),
    CyberCut("cyber-cut", R.string.motion_cyber, false),
    VortexCut("vortex-blur", R.string.motion_vortex_blur, true),
    DreamCut("dream", R.string.motion_dream, true),
    StreakZoomCut("streak-zoom", R.string.motion_streak_zoom, false),
    StreakLeft("streak-left", R.string.motion_streak_left, false, Dir.Left),
    StreakRight("streak-right", R.string.motion_streak_right, false, Dir.Right),
    BlurCut("blur-cut", R.string.transition_blur_cut, false),
    SqueezeCut("squeeze-cut", R.string.motion_squeeze, false),
    FisheyeCut("fisheye-cut", R.string.motion_fisheye, false),
    RippleCut("ripple-cut", R.string.motion_water_ripple, true),
    HeatCut("heat-cut", R.string.motion_heat_in, true),
    TurbulenceCut("turbulence-cut", R.string.motion_melt_noise, true),
    SeamlessSpinBack("seamless-spin-back", R.string.transition_seamless_spin_back, false),
    SeamlessHalfTurn("seamless-half-turn", R.string.transition_seamless_half_turn, false),
    SpinZoomCut("spin-zoom", R.string.transition_spin_zoom, false),
    ChromaZoomCut("chroma-zoom", R.string.motion_chroma_zoom, false),
    Earthquake("earthquake", R.string.motion_earthquake, false),
    PunchCut("punch-cut", R.string.motion_punch, false),
    SmashCut("smash-cut", R.string.motion_smash, false),
    SeamlessDiagonal("seamless-diagonal", R.string.transition_seamless_diagonal, false),
    ElasticSlide("elastic-slide", R.string.transition_elastic_slide, true, Dir.Left),
    BounceDown("bounce-down", R.string.transition_bounce_down, true, Dir.Down),
    DiagonalWipe("diagonal-wipe", R.string.transition_diagonal_wipe, true),
    SoftWipe("soft-wipe", R.string.transition_soft_wipe, true),
    FanWipe("fan-wipe", R.string.transition_fan_wipe, true);

    val category: TransitionCategory get() = when (this) {
        CrossDissolve, DipBlack, DipWhite, NoiseDissolve -> TransitionCategory.Basic
        SlideLeft, SlideRight, SlideUp, SlideDown, PushLeft, PushRight, PushUp, PushDown, SlideBounce, SeamlessLeft, SeamlessRight, SeamlessUp, SeamlessDown, StretchWhip -> TransitionCategory.Slide
        WipeRight, WipeLeft, WipeUp, WipeDown, ClockWipe -> TransitionCategory.Wipe
        ZoomIn, ZoomOut, Spin, ZoomPunch, SpinWhip, Swirl, SeamlessZoomIn, SeamlessZoomOut, SeamlessSpin, CardTurn, PinchCut -> TransitionCategory.Zoom
        Blur, WhipPan -> TransitionCategory.Blur
        Glow, Flash, FlashCut, PeakFlash -> TransitionCategory.Light
        Shake, WhipPanShake, ImpactCut -> TransitionCategory.Shake
        Glitch, GlitchSnap, Pixelate -> TransitionCategory.Glitch
        InkReveal, BurnReveal, IrisReveal, HeartReveal, StarReveal, DiamondReveal, StripsReveal, BlindsReveal, StripsCrossReveal, TilesReveal, TilesSpinReveal, TilesFallReveal, DustReveal, ShatterReveal, PageCurlReveal, TvSwitch -> TransitionCategory.Reveal
        CubeLeft, CubeRight, CubeUp, CubeDown, FlipOver, Tumble, SpinThreeD, ZoomDepth -> TransitionCategory.ThreeD
        CoverLeft, CoverRight, CoverUp, CoverDown, SeamlessDiagonal, ElasticSlide, BounceDown -> TransitionCategory.Slide
        LeakCut, NegativeCut, HueCut, StarCut, DarkCut -> TransitionCategory.Light
        SliceCut, SliceSwap, PixelStretchCut, CrtCut, CyberCut -> TransitionCategory.Glitch
        VortexCut, DreamCut, StreakZoomCut, StreakLeft, StreakRight, BlurCut -> TransitionCategory.Blur
        SqueezeCut, FisheyeCut, RippleCut, HeatCut, TurbulenceCut, SeamlessSpinBack, SeamlessHalfTurn, SpinZoomCut, ChromaZoomCut -> TransitionCategory.Zoom
        Earthquake, PunchCut, SmashCut -> TransitionCategory.Shake
        DiagonalWipe, SoftWipe, FanWipe -> TransitionCategory.Wipe
    }

    fun sides(bOnTop: Boolean, bothFade: Boolean): Pair<Motion, Motion> {
        val fadeA = if (!bOnTop || bothFade) listOf(Fade) else emptyList()
        val fadeB = if (bOnTop || bothFade) listOf(Fade) else emptyList()
        fun pair(ease: Easing, a: List<Look>, b: List<Look> = a, fx: List<Fx> = emptyList()) =
            Motion(id, label, ease, a, fx) to Motion(id, label, ease, b, fx)
        return when (this) {
            CrossDissolve -> pair(EaseInOut, fadeA, fadeB)
            DipBlack -> pair(EaseInOut, emptyList(), fx = listOf(overlay(formatColor(0xFF000000.toInt()))))
            DipWhite -> pair(EaseInOut, emptyList(), fx = listOf(overlay(formatColor(0xFFFFFFFF.toInt()))))
            SlideLeft, SlideRight, SlideUp, SlideDown ->
                if (bOnTop) pair(EaseInOut, emptyList(), listOf(slide(dir))) else pair(EaseInOut, listOf(slide(dir)), emptyList())
            PushLeft, PushRight, PushUp, PushDown -> pair(EaseInOut, listOf(slide(dir)),
                fx = listOf(Fx("absent.directionalblur", mapOf("blurLength" to (0f to 60f)), mapOf("angle" to number(if (dir.x != 0f) 0f else 90f)))))
            ZoomIn -> pair(EaseInOut, listOf(scaled(0.5f, 2f)) + fadeA, listOf(scaled(0.5f, 2f)) + fadeB, listOf(ZoomBlurFx))
            ZoomOut -> pair(EaseInOut, listOf(scaled(2f, 0.5f)) + fadeA, listOf(scaled(2f, 0.5f)) + fadeB, listOf(ZoomBlurFx))
            Spin -> pair(EaseInOut, listOf(turn(180f), scaled(0.5f, 0.5f)) + fadeA, listOf(turn(180f), scaled(0.5f, 0.5f)) + fadeB,
                listOf(Fx("absent.spinblur", mapOf("sweep" to (0f to 25f)))))
            WipeRight, WipeLeft, WipeUp, WipeDown -> {
                fun wipe(angle: Float) = Fx("absent.wipe", mapOf("start" to (0f to 1f)), mapOf("angle" to number(angle), "feather" to number(30f)))
                topOnly(bOnTop, wipe(wipeAngle(dir)), wipe((wipeAngle(dir) + 180f) % 360f))
            }
            ClockWipe -> {
                fun clock(direction: Float) = Fx("absent.radialwipe", mapOf("progress" to (0f to 360f)),
                    mapOf("direction" to number(direction), "start" to number(0f), "count" to number(1f), "feather" to number(3f)))
                topOnly(bOnTop, clock(0f), clock(1f))
            }
            NoiseDissolve -> {
                val dissolve = Fx("absent.dissolve", mapOf("progress" to (0f to 1f)), mapOf("grain" to number(4f), "seed" to number(1f)))
                topOnly(bOnTop, dissolve, dissolve)
            }
            Glow -> pair(EaseInOut, fadeA, fadeB, listOf(Fx("absent.lightglow", mapOf("intensity" to (0f to 6f)), mapOf("threshold" to number(0.25f), "blur" to number(120f)))))
            Swirl -> pair(EaseInOut, emptyList(), fx = listOf(Fx("absent.twirl", mapOf("strength" to (0f to 0.5f)), mapOf("radius" to number(1.5f)))))
            Pixelate -> pair(EaseInOut, emptyList(), fx = listOf(Fx("absent.pixelate", mapOf("blockSize" to (1f to 60f)))))
            Blur -> pair(EaseInOut, fadeA, fadeB, listOf(BlurFx))
            WhipPan -> pair(Whip, listOf(slide(dir)), fx = listOf(Fx("absent.smear", mapOf("length" to (0f to 300f)), mapOf("angle" to number(0f)))))
            Glitch -> pair(EaseOut, emptyList(), fx = listOf(Fx("absent.glitch", mapOf("intensity" to (0f to 1f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.3f)))))
            Flash -> pair(EaseOut, emptyList(), fx = listOf(Fx("absent.exposure", mapOf("stops" to (0f to 4f)))))
            Shake -> pair(EaseOut, emptyList(), fx = listOf(Fx("absent.autoshake", mapOf("magnitude" to (0f to 48f)), mapOf("frequency" to number(14f)))))
            WhipPanShake -> pair(Whip, listOf(slide(dir)), fx = listOf(
                Fx("absent.smear", mapOf("length" to (0f to 260f)), mapOf("angle" to number(0f))),
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 28f)), mapOf("frequency" to number(15f))),
            ))
            ZoomPunch -> pair(Overshoot, listOf(scaled(0.45f, 1.9f)) + fadeA, listOf(scaled(0.45f, 1.9f)) + fadeB, listOf(ZoomBlurFx))
            SpinWhip -> pair(Whip, listOf(turn(180f), scaled(0.4f, 1.8f)) + fadeA, listOf(turn(180f), scaled(0.4f, 1.8f)) + fadeB,
                listOf(Fx("absent.spinblur", mapOf("sweep" to (0f to 28f)))))
            GlitchSnap -> pair(EaseOut, emptyList(), fx = listOf(
                Fx("absent.glitch", mapOf("intensity" to (0f to 0.9f))),
                Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.24f))),
                Fx("absent.autoshake", mapOf("magnitude" to (0f to 22f)), mapOf("frequency" to number(16f))),
            ))
            FlashCut -> pair(EaseOut, fadeA, fadeB, listOf(Fx("absent.exposure", mapOf("stops" to (0f to 3.4f)))))
            SlideBounce -> pair(Bouncy, listOf(slide(dir)), fx = listOf(
                Fx("absent.directionalblur", mapOf("blurLength" to (0f to 40f)), mapOf("angle" to number(0f))),
            ))
            SeamlessLeft, SeamlessRight, SeamlessUp, SeamlessDown -> pair(Snap, listOf(slide(dir)), fx = listOf(MirrorFx,
                Fx("absent.directionalblur", mapOf("blurLength" to (0f to 220f)), mapOf("angle" to number(if (dir.x != 0f) 0f else 90f)))))
            SeamlessZoomIn -> pair(Snap, listOf(scaled(0.45f, 2.4f)), fx = listOf(MirrorFx, ZoomBlurFx))
            SeamlessZoomOut -> pair(Snap, listOf(scaled(2.4f, 0.45f)), fx = listOf(MirrorFx, ZoomBlurFx))
            SeamlessSpin -> pair(Snap, listOf(turn(90f)), fx = listOf(MirrorFx, Fx("absent.spinblur", mapOf("sweep" to (0f to 22f)))))
            CardTurn -> Motion(id, label, EaseSine, fx = listOf(FlipFx(mapOf("rotY" to (0f to 90f))))) to
                Motion(id, label, EaseSine, fx = listOf(FlipFx(mapOf("rotY" to (0f to -90f)))))
            PinchCut -> Motion(id, label, Snap, listOf(scaled(1.5f, 1.5f)), listOf(MirrorFx, Fx("absent.bulge", mapOf("amount" to (0f to 0.9f)), mapOf("radius" to number(1.4f))), ZoomBlurFx)) to
                Motion(id, label, Snap, listOf(scaled(1.5f, 1.5f)), listOf(MirrorFx, Fx("absent.bulge", mapOf("amount" to (0f to -0.9f)), mapOf("radius" to number(1.4f))), ZoomBlurFx))
            StretchWhip -> pair(Snap, listOf(slide(dir), Wide), fx = listOf(MirrorFx, Fx("absent.directionalblur", mapOf("blurLength" to (0f to 260f)), mapOf("angle" to number(0f)))))
            ImpactCut -> pair(Snap, listOf(scaled(1.35f, 1.35f)), fx = listOf(shakeFx(60f, 14f), MirrorFx, ZoomBlurFx, Fx("absent.exposure", mapOf("stops" to (0f to 1.2f)))))
            PeakFlash -> pair(Snap, listOf(scaled(1.12f, 1.12f)), fx = listOf(Fx("absent.exposure", mapOf("stops" to (0f to 5f))), Fx("absent.lightglow", mapOf("intensity" to (0f to 3f)), mapOf("threshold" to number(0.35f), "blur" to number(90f)))))
            InkReveal -> Fx("absent.organicreveal", mapOf("progress" to (0f to 1f))).let { topOnly(bOnTop, it, it) }
            BurnReveal -> Fx("absent.burnreveal", mapOf("progress" to (0f to 1f))).let { topOnly(bOnTop, it, it) }
            IrisReveal -> Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(0f))).let { topOnly(bOnTop, it, it) }
            HeartReveal -> Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(1f))).let { topOnly(bOnTop, it, it) }
            StarReveal -> Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(2f), "spin" to number(0.25f))).let { topOnly(bOnTop, it, it) }
            DiamondReveal -> Fx("absent.shapereveal", mapOf("progress" to (0f to 1f)), mapOf("shape" to number(3f))).let { topOnly(bOnTop, it, it) }
            StripsReveal -> Fx("absent.stripsreveal", mapOf("progress" to (0f to 1f))).let { topOnly(bOnTop, it, it) }
            BlindsReveal -> Fx("absent.stripsreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(1f), "delay" to number(0.2f))).let { topOnly(bOnTop, it, it) }
            StripsCrossReveal -> Fx("absent.stripsreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(2f), "delay" to number(0.25f), "strips" to number(10f))).let { topOnly(bOnTop, it, it) }
            TilesReveal -> Fx("absent.tilesreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(0f), "order" to number(1f))).let { topOnly(bOnTop, it, it) }
            TilesSpinReveal -> Fx("absent.tilesreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(1f))).let { topOnly(bOnTop, it, it) }
            TilesFallReveal -> Fx("absent.tilesreveal", mapOf("progress" to (0f to 1f)), mapOf("kind" to number(3f))).let { topOnly(bOnTop, it, it) }
            DustReveal -> Fx("absent.vaporize", mapOf("progress" to (0f to 1f)), mapOf("colorMode" to number(1f))).let { topOnly(bOnTop, it, it) }
            ShatterReveal -> Fx("absent.fracture3d", mapOf("progress" to (0f to 1f))).let { topOnly(bOnTop, it, it) }
            PageCurlReveal -> Fx("absent.pagecurl", mapOf("progress" to (0f to 1f))).let { topOnly(bOnTop, it, it) }
            TvSwitch -> pair(EaseInOut, emptyList(), fx = listOf(Fx("absent.tvoff", mapOf("progress" to (0f to 1f)))))
            CubeLeft -> Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotY" to (0f to -78f))))) to Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotY" to (0f to 78f)))))
            CoverLeft -> if (bOnTop) pair(EaseInOut, listOf(drift(dir, 0.3f)), listOf(slide(dir))) else pair(EaseInOut, listOf(slide(dir)), listOf(drift(dir, 0.3f)))
            CubeRight -> Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotY" to (0f to 78f))))) to Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotY" to (0f to -78f)))))
            CoverRight -> if (bOnTop) pair(EaseInOut, listOf(drift(dir, 0.3f)), listOf(slide(dir))) else pair(EaseInOut, listOf(slide(dir)), listOf(drift(dir, 0.3f)))
            CubeUp -> Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotX" to (0f to 78f))))) to Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotX" to (0f to -78f)))))
            CoverUp -> if (bOnTop) pair(EaseInOut, listOf(drift(dir, 0.3f)), listOf(slide(dir))) else pair(EaseInOut, listOf(slide(dir)), listOf(drift(dir, 0.3f)))
            CubeDown -> Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotX" to (0f to -78f))))) to Motion(id, label, EaseInOut, listOf(slide(dir)), listOf(FlipFx(mapOf("rotX" to (0f to 78f)))))
            CoverDown -> if (bOnTop) pair(EaseInOut, listOf(drift(dir, 0.3f)), listOf(slide(dir))) else pair(EaseInOut, listOf(slide(dir)), listOf(drift(dir, 0.3f)))
            FlipOver -> Motion(id, label, EaseSine, fx = listOf(FlipFx(mapOf("rotX" to (0f to 90f))))) to Motion(id, label, EaseSine, fx = listOf(FlipFx(mapOf("rotX" to (0f to -90f)))))
            Tumble -> pair(EaseInOut, listOf(scaled(0.35f, 0.35f)) + fadeA, listOf(scaled(0.35f, 0.35f)) + fadeB, listOf(FlipFx(mapOf("rotX" to (0f to 70f), "rotY" to (0f to 140f)))))
            SpinThreeD -> pair(Snap, listOf(scaled(0.6f, 0.6f)), fx = listOf(FlipFx(mapOf("rotY" to (0f to 270f)))))
            ZoomDepth -> pair(Snap, listOf(scaled(0.2f, 3f)) + fadeA, listOf(scaled(0.2f, 3f)) + fadeB, listOf(FlipFx(mapOf("rotX" to (0f to 35f))), ZoomBlurFx))
            LeakCut -> pair(EaseInOut, fadeA, fadeB, listOf(Fx("absent.lightleak", mapOf("strength" to (0f to 3f)), mapOf("spread" to number(1.4f), "side" to number(5f), "speed" to number(1.5f)))))
            NegativeCut -> pair(EaseOut, emptyList(), fx = listOf(Fx("absent.invert", mapOf("amount" to (0f to 1f)))))
            HueCut -> pair(EaseInOut, listOf(scaled(1.15f, 1.15f)), fx = listOf(Fx("absent.hueshift", mapOf("hue" to (0f to 180f)))))
            StarCut -> pair(Snap, emptyList(), fx = listOf(Fx("absent.starglints", mapOf("intensity" to (0f to 4f)), mapOf("threshold" to number(0.55f), "reach" to number(220f))), Fx("absent.exposure", mapOf("stops" to (0f to 2.4f)))))
            DarkCut -> pair(EaseInOut, listOf(scaled(1.08f, 1.08f)), fx = listOf(Fx("absent.exposure", mapOf("stops" to (0f to -4f))), BlurFx))
            SliceCut -> pair(EaseOut, emptyList(), fx = listOf(Fx("absent.sliceshift", mapOf("amount" to (0f to 0.9f)), mapOf("rate" to number(24f), "split" to number(0.8f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.2f)))))
            SliceSwap -> Fx("absent.sliceshift", mapOf("amount" to (0f to 2f)), mapOf("pattern" to number(1f), "slices" to number(12f), "uneven" to number(0f), "split" to number(0f))).let { topOnly(bOnTop, it, it) }
            PixelStretchCut -> pair(EaseInOut, emptyList(), fx = listOf(Fx("absent.pixelstretch", mapOf("reach" to (0f to 2f)), mapOf("from" to number(0.02f), "fade" to number(0.05f), "wave" to number(0.8f)))))
            CrtCut -> pair(EaseOut, listOf(scaled(1.15f, 1.15f)), fx = listOf(Fx("absent.crtscreen", mapOf("curve" to (0f to 1.2f), "dots" to (0f to 0.8f), "bleed" to (0f to 3f), "lines" to (0f to 0.7f)), mapOf("roll" to number(0f), "shine" to number(0f), "corners" to number(0f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.35f)))))
            CyberCut -> pair(Whip, emptyList(), fx = listOf(Fx("absent.hueshift", mapOf("hue" to (0f to 180f))), Fx("absent.sliceshift", mapOf("amount" to (0f to 0.5f)), mapOf("rate" to number(30f), "split" to number(1f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.5f)))))
            VortexCut -> pair(EaseInOut, fadeA, fadeB, listOf(Fx("absent.vortexblur", mapOf("strength" to (0f to 0.8f)), mapOf("radius" to number(1.6f)))))
            DreamCut -> pair(EaseInOut, fadeA, fadeB, listOf(BlurFx, Fx("absent.lightglow", mapOf("intensity" to (0f to 3f)), mapOf("threshold" to number(0.3f), "blur" to number(90f)))))
            StreakZoomCut -> pair(Snap, listOf(scaled(0.5f, 2f)), fx = listOf(MirrorFx, Fx("absent.zoomstreaks", mapOf("zoom" to (0f to 0.5f)))))
            StreakLeft -> pair(Snap, listOf(slide(dir)), fx = listOf(MirrorFx, Fx("absent.linearstreaks", mapOf("reach" to (0f to 600f)))))
            StreakRight -> pair(Snap, listOf(slide(dir)), fx = listOf(MirrorFx, Fx("absent.linearstreaks", mapOf("reach" to (0f to 600f)))))
            BlurCut -> pair(Snap, listOf(scaled(1.1f, 1.1f)), fx = listOf(MirrorFx, Fx("absent.blur", mapOf("strength" to (0f to 90f)))))
            SqueezeCut -> pair(Snap, listOf(scaled(1.2f, 1.2f)), fx = listOf(MirrorFx, Fx("absent.squeeze", mapOf("amount" to (0f to 1.6f))), ZoomBlurFx))
            FisheyeCut -> pair(Snap, listOf(scaled(0.7f, 1.8f)), fx = listOf(MirrorFx, Fx("absent.fisheye", mapOf("amount" to (0f to 100f))), ZoomBlurFx))
            RippleCut -> pair(EaseInOut, fadeA, fadeB, listOf(Fx("absent.ripple", mapOf("amplitude" to (0f to 60f)), mapOf("wavelength" to number(70f), "speed" to number(5f)))))
            HeatCut -> pair(EaseInOut, fadeA, fadeB, listOf(Fx("absent.heathaze", mapOf("strength" to (0f to 4f)), mapOf("speed" to number(3f))), Fx("absent.blur", mapOf("strength" to (0f to 20f)))))
            TurbulenceCut -> pair(EaseInOut, fadeA, fadeB, listOf(Fx("absent.turbulentdisplace", mapOf("strength" to (0f to 1.8f)), mapOf("scale" to number(1.5f)))))
            SeamlessSpinBack -> pair(Snap, listOf(turn(-90f)), fx = listOf(MirrorFx, Fx("absent.spinblur", mapOf("sweep" to (0f to 22f)))))
            SeamlessHalfTurn -> pair(Snap, listOf(turn(180f)), fx = listOf(MirrorFx, Fx("absent.spinblur", mapOf("sweep" to (0f to 34f)))))
            SpinZoomCut -> pair(Snap, listOf(turn(120f), scaled(0.5f, 2.2f)), fx = listOf(MirrorFx, Fx("absent.spinblur", mapOf("sweep" to (0f to 26f))), ZoomBlurFx))
            ChromaZoomCut -> pair(Snap, listOf(scaled(0.6f, 2f)), fx = listOf(MirrorFx, Fx("absent.chromaticzoomblur", mapOf("amount" to (0f to 0.9f)))))
            Earthquake -> pair(EaseOut, listOf(scaled(1.2f, 1.2f)), fx = listOf(shakeFx(170f, 12f, "slack" to number(0.4f)), MirrorFx, MotionBlurFx))
            PunchCut -> pair(Snap, listOf(scaled(1.7f, 1.7f)), fx = listOf(MirrorFx, ZoomBlurFx, Fx("absent.exposure", mapOf("stops" to (0f to 1.6f))), Fx("absent.rgbsplit", mapOf("strength" to (0f to 0.25f)))))
            SmashCut -> pair(Snap, listOf(scaled(1.3f, 1.3f)), fx = listOf(Fx("absent.sliceshift", mapOf("amount" to (0f to 0.35f)), mapOf("rate" to number(24f), "split" to number(0.6f))), shakeFx(70f, 15f), Fx("absent.exposure", mapOf("stops" to (0f to 2f)))))
            SeamlessDiagonal -> pair(Snap, listOf(diagonal(1f, 1f)), fx = listOf(MirrorFx, Fx("absent.directionalblur", mapOf("blurLength" to (0f to 220f)), mapOf("angle" to number(45f)))))
            ElasticSlide -> pair(Elastic, listOf(slide(dir)))
            BounceDown -> pair(Bouncy, listOf(slide(dir)))
            DiagonalWipe -> topOnly(bOnTop, Fx("absent.wipe", mapOf("start" to (0f to 1f)), mapOf("angle" to number(45f), "feather" to number(20f))), Fx("absent.wipe", mapOf("start" to (0f to 1f)), mapOf("angle" to number(225f), "feather" to number(20f))))
            SoftWipe -> topOnly(bOnTop, Fx("absent.wipe", mapOf("start" to (0f to 1f)), mapOf("angle" to number(0f), "feather" to number(100f))), Fx("absent.wipe", mapOf("start" to (0f to 1f)), mapOf("angle" to number(180f), "feather" to number(100f))))
            FanWipe -> topOnly(bOnTop, Fx("absent.radialwipe", mapOf("progress" to (0f to 360f)), mapOf("direction" to number(0f), "count" to number(8f), "feather" to number(3f))), Fx("absent.radialwipe", mapOf("progress" to (0f to 360f)), mapOf("direction" to number(1f), "count" to number(8f), "feather" to number(3f))))
        }
    }

    private fun topOnly(bOnTop: Boolean, out: Fx, into: Fx): Pair<Motion, Motion> =
        if (bOnTop) Motion(id, label, EaseInOut) to Motion(id, label, EaseInOut, fx = listOf(into))
        else Motion(id, label, EaseInOut, fx = listOf(out)) to Motion(id, label, EaseInOut)

    companion object {
        fun of(id: String?): TransitionKind? = entries.firstOrNull { it.id == id }
    }
}

internal fun wipeAngle(dir: Dir): Float = when (dir) { Dir.Right -> 0f; Dir.Down -> 90f; Dir.Left -> 180f; Dir.Up -> 270f }

const val MOTION_MIN_MS = 100
const val MOTION_MAX_MS = 2000
const val LOOP_MIN_MS = 200
const val LOOP_MAX_MS = 4000

private const val EDGE = 1e-4f
private val Rest = mapOf("opacity" to floatArrayOf(1f), "location" to floatArrayOf(0f, 0f, 0f), "scale" to floatArrayOf(1f, 1f), "rotation" to floatArrayOf(0f))
private val NotVisual = setOf("audio", "camera", "nullobj", "light")

val Layer.canAnimate: Boolean get() = kind !in NotVisual

private val Layer.length: Int get() = endTime - startTime

fun Scene.mediaLengthMs(layer: Layer): Int =
    (layer.mediaFill?.uri ?: layer.node["src"])?.let { media(it)?.duration }?.takeIf { it > 0 }?.let { (it / 1000).toInt() } ?: Int.MAX_VALUE

private fun Fx.node(slot: MotionSlot, t0: Float, t1: Float, ease: String?, inSide: Boolean): XmlNode = XmlNode(
    "effect", linkedMapOf("id" to id, "hidden" to "false", "gen" to slot.xml),
    fixed.map { (name, value) -> XmlNode("property", linkedMapOf("name" to name, "type" to if (value.startsWith("#")) "color" else if (value == "true") "bool" else "float", "value" to value)) } +
        keyed.map { (name, range) ->
            val (first, second) = if (inSide) range.second to range.first else range
            XmlNode("property", linkedMapOf("name" to name, "type" to "float"))
                .withKeyframes(listOf(Keyframe(t0, number(first)), Keyframe(t1, number(second), ease)))
        },
)

private fun List<XmlNode>.insertedAt(at: Int, more: List<XmlNode>) = if (at in 0..size) take(at) + more + drop(at) else this + more

private fun Layer.withSide(m: Motion, slot: MotionSlot, inSide: Boolean, from: Int, to: Int, w: Float, h: Float, at: Int = -1): Layer {
    val span = length.coerceAtLeast(1).toFloat()
    val t0 = ((from - startTime) / span).coerceIn(0f, 1f)
    val t1 = ((to - startTime) / span).coerceIn(t0, 1f)
    val ease = m.curve(inSide).takeUnless { it.isLinear }?.toString()
    val sign = if (inSide) -1f else 1f
    var n = node
    for (look in m.looks) {
        val transform = n.child("transform") ?: XmlNode("transform")
        val element = transform.child(look.prop) ?: XmlNode(look.prop)
        val rest = floats(element.valueAt(if (inSide) t1 else t0), Rest.getValue(look.prop))
        val away = look.away(rest, w, h, sign)
        val (first, second) = if (inSide) away to rest else rest to away
        val kept = element.keyframes.filter { it.gen != null || it.t < t0 - EDGE || it.t > t1 + EDGE }
        val keys = kept + Keyframe(t0, formatFloats(first), gen = slot.xml) + Keyframe(t1, formatFloats(second), ease, slot.xml)
        n = n.withChild("transform", transform.withChild(look.prop, element.withKeyframes(keys)))
    }
    n = n.copy(children = n.children.insertedAt(at, m.fx.map { it.node(slot, t0, t1, ease, inSide) }))
    return copy(node = n)
}

private fun XmlNode.withoutKeys(slot: String): XmlNode {
    val keys = keyframes
    val removed = keys.filter { it.gen == slot }
    if (removed.isEmpty()) return this
    val kept = keys.filter { it.gen != slot }
    if (kept.isNotEmpty()) return withKeyframes(kept)
    val rest = if (slot == MotionSlot.Out.xml) removed.first() else removed.last()
    return copy(children = children.filterNot { it.name == "kf" }).with("value", rest.v)
}

internal fun Layer.withoutMotionMarks(slot: MotionSlot): Layer {
    val transform = node.child("transform")
    var n = node.copy(children = node.children.filterNot { it.name == "effect" && it["gen"] == slot.xml }).with(slot.attr, null)
    if (transform != null) n = n.withChild("transform", transform.copy(children = transform.children.map { it.withoutKeys(slot.xml) }))
    return copy(node = n)
}

fun Layer.withoutMotion(slot: MotionSlot, restore: Boolean = true): Layer {
    val record = motion(slot)
    var l = withoutMotionMarks(slot)
    if (record?.transition != true || !restore) return l
    if (slot == MotionSlot.Out && record.extend in 1 until l.length) l = l.trimmedTo(l.startTime, l.endTime - record.extend)
    if (slot == MotionSlot.In) {
        if (record.shift > 0) l = l.movedTo(l.startTime + record.shift)
        if (record.extend in 1 until l.length) l = l.trimmedTo(l.startTime + record.extend, l.endTime)
    }
    return l
}

fun Scene.withoutMotion(id: Long, slot: MotionSlot): Scene {
    val record = layer(id)?.motion(slot)?.takeIf { it.transition && slot != MotionSlot.Loop } ?: return update(id) { it.withoutMotion(slot) }
    val other = if (slot == MotionSlot.In) MotionSlot.Out else MotionSlot.In
    val partner = layer(record.partner)?.takeIf { p -> p.motion(other)?.let { it.transition && it.partner == id } == true }
        ?: return update(id) { it.withoutMotion(slot) }
    val (a, b) = if (slot == MotionSlot.Out) layer(id)!! to partner else partner to layer(id)!!
    val into = b.motion(MotionSlot.In)!!
    val made = a.motion(MotionSlot.Out)!!.extend + into.extend + into.shift
    val near = (2000 / fps.coerceAtLeast(1)).coerceAtLeast(1)
    val restore = made == 0 || a.endTime - b.startTime - made in -near until into.ms
    return update(id) { it.withoutMotion(slot, restore) }.update(partner.id) { it.withoutMotion(other, restore) }
}

fun Scene.withAnimation(id: Long, slot: MotionSlot, motionId: String?, ms: Int): Scene {
    val at = layer(id)?.node?.children?.indexOfFirst { it.name == "effect" && it["gen"] == slot.xml } ?: -1
    val s = withoutMotion(id, slot)
    val layer = s.layer(id) ?: return this
    if (motionId == null || !layer.canAnimate) return s
    if (slot == MotionSlot.Loop) {
        val d = ms.coerceIn(LOOP_MIN_MS, LOOP_MAX_MS)
        val fx = Animations.loop(motionId, d, height.toFloat()) ?: return s
        return s.update(id) { it.copy(node = it.node.copy(children = it.node.children.insertedAt(at, listOf(fx.node(slot, 0f, 1f, null, true))))
            .with(slot.attr, MotionRecord(false, motionId, d).toString())) }
    }
    val motion = Animations.find(motionId) ?: return s
    val d = ms.coerceIn(MOTION_MIN_MS, MOTION_MAX_MS)
    val span = min(d, layer.length)
    val (from, to) = if (slot == MotionSlot.In) layer.startTime to layer.startTime + span else layer.endTime - span to layer.endTime
    return s.update(id) {
        val done = it.withSide(motion, slot, slot == MotionSlot.In, from, to, width.toFloat(), height.toFloat(), at)
        done.copy(node = done.node.with(slot.attr, MotionRecord(false, motionId, d).toString()))
    }
}

fun Scene.withEdgeMotions(before: Layer, after: Layer): Layer {
    var l = after
    for (slot in listOf(MotionSlot.In, MotionSlot.Out)) {
        val record = before.motion(slot)?.takeIf { !it.transition } ?: continue
        if (if (slot == MotionSlot.In) l.startTime == before.startTime else l.endTime == before.endTime) continue
        val alone = Scene(node.copy(children = node.children.filter { it.name !in Scene.LAYER_TAGS } + l.node))
        l = alone.withAnimation(l.id, slot, record.id, record.ms).layer(l.id) ?: l
    }
    return l
}

fun Scene.cutBetween(first: Long, second: Long): Pair<Layer, Layer>? {
    val x = layer(first) ?: return null
    val y = layer(second) ?: return null
    val (a, b) = if (x.startTime <= y.startTime) x to y else y to x
    return (a to b).takeIf { a.canAnimate && b.canAnimate && b.startTime > a.startTime && b.endTime > a.endTime }
}

fun Scene.cutAt(timeMs: Int): Pair<Layer, Layer>? {
    val near = 2000 / fps
    val shown = layers.filter { it.canAnimate && !it.hidden }
    val starts = IntArray(shown.size) { shown[it].startTime }
    val ends = IntArray(shown.size) { shown[it].endTime }
    var best: Pair<Layer, Layer>? = null
    var bestGap = Int.MAX_VALUE
    for (j in shown.indices) for (i in shown.indices) {
        val start = starts[j]
        val end = ends[i]
        if (start <= starts[i] || ends[j] <= end || start > end + near) continue
        if (timeMs < min(start, end) - near || timeMs > max(start, end) + near) continue
        val gap = abs(2 * timeMs - start - end)
        if (gap <= bestGap) { best = shown[i] to shown[j]; bestGap = gap }
    }
    return best
}

data class TransitionResult(val scene: Scene, val note: UiText? = null)

private fun seconds(ms: Int) = String.format(Locale.US, "%.1f s", ms / 1000f)

fun Scene.withTransition(aId: Long, bId: Long, kind: TransitionKind?, ms: Int): TransitionResult {
    if (aId == bId) return TransitionResult(this)
    val ordered = cutBetween(aId, bId)
    val firstId = ordered?.first?.id ?: aId
    val secondId = ordered?.second?.id ?: bId
    val s = withoutMotion(firstId, MotionSlot.Out).withoutMotion(secondId, MotionSlot.In)
    if (kind == null) return TransitionResult(s)
    val start = s.cutBetween(firstId, secondId) ?: return TransitionResult(this)
    var (a, b) = start
    val bOnTop = s.layers.indexOfFirst { it.id == b.id } > s.layers.indexOfFirst { it.id == a.id }
    val wanted = ms.coerceIn(MOTION_MIN_MS, MOTION_MAX_MS)
    var extA = 0
    var extB = 0
    var shift = 0
    val d: Int
    val aWindow: Pair<Int, Int>
    val bWindow: Pair<Int, Int>
    if (kind.overlap) {
        d = minOf(wanted, a.length, b.length)
        val overlap = a.endTime - b.startTime
        val near = (2000 / fps.coerceAtLeast(1)).coerceAtLeast(1)
        if (overlap >= d) {
            val from = if (bOnTop) b.startTime else a.endTime - d
            aWindow = from to from + d
            bWindow = aWindow
        } else if (overlap >= -near && -overlap < d) {
            val extra = min(d, d - overlap)
            val mediaA = s.mediaLengthMs(a)
            val mediaB = s.mediaLengthMs(b)
            val roomA = a.trimmedTo(a.startTime, a.endTime + extra, mediaA).endTime - a.endTime
            val roomB = b.startTime - b.trimmedTo(max(0, b.startTime - extra), b.endTime, mediaB).startTime
            var growA = min(roomA, extra / 2)
            val growB = min(roomB, extra - growA)
            growA = min(roomA, extra - growB)
            if (growA > 0) a = a.trimmedTo(a.startTime, a.endTime + growA, mediaA)
            if (growB > 0) b = b.trimmedTo(b.startTime - growB, b.endTime, mediaB)
            extA = a.endTime - start.first.endTime
            extB = start.second.startTime - b.startTime
            shift = max(0, extra - extA - extB)
            if (shift > 0) b = b.movedTo(b.startTime - shift)
            aWindow = b.startTime to a.endTime
            bWindow = aWindow
        } else {
            val half = d / 2
            aWindow = max(a.startTime, a.endTime - half) to a.endTime
            bWindow = b.startTime to min(b.endTime, b.startTime + half)
        }
    } else {
        d = minOf(wanted, 2 * a.length, 2 * b.length)
        val half = d / 2
        val cut = if (b.startTime >= a.endTime) null else if (bOnTop) b.startTime else a.endTime
        aWindow = max(a.startTime, (cut ?: a.endTime) - half) to (cut ?: a.endTime)
        bWindow = (cut ?: b.startTime) to min(b.endTime, (cut ?: b.startTime) + half)
    }
    val (outSide, inSide) = kind.sides(bOnTop, (if (bOnTop) b else a).mediaFill == null || a.endTime < b.startTime)
    val w = width.toFloat()
    val h = height.toFloat()
    val outA = a.withSide(outSide, MotionSlot.Out, false, aWindow.first, aWindow.second, w, h)
    val inB = b.withSide(inSide, MotionSlot.In, true, bWindow.first, bWindow.second, w, h)
    val next = s.update(a.id) { outA.copy(node = outA.node.with(MotionSlot.Out.attr, MotionRecord(true, kind.id, wanted, extA, 0, b.id).toString())) }
        .update(b.id) { inB.copy(node = inB.node.with(MotionSlot.In.attr, MotionRecord(true, kind.id, wanted, extB, shift, a.id).toString())) }
    val notes = listOfNotNull(
        if (shift > 0) txt(R.string.transition_moved, b.label.ifEmpty { null } ?: txt(R.string.transition_second_clip), seconds(shift)) else null,
        if (d < wanted) txt(R.string.transition_shortened, seconds(d)) else null,
    )
    return TransitionResult(next, notes.takeIf { it.isNotEmpty() }?.let { txt(R.string.library_text_value, it) })
}
