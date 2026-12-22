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

class CreateIflSourceZip: Command {
    override fun execute(args: Array<String>) {
        try {
            if (args.count() == 0) {
                Log.severe("Wrong command usage type, use like that;")
                Log.severe("java -jar patcher.jar csrc <app.apk>")
                exitProcess(1)
            }

            if (!args[0].contains(".apk")) {
                Log.severe("Please select an .apk file")
                exitProcess(1)
            }
            CoreHandler.invokeKotlinObjectWithParams(
                "jobs.CreateIflZip",
                "runJob",
                arrayOf(
                    File(Paths.get(Utils.USER_DIR, args[0]).toString()).absolutePath
                )
            )
        } catch (e: Throwable) {
            e.printStackTrace()
            Log.severe("An error occurred while running command: ${e.message}")
            exitProcess(1)
        }
    }
}