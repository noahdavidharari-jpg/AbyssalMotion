package app.absentmotion.effects

import app.absentmotion.library.OfficialPackMaxBytes
import app.absentmotion.library.PackUpdates
import app.absentmotion.library.linkHttp
import app.absentmotion.library.standardHttps
import app.absentmotion.platform.Context
import app.absentmotion.platform.readAtMost
import app.absentmotion.tools.custom.sha256Hex
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ultra Motion's makers give no licence for their effects, so the app cannot carry them in its own files.
 * It fetches the pack once from where it is published, and from then on the effects sit in the tabs like the others.
 */
internal object UltraPack {
    const val Name = "ultra-motion"
    private const val Host = "raw.githubusercontent.com"
    private const val Link = "https://$Host/Comett1225/AbsentMotion-Community/59c2e1b04c5ddbb65d93555d78cb6d1cd9eefd20/effects/ultra-motion/ultra-motion.abmfx"
    private const val Sha256 = "50c0d93a779ffff8b956919020c1c11563a1ed5ed41f321e31c6ca7cf714b631"
    private const val Effects = 200
    private val asked = AtomicBoolean()

    fun fetch(context: Context, catalog: EffectCatalog): List<AddedEffectPreview>? {
        if (catalog.definitions.count { it.addedCreator == Name } >= Effects || !asked.compareAndSet(false, true)) return null
        val bytes = runCatching {
            linkHttp(quiet = true, timeout = 20_000) { standardHttps(it) && it.host.equals(Host, true) }.get(Link) { response ->
                if (response.responseCode != HttpURLConnection.HTTP_OK) null else response.inputStream.use { it.readAtMost(OfficialPackMaxBytes.toInt()) }
            }
        }.getOrNull()
        if (bytes == null) { asked.set(false); return null }
        if (sha256Hex(bytes) != Sha256) return null
        val source = AddedEffectSource(Name, Sha256)
        return runCatching { readAddedEffectEntries("$Name.abmfx", bytes.inputStream(), context.cacheDir, official = true) }.getOrNull()
            ?.mapNotNull { (_, effect) -> effect.getOrNull()?.from(source)?.let { AddedEffectPreview(it, true, null) } }
            ?.takeIf { it.isNotEmpty() }
            ?.also { PackUpdates.remember(context, Name, Sha256) }
    }
}
