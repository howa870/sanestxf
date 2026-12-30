/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches.general

import instafel.patcher.core.source.SmaliParser
import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.SearchUtils
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.modals.FileSearchResult
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.system.exitProcess

@PInfos.PatchInfo(
    name = "Change Home Long Click",
    shortname = "change_home_long_click",
    desc = "Changes the home button long press function to call AppHomeSheet",
    isSingle = true
)
class ChangeHomeLongClick : InstafelPatch() {

    lateinit var homeLongClickClass: File
    lateinit var activityVariableName: String
    private var fNavigatorClassName: String = ""
    private var fNavigatorConstructorParams: String = ""
    private var fNavigatorSessionType: String = ""
    private var fNavigatorCreatorMethodName: String = ""
    private var fNavigatorTransitionMethodName: String = ""

    override fun initializeTasks() = mutableListOf(

        @PInfos.TaskInfo("Find home button long click smali class")
        object : InstafelTask() {
            override fun execute() {
                when (val result = runBlocking {
                    SearchUtils.getFileContainsAllCords(
                        smaliUtils,
                        listOf(
                            listOf(".super", "Ljava/lang/Object;"),
                            listOf(
                                ".implements",
                                "Landroid/view/View\$OnLongClickListener"
                            ),
                            listOf(
                                "iput-object",
                                ":Lcom/instagram/mainactivity/InstagramMainActivity;"
                            ),
                            listOf(
                                "iput-object",
                                ":Lcom/instagram/common/session/UserSession;"
                            ),
                            // .67 fix, layer 1: the target's Activity /
                            // UserSession fields are `public final synthetic`
                            // (`.field` declaration lines). The tab-controller
                            // class holding the same dependencies declares
                            // plain `public final` fields, so it fails
                            // these two groups and is excluded. (`iput`
                            // lines never contain `synthetic`, so the marker
                            // has to live on the `.field` lines.)
                            listOf(
                                ".field",
                                "public final synthetic",
                                ":Lcom/instagram/mainactivity/InstagramMainActivity;"
                            ),
                            listOf(
                                ".field",
                                "public final synthetic",
                                ":Lcom/instagram/common/session/UserSession;"
                            ),
                            listOf("\"click\""),
                            listOf("\"activity\"")
                        )
                    )
                }) {
                    is FileSearchResult.Success -> {
                        homeLongClickClass = result.file
                        success("Home long click class found successfully.")
                    }

                    is FileSearchResult.NotFound -> {
                        // .67 fix, layer 2: on .67 the coordinate search
                        // matches two files (the true handler + a sibling
                        // long-press handler whose fields are synthetic
                        // too). Tie-break on the synthetic field count:
                        // the true handler declares exactly 5
                        // `.field public final synthetic` lines, the
                        // sibling 6. Fail closed if the tie-break does
                        // not single out one file — never take the first
                        // match (order is thread-dependent).
                        val picked = pickHomeLongClickBySyntheticFieldCount(
                            result.matchedFiles
                        )
                        if (picked != null) {
                            homeLongClickClass = picked
                            success(
                                "Home long click class found successfully " +
                                "(tie-break: " +
                                Utils.makeSmaliPathShort(picked) +
                                " declares exactly 5 synthetic fields)."
                            )
                        } else {
                            failure(
                                "No matching home long click class found. " +
                                "Candidates: " +
                                result.matchedFiles.joinToString(", ") {
                                    Utils.makeSmaliPathShort(it)
                                } + "."
                            )
                            exitProcess(-1)
                        }
                    }
                }
            }
        },

        @PInfos.TaskInfo(
            "Change onLongClick function for handle home sheet operations"
        )
        object : InstafelTask() {
            override fun execute() {
                val content = smaliUtils
                    .getSmaliFileContent(homeLongClickClass.absolutePath)
                    .toMutableList()

                activityVariableName =
                    homeLongClickClass.name.removeSuffix(".smali")

                val fieldRegex =
                    Regex("""\.field\s+public\s+final\s+synthetic\s+(A\d+):""")

                val userSessionField = smaliUtils.getContainLines(
                    content,
                    ".field",
                    "Lcom/instagram/common/session/UserSession;"
                )

                val activityField = smaliUtils.getContainLines(
                    content,
                    ".field",
                    "Lcom/instagram/mainactivity/InstagramMainActivity;"
                )

                if (
                    userSessionField.isEmpty() ||
                    activityField.isEmpty()
                ) {
                    failure("Required Activity/UserSession fields not found.")
                    exitProcess(-1)
                }

                val userSessionVariable =
                    fieldRegex
                        .find(userSessionField[0].content)
                        ?.groupValues
                        ?.getOrNull(1)

                val mainActivityVariable =
                    fieldRegex
                        .find(activityField[0].content)
                        ?.groupValues
                        ?.getOrNull(1)

                if (
                    userSessionVariable == null ||
                    mainActivityVariable == null
                ) {
                    failure("Could not extract required field names.")
                    exitProcess(-1)
                }

                val newMethod = """
                    .method public final onLongClick(Landroid/view/View;)Z
                        .registers 6

                        # "click"
                        # "activity"

                        iget-object v0, p0, LX/$activityVariableName;->$mainActivityVariable:Lcom/instagram/mainactivity/InstagramMainActivity;

                        if-nez v0, :cond_has_activity

                        const/4 v0, 0x0

                        return v0

                        :cond_has_activity
                        iget-object v1, p0, LX/$activityVariableName;->$userSessionVariable:Lcom/instagram/common/session/UserSession;

                        invoke-static {v0, v1}, Lvenista/app/utils/DevHolder;->set(Lcom/instagram/mainactivity/InstagramMainActivity;Lcom/instagram/common/session/UserSession;)V

                        new-instance v2, Lvenista/app/utils/HomeSheetHandler;

                        invoke-direct {v2, v0}, Lvenista/app/utils/HomeSheetHandler;-><init>(Landroid/content/Context;)V

                        invoke-interface {v2, p1}, Landroid/view/View${'$'}OnLongClickListener;->onLongClick(Landroid/view/View;)Z

                        move-result v0

                        return v0
                    .end method
                """.trimIndent()

                val updatedContent = smaliUtils
                    .removeMethodContent(
                        content,
                        "onLongClick",
                        "(Landroid/view/View;)Z"
                    )
                    .toMutableList()

                updatedContent.addAll(newMethod.split("\n"))

                smaliUtils.writeContentIntoFile(
                    homeLongClickClass.absolutePath,
                    updatedContent
                )

                success("Home button long press event successfully modified.")
            }
        },

        @PInfos.TaskInfo("Add DevHolder class into app/utils package.")
        object : InstafelTask() {
            override fun execute() {
                val inputStream =
                    ChangeHomeLongClick::class.java.getResourceAsStream(
                        "/patch_exts/DevHolder.smali"
                    )

                if (inputStream == null) {
                    failure("DevHolder.smali resource not found.")
                    exitProcess(-1)
                }

                val classContent = Env.slurp(inputStream)

                val filePath =
                    "${Env.PROJECT_DIR}/sources/" +
                    "${Env.Project.iflSourcesFolder}/" +
                    "venista/app/utils/DevHolder.smali"

                smaliUtils.writeContentIntoFile(
                    filePath,
                    classContent.split("\n")
                )

                success("DevHolder class successfully created.")
            }
        },

        @PInfos.TaskInfo("Resolve Instagram FragmentNavigator for native MetaConfig launcher")
        object : InstafelTask() {
            override fun execute() {
                val qeFragment = smaliUtils
                    .getSmaliFilesByName(
                        "/com/instagram/debug/quickexperiment/QuickExperimentCategoriesFragment.smali"
                    )
                    .firstOrNull()

                if (qeFragment == null) {
                    Log.warning("QuickExperimentCategoriesFragment.smali not found; native launcher wiring skipped.")
                    success("Skipped (QuickExperimentCategoriesFragment not found in this build).")
                    return
                }

                val refClass = smaliUtils
                    .getSmaliFilesByName(
                        "/com/instagram/profile/fragment/UserDetailFragment.smali"
                    )
                    .firstOrNull()

                if (refClass == null) {
                    Log.warning("UserDetailFragment.smali not found; native launcher wiring skipped.")
                    success("Skipped (UserDetailFragment not found in this build).")
                    return
                }

                val content = smaliUtils.getSmaliFileContent(refClass.absolutePath)
                val navigatorCalls = smaliUtils.getContainLines(
                    content,
                    "invoke-virtual",
                    "(Landroidx/fragment/app/Fragment;)V"
                )

                if (navigatorCalls.isEmpty()) {
                    Log.warning("FragmentNavigator call not found in UserDetailFragment; skipped.")
                    success("Skipped (FragmentNavigator call not found).")
                    return
                }

                var resolved = false
                for (matchLine in navigatorCalls) {
                    val creator = try {
                        SmaliParser.parseInstruction(content[matchLine.num].trim(), matchLine.num)
                    } catch (_: IllegalArgumentException) {
                        continue
                    }

                    if (!creator.className.startsWith("LX/")) continue
                    val candidateClass = creator.className.removePrefix("LX/").removeSuffix(";")
                    val candidateCreator = creator.methodName

                    var candidateTransition = ""
                    for (offset in 1..4) {
                        val idx = matchLine.num + offset
                        if (idx >= content.size) break
                        val line = content[idx].trim()
                        if (line.startsWith("invoke-virtual") && line.contains("LX/$candidateClass;->") && line.endsWith("()V")) {
                            val parsedTransition = try {
                                SmaliParser.parseInstruction(line, idx)
                            } catch (_: IllegalArgumentException) {
                                continue
                            }
                            candidateTransition = parsedTransition.methodName
                            break
                        }
                    }
                    if (candidateTransition.isEmpty()) continue

                    var candidateParams = ""
                    val initNeedle = "LX/$candidateClass;-><init>("
                    for (index in (matchLine.num - 1) downTo maxOf(0, matchLine.num - 15)) {
                        val line = content[index].trim()
                        if (line.contains("invoke-direct") && line.contains(initNeedle)) {
                            val start = line.indexOf("<init>(") + 7
                            val end = line.lastIndexOf(")")
                            if (start > 6 && end > start) {
                                candidateParams = line.substring(start, end)
                            }
                            break
                        }
                    }

                    if (candidateParams.isEmpty()) {
                        val navigatorFile = smaliUtils.getSmaliFilesByName("/X/$candidateClass.smali").firstOrNull()
                        if (navigatorFile != null) {
                            val navContent = smaliUtils.getSmaliFileContent(navigatorFile.absolutePath)
                            for (line in navContent) {
                                val trimmed = line.trim()
                                if (trimmed.startsWith(".method public constructor <init>(") && !trimmed.contains("<init>()V")) {
                                    val start = trimmed.indexOf("<init>(") + 7
                                    val end = trimmed.lastIndexOf(")")
                                    if (start > 6 && end > start) {
                                        candidateParams = trimmed.substring(start, end)
                                    }
                                    break
                                }
                            }
                        }
                    }

                    val ctorTypes = tokenizeDescriptor(candidateParams)
                    if (ctorTypes.size == 2 && ctorTypes[0] == "Landroidx/fragment/app/FragmentActivity;") {
                        fNavigatorClassName = candidateClass
                        fNavigatorCreatorMethodName = candidateCreator
                        fNavigatorTransitionMethodName = candidateTransition
                        fNavigatorConstructorParams = candidateParams
                        fNavigatorSessionType = ctorTypes[1]
                        resolved = true
                        break
                    }
                }

                if (!resolved) {
                    Log.warning("Unsupported FragmentNavigator signature in this build; native launcher wiring skipped.")
                    success("Skipped (FragmentNavigator signature not matched).")
                    return
                }

                success("FragmentNavigator resolved to LX/$fNavigatorClassName ($fNavigatorCreatorMethodName / $fNavigatorTransitionMethodName).")
            }
        },

        @PInfos.TaskInfo("Wire AppHomeSheet.openDeveloperOptions to native MetaConfig fragment")
        object : InstafelTask() {
            override fun execute() {
                if (
                    fNavigatorClassName.isEmpty() ||
                    fNavigatorConstructorParams.isEmpty() ||
                    fNavigatorSessionType.isEmpty() ||
                    fNavigatorCreatorMethodName.isEmpty() ||
                    fNavigatorTransitionMethodName.isEmpty()
                ) {
                    success("Skipped (FragmentNavigator unavailable).")
                    return
                }

                val sheetClass = smaliUtils
                    .getSmaliFilesByName("/venista/app/utils/AppHomeSheet.smali")
                    .firstOrNull()

                if (sheetClass == null) {
                    Log.warning("AppHomeSheet.smali not found; native launcher wiring skipped.")
                    success("Skipped (AppHomeSheet.smali not found).")
                    return
                }

                val newMethod = """
                    .method public openDeveloperOptions()V
                        .registers 6

                        invoke-static {}, Lvenista/app/utils/DevHolder;->getActivity()Lcom/instagram/mainactivity/InstagramMainActivity;

                        move-result-object v0

                        invoke-static {}, Lvenista/app/utils/DevHolder;->getSession()Lcom/instagram/common/session/UserSession;

                        move-result-object v1

                        if-eqz v0, :cond_missing_dev

                        if-eqz v1, :cond_missing_dev

                        :try_start_dev
                        check-cast v0, Landroidx/fragment/app/FragmentActivity;

                        check-cast v1, $fNavigatorSessionType

                        new-instance v2, Lcom/instagram/debug/quickexperiment/QuickExperimentCategoriesFragment;

                        invoke-direct {v2}, Lcom/instagram/debug/quickexperiment/QuickExperimentCategoriesFragment;-><init>()V

                        new-instance v3, LX/$fNavigatorClassName;

                        invoke-direct {v3, v0, v1}, LX/$fNavigatorClassName;-><init>($fNavigatorConstructorParams)V

                        invoke-virtual {v3, v2}, LX/$fNavigatorClassName;->$fNavigatorCreatorMethodName(Landroidx/fragment/app/Fragment;)V

                        invoke-virtual {v3}, LX/$fNavigatorClassName;->$fNavigatorTransitionMethodName()V
                        :try_end_dev
                        .catch Ljava/lang/Throwable; {:try_start_dev .. :try_end_dev} :catch_dev

                        invoke-virtual {p0}, Lvenista/app/utils/AppHomeSheet;->dismissSheetDialog()V

                        return-void

                        :catch_dev
                        move-exception v4

                        invoke-virtual {p0, v4}, Lvenista/app/utils/AppHomeSheet;->onDeveloperOptionsError(Ljava/lang/Throwable;)V

                        return-void

                        :cond_missing_dev
                        const/4 v4, 0x0

                        invoke-virtual {p0, v4}, Lvenista/app/utils/AppHomeSheet;->onDeveloperOptionsError(Ljava/lang/Throwable;)V

                        return-void
                    .end method
                """.trimIndent()

                val content = smaliUtils
                    .getSmaliFileContent(sheetClass.absolutePath)
                    .toMutableList()

                val updatedContent = smaliUtils
                    .removeMethodContent(content, "openDeveloperOptions", "()V")
                    .toMutableList()

                updatedContent.addAll(newMethod.split("\n"))
                smaliUtils.writeContentIntoFile(sheetClass.absolutePath, updatedContent)

                success("AppHomeSheet.openDeveloperOptions wired to QuickExperimentCategoriesFragment.")
            }
        }
    )

