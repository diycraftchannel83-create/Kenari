package com.winsmediatama.kenari.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BreedingAlarmDao {
    @Query("SELECT * FROM breeding_alarms ORDER BY eggDate DESC")
    fun observeAll(): Flow<List<BreedingAlarmEntity>>
    @Query("DELETE FROM breeding_alarms")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(alarms: List<BreedingAlarmEntity>)

    @Insert
    suspend fun insert(alarm: BreedingAlarmEntity): Long
    @Update
    suspend fun update(alarm: BreedingAlarmEntity)
    @Delete
    suspend fun delete(alarm: BreedingAlarmEntity)
}
