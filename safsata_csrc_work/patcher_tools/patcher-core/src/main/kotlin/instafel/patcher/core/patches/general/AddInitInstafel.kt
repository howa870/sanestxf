/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches.general

import instafel.patcher.core.source.SmaliParser
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import org.apache.commons.io.FileUtils
import kotlin.system.exitProcess

@PInfos.PatchInfo(
    name = "Add Initialize Instafel",
    shortname = "add_init_instafel",
    desc = "This patch must be applied for Instafel Menu",
    isSingle = false
)
class AddInitInstafel: InstafelPatch() {

    override fun initializeTasks() = mutableListOf<InstafelTask> (
        @PInfos.TaskInfo("Find getRootContent() method")
        object: InstafelTask() {
            override fun execute() {
                val appShellResult = smaliUtils.getSmaliFilesByName("/com/instagram/app/InstagramAppShell.smali")
                val appShellFile = if (appShellResult.isEmpty() || appShellResult.size > 1) {
                    failure("InstagramAppShell file can't be found / selected.")
                    exitProcess(-1)
                } else {
                    appShellResult.first()
                }

                val fContent = smaliUtils.getSmaliFileContent(appShellFile.absolutePath).toMutableList()

                var onCreateMethodLine = -1
                var lock = false
                var inOnCreate = false

                for (i in fContent.indices) {
                    val line = fContent[i]

                    if (line.trim().startsWith(".method") && line.contains("onCreate()V")) {
                        onCreateMethodLine = i
                        inOnCreate = true
                    } else if (line.trim() == ".end method") {
                        inOnCreate = false
                    }

                    if (inOnCreate && line.contains("Landroid/app/Application;->onCreate()V")) {
                        if (i + 1 < fContent.size && fContent.subList(i + 1, minOf(i + 5, fContent.size))
                                .any { it.contains("Lvenista/app/utils/AppInit;->setContext") }) {
                            failure("This patch is applied already.")
                            return
                        }

                        val callerInstruction = SmaliParser.parseInstruction(line, i)
                        val onCreateVariableName = callerInstruction.registers.firstOrNull()
                            ?: run { failure("Application.onCreate receiver register not found."); return }

                        val unusedRegister = smaliUtils.getUnusedRegistersOfMethod(fContent, onCreateMethodLine, i)
                        Log.info("Unused register is v$unusedRegister before line $i in onCreate method")

                        val content = listOf(
                            "    invoke-static {$onCreateVariableName}, Lvenista/app/utils/AppInit;->setContext(Landroid/app/Application;)V",
                            "    new-instance v$unusedRegister, Lvenista/app/utils/AppCrashHandler;",
                            "    invoke-direct {v$unusedRegister, $onCreateVariableName}, Lvenista/app/utils/AppCrashHandler;-><init>(Landroid/content/Context;)V",
                            "    invoke-static {v$unusedRegister}, Ljava/lang/Thread;->setDefaultUncaughtExceptionHandler(Ljava/lang/Thread\$UncaughtExceptionHandler;)V"
                        )

                        val insertAt = (i + 1 until fContent.size).firstOrNull {
                            val t = fContent[it].trim()
                            t.isNotEmpty() && !t.startsWith("#")
                        } ?: (i + 1)
                        fContent.add(insertAt, content.joinToString("\n\n") + "\n")
                        inOnCreate = false
                        lock = true
                    }
                }

                if (lock) {
                    FileUtils.writeLines(appShellFile, fContent)
                    success("Initializer lines added successfully.")
                } else {
                    failure("onCreate() method not found.")
                }
            }
        }
    )
}
