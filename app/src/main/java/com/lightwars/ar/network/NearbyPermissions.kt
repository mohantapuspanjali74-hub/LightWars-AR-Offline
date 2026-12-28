package com.lightwars.ar.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Central Android 8-15 runtime permission helper for Bluetooth + Wi-Fi Direct (Nearby Connections)
 * and Wi-Fi / Hotspot LAN discovery. Prevents SecurityExceptions on Android 12/13/14/15.
 */
object NearbyPermissions {

    /**
     * Returns only the connectivity permissions required on the running Android API level.
     */
    fun requiredConnectionPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> = when {
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
            Manifest.permission.NEARBY_WIFI_DEVICES,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT
        )
        sdkInt >= Build.VERSION_CODES.S -> arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
        else -> arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION
        )
    }

    /**
     * Returns Camera + connectivity permissions for the Splash readiness screen.
     */
    fun requiredStartupPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
        arrayOf(Manifest.permission.CAMERA) + requiredConnectionPermissions(sdkInt)

    fun hasAllConnectionPermissions(context: Context): Boolean =
        requiredConnectionPermissions().all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }

    fun missingConnectionPermissions(context: Context): List<String> =
        requiredConnectionPermissions().filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }
}
