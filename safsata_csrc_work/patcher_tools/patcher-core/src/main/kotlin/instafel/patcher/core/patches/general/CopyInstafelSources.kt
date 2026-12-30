/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.patches.general

import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.LocaleUtils
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.modals.LastResourceIDs
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import instafel.patcher.core.utils.resources.IFLResData
import instafel.patcher.core.utils.resources.RTypes
import instafel.patcher.core.utils.resources.ResourceHelper
import instafel.patcher.core.utils.resources.ResourceParser
import instafel.patcher.core.utils.resources.ResourceType
import instafel.patcher.core.utils.resources.Resources
import org.apache.commons.io.FileUtils
import org.apache.commons.io.filefilter.PrefixFileFilter
import org.apache.commons.io.filefilter.TrueFileFilter
import java.io.File
import java.util.Locale

@PInfos.PatchInfo(
    name = "Copy Instafel Sources",
    shortname = "copy_instafel_src",
    desc = "This patch needs to executed for use Instafel stuffs",
    isSingle = false
)
class CopyInstafelSources: InstafelPatch() {

    lateinit var resDataParser: IFLResData.Parser
    var valuesFolderPath = Utils.mergePaths(Env.PROJECT_DIR, "sources", "res", "values");

    init {
        prepareResData()
    }

