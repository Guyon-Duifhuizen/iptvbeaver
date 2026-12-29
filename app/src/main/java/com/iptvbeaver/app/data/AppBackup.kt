package com.iptvbeaver.app.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Everything the user would hate to lose on reinstall: playlist link, settings and stars.
 * The channel list itself is NOT backed up — it is re-downloaded from the playlist link.
 */
data class AppBackup(
    val playlistUrl: String = "",
    val userAgent: String = UserSettings.DEFAULT_USER_AGENT,
    val preferHlsForCast: Boolean = true,
    val useLocalCastProxy: Boolean = false,
    val bufferPreset: BufferPreset = BufferPreset.BALANCED,
    val pipEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = true,
    val selectedRegions: Set<RegionTag> = emptySet(),
    val starredGroups: List<StarredGroupEntity> = emptyList(),
    val starredChannels: List<StarredChannelEntity> = emptyList()
) {
    /** True when there is nothing worth saving (fresh install) — never overwrite a backup with this. */
    val isEmpty: Boolean
        get() = playlistUrl.isBlank() && starredGroups.isEmpty() && starredChannels.isEmpty()

    fun toUserSettings(lastSyncedAt: Long = 0L) = UserSettings(
        playlistUrl = playlistUrl,
        userAgent = userAgent,
        preferHlsForCast = preferHlsForCast,
        useLocalCastProxy = useLocalCastProxy,
        bufferPreset = bufferPreset,
        pipEnabled = pipEnabled,
        backgroundAudioEnabled = backgroundAudioEnabled,
        selectedRegions = selectedRegions,
        lastSyncedAt = lastSyncedAt
    )

    companion object {
        fun from(
            settings: UserSettings,
            starredGroups: List<StarredGroupEntity>,
            starredChannels: List<StarredChannelEntity>
        ) = AppBackup(
            playlistUrl = settings.playlistUrl,
            userAgent = settings.userAgent,
            preferHlsForCast = settings.preferHlsForCast,
            useLocalCastProxy = settings.useLocalCastProxy,
            bufferPreset = settings.bufferPreset,
            pipEnabled = settings.pipEnabled,
            backgroundAudioEnabled = settings.backgroundAudioEnabled,
            selectedRegions = settings.selectedRegions,
            starredGroups = starredGroups,
            starredChannels = starredChannels
        )
    }
}

object BackupCodec {
    const val FORMAT = "iptvbeaver-backup"
    const val VERSION = 1

    fun encode(backup: AppBackup, exportedAt: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", exportedAt)
            .put("playlistUrl", backup.playlistUrl)
            .put("userAgent", backup.userAgent)
            .put("preferHlsForCast", backup.preferHlsForCast)
            .put("useLocalCastProxy", backup.useLocalCastProxy)
            .put("bufferPreset", backup.bufferPreset.key)
            .put("pipEnabled", backup.pipEnabled)
            .put("backgroundAudioEnabled", backup.backgroundAudioEnabled)
            .put("selectedRegions", JSONArray(backup.selectedRegions.map { it.code }.sorted()))
            .put("starredGroups", JSONArray().apply {
                backup.starredGroups.forEach {
                    put(JSONObject().put("groupName", it.groupName).put("starredAt", it.starredAt))
                }
            })
            .put("starredChannels", JSONArray().apply {
                backup.starredChannels.forEach {
                    put(
                        JSONObject()
                            .put("streamUrl", it.streamUrl)
                            .put("name", it.name)
                            .put("groupName", it.groupName)
                            .put("logoUrl", it.logoUrl)
                            .put("starredAt", it.starredAt)
                    )
                }
            })
        return root.toString(2)
    }

    /** @throws IllegalArgumentException when the text is not an IPTVBeaver backup. */
    fun decode(json: String): AppBackup {
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            throw IllegalArgumentException("Not a valid IPTVBeaver backup file", e)
        }
        if (root.optString("format") != FORMAT) {
            throw IllegalArgumentException("Not an IPTVBeaver backup file")
        }
        val defaults = AppBackup()
        val regions = root.optJSONArray("selectedRegions")
            ?.let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() }
            ?: emptySet()
        val groups = root.optJSONArray("starredGroups")?.let { arr ->
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                StarredGroupEntity(
                    groupName = o.getString("groupName"),
                    starredAt = o.optLong("starredAt", System.currentTimeMillis())
                )
            }
        } ?: emptyList()
        val channels = root.optJSONArray("starredChannels")?.let { arr ->
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                StarredChannelEntity(
                    streamUrl = o.getString("streamUrl"),
                    name = o.optString("name"),
                    groupName = o.optString("groupName"),
                    logoUrl = o.optString("logoUrl"),
                    starredAt = o.optLong("starredAt", System.currentTimeMillis())
                )
            }
        } ?: emptyList()
        return AppBackup(
            playlistUrl = root.optString("playlistUrl", defaults.playlistUrl),
            userAgent = root.optString("userAgent", defaults.userAgent)
                .ifBlank { UserSettings.DEFAULT_USER_AGENT },
            preferHlsForCast = root.optBoolean("preferHlsForCast", defaults.preferHlsForCast),
            useLocalCastProxy = root.optBoolean("useLocalCastProxy", defaults.useLocalCastProxy),
            bufferPreset = BufferPreset.fromKey(root.optString("bufferPreset", null)),
            pipEnabled = root.optBoolean("pipEnabled", defaults.pipEnabled),
            backgroundAudioEnabled = root.optBoolean("backgroundAudioEnabled", defaults.backgroundAudioEnabled),
            selectedRegions = RegionTag.parseCodes(regions),
            starredGroups = groups,
            starredChannels = channels
        )
    }
}
