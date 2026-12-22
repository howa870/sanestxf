/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.commands

import instafel.patcher.handlers.Command
import instafel.patcher.handlers.CoreHandler
import instafel.patcher.utils.Log
import instafel.patcher.utils.Utils
import java.io.File
import java.nio.file.Paths
import kotlin.system.exitProcess

class InitProject: Command {
    override fun execute(args: Array<String>) {
        try {
            if (args.count() != 0) {
                val fileArgument = args.first()
                if (fileArgument.contains(".apk") || fileArgument.contains(".zip")) {
                    val apkFile = File(Paths.get(Utils.USER_DIR, fileArgument).toString())

                    if (!apkFile.exists()) {
                        Log.severe("The specified file does not exist: ${apkFile.absolutePath}")
                        exitProcess(1)
                    }

                    CoreHandler.invokeKotlinObjectWithParams(
                        "jobs.InitProject",
                        "runJob",
                        arrayOf(
                            File(Utils.USER_DIR),
                            apkFile
                        )
                    )
                } else {
                    Log.severe("Please select an .apk file")
                    exitProcess(1)
                }
            } else {
                Log.severe("Wrong command usage, use like that;")
                Log.severe("java -jar patcher.jar init instagram.apk")
                exitProcess(1)
            }
        } catch (e: Throwable) {
            e.printStackTrace()
            Log.severe("An error occurred while running command tasks: ${e.message}")
            exitProcess(1)
        }
    }
}