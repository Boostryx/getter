package com.getter.media

import java.security.MessageDigest
import java.util.Locale

/**
 * Tells whether the video pieces already saved for a stream download belong to the stream being
 * downloaded now. Pieces are saved by number, so after a link refresh (or a different quality) the
 * same numbers could hold another stream's video; joining those would give a broken file.
 *
 * The fingerprint leaves out addresses, which change with every refreshed link, and keeps what
 * describes the content: piece count, durations, byte ranges and where the stream restarts.
 */
object HlsResumeCheck {
    fun fingerprint(tracks: List<Pair<String, HlsMediaPlaylist>>): String {
        val text = buildString {
            for ((name, playlist) in tracks) {
                append(name).append('|').append(playlist.segments.size).append('|')
                append(if (playlist.isFragmentedMp4) "fmp4" else "ts").append('\n')
                for (s in playlist.segments) {
                    append(String.format(Locale.ROOT, "%.3f", s.durationSec))
                    s.byteRange?.let { append('@').append(it.offset).append('+').append(it.length) }
                    append('#').append(s.discontinuity)
                    if (s.init != null) append("+i")
                    append(';')
                }
                append('\n')
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
