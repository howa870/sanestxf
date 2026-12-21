/*
 * Screenshot Shield patch for Instafel forks.
 *
 * Instagram tells the other person when you screenshot a disappearing photo or a chat. The
 * screenshot detectors only report to "active sessions" that screens register with them. While
 * the shield is on, registering and reporting do nothing, so no alert is ever sent.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Screenshot Shield",
    shortname = "screenshot_shield",
    desc = "Adds a switch to the Instafel menu that stops screenshot alerts from being reported",
    isSingle = true
)
class ScreenshotShield : InstafelPatch() {

    override fun initializeTasks() = mutableListOf<InstafelTask>(

        @PInfos.TaskInfo("Silence the screenshot detectors")
        object : InstafelTask() {
            override fun execute() {
                var patched = 0
                for (file in smaliUtils.getSmaliFilesByName("/")) {
                    val path = file.absolutePath
                    if (!path.endsWith(".smali") || path.contains("/venista/")) continue
                    val raw = file.readText()
                    if (!raw.contains("Setting active session") || !raw.contains("ScreenshotDetector")) continue
                    if (raw.contains("Features;->screenshotShield")) continue
                    val content = raw.lines().toMutableList()
                    var changed = false
                    var i = 0
                    while (i < content.size) {
                        // every void method that registers an active screenshot session
                        if (content[i].trim().startsWith(".method ") && content[i].trim().endsWith(")V")) {
                            val end = (i until content.size).firstOrNull { content[it].trim() == ".end method" } ?: break
                            val hasMarker = (i until end).any { content[it].contains("Setting active session") }
                            val locals = (i + 1 until minOf(i + 6, end)).firstOrNull { content[it].trim().startsWith(".locals") }
                            val count = locals?.let { content[it].trim().removePrefix(".locals").trim().toIntOrNull() }
                            if (hasMarker && locals != null && count != null && count >= 1) {
                                content.add(
                                    locals + 1,
                                    """
    invoke-static {}, Lvenista/app/features/Features;->screenshotShield()Z

    move-result v0

    if-eqz v0, :ifl_shot_continue

    return-void

    :ifl_shot_continue
"""
                                )
                                changed = true
                                patched++
                                i = end + 1
                                continue
                            }
                            i = end
                        }
                        i++
                    }
                    if (changed) {
                        smaliUtils.writeContentIntoFile(path, content)
                        Log.info("Screenshot detector silenced in ${file.name}")
                    }
                }
                if (patched == 0) { failure("No screenshot detector registration method found."); return }
                success("Silenced $patched detector method(s).")
            }
        }
    )
}
