/*
 * Local verified badge for Instafel forks.
 *
 * Instagram keeps each account in one user object (found by its toMap strings) whose
 * "is_verified" field every screen reads. Right before every read of that field this patch calls
 * venista.app.features.LocalBadge.forObject(user), which sets it to true for your own account
 * when the switch is on. Your own ID comes from the logged-in-user ("LocalUser") parser, where
 * the patch calls LocalBadge.self(id). Only this phone sees the badge.
 */
package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import java.io.File

@PInfos.PatchInfo(
    name = "Local Badge",
    shortname = "local_badge",
    desc = "Switch to show the verified badge on your own account, only on this phone",
    isSingle = true
)
class LocalBadgeHook : InstafelPatch() {
    private var userClass = ""
    private var idField = ""
    private var verifiedField = ""
    private var usernameField = ""
    private var blueField = ""
    private var userFile: File? = null

    private fun classOf(content: List<String>): String =
        content.firstOrNull { it.startsWith(".class") }?.trim()?.split(" ")?.last() ?: ""

    /** Field read next to `const-string vN, "<key>"` (toMap / serializer style), within 4 lines. */
    private fun fieldNear(content: List<String>, key: String, cls: String, type: String): String? {
        val read = Regex("""^\s*iget-object\s+[vp]\d+,\s*[vp]\d+,\s*${Regex.escape(cls)}->(\w+):${Regex.escape(type)}\s*$""")
        for (i in content.indices) {
            if (!content[i].trim().matches(Regex("""const-string(?:/jumbo)?\s+[vp]\d+,\s*"${Regex.escape(key)}""""))) continue
            for (j in maxOf(0, i - 4)..minOf(content.size - 1, i + 4)) {
                val m = read.matchEntire(content[j]) ?: continue
                return m.groupValues[1]
            }
        }
        return null
    }

    private fun allSmali(): List<File> = smaliUtils.getSmaliFilesByName("/")

    /** Same as LocalBadge.hash on the phone: SHA-256 of a salt and the lowercase username, cut to 24 hex. */
    private fun badgeHash(username: String): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(("ifl-badge\u0000" + username.lowercase()).toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }.substring(0, 24)
    }

    /**
     * Instagram hides the "username" string behind a getter (jadx: 0BV5.A00()). A field list
     * elsewhere reads "id", <getter>, "full_name" in a row; the user object's serializer calls
     * that same getter right next to its username field.
     */
    private fun findUsernameField(): String {
        val getter = Regex("""invoke-static\s+\{\},\s*(L[^;]+;->\w+\(\)Ljava/lang/String;)""")
        var call: String? = null
        for (file in allSmali()) {
            val text = file.readText()
            if (!text.contains("\"full_name\"") || !text.contains("\"profile_pic_url\"")) continue
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            for (k in 0 until lines.size - 6) {
                if (!lines[k].matches(Regex("""const-string(?:/jumbo)?\s+[vp]\d+,\s*"id""""))) continue
                val window = lines.subList(k + 1, minOf(lines.size, k + 8))
                val g = window.firstNotNullOfOrNull { getter.find(it)?.groupValues?.get(1) } ?: continue
                if (window.any { it.contains("\"full_name\"") }) { call = g; break }
            }
            if (call != null) break
        }
        if (call == null) { Log.info("username getter not found"); return "" }
        val content = (userFile ?: return "").readText().lines()
        val read = Regex("""iget-object\s+[vp]\d+,\s*[vp]\d+,\s*${Regex.escape(userClass)}->(\w+):Ljava/lang/String;""")
        for (k in content.indices) {
            if (!content[k].contains(call)) continue
            for (q in maxOf(0, k - 4)..minOf(content.size - 1, k + 4)) {
                val m = read.find(content[q]) ?: continue
                Log.info("username getter $call -> field ${m.groupValues[1]}")
                return m.groupValues[1]
            }
        }
        // the user object itself asks the same string class for "username" as a slice:
        // A01(31, 8, 24) (jadx: C02il.A09(0BV5.A01(31, 8, 24), user.A7S, map))
        val owner = call.substringBefore("->")
        for (k in content.indices) {
            if (!content[k].contains("$owner->") || !content[k].contains("(III)Ljava/lang/String;")) continue
            val before = content.subList(maxOf(0, k - 10), k).joinToString(" ")
            if (!Regex("""\b0x1f\b""").containsMatchIn(before) || !Regex("""\b0x18\b""").containsMatchIn(before)
                || !Regex("""\b0x8\b""").containsMatchIn(before)) continue
            for (q in maxOf(0, k - 10)..minOf(content.size - 1, k + 6)) {
                val m = read.find(content[q]) ?: continue
                Log.info("username slice (31, 8, 24) -> field ${m.groupValues[1]}")
                return m.groupValues[1]
            }
        }
        Log.info("username getter $call not used next to a field of $userClass")
        return ""
    }

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Find the user object and its id / is_verified fields")
        object : InstafelTask() {
            override fun execute() {
                for (file in allSmali()) {
                    val text = file.readText()
                    if (!text.contains("\"is_verified_search_boosted\"") || !text.contains("\"is_user_eligible_for_threads_edit_profile_ep\"")) continue
                    val content = text.lines()
                    val cls = classOf(content)
                    val v = fieldNear(content, "is_verified", cls, "Ljava/lang/Boolean;")
                    val id = fieldNear(content, "id", cls, "Ljava/lang/String;")
                    if (v != null && id != null) {
                        userClass = cls; verifiedField = v; idField = id; userFile = file
                        usernameField = fieldNear(content, "username", cls, "Ljava/lang/String;") ?: ""
                        blueField = fieldNear(content, "show_blue_badge_on_main_profile", cls, "Ljava/lang/Boolean;") ?: ""
                        Log.info("User object $cls: id=$id is_verified=$v username=$usernameField blue=$blueField")
                        break
                    }
                }
                if (usernameField.isEmpty() && userClass.isNotEmpty()) usernameField = findUsernameField()
                if (userClass.isEmpty()) failure("User object not found.") else success("User object $userClass, username field '$usernameField'")
            }
        },
        @PInfos.TaskInfo("Write the field names into LocalBadge")
        object : InstafelTask() {
            override fun execute() {
                val f = smaliUtils.getSmaliFilesByName("venista/app/features/LocalBadge.smali").firstOrNull()
                    ?: run { failure("LocalBadge.smali not found (run after the instafel patch)."); return }
                // verified_users.txt in the repository: one username per line
                val listFile = System.getenv("IFL_VERIFIED_USERS")?.let { File(it) }
                val users = if (listFile != null && listFile.isFile)
                    listFile.readLines().map { it.trim().removePrefix("@").lowercase() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") && it.matches(Regex("[a-z0-9._]{1,30}")) }
                else emptyList()
                val text = f.readText()
                    .replace("__IFL_BADGE_ID_FIELD__", idField)
                    .replace("__IFL_BADGE_VERIFIED_FIELD__", verifiedField)
                    .replace("__IFL_BADGE_USERNAME_FIELD__", usernameField)
                    .replace("__IFL_BADGE_BLUE_FIELD__", blueField)
                    // only salted hashes go into the app, never the usernames themselves
                    .replace("__IFL_BADGE_USERS__", users.joinToString(",") { badgeHash(it) })
                    .replace("__IFL_BADGE_USER_CLASS__", userClass.removePrefix("L").removeSuffix(";").replace('/', '.'))
                f.writeText(text)
                success("LocalBadge knows $idField / $verifiedField / $usernameField / $blueField, ${users.size} listed username(s)")
            }
        },
        @PInfos.TaskInfo("Call LocalBadge before every is_verified read")
        object : InstafelTask() {
            override fun execute() {
                val target = "$userClass->$verifiedField:Ljava/lang/Boolean;"
                val blue = if (blueField.isEmpty()) target else "$userClass->$blueField:Ljava/lang/Boolean;"
                val read = Regex("""^(\s*)iget-object\s+([vp]\d+),\s*([vp]\d+),\s*(?:${Regex.escape(target)}|${Regex.escape(blue)})\s*$""")
                var hooked = 0
                for (file in allSmali()) {
                    if (file.path.contains("/venista/")) continue
                    val text = file.readText()
                    if (!text.contains(target) && !text.contains(blue)) continue
                    val content = text.lines().toMutableList()
                    var i = 0
                    var changed = false
                    while (i < content.size) {
                        val m = read.matchEntire(content[i])
                        if (m != null) {
                            if (i > 0 && content[i - 1].contains("LocalBadge;->forObject")) { i++; continue }
                            val obj = m.groupValues[3]
                            content.add(i, "${m.groupValues[1]}invoke-static/range {$obj .. $obj}, Lvenista/app/features/LocalBadge;->forObject(Ljava/lang/Object;)V\n")
                            i += 2
                            hooked++
                            changed = true
                            continue
                        }
                        i++
                    }
                    if (changed) smaliUtils.writeContentIntoFile(file.absolutePath, content)
                }
                if (hooked == 0) failure("No is_verified read found.") else success("Hooked $hooked is_verified reads")
            }
        },
        @PInfos.TaskInfo("GraphQL user trees: is_verified getters ask LocalBadge")
        object : InstafelTask() {
            // 1565553213 = "is_verified".hashCode()
            private val hashConst = Regex("""^\s*const\s+([vp]\d+),\s*0x5d50723d\s*$""")
            override fun execute() {
                var hooked = 0
                for (file in allSmali()) {
                    if (file.path.contains("/venista/")) continue
                    val text = file.readText()
                    if (!text.contains("0x5d50723d") || !text.contains("getOptionalBooleanValueByHashCode")) continue
                    val content = text.lines().toMutableList()
                    var changed = false
                    var i = 0
                    while (i < content.size) {
                        val head = content[i].trim()
                        if (head.startsWith(".method") && head.endsWith(")Ljava/lang/Boolean;") && !head.contains(" static ")) {
                            val end = (i until content.size).firstOrNull { content[it].trim() == ".end method" } ?: break
                            val body = content.subList(i, end)
                            val isGetter = body.any { hashConst.matches(it) } &&
                                body.any { it.contains("->getOptionalBooleanValueByHashCode(I)Ljava/lang/Boolean;") } &&
                                body.count { it.trim().startsWith("invoke-") } <= 2
                            val locals = body.firstOrNull { it.trim().startsWith(".locals") }?.trim()?.split(" ")?.last()?.toIntOrNull()
                            if (isGetter && locals != null && locals <= 14) {
                                var j = end - 1
                                while (j > i) {
                                    val m = Regex("""^(\s*)return-object\s+([vp]\d+)\s*$""").matchEntire(content[j])
                                    if (m != null) {
                                        if (j > 0 && content[j - 1].contains("LocalBadge;->pando")) { j--; continue }
                                        val (indent, r) = m.destructured
                                        content.add(j, "${indent}invoke-static {p0, $r}, Lvenista/app/features/LocalBadge;->pando(Ljava/lang/Object;Ljava/lang/Boolean;)Ljava/lang/Boolean;\n\n${indent}move-result-object $r\n")
                                        hooked++
                                        changed = true
                                    }
                                    j--
                                }
                                i = (i until content.size).first { content[it].trim() == ".end method" } + 1
                                continue
                            }
                        }
                        i++
                    }
                    if (changed) smaliUtils.writeContentIntoFile(file.absolutePath, content)
                }
                Log.info("GraphQL is_verified getters hooked: $hooked")
                success("Hooked $hooked GraphQL is_verified getters")
            }
        },
        @PInfos.TaskInfo("Every GraphQL tree's boolean lookup asks LocalBadge about is_verified")
        object : InstafelTask() {
            override fun execute() {
                var hooked = 0
                for (name in listOf("com/facebook/pando/TreeJNI.smali", "com/instagram/pando/livetree/LiveTreeJNI.smali")) {
                    val file = smaliUtils.getSmaliFilesByName(name).firstOrNull() ?: continue
                    val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                    // every boolean-by-key lookup: boxed (optional) and primitive
                    val starts = content.indices.filter {
                        val t = content[it].trim()
                        t.startsWith(".method") && !t.contains(" static ") && !t.contains(" native ")
                            && Regex("""Boolean\w*ByHashCode\(I\)(Ljava/lang/Boolean;|Z)$""").containsMatchIn(t)
                    }
                    var n = 0
                    for (start in starts.reversed()) {
                        val boxed = content[start].trim().endsWith("Ljava/lang/Boolean;")
                        val end = (start until content.size).first { content[it].trim() == ".end method" }
                        val localsAt = (start + 1 until end).firstOrNull { content[it].trim().startsWith(".locals") } ?: continue
                        val locals = content[localsAt].trim().split(" ").last().toInt()
                        if (locals + 2 > 15) { Log.info("$name: too many registers, skipped"); continue }
                        var j = end - 1
                        while (j > start) {
                            if (boxed) {
                                val m = Regex("""^(\s*)return-object\s+(v\d+)\s*$""").matchEntire(content[j])
                                if (m != null) {
                                    if (j > 0 && content[j - 1].contains("LocalBadge;->tree(")) { j--; continue }
                                    val (indent, r) = m.destructured
                                    content.add(j, "${indent}invoke-static {p0, p1, $r}, Lvenista/app/features/LocalBadge;->tree(Ljava/lang/Object;ILjava/lang/Boolean;)Ljava/lang/Boolean;\n\n${indent}move-result-object $r\n")
                                    n++
                                }
                            } else {
                                val m = Regex("""^(\s*)return\s+(v\d+)\s*$""").matchEntire(content[j])
                                if (m != null) {
                                    if (j > 0 && content[j - 1].contains("LocalBadge;->treeZ")) { j--; continue }
                                    val (indent, r) = m.destructured
                                    content.add(j, "${indent}invoke-static {p0, p1, $r}, Lvenista/app/features/LocalBadge;->treeZ(Ljava/lang/Object;IZ)Z\n\n${indent}move-result $r\n")
                                    n++
                                }
                            }
                            j--
                        }
                    }
                    if (n > 0) {
                        smaliUtils.writeContentIntoFile(file.absolutePath, content)
                        hooked++
                        Log.info("$name: $n return(s) hooked in ${starts.size} lookup(s)")
                    }
                }
                if (hooked == 0) failure("GraphQL tree classes not found.") else success("Hooked $hooked GraphQL tree class(es) (all boolean lookups)")
            }
        },
        @PInfos.TaskInfo("Learn your own account ID from the logged-in-user parser")
        object : InstafelTask() {
            override fun execute() {
                for (file in allSmali()) {
                    val text = file.readText()
                    if (!text.contains("\"LocalUser\"") || !text.contains("\"is_verified\"")) continue
                    val content = text.lines().toMutableList()
                    // the LocalUser class: the one built with new-instance in this parser and serialised with "id"
                    val classes = content.mapNotNull { Regex("""new-instance\s+[vp]\d+,\s*(L[^;]+;)""").find(it)?.groupValues?.get(1) }.distinct()
                    for (cls in classes) {
                        val idf = fieldNear(content, "id", cls, "Ljava/lang/String;") ?: continue
                        val put = Regex("""^(\s*)iput-object\s+([vp]\d+),\s*[vp]\d+,\s*${Regex.escape("$cls->$idf:Ljava/lang/String;")}\s*$""")
                        var n = 0
                        var i = 0
                        while (i < content.size) {
                            val m = put.matchEntire(content[i])
                            if (m != null) {
                                if (i + 1 < content.size && content[i + 1].contains("LocalBadge;->self")) { i += 2; continue }
                                val r = m.groupValues[2]
                                content.add(i + 1, "${m.groupValues[1]}invoke-static/range {$r .. $r}, Lvenista/app/features/LocalBadge;->self(Ljava/lang/String;)V\n")
                                n++
                                i += 2
                                continue
                            }
                            i++
                        }
                        if (n > 0) {
                            smaliUtils.writeContentIntoFile(file.absolutePath, content)
                            success("Own ID taken from $cls->$idf ($n places)")
                            return
                        }
                    }
                }
                failure("LocalUser parser not found.")
            }
        },
    )
}
