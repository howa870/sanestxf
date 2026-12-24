/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

/* Thanks to piko patches */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import java.io.File

@PInfos.PatchInfo(
    name = "AMOLED Theme",
    shortname = "amoled_theme",
    desc = "Routes Compose Prism dark base colors through SAFSATA's runtime theme mode (keeps Dark Gray distinct from AMOLED).",
    isSingle = true
)
class AmoledThemePatch : InstafelPatch() {

    override fun initializeTasks() = mutableListOf(

        @PInfos.TaskInfo("Preserve native night resources for runtime Dark Gray vs AMOLED")
        object : InstafelTask() {
            override fun execute() {
                // Static XML overrides in values-night/colors.xml and styles.xml (EffectDarkMode,
                // IgdsPrismSemanticColorsExperimentDark, IgdsPrismGrayOverridesDark) are intentionally
                // NOT forced to @color/bds_black at build time so Dark Gray remains distinct from
                // True Black AMOLED. Runtime AMOLED/Dark/Light/Custom coloring is handled by
                // InstagramThemeEngine and SafsataThemes.
                Log.info("Preserved native values-night colors and dark styles (no forced #000000 XML lock).")
                success("Native dark resources preserved for runtime theming")
            }
        },

        @PInfos.TaskInfo("Hook Prism Compose dark base colors to runtime SafsataThemes")
        object : InstafelTask() {
            override fun execute() {
                val projectDir = getProjectDir()
                val targets = listOf(
                    "BasePrismColors.smali" to "BLACK",
                    "BasePrismColorsV2.smali" to "GRAY_1600"
                )

                var patched = 0
                var alreadyHooked = 0
                targets.forEach { (fileName, fieldName) ->
                    val file = projectDir.walkTopDown()
                        .firstOrNull { it.isFile && it.name == fileName }

                    if (file == null) {
                        Log.info("$fileName not found (skipping)")
                    } else {
                        when (hookPrismFieldRuntime(file, fieldName)) {
                            HookResult.PATCHED -> patched++
                            HookResult.ALREADY_HOOKED -> alreadyHooked++
                            HookResult.SKIPPED -> Log.info("$fileName $fieldName not hooked")
                        }
                    }
                }

                when {
                    patched > 0 -> success("Hooked $patched Prism Compose field(s) to runtime SafsataThemes")
                    alreadyHooked > 0 -> success("Prism Compose fields already hooked ($alreadyHooked)")
                    else -> Log.info("No Prism Compose fields modified (runtime View engine still handles themes)")
                }
            }
        }
    )

    private enum class HookResult { PATCHED, ALREADY_HOOKED, SKIPPED }

    private fun getProjectDir(): File {
        val field = smaliUtils.javaClass.getDeclaredField("projectDir")
        field.isAccessible = true
        val path = field.get(smaliUtils) as String
        return File(path)
    }

    /**
     * Replaces static build-time black forcing with a safe runtime call right before sput-wide:
     *   invoke-static/range {vN .. v(N+1)}, Lvenista/app/ui/SafsataThemes;->resolvePrismDarkColor(J)J
     *   move-result-wide vN
     * Uses invoke-static/range so high registers (>= v15) work cleanly without allocating extra locals.
     */
    private fun hookPrismFieldRuntime(file: File, fieldName: String): HookResult {
        val lines = file.readLines().toMutableList()
        val fieldSuffix = "->$fieldName:J"
        val hookSig = "Lvenista/app/ui/SafsataThemes;->resolvePrismDarkColor(J)J"
        val sputRegex = Regex("""^sput-wide\s+(v\d+)\s*,\s*.*""")
        val constRegex = Regex("""^const-wide(?:/\w+)?\s+(v\d+)\s*,""")
        val regNumRegex = Regex("""^v(\d+)$""")

        var storeFound = false
        var changed = false
        var sawExistingHook = false

        var i = 0
        while (i < lines.size) {
            val trimmed = lines[i].trim()
            if (!trimmed.startsWith("sput-wide") || !trimmed.contains(fieldSuffix)) {
                i++
                continue
            }
            storeFound = true

            // Idempotency check: skip if already routed through resolvePrismDarkColor
            val lookbackStart = maxOf(0, i - 6)
            if ((lookbackStart until i).any { lines[it].contains(hookSig) }) {
                sawExistingHook = true
                i++
                continue
            }

            val sputMatch = sputRegex.find(trimmed)
            if (sputMatch == null) {
                Log.info("Skipping $fieldName in ${file.name}: unexpected sput-wide format ($trimmed)")
                i++
                continue
            }
            val sputReg = sputMatch.groupValues[1]
            val regNumMatch = regNumRegex.matchEntire(sputReg)
            if (regNumMatch == null) {
                Log.info("Skipping $fieldName in ${file.name}: unsupported register $sputReg")
                i++
                continue
            }

            // Confirm a matching const-wide initializes this same wide register pair nearby
            var hasMatchingConst = false
            for (j in i - 1 downTo maxOf(0, i - 20)) {
                val prev = lines[j].trim()
                val constMatch = constRegex.find(prev)
                if (constMatch != null && constMatch.groupValues[1] == sputReg) {
                    hasMatchingConst = true
                    break
                }
                if (prev.startsWith("sput-wide") || prev.startsWith(".method")) {
                    break
                }
            }
            if (!hasMatchingConst) {
                Log.info("Skipping $fieldName in ${file.name}: no matching const-wide for $sputReg")
                i++
                continue
            }

            val regNum = regNumMatch.groupValues[1].toInt()
            val nextReg = "v${regNum + 1}"
            val indent = lines[i].takeWhile { it == ' ' || it == '\t' }

            lines.add(i, "${indent}move-result-wide $sputReg")
            lines.add(i, "${indent}invoke-static/range {$sputReg .. $nextReg}, $hookSig")
            changed = true
            Log.info("Runtime-hooked ${file.name}->$fieldName via $sputReg..$nextReg")
            i += 3
        }

        if (changed) {
            file.writeText(lines.joinToString("\n", postfix = "\n"))
            return HookResult.PATCHED
        }
        if (sawExistingHook) return HookResult.ALREADY_HOOKED
        if (!storeFound) Log.info("$fieldName store not found in ${file.name}")
        return HookResult.SKIPPED
    }
}
