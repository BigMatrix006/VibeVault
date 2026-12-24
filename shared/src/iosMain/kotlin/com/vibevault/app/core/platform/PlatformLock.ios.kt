package com.vibevault.app.core.platform

import platform.Foundation.NSLock

private class IosPlatformLock : PlatformLock {
    private val lock = NSLock()

    override fun <T> withLock(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }
}

internal actual fun createPlatformLock(): PlatformLock = IosPlatformLock()
