package com.siegeline.gfx

/** Runs [work] off the main thread (a daemon thread on the JVM, a dispatch queue on iOS). */
expect fun runInBackground(work: () -> Unit)
