package com.winsmediatama.kenari.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "breeding_alarms")
data class BreedingAlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eggDate: Long,
    val fatherId: Long,
    val motherId: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val hatchDate: Long get() = eggDate + 14L * 24 * 60 * 60 * 1000
}
