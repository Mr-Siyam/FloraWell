package com.example.integrations

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.view.WindowManager

object DiscreetModeController {

    fun applyWindowSecurity(activity: Activity, discreetEnabled: Boolean) {
        if (discreetEnabled) {
            activity.window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun setLauncherAlias(context: Context, useDiscreetIcon: Boolean) {
        val pm = context.packageManager
        val pkg = context.packageName
        val standardAlias = ComponentName(pkg, "$pkg.StandardLauncherAlias")
        val discreetAlias = ComponentName(pkg, "$pkg.DiscreetLauncherAlias")

        pm.setComponentEnabledSetting(
            standardAlias,
            if (useDiscreetIcon) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            discreetAlias,
            if (useDiscreetIcon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}
