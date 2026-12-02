package com.lifedashboard.domain.food

/**
 * Raciones caseras ("1 cucharada", "1 puñado", "1 vaso"…) con sus gramos aproximados,
 * según el tipo de alimento. Pesos habituales de tablas de raciones españolas.
 */
object HouseholdPortions {
    private data class Rule(val keys: List<String>, val portions: List<Pair<String, Float>>, val exclude: List<String> = emptyList())

    private val rules = listOf(
        Rule(listOf("aceite"), listOf("1 cucharada" to 10f, "1 cucharadita" to 4f, "1 chorrito" to 5f)),
        Rule(listOf("mantequilla", "margarina"), listOf("1 cucharadita" to 5f, "1 porción" to 10f)),
        Rule(listOf("miel", "mermelada", "sirope", "crema de cacahuete", "nocilla", "nutella"), listOf("1 cucharada" to 20f, "1 cucharadita" to 7f)),
        Rule(listOf("azúcar", "azucar", "cacao en polvo", "colacao", "cola cao"), listOf("1 cucharada" to 12f, "1 cucharadita" to 5f)),
        Rule(listOf("mayonesa", "ketchup", "salsa", "tomate frito", "alioli", "mostaza", "hummus"), listOf("1 cucharada" to 15f, "1 cucharadita" to 5f)),
        Rule(listOf("almendra", "nuez", "nueces", "cacahuete", "anacardo", "avellana", "pistacho", "pipas", "frutos secos"), listOf("1 puñado" to 30f, "5 unidades" to 6f)),
        Rule(listOf("vino"), listOf("1 copa" to 150f)),
        Rule(listOf("cerveza"), listOf("1 caña" to 200f, "1 tercio" to 330f, "1 lata" to 330f)),
        Rule(listOf("refresco", "coca-cola", "coca cola", "fanta", "lata"), listOf("1 lata" to 330f, "1 vaso" to 250f)),
        Rule(listOf("leche", "bebida de", "zumo", "batido", "kéfir", "kefir", "gazpacho", "caldo"), listOf("1 vaso" to 250f, "1 taza" to 200f), exclude = listOf("en polvo", "condensada")),
        Rule(listOf("pan de molde", "molde"), listOf("1 rebanada" to 25f, "2 rebanadas" to 50f)),
        Rule(listOf("pan", "barra", "baguette", "chapata"), listOf("1 rebanada" to 30f, "1 bocadillo" to 100f), exclude = listOf("pan rallado")),
        Rule(listOf("tostada", "biscote"), listOf("1 unidad" to 8f, "2 unidades" to 16f)),
        Rule(listOf("galleta"), listOf("1 galleta" to 8f, "4 galletas" to 32f)),
        Rule(listOf("huevo"), listOf("1 huevo" to 55f, "2 huevos" to 110f), exclude = listOf("clara")),
        Rule(listOf("clara"), listOf("1 clara" to 33f)),
        Rule(listOf("yogur", "yogurt", "postre lácteo", "natillas", "flan"), listOf("1 unidad" to 125f)),
        Rule(listOf("queso fresco", "queso batido", "requesón", "skyr"), listOf("1 tarrina" to 250f, "1 cucharada" to 30f)),
        Rule(listOf("queso"), listOf("1 loncha" to 20f, "1 taco" to 30f)),
        Rule(listOf("jamón", "jamon", "pavo", "chorizo", "salchichón", "lomo embuchado", "embutido", "mortadela"), listOf("1 loncha" to 15f, "3 lonchas" to 45f)),
        Rule(listOf("plátano", "platano", "banana"), listOf("1 pieza" to 120f)),
        Rule(listOf("manzana", "pera", "melocotón"), listOf("1 pieza" to 180f)),
        Rule(listOf("naranja", "pomelo"), listOf("1 pieza" to 200f)),
        Rule(listOf("mandarina", "kiwi", "ciruela"), listOf("1 pieza" to 80f)),
        Rule(listOf("fresa", "arándano", "uva", "cereza", "frambuesa"), listOf("1 bol" to 150f, "1 puñado" to 60f)),
        Rule(listOf("avena", "copos", "cereales", "muesli", "granola"), listOf("1 bol" to 50f, "1 cucharada" to 10f)),
        Rule(listOf("arroz", "pasta", "macarrones", "espaguetis", "fideos", "quinoa", "cuscús"), listOf("1 plato (cocido)" to 220f, "1 ración en seco" to 80f)),
        Rule(listOf("lenteja", "garbanzo", "alubia", "judía blanca", "legumbre"), listOf("1 plato" to 250f, "1 ración en seco" to 70f)),
        Rule(listOf("ensalada", "verdura", "brócoli", "espinaca", "judías verdes", "menestra"), listOf("1 plato" to 200f, "1 guarnición" to 100f)),
        Rule(listOf("patata"), listOf("1 patata mediana" to 150f, "1 guarnición" to 120f)),
        Rule(listOf("pechuga", "filete", "lomo", "solomillo", "ternera", "pollo", "salmón", "merluza", "atún fresco", "bacalao"), listOf("1 filete" to 150f, "1 ración" to 120f)),
        Rule(listOf("atún en", "atún claro", "lata de atún", "sardinas en"), listOf("1 lata (escurrida)" to 56f)),
        Rule(listOf("pizza"), listOf("1 porción" to 100f, "1 pizza mediana" to 400f)),
        Rule(listOf("tortilla"), listOf("1 pincho" to 100f, "1 ración" to 150f)),
        Rule(listOf("lasaña", "paella", "guiso", "cocido", "puchero", "potaje"), listOf("1 plato" to 300f)),
    )

    fun forFood(name: String): List<Pair<String, Float>> {
        val n = name.lowercase()
        return rules.firstOrNull { r -> r.keys.any { n.contains(it) } && r.exclude.none { n.contains(it) } }?.portions ?: emptyList()
    }
}
