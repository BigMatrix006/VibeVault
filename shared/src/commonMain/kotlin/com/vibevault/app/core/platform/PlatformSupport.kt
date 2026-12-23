package com.vibevault.app.core.platform

/**
 * Cross-platform clock used by shared caches and domain logic.
 */
expect object PlatformSupport {
    fun currentTimeMillis(): Long
}

/**
 * Cross-platform mutual-exclusion lock. Android uses a JVM monitor; iOS uses a native mutex.
 */
expect class PlatformLock() {
    fun <T> withLock(block: () -> T): T
}
