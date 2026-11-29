package com.lifedashboard.app.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.lifedashboard.data.local.dao.*
import com.lifedashboard.data.local.database.AppDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            try {
                db.execSQL("ALTER TABLE `health_data` DROP COLUMN `avgHeartRate`")
                db.execSQL("ALTER TABLE `health_data` DROP COLUMN `minHeartRate`")
                db.execSQL("ALTER TABLE `health_data` DROP COLUMN `maxHeartRate`")
            } catch (_: Exception) {
                // Ignore if SQLite version doesn't support DROP COLUMN or already migrated
            }
        }
    }

    private val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS `meals` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `dateMillis` INTEGER NOT NULL,
                    `mealType` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `brand` TEXT NOT NULL,
                    `grams` REAL NOT NULL,
                    `calories` REAL NOT NULL,
                    `protein` REAL NOT NULL,
                    `carbs` REAL NOT NULL,
                    `fat` REAL NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meals_dateMillis` ON `meals` (`dateMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meals_mealType` ON `meals` (`mealType`)")
        }
    }

    private val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `imageUrl` TEXT DEFAULT NULL")
        }
    }

    private val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS `reminders` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `daysOfWeek` TEXT NOT NULL,
                    `timeOfDay` TEXT NOT NULL,
                    `iconEmoji` TEXT NOT NULL,
                    `isEnabled` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS `reminder_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `reminderId` INTEGER NOT NULL,
                    `dateMillis` INTEGER NOT NULL,
                    `isCompleted` INTEGER NOT NULL,
                    `completedAt` INTEGER NOT NULL
                )
            """.trimIndent())
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reminder_logs_reminderId_dateMillis` ON `reminder_logs` (`reminderId`, `dateMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminder_logs_dateMillis` ON `reminder_logs` (`dateMillis`)")
        }
    }

    /** v9: fibra, azúcar y sal en comidas; favoritos y comidas guardadas. */
    private val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `fiber` REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `sugar` REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `salt` REAL NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS `favorite_foods` (`key` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, `caloriesPer100g` REAL NOT NULL, `proteinPer100g` REAL NOT NULL, `carbsPer100g` REAL NOT NULL, `fatPer100g` REAL NOT NULL, `fiberPer100g` REAL NOT NULL, `sugarPer100g` REAL NOT NULL, `saltPer100g` REAL NOT NULL, `servingSizeGrams` REAL NOT NULL, `servingDescription` TEXT NOT NULL, `imageUrl` TEXT, `barcode` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
            db.execSQL("CREATE TABLE IF NOT EXISTS `saved_meals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `itemsJson` TEXT NOT NULL, `totalCalories` REAL NOT NULL, `createdAt` INTEGER NOT NULL)")
        }
    }

    /**
     * Algunas instalaciones antiguas llegaron a la v9 con otro esquema: `meals` con
     * `isFavorite` (y su índice) en lugar de fibra, azúcar y sal, y sin `favorite_foods`
     * ni `saved_meals`. Se deja todo como lo crea [MIGRATION_8_9] sin perder comidas.
     */
    internal fun repairLegacyV9(db: SupportSQLiteDatabase) {
        val columns = mutableSetOf<String>()
        db.query("PRAGMA table_info(`meals`)").use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) columns += c.getString(nameIdx)
        }
        if ("fiber" !in columns) {
            db.execSQL("CREATE TABLE `meals_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateMillis` INTEGER NOT NULL, `mealType` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, `grams` REAL NOT NULL, `calories` REAL NOT NULL, `protein` REAL NOT NULL, `carbs` REAL NOT NULL, `fat` REAL NOT NULL, `notes` TEXT NOT NULL, `imageUrl` TEXT, `createdAt` INTEGER NOT NULL, `fiber` REAL NOT NULL DEFAULT 0, `sugar` REAL NOT NULL DEFAULT 0, `salt` REAL NOT NULL DEFAULT 0)")
            db.execSQL("INSERT INTO `meals_new` (`id`, `dateMillis`, `mealType`, `name`, `brand`, `grams`, `calories`, `protein`, `carbs`, `fat`, `notes`, `imageUrl`, `createdAt`) SELECT `id`, `dateMillis`, `mealType`, `name`, `brand`, `grams`, `calories`, `protein`, `carbs`, `fat`, `notes`, `imageUrl`, `createdAt` FROM `meals`")
            db.execSQL("DROP TABLE `meals`")
            db.execSQL("ALTER TABLE `meals_new` RENAME TO `meals`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meals_dateMillis` ON `meals` (`dateMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_meals_mealType` ON `meals` (`mealType`)")
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS `favorite_foods` (`key` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, `caloriesPer100g` REAL NOT NULL, `proteinPer100g` REAL NOT NULL, `carbsPer100g` REAL NOT NULL, `fatPer100g` REAL NOT NULL, `fiberPer100g` REAL NOT NULL, `sugarPer100g` REAL NOT NULL, `saltPer100g` REAL NOT NULL, `servingSizeGrams` REAL NOT NULL, `servingDescription` TEXT NOT NULL, `imageUrl` TEXT, `barcode` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `saved_meals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `itemsJson` TEXT NOT NULL, `totalCalories` REAL NOT NULL, `createdAt` INTEGER NOT NULL)")
    }

    /** v10: pulso en reposo y variabilidad cardiaca para la recuperación. */
    private val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            repairLegacyV9(db)
            db.execSQL("ALTER TABLE `health_data` ADD COLUMN `restingHeartRate` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `health_data` ADD COLUMN `hrvMs` REAL NOT NULL DEFAULT 0")
        }
    }

    /** v11: hora, calorías y pulso de cada sesión de entreno. */
    private val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `startMillis` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `endMillis` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `activeKcal` REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `avgHeartRate` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `workout_sessions` ADD COLUMN `maxHeartRate` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** v12: ánimo y energía diarios. */
    private val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `mood_entries` (`dateMillis` INTEGER NOT NULL, `mood` INTEGER NOT NULL, `energy` INTEGER NOT NULL, `note` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`dateMillis`))")
        }
    }

    /** v13: se eliminan los logros antiguos (los sustituyen rachas y calendario). */
    private val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TABLE IF EXISTS `achievements`")
        }
    }

    /** v14: alimentos propios, recetas, plan semanal, lista de la compra y productos escaneados. */
    private val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `custom_foods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, `caloriesPer100g` REAL NOT NULL, `proteinPer100g` REAL NOT NULL, `carbsPer100g` REAL NOT NULL, `fatPer100g` REAL NOT NULL, `fiberPer100g` REAL NOT NULL, `sugarPer100g` REAL NOT NULL, `saltPer100g` REAL NOT NULL, `servingSizeGrams` REAL NOT NULL, `servingDescription` TEXT NOT NULL, `barcode` TEXT, `createdAt` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `recipes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `servings` INTEGER NOT NULL, `ingredientsJson` TEXT NOT NULL, `totalGrams` REAL NOT NULL, `totalCalories` REAL NOT NULL, `totalProtein` REAL NOT NULL, `totalCarbs` REAL NOT NULL, `totalFat` REAL NOT NULL, `totalFiber` REAL NOT NULL, `totalSugar` REAL NOT NULL, `totalSalt` REAL NOT NULL, `createdAt` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `plan_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateMillis` INTEGER NOT NULL, `mealType` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, `grams` REAL NOT NULL, `calories` REAL NOT NULL, `protein` REAL NOT NULL, `carbs` REAL NOT NULL, `fat` REAL NOT NULL, `fiber` REAL NOT NULL, `sugar` REAL NOT NULL, `salt` REAL NOT NULL, `imageUrl` TEXT, `ingredientsJson` TEXT, `createdAt` INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_items_dateMillis` ON `plan_items` (`dateMillis`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `shopping_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `detail` TEXT NOT NULL, `grams` REAL NOT NULL, `checked` INTEGER NOT NULL, `manual` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `product_cache` (`barcode` TEXT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT NOT NULL, `caloriesPer100g` REAL NOT NULL, `proteinPer100g` REAL NOT NULL, `carbsPer100g` REAL NOT NULL, `fatPer100g` REAL NOT NULL, `fiberPer100g` REAL NOT NULL, `sugarPer100g` REAL NOT NULL, `saltPer100g` REAL NOT NULL, `servingSizeGrams` REAL NOT NULL, `servingDescription` TEXT NOT NULL, `imageUrl` TEXT, `nutriScore` TEXT, `novaGroup` INTEGER, `cachedAt` INTEGER NOT NULL, PRIMARY KEY(`barcode`))")
        }
    }

    /** v15: medidas, fotos de progreso y horas de dormir y despertar. */
    private val MIGRATION_14_15 = object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `health_data` ADD COLUMN `sleepStartMillis` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `health_data` ADD COLUMN `sleepEndMillis` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS `body_measurements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateMillis` INTEGER NOT NULL, `waistCm` REAL NOT NULL, `hipCm` REAL NOT NULL, `chestCm` REAL NOT NULL, `armCm` REAL NOT NULL, `thighCm` REAL NOT NULL, `note` TEXT NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_body_measurements_dateMillis` ON `body_measurements` (`dateMillis`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `progress_photos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateMillis` INTEGER NOT NULL, `fileName` TEXT NOT NULL, `note` TEXT NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_progress_photos_dateMillis` ON `progress_photos` (`dateMillis`)")
        }
    }

    /** Todas las migraciones, en orden. Las pruebas comprueban que llegan a la versión actual. */
    val ALL_MIGRATIONS: Array<Migration> = arrayOf(
        MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
        MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15,
    )

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "life_dashboard.db"
        )
            .addMigrations(*ALL_MIGRATIONS)
            // Solo se borra si la base de datos es de antes de la v4 (no hay camino de
            // migración). Nunca en silencio para versiones posteriores: si faltara una
            // migración, las pruebas lo detectan antes de publicar.
            .fallbackToDestructiveMigrationFrom(1, 2, 3)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides fun provideHealthDao(db: AppDatabase): HealthDao = db.healthDao()
    @Provides fun provideWorkoutDao(db: AppDatabase): WorkoutDao = db.workoutDao()
    @Provides fun provideCalendarEventDao(db: AppDatabase): CalendarEventDao = db.calendarEventDao()
    @Provides fun provideWaterIntakeDao(db: AppDatabase): WaterIntakeDao = db.waterIntakeDao()
    @Provides fun provideWeightDao(db: AppDatabase): WeightDao = db.weightDao()
    @Provides fun provideMealDao(db: AppDatabase): MealDao = db.mealDao()
    @Provides fun provideReminderDao(db: AppDatabase): ReminderDao = db.reminderDao()
    @Provides fun provideFoodLibraryDao(db: AppDatabase): FoodLibraryDao = db.foodLibraryDao()
    @Provides fun provideMoodDao(db: AppDatabase): MoodDao = db.moodDao()
    @Provides fun providePlanningDao(db: AppDatabase): PlanningDao = db.planningDao()
    @Provides fun provideBodyDao(db: AppDatabase): BodyDao = db.bodyDao()
}
