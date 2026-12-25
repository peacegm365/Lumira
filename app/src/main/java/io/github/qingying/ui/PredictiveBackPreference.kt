package io.github.qingying.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Matches AppMarket's Android preference: apply before Activity creation and recreate when changed. */
internal fun applyPredictiveBackPreference(context: Context, enabled: Boolean): Boolean {
    if (Build.VERSION.SDK_INT < 34) return true
    return runCatching {
    val setter = ApplicationInfo::class.java.getDeclaredMethod("setEnableOnBackInvokedCallback", Boolean::class.javaPrimitiveType)
    setter.isAccessible = true
    setter.invoke(context.applicationInfo, enabled)
    }.isSuccess
}

@Composable
internal fun ApplyPredictiveBackPreference(enabled: Boolean) {
    if (Build.VERSION.SDK_INT < 34) return
    val activity = LocalContext.current as android.app.Activity
    val initial = remember { enabled }
    LaunchedEffect(enabled) {
        if (enabled != initial) {
            if (applyPredictiveBackPreference(activity, enabled)) activity.recreate()
        }
    }
}