    override fun initializeTasks() = mutableListOf(
        @PInfos.TaskInfo("Copy smali / resources")
        object: InstafelTask() {
            override fun execute() {
                val smallDexFolder: File? = smaliUtils.getSmallSizeSmaliFolder(smaliUtils.smaliFolders)

                if (smallDexFolder == null) {
                    failure("Smallest smali folder not found")
                    return;
                }

                val destFolder = File(
                    Utils.mergePaths(
                        Env.PROJECT_DIR,
                        "sources",
                        smallDexFolder.name,
                        "venista"
                    )
                )

                Env.Project.iflSourcesFolder = smallDexFolder.name

                Log.info("Copying instafel resources")
                Utils.unzipFromResources(false, "/ifl_sources/ifl_sources.zip", destFolder.absolutePath)

                val igResourcesFolder = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res"))
                Utils.unzipFromResources(false, "/ifl_sources/ifl_resources.zip", igResourcesFolder.absolutePath)
                success("Instafel resources copied")
            }
        },
        @PInfos.TaskInfo("Add activities and providers to manifest")
        object: InstafelTask() {
            override fun execute() {
                val manifestFile = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "AndroidManifest.xml"))
                val manifestDoc = ResourceParser.parseResourceDocument(manifestFile)

                val applicationElement = ResourceParser.getNodesFromResFile(manifestDoc, "application").item(0)
                val manifestElement = manifestDoc.documentElement

                val iflActivities = resDataParser.activities
                val existingActivityNames = (0 until manifestDoc.getElementsByTagName("activity").length).map {
                    (manifestDoc.getElementsByTagName("activity").item(it) as org.w3c.dom.Element).getAttribute("android:name")
                }.toSet()
                iflActivities.forEach { activity ->
                    if (activity.getAttribute("android:name") !in existingActivityNames) {
                        applicationElement?.appendChild(manifestDoc.importNode(activity, true))
                    }
                }
                Log.info("Totally ${iflActivities.size} activity added")

                fun parseAuthorities(el: org.w3c.dom.Element): List<String> {
                    return el.getAttribute("android:authorities")
                        .split(";")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                }

                fun mergeUniqueMetaData(from: org.w3c.dom.Element, into: org.w3c.dom.Element) {
                    if (from.getAttribute("android:enabled").equals("false", ignoreCase = true)) return
                    val existingMetaNames = mutableSetOf<String>()
                    val intoChildren = into.childNodes
                    for (i in 0 until intoChildren.length) {
                        val child = intoChildren.item(i) as? org.w3c.dom.Element ?: continue
                        if (child.tagName == "meta-data") {
                            val name = child.getAttribute("android:name")
                            if (name.isNotEmpty()) existingMetaNames.add(name)
                        }
                    }
                    val toImport = mutableListOf<org.w3c.dom.Element>()
                    val fromChildren = from.childNodes
                    for (i in 0 until fromChildren.length) {
                        val child = fromChildren.item(i) as? org.w3c.dom.Element ?: continue
                        if (child.tagName == "meta-data") {
                            val name = child.getAttribute("android:name")
                            if (name.isNotEmpty() && name !in existingMetaNames) {
                                existingMetaNames.add(name)
                                toImport.add(child)
                            }
                        }
                    }
                    toImport.forEach { md ->
                        into.appendChild(manifestDoc.importNode(md, true))
                    }
                }

                // Deduplicate pre-existing <provider> elements that collide on an authority token
                // (e.g. base Instagram APKs declaring both com.instagram.contentprovider.AndroidxAppInitializer
                // and androidx.startup.InitializationProvider for com.instagram.android.androidx-startup).
                val genericStartupProvider = "androidx.startup.InitializationProvider"
                val providerNodeList = manifestDoc.getElementsByTagName("provider")
                val existingProviders = (0 until providerNodeList.length).mapNotNull {
                    providerNodeList.item(it) as? org.w3c.dom.Element
                }
                val providerAuthorities = mutableMapOf<org.w3c.dom.Element, MutableList<String>>()
                val authorityOwners = mutableMapOf<String, org.w3c.dom.Element>()
                val removedProviders = mutableSetOf<org.w3c.dom.Element>()

                existingProviders.forEach { provider ->
                    val auths = parseAuthorities(provider).distinct().toMutableList()
                    providerAuthorities[provider] = auths
                }

                existingProviders.forEach { current ->
                    if (current in removedProviders) return@forEach
                    val currentName = current.getAttribute("android:name")
                    val currentAuths = providerAuthorities[current].orEmpty().toList()

                    currentAuths.forEach { auth ->
                        if (current in removedProviders) return@forEach
                        val owner = authorityOwners[auth]
                        if (owner == null || owner == current || owner in removedProviders) {
                            authorityOwners[auth] = current
                            return@forEach
                        }

                        val ownerName = owner.getAttribute("android:name")
                        val isStartupConflict = auth.contains("androidx-startup", ignoreCase = true) ||
                            ownerName == genericStartupProvider ||
                            currentName == genericStartupProvider
                        val isSameProviderClass = ownerName.isNotEmpty() && ownerName == currentName

                        if (!isStartupConflict && !isSameProviderClass) {
                            return@forEach
                        }

                        val ownerIsGeneric = ownerName == genericStartupProvider
                        val currentIsGeneric = currentName == genericStartupProvider
                        val ownerDisabled = owner.getAttribute("android:enabled").equals("false", ignoreCase = true)
                        val currentDisabled = current.getAttribute("android:enabled").equals("false", ignoreCase = true)

                        val keepCurrent = when {
                            ownerIsGeneric && !currentIsGeneric -> true
                            !ownerIsGeneric && currentIsGeneric -> false
                            ownerDisabled && !currentDisabled -> true
                            else -> false
                        }

                        val keeper = if (keepCurrent) current else owner
                        val duplicate = if (keepCurrent) owner else current
                        val keeperName = keeper.getAttribute("android:name")
                        val duplicateName = duplicate.getAttribute("android:name")

                        if (isSameProviderClass) {
                            mergeUniqueMetaData(duplicate, keeper)
                        }
                        val dupAuths = providerAuthorities[duplicate] ?: mutableListOf()
                        dupAuths.removeAll { it == auth }
                        authorityOwners[auth] = keeper

                        if (dupAuths.isEmpty()) {
                            duplicate.parentNode?.removeChild(duplicate)
                            removedProviders.add(duplicate)
                            Log.info("Removed duplicate provider '$duplicateName' conflicting on authority '$auth' (kept '$keeperName')")
                        } else {
                            duplicate.setAttribute("android:authorities", dupAuths.joinToString(";"))
                            Log.info("Stripped duplicate authority '$auth' from provider '$duplicateName' (kept '$keeperName')")
                        }
                    }
                }

                // Rebuild remaining provider names & authorities before merging IFL providers.
                val remainingProviderNodes = manifestDoc.getElementsByTagName("provider")
                val existingProviderNames = mutableSetOf<String>()
                val existingAuthorities = mutableSetOf<String>()
                for (i in 0 until remainingProviderNodes.length) {
                    val el = remainingProviderNodes.item(i) as? org.w3c.dom.Element ?: continue
                    val name = el.getAttribute("android:name")
                    if (name.isNotEmpty()) existingProviderNames.add(name)
                    existingAuthorities.addAll(parseAuthorities(el))
                }

                val iflProviders = resDataParser.providers
                var addedProviderCount = 0
                iflProviders.forEach { provider ->
                    val pName = provider.getAttribute("android:name")
                    val pAuths = parseAuthorities(provider)
                    when {
                        pName in existingProviderNames -> {
                            Log.info("Skipped duplicate provider name from IFL data: $pName")
                        }
                        pAuths.any { it.contains("androidx-startup", ignoreCase = true) } -> {
                            Log.info("Skipped androidx-startup provider from IFL data: $pName")
                        }
                        pAuths.any { it in existingAuthorities } -> {
                            val conflicting = pAuths.filter { it in existingAuthorities }.joinToString(";")
                            Log.info("Skipped provider '$pName' due to conflicting authority: $conflicting")
                        }
                        else -> {
                            applicationElement?.appendChild(manifestDoc.importNode(provider, true))
                            if (pName.isNotEmpty()) existingProviderNames.add(pName)
                            existingAuthorities.addAll(pAuths)
                            addedProviderCount++
                        }
                    }
                }
                Log.info("Totally $addedProviderCount provider added (out of ${iflProviders.size})")

                val requestPermEl = manifestDoc.createElement("uses-permission").apply {
                    setAttribute("android:name", "android.permission.REQUEST_INSTALL_PACKAGES")
                }
                val declared = (0 until manifestDoc.getElementsByTagName("uses-permission").length).map {
                    (manifestDoc.getElementsByTagName("uses-permission").item(it) as org.w3c.dom.Element).getAttribute("android:name")
                }.toSet()
                if ("android.permission.REQUEST_INSTALL_PACKAGES" !in declared) manifestElement.appendChild(requestPermEl)

                // fingerprint / screen lock before the hidden chats open
                if ("android.permission.USE_BIOMETRIC" !in declared) {
                    manifestElement.appendChild(manifestDoc.createElement("uses-permission").apply {
                        setAttribute("android:name", "android.permission.USE_BIOMETRIC")
                    })
                }

                // download progress & completion notifications on Android 13+
                if ("android.permission.POST_NOTIFICATIONS" !in declared) {
                    manifestElement.appendChild(manifestDoc.createElement("uses-permission").apply {
                        setAttribute("android:name", "android.permission.POST_NOTIFICATIONS")
                    })
                }

                // Remove leftover split-APK / stamp / testOnly markers that cause Android PackageParser
                // ("package appears to be invalid") on standalone APKs.
                for (splitAttr in listOf(
                    "android:requiredSplitTypes",
                    "android:splitTypes",
                    "android:isolatedSplits",
                    "android:splitName",
                    "split"
                )) {
                    if (manifestElement.hasAttribute(splitAttr)) {
                        manifestElement.removeAttribute(splitAttr)
                        Log.info("Removed leftover manifest attribute: $splitAttr")
                    }
                }
                val appEl = applicationElement as? org.w3c.dom.Element
                if (appEl != null) {
                    for (appSplitAttr in listOf("android:isSplitRequired", "android:isolatedSplits", "android:splitName")) {
                        if (appEl.hasAttribute(appSplitAttr)) {
                            appEl.removeAttribute(appSplitAttr)
                            Log.info("Removed leftover application attribute: $appSplitAttr")
                        }
                    }
                    if (appEl.getAttribute("android:testOnly").equals("true", ignoreCase = true)) {
                        appEl.removeAttribute("android:testOnly")
                        Log.info("Removed android:testOnly=\"true\" from <application>")
                    }
                    val metaNodes = appEl.getElementsByTagName("meta-data")
                    val forbiddenMetaNames = setOf(
                        "com.android.vending.splits.required",
                        "com.android.vending.splits",
                        "com.android.stamp.source",
                        "com.android.stamp.type",
                        "com.android.dynamic.apk.fused.modules"
                    )
                    val metaToRemove = mutableListOf<org.w3c.dom.Element>()
                    for (i in 0 until metaNodes.length) {
                        val md = metaNodes.item(i) as? org.w3c.dom.Element ?: continue
                        val mdName = md.getAttribute("android:name")
                        if (mdName in forbiddenMetaNames) {
                            metaToRemove.add(md)
                        }
                    }
                    metaToRemove.forEach { md ->
                        val removedName = md.getAttribute("android:name")
                        md.parentNode?.removeChild(md)
                        Log.info("Removed leftover split/stamp meta-data: $removedName")
                    }
                }

                // Android 12–16 (targetSdk >= 31) strictly rejects APKs where any <activity>,
                // <activity-alias>, <service>, or <receiver> with <intent-filter> omits android:exported.
                var fixedExportedCount = 0
                for (tag in listOf("activity", "activity-alias", "service", "receiver")) {
                    val nodes = manifestDoc.getElementsByTagName(tag)
                    for (i in 0 until nodes.length) {
                        val el = nodes.item(i) as? org.w3c.dom.Element ?: continue
                        if (el.hasAttribute("android:exported")) continue
                        var hasIntentFilter = false
                        var isLauncher = false
                        val children = el.childNodes
                        for (j in 0 until children.length) {
                            val child = children.item(j) as? org.w3c.dom.Element ?: continue
                            if (child.tagName != "intent-filter") continue
                            hasIntentFilter = true
                            var hasMain = false
                            var hasLauncherCat = false
                            val fChildren = child.childNodes
                            for (k in 0 until fChildren.length) {
                                val fc = fChildren.item(k) as? org.w3c.dom.Element ?: continue
                                val n = fc.getAttribute("android:name")
                                if (fc.tagName == "action" && n == "android.intent.action.MAIN") hasMain = true
                                if (fc.tagName == "category" && (
                                        n == "android.intent.category.LAUNCHER" ||
                                            n == "android.intent.category.LEANBACK_LAUNCHER"
                                        )
                                ) {
                                    hasLauncherCat = true
                                }
                            }
                            if (hasMain && hasLauncherCat) isLauncher = true
                        }
                        if (hasIntentFilter) {
                            val exportedVal = if (isLauncher) "true" else "false"
                            el.setAttribute("android:exported", exportedVal)
                            fixedExportedCount++
                            Log.info("Added missing android:exported=\"$exportedVal\" to <$tag android:name=\"${el.getAttribute("android:name")}\">")
                        }
                    }
                }
                if (fixedExportedCount > 0) {
                    Log.info("Fixed $fixedExportedCount component(s) missing explicit android:exported for Android 12–16 compatibility.")
                }

                ResourceParser.buildXmlFile(manifestDoc, manifestFile) // build manifest xml file
                success("Activities & providers added successfully from Instafel base")
            }
        },
        @PInfos.TaskInfo("Merge Instafel strings with IG")
        object: InstafelTask() {
            override fun execute() {
                val igResources = ResourceParser.parseResString(getValueResourceFile("strings.xml"))

                resDataParser.resourcesStrings["strings"]?.let { sourceResources ->
                    mergeResources(igResources, sourceResources)
                }

                igResources.document?.let { doc ->
                    igResources.sourceFile?.let { file ->
                        ResourceParser.buildXmlFile(doc, file)
                    }
                }

                val strings: Map<String, Resources<RTypes.TString>> = resDataParser.resourcesStrings

                Env.INSTAFEL_LOCALES.forEach { localeInfo ->
                    val targetFile = File(Utils.mergePaths("$valuesFolderPath-${localeInfo.androidLangCode}", "strings.xml"))
                    val targetResources = ResourceParser.parseResString(targetFile)

                    strings["strings-${localeInfo.androidLangCode}"]?.let { sourceResources ->
                        mergeResources(targetResources, sourceResources)
                    }
                }

                success("Instafel strings merged successfully.")
            }
        },
        @PInfos.TaskInfo("Copy IFL resources into Instagram")
        object: InstafelTask() {
            override fun execute() {
                mergeResources(ResourceParser.parseResColor(
                    getValueResourceFile("colors.xml")
                ), resDataParser.resourcesColor);
                mergeResources(ResourceParser.parseResAttr(
                    getValueResourceFile("attrs.xml")
                ), resDataParser.resourcesAttr);
                mergeResources(ResourceParser.parseResId(
                    getValueResourceFile("ids.xml")
                ), resDataParser.resourcesId);
                mergeResources(ResourceParser.parseResStyle(
                    getValueResourceFile("styles.xml")
                ), resDataParser.resourcesStyle);

                success("All resources merged succesfully");
            }
        },
        @PInfos.TaskInfo("Copy public resources with new IDs")
        object: InstafelTask() {
            override fun execute() {
                val igPublic: Resources<RTypes.TPublic> = ResourceParser.parseResPublic(getValueResourceFile("public.xml"))
                val categorizedIGPublics: Map<String, List<Int>> = ResourceHelper.getIDsWithCategory(igPublic)
                val lastResourceIds = ResourceHelper.getBiggestResourceID(categorizedIGPublics)

                val iflPublic: Resources<RTypes.TPublic> = resDataParser.resourcesPublic
                iflPublic.forEach { tPublic ->
                    val newId = lastResourceIds[tPublic.type] + 1
                    lastResourceIds[tPublic.type] = newId
                    tPublic.id = ResourceHelper.convertToHex(newId)
                }

                Log.info("Totally ${iflPublic.count()} public's id updated.")

                mergeResources(igPublic, iflPublic)
                success("ID's successfully defined.")
            }
        },
        @PInfos.TaskInfo("Update Instafel R classes")
        object: InstafelTask() {
            override fun execute() {
                val smaliFolder = File(
                    Utils.mergePaths(
                        smaliUtils.getSmaliFolderByPaths("venista", "app")!!.absolutePath,
                        "venista", "app"
                    )
                )

                val files: Collection<File> = FileUtils.listFiles(smaliFolder, PrefixFileFilter("R$"), TrueFileFilter.INSTANCE)
                val igResources: Resources<RTypes.TPublic> = ResourceParser.parseResPublic(getValueResourceFile("public.xml"))
                igResources.resources.removeIf { !it.name.startsWith("ifl_") }
                files.forEach { file -> ResourceHelper.updateRClass(igResources, file) }

                success("All R classes updated successfully.")
            }
        }
    )

    private fun <T : ResourceType> mergeResources(target: Resources<T>, source: Resources<T>) {
        source.forEach { resource ->
            target.addExternalResource(resource)
        }

        target.document?.let { doc ->
            target.sourceFile?.let { file ->
                ResourceParser.buildXmlFile(doc, file)
            }
        }

        Log.info("Totally ${source.count()} resource(s) added to ${target.resTypeName}")
    }

    private fun getValueResourceFile(fileName: String): File {
        return File(Utils.mergePaths(valuesFolderPath, fileName))
    }

    private fun prepareResData() {
        val resDataPath = File(Utils.mergePaths(Env.PROJECT_DIR, "ifl_data_temp.xml"))
        Utils.copyResourceToFile("/ifl_sources/ifl_data.xml", resDataPath)
        resDataParser = IFLResData.Parser(resDataPath)
    }
}
