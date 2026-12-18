package com.streamcast.iptv.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class RawGroupRow(
    val name: String,
    val channelCount: Int
)

@Dao
interface IptvDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels")
    suspend fun clearChannels()

    @Query("SELECT COUNT(*) FROM channels")
    fun observeTotalChannelCount(): Flow<Int>

    /**
     * Stable alphabetical ordering so starring a group never causes it to jump/disappear
     * from the user's current scroll position. Star state is merged in-memory in <1ms.
     */
    @Query(
        """
        SELECT groupName AS name, COUNT(*) AS channelCount
        FROM channels
        WHERE (:contentType = 'ALL' OR contentType = :contentType)
          AND (:query = '' OR groupName LIKE '%' || :query || '%')
        GROUP BY groupName
        ORDER BY groupName COLLATE NOCASE ASC
        """
    )
    fun observeRawGroups(
        contentType: String,
        query: String
    ): Flow<List<RawGroupRow>>

    @Query("SELECT groupName FROM starred_groups ORDER BY starredAt DESC")
    fun observeStarredGroupNames(): Flow<List<String>>

    @Query("SELECT streamUrl FROM starred_channels ORDER BY starredAt DESC")
    fun observeStarredChannelUrls(): Flow<List<String>>

    @Query(
        """
        SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType, 0 AS isStarred
        FROM channels
        WHERE groupName = :groupName
          AND (:query = '' OR name LIKE '%' || :query || '%')
        ORDER BY id ASC
        LIMIT 1000
        """
    )
    fun observeRawChannelsInGroup(groupName: String, query: String): Flow<List<ChannelItem>>

    @Query(
        """
        SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType, 0 AS isStarred
        FROM channels
        WHERE (:contentType = 'ALL' OR contentType = :contentType)
          AND (name LIKE '%' || :query || '%' OR groupName LIKE '%' || :query || '%')
        ORDER BY name COLLATE NOCASE ASC
        LIMIT 250
        """
    )
    fun searchRawChannelsGlobal(contentType: String, query: String): Flow<List<ChannelItem>>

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

    @Query(
        """
        SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType, 0 AS isStarred
        FROM channels
        WHERE groupName IN (:groupNames)
        ORDER BY id ASC
        """
    )
    fun observeRawChannelsInGroups(groupNames: List<String>): Flow<List<ChannelItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starGroup(entity: StarredGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starGroups(entities: List<StarredGroupEntity>)

    @Query("DELETE FROM starred_groups WHERE groupName = :groupName")
    suspend fun unstarGroup(groupName: String)

    @Query("SELECT EXISTS(SELECT 1 FROM starred_groups WHERE groupName = :groupName)")
    suspend fun isGroupStarred(groupName: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starChannel(entity: StarredChannelEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun starChannels(entities: List<StarredChannelEntity>)

    @Query("DELETE FROM starred_channels WHERE streamUrl = :streamUrl")
    suspend fun unstarChannel(streamUrl: String)

    @Query("SELECT EXISTS(SELECT 1 FROM starred_channels WHERE streamUrl = :streamUrl)")
    suspend fun isChannelStarred(streamUrl: String): Boolean
}
