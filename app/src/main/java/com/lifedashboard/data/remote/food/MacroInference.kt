package com.lifedashboard.data.remote.food

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Estimación de macros cuando un producto llega sin ellos (por el nombre del alimento). */
internal object MacroInference {
        fun inferMacrosIfZero(
            name: String,
            rawKcal: Float,
            rawP: Float,
            rawC: Float,
            rawF: Float,
            rawAlcohol: Float = 0f
        ): QuadrupleCalories {
            val lower = name.lowercase(Locale.ROOT)

            // Agua mineral / soda / sifón: 0 kcal es legítimo
            if (lower.contains("agua mineral") || lower.contains("agua de soda") ||
                lower.contains("bezoya") || lower.contains("solan") || lower.contains("solán") ||
                lower.contains("font vella") || lower.contains("lanjaron") || lower.contains("lanjarón") ||
                (lower.startsWith("agua ") && !lower.contains("coco") && !lower.contains("sabor"))
            ) {
                return QuadrupleCalories(0f, 0f, 0f, 0f)
            }

            // Bebidas zero / refrescos zero
            if (lower.contains("zero") || lower.contains("0% azucar") || lower.contains("0% azúcar") || lower.contains("light")) {
                if (lower.contains("coca-cola") || lower.contains("cola") || lower.contains("fanta") ||
                    lower.contains("sprite") || lower.contains("pepsi") || lower.contains("gaseosa") ||
                    lower.contains("aquarius zero") || lower.contains("monster zero")
                ) {
                    return QuadrupleCalories(1f, 0f, 0.2f, 0f)
                }
            }

            // Si ya tiene calorías válidas (> 0) y macros
            if (rawKcal > 0f) {
                return QuadrupleCalories(rawKcal, rawP, rawC, rawF)
            }

            // Si no tiene calorías pero tiene macros:
            if (rawP > 0f || rawC > 0f || rawF > 0f || rawAlcohol > 0f) {
                val computed = (rawP * 4f) + (rawC * 4f) + (rawF * 9f) + (rawAlcohol * 7f)
                if (computed > 0f) {
                    return QuadrupleCalories(computed, rawP, rawC, rawF)
                }
            }

            // Inferencia contextual por categoría alimentaria:
            return when {
                // Cervezas (con y sin alcohol)
                lower.contains("cerveza") || lower.contains("shandy") || lower.contains("radler") ||
                lower.contains("mahou") || lower.contains("heineken") || lower.contains("estrella") ||
                lower.contains("san miguel") || lower.contains("cruzcampo") || lower.contains("steinburg") ||
                lower.contains("ramblers") || lower.contains("birra") -> {
                    when {
                        lower.contains("0,0") || lower.contains("0.0") || lower.contains("sin alcohol") || lower.contains("cero") ->
                            QuadrupleCalories(24f, 0.3f, 5.2f, 0f)
                        lower.contains("radler") || lower.contains("limon") || lower.contains("limón") ->
                            QuadrupleCalories(35f, 0.2f, 6.2f, 0f)
                        lower.contains("tostada") || lower.contains("especial") ->
                            QuadrupleCalories(48f, 0.5f, 3.8f, 0f)
                        else ->
                            QuadrupleCalories(43f, 0.5f, 3.5f, 0f)
                    }
                }

                // Vinos
                lower.contains("vino") ->
                    QuadrupleCalories(75f, 0.1f, 2.5f, 0f)

                // Cafés
                lower.contains("cafe") || lower.contains("café") -> {
                    when {
                        lower.contains("leche") -> QuadrupleCalories(55f, 3.2f, 5.0f, 2.4f)
                        lower.contains("cortado") -> QuadrupleCalories(38f, 2.2f, 3.5f, 1.6f)
                        else -> QuadrupleCalories(2f, 0.2f, 0.3f, 0f) // Café solo espresso o americano
                    }
                }

                // Leche
                lower.contains("leche") || lower.contains("lactea") || lower.contains("láctea") -> {
                    when {
                        lower.contains("semi") -> QuadrupleCalories(46f, 3.2f, 4.8f, 1.6f)
                        lower.contains("desnatada") || lower.contains("0%") -> QuadrupleCalories(35f, 3.3f, 4.9f, 0.2f)
                        lower.contains("entera") -> QuadrupleCalories(63f, 3.1f, 4.7f, 3.6f)
                        else -> QuadrupleCalories(46f, 3.2f, 4.8f, 1.6f)
                    }
                }

                // Salsas
                lower.contains("salsa") || lower.contains("mayonesa") || lower.contains("alioli") ||
                lower.contains("allioli") || lower.contains("ketchup") || lower.contains("kétchup") || lower.contains("mostaza") -> {
                    when {
                        lower.contains("mayonesa") || lower.contains("alioli") || lower.contains("allioli") ->
                            QuadrupleCalories(645f, 1.1f, 2.5f, 71f)
                        lower.contains("barbacoa") ->
                            QuadrupleCalories(135f, 1.2f, 30f, 0.4f)
                        lower.contains("burger") ->
                            QuadrupleCalories(290f, 1.1f, 12f, 26f)
                        lower.contains("cesar") || lower.contains("césar") ->
                            QuadrupleCalories(295f, 1.5f, 6.5f, 30f)
                        lower.contains("pesto") ->
                            QuadrupleCalories(460f, 5.2f, 6.0f, 47f)
                        lower.contains("tomate") ->
                            QuadrupleCalories(65f, 1.8f, 7.5f, 3.0f)
                        lower.contains("soja") ->
                            QuadrupleCalories(65f, 8.5f, 7.5f, 0.1f)
                        lower.contains("ketchup") || lower.contains("kétchup") ->
                            QuadrupleCalories(110f, 1.2f, 25f, 0.2f)
                        lower.contains("mostaza") ->
                            QuadrupleCalories(90f, 5.0f, 5.0f, 5.0f)
                        else ->
                            QuadrupleCalories(150f, 1.5f, 12f, 10.5f)
                    }
                }

                // Salmón
                lower.contains("salmon") || lower.contains("salmón") -> {
                    if (lower.contains("ahumado") || lower.contains("marinado") || lower.contains("taquitos")) {
                        QuadrupleCalories(192f, 22f, 0.5f, 11.5f)
                    } else {
                        QuadrupleCalories(208f, 20f, 0f, 13.5f)
                    }
                }

                // Ensaladilla
                lower.contains("ensaladilla") ->
                    QuadrupleCalories(185f, 4.5f, 14f, 12f)

                // Frutos secos
                lower.contains("pistacho") || lower.contains("cacahuete") || lower.contains("almendra") ||
                lower.contains("nuez") || lower.contains("anacardo") || lower.contains("pipas") || lower.contains("piñones") ->
                    QuadrupleCalories(600f, 20f, 15f, 50f)

                // Panes
                lower.contains("pan") || lower.contains("tostada") || lower.contains("bocadillo") ->
                    QuadrupleCalories(250f, 9f, 48f, 2f)

                // Yogures
                lower.contains("yogur") || lower.contains("yogurt") ->
                    QuadrupleCalories(65f, 4.5f, 4.8f, 3.2f)

                // Carnes
                lower.contains("pollo") || lower.contains("pavo") ->
                    QuadrupleCalories(120f, 22f, 0f, 3.5f)
                lower.contains("ternera") || lower.contains("carne") || lower.contains("hamburguesa") ->
                    QuadrupleCalories(210f, 20f, 0.5f, 14f)

                // Arroz / Pasta
                lower.contains("arroz") || lower.contains("pasta") || lower.contains("macarron") || lower.contains("espagueti") ->
                    QuadrupleCalories(135f, 3.5f, 28f, 0.8f)

                // Frutas
                lower.contains("manzana") || lower.contains("platano") || lower.contains("plátano") || lower.contains("naranja") ->
                    QuadrupleCalories(60f, 0.8f, 14f, 0.2f)

                // Verduras
                lower.contains("ensalada") || lower.contains("tomate") || lower.contains("lechuga") || lower.contains("brocoli") ->
                    QuadrupleCalories(25f, 1.5f, 4.0f, 0.3f)

                // Default
                else ->
                    QuadrupleCalories(50f, 2f, 8f, 1f)
            }
        }
}
