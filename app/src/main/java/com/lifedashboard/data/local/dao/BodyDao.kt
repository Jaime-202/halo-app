package com.lifedashboard.data.local.dao

import androidx.room.*
import com.lifedashboard.data.local.entity.BodyMeasurementEntity
import com.lifedashboard.data.local.entity.ProgressPhotoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BodyDao {
    @Query("SELECT * FROM body_measurements ORDER BY dateMillis DESC")
    fun observeMeasurements(): Flow<List<BodyMeasurementEntity>>
    @Upsert suspend fun upsertMeasurement(m: BodyMeasurementEntity): Long
    @Query("DELETE FROM body_measurements WHERE id = :id") suspend fun deleteMeasurement(id: Long)

    @Query("SELECT * FROM progress_photos ORDER BY dateMillis DESC")
    fun observePhotos(): Flow<List<ProgressPhotoEntity>>
    @Insert suspend fun insertPhoto(p: ProgressPhotoEntity): Long
    @Query("DELETE FROM progress_photos WHERE id = :id") suspend fun deletePhoto(id: Long)
}
