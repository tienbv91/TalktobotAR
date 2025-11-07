package com.ai.talktobotar.core.designsystem.uipermissions

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat


fun Context.isPermissionGranted(permission: String): Boolean =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

fun Activity.isPermissionPermanentlyDenied(permission: String): Boolean {
    // Nếu shouldShowRequestPermissionRationale = false và chưa được cấp → user đã tick “Don’t ask again”
    val granted = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    val canShowRationale = ActivityCompat.shouldShowRequestPermissionRationale(this, permission)
    return !granted && !canShowRationale
}

fun Context.openAppSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:$packageName")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}