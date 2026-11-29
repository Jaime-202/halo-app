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

private const val TAG = "FoodCatalogService"

@Singleton
class FoodCatalogService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val aiService: FoodAiService
) {

    // ─── Catálogo Base de Alimentos Españoles & Supermercados (Offline & Rápido) ─
    private val builtInFoods get() = BuiltInFoods.items

    private var assetFoods: List<FoodCatalogItem>? = null

    /** Lee los catálogos (unos 2 MB) en segundo plano para que la primera búsqueda sea inmediata. */
    suspend fun warmUp() = withContext(Dispatchers.IO) { loadAssetFoods(); Unit }

    @Synchronized
    private fun loadAssetFoods(): List<FoodCatalogItem> {
        val cached = assetFoods
        if (cached != null) return cached

        val list = ArrayList<FoodCatalogItem>()
        // 1. Mercadona Catalog
        try {
            val jsonString = context.assets.open("mercadona_catalog.json").bufferedReader().use { it.readText() }
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    FoodCatalogItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        brand = obj.getString("brand"),
                        caloriesPer100g = obj.getDouble("caloriesPer100g").toFloat(),
                        proteinPer100g = obj.getDouble("proteinPer100g").toFloat(),
                        carbsPer100g = obj.getDouble("carbsPer100g").toFloat(),
                        fatPer100g = obj.getDouble("fatPer100g").toFloat(),
                        servingSizeGrams = obj.optDouble("servingSizeGrams", 100.0).toFloat(),
                        servingDescription = obj.optString("servingDescription", "100g"),
                        imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() },
                        barcode = obj.optString("barcode", "").takeIf { it.isNotBlank() },
                        isGeneric = false
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error cargando mercadona_catalog.json: ${e.message}")
        }

        // 2. Supermarkets Catalog (Día, Supercor, Carrefour, Alcampo)
        try {
            val jsonString = context.assets.open("supermarkets_catalog.json").bufferedReader().use { it.readText() }
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    FoodCatalogItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        brand = obj.getString("brand"),
                        caloriesPer100g = obj.getDouble("caloriesPer100g").toFloat(),
                        proteinPer100g = obj.getDouble("proteinPer100g").toFloat(),
                        carbsPer100g = obj.getDouble("carbsPer100g").toFloat(),
                        fatPer100g = obj.getDouble("fatPer100g").toFloat(),
                        servingSizeGrams = obj.optDouble("servingSizeGrams", 100.0).toFloat(),
                        servingDescription = obj.optString("servingDescription", "100g"),
                        imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() },
                        barcode = obj.optString("barcode", "").takeIf { it.isNotBlank() },
                        isGeneric = false
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error cargando supermarkets_catalog.json: ${e.message}")
        }

        // 3. Basics / Generic Foods Catalog (Pollo, Ternera, Huevos, Arroz, Frutas, Verduras)
        try {
            val jsonString = context.assets.open("basics_catalog.json").bufferedReader().use { it.readText() }
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                list.add(
                    FoodCatalogItem(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        brand = obj.optString("brand", "Básico"),
                        caloriesPer100g = obj.getDouble("caloriesPer100g").toFloat(),
                        proteinPer100g = obj.getDouble("proteinPer100g").toFloat(),
                        carbsPer100g = obj.getDouble("carbsPer100g").toFloat(),
                        fatPer100g = obj.getDouble("fatPer100g").toFloat(),
                        servingSizeGrams = obj.optDouble("servingSizeGrams", 100.0).toFloat(),
                        servingDescription = obj.optString("servingDescription", "100g"),
                        imageUrl = obj.optString("imageUrl", "").takeIf { it.isNotBlank() },
                        barcode = obj.optString("barcode", "").takeIf { it.isNotBlank() },
                        isGeneric = true,
                        fiberPer100g = obj.optDouble("fiberPer100g", 0.0).toFloat(),
                        sugarPer100g = obj.optDouble("sugarPer100g", 0.0).toFloat(),
                        saltPer100g = obj.optDouble("saltPer100g", 0.0).toFloat()
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error cargando basics_catalog.json: ${e.message}")
        }

        assetFoods = list
        return list
    }

    private fun normalize(text: String): String {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")
            .lowercase(Locale.ROOT)
            .trim()
    }

    private fun calculateRelevance(item: FoodCatalogItem, cleanQuery: String, tokens: List<String>): Int {
        val normName = normalize(item.name)
        val normBrand = normalize(item.brand)

        var score = 0
        if (normName.startsWith(cleanQuery)) {
            score += 1000 - normName.length.coerceAtMost(100)
        } else if (normName.contains(" $cleanQuery ") || normName.endsWith(" $cleanQuery")) {
            score += 800 - normName.length.coerceAtMost(100)
        } else if (normName.contains(cleanQuery)) {
            score += 500 - normName.length.coerceAtMost(100)
        }

        for (token in tokens) {
            when {
                normName.startsWith(token) -> score += 300
                normName.contains(" $token ") || normName.endsWith(" $token") -> score += 250
                normName.contains(token) -> score += 100
                normBrand.contains(token) -> score += 50
            }
        }
        // Los alimentos genéricos (leche, manzana, plátano…) van primero si coinciden
        if (score > 0 && item.isGeneric) score += 400
        return score
    }

    /**
     * Búsqueda híbrida instantánea de ultra-alta cobertura:
     * 1. Consulta el catálogo offline masivo (Mercadona/Hacendado oficial + Carrefour + Día + Alcampo + Básicos con fotos reales).
     * 2. Si es código de barras, busca en local y consulta Open Food Facts.
     * 3. Aplica normalización de acentos y ranking de relevancia.
     * 4. Si hay pocos resultados para una marca o no hay coincidencias, complementa con Open Food Facts o IA.
     */
    suspend fun searchFoods(
        query: String,
        category: FoodSourceCategory = FoodSourceCategory.TODOS,
        includeRemote: Boolean = true
    ): List<FoodCatalogItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        val allFoods = builtInFoods + loadAssetFoods()

        // 1. Detección y búsqueda por código de barras o QR
        val digitMatch = Regex("""\b(\d{8,14})\b""").find(trimmed)?.value ?: trimmed
        if (digitMatch.length in 8..14 && digitMatch.all { it.isDigit() }) {
            val localBarcodeMatch = allFoods.firstOrNull { it.barcode == digitMatch }
            if (localBarcodeMatch != null) {
                val resolvedBarcodeImg = RealFoodImageResolver.resolve(localBarcodeMatch.name, localBarcodeMatch.brand, localBarcodeMatch.imageUrl)
                return@withContext listOf(localBarcodeMatch.copy(imageUrl = resolvedBarcodeImg))
            }
            val barcodeItem = queryByBarcode(digitMatch)
            if (barcodeItem != null) {
                val resolvedBarcodeImg = RealFoodImageResolver.resolve(barcodeItem.name, barcodeItem.brand, barcodeItem.imageUrl)
                return@withContext listOf(barcodeItem.copy(imageUrl = resolvedBarcodeImg))
            }
        }

        // 2. Filtro local normalizado y rankeado por relevancia
        val normQuery = normalize(trimmed)
        val tokens = normQuery.split("\\s+".toRegex()).filter { it.isNotBlank() }

        val localMatches = if (trimmed.isBlank()) {
            filterByCategory(allFoods, category).take(500)
        } else {
            val categorized = filterByCategory(allFoods, category)
            val filtered = categorized.filter { item ->
                val normItem = normalize("${item.name} ${item.brand}")
                tokens.all { token -> normItem.contains(token) }
            }
            filtered.sortedByDescending { item ->
                calculateRelevance(item, normQuery, tokens)
            }.take(250)
        }

        // Si la búsqueda está vacía (ej: selección de pestaña de supermercado), devolver catálogo completo filtrado
        if (trimmed.isBlank()) {
            return@withContext localMatches.map { item ->
                item.copy(imageUrl = RealFoodImageResolver.resolve(item.name, item.brand, item.imageUrl))
            }
        }

        // Si tenemos suficientes resultados locales relevantes (al menos 12), o solo se piden los locales, devolverlos
        if (localMatches.size >= 12 || !includeRemote) {
            return@withContext localMatches.map { item ->
                item.copy(imageUrl = RealFoodImageResolver.resolve(item.name, item.brand, item.imageUrl))
            }
        }

        // 3. Consulta remota en Open Food Facts para enriquecer la búsqueda con el catálogo oficial completo
        val remoteResults = if (category != FoodSourceCategory.BASICOS && trimmed.length >= 2) {
            queryOpenFoodFacts(trimmed, category)
        } else emptyList()

        val combined = (localMatches + remoteResults).distinctBy {
            normalize(it.name) to normalize(it.brand)
        }.sortedByDescending {
            calculateRelevance(it, normQuery, tokens)
        }.take(250)

        if (combined.isNotEmpty()) {
            return@withContext combined.map { item ->
                item.copy(imageUrl = RealFoodImageResolver.resolve(item.name, item.brand, item.imageUrl))
            }
        }

        // 4. Fallback de IA Nutricional garantizada: nunca devolver lista vacía para búsquedas de alimentos
        if (trimmed.length >= 2) {
            val aiEstimated = aiService.estimateFoodCatalogItem(trimmed, category)
            if (aiEstimated != null) {
                return@withContext listOf(aiEstimated)
            }
        }

        emptyList()
    }

    /**
     * Busca un alimento de forma directa e instantánea por código de barras o extraído de un código QR.
     * Busca primero en los catálogos locales (Mercadona, Día, Supercor, Carrefour) y si no existe consulta Open Food Facts.
     */
    suspend fun findFoodByBarcode(barcode: String): FoodCatalogItem? = withContext(Dispatchers.IO) {
        val trimmed = barcode.trim()
        val allFoods = builtInFoods + loadAssetFoods()
        val digitMatch = Regex("""\b(\d{8,14})\b""").find(trimmed)?.value ?: trimmed
        if (digitMatch.length in 8..14 && digitMatch.all { it.isDigit() }) {
            val localMatch = allFoods.firstOrNull { it.barcode == digitMatch }
            if (localMatch != null) {
                val resolvedImg = RealFoodImageResolver.resolve(localMatch.name, localMatch.brand, localMatch.imageUrl)
                return@withContext localMatch.copy(imageUrl = resolvedImg)
            }
            val offMatch = queryByBarcode(digitMatch)
            if (offMatch != null) {
                val resolvedImg = RealFoodImageResolver.resolve(offMatch.name, offMatch.brand, offMatch.imageUrl)
                return@withContext offMatch.copy(imageUrl = resolvedImg)
            }
        }
        null
    }

    private fun filterByCategory(items: List<FoodCatalogItem>, category: FoodSourceCategory): List<FoodCatalogItem> {
        return when (category) {
            FoodSourceCategory.TODOS -> items
            FoodSourceCategory.MERCADONA -> items.filter {
                val b = normalize(it.brand)
                val n = normalize(it.name)
                b.contains("mercadona") || b.contains("hacendado") || n.contains("hacendado")
            }
            FoodSourceCategory.CARREFOUR -> items.filter {
                val b = normalize(it.brand)
                val n = normalize(it.name)
                b.contains("carrefour") || n.contains("carrefour")
            }
            FoodSourceCategory.DIA -> items.filter {
                val b = normalize(it.brand)
                val n = normalize(it.name)
                b.contains("dia") || n.contains("dia")
            }
            FoodSourceCategory.ALCAMPO -> items.filter {
                val b = normalize(it.brand)
                val n = normalize(it.name)
                b.contains("alcampo") || b.contains("auchan") || n.contains("alcampo")
            }
            FoodSourceCategory.SUPERCOR -> items.filter {
                val b = normalize(it.brand)
                val n = normalize(it.name)
                b.contains("supercor") || b.contains("corte") || b.contains("hipercor") ||
                n.contains("supercor") || n.contains("corte")
            }
            FoodSourceCategory.LIDL -> items.filter {
                val b = normalize(it.brand)
                b.contains("lidl") || b.contains("milbona") || b.contains("pilos") ||
                b.contains("solcon") || b.contains("deluxe") || normalize(it.name).contains("lidl")
            }
            FoodSourceCategory.EROSKI -> items.filter {
                val b = normalize(it.brand)
                b.contains("eroski") || normalize(it.name).contains("eroski")
            }
            FoodSourceCategory.BASICOS -> items.filter {
                it.isGeneric ||
                normalize(it.brand).contains("basico") ||
                normalize(it.brand).contains("generico") ||
                normalize(it.brand).contains("tradicional") ||
                normalize(it.brand).contains("bedca")
            }
        }
    }

    /**
     * Consulta directa a Open Food Facts por código de barras escaneado.
     */
    private fun queryByBarcode(barcode: String): FoodCatalogItem? {
        val endpoints = listOf(
            "https://world.openfoodfacts.org/api/v0/product/$barcode.json",
            "https://es.openfoodfacts.org/api/v0/product/$barcode.json"
        )
        for (urlString in endpoints) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(urlString)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Halo/2.0 (Android)")
                }
                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val responseText = connection.inputStream.bufferedReader().use(BufferedReader::readText)
                    val json = JSONObject(responseText)
                    if (json.optInt("status") == 1) {
                        val p = json.optJSONObject("product") ?: continue
                        return parseProductJson(p, barcode)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error buscando barcode $barcode: ${e.message}")
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }

    /**
     * Consulta REST de texto a Open Food Facts con soporte de marcas de supermercado (Día, Carrefour, Hacendado, etc.).
     */
    private fun queryOpenFoodFacts(query: String, category: FoodSourceCategory): List<FoodCatalogItem> {
        val results = mutableListOf<FoodCatalogItem>()
        // Filtro por marca propia o por tienda en Open Food Facts
        val (tagType, tag) = when (category) {
            FoodSourceCategory.MERCADONA -> "brands" to "hacendado"
            FoodSourceCategory.CARREFOUR -> "brands" to "carrefour"
            FoodSourceCategory.DIA -> "brands" to "dia"
            FoodSourceCategory.ALCAMPO -> "brands" to "auchan"
            FoodSourceCategory.SUPERCOR -> "brands" to "el corte ingles"
            FoodSourceCategory.LIDL -> "stores" to "lidl"
            FoodSourceCategory.EROSKI -> "brands" to "eroski"
            else -> "" to ""
        }

        val endpoints = mutableListOf<String>()
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val base = "https://es.openfoodfacts.org/cgi/search.pl?action=process&json=1"
        val spain = "&tagtype_1=countries&tag_contains_1=contains&tag_1=spain"
        val fields = "&fields=code,product_name,product_name_es,brands,nutriments,serving_size,image_front_small_url,image_small_url,nutriscore_grade,nova_group"

        if (tag.isNotBlank()) {
            endpoints.add("$base&search_terms=$encodedQuery&tagtype_0=$tagType&tag_contains_0=contains&tag_0=${URLEncoder.encode(tag, "UTF-8")}&page_size=40$fields")
            endpoints.add("$base&search_terms=${URLEncoder.encode("$query $tag", "UTF-8")}&search_simple=1&page_size=35$fields")
        } else {
            // Primero productos vendidos en España; si hay pocos, búsqueda general
            endpoints.add("$base&search_terms=$encodedQuery&search_simple=1&page_size=40$spain$fields")
            endpoints.add("$base&search_terms=$encodedQuery&search_simple=1&page_size=35$fields")
        }

        for (urlString in endpoints) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(urlString)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "Halo/2.0 (Android)")
                }

                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    val responseText = connection.inputStream.bufferedReader().use(BufferedReader::readText)
                    val json = JSONObject(responseText)
                    val products = json.optJSONArray("products")

                    if (products != null) {
                        for (i in 0 until products.length()) {
                            val p = products.optJSONObject(i) ?: continue
                            val item = parseProductJson(p, null)
                            if (item != null) {
                                results.add(item)
                            }
                        }
                    }
                    if (results.size >= 15) break
                }
            } catch (e: Exception) {
                Log.w(TAG, "Fallo al consultar $urlString: ${e.message}")
            } finally {
                connection?.disconnect()
            }
        }
        return results
    }

    private fun parseProductJson(p: JSONObject, fallbackBarcode: String?): FoodCatalogItem? {
        val name = p.optString("product_name_es").ifBlank {
            p.optString("product_name")
        }
        if (name.isBlank()) return null

        val brands = p.optString("brands").ifBlank { "Supermercado" }
        val nutriments = p.optJSONObject("nutriments")

        var kcal = 0f
        var protein = 0f
        var carbs = 0f
        var fat = 0f
        var alcohol = 0f
        var fiber = 0f
        var sugar = 0f
        var salt = 0f

        if (nutriments != null) {
            kcal = nutriments.optDouble("energy-kcal_100g", -1.0).toFloat()
            if (kcal <= 0f) {
                kcal = nutriments.optDouble("energy-kcal", -1.0).toFloat()
            }
            if (kcal <= 0f) {
                kcal = nutriments.optDouble("energy-kcal_value", -1.0).toFloat()
            }
            if (kcal <= 0f) {
                val energyKj = nutriments.optDouble("energy_100g", nutriments.optDouble("energy-kj_100g", 0.0)).toFloat()
                if (energyKj > 0f) {
                    kcal = energyKj / 4.184f
                }
            }

            protein = nutriments.optDouble("proteins_100g", nutriments.optDouble("proteins", 0.0)).toFloat().coerceAtLeast(0f)
            carbs = nutriments.optDouble("carbohydrates_100g", nutriments.optDouble("carbohydrates", 0.0)).toFloat().coerceAtLeast(0f)
            fat = nutriments.optDouble("fat_100g", nutriments.optDouble("fat", 0.0)).toFloat().coerceAtLeast(0f)
            alcohol = nutriments.optDouble("alcohol_100g", nutriments.optDouble("alcohol", 0.0)).toFloat().coerceAtLeast(0f)
            fiber = nutriments.optDouble("fiber_100g", 0.0).toFloat().coerceAtLeast(0f)
            sugar = nutriments.optDouble("sugars_100g", 0.0).toFloat().coerceAtLeast(0f)
            salt = nutriments.optDouble("salt_100g", 0.0).toFloat().coerceAtLeast(0f)

            if (kcal <= 0f && (protein > 0f || carbs > 0f || fat > 0f || alcohol > 0f)) {
                kcal = (protein * 4f) + (carbs * 4f) + (fat * 9f) + (alcohol * 7f)
            }
        }

        val code = p.optString("code").ifBlank { fallbackBarcode ?: "" }
        val servingStr = p.optString("serving_size").ifBlank { "100g" }

        // Extraer imagen del producto
        val rawImgUrl = p.optString("image_front_small_url")
            .ifBlank { p.optString("image_small_url") }
            .ifBlank { p.optString("image_front_url") }
            .ifBlank { p.optString("image_url") }
            .ifBlank {
                val selected = p.optJSONObject("selected_images")?.optJSONObject("front")?.optJSONObject("small")
                selected?.optString("es")?.ifBlank { selected.optString("en") } ?: ""
            }

        val cleanName = cleanProductName(name)
        val cleanBrand = cleanBrandName(brands)
        val resolvedImg = RealFoodImageResolver.resolve(cleanName, cleanBrand, rawImgUrl)

        // Inferencia nutricional para evitar comidas con 0 calorías
        val inf = inferMacrosIfZero(cleanName, kcal, protein, carbs, fat, alcohol)

        return FoodCatalogItem(
            id = "off_${code.ifBlank { cleanName.hashCode().toString() }}",
            name = cleanName,
            brand = cleanBrand,
            caloriesPer100g = inf.calories,
            proteinPer100g = inf.protein,
            carbsPer100g = inf.carbs,
            fatPer100g = inf.fat,
            servingSizeGrams = 100f,
            servingDescription = servingStr,
            barcode = code.takeIf { it.isNotBlank() },
            imageUrl = resolvedImg,
            isGeneric = false,
            fiberPer100g = fiber,
            sugarPer100g = sugar,
            saltPer100g = salt,
            nutriScore = p.optString("nutriscore_grade").lowercase().takeIf { it in setOf("a", "b", "c", "d", "e") },
            novaGroup = p.optInt("nova_group", 0).takeIf { it in 1..4 }
        )
    }

    private fun cleanProductName(name: String): String {
        return name.trim().replaceFirstChar { it.uppercase() }
    }

    private fun cleanBrandName(brand: String): String {
        val first = brand.split(",").firstOrNull()?.trim() ?: brand.trim()
        return first.replaceFirstChar { it.uppercase() }
    }

    companion object {
        /** Ver [MacroInference.inferMacrosIfZero]. */
        fun inferMacrosIfZero(name: String, rawKcal: Float, rawP: Float, rawC: Float, rawF: Float, rawAlcohol: Float = 0f) =
            MacroInference.inferMacrosIfZero(name, rawKcal, rawP, rawC, rawF, rawAlcohol)
    }
}
