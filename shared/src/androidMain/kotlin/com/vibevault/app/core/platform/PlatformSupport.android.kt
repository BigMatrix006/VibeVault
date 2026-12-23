package com.vibevault.app.core.platform

actual object PlatformSupport {
    actual fun currentTimeMillis(): Long = System.currentTimeMillis()
}

actual class PlatformLock {
    private val monitor = Any()

    actual fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}
