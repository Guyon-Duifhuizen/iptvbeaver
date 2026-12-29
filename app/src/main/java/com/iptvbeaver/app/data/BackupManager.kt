package com.iptvbeaver.app.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Keeps the playlist link, settings and stars safe across reinstalls.
 *
 * Two copies are written after every change (debounced):
 *  1. App-private file in filesDir/backup — included in Android Auto Backup / device transfer
 *     (the big channels DB is excluded, see res/xml/backup_rules.xml) and auto-restored when
 *     the app finds itself freshly installed.
 *  2. Public copy at Download/IPTVBeaver/iptvbeaver-backup.json — survives an uninstall. After a
 *     reinstall Android no longer lets the app read it silently, so the Welcome screen offers a
 *     "Restore backup" file picker.
 */
class BackupManager(
    private val context: Context,
    private val repo: IptvRepository,
    private val internalDir: File = File(context.filesDir, "backup"),
    private val writePublicCopy: Boolean = true
) {
    private val internalFile get() = File(internalDir, FILE_NAME)

    /** Starts writing backups whenever link/settings/stars change. */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            // First value is written too, so existing installs get a backup on first launch.
            repo.observeBackupSnapshot()
                .debounce(DEBOUNCE_MS)
                .collect { writeBackup(it) }
        }
    }

    /** Writes both copies. Empty state is ignored so a fresh install never clobbers a good backup. */
    suspend fun writeBackup(backup: AppBackup) = withContext(Dispatchers.IO) {
        if (backup.isEmpty) return@withContext
        val json = BackupCodec.encode(backup)
        runCatching {
            internalDir.mkdirs()
            val tmp = File(internalDir, "$FILE_NAME.tmp")
            tmp.writeText(json)
            if (!tmp.renameTo(internalFile)) {
                internalFile.writeText(json)
                tmp.delete()
            }
        }.onFailure { Log.w(TAG, "Internal backup failed", it) }
        if (writePublicCopy) {
            runCatching { writePublic(json) }.onFailure { Log.w(TAG, "Public backup failed", it) }
        }
    }

    fun readInternalBackup(): AppBackup? = runCatching {
        if (internalFile.exists()) BackupCodec.decode(internalFile.readText()) else null
    }.getOrNull()

    /**
     * If this looks like a fresh install (no link, no stars) and a private backup exists,
     * restore it. Returns true when something was restored.
     */
    suspend fun autoRestoreIfFresh(): Boolean = withContext(Dispatchers.IO) {
        if (!repo.observeBackupSnapshot().first().isEmpty) return@withContext false
        val backup = readInternalBackup()?.takeUnless { it.isEmpty } ?: return@withContext false
        repo.restoreBackup(backup)
        true
    }

    /** Restores from a user-picked file (e.g. Download/IPTVBeaver/iptvbeaver-backup.json). */
    suspend fun restoreFromUri(uri: Uri): AppBackup = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.reader().readText() }
            ?: throw IllegalArgumentException("Could not open the backup file")
        val backup = BackupCodec.decode(text)
        repo.restoreBackup(backup)
        writeBackup(backup)
        backup
    }

    private fun writePublic(json: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            // Only finds the file if THIS install created it; after a reinstall a new file is made.
            val existing = resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(PUBLIC_RELATIVE_PATH, FILE_NAME),
                null
            )?.use { c -> if (c.moveToFirst()) ContentUris.withAppendedId(collection, c.getLong(0)) else null }
            val uri = existing ?: resolver.insert(collection, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, PUBLIC_RELATIVE_PATH)
            }) ?: return
            resolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                PUBLIC_FOLDER
            )
            dir.mkdirs()
            File(dir, FILE_NAME).writeText(json)
        }
    }

    companion object {
        private const val TAG = "BackupManager"
        const val FILE_NAME = "iptvbeaver-backup.json"
        const val PUBLIC_FOLDER = "IPTVBeaver"
        const val PUBLIC_RELATIVE_PATH = "Download/$PUBLIC_FOLDER/"
        private const val DEBOUNCE_MS = 1_500L
    }
}
