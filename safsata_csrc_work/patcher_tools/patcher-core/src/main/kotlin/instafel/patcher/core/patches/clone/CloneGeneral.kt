/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches.clone

import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.modals.ProviderData
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import instafel.patcher.core.utils.resources.RTypes
import instafel.patcher.core.utils.resources.ResourceParser
import instafel.patcher.core.utils.resources.Resources
import org.apache.commons.io.FileUtils
import org.apache.commons.io.filefilter.FalseFileFilter
import org.apache.commons.io.filefilter.TrueFileFilter
import org.json.JSONArray
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.io.InputStream

@PInfos.PatchInfo(
    name = "Clone General",
    shortname = "clone_general",
    desc = "It makes app compatible for clone generation",
    isSingle = false
)
class CloneGeneral: InstafelPatch() {


    lateinit var manifest: Document
    lateinit var manifestTag: Element
    var providerDatas = mutableListOf<ProviderData>()

    var cloneRefFolder = File(Utils.mergePaths(Env.PROJECT_DIR, "clone_ref"))
    var blacklistedPermissions = JSONArray(
        slurp(CloneGeneral::class.java.getResourceAsStream("/blacklisted_perms.json"))
    )
    val NEW_PACKAGE_NAME = "com.venista.app"
    val NEW_APP_NAME = "Venista"
    val TN_ANDROID_AUTHORITIES = "android:authorities"
    val TN_ANDROID_NAME = "android:name"
    val TN_ANDROID_LABEL = "android:label"

