package com.lifedashboard.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import com.lifedashboard.core.report.PdfReportWriter
import com.lifedashboard.domain.history.DaySummary
import com.lifedashboard.domain.report.MonthReport
import com.lifedashboard.domain.report.ReportTargets
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.YearMonth

/** Dibuja la página del informe. Con HALO_SHOTS guarda una imagen para revisarlo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class MonthReportPdfTest {

    @Test fun informe() {
        val month = YearMonth.of(2026, 11)
        val days = (1..30).map { d ->
            DaySummary(
                date = month.atDay(d),
                steps = 6000 + (d * 397) % 6000,
                sleepHours = 6.4f + (d % 5) * 0.45f,
                sleepDeepHours = 1.2f, sleepRemHours = 1.6f,
                intakeKcal = 1850f + (d % 7) * 60f, proteinG = 110f + d % 30, carbsG = 200f, fatG = 65f,
                expenditureKcal = 2300f, intakeComplete = d % 6 != 0,
                weightKg = if (d % 3 == 1) 82f - d * 0.05f + (d % 4) * 0.2f else null,
                trained = d % 3 == 0, workoutMinutes = if (d % 3 == 0) 55 else 0,
                restingHr = 58, mood = 3 + d % 3, dayScore = 60 + d % 30,
            )
        }
        val t = ReportTargets(10000, 7.5f, 2000f, 130f, 3, 76f)
        val stats = MonthReport.build(month, days, t)
        // Robolectric no implementa PdfDocument: se prueba el dibujo de la página, que es lo mismo
        val bmp = Bitmap.createBitmap(595 * 2, 842 * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.scale(2f, 2f)
        PdfReportWriter.draw(c, stats, t, "Jaime")
        assertTrue(stats.daysWithData == 30)
        System.getenv("HALO_SHOTS")?.let { dir ->
            File(dir).mkdirs()
            File(dir, "informe_pdf.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
