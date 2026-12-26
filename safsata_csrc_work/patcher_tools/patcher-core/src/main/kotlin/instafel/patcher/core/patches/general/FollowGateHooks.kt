/*
 * Passive identity & Pando observation hooks required by FollowGate.
 *
 * Kept strictly independent from the optional `local_badge` patch so FollowGate can always
 * identify the currently logged-in account ID (selfId) and passively observe Instagram's live
 * Pando user trees (friendship_status.following) without forcing the local verified badge on users,
 * without adding HTTP requests, and without reading cookies or session tokens.
 */
package instafel.patcher.core.patches.general

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos
import java.io.File

@PInfos.PatchInfo(
    name = "FollowGate Hooks",
    shortname = "follow_gate_hooks",
    desc = "Passively provides logged-in account ID and Pando tree observation for FollowGate",
    isSingle = false
)
class FollowGateHooks : InstafelPatch() {

    private var sessionUserIdField = ""

    private fun allSmali(): List<File> = smaliUtils.getSmaliFilesByName("/")

    private fun fieldNear(content: List<String>, key: String, cls: String, type: String): String? {
        val read = Regex("""^\s*iget-object\s+[vp]\d+,\s*[vp]\d+,\s*${Regex.escape(cls)}->(\w+):${Regex.escape(type)}\s*$""")
        for (i in content.indices) {
            if (!content[i].trim().matches(Regex("""const-string(?:/jumbo)?\s+[vp]\d+,\s*"${Regex.escape(key)}"$"""))) continue
            for (j in maxOf(0, i - 4)..minOf(content.size - 1, i + 4)) {
                val m = read.matchEntire(content[j]) ?: continue
                return m.groupValues[1]
            }
        }
        return null
    }

    private fun resolveUserSessionIdField(content: List<String>, cls: String): String? {
        // 1. Prefer the explicit `userId:Ljava/lang/String;` field if present.
        val explicitField = Regex("""^\s*\.field\s+.*?\b(userId):Ljava/lang/String;\s*$""")
        for (line in content) {
            val m = explicitField.matchEntire(line)
            if (m != null) return m.groupValues[1]
        }

        // 2. Fallback: inspect `getUserId()Ljava/lang/String;` for the backing String field.
        val iget = Regex("""^\s*iget-object\s+[vp]\d+,\s*p0,\s*${Regex.escape(cls)}->(\w+):Ljava/lang/String;\s*$""")
        var inGetUserId = false
        for (line in content) {
            val t = line.trim()
            if (t.startsWith(".method") && t.contains(" getUserId()Ljava/lang/String;") && !t.contains(" static ")) {
                inGetUserId = true
                continue
            }
            if (t == ".end method") {
                inGetUserId = false
                continue
            }
            if (inGetUserId) {
                val m = iget.matchEntire(line)
                if (m != null) return m.groupValues[1]
            }
        }
        return null
    }