    override fun initializeTasks() = mutableListOf(
        @PInfos.TaskInfo("Replace app icon")
        object: InstafelTask() {
            override fun execute() {
                val valuesFolder = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res"))

                val allDirs = FileUtils.listFilesAndDirs(
                    valuesFolder,
                    FalseFileFilter.FALSE,
                    TrueFileFilter.INSTANCE
                )

                allDirs
                    .filter { it.isDirectory && it.name.startsWith("mipmap") }
                    .forEach { dir ->
                        // pick the icon asset sized for this density (official per-density sizes),
                        // falling back to the xxxhdpi asset when a density has no dedicated file
                        val dpi = dir.name.removePrefix("mipmap-").substringBefore("-")
                        val suffix = when (dpi) {
                            "mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi" -> "_$dpi"
                            else -> ""
                        }
                        fun asset(base: String): String {
                            val sized = "/clone_assets/${base}$suffix.png"
                            return if (CloneGeneral::class.java.getResource(sized) != null) sized else "/clone_assets/$base.png"
                        }
                        // Keep Instagram's own launcher background (its gradient) and only swap the
                        // foreground for the Venista logo, drawn smaller so it sits inside the icon.
                        listOf(
                            "ig_launcher_foreground.png" to asset("ifl_clone_foreground")
                        ).forEach { (fileName, assetPath) ->
                            val targetFile = File(Utils.mergePaths(dir.absolutePath, fileName))
                            if (targetFile.exists()) {
                                copyAssetFromResources(
                                    assetPath,
                                    File(targetFile.absolutePath.replace("sources", "clone_ref"))
                                )
                                Log.info("${fileName.substringBeforeLast('.').replace('_', ' ').capitalize()} ($assetPath) copied to clone_ref in ${dir.name}")
                            }
                        }
                    }

                success("Icon images successfully copied.")
            }
        },
        @PInfos.TaskInfo("Change application package in manifest")
        object: InstafelTask() {
            override fun execute() {
                FileUtils.forceMkdir(cloneRefFolder)
                val manifestFile = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "AndroidManifest.xml"))
                manifest = ResourceParser.parseResourceDocument(manifestFile)
                manifestTag = manifest.documentElement
                manifestTag.setAttribute("package", NEW_PACKAGE_NAME)
                updateRefManifest(manifest)
                success("Package attribute changed to $NEW_PACKAGE_NAME")
            }
        },
        @PInfos.TaskInfo("Replace app name")
        object: InstafelTask() {
            override fun execute() {
                val appTag = ResourceParser.getElementsFromResFile(manifest, "application")[0]
                val appLabelResource = appTag.getAttribute(TN_ANDROID_LABEL).replace("@string/", "")

                val stringsFile = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res", "values", "strings.xml"))
                val appStrings: Resources<RTypes.TString> = ResourceParser.parseResString(stringsFile)

                // Point the label at a dedicated Instafel string resource bundled into the app
                // (ifl_clone_name = the app name). It MUST stay a string resource, not a literal:
                // WaitingForStringsActivity reads ApplicationInfo.labelRes and a literal label makes
                // labelRes 0, which crashes it with "String resource ID #0x0". No strings.xml overlay
                // is needed (so nothing gets dropped), since the string already lives in sources.
                appTag.setAttribute(TN_ANDROID_LABEL, "@string/ifl_clone_name")
                updateRefManifest(manifest)
                Log.info("App label set to @string/ifl_clone_name ('$NEW_APP_NAME') in the clone manifest (was @string/$appLabelResource)")
                success("App name successfully changed within clone ref.")
            }
        },
        @PInfos.TaskInfo("Change providers in manifest")
        object: InstafelTask() {
            override fun execute() {
                val providers = ResourceParser.getElementsFromResFile(manifest, "provider")
                providers.forEach { provider ->
                    val oldAuthority = provider.getAttribute(TN_ANDROID_AUTHORITIES)
                    val newAuthority = if ("com.instagram.android" in oldAuthority) {
                        oldAuthority.replace("com.instagram.android", NEW_PACKAGE_NAME)
                    } else {
                        "patcher_renamed_$oldAuthority"
                    }

                    provider.setAttribute(TN_ANDROID_AUTHORITIES, newAuthority)
                    val providerData = ProviderData(oldAuthority, newAuthority)
                    providerDatas.add(providerData)
                    Log.info("Authority changed, ${providerData.newAuthority}")
                }

                updateRefManifest(manifest)
                Log.info("All authorities (${providerDatas.size}) of providers are changed in manifest")
                Log.info("Changing providers in smali files...")

                smaliUtils.smaliFolders.forEach { folder ->
                    FileUtils.iterateFiles(File(folder.absolutePath), null, true).forEach { file ->
                        val fContent = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                        var fileModified = false

                        fContent.forEachIndexed { index, line ->
                            providerDatas.forEach { pData ->
                                if (line.contains(pData.oldAuthority)) {
                                    fContent[index] = line.replace(pData.oldAuthority, pData.newAuthority)
                                    Log.info("Provider fixed in ${Utils.makeSmaliPathShort(file)}")
                                    fileModified = true
                                }
                            }
                        }

                        if (fileModified) {
                            val cloneFile = File(file.absolutePath.replace("sources", "clone_ref"))
                            FileUtils.writeLines(cloneFile, fContent)
                        }
                    }
                }

                success("All providers updated.")
            }
        },
        @PInfos.TaskInfo("Change permissions in manifest")
        object: InstafelTask() {
            override fun execute() {
                val permissions = mutableListOf<Element>().apply {
                    addAll(ResourceParser.getElementsFromResFile(manifest, "permission"))
                    addAll(ResourceParser.getElementsFromResFile(manifest, "uses-permission"))
                }

                permissions.removeIf { perm ->
                    (0 until blacklistedPermissions.length()).any { i ->
                        perm.getAttribute(TN_ANDROID_NAME).startsWith(blacklistedPermissions.getString(i))
                    }
                }

                permissions.forEach { perm ->
                    var name = perm.getAttribute(TN_ANDROID_NAME)
                    if ("com.instagram.android" in name) {
                        name = name.replace("com.instagram.android", NEW_PACKAGE_NAME)
                        perm.setAttribute(TN_ANDROID_NAME, name)
                        Log.info("Updated ${perm.tagName} to $name")
                    }
                }

                updateRefManifest(manifest)
                success("Permissions successfully updated")
            }
        }
    )

    // Patch utility functions

    fun copyAssetFromResources(resDir: String, distPath: File) {
        val inputStream = CloneGeneral::class.java.getResourceAsStream(resDir)
        FileUtils.copyToFile(inputStream, distPath)
    }

    fun updateRefManifest(manifest: Document) {
        val manifestFile = File(Utils.mergePaths(cloneRefFolder.absolutePath, "AndroidManifest.xml"))
        ResourceParser.buildXmlFile(manifest, manifestFile)
        Log.info("Reference manifest file updated.")
    }

    fun slurp(inputStream: InputStream): String = inputStream.bufferedReader().use { it.readText() }
}