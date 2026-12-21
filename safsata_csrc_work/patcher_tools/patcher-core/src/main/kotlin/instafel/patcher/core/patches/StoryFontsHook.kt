/*
 * Story Fonts patch for Instafel forks.
 *
 * When the story text tool turns the typed text into the sticker, it copies the text through
 * Instagram's SpannableUtil and keeps only the span types on an allow-list. Instafel's story font
 * is a span, so it was dropped there and the text fell back to the normal font. This patch adds
 * Instafel's span type to that allow-list (venista.app.story.StoryFonts.allow), so the chosen
 * font stays on the sticker, on re-editing and on the posted story.
 */
package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.SearchUtils
import instafel.patcher.core.utils.modals.FileSearchResult
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import kotlinx.coroutines.runBlocking

@PInfos.PatchInfo(
    name = "Story Fonts",
    shortname = "story_fonts",
    desc = "Keeps fonts chosen from Instafel's story fonts on the story text sticker",
    isSingle = true
)
class StoryFontsHook : InstafelPatch() {
    // static void copySpans(Spannable to, Spanned from, Class... types)
    private val header = Regex(
        """^\.method\s+public\s+static\s+(?:final\s+)?(?:varargs\s+)?\w+\(Landroid/text/Spannable;Landroid/text/Spanned;\[Ljava/lang/Class;\)V\s*$"""
    )
    private val allowCall =
        "    invoke-static/range {p2 .. p2}, Lvenista/app/story/StoryFonts;->allow([Ljava/lang/Class;)[Ljava/lang/Class;\n\n    move-result-object p2\n"

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Let the story text sticker keep Instafel's font span")
        object : InstafelTask() {
            override fun execute() {
                val result = runBlocking {
                    SearchUtils.getFileContainsAllCords(
                        smaliUtils,
                        listOf(
                            listOf("SpannableUtil"),
                            listOf("(Landroid/text/Spannable;Landroid/text/Spanned;[Ljava/lang/Class;)V")
                        )
                    )
                }
                val file = when (result) {
                    is FileSearchResult.Success -> result.file
                    is FileSearchResult.NotFound ->
                        if (result.matchedFiles.size == 1) result.matchedFiles.first()
                        else { failure("SpannableUtil not found or ambiguous (${result.matchedFiles.size})."); return }
                }
                val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                if (content.any { it.contains("StoryFonts;->allow") }) { success("Already patched, skipping."); return }

                var patched = 0
                var i = 0
                while (i < content.size) {
                    if (header.matches(content[i].trim())) {
                        // insert after .locals/.registers and any .param lines, before the first instruction
                        var j = i + 1
                        var inAnnotation = false
                        while (j < content.size) {
                            val t = content[j].trim()
                            when {
                                inAnnotation -> { if (t.startsWith(".end annotation")) inAnnotation = false; j++ }
                                t.startsWith(".annotation") -> { inAnnotation = true; j++ }
                                t.isEmpty() || t.startsWith(".locals") || t.startsWith(".registers")
                                    || t.startsWith(".param") || t.startsWith(".end param") -> j++
                                else -> break
                            }
                        }
                        content.add(j, allowCall)
                        patched++
                        i = j + 1
                        continue
                    }
                    i++
                }
                if (patched != 1) { failure("Expected one span copy method in ${file.name}, found $patched."); return }
                smaliUtils.writeContentIntoFile(file.absolutePath, content)
                Log.info("Span copy in ${file.name} now keeps Instafel's story font span")
                success("Story text sticker keeps the chosen font.")
            }
        },
    )
}
