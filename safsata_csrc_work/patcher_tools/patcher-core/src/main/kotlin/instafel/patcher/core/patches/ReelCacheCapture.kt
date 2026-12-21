/*
 * Reel cache capture patch for Instafel forks.
 *
 * Instagram keeps every user's story tray entry in com.instagram.reels.store.ReelResponseCache as
 * it loads them (REST: /feed/reels_tray/, /feed/user/<id>/story/, highlights). The cache's add
 * method takes (String key, List items, boolean). We hand that list to venista MediaCapture, which
 * serializes each reel (a Pando tree) to JSON and keeps it — the owner, the story media with its
 * tappable mentions and expiry, and a broadcast object when the user is live. Resolving from our
 * stored JSON survives Instagram's model-class reshuffles, unlike the old live-model finders.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Reel Cache Capture",
    shortname = "reel_cache_capture",
    desc = "Captures stories and live broadcasts from Instagram's own reel cache as JSON",
    isSingle = true
)
class ReelCacheCapture : InstafelPatch() {

    override fun initializeTasks() = mutableListOf<InstafelTask>(

        @PInfos.TaskInfo("Hook the reel cache's add method")
        object : InstafelTask() {
            override fun execute() {
                // official 460 keeps the class name but under …/reels/store/responsecache/
                val files = smaliUtils.getSmaliFilesByName("ReelResponseCache.smali")
                    .filter { it.absolutePath.replace('\\', '/').endsWith("/reels/store/responsecache/ReelResponseCache.smali") }
                if (files.size != 1) {
                    // fail-soft: a future Instagram version may rename/move this. Don't break the whole
                    // build — skip capture (reports will show cache.reel=0 so we notice) and move on.
                    Log.info("ReelResponseCache not found (${files.size}); skipping reel capture (app still builds).")
                    success("Reel cache class not found on this base; capture skipped.")
                    return
                }
                val file = files.first()
                val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()

                // Which method actually carries the fetched reels varies by version (add vs vend vs
                // writeToDisk), and its obfuscated name changes every release. So hook EVERY method
                // in the class that takes a List parameter, passing that List to MediaCapture. The
                // capture dedups per tree, so hitting the same reels through more than one method is
                // harmless. This needs no fixed method name — only the stable class path.
                var hooks = 0
                var i = 0
                while (i < content.size) {
                    val line = content[i].trim()
                    if (line.startsWith(".method") && line.contains("(") && line.contains("Ljava/util/List;")) {
                        val mEnd = (i until content.size).firstOrNull { content[it].trim() == ".end method" }
                        if (mEnd == null) { i++; continue }
                        val reg = listParamRegister(line)
                        if (reg != null) {
                            val body = content.subList(i, mEnd)
                            val already = body.any { it.contains("MediaCapture;->considerReels") }
                            val first = (i + 1 until mEnd).firstOrNull {
                                val t = content[it].trim()
                                t.isNotEmpty() && !t.startsWith(".") && !t.startsWith("#") && !t.startsWith(":")
                            }
                            if (!already && first != null) {
                                // /range form so it works even when the param maps to v16 or higher
                                content.add(first, "    invoke-static/range {$reg .. $reg}, Lvenista/app/features/MediaCapture;->considerReels(Ljava/util/List;)V\n")
                                hooks++
                                i = first // content shifted; continue after the inserted line
                            }
                        }
                    }
                    i++
                }
                if (hooks == 0) {
                    Log.info("No List-taking method in ReelResponseCache to hook; skipping reel capture (app still builds).")
                    success("Reel cache has no List method on this base; capture skipped.")
                    return
                }
                smaliUtils.writeContentIntoFile(file.absolutePath, content)
                Log.info("Reel cache capture added to $hooks method(s) in ${file.name}")
                success("Hooked $hooks reel-cache method(s); cached reels now reach MediaCapture.")
            }

            /**
             * The p-register of the first java.util.List parameter in a smali method declaration,
             * or null if none. Accounts for the implicit `this` (instance methods) and for wide
             * (long/double) parameters occupying two registers.
             */
            private fun listParamRegister(methodLine: String): String? {
                val params = Regex("""\((.*)\)""").find(methodLine)?.groupValues?.get(1) ?: return null
                val isStatic = methodLine.contains(" static ")
                var p = if (isStatic) 0 else 1 // p0 is `this` on instance methods
                var k = 0
                while (k < params.length) {
                    val start = k
                    while (k < params.length && params[k] == '[') k++ // skip array dimensions
                    val isArray = k > start
                    val c = params[k]
                    val element: String
                    if (c == 'L') {
                        val end = params.indexOf(';', k)
                        if (end < 0) return null
                        element = params.substring(k, end + 1)
                        k = end + 1
                    } else {
                        element = c.toString()
                        k += 1
                    }
                    // a bare long/double occupies two registers; arrays and objects occupy one
                    val width = if (!isArray && (element == "J" || element == "D")) 2 else 1
                    if (!isArray && element == "Ljava/util/List;") return "p$p"
                    p += width
                }
                return null
            }
        }
    )
}
