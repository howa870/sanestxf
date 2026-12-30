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
                        failure("Matched method does not return boolean (Z): $header")
                        return
                    }
                    var localsLine = -1
                    for (i in methodLine + 1 until minOf(methodLine + 10, fContent.size)) {
                        val t = fContent[i].trim()
                        if (t.startsWith(".locals ")) {
                            localsLine = i
                            break
                        }
                        if (t.startsWith(".end method")) break
                    }
                    if (localsLine == -1) {
                        failure("Could not find .locals directive for RemoveAds target method.")
                        return
                    }
                    val currentLocals = fContent[localsLine].trim().removePrefix(".locals ").trim().toIntOrNull()
                    if (currentLocals == null) {
                        failure("Invalid .locals directive in RemoveAds target method.")
                        return
                    }
                    if (currentLocals < 1) {
                        fContent[localsLine] = fContent[localsLine].replace(".locals $currentLocals", ".locals 1")
                    }
                    val lines = listOf(
                        "",
                        "    const/4 v0, 0x1",
                        "",
                        "    return v0"
                    )

                    fContent.add(localsLine + 1, lines.joinToString("\n"))
                    FileUtils.writeLines(removeAdsFile, fContent)
                    success("Method return successfully applied")
                } else {
                    failure("Required method cannot be found.")
                }
            }
        }
    )
}
