package com.iptvbeaver.app

import android.app.Application
import com.iptvbeaver.app.data.AppDatabase
import com.iptvbeaver.app.data.BackupManager
import com.iptvbeaver.app.data.IptvRepository
import com.iptvbeaver.app.data.PlaylistPreferences
import com.iptvbeaver.app.player.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class IptvBeaverApp : Application() {
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val preferences: PlaylistPreferences by lazy { PlaylistPreferences(this) }
    val repository: IptvRepository by lazy { IptvRepository(database.iptvDao(), preferences) }
    val backupManager: BackupManager by lazy { BackupManager(this, repository) }
    val playerManager: PlayerManager by lazy { PlayerManager(this) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Fresh install with a private backup (Android backup / device transfer) -> restore first,
            // then keep the backup files up to date on every change.
            runCatching { backupManager.autoRestoreIfFresh() }
            backupManager.start(appScope)
        }
    }
}
