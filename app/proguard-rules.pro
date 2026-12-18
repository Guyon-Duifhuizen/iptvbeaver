# Keep Google Cast OptionsProvider & ExpandedControlsActivity (instantiated via reflection from Manifest)
-keep class com.streamcast.iptv.cast.CastOptionsProvider { *; }
-keep class com.streamcast.iptv.cast.ExpandedControlsActivity { *; }
-keep class com.google.android.gms.cast.** { *; }

# Keep Room entities & query POJOs
-keep class com.streamcast.iptv.data.** { *; }

# Keep Background PlaybackService (instantiated from Manifest)
-keep class com.streamcast.iptv.player.PlaybackService { *; }

# Keep OkHttp / Media3 reflection classes
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
