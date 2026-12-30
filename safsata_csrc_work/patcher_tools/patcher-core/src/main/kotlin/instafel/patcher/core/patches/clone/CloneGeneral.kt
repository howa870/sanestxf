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
    val NEW_PACKAGE_NAME = "com.safsata.app"
    val NEW_APP_NAME = "INSTAVION"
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
                        // Replace both foreground and background so the new black-framed SAFSATA
                        // icon renders cleanly inside all Android adaptive launcher masks.
                        listOf(
                            "ig_launcher_foreground.png" to asset("ifl_clone_foreground"),
                            "ig_launcher_background.png" to asset("ifl_clone_background")
                        ).forEach { (fileName, assetPath) ->
                            val sourcesDir = File(Utils.mergePaths(Env.PROJECT_DIR, "sources"))
                            val targetFile = File(Utils.mergePaths(dir.absolutePath, fileName))
                            if (targetFile.exists()) {
                                val relPath = targetFile.relativeTo(sourcesDir).path
                                copyAssetFromResources(
                                    assetPath,
                                    File(cloneRefFolder, relPath)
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
                val rawAppLabel = appTag.getAttribute(TN_ANDROID_LABEL)
                val appLabelResource = rawAppLabel.removePrefix("@string/")

                // Point the application label at a dedicated string resource bundled into the app
                // (ifl_clone_name = "INSTAVION"). It MUST stay a string resource, not a literal:
                // WaitingForStringsActivity reads ApplicationInfo.labelRes and a literal label makes
                // labelRes 0, which crashes it with "String resource ID #0x0".
                appTag.setAttribute(TN_ANDROID_LABEL, "@string/ifl_clone_name")

                // Also rewrite launcher <activity> / <activity-alias> labels so they never override
                // <application android:label> back to "Instagram" on Android launchers.
                var updatedLauncherLabels = 0
                val launchTags = mutableListOf<Element>().apply {
                    addAll(ResourceParser.getElementsFromResFile(manifest, "activity"))
                    addAll(ResourceParser.getElementsFromResFile(manifest, "activity-alias"))
                }
                launchTags.forEach { el ->
                    var isLauncher = false
                    val filters = el.getElementsByTagName("intent-filter")
                    for (i in 0 until filters.length) {
                        val f = filters.item(i) as? Element ?: continue
                        var hasMain = false
                        var hasLauncher = false
                        val actions = f.getElementsByTagName("action")
                        for (j in 0 until actions.length) {
                            val a = actions.item(j) as? Element ?: continue
                            if (a.getAttribute(TN_ANDROID_NAME) == "android.intent.action.MAIN") hasMain = true
                        }
                        val cats = f.getElementsByTagName("category")
                        for (j in 0 until cats.length) {
                            val c = cats.item(j) as? Element ?: continue
                            val cn = c.getAttribute(TN_ANDROID_NAME)
                            if (cn == "android.intent.category.LAUNCHER" || cn == "android.intent.category.LEANBACK_LAUNCHER") {
                                hasLauncher = true
                            }
                        }
                        if (hasMain && hasLauncher) {
                            isLauncher = true
                            break
                        }
                    }

                    val existingLabel = el.getAttribute(TN_ANDROID_LABEL)
                    val matchesOriginalAppLabel = existingLabel.isNotEmpty() && (
                        (rawAppLabel.isNotEmpty() && existingLabel == rawAppLabel) ||
                        (appLabelResource.isNotEmpty() && existingLabel == "@string/$appLabelResource") ||
                        existingLabel.equals("Instagram", ignoreCase = true)
                    )
                    if (isLauncher || matchesOriginalAppLabel) {
                        el.setAttribute(TN_ANDROID_LABEL, "@string/ifl_clone_name")
                        updatedLauncherLabels++
                        Log.info("Updated <${el.tagName}> label to @string/ifl_clone_name (was '$existingLabel', launcher=$isLauncher) for ${el.getAttribute(TN_ANDROID_NAME)}")
                    }
                }

                // Ensure ifl_clone_name resolves strictly to NEW_APP_NAME ("INSTAVION") in clone_ref
                // across default and localized strings.xml files (without touching sources/ so
                // the unclone/official Instagram variant remains unchanged).
                val resDir = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res"))
                val cloneNameRegex = Regex("""(<string\s+[^>]*name="ifl_clone_name"[^>]*>)(.*?)(</string>)""", setOf(RegexOption.DOT_MATCHES_ALL))
                val valueDirs = resDir.listFiles { f -> f.isDirectory && (f.name == "values" || f.name.startsWith("values-")) }.orEmpty()
                var updatedStringFiles = 0
                var hasDefaultCloneName = false
                valueDirs.forEach { dir ->
                    val sFile = File(dir, "strings.xml")
                    if (!sFile.isFile) return@forEach
                    val xml = sFile.readText(Charsets.UTF_8)
                    val containsKey = cloneNameRegex.containsMatchIn(xml)
                    if (containsKey) {
                        if (dir.name == "values") hasDefaultCloneName = true
                        val patched = cloneNameRegex.replace(xml) { m -> "${m.groupValues[1]}$NEW_APP_NAME${m.groupValues[3]}" }
                        if (patched != xml) {
                            val target = File(cloneRefFolder, "res/${dir.name}/strings.xml")
                            target.parentFile?.let { FileUtils.forceMkdir(it) }
                            target.writeText(patched, Charsets.UTF_8)
                            updatedStringFiles++
                            Log.info("Overrode ifl_clone_name -> '$NEW_APP_NAME' in clone_ref/res/${dir.name}/strings.xml")
                        }
                    } else if (dir.name == "values") {
                        // Safety fallback if a stale ifl_sources.zip omitted ifl_clone_name entirely.
                        val insert = "    <string name=\"ifl_clone_name\">$NEW_APP_NAME</string>\n</resources>"
                        if (xml.contains("</resources>")) {
                            val patched = xml.replaceFirst("</resources>", insert)
                            val target = File(cloneRefFolder, "res/values/strings.xml")
                            target.parentFile?.let { FileUtils.forceMkdir(it) }
                            target.writeText(patched, Charsets.UTF_8)
                            hasDefaultCloneName = true
                            updatedStringFiles++
                            Log.info("Inserted missing ifl_clone_name='$NEW_APP_NAME' into clone_ref/res/values/strings.xml")
                        }
                    }
                }
                if (!hasDefaultCloneName) {
                    failure("Could not find or add @string/ifl_clone_name in res/values/strings.xml.")
                    return
                }

                updateRefManifest(manifest)
                Log.info("App label set to @string/ifl_clone_name ('$NEW_APP_NAME') on <application> + $updatedLauncherLabels activity/alias entries ($updatedStringFiles strings.xml overrides; was '$rawAppLabel')")
                success("App name successfully changed to $NEW_APP_NAME within clone ref.")
            }
        },
        @PInfos.TaskInfo("Change providers in manifest")
        object: InstafelTask() {
            override fun execute() {
                val providers = ResourceParser.getElementsFromResFile(manifest, "provider")
                val seenAuthorityPairs = linkedMapOf<String, String>()
                providers.forEach { provider ->
                    val rawAuthority = provider.getAttribute(TN_ANDROID_AUTHORITIES)
                    if (rawAuthority.isBlank()) return@forEach
                    val segments = rawAuthority.split(";").map { it.trim() }.filter { it.isNotEmpty() }
                    val updatedSegments = segments.map { oldAuthority ->
                        val newAuthority = if ("com.instagram.android" in oldAuthority) {
                            oldAuthority.replace("com.instagram.android", NEW_PACKAGE_NAME)
                        } else if (oldAuthority.startsWith("patcher_renamed_")) {
                            oldAuthority
                        } else {
                            "patcher_renamed_$oldAuthority"
                        }
                        if (oldAuthority != newAuthority) {
                            seenAuthorityPairs[oldAuthority] = newAuthority
                        }
                        newAuthority
                    }
                    val joinedAuthority = updatedSegments.joinToString(";")
                    provider.setAttribute(TN_ANDROID_AUTHORITIES, joinedAuthority)
                    Log.info("Authority changed, $joinedAuthority")
                }

                seenAuthorityPairs.forEach { (oldAuth, newAuth) ->
                    providerDatas.add(ProviderData(oldAuth, newAuth))
                }
                providerDatas.sortByDescending { it.oldAuthority.length }

                updateRefManifest(manifest)
                Log.info("All authorities (${providerDatas.size}) of providers are changed in manifest")
                Log.info("Changing providers in smali files...")

                val sourcesDir = File(Utils.mergePaths(Env.PROJECT_DIR, "sources"))
                smaliUtils.smaliFolders.forEach { folder ->
                    FileUtils.iterateFiles(File(folder.absolutePath), null, true).forEach { file ->
                        val fContent = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                        var fileModified = false

                        fContent.forEachIndexed { index, line ->
                            var updatedLine = line
                            providerDatas.forEach { pData ->
                                if (updatedLine.contains(pData.oldAuthority)) {
                                    updatedLine = updatedLine.replace(pData.oldAuthority, pData.newAuthority)
                                    fileModified = true
                                }
                            }
                            if (updatedLine != line) {
                                fContent[index] = updatedLine
                                Log.info("Provider fixed in ${Utils.makeSmaliPathShort(file)}")
                            }
                        }

                        if (fileModified) {
                            val relPath = file.relativeTo(sourcesDir).path
                            val cloneFile = File(cloneRefFolder, relPath)
                            cloneFile.parentFile?.let { FileUtils.forceMkdir(it) }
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
                    addAll(ResourceParser.getElementsFromResFile(manifest, "uses-permission-sdk-23"))
                }

                // Only exclude system/vendor permissions (e.g. android.permission.*, com.google.android.*,
                // com.android.*) from the renaming loop below — NEVER remove them from the XML DOM,
                // or Android strips INTERNET / ACCESS_NETWORK_STATE / WAKE_LOCK and crashes at launch.
                permissions.removeIf { perm ->
                    val permName = perm.getAttribute(TN_ANDROID_NAME)
                    (0 until blacklistedPermissions.length()).any { i ->
                        permName.startsWith(blacklistedPermissions.getString(i))
                    }
                }

                val renamedPermissions = mutableMapOf<String, String>()
                permissions.forEach { perm ->
                    val oldName = perm.getAttribute(TN_ANDROID_NAME)
                    if ("com.instagram.android" in oldName) {
                        val newName = oldName.replace("com.instagram.android", NEW_PACKAGE_NAME)
                        perm.setAttribute(TN_ANDROID_NAME, newName)
                        renamedPermissions[oldName] = newName
                        Log.info("Updated ${perm.tagName} to $newName")
                    }
                }

                if (renamedPermissions.isNotEmpty()) {
                    val permAttrs = listOf("android:permission", "android:readPermission", "android:writePermission")
                    val allElements = manifest.getElementsByTagName("*")
                    for (i in 0 until allElements.length) {
                        val el = allElements.item(i) as? Element ?: continue
                        permAttrs.forEach { attr ->
                            val value = el.getAttribute(attr)
                            if (value.isNotEmpty()) {
                                val mapped = renamedPermissions[value]
                                    ?: if ("com.instagram.android" in value) {
                                        value.replace("com.instagram.android", NEW_PACKAGE_NAME)
                                    } else null
                                if (mapped != null && mapped != value) {
                                    el.setAttribute(attr, mapped)
                                    Log.info("Updated $attr on <${el.tagName}> to $mapped")
                                }
                            }
                        }
                    }
                }

                // Deduplicate <permission>, <uses-permission>, and <uses-permission-sdk-23> elements
                // so renaming com.instagram.android -> com.safsata.app never creates colliding entries.
                val seenPermDefs = mutableSetOf<String>()
                val dupPermDefs = mutableListOf<Element>()
                ResourceParser.getElementsFromResFile(manifest, "permission").forEach { el ->
                    val name = el.getAttribute(TN_ANDROID_NAME)
                    if (name.isNotEmpty() && !seenPermDefs.add(name)) {
                        dupPermDefs.add(el)
                    }
                }
                dupPermDefs.forEach { dup ->
                    val name = dup.getAttribute(TN_ANDROID_NAME)
                    dup.parentNode?.removeChild(dup)
                    Log.info("Removed duplicate <permission> declaration: $name")
                }

                for (usesTag in listOf("uses-permission", "uses-permission-sdk-23")) {
                    val seenUses = mutableSetOf<String>()
                    val dupUses = mutableListOf<Element>()
                    ResourceParser.getElementsFromResFile(manifest, usesTag).forEach { el ->
                        val name = el.getAttribute(TN_ANDROID_NAME)
                        val maxSdk = el.getAttribute("android:maxSdkVersion")
                        val key = "$name|$maxSdk"
                        if (name.isNotEmpty() && !seenUses.add(key)) {
                            dupUses.add(el)
                        }
                    }
                    dupUses.forEach { dup ->
                        val name = dup.getAttribute(TN_ANDROID_NAME)
                        dup.parentNode?.removeChild(dup)
                        Log.info("Removed duplicate <$usesTag>: $name")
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