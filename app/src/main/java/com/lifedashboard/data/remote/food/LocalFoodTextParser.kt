package com.lifedashboard.data.remote.food

import android.graphics.Bitmap
import android.util.Log
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.generationConfig
import com.lifedashboard.BuildConfig
import com.lifedashboard.data.remote.gemini.GeminiModelManager
import com.lifedashboard.data.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.regex.Pattern
import javax.inject.Inject
import javax.inject.Singleton

/** Reconoce alimentos, cantidades y macros en un texto en español, sin conexión (Describir, Voz). */
internal object LocalFoodTextParser {
    /**
     * Motor NLP local avanzado para reconocer alimentos en español, cantidades y macros de forma offline.
     */
    fun parse(text: String): List<DetectedFoodItem> {
        val lower = text.lowercase(Locale.ROOT)
        val items = mutableListOf<DetectedFoodItem>()

        // 1. Extraer multiplicadores de cantidad (ej: "2 huevos", "150g de pollo", "un plato de lentejas")
        fun findGramsOrMultiplier(segment: String, defaultGrams: Float, unitMultiplier: Float = 1f): Float {
            // Buscar gramos explícitos: ej "150g" o "150 gramos"
            val gramMatch = Pattern.compile("(\\d+)\\s*(?:g|gr|gramos|ml)", Pattern.CASE_INSENSITIVE).matcher(segment)
            if (gramMatch.find()) {
                val g = gramMatch.group(1)?.toFloatOrNull()
                if (g != null && g > 0) return g
            }

            // Buscar unidades: ej "2", "3", "dos", "tres"
            val countMatch = Pattern.compile("\\b(\\d+)\\b").matcher(segment)
            if (countMatch.find()) {
                val count = countMatch.group(1)?.toFloatOrNull()
                if (count != null && count in 1f..10f) return count * defaultGrams
            }

            if (segment.contains("dos") || segment.contains("par de")) return defaultGrams * 2f
            if (segment.contains("tres")) return defaultGrams * 3f
            if (segment.contains("cuatro")) return defaultGrams * 4f
            if (segment.contains("medio") || segment.contains("media")) return defaultGrams * 0.5f

            return defaultGrams * unitMultiplier
        }

        // Proteger expresiones culinarias compuestas habituales para no partirlas por "con"
        var normalized = lower
        val compoundReplacements = listOf(
            "cafe con leche" to "cafe_con_leche",
            "café con leche" to "café_con_leche",
            "arroz con pollo" to "arroz_con_pollo",
            "arroz con tomate" to "arroz_con_tomate",
            "lentejas con chorizo" to "lentejas_con_chorizo",
            "pan con tomate" to "pan_con_tomate",
            "pan con aceite" to "pan_con_aceite",
            "pan con mantequilla" to "pan_con_mantequilla",
            "tostada con tomate" to "tostada_con_tomate",
            "tostada con aceite" to "tostada_con_aceite",
            "tostada con jamon" to "tostada_con_jamón",
            "tostada con jamón" to "tostada_con_jamón",
            "tostada con mantequilla" to "tostada_con_mantequilla",
            "leche con colacao" to "leche_con_colacao",
            "leche con cereales" to "leche_con_cereales",
            "macarrones con queso" to "macarrones_con_queso",
            "macarrones con tomate" to "macarrones_con_tomate",
            "pasta con tomate" to "pasta_con_tomate",
            "pasta con atun" to "pasta_con_atún",
            "pasta con atún" to "pasta_con_atún",
            "ensalada con atun" to "ensalada_con_atún",
            "ensalada con atún" to "ensalada_con_atún",
            "tortilla de patata" to "tortilla_de_patatas",
            "tortilla de patatas" to "tortilla_de_patatas",
            "huevos con jamon" to "huevos_con_jamón",
            "huevos con jamón" to "huevos_con_jamón"
        )
        for ((phrase, safeToken) in compoundReplacements) {
            normalized = normalized.replace(phrase, safeToken)
        }

        // Dividir la descripción por conectores de múltiples platos
        val rawClauses = normalized
            .split(Regex("[,;+\\n]+|\\by\\b|\\be\\b|\\bcon\\b|\\bmás\\b|\\bmas\\b|\\bluego\\b|\\bdespues\\b|\\bdespués\\b"))
            .map { it.replace('_', ' ').trim() }
            .filter { it.isNotBlank() }

        // 2. Detección de marcas y supermercados específicos en el texto
        fun detectBrandForSegment(segment: String): Pair<String, Boolean> {
            val s = segment.lowercase(Locale.ROOT)
            return when {
                s.contains("hacendado") -> "Hacendado" to false
                s.contains("mercadona") -> "Mercadona" to false
                s.contains("carrefour") -> "Carrefour" to false
                s.contains("alcampo") || s.contains("auchan") -> "Alcampo" to false
                s.contains("lidl") || s.contains("milbona") -> "Lidl" to false
                s.contains("danone") -> "Danone" to false
                s.contains("aldi") -> "Aldi" to false
                s.contains("eroski") -> "Eroski" to false
                s.contains("supercor") || s.contains("corte ingles") || s.contains("corte inglés") -> "El Corte Inglés" to false
                s.contains("central lechera") || s.contains("asturiana") -> "Central Lechera Asturiana" to false
                Regex("\\b(del?|en)\\s+d[ií]a\\b").containsMatchIn(s) || Regex("\\bd[ií]a\\b").containsMatchIn(s) -> "Día" to false
                else -> {
                    // Si el usuario escribió un único alimento (una sola frase/cláusula) y en él estaba la marca
                    if (rawClauses.size <= 1) {
                        val full = lower
                        when {
                            full.contains("hacendado") -> "Hacendado" to false
                            full.contains("mercadona") -> "Mercadona" to false
                            full.contains("carrefour") -> "Carrefour" to false
                            full.contains("alcampo") || full.contains("auchan") -> "Alcampo" to false
                            full.contains("lidl") || full.contains("milbona") -> "Lidl" to false
                            full.contains("danone") -> "Danone" to false
                            full.contains("aldi") -> "Aldi" to false
                            full.contains("eroski") -> "Eroski" to false
                            full.contains("supercor") || full.contains("corte ingles") || full.contains("corte inglés") -> "El Corte Inglés" to false
                            full.contains("central lechera") || full.contains("asturiana") -> "Central Lechera Asturiana" to false
                            Regex("\\b(del?|en)\\s+d[ií]a\\b").containsMatchIn(full) -> "Día" to false
                            else -> "Genérico" to true
                        }
                    } else {
                        "Genérico" to true
                    }
                }
            }
        }

        for (clause in rawClauses) {
            val countBefore = items.size
            when {
                // Tortilla de patatas
                clause.contains("tortilla de patata") || clause.contains("tortilla espanola") || clause.contains("tortilla española") -> {
                    val grams = findGramsOrMultiplier(clause, 180f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Tortilla de patatas casera", grams, 154f * factor, 5.5f * factor, 13.5f * factor, 8.8f * factor))
                }
                // Tortilla francesa
                clause.contains("tortilla francesa") || clause.contains("tortilla de claras") || clause.contains("tortilla simple") -> {
                    val grams = findGramsOrMultiplier(clause, 110f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Tortilla francesa", grams, 155f * factor, 12f * factor, 1f * factor, 11.5f * factor))
                }
                // Huevos
                clause.contains("huevo") -> {
                    val isFrito = clause.contains("frito")
                    val grams = findGramsOrMultiplier(clause, 60f)
                    val factor = grams / 100f
                    if (isFrito) {
                        items.add(DetectedFoodItem("Huevo frito en aceite de oliva", grams, 196f * factor, 13.5f * factor, 0.5f * factor, 15f * factor))
                    } else {
                        items.add(DetectedFoodItem("Huevo cocido o a la plancha", grams, 143f * factor, 12.6f * factor, 0.7f * factor, 9.5f * factor))
                    }
                }
                // Platos compuestos tradicionales
                clause.contains("arroz con pollo") -> {
                    val grams = findGramsOrMultiplier(clause, 280f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Arroz con pollo", grams, 140f * factor, 9.8f * factor, 17f * factor, 2.8f * factor))
                }
                clause.contains("arroz con tomate") -> {
                    val grams = findGramsOrMultiplier(clause, 220f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Arroz blanco con salsa de tomate", grams, 125f * factor, 2.5f * factor, 25f * factor, 1.2f * factor))
                }
                // Pollo
                clause.contains("pollo") -> {
                    val grams = findGramsOrMultiplier(clause, 160f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Pechuga de pollo a la plancha", grams, 165f * factor, 31f * factor, 0f, 3.6f * factor))
                }
                // Pavo
                clause.contains("pavo") -> {
                    val isFiambre = clause.contains("loncha") || clause.contains("fiambre") || clause.contains("embutido")
                    val defaultG = if (isFiambre) 60f else 160f
                    val grams = findGramsOrMultiplier(clause, defaultG)
                    val factor = grams / 100f
                    if (isFiambre) {
                        items.add(DetectedFoodItem("Pechuga de pavo en lonchas", grams, 94f * factor, 18.5f * factor, 1.2f * factor, 1.6f * factor))
                    } else {
                        items.add(DetectedFoodItem("Pechuga de pavo a la plancha", grams, 135f * factor, 29f * factor, 0f, 1.8f * factor))
                    }
                }
                // Ternera / Carne picada / Hamburguesa
                clause.contains("hamburguesa") || clause.contains("burger") -> {
                    val grams = findGramsOrMultiplier(clause, 150f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Hamburguesa de ternera", grams, 245f * factor, 21f * factor, 0.8f * factor, 17.5f * factor))
                }
                clause.contains("ternera") || clause.contains("filete") || clause.contains("entrecot") -> {
                    val grams = findGramsOrMultiplier(clause, 160f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Filete de ternera magra", grams, 175f * factor, 26f * factor, 0f, 7.5f * factor))
                }
                clause.contains("carne picada") -> {
                    val grams = findGramsOrMultiplier(clause, 150f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Carne picada mixta", grams, 215f * factor, 19f * factor, 0.5f * factor, 15f * factor))
                }
                clause.contains("lomo") || clause.contains("cerdo") -> {
                    val grams = findGramsOrMultiplier(clause, 140f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Cinta de lomo de cerdo", grams, 160f * factor, 27f * factor, 0f, 5.5f * factor))
                }
                // Jamón serrano / ibérico
                clause.contains("jamon") || clause.contains("jamón") -> {
                    val grams = findGramsOrMultiplier(clause, 45f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Jamón serrano / ibérico", grams, 240f * factor, 31f * factor, 0.5f * factor, 13f * factor))
                }
                // Pescados: Salmón, Atún, Merluza
                clause.contains("salmon") || clause.contains("salmón") -> {
                    val isAhumado = clause.contains("ahumado")
                    val defaultG = if (isAhumado) 60f else 150f
                    val grams = findGramsOrMultiplier(clause, defaultG)
                    val factor = grams / 100f
                    if (isAhumado) {
                        items.add(DetectedFoodItem("Salmón ahumado en lonchas", grams, 192f * factor, 22f * factor, 0.5f * factor, 11.5f * factor))
                    } else {
                        items.add(DetectedFoodItem("Salmón a la plancha", grams, 208f * factor, 20f * factor, 0f, 13f * factor))
                    }
                }
                clause.contains("atun") || clause.contains("atún") -> {
                    val grams = findGramsOrMultiplier(clause, 60f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Atún claro al natural", grams, 101f * factor, 24f * factor, 0f, 0.6f * factor))
                }
                clause.contains("merluza") || clause.contains("pescado") || clause.contains("dorada") || clause.contains("lubina") || clause.contains("bacalao") -> {
                    val grams = findGramsOrMultiplier(clause, 160f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Pescado blanco (merluza/dorada)", grams, 95f * factor, 18f * factor, 0f, 2f * factor))
                }
                clause.contains("gamba") || clause.contains("langostino") || clause.contains("marisco") || clause.contains("calamar") || clause.contains("pulpo") -> {
                    val grams = findGramsOrMultiplier(clause, 150f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Marisco / Calamar a la plancha", grams, 105f * factor, 20f * factor, 1f * factor, 1.8f * factor))
                }
                // Arroz / Paella
                clause.contains("paella") -> {
                    val grams = findGramsOrMultiplier(clause, 250f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Paella tradicional", grams, 165f * factor, 8.5f * factor, 21f * factor, 5.2f * factor))
                }
                clause.contains("arroz") -> {
                    val grams = findGramsOrMultiplier(clause, 160f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Arroz blanco cocido", grams, 130f * factor, 2.7f * factor, 28f * factor, 0.3f * factor))
                }
                // Pasta / Pizza / Lasaña
                clause.contains("pizza") -> {
                    val grams = findGramsOrMultiplier(clause, 200f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Pizza de jamón y queso", grams, 265f * factor, 11f * factor, 30f * factor, 10.5f * factor))
                }
                clause.contains("pasta") || clause.contains("espagueti") || clause.contains("macarron") || clause.contains("macarrón") || clause.contains("lasaña") -> {
                    val grams = findGramsOrMultiplier(clause, 200f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Pasta cocida con tomate", grams, 150f * factor, 6.5f * factor, 28f * factor, 1.5f * factor))
                }
                // Legumbres: Lentejas, Garbanzos, Hummus
                clause.contains("lenteja") || clause.contains("lentejas") -> {
                    val grams = findGramsOrMultiplier(clause, 250f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Lentejas estofadas con verduras", grams, 116f * factor, 9f * factor, 20f * factor, 0.4f * factor))
                }
                clause.contains("garbanzo") || clause.contains("garbanzos") -> {
                    val grams = findGramsOrMultiplier(clause, 250f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Garbanzos cocidos", grams, 128f * factor, 7.8f * factor, 18f * factor, 2.6f * factor))
                }
                clause.contains("hummus") -> {
                    val grams = findGramsOrMultiplier(clause, 50f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Hummus de garbanzos", grams, 278f * factor, 6.4f * factor, 17.5f * factor, 19.8f * factor))
                }
                // Sopas y Gazpacho
                clause.contains("gazpacho") || clause.contains("salmorejo") -> {
                    val isSalmorejo = clause.contains("salmorejo")
                    val grams = findGramsOrMultiplier(clause, 220f)
                    val factor = grams / 100f
                    if (isSalmorejo) {
                        items.add(DetectedFoodItem("Salmorejo cordobés", grams, 85f * factor, 2.1f * factor, 7.5f * factor, 5.2f * factor))
                    } else {
                        items.add(DetectedFoodItem("Gazpacho andaluz tradicional", grams, 45f * factor, 0.8f * factor, 4.2f * factor, 2.6f * factor))
                    }
                }
                // Panes y Tostadas
                clause.contains("tostada con tomate") || clause.contains("pan con tomate") -> {
                    val grams = findGramsOrMultiplier(clause, 80f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Tostada con tomate natural y aceite de oliva", grams, 195f * factor, 3.8f * factor, 26f * factor, 8.2f * factor))
                }
                clause.contains("tostada con jamon") || clause.contains("tostada con jamón") || clause.contains("pan con jamon") || clause.contains("pan con jamón") -> {
                    val grams = findGramsOrMultiplier(clause, 90f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Tostada con tomate, aceite y jamón serrano", grams, 235f * factor, 9.5f * factor, 26f * factor, 10.5f * factor))
                }
                clause.contains("pan") || clause.contains("tostada") || clause.contains("bocadillo") || clause.contains("rebanada") -> {
                    val grams = findGramsOrMultiplier(clause, 50f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Pan integral / rústico", grams, 240f * factor, 9f * factor, 45f * factor, 2f * factor))
                }
                // Patatas
                clause.contains("patatas fritas") || clause.contains("papas fritas") -> {
                    val grams = findGramsOrMultiplier(clause, 120f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Patatas fritas", grams, 285f * factor, 3.4f * factor, 37f * factor, 14f * factor))
                }
                clause.contains("patata") || clause.contains("papa") || clause.contains("pure") || clause.contains("puré") -> {
                    val grams = findGramsOrMultiplier(clause, 180f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Patata cocida o asada", grams, 86f * factor, 2f * factor, 18.5f * factor, 0.1f * factor))
                }
                // Ensalada y verduras
                clause.contains("ensalada") -> {
                    val grams = findGramsOrMultiplier(clause, 180f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Ensalada mixta fresca", grams, 65f * factor, 3f * factor, 4f * factor, 3.5f * factor))
                }
                clause.contains("brocoli") || clause.contains("brócoli") -> {
                    val grams = findGramsOrMultiplier(clause, 150f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Brócoli al vapor", grams, 35f * factor, 2.4f * factor, 7.2f * factor, 0.4f * factor))
                }
                clause.contains("tomate") -> {
                    val grams = findGramsOrMultiplier(clause, 120f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Tomate fresco", grams, 22f * factor, 1f * factor, 4f * factor, 0.2f * factor))
                }
                clause.contains("aguacate") || clause.contains("guacamole") -> {
                    val grams = findGramsOrMultiplier(clause, 80f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Aguacate fresco", grams, 160f * factor, 2f * factor, 8.5f * factor, 14.7f * factor))
                }
                // Frutas
                clause.contains("platano") || clause.contains("plátano") -> {
                    val grams = findGramsOrMultiplier(clause, 120f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Plátano de Canarias", grams, 91f * factor, 1.1f * factor, 21.5f * factor, 0.3f * factor))
                }
                clause.contains("manzana") -> {
                    val grams = findGramsOrMultiplier(clause, 160f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Manzana fresca", grams, 52f * factor, 0.3f * factor, 13.8f * factor, 0.2f * factor))
                }
                clause.contains("naranja") || clause.contains("mandarina") -> {
                    val grams = findGramsOrMultiplier(clause, 170f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Naranja de mesa", grams, 47f * factor, 0.9f * factor, 11.8f * factor, 0.1f * factor))
                }
                clause.contains("fresa") || clause.contains("fresas") -> {
                    val grams = findGramsOrMultiplier(clause, 150f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Fresas frescas", grams, 33f * factor, 0.7f * factor, 7.7f * factor, 0.3f * factor))
                }
                // Lácteos & Yogures
                clause.contains("queso fresco batido") || clause.contains("queso batido") -> {
                    val grams = findGramsOrMultiplier(clause, 200f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Queso fresco batido 0%", grams, 46f * factor, 8.5f * factor, 3.5f * factor, 0.1f * factor))
                }
                clause.contains("yogur") || clause.contains("yogurt") -> {
                    val isGriego = clause.contains("griego")
                    val isProteina = clause.contains("proteina") || clause.contains("proteína") || clause.contains("+protein")
                    val grams = findGramsOrMultiplier(clause, 125f)
                    val factor = grams / 100f
                    when {
                        isProteina -> items.add(DetectedFoodItem("Yogur +Proteínas", grams, 52f * factor, 10f * factor, 3f * factor, 0.1f * factor))
                        isGriego -> items.add(DetectedFoodItem("Yogur griego natural", grams, 120f * factor, 6f * factor, 4.5f * factor, 9f * factor))
                        else -> items.add(DetectedFoodItem("Yogur natural", grams, 65f * factor, 4.5f * factor, 4.8f * factor, 3.2f * factor))
                    }
                }
                clause.contains("queso") -> {
                    val grams = findGramsOrMultiplier(clause, 50f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Queso tierno / semicurado", grams, 350f * factor, 23f * factor, 1.5f * factor, 28f * factor))
                }
                // Desayuno: Café (con o sin leche, solo o cortado)
                clause.contains("cafe") || clause.contains("café") -> {
                    val hasMilk = clause.contains("leche")
                    val isCortado = clause.contains("cortado")
                    when {
                        hasMilk -> items.add(DetectedFoodItem("Café con leche", 200f, 110f, 6.4f, 10f, 4.8f))
                        isCortado -> items.add(DetectedFoodItem("Café cortado", 100f, 38f, 2.2f, 3.5f, 1.6f))
                        clause.contains("americano") -> items.add(DetectedFoodItem("Café solo americano", 150f, 3f, 0.3f, 0.4f, 0f))
                        else -> items.add(DetectedFoodItem("Café solo expreso", 60f, 2f, 0.2f, 0.3f, 0f))
                    }
                }
                // Leche (sin café)
                clause.contains("leche") -> {
                    val grams = findGramsOrMultiplier(clause, 200f)
                    val factor = grams / 100f
                    when {
                        clause.contains("desnatada") -> items.add(DetectedFoodItem("Leche desnatada", grams, 35f * factor, 3.3f * factor, 4.9f * factor, 0.2f * factor))
                        clause.contains("entera") -> items.add(DetectedFoodItem("Leche entera", grams, 63f * factor, 3.1f * factor, 4.7f * factor, 3.6f * factor))
                        clause.contains("avena") -> items.add(DetectedFoodItem("Bebida de avena", grams, 45f * factor, 1f * factor, 7.5f * factor, 1.2f * factor))
                        clause.contains("soja") -> items.add(DetectedFoodItem("Bebida de soja", grams, 38f * factor, 3.2f * factor, 1.8f * factor, 1.8f * factor))
                        clause.contains("almendra") -> items.add(DetectedFoodItem("Bebida de almendras", grams, 24f * factor, 0.5f * factor, 3f * factor, 1.1f * factor))
                        else -> items.add(DetectedFoodItem("Leche semidesnatada", grams, 46f * factor, 3.2f * factor, 4.8f * factor, 1.6f * factor))
                    }
                }
                // Desayuno: Avena
                clause.contains("avena") -> {
                    val grams = findGramsOrMultiplier(clause, 50f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Copos de avena integral", grams, 375f * factor, 13.5f * factor, 59f * factor, 7f * factor))
                }
                // Bebidas: Cervezas y Vino
                clause.contains("cerveza") || clause.contains("caña") || clause.contains("cana") ||
                clause.contains("tercio") || clause.contains("botellin") || clause.contains("botellín") ||
                clause.contains("quinto") || clause.contains("birra") || clause.contains("radler") || clause.contains("clara") -> {
                    val is00 = clause.contains("0,0") || clause.contains("0.0") || clause.contains("sin alcohol") || clause.contains("cero")
                    val isRadler = clause.contains("radler") || clause.contains("clara") || clause.contains("limon") || clause.contains("limón")
                    val isTostada = clause.contains("tostada") || clause.contains("especial")
                    val defaultG = if (clause.contains("tercio") || clause.contains("lata") || clause.contains("botellin") || clause.contains("botellín")) 330f else 250f
                    val grams = findGramsOrMultiplier(clause, defaultG)
                    val factor = grams / 100f
                    when {
                        is00 -> items.add(DetectedFoodItem("Cerveza 0,0% sin alcohol", grams, 24f * factor, 0.3f * factor, 5.2f * factor, 0f))
                        isRadler -> items.add(DetectedFoodItem("Cerveza Radler / Clara con limón", grams, 35f * factor, 0.2f * factor, 6.2f * factor, 0f))
                        isTostada -> items.add(DetectedFoodItem("Cerveza especial / tostada", grams, 48f * factor, 0.5f * factor, 3.8f * factor, 0f))
                        else -> items.add(DetectedFoodItem("Cerveza rubia con alcohol", grams, 43f * factor, 0.5f * factor, 3.5f * factor, 0f))
                    }
                }
                clause.contains("vino") -> {
                    val grams = findGramsOrMultiplier(clause, 150f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Copa de vino", grams, 75f * factor, 0.1f * factor, 2.5f * factor, 0f))
                }
                // Salsas y condimentos
                clause.contains("salsa") || clause.contains("mayonesa") || clause.contains("alioli") ||
                clause.contains("allioli") || clause.contains("ketchup") || clause.contains("kétchup") || clause.contains("mostaza") -> {
                    val grams = findGramsOrMultiplier(clause, 30f)
                    val factor = grams / 100f
                    when {
                        clause.contains("mayonesa") || clause.contains("alioli") || clause.contains("allioli") ->
                            items.add(DetectedFoodItem("Salsa mayonesa / alioli", grams, 645f * factor, 1.1f * factor, 2.5f * factor, 71f * factor))
                        clause.contains("barbacoa") ->
                            items.add(DetectedFoodItem("Salsa barbacoa", grams, 135f * factor, 1.2f * factor, 30f * factor, 0.4f * factor))
                        clause.contains("burger") ->
                            items.add(DetectedFoodItem("Salsa burger", grams, 290f * factor, 1.1f * factor, 12f * factor, 26f * factor))
                        clause.contains("cesar") || clause.contains("césar") ->
                            items.add(DetectedFoodItem("Salsa César", grams, 295f * factor, 1.5f * factor, 6.5f * factor, 30f * factor))
                        clause.contains("pesto") ->
                            items.add(DetectedFoodItem("Salsa pesto", grams, 460f * factor, 5.2f * factor, 6f * factor, 47f * factor))
                        clause.contains("soja") ->
                            items.add(DetectedFoodItem("Salsa de soja", grams, 65f * factor, 8.5f * factor, 7.5f * factor, 0.1f * factor))
                        clause.contains("ketchup") || clause.contains("kétchup") ->
                            items.add(DetectedFoodItem("Salsa kétchup", grams, 110f * factor, 1.2f * factor, 25f * factor, 0.2f * factor))
                        clause.contains("mostaza") ->
                            items.add(DetectedFoodItem("Salsa mostaza", grams, 90f * factor, 5f * factor, 5f * factor, 5f * factor))
                        clause.contains("brava") ->
                            items.add(DetectedFoodItem("Salsa brava", grams, 95f * factor, 1.2f * factor, 11f * factor, 5f * factor))
                        clause.contains("tomate") ->
                            items.add(DetectedFoodItem("Salsa de tomate frito", grams, 75f * factor, 1.5f * factor, 8.5f * factor, 4f * factor))
                        else ->
                            items.add(DetectedFoodItem("Salsa para acompañar", grams, 150f * factor, 1.5f * factor, 12f * factor, 10.5f * factor))
                    }
                }
                clause.contains("aceite") || clause.contains("oliva") -> {
                    val grams = findGramsOrMultiplier(clause, 10f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Aceite de oliva virgen extra", grams, 900f * factor, 0f, 0f, 100f * factor))
                }
                clause.contains("nuez") || clause.contains("nueces") || clause.contains("almendra") -> {
                    val grams = findGramsOrMultiplier(clause, 25f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Frutos secos al natural", grams, 620f * factor, 18f * factor, 15f * factor, 55f * factor))
                }
                clause.contains("chocolate") -> {
                    val grams = findGramsOrMultiplier(clause, 20f)
                    val factor = grams / 100f
                    items.add(DetectedFoodItem("Chocolate negro", grams, 570f * factor, 8.5f * factor, 25f * factor, 45f * factor))
                }
            }

            // Asignar marca o genérico a los alimentos identificados en esta cláusula
            val (brand, isGeneric) = detectBrandForSegment(clause)
            for (idx in countBefore until items.size) {
                items[idx] = items[idx].copy(brand = brand, isGeneric = isGeneric)
            }
        }

        // Si no reconoció alimentos específicos pero el usuario escribió texto
        if (items.isEmpty()) {
            val fallbackG = findGramsOrMultiplier(lower, 150f)
            val (fallbackBrand, fallbackIsGen) = detectBrandForSegment(text)
            items.add(
                DetectedFoodItem(
                    name = text.trim().take(35).replaceFirstChar { it.uppercase() },
                    grams = fallbackG,
                    calories = 180f * (fallbackG / 100f),
                    protein = 12f * (fallbackG / 100f),
                    carbs = 18f * (fallbackG / 100f),
                    fat = 6f * (fallbackG / 100f),
                    brand = fallbackBrand,
                    isGeneric = fallbackIsGen
                )
            )
        }

        return items.distinctBy { it.name.lowercase() }
    }
}
