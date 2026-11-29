package com.winsmediatama.kenari.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

@Entity(tableName = "birds")
data class BirdEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ringId: String,
    val name: String,
    val sex: String,
    val hatchDate: Long?,
    val breed: String,
    val colorMutation: String,
    val origin: String,
    val fatherId: Long?,
    val motherId: Long?,
    val photoUri: String?,
    val notes: String,
    @ColumnInfo(defaultValue = "'INDUKAN'") val category: String = "INDUKAN",
    @ColumnInfo(defaultValue = "''") val cage: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
