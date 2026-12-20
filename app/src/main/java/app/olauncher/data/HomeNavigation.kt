package app.olauncher.data

sealed interface HomeAppLocation {
    data class TopLevel(val slot: Int) : HomeAppLocation
    data class InGroup(val slot: Int, val parentPath: List<Int>, val childIndex: Int) : HomeAppLocation
}

data class HomeAppIdentity(
    val packageName: String,
    val user: String,
    val activityClassName: String? = null,
    val shortcutId: String? = null,
)

fun HomeTile.App.matches(identity: HomeAppIdentity): Boolean {
    if (packageName != identity.packageName) return false
    if (user.isNotBlank() && user != identity.user) return false
    if (isShortcut || !identity.shortcutId.isNullOrBlank()) {
        return isShortcut && shortcutId == identity.shortcutId
    }
    return identity.activityClassName.isNullOrBlank() ||
        activityClassName.isBlank() ||
        activityClassName == identity.activityClassName
}

fun findHomeApp(slots: Map<Int, HomeTile>, identity: HomeAppIdentity): HomeAppLocation? {
    for ((slot, tile) in slots.toSortedMap()) {
        when (tile) {
            is HomeTile.App -> if (tile.matches(identity)) return HomeAppLocation.TopLevel(slot)
            is HomeTile.Group -> findGroupApp(tile, identity, slot, emptyList())?.let { return it }
            HomeTile.Empty -> Unit
        }
    }
    return null
}

private fun findGroupApp(
    group: HomeTile.Group,
    identity: HomeAppIdentity,
    slot: Int,
    parentPath: List<Int>,
): HomeAppLocation.InGroup? {
    for ((index, tile) in group.children.withIndex()) {
        when (tile) {
            is HomeTile.App -> if (tile.matches(identity)) {
                return HomeAppLocation.InGroup(slot, parentPath, index)
            }
            is HomeTile.Group -> findGroupApp(tile, identity, slot, parentPath + index)?.let { return it }
            HomeTile.Empty -> Unit
        }
    }
    return null
}

fun homeVisibleSlots(occupied: Set<Int>, pageSize: Int, maxSlots: Int): List<Int> {
    if (pageSize <= 0 || maxSlots <= 0) return emptyList()
    val valid = occupied.filter { it in 1..maxSlots }.sorted()
    if (valid.isEmpty()) return (1..minOf(pageSize, maxSlots)).toList()
    val result = valid.toMutableList()
    var candidate = 1
    while (result.size < pageSize && candidate <= maxSlots) {
        if (candidate !in valid) result.add(candidate)
        candidate++
    }
    return result.sorted()
}

fun firstEmptyHomeSlot(occupied: Set<Int>, maxSlots: Int): Int? {
    if (maxSlots <= 0) return null
    return (1..maxSlots).firstOrNull { it !in occupied }
}

fun homePageCount(itemCount: Int, pageSize: Int): Int {
    if (pageSize <= 1 || itemCount <= pageSize) return 1
    return (itemCount + pageSize - 2) / (pageSize - 1)
}

fun homePageForIndex(index: Int, itemCount: Int, pageSize: Int): Int {
    if (index !in 0 until itemCount || pageSize <= 1 || itemCount <= pageSize) return 0
    return (index / (pageSize - 1)).coerceIn(0, homePageCount(itemCount, pageSize) - 1)
}
