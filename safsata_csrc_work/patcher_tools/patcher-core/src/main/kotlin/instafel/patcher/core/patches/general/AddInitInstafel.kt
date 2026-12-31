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
                        val windowEnd = minOf(i + 8, fContent.size)
                        if (i + 1 < fContent.size && fContent.subList(i + 1, windowEnd)
                                .any { it.contains("Lvenista/app/utils/AppInit;->setContext") || it.contains("Lvenista/app/utils/AppCrashHandler;->install") }) {
                            failure("This patch is applied already.")
                            return
                        }

                        val callerInstruction = SmaliParser.parseInstruction(line, i)
                        val onCreateVariableName = callerInstruction.registers.firstOrNull()
                            ?: run { failure("Application.onCreate receiver register not found."); return }

                        val methodEnd = (i until fContent.size).firstOrNull { fContent[it].trim() == ".end method" }
                            ?: (fContent.size - 1)
                        val hasStaticInstall = smaliUtils.getSmaliFilesByName("venista/app/utils/AppCrashHandler.smali")
                            .any { it.readText().contains("install(Landroid/content/Context;)V") }

                        val content = if (hasStaticInstall) {
                            Log.info("Using register-safe AppCrashHandler.install + invoke-static/range in InstagramAppShell.onCreate")
                            listOf(
                                "    invoke-static/range {$onCreateVariableName .. $onCreateVariableName}, Lvenista/app/utils/AppCrashHandler;->install(Landroid/content/Context;)V",
                                "    invoke-static/range {$onCreateVariableName .. $onCreateVariableName}, Lvenista/app/utils/AppInit;->setContext(Landroid/app/Application;)V"
                            )
                        } else {
                            // Legacy fallback for older bundled ifl_sources.zip without AppCrashHandler.install(Context).
                            val regLine = (onCreateMethodLine..i).firstOrNull {
                                val t = fContent[it].trim()
                                t.startsWith(".locals ") || t.startsWith(".registers ")
                            }
                            val regParts = regLine?.let { fContent[it].trim().split(Regex("\\s+")) }
                            val regDirectiveCount = regParts?.getOrNull(1)?.toIntOrNull()
                            val isRegistersForm = regLine != null && fContent[regLine].trim().startsWith(".registers")
                            val localCount = if (regDirectiveCount == null) 0 else if (isRegistersForm) (regDirectiveCount - 1).coerceAtLeast(0) else regDirectiveCount
                            val usedInMethod = Regex("""\bv(\d+)\b""")
                                .findAll(fContent.subList(onCreateMethodLine, methodEnd + 1).joinToString("\n"))
                                .mapNotNull { it.groupValues[1].toIntOrNull() }
                                .toSet()
                            val safeLocal = (0 until minOf(localCount, 16)).firstOrNull { it !in usedInMethod }
                            val p0RealIdx = when {
                                onCreateVariableName.startsWith("v") -> onCreateVariableName.drop(1).toIntOrNull() ?: 99
                                onCreateVariableName.startsWith("p") -> localCount + (onCreateVariableName.drop(1).toIntOrNull() ?: 99)
                                else -> 99
                            }
                            if (safeLocal != null && p0RealIdx <= 15) {
                                Log.info("Legacy safe register v$safeLocal chosen for AppCrashHandler in onCreate (p0RealIdx=$p0RealIdx)")
                                listOf(
                                    "    new-instance v$safeLocal, Lvenista/app/utils/AppCrashHandler;",
                                    "    invoke-direct {v$safeLocal, $onCreateVariableName}, Lvenista/app/utils/AppCrashHandler;-><init>(Landroid/content/Context;)V",
                                    "    invoke-static {v$safeLocal}, Ljava/lang/Thread;->setDefaultUncaughtExceptionHandler(Ljava/lang/Thread\$UncaughtExceptionHandler;)V",
                                    "    invoke-static/range {$onCreateVariableName .. $onCreateVariableName}, Lvenista/app/utils/AppInit;->setContext(Landroid/app/Application;)V"
                                )
                            } else {
                                Log.warning("No safe 4-bit register in InstagramAppShell.onCreate (localCount=$localCount, p0RealIdx=$p0RealIdx); calling AppInit.setContext only via /range to prevent VerifyError.")
                                listOf(
                                    "    invoke-static/range {$onCreateVariableName .. $onCreateVariableName}, Lvenista/app/utils/AppInit;->setContext(Landroid/app/Application;)V"
                                )
                            }
                        }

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
