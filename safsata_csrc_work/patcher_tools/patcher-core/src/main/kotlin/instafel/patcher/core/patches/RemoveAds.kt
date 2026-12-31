/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.SearchUtils
import instafel.patcher.core.utils.modals.FileSearchResult
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import kotlinx.coroutines.runBlocking
import org.apache.commons.io.FileUtils
import java.io.File
// Thanks to Swakshan to made it possible! :)
@PInfos.PatchInfo(
    name = "Remove Ads",
    shortname = "remove_ads",
    desc = "Remove Ads in Instagram",
    isSingle = true
)
class RemoveAds: InstafelPatch() {

    lateinit var removeAdsFile: File

    override fun initializeTasks() = mutableListOf(
        @PInfos.TaskInfo("Find source file")
        object: InstafelTask() {
            override fun execute() {
                when (val result = runBlocking {
                    SearchUtils.getFileContainsAllCords(smaliUtils,
                        listOf(
                            listOf("Is ad pod"),
                        ))
                }) {
                    is FileSearchResult.Success -> {
                        removeAdsFile = result.file
                        success("Remove ads source class found successfully")
                    }
                    is FileSearchResult.NotFound -> {
                        failure("Patch aborted because no any classes found.")
                    }
                }
            }
        },
        @PInfos.TaskInfo("Change method return")
        object: InstafelTask() {
            override fun execute() {
                val fContent = smaliUtils.getSmaliFileContent(removeAdsFile.absolutePath).toMutableList()
                var methodLine = -1

                fContent.forEachIndexed { index, line ->
                    if (line.contains("Is ad pod")) {
                        for (i in index downTo 0) {
                            if (fContent[i].contains(".method")) {
                                methodLine = i
                                break
                            }
                        }
                        if (methodLine != -1) return@forEachIndexed
                    }
                }

                if (methodLine != -1) {
                    val header = fContent[methodLine].trim()
                    if (!header.endsWith(")Z")) {
                        failure("Required method does not return boolean: $header")
                        return
                    }
                    val methodEnd = (methodLine + 1 until fContent.size)
                        .firstOrNull { fContent[it].trim() == ".end method" } ?: fContent.size
                    val regLine = (methodLine + 1 until methodEnd).firstOrNull {
                        val t = fContent[it].trim()
                        t.startsWith(".locals ") || t.startsWith(".registers ")
                    }
                    if (regLine != null) {
                        val t = fContent[regLine].trim()
                        val parts = t.split(Regex("\\s+"))
                        val count = parts.getOrNull(1)?.toIntOrNull() ?: 0
                        if (t.startsWith(".locals ") && count < 1) {
                            fContent[regLine] = "    .locals 1"
                        } else if (t.startsWith(".registers ") && count < 1) {
                            fContent[regLine] = "    .registers 1"
                        }
                    } else {
                        failure("No register directive found in target method.")
                        return
                    }

                    var insertAt = methodLine + 1
                    var inAnnotation = false
                    while (insertAt < methodEnd) {
                        val t = fContent[insertAt].trim()
                        when {
                            inAnnotation -> { if (t.startsWith(".end annotation")) inAnnotation = false; insertAt++ }
                            t.startsWith(".annotation") -> { inAnnotation = true; insertAt++ }
                            t.isEmpty() || t.startsWith(".locals") || t.startsWith(".registers") ||
                                t.startsWith(".param") || t.startsWith(".end param") -> insertAt++
                            else -> break
                        }
                    }

                    val lines = listOf(
                        "",
                        "    const/4 v0, 0x1",
                        "",
                        "    return v0"
                    )

                    fContent.add(insertAt, lines.joinToString("\n"))
                    FileUtils.writeLines(removeAdsFile, fContent)
                    success("Method return successfully applied")
                } else {
                    failure("Required method cannot be found.")
                }
            }
        }
    )
}
