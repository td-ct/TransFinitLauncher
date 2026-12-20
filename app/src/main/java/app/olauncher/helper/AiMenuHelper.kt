package app.olauncher.helper

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import app.olauncher.data.Constants
import app.olauncher.data.HomeTile

/**
 * Builds the prompt for an external AI that reorganizes the home screen menu,
 * and parses the AI's answer back into home tiles.
 *
 * Format spec given to the AI:
 *   - one entry per line, "- Name (package)" for apps
 *   - a line ending with ":" starts a group; its entries are indented deeper
 *   - the first level uses the fixed visible slot count
 */
object AiMenuHelper {

    fun buildPrompt(context: Context, maxPerGroup: Int = 12, appFilter: (String) -> Boolean = { true }, includeMenu: Boolean = false, menuText: String = ""): String {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .mapNotNull { ri ->
                val ai = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
                val label = ri.loadLabel(pm).toString()
                val pkg = ai.packageName
                val category = if (android.os.Build.VERSION.SDK_INT >= 26)
                    ai.category?.toString() ?: "0" else "0"
                "$label|$pkg|$category"
            }
            .distinctBy { it.split("|")[1] }
            .sortedBy { it.split("|")[0].lowercase() }
            .filter { appFilter(it.split("|")[0]) }
        val appLines = apps.joinToString("\n") { entry ->
            val parts = entry.split("|")
            "- ${parts[0]} (${parts[1]}) #${parts[2]}"
        }
        return buildString {
            appendLine("You reorganize the home screen menu of the Android launcher app TransFinitLauncher.")
            appendLine()
            appendLine("OUTPUT FORMAT (follow exactly):")
            appendLine("- One entry per line. An app entry: \"- AppName (package.name)\"")
            appendLine("- A group starts with a line \"- GroupName:\"; its apps are listed on the following lines, indented with two extra spaces.")
            appendLine("- Maximum ${Constants.HOME_SLOT_COUNT} entries on the first level (the home screen has exactly ${Constants.HOME_SLOT_COUNT} visible slots).")
            appendLine("- Groups may nest (a group inside a group).")
            appendLine("- Reserve the LAST first-level slot for a group like \"weitere (x/y)\" containing all apps that did not fit elsewhere (this is the standard overview entry and can be overridden by the user's criteria).")
            appendLine("- When a group would exceed the visible slots, the app automatically shows a \"more (x/y)\" paging button - just put all apps into the group.")
            appendLine("- Maximum $maxPerGroup entries inside a group.")
            appendLine("- Output ONLY the menu lines, no explanations.")
            appendLine()
            appendLine("INSTALLED APPS (${apps.size} total) - format: - name (package) #categoryNumber (0 = uncategorized):")
            appendLine(appLines)
            appendLine()
            if (includeMenu) {
                appendLine()
                appendLine("CURRENT MENU STRUCTURE (keep it unless the user's criteria say otherwise):")
                appendLine(menuText)
                appendLine()
                appendLine("The list above contains ALL installed apps; apps already placed in the current menu must not be duplicated.")
            }
            appendLine("The user will append their own sorting criteria below. Apply them to the list above.")
        }
    }

    /** Parse the AI answer into top-level tiles. Supports nested groups via indentation. */
    fun parseResult(context: Context, text: String): List<HomeTile> {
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
            val pkg = pkgMatch?.takeIf { byPkg.containsKey(it) } ?: byLabel[label.lowercase()] ?: return null
            return HomeTile.App(label = byPkg[pkg] ?: pkg, packageName = pkg, activityClassName = "", user = "")
        }
        data class Node(val indent: Int, val isGroup: Boolean, val label: String, val children: MutableList<Any>)
        val root = Node(-1, true, "", mutableListOf())
        val stack = ArrayDeque<Node>().apply { addLast(root) }
        for (raw in text.lines()) {
            val line = raw.trimEnd()
            if (line.isBlank() || line.startsWith("```")) continue
            val indent = line.takeWhile { it == ' ' }.length
            val body = line.trimStart().removePrefix("-").trim()
            if (body.isEmpty()) continue
            while (stack.size > 1 && stack.last().indent >= indent) stack.removeLast()
            val parent = stack.last()
            if (body.endsWith(":")) {
                val g = Node(indent, true, body.removeSuffix(":").trim(), mutableListOf())
                parent.children.add(g)
                stack.addLast(g)
            } else {
                val app = resolve(body)
                if (app != null) parent.children.add(app)
            }
        }
        fun toTile(node: Node): HomeTile.Group =
            HomeTile.Group(label = node.label, children = node.children.map { c ->
                if (c is Node) toTile(c) else c as HomeTile
            })
        return root.children.map { c -> if (c is Node) toTile(c) else c as HomeTile }.take(Constants.HOME_SLOT_COUNT)
    }
    /** Serialize the current home menu as prompt lines (for the "extend existing menu" prompt). */
    fun currentMenuText(prefs: app.olauncher.data.Prefs): String {
        val sb = StringBuilder()
        fun walk(children: List<app.olauncher.data.HomeTile>, indent: Int) {
            for (t in children) {
                val pad = " ".repeat(indent)
                when (t) {
                    is app.olauncher.data.HomeTile.App -> sb.appendLine("$pad- ${t.label} (${t.packageName})")
                    is app.olauncher.data.HomeTile.Group -> {
                        sb.appendLine("$pad- ${t.label}:")
                        walk(t.children, indent + 2)
                    }
                    else -> {}
                }
            }
        }
        for (slot in 1..Constants.MAX_HOME_SLOTS) {
            val t = prefs.getSlotTile(slot)
            if (t is app.olauncher.data.HomeTile.Empty) continue
            when (t) {
                is app.olauncher.data.HomeTile.App -> sb.appendLine("- ${t.label} (${t.packageName})")
                is app.olauncher.data.HomeTile.Group -> {
                    sb.appendLine("- ${t.label}:")
                    walk(t.children, 2)
                }
                else -> {}
            }
        }
        return sb.toString().trim()
}
}
