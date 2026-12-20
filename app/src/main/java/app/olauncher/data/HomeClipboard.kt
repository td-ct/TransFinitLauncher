package app.olauncher.data

enum class TileTransferMode { COPY, CUT }

fun transferSlotTile(
    slots: Map<Int, HomeTile>,
    sourceSlot: Int?,
    targetSlot: Int,
    tile: HomeTile,
    mode: TileTransferMode,
    maxSlots: Int = Int.MAX_VALUE,
): Map<Int, HomeTile> {
    if (sourceSlot == targetSlot || targetSlot !in 1..maxSlots) return slots
    val result = slots.toMutableMap()
    val lastOccupied = maxOf(
        sourceSlot ?: 0,
        slots.entries.filter { it.value !is HomeTile.Empty }.maxOfOrNull { it.key } ?: 0,
    )
    val shiftThrough = if (lastOccupied >= targetSlot) lastOccupied + 1 else lastOccupied
    if (shiftThrough > maxSlots) return slots
    for (slot in shiftThrough downTo targetSlot + 1) {
        result[slot] = result[slot - 1] ?: HomeTile.Empty
    }
    result[targetSlot] = tile
    if (mode == TileTransferMode.CUT && sourceSlot != null) {
        val sourceAfterInsert = sourceSlot + if (sourceSlot > targetSlot) 1 else 0
        if (sourceAfterInsert > maxSlots) return slots
        result[sourceAfterInsert] = HomeTile.Empty
    }
    return result
}

fun removeSlotTile(slots: Map<Int, HomeTile>, slot: Int): Map<Int, HomeTile> {
    val lastOccupied = slots.entries.filter { it.value !is HomeTile.Empty }.maxOfOrNull { it.key } ?: 0
    if (slot !in 1..lastOccupied) return slots
    val result = slots.toMutableMap()
    for (current in slot until lastOccupied) {
        result[current] = result[current + 1] ?: HomeTile.Empty
    }
    result[lastOccupied] = HomeTile.Empty
    return result
}

fun HomeTile.Group.insertTileAt(path: List<Int>, tile: HomeTile): HomeTile.Group {
    if (path.isEmpty()) return this
    return updateGroupAt(path.dropLast(1)) { group -> group.insertAt(path.last(), tile) }
}

fun transferChild(
    group: HomeTile.Group,
    sourcePath: List<Int>?,
    targetPath: List<Int>,
    tile: HomeTile,
    mode: TileTransferMode,
): HomeTile.Group? {
    if (targetPath.isEmpty() || sourcePath == targetPath) return group
    if (sourcePath != null && targetPath.size > sourcePath.size &&
        targetPath.take(sourcePath.size) == sourcePath
    ) return null
    if (sourcePath != null && sourcePath.isNotEmpty() && group.tileAt(sourcePath) == null) return null
    val targetParent = group.groupAt(targetPath.dropLast(1)) ?: return null
    val targetIndex = targetPath.last()
    if (targetIndex !in 0..targetParent.children.size) return null
    val inserted = group.insertTileAt(targetPath, tile)
    if (mode == TileTransferMode.COPY || sourcePath == null || sourcePath.isEmpty()) return inserted
    val parentPath = targetPath.dropLast(1)
    val sourceAfterInsert = sourcePath.toMutableList()
    if (sourceAfterInsert.size > parentPath.size &&
        sourceAfterInsert.take(parentPath.size) == parentPath &&
        sourceAfterInsert[parentPath.size] >= targetIndex
    ) {
        sourceAfterInsert[parentPath.size] = sourceAfterInsert[parentPath.size] + 1
    }
    return inserted.removeTileAt(sourceAfterInsert)
}
