package com.owly.kids

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context

/**
 * Device admin receiver. While this app is an active device admin, Android
 * blocks uninstalling it until the admin is deactivated (which the parent
 * controls). This is the standard, transparent uninstall protection used by
 * mainstream parental-control apps.
 */
class OwlyAdminReceiver : DeviceAdminReceiver() {
    companion object {
        fun component(ctx: Context) = ComponentName(ctx, OwlyAdminReceiver::class.java)
    }
}
