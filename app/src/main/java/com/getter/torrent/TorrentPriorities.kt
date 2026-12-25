package com.getter.torrent

import java.util.Locale
import org.libtorrent4j.Priority
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus

internal fun TorrentEngineManager.parseSelectedCsv(csv: String?): Set<Int>? {
    if (csv.isNullOrBlank()) return null
    if (csv.trim().equals(SELECTED_NONE_SENTINEL, ignoreCase = true)) return emptySet()
    val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    return if (parsed.isEmpty()) emptySet() else parsed
}

internal fun TorrentEngineManager.parseFilePrioritiesCsv(csv: String?): Map<Int, TorrentFilePriority> {
    if (csv.isNullOrBlank()) return emptyMap()
    val map = HashMap<Int, TorrentFilePriority>()
    csv.split(",").forEach { entry ->
        val parts = entry.trim().split(":")
        if (parts.size == 2) {
            val idx = parts[0].toIntOrNull()
            val code = parts[1].toIntOrNull()
            if (idx != null && code != null) {
                map[idx] = TorrentFilePriority.fromCode(code)
            }
        }
    }
    return map
}

internal fun TorrentEngineManager.encodeFilePrioritiesCsv(map: Map<Int, TorrentFilePriority>): String? {
    val nonDefault = map.entries
        .filter { it.value != TorrentFilePriority.NORMAL }
        .sortedBy { it.key }
    if (nonDefault.isEmpty()) return null
    return nonDefault.joinToString(",") { "${it.key}:${it.value.levelCode}" }
}

private fun TorrentEngineManager.toLibtorrentPriority(priority: TorrentFilePriority): Priority = when (priority) {
    TorrentFilePriority.HIGH -> Priority.TOP_PRIORITY
    TorrentFilePriority.NORMAL -> Priority.DEFAULT
    TorrentFilePriority.LOW -> Priority.LOW
    TorrentFilePriority.SKIP -> Priority.IGNORE
}

internal fun TorrentEngineManager.buildPriorityArray(
    ti: TorrentInfo,
    selectedIndices: Set<Int>?,
    priorityMap: Map<Int, TorrentFilePriority> = emptyMap()
): Array<Priority> {
    val count = ti.numFiles()
    if (count <= 0) return emptyArray()
    return Array(count) { idx ->
        val explicit = priorityMap[idx]
        when {
            explicit != null -> toLibtorrentPriority(explicit)
            selectedIndices == null || idx in selectedIndices -> Priority.DEFAULT
            else -> Priority.IGNORE
        }
    }
}

private fun TorrentEngineManager.piecePrioritiesFromFiles(ti: TorrentInfo, filePriorities: Array<Priority>): Array<Priority>? {
    val numPieces = ti.numPieces()
    if (numPieces <= 0) return null
    val fs = ti.files()
    val out = Array(numPieces) { Priority.IGNORE }
    for (i in 0 until fs.numFiles()) {
        if (fs.padFileAt(i) || fs.fileSize(i) <= 0L) continue
        val prio = filePriorities.getOrNull(i) ?: continue
        if (prio == Priority.IGNORE) continue
        val fp = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
        val lp = fs.lastPieceIndexAtFile(i).coerceIn(fp, numPieces - 1)
        for (p in fp..lp) {
            if (out[p].swig() < prio.swig()) out[p] = prio
        }
    }
    return out
}

internal fun TorrentEngineManager.applyFilePrioritiesToHandle(
    handle: TorrentHandle,
    ti: TorrentInfo,
    selectedIndices: Set<Int>?,
    priorityMap: Map<Int, TorrentFilePriority> = emptyMap()
) {
    val filePriorities = buildPriorityArray(ti, selectedIndices, priorityMap)
    if (filePriorities.isEmpty()) return
    val piecePriorities = runCatching { piecePrioritiesFromFiles(ti, filePriorities) }.getOrNull()
    val hash = runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }.getOrNull()
    synchronized(piecePriorityLock) {
        if (piecePriorities != null && hash != null) {
            val prev = lastAppliedPrioritiesByHash[hash]
            if (prev != null && prev.contentEquals(piecePriorities)) return
        }
        runCatching { handle.prioritizeFiles(filePriorities) }
        if (piecePriorities != null) {
            runCatching { handle.prioritizePieces(piecePriorities) }
            if (hash != null) lastAppliedPrioritiesByHash[hash] = piecePriorities
        }
    }
}

