package app.olauncher.data

import org.json.JSONArray
import org.json.JSONObject

sealed interface HomeTile {
    val label: String

    data class App(
        override val label: String,
        val packageName: String,
        val activityClassName: String,
        val user: String,
        val isShortcut: Boolean = false,
        val shortcutId: String = "",
    ) : HomeTile

    data class Group(
        override val label: String,
        val children: List<HomeTile> = emptyList(),
    ) : HomeTile

    data object Empty : HomeTile {
        override val label: String get() = ""
    }
}

fun HomeTile.Group.insertAt(index: Int, tile: HomeTile): HomeTile.Group =
    copy(children = children.toMutableList().apply { add(index.coerceIn(0, size), tile) })

fun HomeTile.Group.removeAt(index: Int): HomeTile.Group =
    copy(children = children.filterIndexed { i, _ -> i != index })

fun HomeTile.Group.replaceAt(index: Int, tile: HomeTile): HomeTile.Group {
    if (index !in children.indices) return this
    return copy(children = children.toMutableList().apply { set(index, tile) })
}

fun HomeTile.Group.move(from: Int, to: Int): HomeTile.Group {
    if (from !in children.indices || to !in children.indices || from == to) return this
    val moved = children.toMutableList()
    val tile = moved.removeAt(from)
    moved.add(to, tile)
    return copy(children = moved)
}

fun HomeTile.Group.removeTileAt(path: List<Int>): HomeTile.Group {
    if (path.isEmpty()) return this
    return updateGroupAt(path.dropLast(1)) { group -> group.removeAt(path.last()) }
}

fun HomeTile.Group.appendToGroup(path: List<Int>, tile: HomeTile): HomeTile.Group =
    updateGroupAt(path) { group -> group.insertAt(group.children.size, tile) }

fun HomeTile.Group.moveTileTo(
    from: List<Int>,
    to: List<Int>,
    maxChildren: Int = Int.MAX_VALUE,
): HomeTile.Group? {
    if (from.isEmpty()) return null
    if (to.size >= from.size && to.subList(0, from.size) == from) return null
    val tile = tileAt(from) ?: return null
    if (tile is HomeTile.Empty) return null
    val parent = from.dropLast(1)
    val destination = groupAt(to) ?: return null
    val freeAfterRemoval = if (to == parent) destination.children.size - 1 else destination.children.size
    if (freeAfterRemoval >= maxChildren) return null
    val removed = removeTileAt(from)
    val adjusted = adjustPathAfterRemoval(to, parent, from.last())
    val target = removed.groupAt(adjusted) ?: return null
    if (target.children.size >= maxChildren) return null
    return removed.appendToGroup(adjusted, tile)
}

fun HomeTile.Group.swapTiles(first: List<Int>, second: List<Int>): HomeTile.Group? {
    if (first.isEmpty() || second.isEmpty() || first == second) return null
    if (isPathPrefix(first, second) || isPathPrefix(second, first)) return null
    val firstTile = tileAt(first) ?: return null
    val secondTile = tileAt(second) ?: return null
    return updateTileAt(first) { secondTile }.updateTileAt(second) { firstTile }
}

private fun isPathPrefix(prefix: List<Int>, path: List<Int>): Boolean =
    prefix.size < path.size && path.subList(0, prefix.size) == prefix

private fun adjustPathAfterRemoval(to: List<Int>, parent: List<Int>, removedIndex: Int): List<Int> {
    if (to.size <= parent.size) return to
    if (to.subList(0, parent.size) != parent) return to
    if (to[parent.size] <= removedIndex) return to
    return to.toMutableList().apply { set(parent.size, this[parent.size] - 1) }
}

fun HomeTile.Group.groupDestinations(
    prefix: List<Int> = emptyList(),
    labelPrefix: String = "",
): List<Pair<List<Int>, String>> {
    val destinations = mutableListOf<Pair<List<Int>, String>>()
    children.forEachIndexed { index, tile ->
        if (tile !is HomeTile.Group) return@forEachIndexed
        val path = prefix + index
        val label = if (labelPrefix.isEmpty()) tile.label else "$labelPrefix \u203a ${tile.label}"
        destinations.add(path to label)
        destinations.addAll(tile.groupDestinations(path, label))
    }
    return destinations
}

fun HomeTile.Group.groupAt(path: List<Int>): HomeTile.Group? {
    var current: HomeTile.Group = this
    for (index in path) {
        current = current.children.getOrNull(index) as? HomeTile.Group ?: return null
    }
    return current
}

fun HomeTile.Group.updateGroupAt(
    path: List<Int>,
    transform: (HomeTile.Group) -> HomeTile.Group,
): HomeTile.Group {
    if (path.isEmpty()) return transform(this)
    val child = children.getOrNull(path.first()) as? HomeTile.Group ?: return this
    return replaceAt(path.first(), child.updateGroupAt(path.drop(1), transform))
}