    companion object {
        /**
         * .67 fix, layer 2 — the true home long-click handler declares
         * exactly this many `.field public final synthetic` lines (5:
         * UserSession, InstagramMainActivity, the tab-controller, 03dm,
         * Function1). The sibling long-press handler for another tab
         * declares 6 (one extra tab-component field).
         */
        private const val HOME_LONG_CLICK_SYNTHETIC_FIELD_COUNT = 5
    }

    /**
     * .67 fix, layer 2 — structural tie-break for the coordinate search.
     * Returns the single candidate declaring exactly
     * [HOME_LONG_CLICK_SYNTHETIC_FIELD_COUNT] synthetic fields, or null
     * when zero or more than one qualify (fail closed).
     */
    private fun pickHomeLongClickBySyntheticFieldCount(
        candidates: List<File>
    ): File? {
        if (candidates.isEmpty()) return null
        val qualified = candidates.filter { file ->
            countSyntheticFields(file) ==
                HOME_LONG_CLICK_SYNTHETIC_FIELD_COUNT
        }
        return if (qualified.size == 1) qualified[0] else null
    }

    private fun countSyntheticFields(file: File): Int {
        return try {
            smaliUtils.getSmaliFileContent(file.absolutePath).count { line ->
                line.contains(".field") &&
                    line.contains("public final synthetic")
            }
        } catch (e: Exception) {
            -1
        }
    }

    private fun tokenizeDescriptor(desc: String): List<String> {
        val types = mutableListOf<String>()
        var i = 0
        while (i < desc.length) {
            val start = i
            while (i < desc.length && desc[i] == '[') i++
            if (i >= desc.length) return emptyList()
            when (desc[i]) {
                'L' -> {
                    val semi = desc.indexOf(';', i)
                    if (semi < 0) return emptyList()
                    i = semi + 1
                }
                'Z', 'B', 'S', 'C', 'I', 'J', 'F', 'D' -> i++
                else -> return emptyList()
            }
            types.add(desc.substring(start, i))
        }
        return types
    }
}