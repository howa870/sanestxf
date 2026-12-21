/*
 * Network block patch for Instafel forks.
 *
 * Instagram's network layer is com.instagram.api.tigon.TigonServiceLayer (the class name and the
 * startRequest* method are stable and not obfuscated). Inside the request-sending method the
 * request URI is loaded with an `iget-object ... Ljava/net/URI;`. We inject a call to
 * venista NetBlock.onRequest(uri) right after it; NetBlock throws for telemetry uploads, which
 * Instagram treats as a network failure, and leaves everything else untouched.
 *
 * Approach adapted from FeurStagram (https://github.com/jean-voila/FeurStagram), GPL-3.0.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Network Block",
    shortname = "network_block",
    desc = "Cancels telemetry/analytics uploads at the request layer (server-controllable)",
    isSingle = true
)
class NetworkBlock : InstafelPatch() {

    override fun initializeTasks() = mutableListOf<InstafelTask>(

        @PInfos.TaskInfo("Hook TigonServiceLayer.startRequest at the URI load")
        object : InstafelTask() {
            override fun execute() {
                val files = smaliUtils.getSmaliFilesByName("TigonServiceLayer.smali")
                    .filter { it.absolutePath.replace('\\', '/').endsWith("/com/instagram/api/tigon/TigonServiceLayer.smali") }
                if (files.size != 1) {
                    // fail-soft: never break the whole build if Instagram moved/renamed this
                    Log.info("TigonServiceLayer not found (${files.size}); skipping network block.")
                    success("TigonServiceLayer not found on this base; network block skipped.")
                    return
                }
                val file = files.first()
                val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()

                // find a method named startRequest* that loads a java.net.URI via iget-object
                var injected = false
                var i = 0
                while (i < content.size && !injected) {
                    val m = content[i].trim()
                    if (m.startsWith(".method") && m.contains(" startRequest")) {
                        val mEnd = (i until content.size).firstOrNull { content[it].trim() == ".end method" }
                        if (mEnd == null) { i++; continue }
                        val body = content.subList(i, mEnd)
                        if (body.any { it.contains("NetBlock;->onRequest") }) { success("Already patched, skipping."); return }
                        // iget-object vX, vY, L…;->…:Ljava/net/URI;
                        val uriIdx = (i until mEnd).firstOrNull {
                            val t = content[it].trim()
                            t.startsWith("iget-object ") && t.endsWith(":Ljava/net/URI;")
                        }
                        if (uriIdx != null) {
                            val reg = Regex("""iget-object\s+(v\d+)""").find(content[uriIdx].trim())?.groupValues?.get(1)
                            if (reg != null) {
                                content.add(uriIdx + 1,
                                    "    invoke-static/range {$reg .. $reg}, Lvenista/app/sec/NetBlock;->onRequest(Ljava/net/URI;)V")
                                injected = true
                            }
                        }
                        i = mEnd
                    }
                    i++
                }
                if (!injected) {
                    Log.info("No startRequest method loading a URI found; skipping network block.")
                    success("Request URI load not found on this base; network block skipped.")
                    return
                }
                smaliUtils.writeContentIntoFile(file.absolutePath, content)
                Log.info("Network block hook added in ${file.name}")
                success("Telemetry requests now pass through NetBlock.")
            }
        }
    )
}
