package com.streamcast.iptv.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["groupName"]),
        Index(value = ["name"]),
        Index(value = ["contentType"]),
        Index(value = ["streamUrl"])
    ]
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val groupName: String,
    val logoUrl: String,
    val streamUrl: String,
    val tvgId: String,
    val contentType: String // "LIVE", "MOVIE", "SERIES"
)

@Entity(tableName = "starred_groups")
data class StarredGroupEntity(
    @PrimaryKey val groupName: String,
    val starredAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "starred_channels")
data class StarredChannelEntity(
    @PrimaryKey val streamUrl: String,
    val name: String,
    val groupName: String,
    val logoUrl: String,
    val starredAt: Long = System.currentTimeMillis()
)

data class GroupSummary(
    val name: String,
    val channelCount: Int,
    val isStarred: Boolean
)

data class ChannelItem(
    val id: Long,
    val name: String,
    val groupName: String,
    val logoUrl: String,
    val streamUrl: String,
    val tvgId: String,
    val contentType: String,
    val isStarred: Boolean
)
