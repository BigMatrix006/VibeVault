package com.vibevault.app.core.platform

/**
 * Cross-platform mutual-exclusion lock used by shared caches.
 * Android uses a JVM monitor; iOS uses a native [platform.Foundation.NSLock].
 */
interface PlatformLock {
    fun <T> withLock(block: () -> T): T
}

internal expect fun createPlatformLock(): PlatformLock
