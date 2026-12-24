/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "AMOLED Theme",
    shortname = "amoled_theme",
    desc = "Preserves Instagram native Light/Dark colors untouched (SAFSATA ULTRA LUXURY themes SAFSATA UI only).",
    isSingle = true
)
class AmoledThemePatch : InstafelPatch() {

    override fun initializeTasks(): MutableList<InstafelTask> = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Preserve Instagram native resources and Compose colors untouched")
        object : InstafelTask() {
            override fun execute() {
                Log.info("SAFSATA ULTRA LUXURY: Instagram native XML/Compose colors preserved 100% untouched.")
                success("Instagram native colors preserved untouched")
            }
        }
    )
}