internal fun TorrentEngineManager.snapshotHavePieces(status: TorrentStatus?, numPieces: Int): BooleanArray? {
    if (status == null || numPieces <= 0) return null
    val bits = runCatching { status.pieces() }.getOrNull() ?: return null
    val haveCount = runCatching { status.numPieces() }.getOrDefault(-1)
    val out = BooleanArray(numPieces)
    val size = runCatching { bits.size() }.getOrDefault(0)
    if (size < numPieces) {
        return when (haveCount) {
            0 -> out
            numPieces -> out.apply { fill(true) }
            else -> null
        }
    }
    if (haveCount == numPieces || runCatching { bits.isAllSet }.getOrDefault(false)) {
        out.fill(true)
        return out
    }
    if (haveCount == 0) return out
    for (p in 0 until numPieces) out[p] = bits.getBit(p)
    return out
}

internal fun TorrentEngineManager.snapshotHavePieces(handle: TorrentHandle, numPieces: Int): BooleanArray? =
    snapshotHavePieces(runCatching { handle.status(TorrentHandle.QUERY_PIECES) }.getOrNull(), numPieces)

internal fun TorrentEngineManager.hasIncompleteSelectedPieces(
    have: BooleanArray,
    ti: TorrentInfo,
    selectedIndices: Set<Int>?,
    priorityMap: Map<Int, TorrentFilePriority>
): Boolean {
    val fs = ti.files()
    val numPieces = minOf(ti.numPieces(), have.size)
    if (numPieces <= 0) return false
    for (i in 0 until fs.numFiles()) {
        if (fs.padFileAt(i)) continue
        if (selectedIndices != null && i !in selectedIndices) continue
        if (priorityMap[i] == TorrentFilePriority.SKIP) continue
        if (fs.fileSize(i) <= 0L) continue
        val firstPiece = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
        val lastPiece = fs.lastPieceIndexAtFile(i).coerceIn(firstPiece, numPieces - 1)
        for (p in firstPiece..lastPiece) {
            if (!have[p]) return true
        }
    }
    return false
}

internal fun TorrentEngineManager.hasIncompleteSelectedPieces(
    handle: TorrentHandle,
    ti: TorrentInfo,
    selectedIndices: Set<Int>?,
    priorityMap: Map<Int, TorrentFilePriority>
): Boolean {
    val have = snapshotHavePieces(handle, ti.numPieces()) ?: return false
    return hasIncompleteSelectedPieces(have, ti, selectedIndices, priorityMap)
}

internal fun TorrentEngineManager.applySequentialStreamingHints(
    handle: TorrentHandle,
    ti: TorrentInfo,
    selectedIndices: Set<Int>?,
    priorityMap: Map<Int, TorrentFilePriority> = emptyMap(),
    // The key Getter stores this torrent under. For hybrid v1+v2 torrents it can differ from the
    // handle's own hash, and the streaming state is looked up by it.
    key: String? = null
) {
    val hash = key?.lowercase(Locale.ROOT)
        ?: runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }.getOrNull()
        ?: return
    reinforceSequentialHeaderAndTail(
        hash = hash,
        handle = handle,
        ti = ti,
        selectedIndices = selectedIndices,
        priorityMap = priorityMap
    )
}

