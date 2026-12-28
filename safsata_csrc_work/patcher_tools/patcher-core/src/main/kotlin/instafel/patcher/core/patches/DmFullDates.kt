/*
 * Full dates on chat messages for Instafel forks.
 *
 * Instagram formats a message's time in one helper (found by its "EEE HH:mm" / "EEE h:mm a"
 * formats) whose (Context, long microseconds) -> String method gives "8:30 PM", "Mon 8:30 PM"
 * or "Yesterday". This patch asks venista.app.dm.DmDates first; when it answers (the switch is
 * on), its "2010/11/11 8:30 PM" is used instead.
 */
package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "DM Full Dates",
    shortname = "dm_full_dates",
    desc = "Chat message times show their full date",
    isSingle = true
)
class DmFullDates : InstafelPatch() {
    private val header = Regex("""^\.method\s+public\s+(?:final\s+)?\w+\(Landroid/content/Context;J\)Ljava/lang/String;\s*$""")

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Let DmDates format chat message times")
        object : InstafelTask() {
            override fun execute() {
                for (file in smaliUtils.getSmaliFilesByName("/")) {
                    if (file.path.contains("/venista/")) continue
                    val text = file.readText()
                    if (!text.contains("\"EEE HH:mm\"") || !text.contains("\"EEE h:mm a\"")) continue
                    if (!text.contains("(Landroid/content/Context;J)Ljava/lang/String;")) continue
                    val content = text.lines().toMutableList()
                    var patched = 0
                    var i = 0
                    while (i < content.size) {
                        if (header.matches(content[i].trim())) {
                            val isStatic = content[i].contains(" static ")
                            val args = if (isStatic) "p0 .. p2" else "p1 .. p3"
                            var j = i + 1
                            var inAnnotation = false
                            var localsAt: Int? = null
                            var registersAt: Int? = null
                            while (j < content.size) {
                                val t = content[j].trim()
                                when {
                                    inAnnotation -> { if (t.startsWith(".end annotation")) inAnnotation = false; j++ }
                                    t.startsWith(".annotation") -> { inAnnotation = true; j++ }
                                    t.startsWith(".locals") -> { localsAt = j; j++ }
                                    t.startsWith(".registers") -> { registersAt = j; j++ }
                                    t.isEmpty() || t.startsWith(".param") || t.startsWith(".end param") -> j++
                                    else -> break
                                }
                            }
                            if (localsAt != null) {
                                val n = content[localsAt].trim().split(" ").last().toIntOrNull() ?: 0
                                if (n < 1) content[localsAt] = "    .locals 1"
                            } else if (registersAt != null) {
                                val totalRegs = content[registersAt].trim().split(" ").last().toIntOrNull() ?: 0
                                val paramRegs = if (isStatic) 3 else 4
                                if (totalRegs <= paramRegs) {
                                    i++
                                    continue
                                }
                            } else {
                                content.add(i + 1, "    .locals 1")
                                j++
                            }
                            content.add(j, """
    invoke-static/range {$args}, Lvenista/app/dm/DmDates;->format(Landroid/content/Context;J)Ljava/lang/String;

    move-result-object v0

    if-eqz v0, :ifl_dates_keep

    return-object v0

    :ifl_dates_keep
""")
                            patched++
                            i = j + 1
                            continue
                        }
                        i++
                    }
                    if (patched > 0) {
                        smaliUtils.writeContentIntoFile(file.absolutePath, content)
                        Log.info("Message time formatter in ${file.name}: $patched method(s)")
                        success("Chat message times get full dates")
                        return
                    }
                }
                failure("Message time formatter not found.")
            }
        },
    )
}
