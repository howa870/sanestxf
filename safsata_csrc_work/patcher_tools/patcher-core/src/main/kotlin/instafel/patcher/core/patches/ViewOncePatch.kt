/*
 * View Once patch for Instafel forks (written from scratch).
 *
 * Instagram parses each disappearing photo/video and voice message into a model from JSON that has
 * "view_mode" and "seen_count". Before those parsers return, the model is handed to
 * venista.app.features.ViewOnce, which makes it permanent when the switch is on.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "View Once",
    shortname = "view_once",
    desc = "Adds a switch that keeps view-once photos and voice messages replayable",
    isSingle = true
)
class ViewOncePatch : InstafelPatch() {

    override fun initializeTasks() = mutableListOf<InstafelTask>(

        @PInfos.TaskInfo("Hand parsed media models to the view-once switch")
        object : InstafelTask() {
            override fun execute() {
                val returnObject = Regex("""^return-object ([vp]\d+)$""")
                var done = 0
                for (file in smaliUtils.getSmaliFilesByName("/")) {
                    val path = file.absolutePath
                    if (!path.endsWith(".smali") || path.contains("/venista/")) continue
                    val raw = file.readText()
                    if (!raw.contains("\"view_mode\"") || !raw.contains("\"seen_count\"")) continue
                    val content = raw.lines().toMutableList()
                    var found = false
                    var changed = false
                    var i = 0
                    while (i < content.size) {
                        if (!content[i].trim().startsWith(".method") || !content[i].contains(" unsafeParseFromJson(")) { i++; continue }
                        val start = i
                        val end = (start until content.size).firstOrNull { content[it].trim() == ".end method" } ?: break
                        val body = content.subList(start, end)
                        if (body.any { it.contains("\"view_mode\"") } && body.any { it.contains("\"seen_count\"") }) {
                            found = true
                            for (at in end - 1 downTo start + 1) {
                                val register = returnObject.find(content[at].trim())?.groupValues?.get(1) ?: continue
                                if (at > start && content[at - 1].contains("ViewOnce;->keep")) continue
                                content.add(at, "    invoke-static/range {$register .. $register}, Lvenista/app/features/ViewOnce;->keep(Ljava/lang/Object;)V\n")
                                changed = true
                            }
                        }
                        i = end + 1
                    }
                    if (!found) continue
                    if (changed) smaliUtils.writeContentIntoFile(path, content)
                    Log.info("View-once switch ${if (changed) "updated" else "already present"} in ${file.name}")
                    done++
                }
                if (done == 0) { failure("View-once media parsers not found."); return }
                success("View-once switch added to $done parser(s).")
            }
        }
    )
}