fun HomeTile.Group.tileAt(path: List<Int>): HomeTile? {
    if (path.isEmpty()) return null
    val parent = groupAt(path.dropLast(1)) ?: return null
    return parent.children.getOrNull(path.last())
}

fun HomeTile.Group.updateTileAt(path: List<Int>, transform: (HomeTile) -> HomeTile): HomeTile.Group {
    if (path.isEmpty()) return this
    val index = path.last()
    return updateGroupAt(path.dropLast(1)) { group ->
        val tile = group.children.getOrNull(index) ?: return@updateGroupAt group
        group.replaceAt(index, transform(tile))
    }
}

object HomeGroupCodec {

    private const val KEY_TYPE = "type"
    private const val KEY_LABEL = "label"
    private const val KEY_CHILDREN = "children"
    private const val KEY_PACKAGE = "package"
    private const val KEY_ACTIVITY = "activity"
    private const val KEY_USER = "user"
    private const val KEY_SHORTCUT = "shortcut"
    private const val KEY_SHORTCUT_ID = "shortcutId"

    private const val TYPE_APP = "app"
    private const val TYPE_GROUP = "group"
    private const val TYPE_EMPTY = "empty"

    fun encode(slots: Map<Int, HomeTile.Group>): String {
        val json = JSONObject()
        slots.toSortedMap().forEach { (slot, group) -> json.put(slot.toString(), encodeTile(group)) }
        return json.toString()
    }

    fun decode(raw: String?): Map<Int, HomeTile.Group> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(raw)
            json.keys().asSequence()
                .mapNotNull { key ->
                    val slot = key.toIntOrNull() ?: return@mapNotNull null
                    val tile = json.optJSONObject(key)?.let { decodeTile(it) }
                    if (tile is HomeTile.Group) slot to tile else null
                }
                .toMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun encodeApps(slots: Map<Int, HomeTile.App>): String {
        val json = JSONObject()
        slots.toSortedMap().forEach { (slot, tile) -> json.put(slot.toString(), encodeTile(tile)) }
        return json.toString()
    }

    fun decodeApps(raw: String?): Map<Int, HomeTile.App> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val json = JSONObject(raw)
            json.keys().asSequence()
                .mapNotNull { key ->
                    val slot = key.toIntOrNull() ?: return@mapNotNull null
                    val tile = json.optJSONObject(key)?.let { decodeTile(it) }
                    if (tile is HomeTile.App) slot to tile else null
                }
                .toMap()
        } catch (e: Exception) {
            emptyMap()
        }
    }

    private fun encodeTile(tile: HomeTile): JSONObject = when (tile) {
        is HomeTile.App -> JSONObject()
            .put(KEY_TYPE, TYPE_APP)
            .put(KEY_LABEL, tile.label)
            .put(KEY_PACKAGE, tile.packageName)
            .put(KEY_ACTIVITY, tile.activityClassName)
            .put(KEY_USER, tile.user)
            .put(KEY_SHORTCUT, tile.isShortcut)
            .put(KEY_SHORTCUT_ID, tile.shortcutId)

        is HomeTile.Group -> JSONObject()
            .put(KEY_TYPE, TYPE_GROUP)
            .put(KEY_LABEL, tile.label)
            .put(KEY_CHILDREN, JSONArray().apply { tile.children.forEach { put(encodeTile(it)) } })

        HomeTile.Empty -> JSONObject().put(KEY_TYPE, TYPE_EMPTY)
    }

    private fun decodeTile(json: JSONObject): HomeTile? = when (json.optString(KEY_TYPE)) {
        TYPE_APP -> HomeTile.App(
            label = json.optString(KEY_LABEL),
            packageName = json.optString(KEY_PACKAGE),
            activityClassName = json.optString(KEY_ACTIVITY),
            user = json.optString(KEY_USER),
            isShortcut = json.optBoolean(KEY_SHORTCUT),
            shortcutId = json.optString(KEY_SHORTCUT_ID),
        )

        TYPE_GROUP -> HomeTile.Group(
            label = json.optString(KEY_LABEL),
            children = json.optJSONArray(KEY_CHILDREN)?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { decodeTile(it) }
                }
            } ?: emptyList(),
        )

        TYPE_EMPTY -> HomeTile.Empty

        else -> null
    }
}

/** Remove every App tile with the given package, recursively. Returns true if anything changed. */
fun HomeTile.Group.purgePackage(pkg: String): Pair<HomeTile.Group, Boolean> {
    var changed = false
    val newChildren = children.mapNotNull { c ->
        when (c) {
            is HomeTile.App -> if (c.packageName == pkg) { changed = true; null } else c
            is HomeTile.Group -> {
                val (g2, ch) = c.purgePackage(pkg)
                if (ch) changed = true
                g2
            }
            else -> c
        }
    }
    return (if (changed) copy(children = newChildren) else this) to changed
}
