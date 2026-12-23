package com.vibevault.app.core.platform

private class JvmPlatformLock : PlatformLock {
    private val monitor = Any()

    override fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}

internal actual fun createPlatformLock(): PlatformLock = JvmPlatformLock()
