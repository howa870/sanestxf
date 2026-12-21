/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.source.SmaliParser
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.modals.LineData
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import java.io.File

@PInfos.PatchInfo(
    name = "Unlock Developer Options",
    shortname = "unlock_developer_options",
    desc = "You can unlock developer options with applying this patch!",
    isSingle = true
)
class UnlockDeveloperOptions: InstafelPatch() {

    // The gate method's obfuscated NAME differs between builds (e.g. 32-bit vs 64-bit of the same
    // version), so we match by this stable signature and, when known, the name read from the call.
    private val gateSuffix = "(Lcom/instagram/common/session/UserSession;)Z"

    override fun initializeTasks() = mutableListOf(

        @PInfos.TaskInfo("Patch IgZeroMain gate (Zero feature gate)")
        object: InstafelTask() {
            override fun execute() {
                val files = smaliUtils.getSmaliFilesByName("/com/instagram/zero/main/IgZeroMain.smali")

                if (files.size != 1) {
                    failure("IgZeroMain.smali not found or ambiguous (${files.size} matches).")
                    return
                }

                val file = files.first()

                try {
                    when (injectForceTrue(file, null)) {
                        true -> success("IgZeroMain gate forced true (const/4 v0, 0x1 after first move-result v0).")
                        false -> success("IgZeroMain gate already patched, skipping.")
                    }
                } catch (e: IllegalStateException) {
                    failure(e.message ?: "IgZeroMain patch failed.")
                    return
                }
            }
        },

        @PInfos.TaskInfo("Patch 02ys gate (time-spent gate)")
        object: InstafelTask() {
            override fun execute() {
                val refFiles = smaliUtils.getSmaliFilesByName(
                    "/com/instagram/wellbeing/timespent/listeners/InstagramTimeSpentManagerImpl.smali"
                )

                if (refFiles.size != 1) {
                    failure("InstagramTimeSpentManagerImpl.smali not found or ambiguous (${refFiles.size} matches).")
                    return
                }

                val referenceFileContent =
                    smaliUtils.getSmaliFileContent(refFiles.first().absolutePath)

                // Match the gate call by its stable (UserSession)Z signature — NOT by the method
                // name, which is obfuscated differently per build — and read whatever name it uses.
                val callRe = Regex("""->(\w+)\(Lcom/instagram/common/session/UserSession;\)Z""")
                val candidates = referenceFileContent.mapIndexedNotNull { index, line ->
                    val t = line.trim()
                    if (t.contains("invoke-static") && callRe.containsMatchIn(t)) LineData(index, line) else null
                }

                if (candidates.isEmpty()) {
                    failure("No invoke-static (UserSession)Z found in InstagramTimeSpentManagerImpl.")
                    return
                }

                var targetFile: File? = null
                var targetName: String? = null

                for (lineData in candidates) {
                    val calledName = callRe.find(lineData.content.trim())?.groupValues?.get(1) ?: continue
                    val instruction = try {
                        SmaliParser.parseInstruction(lineData.content, lineData.num)
                    } catch (e: IllegalArgumentException) {
                        Log.info("Skipping unparsable gate call at line ${lineData.num}.")
                        continue
                    }
                    val extractedClass = instruction.className.replace("LX/", "").replace(";", "")

                    val candidate = smaliUtils.getSmaliFilesByName("X/$extractedClass.smali").firstOrNull()
                        ?: smaliUtils.getSmaliFilesByName("/$extractedClass.smali").firstOrNull()
                        ?: continue

                    val targetContent = smaliUtils.getSmaliFileContent(candidate.absolutePath)

                    if (gateSpan(targetContent, calledName) != null) {
                        targetFile = candidate
                        targetName = calledName
                        break
                    }
                }

                val file = targetFile ?: run {
                    failure("No candidate validated as the 02ys gate class.")
                    return
                }

                Log.info("02ys gate class resolved to ${file.name} (method $targetName).")

                try {
                    when (injectForceTrue(file, targetName)) {
                        true -> success("02ys gate (${file.name}) forced true (const/4 v0, 0x1 after first move-result v0).")
                        false -> success("02ys gate (${file.name}) already patched, skipping.")
                    }
                } catch (e: IllegalStateException) {
                    failure(e.message ?: "02ys patch failed.")
                    return
                }
            }
        }
    )

    // ─── Shared helpers ───────────────────────────────────────────────────────

    /** The single method returning Z from a UserSession; optionally constrained to a known name. */
    private fun gateSpan(content: List<String>, name: String?): IntRange? {
        val starts = content.indices.filter { i ->
            val t = content[i].trim()
            t.startsWith(".method") && t.endsWith(gateSuffix) && (name == null || t.contains(" $name("))
        }
        if (starts.size != 1) return null
        val start = starts.first()
        val end = (start + 1 until content.size)
            .firstOrNull { content[it].trim() == ".end method" } ?: return null
        return start..end
    }

    private fun injectForceTrue(file: File, name: String?): Boolean {
        val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()

        val span = gateSpan(content, name)
            ?: throw IllegalStateException("gate method $gateSuffix not found or ambiguous in ${file.name}.")

        val moveResultIndices = (span.first..span.last)
            .filter { content[it].trim() == "move-result v0" }

        if (moveResultIndices.isEmpty()) {
            throw IllegalStateException("No move-result v0 in A00 of ${file.name}.")
        }

        val anchor = moveResultIndices.first()

        var j = anchor + 1
        while (j <= span.last && content[j].isBlank()) j++
        if (j <= span.last && content[j].trim() == "const/4 v0, 0x1") {
            Log.info("${file.name} already patched.")
            return false
        }

        val indent = content[anchor].takeWhile { it == ' ' || it == '\t' }
        content.add(anchor + 1, "${indent}const/4 v0, 0x1")

        smaliUtils.writeContentIntoFile(file.absolutePath, content)
        return true
    }
}
