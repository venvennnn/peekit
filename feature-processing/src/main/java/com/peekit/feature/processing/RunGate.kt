package com.peekit.feature.processing

import kotlinx.coroutines.sync.Mutex

/**
 * Lets only one worker read files at a time.
 *
 * Android can start several workers at once (the user's own run, the new-file watcher and the
 * regular check). Before this gate they could read the same file twice and use the speech engine
 * together, which is not safe.
 */
internal object RunGate {
    val mutex = Mutex()

    /** Asks a background run to stop after the file it is on. */
    @Volatile
    var stopBackground: Boolean = false
}
