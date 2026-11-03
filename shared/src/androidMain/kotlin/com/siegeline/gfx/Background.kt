package com.siegeline.gfx

actual fun runInBackground(work: () -> Unit) {
    Thread { work() }.apply { isDaemon = true }.start()
}
