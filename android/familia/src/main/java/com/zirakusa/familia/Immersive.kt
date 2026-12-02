package com.zirakusa.familia

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Ajustes › Pantalla inmersiva, as in Stone: hides the status and navigation bars in the whole app. Android can show
 * them for a moment with a swipe from the edge; they hide again by themselves. Every window counts (the app, its
 * dialogs and sheets): when one gets the focus back, the bars are hidden again.
 */
@Composable fun ImmersiveEffect(enabled: Boolean = Familia.immersive) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: view.context.findActivity()?.window
        if (window == null) return@DisposableEffect onDispose { }
        apply(window, view, enabled)
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { if (it) apply(window, view, enabled) }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        onDispose { if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(focus) }
    }
}

private fun apply(window: Window, view: View, hide: Boolean) {
    val bars = WindowCompat.getInsetsController(window, view)
    bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (hide) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
