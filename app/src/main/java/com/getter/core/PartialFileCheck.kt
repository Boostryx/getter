package com.getter.core

/** Decides whether a download's saved progress still matches the partial file on disk. */
internal object PartialFileCheck {
    /**
     * False when progress was saved but the bytes are gone: the partial file was deleted, or it is
     * shorter than the furthest byte a saved part wrote. Resuming then would leave a hole of zeros.
     * [writtenEnds] holds, for each part with progress, the offset just past its last written byte.
     */
    fun progressStillOnDisk(
        fileExists: Boolean,
        fileLength: Long,
        savedBytes: Long,
        writtenEnds: List<Long>
    ): Boolean {
        val hasProgress = savedBytes > 0L || writtenEnds.isNotEmpty()
        if (!hasProgress) return true
        if (!fileExists) return false
        val furthest = writtenEnds.maxOrNull() ?: return true
        return fileLength >= furthest
    }
}
