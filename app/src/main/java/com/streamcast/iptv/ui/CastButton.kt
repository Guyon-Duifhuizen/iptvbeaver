package com.streamcast.iptv.ui

import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory

@Composable
fun CastMediaRouteButton(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier.size(44.dp),
        factory = { context ->
            val themedContext = ContextThemeWrapper(
                context,
                androidx.appcompat.R.style.Theme_AppCompat_NoActionBar
            )
            MediaRouteButton(themedContext).apply {
                try {
                    CastButtonFactory.setUpMediaRouteButton(context.applicationContext, this)
                } catch (_: Exception) {
                    // Gracefully ignore on devices without Google Play Services
                }
            }
        }
    )
}
