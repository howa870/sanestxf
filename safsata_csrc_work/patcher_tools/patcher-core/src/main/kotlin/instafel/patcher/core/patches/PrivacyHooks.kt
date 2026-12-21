/*
 * Privacy switches for Instafel forks (written from scratch, no third-party patch code).
 *
 *  - Typing indicator: Instagram announces "typing" to the other person with an "indicate_activity"
 *    command from one static method. With the switch on the method returns at once.
 *  - Read receipt: opening a chat queues a "mark_thread_seen" job from one static method. With the
 *    switch on the method returns at once, so the other person does not see "Seen".
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Privacy Hooks",
    shortname = "privacy_hooks",
    desc = "Adds switches to hide the typing indicator and the read receipt in chats",
    isSingle = true
)
class PrivacyHooks : InstafelPatch() {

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

    private fun InstafelTask.runHook(marker: String, header: Regex, mustContain: String, call: String, tag: String, label: String) {
        var done = 0
        for (file in smaliUtils.getSmaliFilesByName("/")) {
            val path = file.absolutePath
            if (!path.endsWith(".smali") || path.contains("/venista/")) continue
            val raw = file.readText()
            if (!raw.contains(marker)) continue
            if (raw.contains("Features;->$call")) continue
            val content = raw.lines().toMutableList()
            val range = methodRange(content, header, mustContain) ?: continue
            if (insertGuard(content, range, call, "return-void", tag)) {
                smaliUtils.writeContentIntoFile(path, content)
                Log.info("$label switch added in ${file.name}")
                done++
            }
        }
        if (done == 0) { Log.warning("$label method not found; skipping."); success("Skipped."); return }
        success("$label switch added to $done method(s).")
    }

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Typing indicator switch")
        object : InstafelTask() {
            override fun execute() = runHook(
                "indicate_activity",
                Regex("""^\.method\s+public\s+static\s+final\s+\w+\(L[^;]+;Ljava/lang/String;\)V$"""),
                "indicate_activity", "hideTyping", "ifl_typing_continue", "Typing indicator"
            )
        },
        @PInfos.TaskInfo("Read receipt switch")
        object : InstafelTask() {
            override fun execute() = runHook(
                "mark_thread_seen-",
                Regex("""^\.method\s+public\s+static\s+final\s+\w+\(Lcom/instagram/common/session/UserSession;L[^;]+;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;\)V$"""),
                "mark_thread_seen-", "hideSeen", "ifl_seen_continue", "Read receipt"
            )
        }
    )
}
