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
        LIMIT 10000
        """
    )
    fun observeRawChannelsInGroup(groupName: String, query: String): Flow<List<ChannelItem>>

    @Query(
        """
        SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType, 0 AS isStarred
        FROM channels
        WHERE (:contentType = 'ALL' OR contentType = :contentType)
          AND (
              (:matchAll = 1
                  AND (:a1 = '' OR name LIKE '%' || :a1 || '%' OR groupName LIKE '%' || :a1 || '%')
                  AND (:a2 = '' OR name LIKE '%' || :a2 || '%' OR groupName LIKE '%' || :a2 || '%')
                  AND (:a3 = '' OR name LIKE '%' || :a3 || '%' OR groupName LIKE '%' || :a3 || '%')
                  AND (:a4 = '' OR name LIKE '%' || :a4 || '%' OR groupName LIKE '%' || :a4 || '%')
              )
              OR
              (:matchAll = 0 AND (
                  (:a1 != '' AND (name LIKE '%' || :a1 || '%' OR groupName LIKE '%' || :a1 || '%'))
                  OR (:a2 != '' AND (name LIKE '%' || :a2 || '%' OR groupName LIKE '%' || :a2 || '%'))
                  OR (:a3 != '' AND (name LIKE '%' || :a3 || '%' OR groupName LIKE '%' || :a3 || '%'))
                  OR (:a4 != '' AND (name LIKE '%' || :a4 || '%' OR groupName LIKE '%' || :a4 || '%'))
              ))
          )
          AND (
              :filterByRegion = 0
              OR (:matchNl = 1 AND (
                  groupName LIKE 'NL|%' OR groupName LIKE 'NL:%' OR groupName LIKE 'NL %' OR groupName LIKE 'NL-%' OR groupName LIKE 'NL_%'
                  OR groupName LIKE '%|NL|%' OR groupName LIKE '%|NL:%' OR groupName LIKE '%|NL %' OR groupName LIKE '%| NL%' OR groupName LIKE '%[NL]%' OR groupName LIKE '%(NL)%'
                  OR groupName LIKE '%NETHERLAND%' OR groupName LIKE '%NEDERLAND%' OR groupName LIKE '%HOLLAND%' OR groupName LIKE '%DUTCH%'
                  OR name LIKE 'NL|%' OR name LIKE 'NL:%' OR name LIKE 'NL %' OR name LIKE 'NL-%' OR name LIKE '%[NL]%' OR name LIKE '%(NL)%' OR name LIKE '%|NL%'
                  OR name LIKE '%NETHERLAND%' OR name LIKE '%NEDERLAND%' OR name LIKE '%HOLLAND%' OR name LIKE '%DUTCH%'
              ))
              OR (:matchUk = 1 AND (
                  groupName LIKE 'UK|%' OR groupName LIKE 'UK:%' OR groupName LIKE 'UK %' OR groupName LIKE 'UK-%' OR groupName LIKE 'UK_%'
                  OR groupName LIKE 'GB|%' OR groupName LIKE 'GB:%' OR groupName LIKE 'GB %' OR groupName LIKE 'GB-%' OR groupName LIKE 'GB_%'
                  OR groupName LIKE '%|UK|%' OR groupName LIKE '%|UK:%' OR groupName LIKE '%|UK %' OR groupName LIKE '%| UK%' OR groupName LIKE '%[UK]%' OR groupName LIKE '%(UK)%'
                  OR groupName LIKE '%|GB|%' OR groupName LIKE '%|GB:%' OR groupName LIKE '%|GB %' OR groupName LIKE '%| GB%' OR groupName LIKE '%[GB]%' OR groupName LIKE '%(GB)%'
                  OR groupName LIKE '%UNITED KINGDOM%' OR groupName LIKE '%BRITISH%'
                  OR name LIKE 'UK|%' OR name LIKE 'UK:%' OR name LIKE 'UK %' OR name LIKE 'UK-%' OR name LIKE 'GB|%' OR name LIKE 'GB:%' OR name LIKE 'GB %' OR name LIKE 'GB-%'
                  OR name LIKE '%[UK]%' OR name LIKE '%(UK)%' OR name LIKE '%|UK%' OR name LIKE '%[GB]%' OR name LIKE '%(GB)%' OR name LIKE '%|GB%'
                  OR name LIKE '%UNITED KINGDOM%' OR name LIKE '%BRITISH%'
              ))
              OR (:matchDe = 1 AND (
                  groupName LIKE 'DE|%' OR groupName LIKE 'DE:%' OR groupName LIKE 'DE %' OR groupName LIKE 'DE-%' OR groupName LIKE 'DE_%'
                  OR groupName LIKE '%|DE|%' OR groupName LIKE '%|DE:%' OR groupName LIKE '%|DE %' OR groupName LIKE '%| DE%' OR groupName LIKE '%[DE]%' OR groupName LIKE '%(DE)%'
                  OR groupName LIKE '%GERMAN%' OR groupName LIKE '%DEUTSCH%'
                  OR name LIKE 'DE|%' OR name LIKE 'DE:%' OR name LIKE 'DE %' OR name LIKE 'DE-%' OR name LIKE '%[DE]%' OR name LIKE '%(DE)%' OR name LIKE '%|DE%'
                  OR name LIKE '%GERMAN%' OR name LIKE '%DEUTSCH%'
              ))
              OR (:matchEs = 1 AND (
                  groupName LIKE 'ES|%' OR groupName LIKE 'ES:%' OR groupName LIKE 'ES %' OR groupName LIKE 'ES-%' OR groupName LIKE 'ES_%'
                  OR groupName LIKE '%|ES|%' OR groupName LIKE '%|ES:%' OR groupName LIKE '%|ES %' OR groupName LIKE '%| ES%' OR groupName LIKE '%[ES]%' OR groupName LIKE '%(ES)%'
                  OR groupName LIKE '%SPAIN%' OR groupName LIKE '%SPANISH%' OR groupName LIKE '%ESPANA%' OR groupName LIKE '%ESPAÑA%' OR groupName LIKE '%España%' OR groupName LIKE '%españa%'
                  OR name LIKE 'ES|%' OR name LIKE 'ES:%' OR name LIKE 'ES %' OR name LIKE 'ES-%' OR name LIKE '%[ES]%' OR name LIKE '%(ES)%' OR name LIKE '%|ES%'
                  OR name LIKE '%SPAIN%' OR name LIKE '%SPANISH%' OR name LIKE '%ESPANA%' OR name LIKE '%ESPAÑA%' OR name LIKE '%España%' OR name LIKE '%españa%'
              ))
              OR (:matchPt = 1 AND (
                  groupName LIKE 'PT|%' OR groupName LIKE 'PT:%' OR groupName LIKE 'PT %' OR groupName LIKE 'PT-%' OR groupName LIKE 'PT_%'
                  OR groupName LIKE '%|PT|%' OR groupName LIKE '%|PT:%' OR groupName LIKE '%|PT %' OR groupName LIKE '%| PT%' OR groupName LIKE '%[PT]%' OR groupName LIKE '%(PT)%'
                  OR groupName LIKE '%PORTUG%'
                  OR name LIKE 'PT|%' OR name LIKE 'PT:%' OR name LIKE 'PT %' OR name LIKE 'PT-%' OR name LIKE '%[PT]%' OR name LIKE '%(PT)%' OR name LIKE '%|PT%'
                  OR name LIKE '%PORTUG%'
              ))
          )
        ORDER BY name COLLATE NOCASE ASC
        LIMIT 1500
        """
    )
    fun searchRawChannelsByAnchors(
        contentType: String,
        matchAll: Boolean,
        a1: String,
        a2: String,
        a3: String,
        a4: String,
        filterByRegion: Boolean = false,
        matchNl: Boolean = false,
        matchUk: Boolean = false,
        matchDe: Boolean = false,
        matchEs: Boolean = false,
        matchPt: Boolean = false
    ): Flow<List<ChannelItem>>

    @Query(
        """
        SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType, 0 AS isStarred
        FROM channels
        WHERE (:contentType = 'ALL' OR contentType = :contentType)
          AND (:query = '' OR name LIKE '%' || :query || '%' OR groupName LIKE '%' || :query || '%')
          AND (
              :filterByRegion = 0
              OR (:matchNl = 1 AND (
                  groupName LIKE 'NL|%' OR groupName LIKE 'NL:%' OR groupName LIKE 'NL %' OR groupName LIKE 'NL-%' OR groupName LIKE 'NL_%'
                  OR groupName LIKE '%|NL|%' OR groupName LIKE '%|NL:%' OR groupName LIKE '%|NL %' OR groupName LIKE '%| NL%' OR groupName LIKE '%[NL]%' OR groupName LIKE '%(NL)%'
                  OR groupName LIKE '%NETHERLAND%' OR groupName LIKE '%NEDERLAND%' OR groupName LIKE '%HOLLAND%' OR groupName LIKE '%DUTCH%'
                  OR name LIKE 'NL|%' OR name LIKE 'NL:%' OR name LIKE 'NL %' OR name LIKE 'NL-%' OR name LIKE '%[NL]%' OR name LIKE '%(NL)%' OR name LIKE '%|NL%'
                  OR name LIKE '%NETHERLAND%' OR name LIKE '%NEDERLAND%' OR name LIKE '%HOLLAND%' OR name LIKE '%DUTCH%'
              ))
              OR (:matchUk = 1 AND (
                  groupName LIKE 'UK|%' OR groupName LIKE 'UK:%' OR groupName LIKE 'UK %' OR groupName LIKE 'UK-%' OR groupName LIKE 'UK_%'
                  OR groupName LIKE 'GB|%' OR groupName LIKE 'GB:%' OR groupName LIKE 'GB %' OR groupName LIKE 'GB-%' OR groupName LIKE 'GB_%'
                  OR groupName LIKE '%|UK|%' OR groupName LIKE '%|UK:%' OR groupName LIKE '%|UK %' OR groupName LIKE '%| UK%' OR groupName LIKE '%[UK]%' OR groupName LIKE '%(UK)%'
                  OR groupName LIKE '%|GB|%' OR groupName LIKE '%|GB:%' OR groupName LIKE '%|GB %' OR groupName LIKE '%| GB%' OR groupName LIKE '%[GB]%' OR groupName LIKE '%(GB)%'
                  OR groupName LIKE '%UNITED KINGDOM%' OR groupName LIKE '%BRITISH%'
                  OR name LIKE 'UK|%' OR name LIKE 'UK:%' OR name LIKE 'UK %' OR name LIKE 'UK-%' OR name LIKE 'GB|%' OR name LIKE 'GB:%' OR name LIKE 'GB %' OR name LIKE 'GB-%'
                  OR name LIKE '%[UK]%' OR name LIKE '%(UK)%' OR name LIKE '%|UK%' OR name LIKE '%[GB]%' OR name LIKE '%(GB)%' OR name LIKE '%|GB%'
                  OR name LIKE '%UNITED KINGDOM%' OR name LIKE '%BRITISH%'
              ))
              OR (:matchDe = 1 AND (
                  groupName LIKE 'DE|%' OR groupName LIKE 'DE:%' OR groupName LIKE 'DE %' OR groupName LIKE 'DE-%' OR groupName LIKE 'DE_%'
                  OR groupName LIKE '%|DE|%' OR groupName LIKE '%|DE:%' OR groupName LIKE '%|DE %' OR groupName LIKE '%| DE%' OR groupName LIKE '%[DE]%' OR groupName LIKE '%(DE)%'
                  OR groupName LIKE '%GERMAN%' OR groupName LIKE '%DEUTSCH%'
                  OR name LIKE 'DE|%' OR name LIKE 'DE:%' OR name LIKE 'DE %' OR name LIKE 'DE-%' OR name LIKE '%[DE]%' OR name LIKE '%(DE)%' OR name LIKE '%|DE%'
                  OR name LIKE '%GERMAN%' OR name LIKE '%DEUTSCH%'
              ))
              OR (:matchEs = 1 AND (
                  groupName LIKE 'ES|%' OR groupName LIKE 'ES:%' OR groupName LIKE 'ES %' OR groupName LIKE 'ES-%' OR groupName LIKE 'ES_%'
                  OR groupName LIKE '%|ES|%' OR groupName LIKE '%|ES:%' OR groupName LIKE '%|ES %' OR groupName LIKE '%| ES%' OR groupName LIKE '%[ES]%' OR groupName LIKE '%(ES)%'
                  OR groupName LIKE '%SPAIN%' OR groupName LIKE '%SPANISH%' OR groupName LIKE '%ESPANA%' OR groupName LIKE '%ESPAÑA%' OR groupName LIKE '%España%' OR groupName LIKE '%españa%'
                  OR name LIKE 'ES|%' OR name LIKE 'ES:%' OR name LIKE 'ES %' OR name LIKE 'ES-%' OR name LIKE '%[ES]%' OR name LIKE '%(ES)%' OR name LIKE '%|ES%'
                  OR name LIKE '%SPAIN%' OR name LIKE '%SPANISH%' OR name LIKE '%ESPANA%' OR name LIKE '%ESPAÑA%' OR name LIKE '%España%' OR name LIKE '%españa%'
              ))
              OR (:matchPt = 1 AND (
                  groupName LIKE 'PT|%' OR groupName LIKE 'PT:%' OR groupName LIKE 'PT %' OR groupName LIKE 'PT-%' OR groupName LIKE 'PT_%'
                  OR groupName LIKE '%|PT|%' OR groupName LIKE '%|PT:%' OR groupName LIKE '%|PT %' OR groupName LIKE '%| PT%' OR groupName LIKE '%[PT]%' OR groupName LIKE '%(PT)%'
                  OR groupName LIKE '%PORTUG%'
                  OR name LIKE 'PT|%' OR name LIKE 'PT:%' OR name LIKE 'PT %' OR name LIKE 'PT-%' OR name LIKE '%[PT]%' OR name LIKE '%(PT)%' OR name LIKE '%|PT%'
                  OR name LIKE '%PORTUG%'
              ))
          )
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    fun observeRawAllChannels(
        contentType: String,
        query: String,
        limit: Int,
        filterByRegion: Boolean = false,
        matchNl: Boolean = false,
        matchUk: Boolean = false,
        matchDe: Boolean = false,
        matchEs: Boolean = false,
        matchPt: Boolean = false
    ): Flow<List<ChannelItem>>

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
