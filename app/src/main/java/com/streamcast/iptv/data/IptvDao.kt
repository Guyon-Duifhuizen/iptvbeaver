package com.streamcast.iptv.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IptvDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    suspend fun clearChannels()

    @Query("SELECT COUNT(*) FROM channels")
    fun observeTotalChannelCount(): Flow<Int>

    @Query(
        """
        SELECT c.groupName AS name,
               COUNT(*) AS channelCount,
               CASE WHEN sg.groupName IS NOT NULL THEN 1 ELSE 0 END AS isStarred
        FROM channels c
        LEFT JOIN starred_groups sg ON c.groupName = sg.groupName
        WHERE (:contentType = 'ALL' OR c.contentType = :contentType)
          AND (:onlyStarred = 0 OR sg.groupName IS NOT NULL)
          AND (:query = '' OR c.groupName LIKE '%' || :query || '%')
        GROUP BY c.groupName
        ORDER BY isStarred DESC, c.groupName COLLATE NOCASE ASC
        """
    )
    fun observeGroups(
        contentType: String,
        onlyStarred: Boolean,
        query: String
    ): Flow<List<GroupSummary>>

    @Query(
        """
        SELECT c.id, c.name, c.groupName, c.logoUrl, c.streamUrl, c.tvgId, c.contentType,
               CASE WHEN sc.streamUrl IS NOT NULL THEN 1 ELSE 0 END AS isStarred
        FROM channels c
        LEFT JOIN starred_channels sc ON c.streamUrl = sc.streamUrl
        WHERE c.groupName = :groupName
          AND (:query = '' OR c.name LIKE '%' || :query || '%')
        ORDER BY isStarred DESC, c.id ASC
        LIMIT 1000
        """
    )
    fun observeChannelsInGroup(groupName: String, query: String): Flow<List<ChannelItem>>

    @Query(
        """
        SELECT c.id, c.name, c.groupName, c.logoUrl, c.streamUrl, c.tvgId, c.contentType,
               CASE WHEN sc.streamUrl IS NOT NULL THEN 1 ELSE 0 END AS isStarred
        FROM channels c
        LEFT JOIN starred_channels sc ON c.streamUrl = sc.streamUrl
        WHERE (:contentType = 'ALL' OR c.contentType = :contentType)
          AND (c.name LIKE '%' || :query || '%' OR c.groupName LIKE '%' || :query || '%')
        ORDER BY isStarred DESC, c.name COLLATE NOCASE ASC
        LIMIT 250
        """
    )
    fun searchChannelsGlobal(contentType: String, query: String): Flow<List<ChannelItem>>

    @Query(
        """
        SELECT COALESCE(c.id, 0) AS id,
               sc.name AS name,
               sc.groupName AS groupName,
               sc.logoUrl AS logoUrl,
               sc.streamUrl AS streamUrl,
               COALESCE(c.tvgId, '') AS tvgId,
               COALESCE(c.contentType, 'LIVE') AS contentType,
               1 AS isStarred
        FROM starred_channels sc
        LEFT JOIN channels c ON c.streamUrl = sc.streamUrl
        WHERE (:query = '' OR sc.name LIKE '%' || :query || '%' OR sc.groupName LIKE '%' || :query || '%')
        GROUP BY sc.streamUrl
        ORDER BY sc.starredAt DESC
        """
    )
    fun observeStarredChannels(query: String): Flow<List<ChannelItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starGroup(entity: StarredGroupEntity)

    @Query("DELETE FROM starred_groups WHERE groupName = :groupName")
    suspend fun unstarGroup(groupName: String)

    @Query("SELECT EXISTS(SELECT 1 FROM starred_groups WHERE groupName = :groupName)")
    suspend fun isGroupStarred(groupName: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starChannel(entity: StarredChannelEntity)

    @Query("DELETE FROM starred_channels WHERE streamUrl = :streamUrl")
    suspend fun unstarChannel(streamUrl: String)

    @Query("SELECT EXISTS(SELECT 1 FROM starred_channels WHERE streamUrl = :streamUrl)")
    suspend fun isChannelStarred(streamUrl: String): Boolean
}
