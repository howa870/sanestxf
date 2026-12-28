/*
 * Highest video quality switch for Instafel forks.
 *
 * Instagram's player picks a quality with AbrContextAwareConfiguration: width caps per surface,
 * a cap on the first bitrate, and multipliers on the measured bandwidth. With the switch on
 * (venista.app.features.Features.maxVideoQuality) these getters answer "no cap" and "plenty of
 * bandwidth", so reels and videos play in the best quality the post has.
 */
package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Video Max Quality",
    shortname = "video_max_quality",
    desc = "Switch to always play reels and videos in the highest quality",
    isSingle = true
)
class VideoMaxQuality : InstafelPatch() {
    // method name -> (return type, smali that loads the override into v0)
    private val overrides = mapOf(
        "getMaxWidthCell" to ("I" to "const/16 v0, 0x1000"),            // 4096 px
        "getMaxWidthInlinePlayer" to ("I" to "const/16 v0, 0x1000"),
        "getMaxWidthToPrefetch" to ("I" to "const/16 v0, 0x1000"),
        "getMaxInitialBitrate" to ("I" to "const v0, 0x2faf080"),       // 50 Mbps
        "getMinBandwidthMultiplier" to ("F" to "const/high16 v0, 0x41200000"), // 10.0
        "getMaxBandwidthMultiplier" to ("F" to "const/high16 v0, 0x41200000"),
    )

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Let the quality switch lift the player's caps")
        object : InstafelTask() {
            override fun execute() {
                val file = smaliUtils.getSmaliFilesByName("formatevaluator/configuration/AbrContextAwareConfiguration.smali").firstOrNull()
                    ?: run { failure("AbrContextAwareConfiguration not found."); return }
                val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                var patched = 0
                var i = 0
                while (i < content.size) {
                    val head = content[i].trim()
                    val hit = overrides.entries.firstOrNull { (name, v) ->
                        head.startsWith(".method") && head.endsWith(" $name()${v.first}")
                    }
                    if (hit != null) {
                        var j = i + 1
                        val localsLine = (i + 1 until minOf(i + 6, content.size)).firstOrNull { content[it].trim().startsWith(".locals") }
                        val registersLine = (i + 1 until minOf(i + 6, content.size)).firstOrNull { content[it].trim().startsWith(".registers") }
                        if (localsLine != null) {
                            val n = content[localsLine].trim().split(" ").last().toIntOrNull() ?: 0
                            if (n < 1) content[localsLine] = "    .locals 1"
                            j = localsLine + 1
                        } else if (registersLine != null) {
                            val totalRegs = content[registersLine].trim().split(" ").last().toIntOrNull() ?: 0
                            val paramRegs = if (head.contains(" static ")) 0 else 1
                            if (totalRegs <= paramRegs) {
                                i++
                                continue
                            }
                            j = registersLine + 1
                        } else {
                            content.add(i + 1, "    .locals 1"); j = i + 2
                        }
                        val ret = "return v0"
                        val label = ":ifl_quality_keep_$patched"
                        content.add(j, """
    invoke-static {}, Lvenista/app/features/Features;->maxVideoQuality()Z

    move-result v0

    if-eqz v0, $label

    ${hit.value.second}

    $ret

    $label
""")
                        patched++
                        i = j + 1
                        continue
                    }
                    i++
                }
                smaliUtils.writeContentIntoFile(file.absolutePath, content)
                Log.info("Quality getters patched: $patched of ${overrides.size}")
                if (patched == 0) failure("No quality getter found.") else success("Patched $patched quality getters")
            }
        },
    )
}