internal fun TorrentEngineManager.reinforceSequentialHeaderAndTail(
    hash: String,
    handle: TorrentHandle,
    ti: TorrentInfo,
    selectedIndices: Set<Int>?,
    priorityMap: Map<Int, TorrentFilePriority>,
    urgentTargetPiece: Int? = null,
    have: BooleanArray? = null
) {
    synchronized(piecePriorityLock) {
        if (deletedHashes.contains(hash) || !handle.isValid) return
        if (sequentialModeByHash[hash] == false) return
        runCatching {
            val fs = ti.files()
            val numPieces = ti.numPieces()
            if (numPieces <= 0) return@runCatching
            val pieceLen = ti.pieceLength().coerceAtLeast(16 * 1024)
            val pieceHave = have?.takeIf { it.size == numPieces }
                ?: snapshotHavePieces(handle, numPieces)
                ?: return@runCatching

            var primaryIdx = -1
            var primaryIncompleteSize = -1L
            var fallbackMediaIdx = -1
            var fallbackMediaSize = -1L
            val tinySupportAllowedPieces = BooleanArray(numPieces)

            for (i in 0 until fs.numFiles()) {
                if (fs.padFileAt(i)) continue
                if (selectedIndices != null && i !in selectedIndices) continue
                if (priorityMap[i] == TorrentFilePriority.SKIP) continue
                val name = fs.fileName(i)
                val sz = fs.fileSize(i)
                val fp = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
                val lp = fs.lastPieceIndexAtFile(i).coerceIn(fp, numPieces - 1)

                if (!TorrentFileHelper.isPlayableMediaName(name) && sz in 1L..(2L * 1024L * 1024L)) {
                    for (p in fp..lp) tinySupportAllowedPieces[p] = true
                    continue
                }
                if (!TorrentFileHelper.isPlayableMediaName(name)) continue

                if (sz > fallbackMediaSize) {
                    fallbackMediaSize = sz
                    fallbackMediaIdx = i
                }
                var hasMissing = false
                for (p in fp..lp) {
                    if (!pieceHave[p]) {
                        hasMissing = true
                        break
                    }
                }
                if (hasMissing && sz > primaryIncompleteSize) {
                    primaryIncompleteSize = sz
                    primaryIdx = i
                }
            }

            if (primaryIdx < 0) primaryIdx = fallbackMediaIdx
            // The file being streamed wins over the largest one while it still has pieces missing.
            // Once it is complete the rest of the torrent carries on as before.
            activeStreamFileByHash[hash]?.let { streamed ->
                val usable = streamed in 0 until fs.numFiles() && !fs.padFileAt(streamed) &&
                    (selectedIndices == null || streamed in selectedIndices) &&
                    priorityMap[streamed] != TorrentFilePriority.SKIP
                if (usable) {
                    val fp = fs.pieceIndexAtFile(streamed).coerceIn(0, numPieces - 1)
                    val lp = fs.lastPieceIndexAtFile(streamed).coerceIn(fp, numPieces - 1)
                    if ((fp..lp).any { !pieceHave[it] }) primaryIdx = streamed
                }
            }
            if (primaryIdx < 0) {
                applyFilePrioritiesToHandle(handle, ti, selectedIndices, priorityMap)
                return@runCatching
            }

            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)

            val firstPiece = fs.pieceIndexAtFile(primaryIdx).coerceIn(0, numPieces - 1)
            val lastPiece = fs.lastPieceIndexAtFile(primaryIdx).coerceIn(firstPiece, numPieces - 1)
            val cursor = (urgentTargetPiece ?: activeStreamPieceByHash[hash] ?: firstPiece).coerceIn(firstPiece, lastPiece)

            val tailCount = ((4L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 3)
            val tailStart = maxOf(firstPiece, lastPiece - tailCount + 1)
            val headCount = ((8L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 4)
            val cursorHeadEnd = minOf(lastPiece, cursor + headCount - 1)

            val allowedPieces = BooleanArray(numPieces)
            val deadlineCandidates = ArrayList<Int>(8)
            var criticalPiece = -1
            var frontierPiece = -1

            for (p in 0 until numPieces) {
                if (tinySupportAllowedPieces[p] || pieceHave[p]) {
                    allowedPieces[p] = true
                }
            }

            var tailIncomplete = false
            for (p in tailStart..lastPiece) {
                if (!pieceHave[p]) {
                    tailIncomplete = true
                    allowedPieces[p] = true
                    deadlineCandidates.add(p)
                }
            }

            var headIncomplete = false
            for (p in cursor..cursorHeadEnd) {
                if (!pieceHave[p]) {
                    headIncomplete = true
                    allowedPieces[p] = true
                    if (criticalPiece < 0) criticalPiece = p
                    deadlineCandidates.add(p)
                }
            }

            if (headIncomplete || tailIncomplete) {
                for (p in (cursorHeadEnd + 1)..lastPiece) {
                    if (!pieceHave[p] && !allowedPieces[p]) {
                        allowedPieces[p] = true
                        frontierPiece = p
                        break
                    }
                }
                if (frontierPiece < 0) {
                    for (p in firstPiece until cursor) {
                        if (!pieceHave[p] && !allowedPieces[p]) {
                            allowedPieces[p] = true
                            frontierPiece = p
                            break
                        }
                    }
                }
            } else {
                val steadyWindowCount = ((64L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong())
                    .toInt()
                    .coerceIn(3, 1024)
                var opened = 0
                for (p in cursor..lastPiece) {
                    if (!pieceHave[p]) {
                        allowedPieces[p] = true
                        if (criticalPiece < 0) criticalPiece = p
                        opened++
                        if (opened >= steadyWindowCount) break
                    }
                }
                if (opened < steadyWindowCount && cursor > firstPiece) {
                    for (p in firstPiece until cursor) {
                        if (!pieceHave[p]) {
                            allowedPieces[p] = true
                            if (criticalPiece < 0) criticalPiece = p
                            opened++
                            if (opened >= steadyWindowCount) break
                        }
                    }
                }
                if (criticalPiece >= 0 && deadlineCandidates.isEmpty()) {
                    deadlineCandidates.add(criticalPiece)
                }
            }

            val selectedFilePiece = BooleanArray(numPieces)
            for (i in 0 until fs.numFiles()) {
                if (fs.padFileAt(i)) continue
                if (selectedIndices != null && i !in selectedIndices) continue
                if (priorityMap[i] == TorrentFilePriority.SKIP) continue
                val fp = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
                val lp = fs.lastPieceIndexAtFile(i).coerceIn(fp, numPieces - 1)
                for (p in fp..lp) selectedFilePiece[p] = true
            }

            val desiredPriorities = Array(numPieces) { p ->
                when {
                    pieceHave[p] -> if (selectedFilePiece[p]) Priority.DEFAULT else Priority.IGNORE
                    !selectedFilePiece[p] -> Priority.IGNORE
                    !allowedPieces[p] -> Priority.IGNORE
                    p == frontierPiece -> Priority.LOW
                    p == criticalPiece || p in tailStart..lastPiece -> Priority.TOP_PRIORITY
                    else -> Priority.DEFAULT
                }
            }
            val prevPriorities = lastAppliedPrioritiesByHash[hash]
            if (prevPriorities == null || !prevPriorities.contentEquals(desiredPriorities)) {
                handle.prioritizePieces(desiredPriorities)
                lastAppliedPrioritiesByHash[hash] = desiredPriorities
            }

            val nowMs = System.currentTimeMillis()
            val prevDeadline = lastCriticalDeadlineMsByHash[hash]
            val leadPiece = criticalPiece.takeIf { it >= 0 } ?: deadlineCandidates.firstOrNull() ?: -1
            val shouldApplyDeadlines = urgentTargetPiece != null ||
                prevDeadline == null ||
                prevDeadline.first != leadPiece ||
                (nowMs - prevDeadline.second >= 6_000L)

            if (shouldApplyDeadlines && deadlineCandidates.isNotEmpty()) {
                deadlineCandidates.forEachIndexed { idx, p ->
                    if (!pieceHave[p]) {
                        handle.setPieceDeadline(p, if (idx == 0 || p in tailStart..lastPiece) 0 else idx * 1_000)
                    }
                }
                lastCriticalDeadlineMsByHash[hash] = leadPiece to nowMs
            }
        }
    }
}
