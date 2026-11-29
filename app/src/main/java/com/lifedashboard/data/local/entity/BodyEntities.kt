package com.lifedashboard.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Medidas corporales en cm (0 = no medido). */
@Entity(tableName = "body_measurements", indices = [Index(value = ["dateMillis"])])
data class BodyMeasurementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateMillis: Long,
    val waistCm: Float = 0f,
    val hipCm: Float = 0f,
    val chestCm: Float = 0f,
    val armCm: Float = 0f,
    val thighCm: Float = 0f,
    val note: String = "",
)

/** Foto de progreso: el archivo vive en la carpeta privada de la app. */
@Entity(tableName = "progress_photos", indices = [Index(value = ["dateMillis"])])
data class ProgressPhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateMillis: Long,
    val fileName: String,
    val note: String = "",
)
