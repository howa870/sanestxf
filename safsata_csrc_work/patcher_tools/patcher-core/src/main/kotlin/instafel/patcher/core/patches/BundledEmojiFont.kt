package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import java.io.File

/**
 * Merged from PawGram's "iOS emojis" patch (MIT, (c) 2026 PawDevs), reworked:
 *  - the font comes from the repository (emoji_font.ttf, path in IFL_EMOJI_FONT), so no file is
 *    hard-wired into the patcher; without one the patch does nothing and the build goes on;
 *  - the file is checked to really be a TrueType/OpenType font before anything is replaced;
 *  - every copy of Instagram's bundled font is replaced (all densities and font folders), and
 *    the fonts Instagram ships are listed in the log, so a renamed file shows up at once.
 * Instagram draws some emoji with this bundled font instead of the phone's: replacing it makes
 * those places use the same emoji as the rest of the app (Instafel's runtime emoji font still
 * wins wherever the user picked one).
 */
@PInfos.PatchInfo(
    name = "Bundled emoji font",
    shortname = "bundled_emoji_font",
    desc = "Replaces Instagram's bundled emoji/UI font with emoji_font.ttf from the repository",
    isSingle = true
)
class BundledEmojiFont : InstafelPatch() {
    private val targets = listOf("IGUIBetav9_Regular.ttf", "iguibetav9_regular.ttf")

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Replace Instagram's bundled emoji font")
        object : InstafelTask() {
            override fun execute() {
                val font = System.getenv("IFL_EMOJI_FONT")?.let { File(it) }
                val projectDir = projectDir()
                val shipped = projectDir.walkTopDown()
                    .filter { it.isFile && (it.extension.equals("ttf", true) || it.extension.equals("otf", true)) }
                    .toList()
                Log.info("Instagram ships ${shipped.size} font file(s): " + shipped.joinToString { it.name }.take(1500))
                if (font == null || !font.isFile) {
                    success("No emoji_font.ttf in the repository: Instagram's own font kept")
                    return
                }
                val magic = font.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
                val okMagic = (magic[0] == 0.toByte() && magic[1] == 1.toByte() && magic[2] == 0.toByte() && magic[3] == 0.toByte()) ||
                        String(magic) == "OTTO" || String(magic) == "true"
                if (!okMagic) {
                    failure("emoji_font.ttf is not a TrueType/OpenType font")
                    return
                }
                val hits = shipped.filter { f -> targets.any { it.equals(f.name, true) } }
                if (hits.isEmpty()) {
                    success("Bundled font not found under that name in this Instagram version: nothing replaced")
                    return
                }
                hits.forEach { font.copyTo(it, overwrite = true) }
                success("Replaced ${hits.size} copy(ies) of the bundled font with ${font.name} (${font.length() / 1024} KB)")
            }
        }
    )

    private fun projectDir(): File {
        val field = smaliUtils.javaClass.getDeclaredField("projectDir")
        field.isAccessible = true
        return File(field.get(smaliUtils) as String)
    }
}
