/*
 * Send Audio As Voice patch for Instafel forks.
 *
 * Lets Instafel send an audio file as a normal Instagram voice message. Instagram's own
 * classes are obfuscated, so nothing is hard-coded: every class and field name is
 * discovered from stable fingerprints (string constants and method signatures) and fed into
 * a small generated smali class (VoiceGlue). The Instafel app side lives in
 * venista.app.voice (VoiceBridge, VoiceMessageConverter).
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Env
import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.SearchUtils
import instafel.patcher.core.utils.Utils
import instafel.patcher.core.utils.modals.FileSearchResult
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import kotlinx.coroutines.runBlocking
import org.apache.commons.io.FileUtils
import java.io.File

@PInfos.PatchInfo(
    name = "Send Audio As Voice",
    shortname = "send_audio_as_voice",
    desc = "Adds a menu action that sends an audio file as an Instagram voice message",
    isSingle = true
)
class SendAudioAsVoice : InstafelPatch() {

    // Discovered values (all descriptors include the leading 'L' and trailing ';').
    lateinit var controllerFile: File
    lateinit var controllerDesc: String
    lateinit var sendMethodName: String
    lateinit var recordingDesc: String
    lateinit var recordingFile: File
    lateinit var providerIfaceDesc: String
    lateinit var durationField: String
    lateinit var listField: String
    var providerMethods = listOf<String>()
    var recordingCtorParams = listOf<String>()
    var enumDefaults = mapOf<String, String>()

    /** Splits a smali parameter descriptor string into individual descriptors, in order. */
    private fun parseDescriptors(sig: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < sig.length) {
            when (sig[i]) {
                'L' -> { val e = sig.indexOf(';', i); out.add(sig.substring(i, e + 1)); i = e + 1 }
                '[' -> {
                    var j = i; while (j < sig.length && sig[j] == '[') j++
                    if (j < sig.length && sig[j] == 'L') { val e = sig.indexOf(';', j); out.add(sig.substring(i, e + 1)); i = e + 1 }
                    else { out.add(sig.substring(i, j + 1)); i = j + 1 }
                }
                else -> { out.add(sig[i].toString()); i++ }
            }
        }
        return out
    }

    private fun fileFor(desc: String): File? {
        val path = desc.removePrefix("L").removeSuffix(";") + ".smali"
        return smaliUtils.getSmaliFilesByName("/$path").firstOrNull { it.absolutePath.endsWith("/$path") }
    }

    override fun initializeTasks() = mutableListOf(

        @PInfos.TaskInfo("Find voice message controller class")
        object : InstafelTask() {
            override fun execute() {
                // The handler that runs when a recording stops reports its failures with these
                // three strings; together they are a stable fingerprint across releases.
                val result = runBlocking {
                    SearchUtils.getFileContainsAllCords(
                        smaliUtils,
                        listOf(
                            listOf("Send recording failed because"),
                            listOf("\"empty waveForm\""),
                            listOf("\"chronometer reported 0ms duration\"")
                        )
                    )
                }
                controllerFile = when (result) {
                    is FileSearchResult.Success -> result.file
                    is FileSearchResult.NotFound -> {
                        if (result.matchedFiles.size == 1) result.matchedFiles.first()
                        else {
                            failure("Controller class not found or ambiguous (${result.matchedFiles.size} matches).")
                            return
                        }
                    }
                }
                val lines = smaliUtils.getSmaliFileContent(controllerFile.absolutePath)
                controllerDesc = Regex("""^\.class\s+.*?(L[^;\s]+;)""").find(lines.first())?.groupValues?.get(1)
                    ?: run { failure("Cannot read controller class descriptor."); return }
                success("Controller class: $controllerDesc (${controllerFile.name})")
            }
        },

        @PInfos.TaskInfo("Resolve send handler and recording class")
        object : InstafelTask() {
            override fun execute() {
                val lines = smaliUtils.getSmaliFileContent(controllerFile.absolutePath)

                // The method that contains "empty waveForm" has the shape
                // static (Controller, Recording)V: it is the post-recording handler.
                var methodStart = -1
                var signature: String? = null
                for (i in lines.indices) {
                    if (lines[i].startsWith(".method")) methodStart = i
                    if (lines[i].contains("\"empty waveForm\"") && methodStart >= 0) {
                        signature = lines[methodStart]
                        break
                    }
                }
                if (signature == null) {
                    failure("Handler method not found in controller.")
                    return
                }
                val m = Regex("""\.method\s+(?:[\w-]+\s+)*?(\w+)\((L[^;]+;)(L[^;]+;)\)V""").find(signature)
                if (m == null) {
                    failure("Unexpected handler signature: $signature")
                    return
                }
                val (name, first, second) = m.destructured
                if (first != controllerDesc || !signature.contains(" static ")) {
                    failure("Handler is not static(Controller, Recording): $signature")
                    return
                }
                sendMethodName = name
                recordingDesc = second
                Log.info("Handler: $sendMethodName($controllerDesc$recordingDesc)V")

                val recPath = recordingDesc.removePrefix("L").removeSuffix(";") + ".smali"
                val recFiles = smaliUtils.getSmaliFilesByName("/$recPath").filter { it.absolutePath.endsWith("/$recPath") }
                if (recFiles.size != 1) {
                    failure("Recording class file not found or ambiguous (${recFiles.size}).")
                    return
                }
                recordingFile = recFiles.first()
                success("Recording class: $recordingDesc")
            }
        },

        @PInfos.TaskInfo("Read recording class shape")
        object : InstafelTask() {
            override fun execute() {
                val lines = smaliUtils.getSmaliFileContent(recordingFile.absolutePath)

                // The constructor shape changes across Instagram versions (e.g. 459 was
                // (iface, Integer, 3×String); 460 is (enum, iface, 3×String)). Rather than hard-code
                // a shape, parse the parameters and discover each one's role.
                val ctor = lines.firstOrNull { it.startsWith(".method") && it.contains(" constructor <init>(") }
                    ?: run { failure("No constructor in recording class $recordingDesc."); return }
                val sig = Regex("""<init>\((.*)\)V""").find(ctor)?.groupValues?.get(1)
                    ?: run { failure("Cannot read recording constructor params: $ctor"); return }
                recordingCtorParams = parseDescriptors(sig)
                Log.info("Recording constructor params: $recordingCtorParams")

                // duration = the one public non-final int; waveform = the one public final List
                val fields = lines.filter { it.startsWith(".field") }
                val durations = fields.mapNotNull {
                    Regex("""^\.field\s+public\s+(?!final)(?:\w+\s+)*?(\w+):I$""").find(it)?.groupValues?.get(1)
                }
                val lists = fields.mapNotNull {
                    Regex("""^\.field\s+public\s+final\s+(\w+):Ljava/util/List;$""").find(it)?.groupValues?.get(1)
                }
                if (durations.size != 1 || lists.size != 1) {
                    failure("Cannot identify duration/waveform fields (durations=$durations, lists=$lists).")
                    return
                }
                durationField = durations.first()
                listField = lists.first()

                // provider interface = the constructor param that is an interface whose every
                // abstract method is ()Ljava/lang/String; (the glue returns the file path for each).
                providerIfaceDesc = ""
                for (p in recordingCtorParams) {
                    if (!p.startsWith("L")) continue
                    val pf = fileFor(p) ?: continue
                    val pl = smaliUtils.getSmaliFileContent(pf.absolutePath)
                    if (pl.isEmpty() || !pl.first().contains(" interface ")) continue
                    val abstractMethods = pl.filter { it.startsWith(".method") && it.contains(" abstract ") }
                    val stringGetters = abstractMethods.mapNotNull {
                        Regex("""abstract\s+(\w+)\(\)Ljava/lang/String;$""").find(it)?.groupValues?.get(1)
                    }
                    if (abstractMethods.isNotEmpty() && stringGetters.size == abstractMethods.size) {
                        providerIfaceDesc = p
                        providerMethods = stringGetters
                        break
                    }
                }
                if (providerIfaceDesc.isEmpty()) {
                    failure("No path-provider interface (all ()String) among ctor params: $recordingCtorParams")
                    return
                }

                // for any enum param, resolve a default constant to pass
                val enums = HashMap<String, String>()
                for (p in recordingCtorParams) {
                    if (p == providerIfaceDesc || !p.startsWith("L")) continue
                    val pf = fileFor(p) ?: continue
                    val pl = smaliUtils.getSmaliFileContent(pf.absolutePath)
                    if (pl.isEmpty() || !pl.first().contains(" enum ")) continue
                    val c = pl.firstNotNullOfOrNull {
                        Regex("""^\.field\s+public\s+static\s+final\s+enum\s+(\w+):${Regex.escape(p)}$""").find(it)?.groupValues?.get(1)
                    }
                    if (c != null) enums[p] = c
                }
                enumDefaults = enums
                Log.info("Duration=$durationField list=$listField provider=$providerIfaceDesc$providerMethods enums=$enumDefaults")
                success("Recording ctor $recordingCtorParams; provider $providerIfaceDesc $providerMethods")
            }
        },

        @PInfos.TaskInfo("Generate VoiceGlue smali")
        object : InstafelTask() {
            override fun execute() {
                val iflFolder = Env.Project.iflSourcesFolder
                if (iflFolder.isEmpty()) {
                    failure("Instafel sources are not copied yet. Apply the 'instafel' patch group first.")
                    return
                }
                val voiceDir = File(
                    Utils.mergePaths(Env.PROJECT_DIR, "sources", iflFolder, "venista", "app", "voice")
                )
                if (!File(voiceDir, "VoiceBridge.smali").exists()) {
                    failure(
                        "VoiceBridge.smali is missing from the copied Instafel sources. " +
                            "Rebuild ifl_sources.zip from the app module that contains venista.app.voice."
                    )
                    return
                }

                val template = SendAudioAsVoice::class.java
                    .getResourceAsStream("/patch_exts/VoiceGlue.smali.tpl")
                    ?.bufferedReader()?.use { it.readText() }
                    ?: run { failure("VoiceGlue template resource is missing."); return }

                val ifaceMethods = providerMethods.joinToString("\n") { name ->
                    ".method public $name()Ljava/lang/String;\n" +
                        "    .locals 1\n" +
                        "    iget-object v0, p0, Lvenista/app/voice/VoiceGlue;->path:Ljava/lang/String;\n" +
                        "    return-object v0\n" +
                        ".end method\n"
                }

                // Build the recording object according to the discovered constructor shape:
                // the glue goes at the provider-interface position, a default constant at any enum
                // position, Integer.valueOf(0) at an Integer position, and null elsewhere.
                val n = recordingCtorParams.size
                val build = StringBuilder()
                recordingCtorParams.forEachIndexed { idx, p ->
                    val r = "v" + (4 + idx)
                    when {
                        p == providerIfaceDesc -> {
                            build.append("    new-instance $r, Lvenista/app/voice/VoiceGlue;\n")
                            build.append("    invoke-direct {$r, p1}, Lvenista/app/voice/VoiceGlue;-><init>(Ljava/lang/String;)V\n")
                        }
                        enumDefaults.containsKey(p) ->
                            build.append("    sget-object $r, $p->${enumDefaults[p]}:$p\n")
                        p == "Ljava/lang/Integer;" -> {
                            build.append("    const/4 $r, 0x0\n")
                            build.append("    invoke-static {$r}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;\n")
                            build.append("    move-result-object $r\n")
                        }
                        else -> build.append("    const/4 $r, 0x0\n") // null object / zero primitive
                    }
                }
                build.append("    new-instance v3, $recordingDesc\n")
                build.append("    invoke-direct/range {v3 .. v${3 + n}}, $recordingDesc-><init>(${recordingCtorParams.joinToString("")})V")
                val locals = maxOf(9, 4 + n)

                val glue = template
                    .replace("%IFACE_METHODS%", ifaceMethods)
                    .replace("%BUILD_REC%", build.toString())
                    .replace("%LOCALS%", locals.toString())
                    .replace("%IFACE%", providerIfaceDesc)
                    .replace("%CTRL%", controllerDesc)
                    .replace("%REC%", recordingDesc)
                    .replace("%DUR%", durationField)
                    .replace("%LIST%", listField)
                    .replace("%SEND%", sendMethodName)

                FileUtils.writeStringToFile(File(voiceDir, "VoiceGlue.smali"), glue, Charsets.UTF_8)
                success("VoiceGlue.smali written to ${iflFolder}/venista/app/voice")
            }
        },

        @PInfos.TaskInfo("Register controller in its constructor")
        object : InstafelTask() {
            override fun execute() {
                val content = smaliUtils.getSmaliFileContent(controllerFile.absolutePath).toMutableList()

                if (content.any { it.contains("Lvenista/app/voice/VoiceGlue;->onController") }) {
                    success("Already patched, skipping.")
                    return
                }

                val ctors = content.indices.filter {
                    content[it].startsWith(".method") && content[it].contains(" constructor <init>(")
                }
                if (ctors.size != 1) {
                    failure("Expected exactly one constructor in controller, found ${ctors.size}.")
                    return
                }
                val start = ctors.first()
                val end = (start + 1 until content.size).firstOrNull { content[it].trim() == ".end method" }
                    ?: run { failure("Constructor has no end."); return }

                val superInit = (start..end).firstOrNull {
                    content[it].trim() == "invoke-direct {p0}, Ljava/lang/Object;-><init>()V"
                }
                if (superInit == null) {
                    failure("Super constructor call not found in controller constructor.")
                    return
                }

                content.add(
                    superInit + 1,
                    "\n    invoke-static {p0}, Lvenista/app/voice/VoiceGlue;->onController(Ljava/lang/Object;)V\n"
                )
                smaliUtils.writeContentIntoFile(controllerFile.absolutePath, content)
                success("Controller registration injected.")
            }
        },

        @PInfos.TaskInfo("Add long-press shortcut on the chat gallery button")
        object : InstafelTask() {
            private val hookCall =
                "invoke-static {%s}, Lvenista/app/voice/VoiceBridge;->attachLongPress(Landroid/view/View;)V"

            override fun execute() {
                // Optional convenience: the Instafel menu entry works without it, so every
                // problem here is reported as a warning instead of failing the whole patch.
                val publicXml = File(Utils.mergePaths(Env.PROJECT_DIR, "sources", "res", "values", "public.xml"))
                // Attribute order and quoting differ between decoders, so match per line, not per tag.
                val galleryId = if (publicXml.exists()) {
                    publicXml.useLines { lines ->
                        lines.firstOrNull { it.contains("row_thread_composer_button_gallery") && it.contains("\"id\"") }
                            ?.let { Regex("""\sid=["'](0x[0-9a-fA-F]+)["']""").find(it)?.groupValues?.get(1)?.lowercase() }
                    }
                } else null
                if (galleryId == null) {
                    Log.warning("Gallery button id not found in ${publicXml.absolutePath} (exists=${publicXml.exists()}, size=${if (publicXml.exists()) publicXml.length() else -1}), long-press shortcut skipped.")
                    success("Skipped (id not found).")
                    return
                }

                val search = runBlocking {
                    SearchUtils.getFileContainsAllCords(smaliUtils, listOf(listOf("const", galleryId)))
                }
                val candidates = when (search) {
                    is FileSearchResult.Success -> listOf(search.file)
                    is FileSearchResult.NotFound -> search.matchedFiles
                }

                val constRegex = Regex("""^\s*const(?:/\d+)?\s+(\w+),\s+${Regex.escape(galleryId)}\s*$""", RegexOption.IGNORE_CASE)
                val moveRegex = Regex("""^\s*move-result-object\s+(v\d+)\s*$""")
                var injected = 0

                for (file in candidates) {
                    val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                    if (content.any { it.contains("VoiceBridge;->attachLongPress") }) {
                        injected++
                        continue
                    }
                    var changed = false
                    var i = 0
                    while (i < content.size) {
                        if (!constRegex.matches(content[i])) { i++; continue }
                        val window = (i + 1 until minOf(i + 10, content.size)).filter { content[it].isNotBlank() }
                        val find = window.firstOrNull {
                            content[it].contains("Landroid/view/View;->findViewById(I)Landroid/view/View;")
                        }
                        val move = find?.let { f -> window.firstOrNull { it > f && moveRegex.matches(content[it]) } }
                        val reg = move?.let { moveRegex.find(content[it])!!.groupValues[1] }
                        // Only the real gallery ImageView is cast to ColorFilterAlphaImageView; that cast
                        // is what tells it apart from other lookups of the same id.
                        val cast = if (reg != null) window.firstOrNull {
                            it > move!! && content[it].trim().startsWith("check-cast $reg, Lcom/instagram/common/ui/colorfilter/ColorFilterAlphaImageView;")
                        } else null
                        val regNumber = reg?.drop(1)?.toIntOrNull()
                        if (cast != null && regNumber != null && regNumber <= 15) {
                            content.add(cast + 1, "\n    " + hookCall.format(reg) + "\n")
                            changed = true
                            i = cast + 3
                        } else {
                            i++
                        }
                    }
                    if (changed) {
                        smaliUtils.writeContentIntoFile(file.absolutePath, content)
                        injected++
                        Log.info("Long-press hook added in ${file.name}")
                    }
                }

                if (injected == 0) {
                    Log.warning("Gallery button lookup not recognised, long-press shortcut skipped.")
                    success("Skipped (pattern not found).")
                } else {
                    success("Long-press shortcut added in $injected class(es).")
                }
            }
        }
    )
}
