/*
 * Hidden chats patch for Instafel forks: every NotificationManager.notify(...) in Instagram goes
 * through venista.app.features.HiddenChats.notify(...) instead, which posts it unchanged unless
 * it belongs to a hidden chat (then without name and text, or not at all when muted).
 */
package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Hidden Chats",
    shortname = "hidden_chats",
    desc = "Hidden chats' notifications show no name or text (or are muted)",
    isSingle = true
)
class HiddenChatsHook : InstafelPatch() {
    private val call = Regex(
        """^(\s*)invoke-virtual(/range)?\s+(\{[^}]*\}),\s*Landroid/app/NotificationManager;->notify\((Ljava/lang/String;ILandroid/app/Notification;|ILandroid/app/Notification;)\)V\s*$"""
    )

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Route Instagram's notifications through HiddenChats")
        object : InstafelTask() {
            override fun execute() {
                var hooked = 0
                var alreadyHooked = 0
                for (file in smaliUtils.getSmaliFilesByName("/")) {
                    if (file.path.contains("/venista/")) continue
                    val text = file.readText()
                    alreadyHooked += Regex("""Lvenista/app/features/HiddenChats;->notify\(""").findAll(text).count()
                    if (!text.contains("Landroid/app/NotificationManager;->notify(")) continue
                    var changed = false
                    val content = text.lines().map { line ->
                        val m = call.matchEntire(line) ?: return@map line
                        changed = true
                        hooked++
                        val (indent, range, regs, sig) = m.destructured
                        "${indent}invoke-static$range $regs, Lvenista/app/features/HiddenChats;->notify(Landroid/app/NotificationManager;$sig)V"
                    }
                    if (changed) smaliUtils.writeContentIntoFile(file.absolutePath, content)
                }
                Log.info("Notification calls routed: $hooked")
                if (hooked == 0 && alreadyHooked == 0) failure("No NotificationManager.notify call found.")
                else success("Routed $hooked notify calls; $alreadyHooked already routed")
            }
        },
    )
}
