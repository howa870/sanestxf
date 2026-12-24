/*
 * Feed behaviour patches for Instafel forks (written from scratch, no third-party patch code).
 *
 *  - Video autoplay: Instagram asks one static helper "should videos NOT start by themselves?".
 *    With the switch on, the helper answers yes.
 *  - Notes tray: the inbox notes fetcher refreshes the tray from a void method; with the switch on
 *    it returns before doing anything.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Feed Tweaks",
    shortname = "feed_tweaks",
    desc = "Adds switches to stop video autoplay and to hide the inbox notes tray",
    isSingle = true
)
class FeedTweaks : InstafelPatch() {

    private fun methodRange(content: List<String>, header: Regex, mustContain: String?): IntRange? {
        var i = 0
        while (i < content.size) {
            if (header.containsMatchIn(content[i].trim())) {
                val end = (i until content.size).firstOrNull { content[it].trim() == ".end method" } ?: return null
                if (mustContain == null || (i until end).any { content[it].contains(mustContain) }) return i..end
                i = end
            }
            i++
        }
        return null
    }

    private fun insertGuard(content: MutableList<String>, range: IntRange, call: String, returnLine: String, tag: String): Boolean {
        val locals = (range.first + 1 until minOf(range.first + 6, range.last))
            .firstOrNull { content[it].trim().startsWith(".locals") } ?: return false
        val count = content[locals].trim().removePrefix(".locals").trim().toIntOrNull() ?: return false
        if (count < 1) return false
        content.add(
            locals + 1,
            """
    invoke-static {}, Lvenista/app/features/Features;->$call()Z

    move-result v0

    if-eqz v0, :$tag

    $returnLine

    :$tag
"""
        )
        return true
    }

    override fun initializeTasks() = mutableListOf<InstafelTask>(

        @PInfos.TaskInfo("Let the autoplay switch answer 'disable autoplay'")
        object : InstafelTask() {
            override fun execute() {
                var done = 0
                val candidates = smaliUtils.getSmaliFilesByName("/")
                    .filter { it.absolutePath.endsWith(".smali") && !it.absolutePath.contains("/venista/") }
                val methodHeader = Regex("""^\.method\s+public\s+static(?:\s+final)?\s+\w+\(Lcom/instagram/common/session/UserSession;\)Z$""")
                // Pass 1: strict match (both flags in file)
                for (file in candidates) {
                    val path = file.absolutePath
                    val raw = file.readText()
                    if (!raw.contains("ig_disable_video_autoplay") || !raw.contains("ig_olympus_disable_video_autoplay")) continue
                    if (raw.contains("Features;->noAutoplay")) continue
                    val content = raw.lines().toMutableList()
                    val range = methodRange(content, methodHeader, "ig_disable_video_autoplay") ?: continue
                    if (insertGuard(content, range, "noAutoplay", "const/4 v0, 0x1\n\n    return v0", "ifl_ap_continue")) {
                        smaliUtils.writeContentIntoFile(path, content)
                        Log.info("Autoplay switch added in ${file.name}")
                        done++
                    }
                }
                // Pass 2: fallback when only one flag exists in this Instagram build
                if (done == 0) {
                    for (file in candidates) {
                        val path = file.absolutePath
                        val raw = file.readText()
                        val flag = when {
                            raw.contains("ig_disable_video_autoplay") -> "ig_disable_video_autoplay"
                            raw.contains("ig_olympus_disable_video_autoplay") -> "ig_olympus_disable_video_autoplay"
                            else -> continue
                        }
                        if (raw.contains("Features;->noAutoplay")) continue
                        val content = raw.lines().toMutableList()
                        val range = methodRange(content, methodHeader, flag) ?: continue
                        if (insertGuard(content, range, "noAutoplay", "const/4 v0, 0x1\n\n    return v0", "ifl_ap_continue")) {
                            smaliUtils.writeContentIntoFile(path, content)
                            Log.info("Autoplay switch added (fallback: $flag) in ${file.name}")
                            done++
                        }
                    }
                }
                if (done == 0) { Log.warning("Autoplay helper not found; skipping."); success("Skipped."); return }
                success("Autoplay switch added to $done helper(s).")
            }
        },

        @PInfos.TaskInfo("Stop the notes tray from refreshing")
        object : InstafelTask() {
            override fun execute() {
                var done = 0
                for (file in smaliUtils.getSmaliFilesByName("NotesTrayApiFetcher")) {
                    val path = file.absolutePath
                    if (!path.endsWith("NotesTrayApiFetcher.smali") || path.contains("/venista/")) continue
                    val content = smaliUtils.getSmaliFileContent(path).toMutableList()
                    if (content.any { it.contains("Features;->hideNotes") }) continue
                    val range = methodRange(
                        content,
                        Regex("""^\.method\s+public\s+final\s+\w+\(L[^;]+;Z\)V$"""),
                        null
                    ) ?: continue
                    if (insertGuard(content, range, "hideNotes", "return-void", "ifl_notes_continue")) {
                        smaliUtils.writeContentIntoFile(path, content)
                        Log.info("Notes tray switch added in ${file.name}")
                        done++
                    }
                }
                if (done == 0) { Log.warning("Notes tray fetcher not found; skipping."); success("Skipped."); return }
                success("Notes tray switch added.")
            }
        }
    )
}
