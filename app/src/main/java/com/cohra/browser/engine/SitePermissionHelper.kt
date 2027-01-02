package com.cohra.browser.engine

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.cefrium.CefriumPermission
import com.cefrium.CefriumPermissionRequest

/**
 * Maps web [CefriumPermission] requests to required Android runtime permissions so sites
 * actually receive OS-backed camera, microphone, location, and notification access.
 */
object SitePermissionHelper {
    fun requiredAndroidPermissions(request: CefriumPermissionRequest): Array<String> {
        val needed = LinkedHashSet<String>()
        request.permissions.forEach { perm ->
            when (perm) {
                CefriumPermission.CAMERA -> needed.add(Manifest.permission.CAMERA)
                CefriumPermission.MICROPHONE -> needed.add(Manifest.permission.RECORD_AUDIO)
                CefriumPermission.GEOLOCATION -> {
                    needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
                    needed.add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                CefriumPermission.NOTIFICATIONS -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        needed.add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                else -> Unit
            }
        }
        return needed.toTypedArray()
    }

    fun missingPermissions(context: Context, request: CefriumPermissionRequest): Array<String> {
        return requiredAndroidPermissions(request)
            .filter { perm ->
                ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
            }
            .toTypedArray()
    }

    fun shouldGrantAfterResult(
        context: Context,
        request: CefriumPermissionRequest,
        results: Map<String, Boolean>,
    ): Boolean {
        val perms = request.permissions
        if (perms.isEmpty()) return true
        return perms.all { perm ->
            when (perm) {
                CefriumPermission.CAMERA -> isGranted(context, results, Manifest.permission.CAMERA)
                CefriumPermission.MICROPHONE -> isGranted(context, results, Manifest.permission.RECORD_AUDIO)
                CefriumPermission.GEOLOCATION -> {
                    isGranted(context, results, Manifest.permission.ACCESS_FINE_LOCATION) ||
                        isGranted(context, results, Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                CefriumPermission.NOTIFICATIONS -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        isGranted(context, results, Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        true
                    }
                }
                else -> true
            }
        }
    }

    private fun isGranted(context: Context, results: Map<String, Boolean>, perm: String): Boolean {
        return results[perm] == true ||
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }
}