    override fun initializeTasks() = mutableListOf<InstafelTask>(
        @PInfos.TaskInfo("Hook UserSession userId for immediate selfId tracking")
        object : InstafelTask() {
            override fun execute() {
                val cls = "Lcom/instagram/common/session/UserSession;"
                val file = smaliUtils.getSmaliFilesByName("/com/instagram/common/session/UserSession.smali").firstOrNull()
                    ?: run {
                        Log.info("FollowGateHooks: UserSession.smali not found; relying on LocalUser parser fallback.")
                        success("UserSession.smali not found (fallback active)")
                        return
                    }

                val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
                val fieldName = resolveUserSessionIdField(content, cls)
                if (fieldName.isNullOrEmpty()) {
                    Log.info("FollowGateHooks: UserSession userId field not resolved; relying on LocalUser parser fallback.")
                    success("UserSession userId field not resolved (fallback active)")
                    return
                }
                sessionUserIdField = fieldName

                val putRe = Regex("""^(\s*)iput-object\s+([vp]\d+),\s*[vp]\d+,\s*${Regex.escape("$cls->$fieldName:Ljava/lang/String;")}\s*$""")
                val retRe = Regex("""^(\s*)return-object\s+([vp]\d+)\s*$""")
                var hookedPuts = 0
                var hookedGets = 0
                var changed = false

                var i = 0
                while (i < content.size) {
                    val m = putRe.matchEntire(content[i])
                    if (m != null) {
                        if (i + 1 < content.size && content[i + 1].contains("LocalBadge;->self")) {
                            i += 2
                            continue
                        }
                        val indent = m.groupValues[1]
                        val reg = m.groupValues[2]
                        content.add(i + 1, "${indent}invoke-static/range {$reg .. $reg}, Lvenista/app/features/LocalBadge;->self(Ljava/lang/String;)V")
                        hookedPuts++
                        changed = true
                        i += 2
                        continue
                    }
                    i++
                }

                // Also report selfId whenever getUserId() returns, ensuring existing cached sessions populate selfId.
                var inGetUserId = false
                i = 0
                while (i < content.size) {
                    val t = content[i].trim()
                    if (t.startsWith(".method") && t.contains(" getUserId()Ljava/lang/String;") && !t.contains(" static ")) {
                        inGetUserId = true
                        i++
                        continue
                    }
                    if (t == ".end method") {
                        inGetUserId = false
                        i++
                        continue
                    }
                    if (inGetUserId) {
                        val m = retRe.matchEntire(content[i])
                        if (m != null) {
                            if (i > 0 && content[i - 1].contains("LocalBadge;->self")) {
                                i++
                                continue
                            }
                            val indent = m.groupValues[1]
                            val reg = m.groupValues[2]
                            content.add(i, "${indent}invoke-static/range {$reg .. $reg}, Lvenista/app/features/LocalBadge;->self(Ljava/lang/String;)V")
                            hookedGets++
                            changed = true
                            i += 2
                            continue
                        }
                    }
                    i++
                }

                if (changed) {
                    smaliUtils.writeContentIntoFile(file.absolutePath, content)
                }
                Log.info("FollowGateHooks: UserSession->$fieldName hooked (puts=$hookedPuts, gets=$hookedGets)")
                success("Hooked UserSession->$fieldName (puts=$hookedPuts, gets=$hookedGets)")
            }
        },
        @PInfos.TaskInfo("Write resolved UserSession field name into LocalBadge")
        object : InstafelTask() {
            override fun execute() {
                val f = smaliUtils.getSmaliFilesByName("venista/app/features/LocalBadge.smali").firstOrNull()
                    ?: run {
                        Log.info("FollowGateHooks: LocalBadge.smali not found.")
                        failure("LocalBadge.smali not found (run after copy_instafel_src).")
                        return
                    }
                if (sessionUserIdField.isEmpty()) {
                    success("No UserSession field override needed")
                    return
                }
                val text = f.readText()
                if (text.contains("__IFL_SESSION_USER_ID_FIELD__")) {
                    f.writeText(text.replace("__IFL_SESSION_USER_ID_FIELD__", sessionUserIdField))
                    success("LocalBadge knows UserSession->$sessionUserIdField")
                } else {
                    success("LocalBadge session field already set")
                }
            }
        },
        @PInfos.TaskInfo("Ensure LocalUser parser reports selfId (idempotent fallback)")
        object : InstafelTask() {
            override fun execute() {
                for (file in allSmali()) {
                    if (file.path.contains("/venista/")) continue
                    val text = file.readText()
                    if (!text.contains("\"LocalUser\"") || !text.contains("\"is_verified\"")) continue
                    val content = text.lines().toMutableList()
                    val classes = content.mapNotNull { Regex("""new-instance\s+[vp]\d+,\s*(L[^;]+;)""").find(it)?.groupValues?.get(1) }.distinct()
                    for (cls in classes) {
                        val idf = fieldNear(content, "id", cls, "Ljava/lang/String;") ?: continue
                        val put = Regex("""^(\s*)iput-object\s+([vp]\d+),\s*[vp]\d+,\s*${Regex.escape("$cls->$idf:Ljava/lang/String;")}\s*$""")
                        var n = 0
                        var already = 0
                        var i = 0
                        while (i < content.size) {
                            val m = put.matchEntire(content[i])
                            if (m != null) {
                                if (i + 1 < content.size && content[i + 1].contains("LocalBadge;->self")) {
                                    already++
                                    i += 2
                                    continue
                                }
                                val r = m.groupValues[2]
                                content.add(i + 1, "${m.groupValues[1]}invoke-static/range {$r .. $r}, Lvenista/app/features/LocalBadge;->self(Ljava/lang/String;)V")
                                n++
                                i += 2
                                continue
                            }
                            i++
                        }
                        if (n > 0) {
                            smaliUtils.writeContentIntoFile(file.absolutePath, content)
                            success("LocalUser fallback hooked $cls->$idf ($n places)")
                            return
                        }
                        if (already > 0) {
                            success("LocalUser fallback already hooked ($already places)")
                            return
                        }
                    }
                }
                Log.info("FollowGateHooks: LocalUser parser not found (UserSession hook remains primary).")
                success("LocalUser parser not found (skipped)")
            }
        },
        @PInfos.TaskInfo("Ensure GraphQL Pando trees notify FollowGate passively (idempotent)")
        object : InstafelTask() {
            override fun execute() {
                var hooked = 0
                var alreadyCount = 0
                for (name in listOf("com/facebook/pando/TreeJNI.smali", "com/instagram/pando/livetree/LiveTreeJNI.smali")) {
                    val file = smaliUtils.getSmaliFilesByName(name).firstOrNull() ?: continue
                    val content = smaliUtils.getSmaliFileContent(file.absolutePath).toMutableList()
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
                        if (locals + 2 > 15) {
                            Log.info("FollowGateHooks: $name too many registers, skipped")
                            continue
                        }
                        var j = end - 1
                        while (j > start) {
                            if (boxed) {
                                val m = Regex("""^(\s*)return-object\s+(v\d+)\s*$""").matchEntire(content[j])
                                if (m != null) {
                                    if (j > 0 && content[j - 1].contains("LocalBadge;->tree(")) {
                                        alreadyCount++
                                        j--
                                        continue
                                    }
                                    val (indent, r) = m.destructured
                                    content.add(j, "${indent}invoke-static {p0, p1, $r}, Lvenista/app/features/LocalBadge;->tree(Ljava/lang/Object;ILjava/lang/Boolean;)Ljava/lang/Boolean;\n\n${indent}move-result-object $r\n")
                                    n++
                                }
                            } else {
                                val m = Regex("""^(\s*)return\s+(v\d+)\s*$""").matchEntire(content[j])
                                if (m != null) {
                                    if (j > 0 && content[j - 1].contains("LocalBadge;->treeZ")) {
                                        alreadyCount++
                                        j--
                                        continue
                                    }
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
                        Log.info("FollowGateHooks: $name hooked $n return(s) in ${starts.size} lookup(s)")
                    }
                }
                if (hooked == 0 && alreadyCount == 0) {
                    failure("GraphQL tree classes not found.")
                } else {
                    success("Pando passive hooks ready (newly hooked=$hooked class(es), existing=$alreadyCount)")
                }
            }
        }
    )
}
