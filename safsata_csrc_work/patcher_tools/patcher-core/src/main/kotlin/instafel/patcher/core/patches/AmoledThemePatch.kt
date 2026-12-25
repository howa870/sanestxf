/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import java.io.File

@PInfos.PatchInfo(
    name = "AMOLED Theme",
    shortname = "amoled_theme",
    desc = "Unified Light/Dark mode audit keeping Instagram native Resources, Compose, Prism, and Display P3 intact (no AMOLED overrides).",
    isSingle = true
)
class AmoledThemePatch : InstafelPatch() {

    override fun initializeTasks(): MutableList<InstafelTask> = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Audit Instagram native Light/Dark theme layers (Resources, IGDS, Manifest)")
        object : InstafelTask() {
            override fun execute() {
                val sourcesDir = File(Utils.mergePaths(Env.PROJECT_DIR, "sources"))
                val resDir = File(sourcesDir, "res")
                val nightDirs = resDir.listFiles { f ->
                    f.isDirectory && f.name.startsWith("values-night")
                }?.map { it.name }?.sorted().orEmpty()

                val manifestFile = File(sourcesDir, "AndroidManifest.xml")
                var uiModeConfigCount = 0
                var forceDarkRefs = 0
                if (manifestFile.isFile) {
                    val manifest = manifestFile.readText(Charsets.UTF_8)
                    uiModeConfigCount = Regex("android:configChanges=\"[^\"]*\\buiMode\\b[^\"]*\"")
                        .findAll(manifest).count()
                    forceDarkRefs = Regex("android:forceDarkAllowed=\"true\"")
                        .findAll(manifest).count()
                }

                val colorsFile = File(Utils.mergePaths(resDir.absolutePath, "values", "colors.xml"))
                val igdsColorCount = if (colorsFile.isFile) {
                    Regex("name=\"igds_color_[^\"]+\"")
                        .findAll(colorsFile.readText(Charsets.UTF_8)).count()
                } else 0

                val nightColorsFile = File(Utils.mergePaths(resDir.absolutePath, "values-night", "colors.xml"))
                val nightIgdsColorCount = if (nightColorsFile.isFile) {
                    Regex("name=\"igds_color_[^\"]+\"")
                        .findAll(nightColorsFile.readText(Charsets.UTF_8)).count()
                } else 0

                Log.info(
                    "SAFSATA Unified Light/Dark: nightDirs=${nightDirs.joinToString(",")}, " +
                        "igdsColors=$igdsColorCount, nightIgdsColors=$nightIgdsColorCount, " +
                        "manifestUiModeActivities=$uiModeConfigCount, forceDarkAllowedTrue=$forceDarkRefs"
                )
                Log.info(
                    "SAFSATA Unified Light/Dark: Runtime switching is driven by InstagramThemeEngine " +
                        "(UiModeManager.setApplicationNightMode + AppCompatDelegate + night-mask-only Configuration). " +
                        "No AMOLED #000000 overrides applied; Display P3 / colorMode / media colors preserved."
                )
                success(
                    "Native Light/Dark layers audited (nightDirs=${nightDirs.size}, " +
                        "uiModeActivities=$uiModeConfigCount, forceDarkTrue=$forceDarkRefs)"
                )
            }
        }
    )
}
