package com.lightwars.ar.ar

import android.content.Context
import com.google.ar.core.ArCoreApk

/**
 * Non-blocking ARCore capability check safe to run on emulators and non-AR hardware.
 */
object ArAvailabilityChecker {
    fun check(context: Context): ArSupportStatus {
        return try {
            when (ArCoreApk.getInstance().checkAvailability(context)) {
                ArCoreApk.Availability.SUPPORTED_INSTALLED -> ArSupportStatus.SUPPORTED_INSTALLED
                ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD,
                ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED -> ArSupportStatus.SUPPORTED_NEEDS_INSTALL
                ArCoreApk.Availability.UNKNOWN_CHECKING -> ArSupportStatus.UNKNOWN_CHECKING
                ArCoreApk.Availability.UNKNOWN_TIMED_OUT,
                ArCoreApk.Availability.UNKNOWN_ERROR -> ArSupportStatus.ERROR
                ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> ArSupportStatus.UNSUPPORTED
            }
        } catch (_: Throwable) {
            ArSupportStatus.ERROR
        }
    }
}
