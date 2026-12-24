/*
 * Story mentions for Instafel forks.
 *
 * Instagram's media parser reads "reel_mentions" with one parseFromJsonParser call per mention.
 * Every parsed mention is handed to venista.app.media.StoryMentions.mention(), and the media
 * object the parser finally returns to StoryMentions.media(), which files the mentioned
 * @usernames under that story. The story screen shows a small "@" tag from that.
 */
package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Story Mentions",
    shortname = "story_mentions",
    desc = "Shows which accounts a story mentions",
    isSingle = true
)
class StoryMentionsHook : InstafelPatch() {
    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Hand parsed mentions and finished stories to StoryMentions")
        object : InstafelTask() {
            override fun execute() {
                // The media serializer writes "reel_mentions" from a List field of the media class,
                // one item at a time through the mention class's static writer:
                //   iget-object v1, p1, LX/06pb;->A8z:Ljava/util/List;
                //   const-string/jumbo v0, "reel_mentions"   ...   invoke-static {p0, v0}, LX/025c;->A00(...)
                // The same mention class parses the items (parseFromJsonParser).
                var mediaClass = ""
                var mentionClass = ""
                val key = Regex("""^\s*const-string(?:/jumbo)?\s+[vp]\d+,\s*"reel_mentions"\s*$""")
                val fieldRx = Regex("""iget-object\s+[vp]\d+,\s*[vp]\d+,\s*(L[^;]+;)->\w+:Ljava/util/List;""")
                val writerRx = Regex("""invoke-static\s+\{[^}]*\},\s*(L[^;]+;)->\w+\(L[^;]+;L[^;]+;\)V""")
                for (file in smaliUtils.getSmaliFilesByName("/")) {
                    if (file.path.contains("/venista/")) continue
                    val text = file.readText()
                    if (!text.contains("\"reel_mentions\"")) continue
                    val content = text.lines()
                    for (at in content.indices) {
                        if (!key.matches(content[at])) continue
                        val field = (maxOf(0, at - 6) until at).mapNotNull {
                            fieldRx.find(content[it])?.groupValues?.get(1)
                        }.lastOrNull() ?: continue
                        val mediaSmali = smaliUtils.getSmaliFilesByName(field.removePrefix("L").removeSuffix(";") + ".smali").firstOrNull() ?: continue
                        if (!mediaSmali.readText().contains(" constructor <init>(")) continue
                        val writers = (at + 1 until minOf(content.size, at + 35))
                            .mapNotNull { writerRx.find(content[it])?.groupValues?.get(1) }
                            .distinct()
                        val validMention = writers.firstOrNull { cand ->
                            val cf = smaliUtils.getSmaliFilesByName(cand.removePrefix("L").removeSuffix(";") + ".smali").firstOrNull()
                            cf != null && cf.readText().lineSequence().any { ln ->
                                val t = ln.trim()
                                t.startsWith(".method") && t.contains("parseFromJsonParser(") && !t.contains(" abstract ")
                            }
                        }
                        if (validMention != null) {
                            mediaClass = field
                            mentionClass = validMention
                            break
                        }
                    }
                    if (mediaClass.isNotEmpty()) break
                }
                if (mediaClass.isEmpty()) { Log.warning("reel_mentions mention parser not found; skipping."); success("Skipped."); return }
                Log.info("Story mentions: media $mediaClass, mention $mentionClass")

                // 1) every parsed mention
                val mf = smaliUtils.getSmaliFilesByName(mentionClass.removePrefix("L").removeSuffix(";") + ".smali").firstOrNull()
                    ?: run { failure("Mention class file not found."); return }
                val mc = smaliUtils.getSmaliFileContent(mf.absolutePath).toMutableList()
                var parsed = 0
                var parsedExisting = 0
                // walk forward, marking parse methods; skip methods already hooked
                var j = 0
                var inParse = false
                while (j < mc.size) {
                    val t = mc[j].trim()
                    if (t.startsWith(".method")) inParse = t.contains("parseFromJsonParser(") && !t.contains(" abstract ")
                    if (t == ".end method") inParse = false
                    if (inParse) {
                        val m = Regex("""^(\s*)return-object\s+([vp]\d+)\s*$""").matchEntire(mc[j])
                        if (m != null) {
                            if (j > 0 && mc[j - 1].contains("StoryMentions;->mention")) { parsedExisting++; j++; continue }
                            val (ind, reg) = m.destructured
                            mc.add(j, "${ind}invoke-static/range {$reg .. $reg}, Lvenista/app/media/StoryMentions;->mention(Ljava/lang/Object;)V\n")
                            parsed++
                            j += 2
                            continue
                        }
                    }
                    j++
                }
                if (parsed == 0 && parsedExisting == 0) { failure("No parseFromJsonParser in $mentionClass"); return }

                // 2) every finished media object (end of its constructors)
                val df = smaliUtils.getSmaliFilesByName(mediaClass.removePrefix("L").removeSuffix(";") + ".smali").firstOrNull()
                    ?: run { failure("Media class file not found."); return }
                val dc = smaliUtils.getSmaliFileContent(df.absolutePath).toMutableList()
                var built = 0
                var builtExisting = 0
                var inInit = false
                j = 0
                while (j < dc.size) {
                    val t = dc[j].trim()
                    if (t.startsWith(".method")) inInit = t.contains(" constructor <init>(")
                    if (t == ".end method") inInit = false
                    if (inInit && Regex("""^\s*return-void\s*$""").matches(dc[j])) {
                        if (j > 0 && dc[j - 1].contains("StoryMentions;->media")) { builtExisting++; j++; continue }
                        val ind = dc[j].takeWhile { it == ' ' }
                        dc.add(j, "${ind}invoke-static/range {p0 .. p0}, Lvenista/app/media/StoryMentions;->media(Ljava/lang/Object;)V\n")
                        built++
                        j += 2
                        continue
                    }
                    j++
                }
                if (built == 0 && builtExisting == 0) { failure("No constructor in $mediaClass"); return }
                // Commit both validated edits only after discovery and transformation succeeded.
                smaliUtils.writeContentIntoFile(mf.absolutePath, mc)
                smaliUtils.writeContentIntoFile(df.absolutePath, dc)
                success("Mentions: $parsed new / $parsedExisting existing parse hook(s) in $mentionClass, $built new / $builtExisting existing constructor hook(s) of $mediaClass")
            }
        },
    )
}
