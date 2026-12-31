package app.absentmotion.model

data class VideoBlurPlan(val strength: Float, val still: Float, val taps: Int, val trail: Boolean, val steady: Boolean, val show: Boolean) {
    fun params(gain: Float) = floatArrayOf(gain, still, taps.toFloat(), if (trail) 1f else 0f, if (steady) 1f else 0f, if (show) 1f else 0f)
}

fun Layer.videoBlurPlan(timeMs: Double): VideoBlurPlan? {
    if (mediaFill?.video != true || endTime <= startTime) return null
    val effect = effects.firstOrNull { it["id"] == "absent.videoblur" && it["hidden"] != "true" } ?: return null
    val t = ((timeMs - startTime) / (endTime - startTime)).toFloat().coerceIn(0f, 1f)
    fun value(name: String, fallback: Float) = effect.effectProperty(name)?.valueAt(t)?.finiteFloat() ?: fallback
    val show = effect.effectProperty("showMotion")?.valueAt(t) == "true"
    val strength = value("strength", 1.5f).coerceIn(0f, 8f)
    if (strength <= 0f && !show) return null
    return VideoBlurPlan(strength, value("still", 1f).coerceIn(0f, 60f), if (value("quality", 0f) > 0.5f) 48 else 28,
        value("trail", 0f) > 0.5f, value("camera", 0f) > 0.5f, show)
}
