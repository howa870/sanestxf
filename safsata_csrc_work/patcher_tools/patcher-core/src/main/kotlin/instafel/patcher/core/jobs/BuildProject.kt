/*
 * (c) 2026 Muhammed Ali Bulut, All rights reserved.
 *
 * See LICENSE file in repository root for copy file of license. For copyright
 * notices, technical issues, feedback, or any other related to this code file or
 * project, please contact me via mamii@mamii.dev or other ways.
 */

package instafel.patcher.core.jobs

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import instafel.patcher.core.source.APKSigner
import instafel.patcher.core.source.SourceManager
import instafel.patcher.core.source.SourceUtils
import instafel.patcher.core.source.WorkingDir
import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.SmaliUtils
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.modals.CLIJob
import instafel.patcher.core.utils.modals.pojo.BuildInfo
import instafel.patcher.core.utils.modals.pojo.FileInfo
import instafel.patcher.core.utils.modals.pojo.FileInfos
import instafel.patcher.core.utils.modals.pojo.Patcher
import instafel.patcher.core.utils.modals.pojo.PatcherData
import instafel.patcher.core.utils.resources.ResourceParser
import org.apache.commons.io.FileUtils
import org.apache.commons.io.filefilter.TrueFileFilter
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

object BuildProject: CLIJob {

    lateinit var smaliUtils: SmaliUtils
    lateinit var sourceManager: SourceManager
    lateinit var IG_VERSION: String
    lateinit var IG_VER_CODE: String
    var GENERATION_ID: String = "NOT_PROD_MODE"
    var IFL_VERSION = 0
    lateinit var APK_UC: File
    lateinit var APK_C: File
    lateinit var buildFolder: File
    lateinit var sourcesFolder: File
    lateinit var APK_SIGNER_JAR: File
    lateinit var TESTKEY_KS: File
    lateinit var BUILD_TS: String
    lateinit var cloneRefFolder: File
    private val movedCloneFiles = mutableListOf<String>()

    var isCloneGenerated = false
    var isProductionMode = false

    override fun runJob(vararg args: Any) {
        val workingDir = args.getOrNull(0) as? File
        val coreCommit = args.getOrNull(1) as? String
        val projectTag = args.getOrNull(2) as? String
        val projectVersion = args.getOrNull(3) as? String

        if (workingDir !is File || coreCommit !is String || projectTag !is String || projectVersion !is String) {
            Log.severe("Wrong arguments given by CLI")
            exitProcess(-1)
        }

        try {
            Env.PROJECT_DIR = WorkingDir.getExistsWorkingDir(workingDir)
            Env.setupConfig()
            Env.setupProject()

            Log.info("Building \"${workingDir.name}\" project...")
            configureEnvironment()
            setOutputAPKFiles()
            updateAppEnv(coreCommit, projectTag, projectVersion)
            generateAPKs()
            ensureResourcesArscStored(APK_UC, "Unclone")
            embedBundledMapping(APK_UC, "Unclone")
            embedIntegrityManifest(APK_UC, "Unclone")
            if (isCloneGenerated) {
                ensureResourcesArscStored(APK_C, "Clone")
                embedBundledMapping(APK_C, "Clone")
                embedIntegrityManifest(APK_C, "Clone")
            }
            signOutputs()
            generateBuildInfo(coreCommit, projectTag, projectVersion)
            Log.info("Project successfully built into /build folder of project")

            Env.saveConfig()
            Env.saveProject()
        } catch (e: Throwable) {
            e.printStackTrace()
            Log.severe("BuildProject failed: ${e::class.java.name}: ${e.message}")
            exitProcess(1)
        }
    }

    private fun isCloneRequested(): Boolean {
        val groupHit = Env.Project.appliedPatches.groupPatches.any { group ->
            group.shortname == "clone" ||
                group.patches.any { it.shortname == "clone_general" || it.shortname == "clone_replace_strs" }
        }
        val singleHit = Env.Project.appliedPatches.singlePatches.any {
            it.shortname == "clone" || it.shortname == "clone_general" || it.shortname == "clone_replace_strs"
        }
        return groupHit || singleHit
    }

    private fun requireValidApk(file: File, label: String) {
        if (!file.isFile || file.length() <= 0L) {
            Log.severe("$label APK is missing or empty: ${file.absolutePath}")
            exitProcess(1)
        }
    }

    private fun isStaleSignatureEntry(entryName: String): Boolean {
        val upper = entryName.uppercase()
        if (upper == "STAMP-CERT-SHA256") return true
        if (!upper.startsWith("META-INF/")) return false
        if (upper == "META-INF/MANIFEST.MF") return true
        val base = upper.removePrefix("META-INF/")
        if (base.startsWith("SIG-")) return true
        return upper.endsWith(".SF") ||
            upper.endsWith(".RSA") ||
            upper.endsWith(".DSA") ||
            upper.endsWith(".EC")
    }

    private fun isNativeLibEntry(entryName: String): Boolean {
        val low = entryName.lowercase()
        return low.startsWith("lib/") && low.endsWith(".so")
    }

