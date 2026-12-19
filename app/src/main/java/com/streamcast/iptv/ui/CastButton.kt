package com.streamcast.iptv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun CastMediaRouteButton(
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    AndroidView(
        modifier = modifier.size(40.dp),
        factory = { context ->
            val activityContext = context.findActivity() ?: context
            MediaRouteButton(activityContext).apply {
                try {
                    CastButtonFactory.setUpMediaRouteButton(activityContext, this)
                } catch (_: Exception) {
                    // Gracefully ignore on devices without Google Play Services
                }
            }
        },
        update = { view ->
            view.isEnabled = interactive
            view.isClickable = interactive
            view.visibility = if (interactive) View.VISIBLE else View.INVISIBLE
        }
    )
}
