package com.iptvbeaver.app

import android.app.Application
import com.iptvbeaver.app.data.AppDatabase
import com.iptvbeaver.app.data.IptvRepository
import com.iptvbeaver.app.data.PlaylistPreferences
import com.iptvbeaver.app.player.PlayerManager

class IptvBeaverApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val preferences: PlaylistPreferences by lazy { PlaylistPreferences(this) }
    val repository: IptvRepository by lazy { IptvRepository(database.iptvDao(), preferences) }
    val playerManager: PlayerManager by lazy { PlayerManager(this) }
}
