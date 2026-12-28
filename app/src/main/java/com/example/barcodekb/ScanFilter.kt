package com.example.barcodekb

/**
 * Decides when a code seen by the camera should be sent. Pure Kotlin, no Android types.
 *
 * A code must read the same in several pictures in a row, so one blurry picture can't send a
 * wrong value. Once sent, it must be out of view for [goneMs] before it can be sent again.
 */
class ScanFilter(private val goneMs: Long = 2_000, private val gapMs: Long = 700) {
    private var candidate: String? = null
    private var candidateSeen = 0L
    private var reads = 0
    private val sent = mutableMapOf<String, Long>() // code -> when it was last in view

    /** Returns true once [code] has been read [readsNeeded] times in a row. */
    fun accept(code: String, readsNeeded: Int, now: Long): Boolean {
        sent.values.removeAll { now - it >= goneMs }
        reads = if (code == candidate && now - candidateSeen <= gapMs) reads + 1 else 1
        candidate = code
        candidateSeen = now
        if (code in sent) { sent[code] = now; return false }
        if (reads < readsNeeded) return false
        sent[code] = now
        return true
    }
}
