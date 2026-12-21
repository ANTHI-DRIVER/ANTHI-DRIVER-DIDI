package com.example.rules

import java.text.Normalizer
import java.util.Locale

/**
 * Normalizador estricto de distancias (`m` vs `km`) y texto para zonas/destinos.
 * Garantiza separación inequívoca entre `distancia_recogida` y `distancia_viaje`.
 */
object DistanceNormalizer {

    private val DISTANCE_REGEX = Regex(
        pattern = """(\d{1,3}(?:[.,]\d{3})+|\d+(?:[.,]\d+)?)\s*(km|kil[oó]metros?|mts?|m)\b""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val CURRENCY_REGEX = Regex(
        pattern = """(?:\$|COP\s*)?\s*(\d{1,3}(?:[.,]\d{3})+|\d{4,7})""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    /**
     * Convierte una cadena de distancia (ej. "850 m", "1,5 km", "2.000 m", "3.2 km")
     * a metros enteros. Retorna null si no contiene un valor válido.
     */
    fun parseToMeters(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val match = DISTANCE_REGEX.find(raw.trim()) ?: return null
        val numberStr = match.groupValues[1]
        val unit = match.groupValues[2].lowercase(Locale.ROOT)

        val numericValue: Double = if (unit.startsWith("k")) {
            // Para km, coma o punto suele ser decimal (ej. "1,5 km" -> 1.5, "2.3 km" -> 2.3)
            numberStr.replace(",", ".").toDoubleOrNull() ?: return null
        } else {
            // Para metros, "2.000 m" o "2,000 m" es separador de miles
            val cleaned = if (Regex("""^\d{1,3}([.,]\d{3})+$""").matches(numberStr)) {
                numberStr.replace(".", "").replace(",", "")
            } else {
                numberStr.replace(",", ".")
            }
            cleaned.toDoubleOrNull() ?: return null
        }

        if (numericValue <= 0.0 || numericValue > 200_000.0) return null
        return if (unit.startsWith("k")) {
            (numericValue * 1000.0).toInt()
        } else {
            numericValue.toInt()
        }
    }

    /**
     * Extrae todas las distancias encontradas en un bloque de texto en orden de aparición.
     */
    fun extractAllMeters(raw: String?): List<Int> {
        if (raw.isNullOrBlank()) return emptyList()
        return DISTANCE_REGEX.findAll(raw).mapNotNull { match ->
            parseToMeters(match.value)
        }.toList()
    }

    /**
     * Convierte una tarifa en formato COP (ej. "$ 12.500", "COP 8,000", "15000") a entero.
     */
    fun parseFareCop(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val match = CURRENCY_REGEX.find(raw.trim()) ?: return null
        val digitsOnly = match.groupValues[1].replace(".", "").replace(",", "")
        return digitsOnly.toIntOrNull()?.takeIf { it in 1_000..10_000_000 }
    }

    /**
     * Formatea metros de forma legible para la UI del conductor.
     */
    fun formatMeters(meters: Int): String {
        return if (meters >= 1000) {
            val km = meters / 1000.0
            if (meters % 1000 == 0) {
                "${meters / 1000} km"
            } else {
                String.format(Locale("es", "CO"), "%.2f km", km).trimEnd('0').trimEnd(',')
            }
        } else {
            "$meters m"
        }
    }

    /**
     * Formatea una tarifa COP sin depender de APIs complejas.
     */
    fun formatCop(amount: Int): String {
        val str = amount.toString()
        val sb = StringBuilder()
        var count = 0
        for (i in str.length - 1 downTo 0) {
            if (count > 0 && count % 3 == 0) sb.append('.')
            sb.append(str[i])
            count++
        }
        return "$${sb.reverse()}"
    }

    /**
     * Normaliza texto para comparación insensible a mayúsculas, tildes y espacios extra.
     */
    fun normalizeZoneText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{Mn}+"""), "")
            .replace(Regex("""\s+"""), " ")
    }
}
