package com.iptvbeaver.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.iptvbeaver.app.data.AppBackup
import com.iptvbeaver.app.data.AppDatabase
import com.iptvbeaver.app.data.BackupCodec
import com.iptvbeaver.app.data.BackupManager
import com.iptvbeaver.app.data.BufferPreset
import com.iptvbeaver.app.data.ChannelItem
import com.iptvbeaver.app.data.IptvRepository
import com.iptvbeaver.app.data.PlaylistPreferences
import com.iptvbeaver.app.data.RegionTag
import com.iptvbeaver.app.data.StarredChannelEntity
import com.iptvbeaver.app.data.StarredGroupEntity
import com.iptvbeaver.app.data.UserSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRestoreTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: PlaylistPreferences
    private lateinit var repo: IptvRepository
    private lateinit var backupDir: File

    @Before
    fun setup() = runBlocking<Unit> {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PlaylistPreferences(context)
        prefs.restore(UserSettings()) // DataStore is a process singleton: reset between tests
        repo = IptvRepository(db.iptvDao(), prefs)
        backupDir = File(context.filesDir, "backup-test-${System.nanoTime()}")
    }

    @After
    fun tearDown() {
        db.close()
        backupDir.deleteRecursively()
    }

    private fun sampleBackup() = AppBackup(
        playlistUrl = "http://host/get.php?username=u&password=p&type=m3u_plus",
        userAgent = "MyAgent",
        preferHlsForCast = false,
        useLocalCastProxy = true,
        bufferPreset = BufferPreset.SMOOTH_4K,
        pipEnabled = false,
        backgroundAudioEnabled = false,
        selectedRegions = setOf(RegionTag.entries.first()),
        starredGroups = listOf(StarredGroupEntity(groupName = "NL| SPORT", starredAt = 111L)),
        starredChannels = listOf(
            StarredChannelEntity(
                streamUrl = "http://host/live/1.ts",
                name = "Ziggo Sport",
                groupName = "NL| SPORT",
                logoUrl = "http://logo/1.png",
                starredAt = 222L
            )
        )
    )

    @Test
    fun codecRoundTripKeepsEverything() {
        val original = sampleBackup()
        val decoded = BackupCodec.decode(BackupCodec.encode(original, exportedAt = 5L))
        assertEquals(original, decoded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun codecRejectsForeignJson() {
        BackupCodec.decode("{\"hello\":\"world\"}")
    }

    @Test
    fun emptyStateIsDetectedAsEmpty() {
        assertTrue(AppBackup().isEmpty)
        assertFalse(sampleBackup().isEmpty)
    }

    @Test
    fun restoreBringsBackLinkSettingsAndStars() = runBlocking<Unit> {
        repo.restoreBackup(sampleBackup())

        val settings = repo.settings.first()
        assertEquals("http://host/get.php?username=u&password=p&type=m3u_plus", settings.playlistUrl)
        assertEquals("MyAgent", settings.userAgent)
        assertEquals(BufferPreset.SMOOTH_4K, settings.bufferPreset)
        assertFalse(settings.pipEnabled)
        assertTrue(repo.observeStarredGroupNames().first().contains("NL| SPORT"))
        assertEquals(listOf("Ziggo Sport"), repo.observeStarredChannels("").first().map { it.name })
        assertEquals(sampleBackup(), repo.observeBackupSnapshot().first())
    }

    @Test
    fun snapshotFollowsLiveChanges() = runBlocking<Unit> {
        assertTrue(repo.observeBackupSnapshot().first().isEmpty)
        repo.toggleStarChannel(
            ChannelItem(0, "BBC One", "UK| ENT", "", "http://x/bbc.ts", "", "LIVE", isStarred = false)
        )
        val snap = repo.observeBackupSnapshot().first()
        assertEquals(listOf("http://x/bbc.ts"), snap.starredChannels.map { it.streamUrl })
    }

    @Test
    fun internalBackupSurvivesAndAutoRestoresOnFreshInstall() = runBlocking<Unit> {
        val manager = BackupManager(context, repo, internalDir = backupDir, writePublicCopy = false)
        manager.writeBackup(sampleBackup())

        // Simulate fresh install: empty DB + empty prefs, but the backup file is still there
        val freshDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        prefs.restore(UserSettings())
        val freshRepo = IptvRepository(freshDb.iptvDao(), prefs)
        val freshManager = BackupManager(context, freshRepo, internalDir = backupDir, writePublicCopy = false)

        assertTrue(freshManager.autoRestoreIfFresh())
        assertEquals(sampleBackup(), freshRepo.observeBackupSnapshot().first())
        freshDb.close()
    }

    @Test
    fun autoRestoreNeverOverwritesExistingData() = runBlocking<Unit> {
        val manager = BackupManager(context, repo, internalDir = backupDir, writePublicCopy = false)
        manager.writeBackup(sampleBackup())
        repo.saveSettings(playlistUrl = "http://current/list.m3u")

        assertFalse(manager.autoRestoreIfFresh())
        assertEquals("http://current/list.m3u", repo.settings.first().playlistUrl)
    }

    @Test
    fun emptyStateNeverOverwritesAGoodBackup() = runBlocking<Unit> {
        val manager = BackupManager(context, repo, internalDir = backupDir, writePublicCopy = false)
        manager.writeBackup(sampleBackup())
        manager.writeBackup(AppBackup())
        assertEquals(sampleBackup(), manager.readInternalBackup())
    }

    @Test
    fun missingBackupReadsAsNull() {
        val manager = BackupManager(context, repo, internalDir = backupDir, writePublicCopy = false)
        assertNull(manager.readInternalBackup())
    }

    @Test
    fun starsSurviveDatabaseReopen() = runBlocking<Unit> {
        val name = "reopen-test-${System.nanoTime()}.db"
        val first = AppDatabase.build(context, name)
        first.iptvDao().starGroup(StarredGroupEntity(groupName = "DE| PRIME"))
        first.close()

        val second = AppDatabase.build(context, name)
        assertEquals(listOf("DE| PRIME"), second.iptvDao().observeStarredGroupNames().first())
        second.close()
        context.deleteDatabase(name)
    }
}
