package com.streamcast.iptv

import android.app.Application
import com.streamcast.iptv.data.AppDatabase
import com.streamcast.iptv.data.IptvRepository
import com.streamcast.iptv.data.PlaylistPreferences
import com.streamcast.iptv.player.PlayerManager

class StreamCastApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val preferences: PlaylistPreferences by lazy { PlaylistPreferences(this) }
    val repository: IptvRepository by lazy { IptvRepository(database.iptvDao(), preferences) }
    val playerManager: PlayerManager by lazy { PlayerManager(this) }
}
