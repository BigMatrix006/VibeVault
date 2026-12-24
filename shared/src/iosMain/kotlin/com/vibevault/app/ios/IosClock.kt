package com.vibevault.app.ios

import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

internal actual fun platformNowMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
