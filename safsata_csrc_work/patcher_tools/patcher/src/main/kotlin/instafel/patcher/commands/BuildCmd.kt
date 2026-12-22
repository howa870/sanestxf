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

class BuildCmd: Command {
    override fun execute(args: Array<String>) {
        try {
            if (args.count() == 0) {
                Log.severe("Wrong command usage type, use like that;")
                Log.severe("java -jar patcher.jar build <folder>")
                exitProcess(1)
            }

            val srcFolder = File(Paths.get(Utils.USER_DIR, args[0]).toString())

            if (!srcFolder.exists()) {
                Log.severe("The specified folder does not exist: ${srcFolder.absolutePath}")
                exitProcess(1)
            }

            CoreHandler.invokeKotlinObjectWithParams(
                "jobs.BuildProject",
                "runJob",
                arrayOf(
                    srcFolder,
                    Utils.PROP_CORE_COMMIT,
                    Utils.PROP_CLI_PROJECT_TAG,
                    Utils.PROP_CLI_VERSION
                )
            )
        } catch (e: Throwable) {
            e.printStackTrace()
            Log.severe("Error while running command: ${e.message}")
            exitProcess(1)
        }
    }
}