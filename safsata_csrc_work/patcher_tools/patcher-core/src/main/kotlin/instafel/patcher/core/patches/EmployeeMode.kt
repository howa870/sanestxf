/*
 * Employee Mode patch for Instafel forks.
 *
 * Instagram keeps a local "is employee" flag that unlocks its internal menus and tools. Wherever
 * the app reads that flag with a default of false, the default now comes from a switch in the
 * Instafel menu (on unless switched off). Servers still decide what an account may do.
 */

package instafel.patcher.core.patches

import instafel.patcher.core.utils.Log
import instafel.patcher.core.utils.patch.InstafelPatch
import instafel.patcher.core.utils.patch.InstafelTask
import instafel.patcher.core.utils.patch.PInfos

@PInfos.PatchInfo(
    name = "Employee Mode",
    shortname = "employee_mode",
    desc = "Makes Instagram's local employee flag follow a switch in the Instafel menu",
    isSingle = true
)
class EmployeeMode : InstafelPatch() {

    private val keyLine = Regex("""^\s*const-string(?:/jumbo)?\s+[vp]\d+,\s*"(?:is_employee|IS_EMPLOYEE|IsEmployee)"\s*$""")
    private val zeroConst = Regex("""^\s*const/4\s+([vp]\d+),\s*0x0\s*$""")

    override fun initializeTasks() = mutableListOf<InstafelTask>(

        @PInfos.TaskInfo("Make the employee flag default follow the Instafel switch")
        object : InstafelTask() {
            override fun execute() {
                var changedSites = 0
                for (file in smaliUtils.getSmaliFilesByName("/")) {
                    val path = file.absolutePath
                    if (!path.endsWith(".smali") || path.contains("/venista/")) continue
                    val raw = file.readText()
                    if (!raw.contains("is_employee") && !raw.contains("IS_EMPLOYEE") && !raw.contains("IsEmployee")) continue
                    if (raw.contains("Features;->employee")) continue
                    val content = raw.lines().toMutableList()
                    var changed = false
                    for (i in content.indices) {
                        val keyMatch = keyLine.matchEntire(content[i]) ?: continue
                        val keyReg = Regex("""[vp]\d+""").find(content[i].substringAfter("const-string"))?.value ?: continue
                        // the call that receives the key: getBoolean(key, default) or a constructor (.., key, default, ..)
                        val callIdx = (i + 1 until minOf(i + 10, content.size)).firstOrNull {
                            val t = content[it].trim()
                            t.startsWith("invoke-") && t.contains("{") && Regex("""\b$keyReg\b""").containsMatchIn(t.substringAfter("{").substringBefore("}"))
                        } ?: continue
                        val regs = content[callIdx].substringAfter("{").substringBefore("}").split(",").map { it.trim() }
                        val keyPos = regs.indexOf(keyReg)
                        if (keyPos < 0 || keyPos + 1 >= regs.size) continue
                        val defReg = regs[keyPos + 1]
                        // the nearest "const/4 defReg, 0x0" before the call is the default value
                        val zeroIdx = (callIdx - 1 downTo maxOf(0, callIdx - 10)).firstOrNull {
                            val m = zeroConst.matchEntire(content[it])
                            m != null && m.groupValues[1] == defReg
                        } ?: continue
                        content[zeroIdx] = "    invoke-static {}, Lvenista/app/features/Features;->employee()Z\n\n    move-result $defReg"
                        changed = true
                        changedSites++
                    }
                    if (changed) {
                        smaliUtils.writeContentIntoFile(path, content)
                        Log.info("Employee flag default switched in ${file.name}")
                    }
                }
                if (changedSites == 0) { Log.warning("No employee flag reads matched, employee mode will do nothing."); success("Skipped (no employee flag reads matched)."); return }
                success("Changed $changedSites employee flag default(s).")
            }
        }
    )
}
