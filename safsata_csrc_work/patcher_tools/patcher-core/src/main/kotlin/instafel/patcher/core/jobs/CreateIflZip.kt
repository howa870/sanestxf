/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.jobs

import brut.directory.ExtFile
import instafel.patcher.core.source.SourceManager
import instafel.patcher.core.source.SourceUtils
import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.LocaleUtils
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.modals.CLIJob
import instafel.patcher.core.utils.modals.pojo.PatcherLocaleInfo
import instafel.patcher.core.utils.resources.IFLResData
import instafel.patcher.core.utils.resources.ResourceParser
import org.apache.commons.io.FileUtils
import org.apache.commons.io.filefilter.PrefixFileFilter
import java.io.File
import java.nio.file.Paths
import java.util.Locale
import kotlin.system.exitProcess
import org.w3c.dom.Element
import javax.xml.transform.TransformerFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

object CreateIflZip: CLIJob {

lateinit var baseValuesDir: File  
lateinit var resDataBuilder: IFLResData.Builder  

override fun runJob(vararg args: Any) {  
    val apkPath = args.getOrNull(0) as? String  

    if (apkPath !is String) {  
        Log.severe("Arguments must be strings")  
        exitProcess(-1)  
    }  

    val apkFile = File(apkPath)  
    val outputFolder = File(  
        Utils.mergePaths(  
            Env.USER_DIR,  
            apkFile.name.replace(".apk", "") + "_temp"  
        )  
    )  

    if (outputFolder.exists()) {
        if (!apkFile.isFile) {
            Log.severe("Input APK does not exist: ${apkFile.absolutePath}")
            exitProcess(1)
        }
        Log.info("Removing stale output folder before fresh decompile: ${outputFolder.absolutePath}")
        FileUtils.deleteDirectory(outputFolder)
    }
    Env.PROJECT_DIR = SourceUtils.createTempSourceDir(apkFile.name)
    val sourceManager = SourceManager().apply {
        config = SourceUtils.getDefaultIflConfigDecoder(config)
        config.frameworkDirectory = SourceUtils.getDefaultFrameworkDirectory()
        decompile(
            ExtFile(
                Utils.mergePaths(apkFile.absolutePath)
            )
        )
    }
    Log.info("Base APK succesfully decompiled.")  

    baseValuesDir = File(  
        Utils.mergePaths(  
            Env.PROJECT_DIR,  
            "sources",  
            "res",  
            "values"  
        )  
    )  

    copyInstafelSmaliSources()  
    copyRawSources()  
}  

fun copyInstafelSmaliSources() {
    Log.info("Copying Instafel smali sources")
    // Multidex splits venista/app across smali/ and smali_classes2..N/, so merge every shard.
    val sourcesRoot = File(Utils.mergePaths(Env.PROJECT_DIR, "sources"))
    fun smaliOrder(name: String): Int {
        if (name == "smali") return 1
        val suffix = name.removePrefix("smali_classes")
        return suffix.toIntOrNull() ?: Int.MAX_VALUE
    }
    val smaliDirs = (sourcesRoot.listFiles { f ->
        f.isDirectory && (f.name == "smali" || f.name.startsWith("smali_classes"))
    } ?: emptyArray())
        .sortedWith(compareBy({ smaliOrder(it.name) }, { it.name }))

    val matchedShards = mutableListOf<Pair<File, File>>()
    for (dir in smaliDirs) {
        val candidate = File(Utils.mergePaths(dir.absolutePath, "venista", "app"))
        if (candidate.isDirectory) {
            matchedShards.add(dir to candidate)
        }
    }

    if (matchedShards.isEmpty()) {
        throw java.io.FileNotFoundException(
            "venista/app not found in any smali folder under $sourcesRoot (dirs: ${smaliDirs.map { it.name }})"
        )
    }

    val smaliRoot = File(Utils.mergePaths(Env.PROJECT_DIR, "smali_sources"))
    if (smaliRoot.exists()) {
        FileUtils.deleteDirectory(smaliRoot)
    }
    val destAppRoot = File(Utils.mergePaths(smaliRoot.absolutePath, "app"))
    FileUtils.forceMkdir(destAppRoot)

    val seenOrigin = mutableMapOf<String, String>()
    var copiedFiles = 0
    var identicalDuplicates = 0

    for ((shardDir, appDir) in matchedShards) {
        val files = appDir.walkTopDown().filter { it.isFile }.sortedBy { it.absolutePath }.toList()
        for (srcFile in files) {
            val relPath = srcFile.relativeTo(appDir).path.replace(File.separatorChar, '/')
            val destFile = File(destAppRoot, relPath)
            val prevOrigin = seenOrigin[relPath]
            if (prevOrigin != null) {
                val same = FileUtils.contentEquals(srcFile, destFile)
                if (!same) {
                    throw IllegalStateException(
                        "Conflicting class file '$relPath' found in both $prevOrigin and ${shardDir.name}"
                    )
                }
                identicalDuplicates++
                Log.info("Skipping identical duplicate '$relPath' (${shardDir.name}, already from $prevOrigin)")
                continue
            }
            destFile.parentFile?.let { FileUtils.forceMkdir(it) }
            FileUtils.copyFile(srcFile, destFile)
            seenOrigin[relPath] = shardDir.name
            copiedFiles++
        }
        Log.info("Merged ${files.size} file(s) from ${shardDir.name}/venista/app")
    }

    Log.info("Scanned ${smaliDirs.size} smali folder(s); merged ${matchedShards.size} shard(s): ${matchedShards.map { it.first.name }}")
    Log.info("Smali sources successfully copied: $copiedFiles unique file(s), $identicalDuplicates identical duplicate(s) skipped")
}

fun copyRawSources() {  
    Log.info("Copying Instafel resources into /res folder")  

    val resFolder = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res"))  
    if (!resFolder.exists()) {  
        FileUtils.forceMkdir(resFolder)  
    }  

    copyRawResource("drawable")  
    copyRawResource("layout")  
    parseResources()  

    val outSourcesZip = File(Utils.mergePaths(Env.PROJECT_DIR, "ifl_sources.zip"))
    val outResourcesZip = File(Utils.mergePaths(Env.PROJECT_DIR, "ifl_resources.zip"))
    val outDataXml = File(Utils.mergePaths(Env.PROJECT_DIR, "ifl_data.xml"))

    Utils.zipDirectory(
        Paths.get(Utils.mergePaths(Env.PROJECT_DIR, "smali_sources")),
        outSourcesZip.toPath()
    )
    Utils.zipDirectory(
        Paths.get(Utils.mergePaths(Env.PROJECT_DIR, "res")),
        outResourcesZip.toPath()
    )

    for (outFile in listOf(outSourcesZip, outResourcesZip, outDataXml)) {
        if (!outFile.isFile || outFile.length() <= 0L) {
            Log.severe("Expected csrc output missing or empty: ${outFile.absolutePath}")
            exitProcess(1)
        }
    }

    Utils.deleteDirectory(Utils.mergePaths(Env.PROJECT_DIR, "sources"))
    Utils.deleteDirectory(Utils.mergePaths(Env.PROJECT_DIR, "smali_sources"))
    Utils.deleteDirectory(Utils.mergePaths(Env.PROJECT_DIR, "res"))

    Log.info("Assets are ready!")  
}  


fun copyRawResource(folderName: String) {  
    Log.info("Copying $folderName files...")  

    val source = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res", folderName))  
    val dest = File(Utils.mergePaths(Env.PROJECT_DIR, "res", folderName))  

    val files: Collection<File> = FileUtils.listFiles(  
        source,  
        PrefixFileFilter("ifl_"),  
        null  
    )  

    for (file in files) {  
        FileUtils.copyFileToDirectory(file, dest)  
        Log.info("${file.name} copied.")  
    }  

    Log.info("Totally ${files.size} resource copied from $folderName")  
}  

fun parseResources() {  
    try {  
        resDataBuilder = IFLResData.Builder(  
            File(Utils.mergePaths(Env.PROJECT_DIR, "ifl_data.xml"))  
        )  

        getAndAddInstafelString(PatcherLocaleInfo("", Locale("en", "US")))  
        for (locale in Env.INSTAFEL_LOCALES) {  
            getAndAddInstafelString(locale)  
        }  

        copyResourceAttr()  
        copyResourceColor()  
        copyResourceId()  
        copyResourceStyle()  
        copyResourcePublic()  
        exportManifestThingsToResData()  
        resDataBuilder.buildXml()  
    } catch (e: Exception) {  
        e.printStackTrace()  
        Log.severe("Error while parsing / extracting resources: ${e.message}")  
        exitProcess(1)  
    }  
}  

fun copyResourceColor() {  
    val resColors = ResourceParser.parseResColor(File(Utils.mergePaths(baseValuesDir.absolutePath, "colors.xml")))  
    val iflColors = resColors.resources.filter { it.name.startsWith("ifl_") }  
    iflColors.forEach { resDataBuilder.addElToCategory("colors", it.element) }  
    Log.info("Totally ${iflColors.size} color added to resource data.")  
}  

fun copyResourceAttr() {  
    val resAttrs = ResourceParser.parseResAttr(File(Utils.mergePaths(baseValuesDir.absolutePath, "attrs.xml")))  
    val iflAttrs = resAttrs.resources.filter { it.name.startsWith("ifl_") }  
    iflAttrs.forEach { resDataBuilder.addElToCategory("attrs", it.element) }  
    Log.info("Totally ${iflAttrs.size} attr added to resource data.")  
}  

fun copyResourceId() {  
    val resIds = ResourceParser.parseResId(File(Utils.mergePaths(baseValuesDir.absolutePath, "ids.xml")))  
    val iflIds = resIds.resources.filter { it.name.startsWith("ifl_") }  
    iflIds.forEach { resDataBuilder.addElToCategory("ids", it.element) }  
    Log.info("Totally ${iflIds.size} id added to resource data.")  
}  

fun copyResourcePublic() {  
    val resPublics = ResourceParser.parseResPublic(File(Utils.mergePaths(baseValuesDir.absolutePath, "public.xml")))  
    val iflPublics = resPublics.resources  
        .filter { it.name.startsWith("ifl_") }  
        .filterNot { it.name in listOf("ifl_ic_launcher", "ifl_ic_launcher_round", "ifl_ic_launcher_art") }  

    iflPublics.forEach {  
        it.element.removeAttribute("id")  
        resDataBuilder.addElToCategory("public", it.element)  
    }  

    Log.info("Totally ${iflPublics.size} public added to resource data.")  
}  

fun copyResourceStyle() {  
val resStyles = ResourceParser.parseResStyle(  
    File(Utils.mergePaths(baseValuesDir.absolutePath, "styles.xml"))  
)  

val iflStyles = resStyles.resources.filter { it.name.startsWith("ifl_") }  

iflStyles.forEach { style ->  

    if (style.name == "ifl_theme_light") {  
        style.element.removeAttribute("parent")  
    }  

    if (style.name == "ifl_theme_light" || style.name == "ifl_theme_dark") {
        val isLightStyle = style.name == "ifl_theme_light"
        val attrColors = listOf(
            "igds_color_primary_background" to (if (isLightStyle) "@color/ifl_background_color_light" else "@color/ifl_background_color"),
            "igds_color_secondary_background" to (if (isLightStyle) "@color/ifl_tile_color_light" else "@color/ifl_tile_color"),
            "igds_color_primary_text" to (if (isLightStyle) "@color/ifl_black" else "@color/ifl_white"),
            "igds_color_secondary_text" to (if (isLightStyle) "@color/ifl_sub_line_light" else "@color/ifl_sub_line"),
            "igds_color_primary_icon" to (if (isLightStyle) "@color/ifl_black" else "@color/ifl_white"),
            "igds_color_secondary_icon" to (if (isLightStyle) "@color/ifl_sub_line_light" else "@color/ifl_sub_line"),
            "igds_color_selected_text_background" to (if (isLightStyle) "@color/ifl_surface_elevated_light" else "@color/ifl_surface_elevated_dark"),
            "igds_color_link" to (if (isLightStyle) "@color/ifl_accent_light" else "@color/ifl_accent_dark"),
            "igds_color_secondary_text_on_media" to "@color/ifl_white"
        )

        attrColors.forEach { (attr, colorRef) ->
            resStyles.document!!.createElement("item").apply {
                setAttribute("name", attr)
                textContent = colorRef
                style.element.appendChild(this)
            }
        }
    }

    resDataBuilder.addElToCategory("styles", style.element)
}  

Log.info("Totally ${iflStyles.size} style added to resource data.")

}

fun exportManifestThingsToResData() {  
    Log.info("Exporting activities & providers from Instafel base")  

    val manifestPath = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "AndroidManifest.xml"))  

    ResourceParser.getActivitiesFromManifest(manifestPath).forEach { element ->  
        if (element.getAttribute("android:name").contains("ifl_a_menu")) {  
            element.setAttribute("android:exported", "false")  

            while (element.hasChildNodes()) {  
                element.removeChild(element.firstChild)  
            }  
        }  
        resDataBuilder.addElToCategory("activities", element)  
    }  

    Log.info("Exporting providers from Instafel base")  

    ResourceParser.getProvidersFromManifest(manifestPath)  
        .filterNot { it.getAttribute("android:authorities").contains("androidx-startup") }  
        .forEach { provider ->  
            resDataBuilder.addElToCategory("providers", provider)  
        }  

    Log.info("Succesfully exported")  
}  

fun getAndAddInstafelString(localeInfo: PatcherLocaleInfo) {  
    var langCode = localeInfo.androidLangCode  

    if (localeInfo.androidLangCode.isNotEmpty()) {  
        langCode = "-$langCode"  
    }  

    val resStrings = ResourceParser.parseResString(  
        File(Utils.mergePaths(baseValuesDir.absolutePath + langCode, "strings.xml"))  
    )  

    val iflStrings = resStrings.resources.toMutableList()  

    iflStrings.removeIf { !it.name.startsWith("ifl_") }  

    for (iflStr in iflStrings) {  
        resDataBuilder.addElToCategory("strings$langCode", iflStr.element)  
    }  

    if (langCode.contains("-")) {  
        Log.info("Totally ${iflStrings.size} strings added from '${localeInfo.androidLangCode}' [${LocaleUtils.getDisplayString(localeInfo.locale)}] to resource data.")  
    } else {  
        Log.info("Totally ${iflStrings.size} strings added to resource data.")  
    }  
}

}
