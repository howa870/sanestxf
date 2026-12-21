/*
 * Ghost Stories patch for Instafel forks.
 *
 * Instagram collects the stories you view in a "pending seen state" map and later sends it to
 * media/seen/. The only place an entry is created is one static helper, so skipping it while
 * Ghost mode is on keeps your views from ever being reported. Instagram's names change every
 * release, so the helper is found from strings and its signature, never by name.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.SearchUtils
import instafel.patcher.core.utils.modals.FileSearchResult
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import kotlinx.coroutines.runBlocking
import java.io.File

@PInfos.PatchInfo(
    name = "Ghost Stories",
    shortname = "ghost_stories",
    desc = "Adds a Ghost mode switch to the Instafel menu that stops story views from being reported",
    isSingle = true
)
class GhostStories : InstafelPatch() {

    lateinit var seenStateFile: File

    override fun initializeTasks() = mutableListOf(

        @PInfos.TaskInfo("Find the story seen-state class")
        object : InstafelTask() {
            override fun execute() {
                val result = runBlocking {
                    SearchUtils.getFileContainsAllCords(
                        smaliUtils,
                        listOf(
                            listOf("media/seen/?reel=%s&live_vod=0"),
                            listOf("\"reel_media_skipped\""),
                            listOf("\"force_seen_story_ids\"")
                        )
                    )
                }
                seenStateFile = when (result) {
                    is FileSearchResult.Success -> result.file
                    is FileSearchResult.NotFound -> {
                        if (result.matchedFiles.size == 1) result.matchedFiles.first()
                        else {
                            failure("Seen-state class not found or ambiguous (${result.matchedFiles.size} matches).")
                            return
                        }
                    }
                }
                success("Seen-state class: ${seenStateFile.name}")
            }
        },

        @PInfos.TaskInfo("Skip recording story views while Ghost mode is on")
        object : InstafelTask() {
            override fun execute() {
                val content = smaliUtils.getSmaliFileContent(seenStateFile.absolutePath).toMutableList()
                if (content.any { it.contains("Lvenista/app/ghost/GhostMode;->isStoryGhost") }) {
                    success("Already patched, skipping.")
                    return
                }

                // static final A00(<any>, String, String, String, Map, long) -> <any object>
                val signature = Regex(
                    """^\.method\s+public\s+static\s+final\s+\w+\(L[^;]+;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/util/Map;J\)L[^;]+;\s*$"""
                )
                val methods = content.indices.filter { signature.matches(content[it].trim()) }
                if (methods.size != 1) {
                    failure("Expected exactly one recorder method, found ${methods.size}.")
                    return
                }
                val start = methods.first()
                val locals = (start + 1 until minOf(start + 6, content.size)).firstOrNull {
                    content[it].trim().startsWith(".locals")
                }
                val localCount = locals?.let { content[it].trim().removePrefix(".locals").trim().toIntOrNull() }
                if (locals == null || localCount == null || localCount < 1) {
                    failure("Recorder method has no free local register to use.")
                    return
                }

                // The method already returns null for incomplete input, so callers handle null.
                content.add(
                    locals + 1,
                    """
    invoke-static {}, Lvenista/app/ghost/GhostMode;->isStoryGhost()Z

    move-result v0

    if-eqz v0, :ifl_ghost_continue

    const/4 v0, 0x0

    return-object v0

    :ifl_ghost_continue
"""
                )
                smaliUtils.writeContentIntoFile(seenStateFile.absolutePath, content)
                Log.info("Ghost check injected after line ${locals + 1}")
                success("Story views are skipped while Ghost mode is on.")
            }
        }
    )
}
