package com.daoakashi.fluxlite

import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIDevice

actual val systeme: String = UIDevice.currentDevice.systemName + " " + UIDevice.currentDevice.systemVersion

actual fun maintenantMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