    private fun isExtractNativeLibsTrue(label: String): Boolean {
        val manifestFile = if (label == "Clone") {
            File(cloneRefFolder, "AndroidManifest.xml").takeIf { it.isFile }
                ?: File(sourcesFolder, "AndroidManifest.xml")
        } else {
            File(sourcesFolder, "AndroidManifest.xml")
        }
        if (!manifestFile.isFile) return false
        return try {
            val doc = ResourceParser.parseResourceDocument(manifestFile)
            val appEl = ResourceParser.getElementsFromResFile(doc, "application").firstOrNull()
            appEl?.getAttribute("android:extractNativeLibs")?.trim().equals("true", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    private fun shouldStoreNativeLibs(label: String): Boolean {
        val extractTrue = isExtractNativeLibsTrue(label)
        if (extractTrue) {
            Log.info("$label manifest declares android:extractNativeLibs=\"true\"; still enforcing ZIP_STORED for lib/**/*.so (Android 15/16/17 16 KB page compatibility).")
        }
        return true
    }

    /**
     * Streams a ZIP entry as {@code ZIP_STORED} using constant 64 KB heap memory (two-pass CRC32 +
     * copy) to avoid OutOfMemoryError on large uncompressed native {@code .so} libraries or
     * {@code resources.arsc} inside ~200 MB APKs.
     */
    private fun copyEntryStored(zip: ZipFile, entry: ZipEntry, zos: ZipOutputStream, buf: ByteArray) {
        if (entry.isDirectory) {
            val outDir = ZipEntry(entry.name).apply {
                method = ZipEntry.STORED
                size = 0L
                compressedSize = 0L
                crc = 0L
                if (entry.time >= 0L) time = entry.time
            }
            zos.putNextEntry(outDir)
            zos.closeEntry()
            return
        }
        val crc = CRC32()
        var total = 0L
        zip.getInputStream(entry).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                crc.update(buf, 0, read)
                total += read
            }
        }
        val outEntry = ZipEntry(entry.name).apply {
            method = ZipEntry.STORED
            size = total
            compressedSize = total
            this.crc = crc.value
            if (entry.time >= 0L) time = entry.time
        }
        zos.putNextEntry(outEntry)
        zip.getInputStream(entry).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                zos.write(buf, 0, read)
            }
        }
        zos.closeEntry()
    }

    /**
     * Android 11+ (API 30+) strictly rejects APKs whose resources.arsc entry is compressed
     * (DEFLATED) or not 4-byte aligned, and Android 12–16 rejects APKs with compressed native
     * {@code lib/&#42;&#42;/&#42;.so} entries when {@code extractNativeLibs} is false (or omitted).
     * Also strips stale Play Store stamp/signature entries before re-signing.
     */
    private fun ensureResourcesArscStored(apkFile: File, label: String) {
        val storeNativeLibs = shouldStoreNativeLibs(label)
        var arscCompressed = false
        var compressedSoCount = 0
        var staleSigCount = 0
        var duplicateCount = 0

        ZipFile(apkFile).use { zip ->
            val arsc = zip.getEntry("resources.arsc")
            if (arsc == null) {
                Log.severe("$label APK is missing resources.arsc: ${apkFile.absolutePath}")
                exitProcess(1)
            }
            if (arsc.method != ZipEntry.STORED) {
                arscCompressed = true
            }
            val seenCheck = HashSet<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!seenCheck.add(entry.name)) {
                    duplicateCount++
                    continue
                }
                if (isStaleSignatureEntry(entry.name)) {
                    staleSigCount++
                    continue
                }
                if (storeNativeLibs && !entry.isDirectory && isNativeLibEntry(entry.name) && entry.method != ZipEntry.STORED) {
                    compressedSoCount++
                }
            }
        }

        if (!arscCompressed && compressedSoCount == 0 && staleSigCount == 0 && duplicateCount == 0) {
            Log.info("$label APK archive checks passed (resources.arsc STORED, storeNativeLibs=$storeNativeLibs, no stale stamps/sigs).")
            return
        }

        Log.info(
            "$label APK rewriting archive before signing (arscCompressed=$arscCompressed, " +
                "compressedSo=$compressedSoCount, storeNativeLibs=$storeNativeLibs, staleSigs=$staleSigCount, duplicates=$duplicateCount)..."
        )

        val tempFile = File(apkFile.parentFile, "${apkFile.name}.arsc_stored_tmp")
        if (tempFile.exists()) FileUtils.deleteQuietly(tempFile)
        val buf = ByteArray(64 * 1024)
        ZipFile(apkFile).use { zip ->
            ZipOutputStream(tempFile.outputStream().buffered()).use { zos ->
                val seen = HashSet<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (isStaleSignatureEntry(entry.name)) continue
                    if (!seen.add(entry.name)) continue
                    val mustStore = entry.name == "resources.arsc" ||
                        (storeNativeLibs && !entry.isDirectory && isNativeLibEntry(entry.name)) ||
                        entry.method == ZipEntry.STORED
                    if (mustStore) {
                        copyEntryStored(zip, entry, zos, buf)
                    } else {
                        val outEntry = ZipEntry(entry.name).apply {
                            method = ZipEntry.DEFLATED
                            if (entry.time >= 0L) time = entry.time
                        }
                        zos.putNextEntry(outEntry)
                        zip.getInputStream(entry).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
        }

        if (!tempFile.isFile || tempFile.length() <= 0L) {
            Log.severe("Failed to rewrite $label APK with uncompressed resources.arsc/native libs: ${tempFile.absolutePath}")
            exitProcess(1)
        }
        FileUtils.deleteQuietly(apkFile)
        if (!tempFile.renameTo(apkFile)) {
            FileUtils.moveFile(tempFile, apkFile)
        }
        Log.info("$label APK rewritten cleanly (${apkFile.length()} bytes).")
    }

    /**
     * Resolves {@code id_name_mapping.json} from {@code IFL_MAPPING_FILE} (when set) or from the
     * patcher-core classpath resource {@code /mappings/id_name_mapping.json}, validates that it is
     * a pure {@link JSONArray} compatible with {@code OverridesManager.parseMappingFile(JSONArray)},
     * injects it into {@code assets/mobileconfig/id_name_mapping.json} before
     * {@link #embedIntegrityManifest(File, String)} and {@link #signOutputs()}, and verifies both
     * entry presence and SHA-256 digest in the rewritten APK.
     */
    private fun embedBundledMapping(apkFile: File, label: String) {
        val assetEntryName = "assets/mobileconfig/id_name_mapping.json"
        val envPath = System.getenv("IFL_MAPPING_FILE")?.trim().orEmpty()
        val mappingBytes: ByteArray
        val sourceLabel: String

        if (envPath.isNotEmpty()) {
            val envFile = File(envPath)
            if (!envFile.isFile || envFile.length() <= 0L) {
                Log.severe("IFL_MAPPING_FILE points to a missing or empty file: $envPath")
                exitProcess(1)
            }
            mappingBytes = envFile.readBytes()
            sourceLabel = "IFL_MAPPING_FILE=${envFile.absolutePath}"
        } else {
            val stream = BuildProject::class.java.getResourceAsStream("/mappings/id_name_mapping.json")
            if (stream == null) {
                Log.warning("No bundled /mappings/id_name_mapping.json resource and IFL_MAPPING_FILE is unset; skipping mapping injection for $label APK.")
                return
            }
            mappingBytes = stream.use { it.readBytes() }
            sourceLabel = "resource:/mappings/id_name_mapping.json"
        }

        if (mappingBytes.isEmpty() || mappingBytes.size > 20 * 1024 * 1024) {
            Log.severe("Invalid mapping file size (${mappingBytes.size} bytes) from $sourceLabel")
            exitProcess(1)
        }

        val arr = try {
            val text = mappingBytes.toString(Charsets.UTF_8).trim()
            if (!text.startsWith("[")) {
                throw IllegalArgumentException("Expected JSONArray starting with '['")
            }
            JSONArray(text)
        } catch (e: Exception) {
            Log.severe("Invalid JSONArray mapping from $sourceLabel: ${e.message}")
            exitProcess(1)
        }

        if (arr.length() == 0) {
            Log.severe("Mapping JSONArray from $sourceLabel is empty.")
            exitProcess(1)
        }

        val numRegex = Regex("""^\d+$""")
        var validEntries = 0
        for (i in 0 until arr.length()) {
            val entry = arr.optString(i, "")
            val parts = entry.split(":")
            if (parts.size < 2 || !numRegex.matches(parts[0]) || parts[1].isEmpty() || (parts.size - 2) % 2 != 0) {
                Log.severe("Malformed mapping entry at index $i from $sourceLabel.")
                exitProcess(1)
            }
            validEntries++
        }

        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(mappingBytes)
            .joinToString("") { "%02x".format(it) }

        val storeNativeLibs = shouldStoreNativeLibs(label)
        val tempFile = File(apkFile.parentFile, "${apkFile.name}.mapping_tmp")
        if (tempFile.exists()) FileUtils.deleteQuietly(tempFile)
        val buf = ByteArray(64 * 1024)
        ZipFile(apkFile).use { zip ->
            ZipOutputStream(tempFile.outputStream().buffered()).use { zos ->
                val seen = HashSet<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name.equals(assetEntryName, ignoreCase = true)) continue
                    if (isStaleSignatureEntry(entry.name)) continue
                    if (!seen.add(entry.name)) continue
                    val mustStore = entry.name == "resources.arsc" ||
                        (storeNativeLibs && !entry.isDirectory && isNativeLibEntry(entry.name)) ||
                        entry.method == ZipEntry.STORED
                    if (mustStore) {
                        copyEntryStored(zip, entry, zos, buf)
                    } else {
                        val outEntry = ZipEntry(entry.name).apply {
                            method = ZipEntry.DEFLATED
                            if (entry.time >= 0L) time = entry.time
                        }
                        zos.putNextEntry(outEntry)
                        zip.getInputStream(entry).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                val outMap = ZipEntry(assetEntryName).apply {
                    method = ZipEntry.DEFLATED
                }
                zos.putNextEntry(outMap)
                zos.write(mappingBytes)
                zos.closeEntry()
            }
        }

        if (!tempFile.isFile || tempFile.length() <= 0L) {
            Log.severe("Failed to embed $assetEntryName into $label APK: ${tempFile.absolutePath}")
            exitProcess(1)
        }
        FileUtils.deleteQuietly(apkFile)
        if (!tempFile.renameTo(apkFile)) {
            FileUtils.moveFile(tempFile, apkFile)
        }

        // Verify entry presence and SHA-256 directly inside the rewritten APK
        ZipFile(apkFile).use { verifyZip ->
            val e = verifyZip.getEntry(assetEntryName)
            if (e == null) {
                Log.severe("Verification failed: $assetEntryName missing after injection into $label APK.")
                exitProcess(1)
            }
            val md = MessageDigest.getInstance("SHA-256")
            var writtenBytes = 0L
            verifyZip.getInputStream(e).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                    writtenBytes += read
                }
            }
            val gotSha = md.digest().joinToString("") { "%02x".format(it) }
            if (gotSha != expectedSha || writtenBytes != mappingBytes.size.toLong()) {
                Log.severe("Verification failed for $assetEntryName in $label APK: expected sha256=$expectedSha (${mappingBytes.size} B), got sha256=$gotSha ($writtenBytes B).")
                exitProcess(1)
            }
        }
        Log.info("Embedded & verified $assetEntryName into $label APK ($validEntries entries, ${mappingBytes.size} B, sha256=$expectedSha, from $sourceLabel).")
    }

    /**
     * Generates {@code assets/instavion_integrity.json} containing SHA-256 digests for root
     * {@code classes*.dex}, {@code AndroidManifest.xml}, {@code resources.arsc}, and native
     * {@code lib/&#42;&#42;/&#42;.so} libraries (explicitly excluding itself and {@code META-INF/&#42;}),
     * streaming {@code ZIP_STORED} entries in constant memory. Must run before {@link #signOutputs()}.
     */
    private fun embedIntegrityManifest(apkFile: File, label: String) {
        val manifestEntryName = "assets/instavion_integrity.json"
        val digests = sortedMapOf<String, String>()
        val buf = ByteArray(64 * 1024)
        ZipFile(apkFile).use { zip ->
            val seenDigest = HashSet<String>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name ?: continue
                if (!seenDigest.add(name)) continue
                if (name.equals(manifestEntryName, ignoreCase = true)) continue
                if (name.startsWith("META-INF/", ignoreCase = true)) continue
                val include = name == "AndroidManifest.xml"
                    || name == "resources.arsc"
                    || (!name.contains("/") && name.endsWith(".dex", ignoreCase = true))
                    || (name.startsWith("lib/") && name.endsWith(".so", ignoreCase = true))
                if (!include) continue
                val md = MessageDigest.getInstance("SHA-256")
                zip.getInputStream(entry).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        md.update(buf, 0, read)
                    }
                }
                digests[name] = md.digest().joinToString("") { "%02x".format(it) }
            }
        }

        if (digests.isEmpty()) {
            Log.severe("Integrity manifest generation failed for $label APK: no target entries found.")
            exitProcess(1)
        }

        val jsonPayload = GsonBuilder().disableHtmlEscaping().create()
            .toJson(mapOf("version" to 1, "sha256" to digests))
            .toByteArray(Charsets.UTF_8)
        val storeNativeLibs = shouldStoreNativeLibs(label)
        val tempFile = File(apkFile.parentFile, "${apkFile.name}.integrity_tmp")
        if (tempFile.exists()) FileUtils.deleteQuietly(tempFile)
        ZipFile(apkFile).use { zip ->
            ZipOutputStream(tempFile.outputStream().buffered()).use { zos ->
                val seen = HashSet<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.name.equals(manifestEntryName, ignoreCase = true)) continue
                    if (isStaleSignatureEntry(entry.name)) continue
                    if (!seen.add(entry.name)) continue
                    val mustStore = entry.name == "resources.arsc" ||
                        (storeNativeLibs && !entry.isDirectory && isNativeLibEntry(entry.name)) ||
                        entry.method == ZipEntry.STORED
                    if (mustStore) {
                        copyEntryStored(zip, entry, zos, buf)
                    } else {
                        val outEntry = ZipEntry(entry.name).apply {
                            method = ZipEntry.DEFLATED
                            if (entry.time >= 0L) time = entry.time
                        }
                        zos.putNextEntry(outEntry)
                        zip.getInputStream(entry).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                val outManifest = ZipEntry(manifestEntryName).apply {
                    method = ZipEntry.DEFLATED
                }
                zos.putNextEntry(outManifest)
                zos.write(jsonPayload)
                zos.closeEntry()
            }
        }

        if (!tempFile.isFile || tempFile.length() <= 0L) {
            Log.severe("Failed to embed integrity manifest into $label APK: ${tempFile.absolutePath}")
            exitProcess(1)
        }
        FileUtils.deleteQuietly(apkFile)
        if (!tempFile.renameTo(apkFile)) {
            FileUtils.moveFile(tempFile, apkFile)
        }
        Log.info("Embedded $manifestEntryName into $label APK (${digests.size} entries).")
    }

    fun signOutputs() {
        requireValidApk(APK_UC, "Unclone")
        if (isCloneGenerated) {
            requireValidApk(APK_C, "Clone")
        }

        APKSigner.moveOrDeleteApkSigner(true, APK_SIGNER_JAR, TESTKEY_KS)
        try {
            if (isCloneGenerated) {
                signAPKs(APK_UC, APK_C)
            } else {
                signAPKs(APK_UC)
            }
        } finally {
            APKSigner.moveOrDeleteApkSigner(false, APK_SIGNER_JAR, TESTKEY_KS)
        }

        requireValidApk(APK_UC, "Signed unclone")
        if (isCloneGenerated) {
            requireValidApk(APK_C, "Signed clone")
        }
    }

    private fun findZipAlignExecutable(tempDir: File): Pair<File, Map<String, String>>? {
        // 1. Prefer Android SDK build-tools zipalign
        for (envKey in listOf("ANDROID_HOME", "ANDROID_SDK_ROOT")) {
            val root = System.getenv(envKey)?.trim().orEmpty()
            if (root.isNotEmpty()) {
                val bt = File(root, "build-tools")
                if (bt.isDirectory) {
                    val versions = bt.listFiles()
                        ?.filter { it.isDirectory }
                        ?.sortedWith(compareByDescending<File> { f ->
                            Regex("""\d+""").findAll(f.name).mapNotNull { it.value.toIntOrNull() }.toList().joinToString(".") { "%05d".format(it) }
                        })
                        .orEmpty()
                    for (ver in versions) {
                        val bin = File(ver, if (File.separatorChar == '\\') "zipalign.exe" else "zipalign")
                        if (bin.isFile && bin.canExecute()) {
                            return Pair(bin, emptyMap())
                        }
                    }
                }
            }
        }

        // 2. Check PATH
        val pathEnv = System.getenv("PATH").orEmpty()
        val exeName = if (File.separatorChar == '\\') "zipalign.exe" else "zipalign"
        for (dir in pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            val cand = File(dir, exeName)
            if (cand.isFile && cand.canExecute()) {
                return Pair(cand, emptyMap())
            }
        }

        // 3. Fallback: extract bundled linux-zipalign-33_0_2 from signer.jar on Linux x86_64/amd64 only
        val osName = System.getProperty("os.name")?.lowercase().orEmpty()
        val osArch = System.getProperty("os.arch")?.lowercase().orEmpty()
        val isX86_64 = osArch == "amd64" || osArch == "x86_64"
        if (osName.contains("linux") && APK_SIGNER_JAR.isFile) {
            if (!isX86_64) {
                Log.warning("Skipping bundled linux-zipalign-33_0_2 on unsupported architecture '$osArch' (requires x86_64/amd64). Install Android SDK build-tools zipalign.")
                return null
            }
            try {
                ZipFile(APK_SIGNER_JAR).use { zf ->
                    val binEntry = zf.getEntry("linux-zipalign-33_0_2") ?: return null
                    val extractDir = File(tempDir, "za_tmp")
                    val libDir = File(extractDir, "lib64")
                    FileUtils.forceMkdir(libDir)
                    val outBin = File(extractDir, "zipalign")
                    zf.getInputStream(binEntry).use { input ->
                        outBin.outputStream().use { output -> input.copyTo(output) }
                    }
                    outBin.setExecutable(true)
                    val libEntry = zf.getEntry("binary-lib/linux-lib64-33_0_2/libc++.so")
                    val extraEnv = if (libEntry != null) {
                        val outLib = File(libDir, "libc++.so")
                        zf.getInputStream(libEntry).use { input ->
                            outLib.outputStream().use { output -> input.copyTo(output) }
                        }
                        val existing = System.getenv("LD_LIBRARY_PATH").orEmpty()
                        val merged = if (existing.isEmpty()) libDir.absolutePath else "${libDir.absolutePath}:$existing"
                        mapOf("LD_LIBRARY_PATH" to merged)
                    } else {
                        emptyMap()
                    }
                    return Pair(outBin, extraEnv)
                }
            } catch (e: Exception) {
                Log.warning("Could not extract bundled zipalign: ${e.message}")
            }
        }
        return null
    }

    private fun findApkSignerExecutable(): File? {
        val exeName = if (File.separatorChar == '\\') "apksigner.bat" else "apksigner"
        for (envKey in listOf("ANDROID_HOME", "ANDROID_SDK_ROOT")) {
            val root = System.getenv(envKey)?.trim().orEmpty()
            if (root.isNotEmpty()) {
                val bt = File(root, "build-tools")
                if (bt.isDirectory) {
                    val versions = bt.listFiles()
                        ?.filter { it.isDirectory }
                        ?.sortedWith(compareByDescending<File> { f ->
                            Regex("""\d+""").findAll(f.name).mapNotNull { it.value.toIntOrNull() }.toList().joinToString(".") { "%05d".format(it) }
                        })
                        .orEmpty()
                    for (ver in versions) {
                        val bin = File(ver, exeName)
                        if (bin.isFile && (File.separatorChar == '\\' || bin.canExecute())) {
                            return bin
                        }
                    }
                }
            }
        }
        val pathEnv = System.getenv("PATH").orEmpty()
        for (dir in pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            val cand = File(dir, exeName)
            if (cand.isFile && (File.separatorChar == '\\' || cand.canExecute())) {
                return cand
            }
        }
        return null
    }

    private fun readMinSdkVersionFromApktoolYml(): Int? {
        return try {
            val ymlFile = File(sourcesFolder, "apktool.yml")
            if (!ymlFile.isFile) return null
            val lines = ymlFile.readLines(Charsets.UTF_8)
            var inSdkInfo = false
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed == "sdkInfo:") {
                    inSdkInfo = true
                    continue
                }
                if (inSdkInfo) {
                    if (line.isNotEmpty() && !line[0].isWhitespace() && trimmed.isNotEmpty()) {
                        break
                    }
                    val m = Regex("""^minSdkVersion:\s*['"]?(\d+)['"]?\s*$""").matchEntire(trimmed)
                    if (m != null) {
                        val v = m.groupValues[1].toIntOrNull()
                        if (v != null && v in 1..60) return v
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Transitional helper allowing builds to continue ONLY while testkey.keystore is still present
     * and GitHub Secrets (INSTAVION_KEYSTORE_*) have not yet been configured. Remove this fallback
     * once Secrets are verified end-to-end and set INSTAVION_REQUIRE_SECRET_KEYSTORE=true in CI.
     */
    private fun isTransitionalFallbackAllowed(): Boolean {
        val requireSecretKs = System.getenv("INSTAVION_REQUIRE_SECRET_KEYSTORE")?.trim().equals("true", ignoreCase = true)
        return !requireSecretKs && !APKSigner.hasAnyExternalKeystoreConfig()
    }

    private fun resolveTransitionalAlias(): String {
        return System.getenv("INSTAVION_LEGACY_KS_ALIAS")?.trim()?.ifEmpty { null } ?: "testkey"
    }

    private fun resolveTransitionalPass(envName: String): String {
        val fromEnv = System.getenv(envName)
        if (!fromEnv.isNullOrEmpty()) return fromEnv
        return "android"
    }

    fun signAPKs(vararg APKs: File) {
        Log.info("Signing APKs")

        val extPath = System.getenv("INSTAVION_KEYSTORE_PATH")?.trim().orEmpty()
        val extPass = System.getenv("INSTAVION_KEYSTORE_PASSWORD").orEmpty()
        val extAlias = System.getenv("INSTAVION_KEY_ALIAS")?.trim().orEmpty()
        val extKeyPass = System.getenv("INSTAVION_KEY_PASSWORD").orEmpty()
        val anyExternalSet = APKSigner.hasAnyExternalKeystoreConfig()
        val hasExternalKs = APKSigner.hasCompleteExternalKeystoreConfig()

        if (anyExternalSet && !hasExternalKs) {
            Log.severe("Incomplete INSTAVION_KEYSTORE_* configuration: all four variables (PATH, PASSWORD, ALIAS, KEY_PASSWORD) are required.")
            exitProcess(1)
        }

        val signingKs: File
        val ksAlias: String
        val ksPass: String
        val ksKeyPass: String

        if (hasExternalKs) {
            val candidate = File(extPath)
            if (!candidate.isFile || candidate.length() <= 0L) {
                Log.severe("External keystore file is missing or empty.")
                exitProcess(1)
            }
            signingKs = candidate
            ksAlias = extAlias
            ksPass = extPass
            ksKeyPass = extKeyPass
            Log.info("Using external environment keystore for signing APKs.")
        } else {
            if (!isTransitionalFallbackAllowed()) {
                Log.severe("INSTAVION_REQUIRE_SECRET_KEYSTORE=true, but INSTAVION_KEYSTORE_* secrets are not configured.")
                exitProcess(1)
            }
            if (!TESTKEY_KS.isFile || TESTKEY_KS.length() <= 0L) {
                Log.severe("Keystore file is missing or empty: ${TESTKEY_KS.absolutePath}")
                exitProcess(1)
            }
            signingKs = TESTKEY_KS
            ksAlias = resolveTransitionalAlias()
            ksPass = resolveTransitionalPass("INSTAVION_LEGACY_KS_PASS")
            ksKeyPass = resolveTransitionalPass("INSTAVION_LEGACY_KEY_PASS")
            Log.warning("Using transitional built-in keystore fallback. Configure INSTAVION_KEYSTORE_* GitHub Secrets and enable INSTAVION_REQUIRE_SECRET_KEYSTORE=true.")
        }

        val zipAlignInfo = findZipAlignExecutable(buildFolder)
        if (zipAlignInfo == null) {
            Log.severe("zipalign executable not found (checked ANDROID_HOME, ANDROID_SDK_ROOT, PATH, and bundled tool).")
            exitProcess(1)
        }
        val (zipAlignBin, zipAlignEnv) = zipAlignInfo
        val sdkApkSigner = findApkSignerExecutable()
        if (sdkApkSigner != null) {
            Log.info("Using Android SDK apksigner: ${sdkApkSigner.absolutePath}")
        } else {
            Log.info("Using bundled apksigner fallback from signer.jar")
        }
        val minSdkVersion = readMinSdkVersionFromApktoolYml()
        if (minSdkVersion != null) {
            Log.info("Detected minSdkVersion=$minSdkVersion from apktool.yml for apksigner.")
        }

        val envPassVars = mapOf(
            "INSTAVION_SIGN_KS_PASS" to ksPass,
            "INSTAVION_SIGN_KEY_PASS" to ksKeyPass
        )
        val secretsToMask = listOf(ksPass, ksKeyPass)

        try {
            for (apk in APKs) {
                val alignedTmp = File(apk.parentFile, "${apk.name}.aligned_tmp")
                val signedTmp = File(apk.parentFile, "${apk.name}.signed_tmp")
                val idsigFile = File(apk.parentFile, "${signedTmp.name}.idsig")
                try {
                    FileUtils.deleteQuietly(alignedTmp)
                    FileUtils.deleteQuietly(signedTmp)
                    FileUtils.deleteQuietly(idsigFile)

                    Log.info("Aligning ${apk.name} (16 KB page alignment with 4 KB fallback)...")
                    var alignExit = APKSigner.execBinary(
                        listOf(zipAlignBin.absolutePath, "-P", "16", "-f", "4", apk.absolutePath, alignedTmp.absolutePath),
                        zipAlignEnv,
                        "[ZIPALIGN]"
                    )
                    if (alignExit != 0 || !alignedTmp.isFile || alignedTmp.length() <= 0L) {
                        Log.warning("zipalign -P 16 failed for ${apk.name} (exit=$alignExit); falling back to -p -f 4...")
                        FileUtils.deleteQuietly(alignedTmp)
                        alignExit = APKSigner.execBinary(
                            listOf(zipAlignBin.absolutePath, "-p", "-f", "4", apk.absolutePath, alignedTmp.absolutePath),
                            zipAlignEnv,
                            "[ZIPALIGN]"
                        )
                    }
                    if (alignExit != 0 || !alignedTmp.isFile || alignedTmp.length() <= 0L) {
                        Log.severe("zipalign failed for ${apk.name} (exit code $alignExit)")
                        if (buildFolder.exists()) FileUtils.deleteQuietly(buildFolder)
                        exitProcess(1)
                    }

                    Log.info("Signing ${apk.name} with apksigner (env password passing, no --verbose)...")
                    val signParams = mutableListOf(
                        "sign",
                        "--ks", signingKs.absolutePath,
                        "--ks-key-alias", ksAlias,
                        "--ks-pass", "env:INSTAVION_SIGN_KS_PASS",
                        "--key-pass", "env:INSTAVION_SIGN_KEY_PASS",
                        "--v1-signing-enabled", "true",
                        "--v2-signing-enabled", "true",
                        "--v3-signing-enabled", "true",
                        "--v4-signing-enabled", "false"
                    )
                    if (minSdkVersion != null) {
                        signParams.add("--min-sdk-version")
                        signParams.add(minSdkVersion.toString())
                    }
                    signParams.add("--out")
                    signParams.add(signedTmp.absolutePath)
                    signParams.add(alignedTmp.absolutePath)

                    val signExit = if (sdkApkSigner != null) {
                        APKSigner.execBinaryWithEnv(
                            mutableListOf(sdkApkSigner.absolutePath).apply { addAll(signParams) },
                            envPassVars,
                            secretsToMask,
                            "[SIGNER]"
                        )
                    } else {
                        APKSigner.execToolWithEnv(
                            "com.android.apksigner.ApkSignerTool",
                            signParams,
                            APK_SIGNER_JAR,
                            envPassVars,
                            secretsToMask
                        )
                    }
                    if (signExit != 0 || !signedTmp.isFile || signedTmp.length() <= 0L) {
                        Log.severe("Error while signing ${apk.name} (exit code $signExit), clearing /build directory and force exiting")
                        if (buildFolder.exists()) FileUtils.deleteQuietly(buildFolder)
                        exitProcess(1)
                    }

                    // Post-sign alignment & signature verification so invalid APKs fail immediately
                    val postAlignExit = APKSigner.execBinary(
                        listOf(zipAlignBin.absolutePath, "-c", "-p", "4", signedTmp.absolutePath),
                        zipAlignEnv,
                        "[ZIPALIGN-VERIFY]"
                    )
                    if (postAlignExit != 0) {
                        Log.severe("Post-sign zipalign -c -p 4 failed for ${apk.name} (exit=$postAlignExit)")
                        if (buildFolder.exists()) FileUtils.deleteQuietly(buildFolder)
                        exitProcess(1)
                    }
                    val postAlign16Exit = APKSigner.execBinary(
                        listOf(zipAlignBin.absolutePath, "-c", "-P", "16", "4", signedTmp.absolutePath),
                        zipAlignEnv,
                        "[ZIPALIGN-16K]"
                    )
                    if (postAlign16Exit != 0) {
                        Log.warning("${apk.name} passed 4 KB alignment (-p 4) but not 16 KB alignment (-P 16 4).")
                    }

                    val verifyParams = mutableListOf("verify")
                    if (minSdkVersion != null) {
                        verifyParams.add("--min-sdk-version")
                        verifyParams.add(minSdkVersion.toString())
                    }
                    verifyParams.add(signedTmp.absolutePath)
                    val verifyExit = if (sdkApkSigner != null) {
                        APKSigner.execBinaryWithEnv(
                            mutableListOf(sdkApkSigner.absolutePath).apply { addAll(verifyParams) },
                            emptyMap(),
                            emptyList(),
                            "[SIGNER-VERIFY]"
                        )
                    } else {
                        APKSigner.execToolWithEnv(
                            "com.android.apksigner.ApkSignerTool",
                            verifyParams,
                            APK_SIGNER_JAR,
                            emptyMap(),
                            emptyList()
                        )
                    }
                    if (verifyExit != 0) {
                        Log.severe("Post-sign apksigner verify failed for ${apk.name} (exit=$verifyExit)")
                        if (buildFolder.exists()) FileUtils.deleteQuietly(buildFolder)
                        exitProcess(1)
                    }

                    FileUtils.deleteQuietly(apk)
                    if (!signedTmp.renameTo(apk)) {
                        FileUtils.moveFile(signedTmp, apk)
                    }
                } finally {
                    FileUtils.deleteQuietly(alignedTmp)
                    FileUtils.deleteQuietly(signedTmp)
                    FileUtils.deleteQuietly(idsigFile)
                }
            }
            Log.info("All APKs successfully aligned and signed")
        } finally {
            FileUtils.deleteQuietly(File(buildFolder, "za_tmp"))
        }
    }

    fun generateBuildInfo(coreCommit: String, patcherTag: String, patcherVersion: String) {
        requireValidApk(APK_UC, "Unclone")
        val cloneInfo = if (isCloneGenerated) {
            requireValidApk(APK_C, "Clone")
            FileInfo(
                fileName = APK_C.name,
                fileHash = Utils.getFileMD5(APK_C)
            )
        } else {
            Log.info("Clone variant was not generated; omitting clone entry in build_info.json.")
            null
        }

        val buildInfo = BuildInfo(
            manifestVersion = 1,
            patcher = Patcher(
                version = patcherVersion,
                commit = coreCommit,
                channel = patcherTag
            ),
            patcherData = PatcherData(
                buildDate = BUILD_TS,
                generationId = GENERATION_ID,
                iflVersion = IFL_VERSION,
                igVersion = IG_VERSION,
                igVersionCode = IG_VER_CODE
            ),
            fileInfos = FileInfos(
                unclone = FileInfo(
                    fileName = APK_UC.name,
                    fileHash = Utils.getFileMD5(APK_UC)
                ),
                clone = cloneInfo
            ),
        )

        val bInfoFile = File(Utils.mergePaths(buildFolder.absolutePath, "build_info.json"))
        FileUtils.writeStringToFile(bInfoFile, Env.gson.toJson(buildInfo, BuildInfo::class.java), Charsets.UTF_8)
        if (!bInfoFile.isFile || bInfoFile.length() <= 0L) {
            Log.severe("Failed to write build_info.json: ${bInfoFile.absolutePath}")
            exitProcess(1)
        }
        Log.info("Build information file saved.")
    }


    fun generateAPKs() {
        Log.info("Generating APKs...")
        Log.info("Generating unclone variant...")
        sourceManager.build(APK_UC.name)
        requireValidApk(APK_UC, "Unclone")
        Log.info("Unclone APK successfully generated.")

        if (isCloneGenerated) {
            Log.info("Generating clone variant...")
            var swapped = false
            try {
                replaceSourceFiles(true)
                swapped = true
                sourceManager.build(APK_C.name)
                requireValidApk(APK_C, "Clone")
                Log.info("Clone APK successfully generated.")
            } finally {
                if (swapped || movedCloneFiles.isNotEmpty()) {
                    replaceSourceFiles(false)
                }
            }
        }
    }

    fun replaceSourceFiles(type: Boolean) {
        val originalTempDir = File(Utils.mergePaths(Env.PROJECT_DIR, "orig_temp"))
        FileUtils.forceMkdir(originalTempDir)

        if (type) {
            movedCloneFiles.clear()
            val cloneFiles = FileUtils.listFiles(
                cloneRefFolder,
                TrueFileFilter.TRUE,
                TrueFileFilter.TRUE
            ).sortedBy { it.absolutePath }

            if (cloneFiles.isEmpty()) {
                Log.severe("clone_ref directory contains no files: ${cloneRefFolder.absolutePath}")
                exitProcess(1)
            }

            for (cloneFile in cloneFiles) {
                val relPath = cloneFile.relativeTo(cloneRefFolder).path
                val sourceFile = File(sourcesFolder, relPath)
                val tempOrigFile = File(originalTempDir, relPath)

                if (sourceFile.exists()) {
                    tempOrigFile.parentFile?.let { FileUtils.forceMkdir(it) }
                    FileUtils.moveFile(sourceFile, tempOrigFile)
                }
                sourceFile.parentFile?.let { FileUtils.forceMkdir(it) }
                FileUtils.moveFile(cloneFile, sourceFile)
                movedCloneFiles.add(relPath)
            }
        } else {
            val restoreErrors = mutableListOf<String>()
            for (relPath in movedCloneFiles.toList()) {
                try {
                    val originalFileFromTemp = File(originalTempDir, relPath)
                    val sourceFile = File(sourcesFolder, relPath)
                    val cloneTarget = File(cloneRefFolder, relPath)

                    if (sourceFile.exists()) {
                        cloneTarget.parentFile?.let { FileUtils.forceMkdir(it) }
                        if (cloneTarget.exists()) FileUtils.deleteQuietly(cloneTarget)
                        FileUtils.moveFile(sourceFile, cloneTarget)
                    }
                    if (originalFileFromTemp.exists()) {
                        sourceFile.parentFile?.let { FileUtils.forceMkdir(it) }
                        FileUtils.moveFile(originalFileFromTemp, sourceFile)
                    }
                } catch (e: Exception) {
                    restoreErrors.add("$relPath: ${e.message}")
                }
            }
            movedCloneFiles.clear()
            if (restoreErrors.isNotEmpty()) {
                throw IllegalStateException("Failed to restore source files after clone build: ${restoreErrors.joinToString("; ")}")
            }
        }
    }

    fun configureEnvironment() {
        Log.info("Initializing build environment...")

        smaliUtils = SmaliUtils(Env.PROJECT_DIR)
        BUILD_TS = Instant.now().toString()
        buildFolder = File(Utils.mergePaths(Env.PROJECT_DIR, "build"))
        sourcesFolder = File(Utils.mergePaths(Env.PROJECT_DIR, "sources"))
        APK_SIGNER_JAR = File(Utils.mergePaths(Env.PROJECT_DIR, "build", "signer.jar"))
        TESTKEY_KS = File(Utils.mergePaths(Env.PROJECT_DIR, "build", "testkey.keystore"))
        cloneRefFolder = File(Env.PROJECT_DIR, "clone_ref")
        val cloneRequested = isCloneRequested()
        val cloneRefHasFiles = cloneRefFolder.isDirectory &&
            FileUtils.listFiles(cloneRefFolder, TrueFileFilter.TRUE, TrueFileFilter.TRUE).isNotEmpty()

        if (cloneRequested) {
            val cloneManifest = File(cloneRefFolder, "AndroidManifest.xml")
            if (!cloneRefHasFiles || !cloneManifest.isFile || cloneManifest.length() <= 0L) {
                Log.severe("Clone patch was applied, but clone_ref is missing or lacks AndroidManifest.xml: ${cloneRefFolder.absolutePath}")
                exitProcess(1)
            }
            isCloneGenerated = true
        } else {
            isCloneGenerated = cloneRefHasFiles
            if (isCloneGenerated) {
                Log.info("clone_ref directory detected; clone APK will also be generated.")
            } else {
                Log.info("Clone patch not applied and no clone_ref files found; building unclone APK only.")
            }
        }

        isProductionMode = Env.Config.productionMode
        IG_VER_CODE = Env.Project.igVersionCode.ifEmpty { "E" }
        IG_VERSION = Env.Project.igVersion.ifEmpty { "E" }

        if (buildFolder.exists()) {
            FileUtils.deleteDirectory(buildFolder)
            Log.info("Old build directory got deleted.")
        }
        FileUtils.forceMkdir(buildFolder)

        if (isProductionMode) {
            IFL_VERSION = Env.Project.iflVersion
            GENERATION_ID = Env.Project.generationId.ifEmpty { "E" }

            if (IFL_VERSION == 0 && GENERATION_ID == "E") {
                Log.severe("Environment file is not compatible for building..")
                exitProcess(1)
            }
        } else {
            IFL_VERSION = 0
            GENERATION_ID = "NOT_PROD_MODE"
        }

        if (IG_VERSION == "E" && IG_VER_CODE == "E") {
            Log.severe("Environment file is not compatible for building..")
            exitProcess(1)
        }

        sourceManager = SourceManager().apply {
            config = SourceUtils.getDefaultIflConfigBuilder(config)
            config.frameworkDirectory = SourceUtils.getDefaultFrameworkDirectory()
        }

        Log.info("Building environment is configured successfully (clone=$isCloneGenerated, production=$isProductionMode)")
    }

    fun setOutputAPKFiles() {
        val buildPath = Utils.mergePaths(Env.PROJECT_DIR, "build")

        if (!isProductionMode) {
            APK_UC = File(buildPath, "unclone.apk")
            APK_C = File(buildPath, "clone.apk")
        } else {
            val versionSuffix = "v${IFL_VERSION}_${IG_VERSION}"
            APK_UC = File(buildPath, "instafel_uc_$versionSuffix.apk")
            APK_C = File(buildPath, "instafel_c_$versionSuffix.apk")
        }
    }

    fun updateAppEnv(coreCommit: String, projectTag: String, patcherVersion: String) {
        var envOkCheck = false;
        Env.Project.appliedPatches.groupPatches.forEach { group ->
            group.patches.forEach { patch ->
                if (patch.shortname == "copy_instafel_src") envOkCheck = true;
            }
        }

        if (envOkCheck) {
            Log.info("Updating Instafel app environment...")

            val iflSourceFolder = Env.Project.iflSourcesFolder.ifEmpty { "E" }
            if (iflSourceFolder == "E") {
                Log.severe("IFL_SOURCES_FOLDER is not defined")
                exitProcess(-1)
            }

            val envFile = File(
                Utils.mergePaths(
                    Env.PROJECT_DIR,
                    "sources",
                    iflSourceFolder,
                    "venista",
                    "app",
                    "AppEnv.smali"
                )
            )

            val origEnvFile = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "AppEnv_orig.smali"))

            if (origEnvFile.exists()) {
                FileUtils.copyFile(origEnvFile, envFile)
            } else {
                if (!envFile.isFile) {
                    Log.severe("AppEnv.smali not found at: ${envFile.absolutePath}")
                    exitProcess(1)
                }
                FileUtils.copyFile(envFile, origEnvFile)
            }

            val fContent = smaliUtils.getSmaliFileContent(envFile.absolutePath).toMutableList()

            val pairs = mutableMapOf(
                "_iflver_" to if (isProductionMode) IFL_VERSION.toString() else "NOT_PROD_MODE",
                "_genid_" to if (isProductionMode) GENERATION_ID else "NOT_PROD_MODE",
                "_igver_" to IG_VERSION,
                "_igvercode_" to IG_VER_CODE,
                "_commit_" to coreCommit,
                "_ptag" to projectTag,
                "_pversion_" to "v$patcherVersion",
                "_branch_" to "main"
            )

            Env.Project.appliedPatches.appliedPatchCounts["singles"] = Env.Project.appliedPatches.singlePatches.count()
            Env.Project.appliedPatches.groupPatches.forEach { group -> Env.Project.appliedPatches.appliedPatchCounts[group.shortname] = group.patches.count() }

            val gson = Gson()
            val patchesTextEscaped = gson.toJson(Env.Project.appliedPatches)
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")

            pairs["_patchesjson_"] = patchesTextEscaped

            for ((key, value) in pairs) {
                if (value == null) {
                    Log.severe("Property \"$key\" is empty.")
                }
            }

            val prodFieldRegex = Regex("""^\s*\.field\s+.*\bPRODUCTION_MODE:Z\b""")
            val prodSputRegex = Regex("""^\s*sput-boolean\s+([vp]\d+),\s*Lvenista/app/AppEnv;->PRODUCTION_MODE:Z\s*$""")

            for (i in fContent.indices) {
                var line = fContent[i]

                if (prodFieldRegex.containsMatchIn(line)) {
                    line = if (isProductionMode) {
                        ".field public static PRODUCTION_MODE:Z = true"
                    } else {
                        ".field public static PRODUCTION_MODE:Z = false"
                    }
                } else {
                    val sputMatch = prodSputRegex.matchEntire(line)
                    if (sputMatch != null) {
                        val reg = sputMatch.groupValues[1]
                        val constRegex = Regex("""^(\s*const/4\s+""" + Regex.escape(reg) + """,\s*)0x[01](\s*)$""")
                        val targetVal = if (isProductionMode) "0x1" else "0x0"
                        for (j in i - 1 downTo 0) {
                            val prev = fContent[j]
                            if (prev.isBlank()) continue
                            val constMatch = constRegex.matchEntire(prev)
                            if (constMatch != null) {
                                fContent[j] = "${constMatch.groupValues[1]}$targetVal${constMatch.groupValues[2]}"
                            }
                            break
                        }
                    }
                }

                for ((key, value) in pairs) {
                    if (line.contains(key)) {
                        line = line.replace(key, value)
                    }
                }

                fContent[i] = line
            }

            FileUtils.writeLines(envFile, fContent)
            Log.info("Instafel app environment configured successfully")
        }
    }
}