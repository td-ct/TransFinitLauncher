package app.olauncher.helper

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import app.olauncher.data.HomeTile

/**
 * Builds the prompt for an external AI that reorganizes the home screen menu,
 * and parses the AI's answer back into home tiles.
 *
 * Format spec given to the AI:
 *   - one entry per line, "- Name (package)" for apps
 *   - a line ending with ":" starts a group; its entries are indented deeper
 *   - at most [homeAppsNum] entries on the first level
 */
object AiMenuHelper {

    fun buildPrompt(context: Context, homeAppsNum: Int, maxPerGroup: Int = 12): String {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .mapNotNull { ri ->
                val ai = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
                val label = ri.loadLabel(pm).toString()
                val pkg = ai.packageName
                val category = if (android.os.Build.VERSION.SDK_INT >= 26)
                    ai.category?.toString() ?: "-" else "-"
                val installer = runCatching { pm.getInstallerPackageName(pkg) ?: "" }.getOrDefault("")
                // Play Store is the common case - omit it to keep the prompt short
                "$label|$pkg|$category|${if (installer == "com.android.vending") "" else installer}"
            }
            .distinctBy { it.split("|")[1] }
            .sortedBy { it.split("|")[0].lowercase() }
        val appLines = apps.joinToString("\n") { entry ->
            val parts = entry.split("|")
            val inst = parts.getOrElse(3) { "" }
            "- ${parts[0]} (${parts[1]}) [${parts[2]}${if (inst.isNotBlank()) ", installer=$inst" else ""}]"
        }
        return buildString {
            appendLine("You reorganize the home screen menu of the Android launcher app TransFinitLauncher.")
            appendLine()
            appendLine("OUTPUT FORMAT (follow exactly):")
            appendLine("- One entry per line. An app entry: \"- AppName (package.name)\"")
            appendLine("- A group starts with a line \"- GroupName:\"; its apps are listed on the following lines, indented with two extra spaces.")
            appendLine("- Maximum $homeAppsNum entries on the first level (the home screen has exactly $homeAppsNum slots).")
            appendLine("- Maximum $maxPerGroup entries inside a group.")
            appendLine("- Output ONLY the menu lines, no explanations.")
            appendLine()
            appendLine("INSTALLED APPS (${apps.size} total) - format: name (package) [category, installer if not Play Store]:")
            appendLine(appLines)
            appendLine()
            appendLine("The user will append their own sorting criteria below. Apply them to the list above.")
        }
    }

    /** Parse the AI answer into top-level tiles. Unknown apps are skipped. */
    fun parseResult(context: Context, text: String, homeAppsNum: Int): List<HomeTile> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val byLabel = mutableMapOf<String, String>()
        val byPkg = mutableMapOf<String, String>()
        pm.queryIntentActivities(intent, 0).forEach { ri ->
            val ai = ri.activityInfo?.applicationInfo ?: return@forEach
            byLabel[ri.loadLabel(pm).toString().lowercase()] = ai.packageName
            byPkg[ai.packageName] = ri.loadLabel(pm).toString()
        }
        fun resolve(line: String): HomeTile.App? {
            val pkgMatch = Regex("\\(([a-zA-Z0-9_.]+)\\)").find(line)?.groupValues?.get(1)
            val label = Regex("\\([^)]*\\)").replace(line, "").removePrefix("-").trim().removeSuffix(":").trim()
            val pkg = pkgMatch?.takeIf { byPkg.containsKey(it) }
                ?: byLabel[label.lowercase()]
                ?: return null
            return HomeTile.App(label = byPkg[pkg] ?: pkg, packageName = pkg, activityClassName = "", user = "")
        }
        val result = mutableListOf<HomeTile>()
        var currentGroup: HomeTile.Group? = null
        for (raw in text.lines()) {
            val line = raw.trimEnd()
            if (line.isBlank() || line.startsWith("```")) continue
            val indent = line.takeWhile { it == ' ' }.length
            val body = line.trimStart().removePrefix("-").trim()
            if (body.isEmpty()) continue
            if (body.endsWith(":")) {
                if (indent == 0) {
                    currentGroup = HomeTile.Group(label = body.removeSuffix(":").trim(), children = emptyList())
                    result.add(currentGroup!!)
                }
                continue
            }
            val app = resolve(body) ?: continue
            if (indent > 0 && currentGroup != null) {
                currentGroup = currentGroup!!.copy(children = currentGroup!!.children + app)
                result[result.indexOfLast { it is HomeTile.Group }] = currentGroup!!
            } else {
                currentGroup = null
                result.add(app)
            }
            if (result.size >= homeAppsNum) break
        }
        return result.take(homeAppsNum)
    }
}
