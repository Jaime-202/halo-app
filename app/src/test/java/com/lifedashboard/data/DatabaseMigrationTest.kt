package com.lifedashboard.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.lifedashboard.app.di.DatabaseModule
import com.lifedashboard.data.local.database.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Cada versión publicada de la base de datos debe llegar a la actual sin perder datos
 * y con exactamente el esquema que espera la app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DatabaseMigrationTest {

    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private fun seedV8(legacyV9: Boolean = false) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs(); path.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(path, null)
        val schema = javaClass.classLoader!!.getResource("db_v8_schema.sql").readText()
        schema.split(";\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { db.execSQL(it) }
        db.execSQL("INSERT INTO meals (dateMillis, mealType, name, brand, grams, calories, protein, carbs, fat, notes, imageUrl, createdAt) VALUES (1, 'COMIDA', 'Pollo', 'Básico', 200.0, 330.0, 40.0, 0.0, 8.0, '', NULL, 1)")
        db.execSQL("INSERT INTO weight_entries (dateMillis, weightKg, note) VALUES (1, 78.5, NULL)")
        db.execSQL("INSERT INTO health_data VALUES (1, 8000, 6000.0, 400.0, 7.5, 1.2, 1.6, 1)")
        if (legacyV9) {
            db.execSQL("ALTER TABLE `meals` ADD COLUMN `isFavorite` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX `index_meals_isFavorite` ON `meals` (`isFavorite`)")
            db.version = 9
        } else db.version = 8
        db.close()
    }

    /** Versión actual = el esquema exportado más alto (app/schemas). */
    private fun current() = ApplicationProvider.getApplicationContext<android.content.Context>().assets
        .list(AppDatabase::class.java.name)!!.mapNotNull { it.removeSuffix(".json").toIntOrNull() }.max()

    @Test fun lasMigracionesLleganALaVersionActual() {
        assertEquals("Falta una migración hasta la versión actual", current(), DatabaseModule.ALL_MIGRATIONS.last().endVersion)
        DatabaseModule.ALL_MIGRATIONS.toList().zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
    }

    @Test fun desdeV8SeConservanLosDatos() {
        seedV8()
        val db = helper.runMigrationsAndValidate(name, current(), true, *DatabaseModule.ALL_MIGRATIONS)
        db.query("SELECT name, calories FROM meals").use { c -> c.moveToFirst(); assertEquals("Pollo", c.getString(0)); assertEquals(330.0, c.getDouble(1), 0.01) }
        db.query("SELECT weightKg FROM weight_entries").use { c -> c.moveToFirst(); assertEquals(78.5, c.getDouble(0), 0.01) }
        db.query("SELECT steps FROM health_data").use { c -> c.moveToFirst(); assertEquals(8000, c.getInt(0)) }
    }

    @Test fun desdeV9AntiguaSeConservanLasComidas() {
        seedV8(legacyV9 = true)
        val db = helper.runMigrationsAndValidate(name, current(), true, *DatabaseModule.ALL_MIGRATIONS.filter { it.startVersion >= 9 }.toTypedArray())
        db.query("SELECT COUNT(*) FROM meals").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
    }

    @Test fun desdeV13ConComidasYRecordatorios() {
        helper.createDatabase(name, 13).apply {
            execSQL("INSERT INTO meals (dateMillis, mealType, name, brand, grams, calories, protein, carbs, fat, notes, imageUrl, fiber, sugar, salt, createdAt) VALUES (1, 'CENA', 'Tortilla', '', 150.0, 250.0, 15.0, 5.0, 18.0, '', NULL, 0, 0, 0, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, current(), true, *DatabaseModule.ALL_MIGRATIONS.filter { it.startVersion >= 13 }.toTypedArray())
        db.query("SELECT name FROM meals").use { c -> c.moveToFirst(); assertEquals("Tortilla", c.getString(0)) }
        db.query("SELECT COUNT(*) FROM recipes").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test fun desdeV14ConservaSaludYAnadeHorasDeSueno() {
        helper.createDatabase(name, 14).apply {
            execSQL("INSERT INTO health_data (dateMillis, steps, distanceMeters, activeCalories, sleepHours, sleepDeepHours, sleepRemHours, restingHeartRate, hrvMs, syncedAt) VALUES (1, 9000, 7000.0, 300.0, 7.5, 1.2, 1.6, 55, 40.0, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, current(), true, *DatabaseModule.ALL_MIGRATIONS.filter { it.startVersion >= 14 }.toTypedArray())
        db.query("SELECT steps, sleepStartMillis FROM health_data").use { c -> c.moveToFirst(); assertEquals(9000, c.getInt(0)); assertEquals(0L, c.getLong(1)) }
    }
}
